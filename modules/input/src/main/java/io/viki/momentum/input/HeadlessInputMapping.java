package io.viki.momentum.input;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Stores request-local input states without depending on a window or frame simulation.
 * Instances are confined to their owning thread.
 */
public final class HeadlessInputMapping implements InputMapping {
  final Map<Action, Input> inputs = new LinkedHashMap<>();

  HeadlessInputMapping() {
  }

  /**
   * Copies a supported input value into an independent immutable state value.
   *
   * @param input input state to copy
   * @return immutable input state copy
   */
  static Input copy(Input input) {
    return new Snapshot(input.value(),
        input.isDown(),
        input.transitioned(),
        input.repeated(),
        input.released(),
        input.x(),
        input.y(),
        input.deltaX(),
        input.deltaY(),
        input.persistent());
  }

  /**
   * Returns the state associated with an action, or an inert state when it is unset.
   *
   * @param action logical action to query
   * @return stored input state or an inert default state
   */
  @Override
  public Input of(Action action) {
    return inputs.getOrDefault(action, Input.EMPTY);
  }

  /**
   * Associates an input state with an action.
   *
   * @param action logical action to update
   * @param input  state supplied for the action
   * @return this mapping
   */
  HeadlessInputMapping set(Action action, Input input) {
    inputs.put(action, input);
    return this;
  }

  /** Immutable state captured for a headless input mapping. */
  record Snapshot(
      float value,
      boolean isDown,
      boolean transitioned,
      boolean repeated,
      boolean released,
      double x,
      double y,
      double deltaX,
      double deltaY,
      boolean persistent
  ) implements Input {
  }
}
