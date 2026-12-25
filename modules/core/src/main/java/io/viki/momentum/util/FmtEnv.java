package io.viki.momentum.util;

import org.jspecify.annotations.Nullable;

/**
 * Environment variables used for {@link QuickFmt}.
 * In formatted text, ${X} will be looked up in this environment as "X" itself,
 * and replaced by the env var if present.
 *
 * <p>Shared environments must support concurrent reads.
 *
 * @see QuickFmt
 */
@FunctionalInterface
public interface FmtEnv {
  /** Empty environment. */
  FmtEnv EMPTY = name -> null;

  /**
   * Returns the current value for the complete key, or null to preserve the placeholder.
   *
   * @param name the param name, e.g. ${A:B} will pass a name "A:B"
   * @return the value to format into
   */
  @Nullable Object resolve(String name);
}
