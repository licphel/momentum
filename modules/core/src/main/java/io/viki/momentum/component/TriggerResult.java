package io.viki.momentum.component;

/**
 * Outcome of one synchronous component response. Immutable and thread-safe.
 */
public enum TriggerResult {
  /** Rejects the operation and stops propagation, including after a cascading success. */
  FAIL,
  /** Declines the operation and continues to the next handler. */
  PASS,
  /** Handles the operation, and propagation continues when cascade is enabled. */
  SUCCESS
}
