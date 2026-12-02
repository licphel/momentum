package io.viki.momentum.component;

import java.io.Serial;

/**
 * Wraps a checked handler exception. Runtime exceptions and errors propagate unchanged.
 */
public final class ComponentInvocationException extends RuntimeException {
  @Serial
  private static final long serialVersionUID = 2026120200L;

  /**
   * Creates an exception describing a checked failure from a component handler.
   *
   * @param trigger the trigger whose handler failed
   * @param cause   the checked failure raised by that handler
   */
  ComponentInvocationException(Trigger trigger, Throwable cause) {
    super("Component handler failed for trigger " + trigger, cause);
  }
}
