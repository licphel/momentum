package io.viki.momentum.event;

import java.util.function.Supplier;
import java.util.Objects;
import org.jspecify.annotations.Nullable;

/**
 * Synchronous, dispatch-thread-confined selection of one service for an owner.
 * Higher proposal priorities win; equal priorities retain the first proposal.
 * Resolve after posting. Only the selected factory runs, and the requester owns its result.
 *
 * @param <T> service type
 */
public final class FindServiceEvent<T> implements Event {
  private final Class<T> type;
  private final Object owner;
  private Supplier<? extends T> factory;
  private int priority;
  private boolean substituted;
  private @Nullable T resolved;

  /**
   * Creates a {@code FindServiceEvent}.
   *
   * @param type service type class
   * @param owner service owner
   * @param fallback service fallback
   */
  public FindServiceEvent(Class<T> type, Object owner, Supplier<? extends T> fallback) {
    this.type = type;
    this.owner = owner;
    factory = fallback;
  }

  /**
   * Returns the service type class.
   *
   * @return service type class
   */
  public Class<T> type() {
    return type;
  }

  /**
   * Returns the service owner.
   *
   * @return service owner
   */
  public Object owner() {
    return owner;
  }

  /**
   * Submits a service implementation with a priority.
   *
   * <p>High priority wins, and same priority submissions follows "First-in wins".
   *
   * @param service the service impl
   * @param priority the priority, higher is more preferred
   */
  public void substitute(T service, int priority) {
    substitute(() -> service, priority);
  }

  /**
   * Submits a service implementation with a priority.
   *
   * <p>High priority wins, and same priority submissions follows "First-in wins".
   *
   * @param factory the service impl factory
   * @param priority the priority, higher is more preferred
   */
  public void substitute(Supplier<? extends T> factory, int priority) {
    if (resolved != null) {
      throw new IllegalStateException("Service already resolved: " + type.getName());
    }
    if (!substituted || priority > this.priority) {
      this.factory = factory;
      this.priority = priority;
      substituted = true;
    }
  }

  /**
   * Returns the resolved service.
   *
   * @return the resolved service
   */
  public T service() {
    if (resolved == null) {
      resolved = type.cast(Objects.requireNonNull(factory.get(), "Service factory returned null"));
    }
    return resolved;
  }
}
