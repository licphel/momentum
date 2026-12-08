package io.viki.momentum.asset;

import java.util.concurrent.Callable;

/**
 * Declarative task definition, confined to the queue's definition callback.
 * Each method registers an independent chain that the owning {@link TaskQueue} advances later.
 */
public interface TaskPlan {
  /**
   * Starts a chain whose first action runs on the shared worker pool.
   *
   * @param action the first action in the chain
   * @param <T> the type produced by the action
   * @return the chain receiving the action's result
   */
  <T> TaskChain<T> async(Callable<T> action);

  /**
   * Starts a chain whose first action runs on the thread driving the queue.
   *
   * @param action the first action in the chain
   * @param <T> the type produced by the action
   * @return the chain receiving the action's result
   */
  <T> TaskChain<T> owner(Callable<T> action);

  /**
   * Registers a single owner-thread action as a complete chain.
   *
   * @param action the action to run on the owner thread
   */
  void accept(Runnable action);
}
