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

import io.viki.momentum.gfx.math.TransformHandler;
import io.viki.momentum.gfx.ui.Resolution;
import io.viki.momentum.gfx.ui.TextInputService;
import io.viki.momentum.gfx.ui.UIActions;
import io.viki.momentum.gfx.ui.present.ElementTreeRenderer;
import io.viki.momentum.gfx.util.impl.Graphics;
import io.viki.momentum.gfx.view.View;
import io.viki.momentum.input.Action;
import io.viki.momentum.input.Input;
import io.viki.momentum.input.InputMapping;
import io.viki.momentum.input.binding.InputSnapshot;
import io.viki.momentum.input.binding.MouseButton;
import io.viki.momentum.math.Vector2;
import io.viki.momentum.math.shape.Rectangle;
import org.jspecify.annotations.Nullable;

import java.util.List;

/**
 * Root UI surface containing the element tree and its single global keyboard focus.
 *
 * <p>Resolution mapping is supplied by {@link DpiContext}; input routing is owned by this
 * canvas. This class is mutable and not thread-safe.
 */
public class Canvas extends Element implements AutoCloseable {
  private static final List<Action> TEXT_NAVIGATION_ACTIONS =
      List.of(UIActions.UP, UIActions.DOWN, UIActions.LEFT, UIActions.RIGHT);
  private static final List<Action> TEXT_SELECTION_ACTIONS = List.of(UIActions.SELECT_ALL, UIActions.COPY);
  private static final List<Action> TEXT_EDIT_ACTIONS = List.of(UIActions.BACKSPACE,
      UIActions.DELETE, UIActions.HOME, UIActions.END, UIActions.SELECT_ALL, UIActions.UNDO,
      UIActions.REDO, UIActions.COPY, UIActions.CUT, UIActions.PASTE);
  private final DpiContext context;
  private final ElementTreeRenderer renderer;
  private final InputRouter inputRouter;
  private @Nullable Element focusedElement;
  private boolean closed;
  private @Nullable TextBox platformReturnFocus;
  private @Nullable TextBox pointerSelectingText;
  private final TextInputService platformKeyboard = TextInputService.NONE;

  /**
   * Creates a canvas using the process-wide renderer dispatcher.
   *
   * <p>The canvas owns the logical context's input routing and must be closed when the view is
   * no longer used. It is mutable and is intended for access from the view thread.
   *
   * @param context logical coordinate and input mapping for this canvas
   */
  public Canvas(DpiContext context) {
    this(context, ElementTreeRenderer.INSTANCE);
  }

  /**
   * Creates a canvas with an explicitly selected renderer dispatcher.
   *
   * @param context  logical coordinate and input mapping for this canvas
   * @param renderer dispatcher used to render the element tree
   */
  @SuppressWarnings("this-escape") // Registers callbacks only; view-thread events run after construction.
  public Canvas(DpiContext context, ElementTreeRenderer renderer) {
    super(Rectangle.of(Vector2.ZERO, context.getLogicalSize()));
    this.context = context;
    this.renderer = renderer;
    inputRouter = new InputRouter(this, context);
  }

  /**
   * Opens a canvas mapped to a view using that view's current logical size policy.
   *
   * @param view             view providing framebuffer size and input events
   * @param transformHandler handler used for input and graphics transforms
   * @return a newly opened canvas
   */
  public static Canvas open(View view, TransformHandler transformHandler) {
    return new Canvas(new DpiContext(view, transformHandler));
  }

  /**
   * Opens a canvas around an existing logical context.
   *
   * @param context logical coordinate and input mapping for the canvas
   * @return a newly opened canvas
   */
  public static Canvas open(DpiContext context) {
    return new Canvas(context);
  }

  /**
   * Opens a canvas around an existing context and renderer dispatcher.
   *
   * @param context  logical coordinate and input mapping for the canvas
   * @param renderer dispatcher used to render the element tree
   * @return a newly opened canvas
   */
  public static Canvas open(DpiContext context, ElementTreeRenderer renderer) {
    return new Canvas(context, renderer);
  }

  /**
   * Opens a canvas with an explicit logical resolution policy.
   *
   * @param view             view providing framebuffer size and input events
   * @param transformHandler handler used for input and graphics transforms
   * @param logicalWidth     logical canvas width
   * @param logicalHeight    logical canvas height
   * @param onlyIntegerScale whether scaling must use an integer factor
   * @return a newly opened canvas
   */
  public static Canvas open(View view, TransformHandler transformHandler, float logicalWidth,
                            float logicalHeight, boolean onlyIntegerScale) {
    return open(view, transformHandler, logicalWidth, logicalHeight, onlyIntegerScale,
        1.0F);
  }

  /**
   * Opens a canvas with an explicit logical scale multiplier.
   *
   * @param view             view providing framebuffer size and input events
   * @param transformHandler handler used for input and graphics transforms
   * @param logicalWidth     base logical canvas width
   * @param logicalHeight    base logical canvas height
   * @param onlyIntegerScale whether automatic scaling must use an integer factor
   * @param logicalScale     additional scale applied only to this canvas
   * @return a newly opened canvas
   */
  public static Canvas open(View view, TransformHandler transformHandler, float logicalWidth,
                            float logicalHeight, boolean onlyIntegerScale, float logicalScale) {
    return new Canvas(new DpiContext(view, logicalWidth, logicalHeight, onlyIntegerScale,
        logicalScale, transformHandler));
  }

  /**
   * Opens a canvas with an explicit resolution policy and renderer dispatcher.
   *
   * @param view             view providing framebuffer size and input events
   * @param transformHandler handler used for input and graphics transforms
   * @param logicalWidth     logical canvas width
   * @param logicalHeight    logical canvas height
   * @param onlyIntegerScale whether scaling must use an integer factor
   * @param renderer         dispatcher used to render the element tree
   * @return a newly opened canvas
   */
  public static Canvas open(View view, TransformHandler transformHandler, float logicalWidth,
                            float logicalHeight, boolean onlyIntegerScale,
                            ElementTreeRenderer renderer) {
    return open(view, transformHandler, logicalWidth, logicalHeight, onlyIntegerScale,
        1.0F, renderer);
  }

  /**
   * Opens a canvas with an explicit logical scale and renderer dispatcher.
   *
   * @param view             view providing framebuffer size and input events
   * @param transformHandler handler used for input and graphics transforms
   * @param logicalWidth     logical canvas width
   * @param logicalHeight    logical canvas height
   * @param onlyIntegerScale whether scaling must use an integer factor
   * @param logicalScale     the logical scale, the resolution
   * @param renderer         dispatcher used to render the element tree
   * @return a newly opened canvas
   */
  public static Canvas open(View view, TransformHandler transformHandler, float logicalWidth,
                            float logicalHeight, boolean onlyIntegerScale, float logicalScale,
                            ElementTreeRenderer renderer) {
    return new Canvas(new DpiContext(view, logicalWidth, logicalHeight, onlyIntegerScale,
        logicalScale, transformHandler), renderer);
  }

  /**
   * Checks whether an element and every ancestor up to this canvas is visible.
   *
   * @param element element whose ancestor chain is checked
   * @return {@code true} when the element is visible through the entire hierarchy
   */
  static boolean isEffectivelyVisible(Element element) {
    @Nullable Element current = element;
    while (current != null) {
      if (!current.visible()) {
        return false;
      }
      current = current.parent();
    }
    return true;
  }

  /** Dismisses platform text input and clears its return focus. */
  public void dismissTextInput() {
    platformKeyboard.dismiss();
    platformReturnFocus = null;
  }

  /**
   * Reports whether platform text input is active.
   *
   * @return {@code true} when text input currently owns a keyboard surface
   */
  public boolean textInputActive() {
    return platformKeyboard.isActive();
  }

  /**
   * Returns the current pointer position in logical canvas coordinates.
   *
   * @return logical pointer position
   */
  public Vector2 pointerPosition() {
    return inputRouter.pointerPosition();
  }

  /**
   * Captures the hovered control's nonempty tooltip and keeps it open until dismissed.
   *
   * <p>Linked child tooltips remain open for the requested delay after the pointer leaves their
   * source link, allowing the pointer to move between panels.
   *
   * @param childExitDelayMillis delay before a linked child closes, in milliseconds
   * @return {@code true} when the hovered control provides a nonempty tooltip that was pinned
   * @throws IllegalArgumentException if the child exit delay is negative
   */
  public boolean pinTooltip(int childExitDelayMillis) {
    if (childExitDelayMillis < 0) throw new IllegalArgumentException("Negative tooltip delay");
    return inputRouter.pinTooltip(childExitDelayMillis);
  }

  /**
   * Closes the pinned tooltip path, if one is active.
   */
  public void clearPinnedTooltip() {
    inputRouter.clearPinnedTooltip();
  }

  /**
   * Reports whether the pointer is inside any panel of the pinned tooltip path.
   *
   * @return {@code true} when an active pinned panel contains the pointer
   */
  public boolean overTooltip() {
    return inputRouter.overTooltip();
  }

  /**
   * Routes physical pointer input and keyboard editing actions for focused text controls.
   *
   * @param inputs    logical actions used for keyboard and pointer routing
   * @param input     current physical input snapshot
   * @param textInput platform text input service to use for editable controls
   * @return {@code true} when a focused action was canceled
   * @throws IllegalStateException if the canvas has been closed
   */
  public boolean updateActions(InputMapping inputs, InputSnapshot input,
                               TextInputService textInput) {
    updateLayout();
    inputRouter.beginFrame(input);
    Input confirm = inputs.of(UIActions.CONFIRM);
    if (confirm.released() && pointerSelectingText != null) {
      pointerSelectingText.endPointerSelection();
      pointerSelectingText = null;
    }
    if (platformKeyboard.isActive()) {
      return false;
    }
    TextBox previous = platformReturnFocus;
    platformReturnFocus = null;
    if (previous != null && isAttached(previous) && isEffectivelyVisible(previous) && previous.acceptsFocus()) {
      requestFocus(previous);
    }
    // A layout change can move a control under a stationary pointer.
    var mouse = input.mouse();
    if (confirm.pressed() || inputs.of(UIActions.SECONDARY).pressed() || inputs.of(UIActions.MIDDLE).pressed()) {
      inputRouter.dispatchMouseMove(mouse.x(), mouse.y());
    }
    if (inputRouter.overTooltip()) {
      applyScrollAction(inputs);
      return false;
    }
    inputRouter.updatePointerButtons(confirm);
    routePointerAction(inputs, textInput, MouseButton.LEFT, UIActions.CONFIRM);
    routePointerAction(inputs, textInput, MouseButton.RIGHT, UIActions.SECONDARY);
    routePointerAction(inputs, textInput, MouseButton.MIDDLE, UIActions.MIDDLE);
    boolean cancelled = routeTextControlActions(inputs);
    applyScrollAction(inputs);
    inputRouter.updateDrag(confirm);
    return cancelled;
  }

  /**
   * Routes a logical pointer action to text editing or the element tree.
   *
   * @param inputs    logical action mapping
   * @param textInput platform text input service
   * @param button    physical button being routed
   * @param action    logical action associated with the button
   */
  private void routePointerAction(InputMapping inputs,
                                TextInputService textInput, MouseButton button, Action action) {
    // A quick click may already have been released in the same frame.
    Input pointerAction = inputs.of(action);
    if (!pointerAction.pressed()) {
      return;
    }
    if (button == MouseButton.LEFT && inputRouter.hoveredElement() instanceof TextBox text
        && text.acceptsFocus()) {
      Rectangle area = text.absoluteBounds();
      Vector2 pointer = inputRouter.pointerPosition();
      text.placeCaretAtPointer(pointer.x() - area.minX(), pointer.y() - area.minY());
      if (pointerAction.isDown()) {
        text.beginPointerSelection();
        pointerSelectingText = text;
      }
      requestFocus(text);
      inputRouter.markAccepted(inputs.of(action));
      return;
    }
    inputRouter.dispatchPointerAction(action, inputs);
  }

  /**
   * Routes navigation, confirmation, and cancellation actions to the focused text control.
   *
   * @param inputs logical action mapping
   * @return {@code true} when cancellation was consumed by a focused control
   */
  private boolean routeTextControlActions(InputMapping inputs) {
    Element focus = focusedElement();
    if (focus instanceof TextView view && view.selectable()) {
      for (Action action : TEXT_SELECTION_ACTIONS) {
        if (inputs.of(action).pressedOrRepeated()) {
          inputRouter.dispatchFocusedAction(action, inputs);
        }
      }
      return false;
    }
    if (focus instanceof TextBox) {
      for (Action action : TEXT_NAVIGATION_ACTIONS) {
        Input input = inputs.of(action);
        if (input.pressedOrRepeated()) {
          inputRouter.dispatchFocusedAction(action, inputs);
        }
      }
      for (Action action : TEXT_EDIT_ACTIONS) {
        Input input = inputs.of(action);
        if (input.pressedOrRepeated()) {
          inputRouter.dispatchFocusedAction(action, inputs);
        }
      }
      if (inputs.of(UIActions.SUBMIT).pressed()) {
        inputRouter.dispatchFocusedAction(UIActions.SUBMIT, inputs);
      }
    }
    return false;
  }

  /**
   * Routes the configured scroll action to the hovered or focused element.
   *
   * @param inputs logical action mapping
   */
  private void applyScrollAction(InputMapping inputs) {
    Input wheel;
    try {
      wheel = inputs.of(UIActions.SCROLL);
    } catch (IllegalArgumentException ignored) {
      return;
    }
    if (inputRouter.dispatchScroll(wheel.deltaX(), wheel.deltaY())) {
      inputRouter.markAccepted(wheel);
    }
  }

  /**
   * Propagates cancellation through the focused element hierarchy and clears focus.
   *
   * @param inputs logical action mapping
   * @return {@code true} when an element consumed cancellation or focus was present
   */
  private boolean cancelFocusedAction(InputMapping inputs) {
    Element target = focusedElement();
    if (target == null) {
      return false;
    }
    boolean consumed = false;
    for (Element current = target; current != null && current != this; current = current.parent()) {
      if (current.handleAction(UIActions.CANCEL, inputs)) {
        consumed = true;
        break;
      }
    }
    clearFocus();
    return consumed || target != this;
  }

  /**
   * Returns the coordinate and input mapping owned by this canvas.
   *
   * <p>The context is updated when the canvas is resized and is closed together with this canvas.
   *
   * @return canvas coordinate context
   */
  public DpiContext context() {
    return context;
  }

  /**
   * Returns the current logical-to-framebuffer resolution mapping.
   *
   * <p>The returned mapping is the same object held by the canvas context and reflects the latest
   * framebuffer size.
   *
   * @return current resolution mapping
   */
  public Resolution resolution() {
    return context.resolution();
  }

  /**
   * Returns the optional logical scale applied to this canvas.
   *
   * <p>The value is a multiplier on the automatic logical-to-framebuffer mapping. It does not
   * alter the coordinate units used by the element tree; it only makes this canvas occupy more
   * framebuffer pixels than an otherwise identical canvas.
   *
   * @return per-canvas logical scale
   */
  public float getLogicalScale() {
    return context.getLogicalScale();
  }

  /**
   * Returns the most recent input snapshot used by the router.
   *
   * <p>The snapshot is suitable for constructing key bindings that are evaluated against future
   * dispatch calls.
   *
   * @return current input snapshot
   * @throws IllegalStateException if the canvas has been closed
   */
  public InputSnapshot inputSnapshot() {
    ensureOpen();
    return inputRouter.snapshot();
  }

  /**
   * Routes a pointer move from input coordinates into the element tree.
   *
   * @param inputX input-space horizontal coordinate
   * @param inputY input-space vertical coordinate
   * @throws IllegalStateException if the canvas has been closed
   */
  public void dispatchMouseMove(double inputX, double inputY) {
    inputRouter.dispatchMouseMove(inputX, inputY);
  }

  /**
   * Routes a physical pointer move in input coordinates to the element tree.
   *
   * @param inputX input-space horizontal coordinate
   * @param inputY input-space vertical coordinate
   */
  public void handleMouseMove(double inputX, double inputY) {
    inputRouter.dispatchMouseMove(inputX, inputY);
  }

  /**
   * Routes a logical action and exposes the complete input mapping to the target.
   *
   * @param action logical action to dispatch
   * @param inputs input mapping used by the target
   * @return {@code true} when an element consumes the action
   */
  public boolean handleAction(Action action, InputMapping inputs) {
    return inputRouter.dispatchAction(action, inputs);
  }

  /**
   * Routes an exact wheel delta to the currently hovered or focused element.
   *
   * @param deltaX horizontal wheel delta
   * @param deltaY vertical wheel delta
   * @return {@code true} when an element consumes the scroll event
   */
  public boolean handleScroll(double deltaX, double deltaY) {
    return inputRouter.dispatchScroll(deltaX, deltaY);
  }

  /**
   * Routes a drag position in input coordinates to the currently hovered element.
   *
   * @param inputX input-space horizontal coordinate
   * @param inputY input-space vertical coordinate
   * @return {@code true} when an element consumes the drag event
   */
  public boolean handleDrag(double inputX, double inputY) {
    return inputRouter.dispatchDrag(inputX, inputY);
  }

  /**
   * Routes a Unicode code point to the focused element.
   *
   * @param codepoint Unicode code point produced by text input
   * @return {@code true} when the focused element consumed the character
   * @throws IllegalStateException if the canvas has been closed
   */
  public boolean dispatchCharacter(int codepoint) {
    return inputRouter.dispatchCharacter(codepoint);
  }

  /**
   * Adds a top-level element to the canvas.
   *
   * @param element element to attach
   * @throws IllegalStateException    if the canvas has been closed
   * @throws IllegalArgumentException if the element is already attached
   */
  public void add(Element element) {
    ensureOpen();
    addChild(element);
  }

  /**
   * Removes a top-level element from the canvas.
   *
   * @param element element to detach
   * @return {@code true} when the element was attached to this canvas
   * @throws IllegalStateException if the canvas has been closed
   */
  public boolean remove(Element element) {
    ensureOpen();
    boolean removed = removeChild(element);
    if (removed) {
      inputRouter.treeChanged();
      if (focusedElement != null
          && (!isAttached(focusedElement) || !isEffectivelyVisible(focusedElement))) {
        setFocusedElement(null);
      }
    }
    return removed;
  }

  /**
   * Brings the direct window under a logical pointer position above its sibling windows.
   *
   * @param x logical horizontal pointer coordinate
   * @param y logical vertical pointer coordinate
   */
  void bringWindowToFrontAt(float x, float y) {
    ensureOpen();
    List<Element> elements = children();
    for (int i = elements.size() - 1; i >= 0; i--) {
      Element element = elements.get(i);
      if (element instanceof Window window && window.visible()
          && window.absoluteBounds().contains(x, y)) {
        bringChildToFront(window);
        return;
      }
    }
  }

  /**
   * Removes all top-level elements and clears focus and pointer state.
   *
   * @throws IllegalStateException if the canvas has been closed
   */
  public void clear() {
    ensureOpen();
    inputRouter.clearAllInputState();
    setFocusedElement(null);
    clearChildren();
  }

  /**
   * Applies the current resolution and renders the complete canvas tree.
   *
   * @param graphics graphics context receiving the canvas
   * @throws IllegalStateException if the canvas has been closed
   */
  @Override
  public void draw(Graphics graphics) {
    ensureOpen();
    updateLayout();
    context.apply(graphics);
    renderer.render(graphics, this);
    inputRouter.drawTooltip(graphics);
  }

  /**
   * Updates the canvas bounds and lays out all attached elements for the current resolution.
   *
   * @throws IllegalStateException if the canvas has been closed
   */
  public void updateLayout() {
    ensureOpen();
    Vector2 size = context.getLogicalSize();
    if (bounds().width() != size.x() || bounds().height() != size.y()) {
      setBounds(Rectangle.of(Vector2.ZERO, size));
    }
    relayout();
  }

  /**
   * Returns the element that currently owns keyboard focus.
   *
   * <p>Detached or hidden elements are cleared before the value is returned.
   *
   * @return focused element, or {@code null} when focus is clear
   */
  public @Nullable Element focusedElement() {
    if (focusedElement != null
        && (!isAttached(focusedElement) || !isEffectivelyVisible(focusedElement))) {
      setFocusedElement(null);
    }
    return focusedElement;
  }

  /**
   * Assigns keyboard focus to an attached, visible focusable element.
   *
   * @param element element that should receive keyboard input
   * @throws IllegalArgumentException if the element is detached, hidden, or not focusable
   * @throws IllegalStateException    if the canvas has been closed
   */
  public void requestFocus(Element element) {
    ensureOpen();
    if (!isAttached(element)) {
      throw new IllegalArgumentException("Cannot focus an element outside this Canvas");
    }
    if (!isEffectivelyVisible(element)) {
      throw new IllegalArgumentException("Cannot focus a hidden element");
    }
    if (!element.acceptsFocus()) {
      throw new IllegalArgumentException("Element does not accept keyboard focus: "
          + element.getClass().getName());
    }
    setFocusedElement(element);
  }

  /**
   * Clears keyboard focus from the canvas.
   *
   * @throws IllegalStateException if the canvas has been closed
   */
  public void clearFocus() {
    ensureOpen();
    setFocusedElement(null);
  }

  /**
   * Releases input and logical-context resources owned by this canvas.
   *
   * <p>Closing is idempotent. Subsequent mutating or dispatch operations fail with
   * {@link IllegalStateException}.
   */
  @Override
  public void close() {
    if (closed) {
      return;
    }
    platformKeyboard.dismiss();
    inputRouter.close();
    context.close();
    setFocusedElement(null);
    closed = true;
  }

  void focusNearest(@Nullable Element target) {
    if (target != null && (!isAttached(target) || !isEffectivelyVisible(target))) {
      return;
    }
    Element candidate = target;
    while (candidate != null && !candidate.acceptsFocus()) {
      candidate = candidate.parent();
    }
    setFocusedElement(candidate == this ? null : candidate);
  }

  void clearFocusFromContext() {
    setFocusedElement(null);
  }

  boolean isAttached(Element element) {
    @Nullable Element current = element;
    while (current != null) {
      if (current == this) {
        return true;
      }
      current = current.parent();
    }
    return false;
  }

  void copyToClipboard(String value) {
    inputRouter.setClipboardText(value);
  }

  String pasteFromClipboard() {
    return inputRouter.getClipboardText();
  }

  /**
   * Returns the clipboard text exposed to text-editing controls.
   *
   * @return current clipboard text
   * @throws IllegalStateException if the canvas has been closed
   */
  public String getClipboardText() {
    ensureOpen();
    return inputRouter.getClipboardText();
  }

  /**
   * Replaces the clipboard text exposed to text-editing controls.
   *
   * @param value new clipboard text
   * @throws IllegalStateException if the canvas has been closed
   */
  public void setClipboardText(String value) {
    ensureOpen();
    inputRouter.setClipboardText(value);
  }

  private void setFocusedElement(@Nullable Element target) {
    if (focusedElement == target) {
      return;
    }
    if (focusedElement != null) {
      focusedElement.onFocusChanged(false);
    }
    focusedElement = target;
    if (target != null) {
      target.onFocusChanged(true);
    }
  }

  private void ensureOpen() {
    if (closed) {
      throw new IllegalStateException("Canvas is closed");
    }
  }
}
