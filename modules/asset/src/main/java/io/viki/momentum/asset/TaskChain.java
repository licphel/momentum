package io.viki.momentum.asset;

import java.util.function.Consumer;
import java.util.function.Function;

/**
 * Typed, linear dependency chain. Definition belongs to the loading thread, not workers.
 * Each transformation consumes its predecessor's result; a failure skips its descendants.
 * Do not branch or retain a chain after its task definition returns.
 *
 * @param <T> the type of the value currently produced by this chain
 */
public interface TaskChain<T> {
  /**
   * Adds a transformation that runs on the shared worker pool.
   *
   * @param action the transformation to apply to the preceding result
   * @param <U> the type produced by the transformation
   * @return the extended chain, whose value type is {@code U}
   */
  <U> TaskChain<U> async(Function<? super T, ? extends U> action);

  /**
   * Adds a transformation that runs on the thread driving the queue.
   *
   * @param action the transformation to apply to the preceding result
   * @param <U> the type produced by the transformation
   * @return the extended chain, whose value type is {@code U}
   */
  <U> TaskChain<U> owner(Function<? super T, ? extends U> action);

  /**
   * Adds a terminal consumer that runs on the owner thread and terminates this chain.
   *
   * @param action the consumer of the chain's final result
   */
  void accept(Consumer<? super T> action);
}
