package io.viki.momentum.codec;

import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.function.Function;
import java.util.function.Supplier;

/**
 * Represents a complete value, a partial value with diagnostics, or a failure without a value.
 * A value alone does not establish success. Check {@link #error()} before accepting partial
 * data or use {@link #orThrow()} to require a complete result.
 *
 * <p>The result and its diagnostics are immutable. Sharing a result across threads also
 * requires its value to be safe for the intended access.
 *
 * @param <T>   the decoded value type
 * @param value Complete or partial value, or {@code null} when no value could be recovered.
 * @param error Immutable diagnostics in reporting order, or {@code null} on success.
 */
public record DataResult<T>(@Nullable T value, @Nullable List<String> error) {
  /**
   * Creates a result from a value and a snapshot of its diagnostics. An empty diagnostic
   * list indicates success and is exposed as {@code null} by {@link #error()}.
   *
   * @param value the decoded value, possibly partial, or {@code null} if unavailable
   * @param error the diagnostic messages in reporting order, or {@code null} for success
   * @throws NullPointerException if both the value and diagnostics are absent or a message is null
   */
  public DataResult {
    if (error == null || error.isEmpty()) {
      Objects.requireNonNull(value, "A successful decode must supply a value");
      error = null;
    } else {
      error = List.copyOf(error);
    }
  }

  /**
   * Reports a complete value. The result retains the supplied value without copying it.
   *
   * @param <T>   the decoded value type
   * @param value the complete value
   * @return a successful result with no diagnostics
   */
  public static <T> DataResult<T> success(T value) {
    return new DataResult<>(value, null);
  }

  /**
   * Reports a failure with one diagnostic. No partial value is available for further mapping.
   *
   * @param <T>     the expected value type
   * @param message the reason decoding failed
   * @return a failed result without a value
   */
  public static <T> DataResult<T> failure(String message) {
    return new DataResult<>(null, List.of(message));
  }

  /**
   * Runs a decoding operation immediately. A {@link RuntimeException} becomes a diagnostic
   * containing its string representation. Side effects such as buffer reads are retained.
   *
   * @param <T>  the decoded value type
   * @param read the operation to run once
   * @return the complete value on success or a failure without a partial value
   */
  public static <T> DataResult<T> attempt(Supplier<? extends T> read) {
    try {
      return success(read.get());
    } catch (RuntimeException failure) {
      return failure(failure.toString());
    }
  }

  /**
   * Requires a complete result. Any diagnostic disqualifies even an available partial value.
   *
   * @return the successfully decoded value
   * @throws IllegalArgumentException if diagnostics are present, with all messages in reporting order
   */
  public T orThrow() {
    if (error != null) {
      throw new IllegalArgumentException(String.join("; ", error));
    }
    return Objects.requireNonNull(value);
  }

  /**
   * Prepends context to every diagnostic without changing the value. Successful results
   * are returned unchanged.
   *
   * @param path the literal prefix, including any desired separator
   * @return a result with the same value and contextualized diagnostics
   */
  public DataResult<T> prefix(String path) {
    if (error == null) {
      return this;
    }
    return new DataResult<>(value, error.stream().map(reason -> path + reason).toList());
  }

  /**
   * Transforms a complete or partial value while retaining prior diagnostics. A missing value
   * skips the mapper. A runtime exception adds a diagnostic and leaves no mapped value.
   *
   * @param <U>    the target value type
   * @param mapper transforms an available value
   * @return the transformed result with any diagnostics in reporting order
   */
  public <U> DataResult<U> map(Function<? super T, ? extends U> mapper) {
    return flatMap(v -> success(mapper.apply(v)));
  }

  /**
   * Continues decoding from a complete or partial value. Earlier diagnostics precede any
   * reported by the mapper, so a successful continuation cannot erase an earlier failure.
   * A missing value skips the mapper. Runtime exceptions become additional diagnostics.
   *
   * @param <U>    the next value type
   * @param mapper decodes the next result from the available value
   * @return the next value, if available, with all accumulated diagnostics
   */
  public <U> DataResult<U> flatMap(Function<? super T, ? extends DataResult<? extends U>> mapper) {
    if (value == null) {
      return new DataResult<>(null, error);
    }
    DataResult<? extends U> next;
    try {
      next = mapper.apply(value);
    } catch (RuntimeException failure) {
      next = failure(failure.toString());
    }
    if (error == null) {
      return new DataResult<>(next.value(), next.error());
    }
    var errors = new ArrayList<>(error);
    if (next.error() != null) {
      errors.addAll(next.error());
    }
    return new DataResult<>(next.value(), errors);
  }

  /**
   * Returns the available value, which may be partial when diagnostics are present.
   *
   * @return the complete or partial value, or {@code null} if decoding produced no value
   */
  @Override
  public @Nullable T value() {
    return value;
  }

  /**
   * Returns the diagnostics that distinguish a failed or partial result from a success.
   *
   * @return an immutable, nonempty list in reporting order, or {@code null} on success
   */
  @Override
  public @Nullable List<String> error() {
    return error;
  }

  @Override
  public String toString() {
    return "DataResult[" +
        "value=" + value + ", " +
        "error=" + error + ']';
  }
}
