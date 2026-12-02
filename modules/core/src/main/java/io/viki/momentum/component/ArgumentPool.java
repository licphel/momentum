package io.viki.momentum.component;

import io.viki.momentum.util.InternalApi;
import org.jspecify.annotations.Nullable;

import java.util.ArrayDeque;
import java.util.Arrays;
import java.util.HashMap;
import java.util.Map;

/**
 * Thread-local, arity-bucketed pool. Arrays contain no retained domain references after release.
 */
@InternalApi
final class ArgumentPool {
  /** Bound retained memory per thread; unusually large signatures allocate without retention. */
  private static final int MAX_CACHED_ARITY = 16;
  /** Retain enough arrays for nested triggers without keeping unbounded recursion peaks. */
  private static final int MAX_RETAINED_PER_ARITY = 8;
  private static final Object[] EMPTY = new Object[0];
  private static final ThreadLocal<Map<Integer, ArrayDeque<@Nullable Object[]>>> ARRAYS =
      ThreadLocal.withInitial(HashMap::new);

  private ArgumentPool() {
  }

  /**
   * Borrows an argument array with the requested arity from the current thread's pool.
   *
   * @param count the non-negative number of argument slots required
   * @return an exclusively owned array with exactly {@code count} slots
   */
  static @Nullable Object[] acquire(int count) {
    if (count == 0) {
      return EMPTY;
    }
    if (count > MAX_CACHED_ARITY) {
      return new Object[count];
    }
    var bucket = ARRAYS.get().get(count);
    var arguments = bucket == null ? null : bucket.pollFirst();
    return arguments == null ? new Object[count] : arguments;
  }

  /**
   * Clears and returns a previously borrowed argument array to the current thread's pool.
   *
   * @param arguments the array to release after the associated dispatch has completed
   */
  static void release(@Nullable Object[] arguments) {
    Arrays.fill(arguments, null);
    if (arguments.length == 0 || arguments.length > MAX_CACHED_ARITY) {
      return;
    }
    var bucket = ARRAYS.get().computeIfAbsent(arguments.length, ignored -> new ArrayDeque<>());
    if (bucket.size() < MAX_RETAINED_PER_ARITY) {
      bucket.addFirst(arguments);
    }
  }
}
