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

package io.viki.momentum.input.binding;

import io.viki.momentum.input.Input;

/**
 * Frame-scoped access to physical input state and hierarchical input consumption.
 *
 * <p>The root created by {@link #create()} owns keyboard, mouse, mapped gamepad, and raw joystick
 * state. A child returned by {@link #makeView()} shares those reads but keeps its own acceptance
 * layer, so a UI, gameplay system, or other consumer can claim an input without mutating the
 * device state observed by sibling layers. Acceptance flows from each parent to its descendants.
 *
 * <p>Callers update the root's device state, create views for consumers, and finish the frame with
 * {@link #endFrame()}. Use {@link #clearFrameState()} for transient press, release, and repeat
 * flags; use {@link #clearInputState()} when focus loss or another lifecycle boundary requires all
 * held state to be released. Implementations are confined to their owning input thread.
 *
 * @see InputBindings
 * @see Input
 */
public interface InputSnapshot {
  /** Number of raw joystick slots stored by the root snapshot. */
  int JOYSTICK_SLOTS = 16;

  /**
   * Creates the root snapshot that owns physical device state.
   *
   * @return a new empty root snapshot
   */
  static InputSnapshot create() {
    return new InputSnapshotRoot();
  }

  /**
   * Creates a view whose accept state is local and whose physical state delegates to this snapshot.
   *
   * @return a child snapshot view for the current frame
   */
  InputSnapshot makeView();

  /**
   * Marks an input as handled in this snapshot and its descendant views.
   *
   * @param input input state to mark as handled
   */
  void markAccepted(Input input);

  /**
   * Returns whether this snapshot or one of its ancestors marked the input as handled.
   *
   * @param input input state to query
   * @return whether the input has been accepted in this snapshot chain
   */
  boolean accepted(Input input);

  /** Expires the root snapshot's views and accepted state for the completed frame. */
  void endFrame();

  /**
   * Returns the keyboard state owned by this snapshot.
   *
   * @return current keyboard state
   */
  KeyboardState keyboard();

  /**
   * Returns the mouse state owned by this snapshot.
   *
   * @return current mouse state
   */
  MouseState mouse();

  /**
   * Returns the mapped gamepad state owned by this snapshot.
   *
   * @return current gamepad state
   */
  GamepadState gamepad();

  /**
   * Returns a raw joystick slot.
   *
   * @param slot joystick slot, or {@code -1} for the inert empty slot
   * @return joystick state for the requested slot
   * @throws IllegalArgumentException if the slot is outside the supported range
   */
  JoystickState joystick(int slot);

  /**
   * Returns the raw joystick slot currently selected for bindings.
   *
   * @return active joystick state, or the inert empty state when no slot is active
   */
  JoystickState joystick();

  /**
   * Returns a live view of a keyboard key.
   *
   * @param code key to query
   * @return keyboard key input state
   */
  Input key(KeyCode code);

  /**
   * Returns a live view of a mouse button.
   *
   * @param code button to query
   * @return mouse button input state
   */
  Input button(MouseButton code);

  /**
   * Returns a live view of a mapped gamepad button.
   *
   * @param code button to query
   * @return gamepad button input state
   */
  Input button(GamepadButton code);

  /**
   * Returns a live view of a raw joystick button.
   *
   * @param slot joystick slot containing the button
   * @param index button index within the slot
   * @return joystick button input state
   * @throws IllegalArgumentException if the slot is not an active slot or the index is negative
   */
  Input button(int slot, int index);

  /**
   * Selects the raw joystick slot for future binding reads.
   *
   * @param slot joystick slot, or {@code -1} to select no raw joystick
   * @throws IllegalArgumentException if the slot is outside the supported range
   */
  void selectJoystick(int slot);

  /**
   * Returns the raw joystick slot selected for future use.
   *
   * @return selected slot, or {@code -1} when no slot is selected
   */
  int selectedJoystick();

  /**
   * Returns the raw joystick slot currently used by bindings.
   *
   * @return active slot, or {@code -1} when no raw joystick is active
   */
  int activeJoystick();

  /**
   * Sets the raw joystick slot used by bindings.
   *
   * @param slot joystick slot, or {@code -1} to disable raw joystick input
   * @throws IllegalArgumentException if the slot is outside the supported range
   */
  void setActiveJoystick(int slot);

  /** Clears transient state at the root; views delegate to their parent. */
  void clearFrameState();

  /** Clears device state at the root; views delegate to their parent. */
  void clearInputState();

  /**
   * Clears input state when the owning window loses focus.
   *
   * @param focused whether the owning input window is focused
   */
  void onFocusChange(boolean focused);
}
