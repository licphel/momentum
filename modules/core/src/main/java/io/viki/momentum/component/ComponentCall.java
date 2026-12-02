package io.viki.momentum.component;

import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodType;

/**
 * One pre-adapted entry in a definition's immutable trigger plan.
 */
record ComponentCall(MethodHandle handler, boolean cascade) {
  /**
   * Validates a pre-adapted component handler.
   *
   * @param handler a method handle accepting {@code Object[]} and returning {@link TriggerResult}
   * @param cascade whether a successful result permits later handlers to run
   * @throws IllegalArgumentException if the handler has another method type
   */
  ComponentCall {
    if (!handler.type().equals(MethodType.methodType(TriggerResult.class, Object[].class))) {
      throw new IllegalArgumentException("Component call requires a TriggerResult(Object[]) adapter: " + handler.type());
    }
  }
}
