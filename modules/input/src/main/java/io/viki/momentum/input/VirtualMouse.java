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

package io.viki.momentum.input;

import io.viki.momentum.input.binding.KeyAction;
import io.viki.momentum.input.binding.MouseButton;
import io.viki.momentum.math.Vector2d;

/**
 * A logical pointer that can be driven by actions instead of a physical mouse.
 *
 * <p>The pointer keeps its position in the consumer's logical coordinate space. The owner can
 * enable it when keyboard or gamepad navigation starts and disable it when physical pointer
 * navigation resumes. Position and scroll changes are deliberately represented as doubles so a
 * UI can preserve fractional input without inventing synthetic wheel actions.
 *
 * <p>This class is confined to the input/UI thread that owns it.
 */
public final class VirtualMouse {
  private boolean enabled;
  private int held, pressed, repeated, released;
  private double x;
  private double y;
  private double deltaX;
  private double deltaY;
  private double scrollX;
  private double scrollY;

  /**
   * Integrates a logical two-axis motion input continuously, independently of key repeat.
   *
   * @param motion       logical movement input
   * @param deltaSeconds elapsed time since the previous update
   * @param speed        movement speed in logical units per second
   */
  public void update(Input motion, double deltaSeconds, double speed) {
    clearMotion();
    Vector2d vector = motion.position();
    double horizontal = vector.x();
    double vertical = vector.y();
    if (horizontal != 0 || vertical != 0) {
      enabled = true;
    }
    if (enabled) {
      double length = Math.max(1.0, Math.hypot(horizontal, vertical));
      move(horizontal / length * speed * deltaSeconds, vertical / length * speed * deltaSeconds);
    }
  }

  /**
   * Returns whether virtual pointer navigation is enabled.
   *
   * @return {@code true} when virtual navigation is active
   */
  public boolean isEnabled() {
    return enabled;
  }

  /**
   * Enables or disables virtual pointer navigation without changing its position.
   *
   * @param enabled whether virtual navigation should be active
   */
  public void setEnabled(boolean enabled) {
    this.enabled = enabled;
  }

  /**
   * Mirrors logical pointer actions into left, right, and middle virtual mouse buttons.
   *
   * @param inputs    input mapping containing the button actions
   * @param primary   action mapped to the primary mouse button
   * @param secondary action mapped to the secondary mouse button
   * @param middle    action mapped to the middle mouse button
   */
  public void updateButtons(InputMapping inputs, Action primary, Action secondary, Action middle) {
    clearButtons();
    applyButton(MouseButton.LEFT, inputs.of(primary));
    applyButton(MouseButton.RIGHT, inputs.of(secondary));
    applyButton(MouseButton.MIDDLE, inputs.of(middle));
  }

  /**
   * Merges one logical button state into the virtual mouse transition masks.
   *
   * @param button virtual button to update
   * @param input  logical button state
   */
  private void applyButton(MouseButton button, Input input) {
    int bit = 1 << button.ordinal();
    if (input.transitioned()) {
      pressed |= bit;
    }
    if (input.repeated()) {
      repeated |= bit;
    }
    if (input.released()) {
      released |= bit;
    }
    if (input.isDown()) {
      held |= bit;
    } else {
      held &= ~bit;
    }
  }

  /**
   * Applies a virtual button transition using the same event semantics as the physical mouse.
   *
   * @param button button to update
   * @param action transition to apply
   */
  public void onButtonChange(MouseButton button, KeyAction action) {
    int bit = 1 << button.ordinal();
    if (action == KeyAction.PRESS && (held & bit) == 0) {
      pressed |= bit;
    }
    if (action == KeyAction.REPEAT && (held & bit) != 0) {
      repeated |= bit;
    }
    if (action == KeyAction.RELEASE && (held & bit) != 0) {
      released |= bit;
    }
    held = action == KeyAction.RELEASE ? held & ~bit : held | bit;
  }

  /**
   * Tests whether a virtual mouse button is held.
   *
   * @param button button to query
   * @return {@code true} when the button is held
   */
  public boolean isDown(MouseButton button) {
    return (held & 1 << button.ordinal()) != 0;
  }

  /**
   * Tests whether a virtual mouse button was pressed this frame.
   *
   * @param button button to query
   * @return {@code true} when a press transition occurred
   */
  public boolean isTransitioned(MouseButton button) {
    return (pressed & 1 << button.ordinal()) != 0;
  }

  /**
   * Tests whether a virtual mouse button repeated this frame.
   *
   * @param button button to query
   * @return {@code true} when a repeat transition occurred
   */
  public boolean isRepeated(MouseButton button) {
    return (repeated & 1 << button.ordinal()) != 0;
  }

  /**
   * Tests whether a virtual mouse button was released this frame.
   *
   * @param button button to query
   * @return {@code true} when a release transition occurred
   */
  public boolean isReleased(MouseButton button) {
    return (released & 1 << button.ordinal()) != 0;
  }

  private void clearButtons() {
    pressed = repeated = released = 0;
  }

  /**
   * Returns the current logical horizontal position.
   *
   * @return horizontal pointer position
   */
  public double x() {
    return x;
  }

  /**
   * Returns the current logical vertical position.
   *
   * @return vertical pointer position
   */
  public double y() {
    return y;
  }

  /**
   * Returns the horizontal movement accumulated since the last frame clear.
   *
   * @return horizontal frame movement
   */
  public double deltaX() {
    return deltaX;
  }

  /**
   * Returns the vertical movement accumulated since the last frame clear.
   *
   * @return vertical frame movement
   */
  public double deltaY() {
    return deltaY;
  }

  /**
   * Returns the horizontal scroll accumulated since the last frame clear.
   *
   * @return horizontal frame scroll
   */
  public double scrollX() {
    return scrollX;
  }

  /**
   * Returns the vertical scroll accumulated since the last frame clear.
   *
   * @return vertical frame scroll
   */
  public double scrollY() {
    return scrollY;
  }

  /**
   * Sets the pointer position and records the movement from its previous position.
   *
   * @param x new horizontal pointer position
   * @param y new vertical pointer position
   */
  public void setPosition(double x, double y) {
    deltaX += x - this.x;
    deltaY += y - this.y;
    this.x = x;
    this.y = y;
  }

  /**
   * Moves the pointer by a logical delta.
   *
   * @param deltaX horizontal movement
   * @param deltaY vertical movement
   */
  public void move(double deltaX, double deltaY) {
    this.deltaX += deltaX;
    this.deltaY += deltaY;
    x += deltaX;
    y += deltaY;
  }

  /**
   * Records a raw two-axis scroll delta without reducing it to a sign.
   *
   * @param deltaX horizontal scroll change
   * @param deltaY vertical scroll change
   */
  public void scroll(double deltaX, double deltaY) {
    scrollX += deltaX;
    scrollY += deltaY;
  }

  /** Clears per-frame movement and scroll values while retaining position and enabled state. */
  public void clearFrame() {
    clearMotion();
    clearButtons();
  }

  private void clearMotion() {
    deltaX = deltaY = scrollX = scrollY = 0.0;
  }
}
