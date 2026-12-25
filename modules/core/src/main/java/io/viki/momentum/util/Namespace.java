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

package io.viki.momentum.util;

import io.viki.momentum.logging.Log;
import io.viki.momentum.logging.Logger;

import java.util.concurrent.ConcurrentHashMap;

/**
 * A namespace that uniquely identifies a mod or resource origin.
 *
 * <p>Namespaces are interned — {@link #of(String)} returns the same instance for
 * equal names. Valid namespace names consist of alphanumeric characters plus {@code :_/$.-}
 *
 * <p>The process-wide fallback initially uses {@link #UNKNOWN}. Applications may
 * replace it during startup with {@link #setFallback(Namespace)}. Changing it
 * affects future parsing only, not existing identifiers.
 *
 * <p>Instances are safe to use as map keys and compare by identity after interning.
 *
 * @see Identifier
 */
public final class Namespace {
  private static final Logger LOGGER = Log.getLogger();
  private static final ConcurrentHashMap<String, Namespace> CACHE = new ConcurrentHashMap<>();
  private static volatile Namespace fallback;
  /** Fallback namespace used when no specific namespace is known. */
  public static final Namespace UNKNOWN = of("unknown");
  /**
   * Strict mode disables implicit fallbacks and unknown namespace.
   * We recommend to always turn on it, and maybe soon functions of fallback namespaces will be removed.
   */
  public static boolean useStrictMode = true;

  static {
    fallback = UNKNOWN;
  }

  private final String name;

  private Namespace(String name) {
    this.name = name;
  }

  /**
   * Returns the current process-wide default namespace; safe across threads.
   *
   * @return the default fallback namespace
   */
  public static Namespace fallback() {
    return fallback;
  }

  /**
   * Sets the default for future unqualified identifier parsing. Set this during
   * application startup, before loading configuration; existing keys are unchanged.
   *
   * @param namespace fallback namespace to set
   */
  public static void setFallback(Namespace namespace) {
    fallback = namespace;
    if (!useStrictMode) {
      LOGGER.warn("Fallback namespace causes ambiguous semantic. Consider move to explicit declarations.");
    }
  }

  /**
   * Returns {@code true} if the given string is a valid namespace name.
   *
   * <p>Valid characters are ASCII alphanumerics and {@code :_/$.-}, whitespace included.
   *
   * @param name the candidate name
   * @return {@code true} if valid
   */
  public static boolean validate(String name) {
    for (int i = 0; i < name.length(); i++) {
      char ch = name.charAt(i);
      if (ch >= '0' && ch <= '9') {
        continue;
      }
      if (ch >= 'a' && ch <= 'z') {
        continue;
      }
      if (ch >= 'A' && ch <= 'Z') {
        continue;
      }
      if (":_/$.- ".indexOf(ch) >= 0) {
        continue;
      }
      return false;
    }
    return true;
  }

  /**
   * Returns an interned namespace with the given name.
   *
   * @param name the namespace name; empty selects {@link #fallback()}
   * @return the namespace
   * @throws IllegalArgumentException if the name is blank or invalid
   */
  public static Namespace of(String name) {
    if (name.isEmpty()) {
      return fallback;
    }
    if (name.isBlank()) {
      throw new IllegalArgumentException("Namespace name must not be blank");
    }
    if (!validate(name)) {
      throw new IllegalArgumentException("Invalid namespace name: '" + name + "'");
    }
    return CACHE.computeIfAbsent(name, Namespace::new);
  }

  /**
   * Returns the namespace name.
   *
   * @return the name
   */
  public String name() {
    return name;
  }

  /**
   * Creates an identifier with this namespace and the given path.
   *
   * @param path the resource path
   * @return a new identifier
   */
  public Identifier resolve(String path) {
    return new Identifier(this, path);
  }

  @Override
  public int hashCode() {
    return name.hashCode();
  }

  @Override
  public boolean equals(Object obj) {
    return obj instanceof Namespace other && name.equals(other.name);
  }

  @Override
  public String toString() {
    return name;
  }
}
