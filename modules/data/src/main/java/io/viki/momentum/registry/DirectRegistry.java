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

package io.viki.momentum.registry;

import io.viki.momentum.util.Identifier;

import java.util.function.Supplier;

/**
 * A {@link Registry} that evaluates each entry's supplier immediately at
 * registration time.
 *
 * <p>Entries are fully available as soon as {@link #register} returns, and
 * the returned holder is always resolved.
 *
 * @param <T> registry type
 */
public class DirectRegistry<T extends RegistryEntry<?>> extends AbstractRegistry<T> {
  /**
   * Creates a new unfrozen registry.
   *
   * @param key the identifier of this registry
   */
  public DirectRegistry(Identifier key) {
    super(key);
  }

  @Override
  public Holder<T> register(Identifier id, Supplier<? extends T> supplier) {
    return new Holder<>(id, registerValue(id, supplier.get()));
  }
}
