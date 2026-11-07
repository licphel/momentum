package io.viki.momentum.input.binding;

import io.viki.momentum.input.Input;
import io.viki.momentum.util.InternalApi;
import it.unimi.dsi.fastutil.objects.Object2BooleanMap;
import it.unimi.dsi.fastutil.objects.Object2BooleanOpenHashMap;

/** A per-layer accepted-input map over a parent snapshot. */
@InternalApi
final class InputSnapshotView implements InputSnapshot {
  private final InputSnapshot parent;
  private final InputSnapshotRoot root;
  private final Object2BooleanMap<Input> accepted = new Object2BooleanOpenHashMap<>();

  InputSnapshotView(InputSnapshot parent, InputSnapshotRoot root) {
    this.parent = parent;
    this.root = root;
  }

  @Override
  public InputSnapshot makeView() {
    return root.makeView(this);
  }

  @Override
  public void markAccepted(Input input) {
    accepted.put(input, true);
  }

  @Override
  public boolean accepted(Input input) {
    return accepted.containsKey(input) || parent.accepted(input);
  }

  @Override
  public void endFrame() {
    root.endFrame();
  }

  @Override
  public KeyboardState keyboard() {
    return parent.keyboard();
  }

  @Override
  public MouseState mouse() {
    return parent.mouse();
  }

  @Override
  public GamepadState gamepad() {
    return parent.gamepad();
  }

  @Override
  public JoystickState joystick(int slot) {
    return parent.joystick(slot);
  }

  @Override
  public JoystickState joystick() {
    return parent.joystick();
  }

  @Override
  public Input key(KeyCode code) {
    return parent.key(code);
  }

  @Override
  public Input button(MouseButton code) {
    return parent.button(code);
  }

  @Override
  public Input button(GamepadButton code) {
    return parent.button(code);
  }

  @Override
  public Input button(int slot, int index) {
    return parent.button(slot, index);
  }

  @Override
  public void selectJoystick(int slot) {
    parent.selectJoystick(slot);
  }

  @Override
  public int selectedJoystick() {
    return parent.selectedJoystick();
  }

  @Override
  public int activeJoystick() {
    return parent.activeJoystick();
  }

  @Override
  public void setActiveJoystick(int slot) {
    parent.setActiveJoystick(slot);
  }

  @Override
  public void clearFrameState() {
    parent.clearFrameState();
  }

  @Override
  public void clearInputState() {
    parent.clearInputState();
  }

  @Override
  public void onFocusChange(boolean focused) {
    parent.onFocusChange(focused);
  }

  void expire() {
    accepted.clear();
  }
}
