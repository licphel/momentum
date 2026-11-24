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

import io.viki.momentum.input.Action;
import io.viki.momentum.input.InputMapping;

public interface InputAdaptor {
  /** Handles a logical action with access to the complete mapping for this frame. */
  default boolean handleAction(Action action, InputMapping inputs) {
    return onAction(action);
  }

  /** Handles a logical action. Kept as the implementation hook for existing controls. */
  default boolean onAction(Action action) {
    return false;
  }

  /** Handles a pointer move in this element's local coordinates. */
  default boolean handleMouseMove(float x, float y) {
    return onMouseMove(x, y);
  }

  /** Handles a pointer move. Kept as the implementation hook for existing controls. */
  default boolean onMouseMove(float x, float y) {
    return false;
  }

  /** Handles an exact two-axis scroll delta in this element's local context. */
  default boolean handleScroll(double deltaX, double deltaY) {
    return false;
  }

  /** Accepts pointer capture for a drag starting at local coordinates. */
  default boolean handleDragStart(double x, double y) {
    return false;
  }

  /** Releases pointer capture after release, cancellation, or detachment. */
  default void handleDragEnd() {
  }

  /** Handles a drag at local pointer coordinates. */
  default boolean handleDrag(double x, double y) {
    return false;
  }

  default boolean onCharacter(int codepoint) {
    return false;
  }

  default void onPointerEnter() {
  }

  default void onPointerExit() {
  }

  default boolean acceptsFocus() {
    return false;
  }

  default void onFocusChanged(boolean focused) {
  }
}
