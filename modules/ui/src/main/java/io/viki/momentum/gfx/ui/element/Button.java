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

import io.viki.momentum.gfx.text.Literal;
import io.viki.momentum.gfx.text.Text;
import io.viki.momentum.gfx.ui.UIActions;
import io.viki.momentum.gfx.ui.look.auto.AutoButtonRenderer;
import io.viki.momentum.gfx.ui.present.ElementRenderer;
import io.viki.momentum.gfx.util.Alignment;
import io.viki.momentum.gfx.util.impl.Graphics;
import io.viki.momentum.input.Action;
import io.viki.momentum.math.shape.Rectangle;
import org.jspecify.annotations.Nullable;

/**
 * Represents an activatable logical-space button with pointer and keyboard input handling.
 *
 * <p>The button tracks hover, focus, and pressed state and invokes an optional callback after a
 * completed activation. State is mutable and must be accessed from its owning UI thread.
 */
public final class Button extends Element {
  private final ButtonLabelScroll labelScroll = new ButtonLabelScroll();
  private ButtonState state = ButtonState.IDLE;
  private Text label = Literal.of("");
  private boolean enabled = true;
  private boolean hovered;
  private boolean focused;
  private @Nullable Runnable onClick;

  /**
   * Creates a button with the default label and the supplied bounds.
   *
   * @param bounds the button's local bounds
   */
  public Button(Rectangle bounds) {
    super(bounds);
  }

  /**
   * Creates a button with a rich label and the supplied bounds.
   *
   * @param bounds the button's local bounds
   * @param label  rich label displayed by the button
   */
  public Button(Rectangle bounds, Text label) {
    this(bounds);
    this.label = label;
  }

  /**
   * Returns the label presented by this button.
   *
   * <p>The value is read by the active renderer each time the button is drawn.
   *
   * @return current rich button label
   */
  public Text label() {
    return label;
  }

  /**
   * Changes the text displayed by the button renderer.
   *
   * @param value the new rich label
   */
  public void setLabel(Text value) {
    label = value;
  }

  /**
   * Draws the rich label within a clipped content area on the owning UI thread. Labels that fit
   * retain the requested alignment, and overflowing labels scroll from the leading edge to the
   * trailing edge and back, pausing at both ends. Text or available-width changes restart the
   * scroll. Backgrounds, icons and interaction bounds are unaffected. Custom skins should use
   * this entry point for the same behavior as the built-in button skins.
   *
   * @param graphics  drawing graphics
   * @param area      fit-in area
   * @param alignment text alignment
   */
  public void drawLabel(Graphics graphics, Rectangle area, Alignment alignment) {
    labelScroll.draw(graphics, label, area, alignment);
  }

  /**
   * Returns the interaction state currently exposed to the renderer.
   *
   * <p>Disabled buttons report {@link ButtonState#DISABLED} even when their stored state was previously
   * hovered or pressed.
   *
   * @return current logical button state
   */
  public ButtonState state() {
    return enabled ? state : ButtonState.DISABLED;
  }

  /**
   * Reports whether the button accepts activation input.
   *
   * @return whether the button is enabled
   */
  public boolean enabled() {
    return enabled;
  }

  /**
   * Reports whether the button currently owns keyboard focus.
   *
   * @return whether the button is focused
   */
  public boolean focused() {
    return focused;
  }

  @Override
  protected ElementRenderer defaultRenderer() {
    return AutoButtonRenderer.INSTANCE;
  }

  /**
   * Enables or disables this button.
   *
   * @param value whether input should be accepted
   */
  public void setEnabled(boolean value) {
    enabled = value;
    if (!value) {
      hovered = false;
    }
    refreshState();
  }

  /**
   * Installs or removes the callback invoked after a successful activation.
   *
   * @param value the callback, or {@code null} to remove it
   */
  public void setOnClick(@Nullable Runnable value) {
    onClick = value;
  }

  @Override
  public boolean onAction(Action action) {
    if (action.equals(UIActions.CONFIRM) && enabled) {
      runClick(true);
      return true;
    }
    return super.onAction(action);
  }

  @Override
  public boolean onMouseMove(float x, float y) {
    return enabled;
  }

  @Override
  public void onPointerEnter() {
    hovered = true;
    refreshState();
  }

  @Override
  public void onPointerExit() {
    hovered = false;
    refreshState();
  }

  @Override
  public boolean acceptsFocus() {
    return enabled;
  }

  @Override
  public void onFocusChanged(boolean focused) {
    this.focused = focused;
  }

  private void refreshState() {
    state = hovered ? ButtonState.HOVERED : ButtonState.IDLE;
  }

  private void runClick(boolean clicked) {
    if (clicked && onClick != null) {
      onClick.run();
    }
  }
}
