/*
 * MIT License
 *
 * Copyright (c) 2026 Licphel
 *
 * Permission is hereby granted, free of charge, to any person obtaining a copy
 * of this software and associated documentation files (the "Software"), to deal
 * in the Software without restriction, including without limitation the rights
 * to use, copy, modify, merge, publish, distribute, sublicense, and/or sell
 * copies of the Software, and to permit persons to whom the Software is
 * furnished to do so, subject to the following conditions:
 *
 * The above copyright notice and this permission notice shall be included in all
 * copies or substantial portions of the Software.
 *
 * THE SOFTWARE IS PROVIDED "AS IS", WITHOUT WARRANTY OF ANY KIND, EXPRESS OR
 * IMPLIED, INCLUDING BUT NOT LIMITED TO THE WARRANTIES OF MERCHANTABILITY,
 * FITNESS FOR A PARTICULAR PURPOSE AND NONINFRINGEMENT. IN NO EVENT SHALL THE
 * AUTHORS OR COPYRIGHT HOLDERS BE LIABLE FOR ANY CLAIM, DAMAGES OR OTHER
 * LIABILITY, WHETHER IN AN ACTION OF CONTRACT, TORT OR OTHERWISE, ARISING FROM,
 * OUT OF OR IN CONNECTION WITH THE SOFTWARE OR THE USE OR OTHER DEALINGS IN THE
 * SOFTWARE.
 */

package io.viki.momentum.gfx.ui.element;

import io.viki.momentum.gfx.text.Text;
import io.viki.momentum.gfx.ui.look.custom.CustomTooltipRenderer;
import io.viki.momentum.gfx.ui.UIActions;
import io.viki.momentum.gfx.util.impl.Graphics;
import io.viki.momentum.gfx.view.DesktopView;
import io.viki.momentum.gfx.view.View;
import io.viki.momentum.input.Action;
import io.viki.momentum.input.Input;
import io.viki.momentum.input.InputMapping;
import io.viki.momentum.input.binding.InputSnapshot;
import io.viki.momentum.input.event.*;
import io.viki.momentum.math.Vector2;
import io.viki.momentum.math.shape.Rectangle;
import io.viki.momentum.util.InternalApi;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;

/**
 * Routes view input to one canvas and manages its pinned tooltip path.
 *
 * <p>The router owns mutable pointer, focus, and tooltip state. It is confined to the view thread
 * and is not thread-safe.
 */
@InternalApi
final class InputRouter implements AutoCloseable {
  private final Canvas canvas;
  private final TooltipStack stack = new TooltipStack();
  private @Nullable CustomTooltipRenderer pinnedSkin;

  /** Clears all pinned tooltip panels and their renderer reference. */
  void clearPinnedTooltip() {
    stack.clear();
    pinnedSkin = null;
  }

  /**
   * Captures the current hovered tooltip when it has content.
   *
   * @param delayMillis delay before a linked child closes after the pointer leaves its source, in milliseconds
   * @return {@code true} when a nonempty tooltip was pinned
   */
  boolean pinTooltip(int delayMillis) {
    if (hoveredElement == null || !(hoveredElement.look().tooltipRenderer() instanceof CustomTooltipRenderer skin)) {
      return false;
    }
    List<Text> tooltip = new ArrayList<>();
    hoveredElement.appendTooltips(tooltip);
    if (tooltip.isEmpty()) return false;
    var area = Rectangle.of(Vector2.ZERO, context.getLogicalSize());
    stack.pin(skin.layout(tooltip, new Vector2(pointerX + 4, pointerY + 4), area), delayMillis);
    pinnedSkin = skin;
    return true;
  }

  /**
   * Tests whether the pointer is inside any active pinned tooltip panel.
   *
   * @return {@code true} when a pinned panel contains the current pointer position
   */
  boolean overTooltip() {
    return stack.hit(pointerX, pointerY) >= 0;
  }
  private final DpiContext context;
  private final @Nullable View view;
  private final InputSnapshot rootSnapshot;
  private InputSnapshot snapshot;
  private @Nullable Element hoveredElement;
  private @Nullable Element dragTarget;
  private float pointerX;
  private float pointerY;
  private long hoveredSinceNanos;
  private String clipboardText = "";
  private boolean registered;
  private boolean closed;

  InputRouter(Canvas canvas, DpiContext context) {
    this.canvas = canvas;
    this.context = context;
    view = context.view();
    rootSnapshot = view == null ? InputSnapshot.create() : view.snapshot();
    snapshot = rootSnapshot.makeView();
    updatePointer(snapshot.mouse().x(), snapshot.mouse().y());
    if (view != null) {
      registerViewCallbacks(view);
      registered = true;
    }
  }

  InputSnapshot snapshot() {
    return snapshot;
  }

  void beginFrame(InputSnapshot snapshot) {
    this.snapshot = snapshot;
  }

  void markAccepted(Input input) {
    snapshot.markAccepted(input);
  }

  void dispatchMouseMove(double inputX, double inputY) {
    ensureOpen();
    canvas.updateLayout();
    if (view == null) {
      snapshot.mouse().onMove(inputX, inputY);
    }
    updatePointer(inputX, inputY);
    purgeDetachedReferences();

    setHovered(routeMouseMove(canvas, pointerX, pointerY));
  }

  boolean dispatchCharacter(int codepoint) {
    ensureOpen();
    if (!Character.isValidCodePoint(codepoint)) {
      throw new IllegalArgumentException("Invalid Unicode code point: " + codepoint);
    }
    Element target = canvas.focusedElement();
    while (target != null) {
      if (target.onCharacter(codepoint)) {
        return true;
      }
      target = target.parent();
    }
    return false;
  }

  void treeChanged() {
    if (!closed) {
      purgeDetachedReferences();
    }
  }

  @Nullable Element hoveredElement() {
    if (hoveredElement != null) {
      return Canvas.isEffectivelyVisible(hoveredElement) ? hoveredElement : null;
    }
    return null;
  }

  Vector2 pointerPosition() {
    return new Vector2(pointerX, pointerY);
  }

  void updatePointerButtons(Input confirm) {
    purgeDetachedReferences();
    if (confirm.pressed() && confirm.isDown()) {
      endDrag();
      dragTarget = hoveredElement;
      for (Element current = hoveredElement; current != null && current != canvas; current = current.parent()) {
        Rectangle area = current.absoluteBounds();
        if (current.handleDragStart(pointerX - area.minX(), pointerY - area.minY())) {
          dragTarget = current;
          break;
        }
      }
    }
    if (confirm.released() || !confirm.isDown()) {
      endDrag();
    }
  }

  void updateDrag(Input confirm) {
    if (!confirm.isDown()) {
      endDrag();
      return;
    }
    routeDrag();
  }

  private void endDrag() {
    Element previous = dragTarget;
    dragTarget = null;
    if (previous != null) {
      previous.handleDragEnd();
    }
  }

  boolean dispatchAction(Action action, InputMapping inputs) {
    ensureOpen();
    purgeDetachedReferences();
    Element target = hoveredElement != null ? hoveredElement : canvas.focusedElement();
    return dispatchAction(target, action, inputs);
  }

  boolean dispatchPointerAction(Action action, InputMapping inputs) {
    ensureOpen();
    purgeDetachedReferences();
    return dispatchAction(hoveredElement, action, inputs);
  }

  boolean dispatchFocusedAction(Action action, InputMapping inputs) {
    ensureOpen();
    return dispatchAction(canvas.focusedElement(), action, inputs);
  }

  private boolean dispatchAction(@Nullable Element target, Action action, InputMapping inputs) {
    if (target == null) {
      return false;
    }
    if (action.equals(UIActions.CONFIRM) && target instanceof TextBox) {
      canvas.focusNearest(target);
    }
    // Canvas.handleAction is the public routing entry point. Bubbling back into the
    // canvas would recurse into this method indefinitely.
    for (Element current = target; current != null && current != canvas; current = current.parent()) {
      if (current.handleAction(action, inputs)) {
        snapshot.markAccepted(inputs.of(action));
        return true;
      }
    }
    return false;
  }

  /**
   * Routes scrolling to the pinned tooltip path or to the hovered or focused element.
   *
   * <p>An active pinned path reserves scroll input so the element tree behind it does not also
   * react to the same wheel movement.
   *
   * @param deltaX horizontal scroll amount
   * @param deltaY vertical scroll amount
   * @return {@code true} when the scroll event is consumed by the tooltip path or an element
   */
  boolean dispatchScroll(double deltaX, double deltaY) {
    ensureOpen();
    purgeDetachedReferences();
    if (deltaX == 0.0 && deltaY == 0.0) {
      return false;
    }
    if (stack.active()) {
      stack.scroll(pointerX, pointerY, deltaY);
      return true;
    }
    Element target = hoveredElement != null ? hoveredElement : canvas.focusedElement();
    // Canvas.handleScroll is the public routing entry point; do not bubble into it again.
    for (Element current = target; current != null && current != canvas; current = current.parent()) {
      if (current.handleScroll(deltaX, deltaY)) {
        return true;
      }
    }
    return false;
  }

  boolean dispatchDrag(double inputX, double inputY) {
    ensureOpen();
    dispatchMouseMove(inputX, inputY);
    return routeDrag();
  }

  private boolean routeDrag() {
    Element target = dragTarget;
    if (target == null) {
      return false;
    }
    if (!canvas.isAttached(target) || !Canvas.isEffectivelyVisible(target)) {
      endDrag();
      return false;
    }
    float x = pointerX;
    float y = pointerY;
    // Canvas.handleDrag is the public routing entry point; do not re-enter the router.
    for (Element current = target; current != null && current != canvas; current = current.parent()) {
      Rectangle area = current.absoluteBounds();
      if (current.handleDrag(x - area.minX(), y - area.minY())) {
        return true;
      }
    }
    return false;
  }

  void clearPointerState() {
    endDrag();
    setHovered(null);
  }

  /** Clears pointer, drag, tooltip, and accepted-input state after focus or view loss. */
  void clearAllInputState() {
    clearPinnedTooltip();
    endDrag();
    setHovered(null);
    rootSnapshot.clearInputState();
  }

  String getClipboardText() {
    if (view instanceof DesktopView desktopView) {
      return desktopView.getClipboardText();
    }
    return clipboardText;
  }

  void setClipboardText(String value) {
    clipboardText = value;
    if (view instanceof DesktopView desktopView) {
      desktopView.setClipboardText(value);
    }
  }

  /**
   * Draws the pinned tooltip path or the delayed tooltip for the currently hovered element.
   *
   * @param graphics graphics context that receives tooltip surfaces and text
   */
  void drawTooltip(Graphics graphics) {
    if (stack.active() && pinnedSkin != null) {
      stack.draw(graphics, pinnedSkin, Rectangle.of(Vector2.ZERO, context.getLogicalSize()), pointerX, pointerY);
      return;
    }
    if (hoveredElement == null) {
      return;
    }
    List<Text> tooltip = new ArrayList<>();
    hoveredElement.appendTooltips(tooltip);
    if (tooltip.isEmpty()) {
      return;
    }
    long delayNanos = hoveredElement.tooltipDelayMillis() * 1_000_000L;
    if (System.nanoTime() - hoveredSinceNanos < delayNanos) {
      return;
    }
    var renderer = hoveredElement.look().tooltipRenderer();
    var area = Rectangle.of(Vector2.ZERO, context.getLogicalSize());
    renderer.render(graphics, tooltip, pointerX + 4, pointerY + 4, area);
  }

  @Override
  public void close() {
    if (closed) {
      return;
    }
    if (view != null && registered) {
      view.eventBus().deregister(this);
      registered = false;
    }
    clearAllInputState();
    closed = true;
  }

  private void registerViewCallbacks(View source) {
    source.eventBus().register(ResizeEvent.class, (eventContext, event) -> {
      if (event.width() > 0 && event.height() > 0) {
        context.resize(event.width(), event.height());
        canvas.updateLayout();
      }
    }, this);
    source.eventBus().register(MouseMoveEvent.class,
        (eventContext, event) -> dispatchMouseMove(event.x(), event.y()), this);
    source.eventBus().register(CharEvent.class,
        (eventContext, event) -> dispatchCharacter(event.codepoint()), this);
    source.eventBus().register(CursorEnterEvent.class, (eventContext, event) -> {
      if (!event.entered()) {
        clearPointerState();
      }
    }, this);
    source.eventBus().register(FocusEvent.class, (eventContext, event) -> {
      if (!event.focused()) {
        clearAllInputState();
        canvas.clearFocusFromContext();
      }
    }, this);
  }

  private void updatePointer(double inputX, double inputY) {
    Vector2 logical = context.inputToLogical(inputX, inputY);
    pointerX = logical.x();
    pointerY = logical.y();
  }

  private @Nullable Element routeMouseMove(Element element, float x, float y) {
    if (!element.visible()) {
      return null;
    }
    Element target = routeMouseMoveParts(element, x, y);
    if (target != null) {
      return target;
    }
    return routeMouseMoveContent(element, x, y);
  }

  private @Nullable Element routeMouseMoveContent(Element element, float x, float y) {
    if (!element.visible() || !element.containsLocal(x, y)) {
      return null;
    }
    Element target = routeMouseMoveContent(element.children(), x, y);
    if (target != null) {
      return target;
    }
    return element.handleMouseMove(x, y) || element.hasTooltipForRender() ? element : null;
  }

  private @Nullable Element routeMouseMoveContent(List<Element> elements, float x, float y) {
    for (int i = elements.size() - 1; i >= 0; i--) {
      Element child = elements.get(i);
      Element target = routeMouseMoveContent(child,
          x - child.bounds().minX(), y - child.bounds().minY());
      if (target != null) {
        return target;
      }
    }
    return null;
  }

  private @Nullable Element routeMouseMoveParts(Element element, float x, float y) {
    if (!element.visible()) {
      return null;
    }
    Element target = routeMouseMove(element.parts(), x, y);
    if (target != null) {
      return target;
    }
    for (int i = element.children().size() - 1; i >= 0; i--) {
      Element child = element.children().get(i);
      target = routeMouseMoveParts(child,
          x - child.bounds().minX(), y - child.bounds().minY());
      if (target != null) {
        return target;
      }
    }
    return null;
  }

  private @Nullable Element routeMouseMove(List<Element> elements, float x, float y) {
    for (int i = elements.size() - 1; i >= 0; i--) {
      Element child = elements.get(i);
      Element target = routeMouseMove(child,
          x - child.bounds().minX(), y - child.bounds().minY());
      if (target != null) {
        return target;
      }
    }
    return null;
  }

  private void setHovered(@Nullable Element target) {
    if (hoveredElement == target) {
      return;
    }
    if (hoveredElement != null) {
      hoveredElement.onPointerExit();
    }
    hoveredElement = target;
    if (target != null) {
      hoveredSinceNanos = System.nanoTime();
      target.onPointerEnter();
    }
  }

  private void purgeDetachedReferences() {
    if (dragTarget != null && (!canvas.isAttached(dragTarget) || !Canvas.isEffectivelyVisible(dragTarget))) {
      endDrag();
    }
    if (hoveredElement != null && (!canvas.isAttached(hoveredElement) || !Canvas.isEffectivelyVisible(hoveredElement))) {
      setHovered(null);
    }
  }

  private void ensureOpen() {
    if (closed) {
      throw new IllegalStateException("Canvas input router is closed");
    }
  }
}
