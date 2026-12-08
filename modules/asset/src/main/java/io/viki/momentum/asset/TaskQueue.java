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
package io.viki.momentum.asset;

import io.viki.momentum.util.multithread.Parallel;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.PriorityQueue;
import java.util.concurrent.*;
import java.util.function.Consumer;
import java.util.function.Function;

/**
 * Priority-ordered publication of dependent chains with bounded worker look-ahead.
 * Definition, advancement and close belong to one owner thread; workers only compute values.
 * Chains retain their window reservation until consumed, including between owner/worker stages,
 * so later completed results cannot starve an earlier chain's next dependency.
 * Async values must be heap-managed and safe to discard on cancellation. Owner-thread resource
 * creation and publication should be consecutive owner stages, executed without an intervening poll.
 * Cancellation never guesses whether a returned object should be closed. Resources handed to a
 * consumer, including exceptional consumers, remain that consumer's responsibility.
 * Queue operations are not thread-safe. Scheduling costs O(log N) per admitted chain.
 */
public final class TaskQueue implements AutoCloseable {
  private static final Comparator<Task> ORDER = Comparator.comparingInt((Task task) -> task.priority)
      .thenComparingLong(task -> task.sequence);
  private static final Comparator<ChainState> CHAIN_ORDER = Comparator
      .comparing((ChainState chain) -> chain.task, ORDER).thenComparingInt(chain -> chain.index);
  private final PriorityQueue<Task> pending = new PriorityQueue<>(ORDER);
  private final PriorityQueue<Task> active = new PriorityQueue<>(ORDER);
  private final PriorityQueue<ChainState> waiting = new PriorityQueue<>(CHAIN_ORDER);
  private final PriorityQueue<ChainState> preparations = new PriorityQueue<>(CHAIN_ORDER);
  private final int parallelism;
  private int outstanding;
  private long nextSequence;
  private boolean started;
  private boolean closed;

  /**
   * Creates a queue with worker parallelism based on the available CPU concurrency.
   */
  public TaskQueue() {
    this(Parallel.CPU_CONCURRENCY * 2);
  }

  /**
   * Creates a queue with the specified worker parallelism.
   * The window bounds running chains and completed-but-unpublished results together.
   *
   * @param parallelism the maximum number of admitted worker stages
   * @throws IllegalArgumentException if {@code parallelism} is less than one
   */
  public TaskQueue(int parallelism) {
    if (parallelism < 1) {
      throw new IllegalArgumentException("Preparation parallelism must be positive");
    }
    this.parallelism = parallelism;
  }

  /**
   * Returns the maximum number of worker stages that may be admitted at once.
   *
   * @return the worker parallelism limit
   */
  public int parallelism() {
    return parallelism;
  }

  /**
   * Enqueues a priority-ordered task definition with default failure propagation.
   * The first failure is rethrown when the completion callback is published.
   *
   * @param priority the ordering priority, with lower values published first
   * @param definition the callback that declares the task's chains
   * @throws IllegalStateException if this queue has been closed
   */
  public void enqueue(int priority, Consumer<TaskPlan> definition) {
    enqueue(priority, definition, failures -> {
      if (!failures.isEmpty()) {
        Throwable failure = failures.get(0);
        if (failure instanceof RuntimeException runtime) {
          throw runtime;
        }
        throw new CompletionException(failure);
      }
    });
  }

  /**
   * Defines chains immediately; independent chains survive each other's failures.
   * The completion callback receives an immutable list of failures after all chains finish.
   *
   * @param priority the ordering priority, with lower values published first
   * @param definition the callback that declares the task's chains
   * @param completed the callback invoked with failures after the task finishes
   * @throws IllegalStateException if this queue has been closed
   */
  public void enqueue(int priority, Consumer<TaskPlan> definition, Consumer<List<Throwable>> completed) {
    if (closed) {
      throw new IllegalStateException("Asset task queue is closed");
    }
    Task task = new Task(priority, nextSequence++, completed);
    try {
      definition.accept(new Plan(task));
      pending.add(task);
    } finally {
      task.defined = true;
    }
  }

  /**
   * Advances ready work without waiting.
   * Consecutive owner stages commit in the same call.
   *
   * @return {@code true} if a task advanced or completed, or {@code false} if no ready work exists
   */
  public boolean next() {
    if (closed) {
      return false;
    }
    started = true;
    if (active.isEmpty()) {
      active.addAll(pending);
      pending.clear();
      for (Task task : active) {
        waiting.addAll(task.chains);
      }
    }
    startPreparations();
    Task task = active.peek();
    if (task == null) {
      return false;
    }
    if (task.cursor < task.chains.size()) {
      ChainState chain = task.chains.get(task.cursor);
      if (!chain.admitted) {
        return false;
      }
      Node node = chain.nodes.get(chain.cursor);
      if (node.parallel && (chain.future == null || !chain.future.isDone())) {
        return false;
      }
      try {
        if (node.parallel) {
          chain.value = chain.future.get();
          chain.future = null;
          chain.cursor++;
        }
        while (chain.cursor < chain.nodes.size() && !chain.nodes.get(chain.cursor).parallel) {
          chain.value = chain.nodes.get(chain.cursor).action.apply(chain.value);
          if (closed) {
            return true;
          }
          chain.cursor++;
        }
      } catch (Exception error) {
        task.failures.add((error instanceof CompletionException || error instanceof ExecutionException)
            && error.getCause() != null
            ? error.getCause() : error);
        chain.cursor = chain.nodes.size();
        chain.future = null;
      }
      if (closed) {
        return true;
      }
      if (chain.cursor == chain.nodes.size()) {
        chain.value = null;
        if (chain.parallel) {
          outstanding--;
        }
        task.cursor++;
      } else {
        preparations.add(chain);
      }
    }
    if (task.cursor == task.chains.size()) {
      active.remove();
      task.completed.accept(List.copyOf(task.failures));
    }
    startPreparations();
    return true;
  }

  /**
   * Reports whether this queue is closed or has started and has no pending or active tasks.
   *
   * @return {@code true} when no further queued task remains, or when the queue is closed
   */
  public boolean done() {
    return closed || started && size() == 0;
  }

  /**
   * Returns the number of pending and active tasks.
   *
   * @return the number of queued tasks
   */
  public int size() {
    return pending.size() + active.size();
  }

  private void startPreparations() {
    while (!waiting.isEmpty() && (!waiting.peek().parallel || outstanding < parallelism)) {
      ChainState chain = waiting.remove();
      chain.admitted = true;
      if (chain.parallel) {
        outstanding++;
      }
      if (chain.nodes.get(0).parallel) {
        preparations.add(chain);
      }
    }
    while (!preparations.isEmpty()) {
      ChainState chain = preparations.remove();
      Node node = chain.nodes.get(chain.cursor);
      @Nullable Object value = chain.value;
      try {
        FutureTask<@Nullable Object> future = new FutureTask<>(() -> node.action.apply(value));
        Parallel.cpu().execute(future);
        chain.future = future;
        chain.value = null;
      } catch (RejectedExecutionException error) {
        preparations.add(chain);
        break;
      }
    }
  }

  /** Cancels chains, releases retained values, and leaves the shared executor alive. */
  @Override
  public void close() {
    closed = true;
    for (Task task : active) {
      for (ChainState chain : task.chains) {
        if (chain.future != null) {
          chain.future.cancel(true);
          chain.future = null;
        }
        chain.value = null;
      }
    }
    pending.clear();
    active.clear();
    waiting.clear();
    preparations.clear();
    outstanding = 0;
  }

  @FunctionalInterface
  private interface Operation {
    @Nullable Object apply(@Nullable Object value) throws Exception;
  }

  private record Plan(Task task) implements TaskPlan {

    @Override
      public <T> TaskChain<T> async(Callable<T> action) {
        return start(action, true);
      }

      @Override
      public <T> TaskChain<T> owner(Callable<T> action) {
        return start(action, false);
      }

      @Override
      public void accept(Runnable action) {
        owner(() -> {
          action.run();
          return Boolean.TRUE;
        });
      }

      private <T> TaskChain<T> start(Callable<T> action, boolean parallel) {
        if (task.defined) {
          throw new IllegalStateException("Task definition has ended");
        }
        ChainState chain = new ChainState(task, task.chains.size());
        chain.parallel = parallel;
        chain.nodes.add(new Node(ignored -> action.call(), parallel));
        task.chains.add(chain);
        return new Chain<>(chain);
      }
    }

  private static final class Chain<T> implements TaskChain<T> {
    private final ChainState state;
    private final int tail;

    private Chain(ChainState state) {
      this.state = state;
      tail = state.nodes.size();
    }

    @Override
    public <U> TaskChain<U> async(Function<? super T, ? extends U> action) {
      return append(action, true);
    }

    @Override
    public <U> TaskChain<U> owner(Function<? super T, ? extends U> action) {
      return append(action, false);
    }

    @Override
    public void accept(Consumer<? super T> action) {
      owner(value -> {
        action.accept(value);
        return Boolean.TRUE;
      });
      state.terminated = true;
    }

    @SuppressWarnings("unchecked")
    private <U> TaskChain<U> append(Function<? super T, ? extends U> action, boolean parallel) {
      if (state.task.defined || state.terminated || tail != state.nodes.size()) {
        throw new IllegalStateException("Task chains are linear and confined to their definition callback");
      }
      state.nodes.add(new Node(value -> action.apply((T) value), parallel));
      state.parallel |= parallel;
      return new Chain<>(state);
    }
  }

  private record Node(Operation action, boolean parallel) {
  }

  private static final class ChainState {
    final Task task;
    final int index;
    final List<Node> nodes = new ArrayList<>();
    @Nullable Object value;
    @Nullable FutureTask<@Nullable Object> future;
    int cursor;
    boolean admitted;
    boolean terminated;
    boolean parallel;

    private ChainState(Task task, int index) {
      this.task = task;
      this.index = index;
    }
  }

  private static final class Task {
    final int priority;
    final long sequence;
    final List<ChainState> chains = new ArrayList<>();
    final List<Throwable> failures = new ArrayList<>();
    final Consumer<List<Throwable>> completed;
    int cursor;
    boolean defined;

    private Task(int priority, long sequence, Consumer<List<Throwable>> completed) {
      this.priority = priority;
      this.sequence = sequence;
      this.completed = completed;
    }
  }
}
