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

package io.viki.momentum.event;

import java.lang.reflect.Type;

/**
 * Contract for values published through an {@link EventBus}.
 *
 * <p>Ordinary events may be immutable data carriers. Collection and selection events may retain
 * request-scoped contributions; each event defines its own mutation and thread-ownership rules.
 * {@link EventContext} carries the separate cancellation, phase, and semantic result of a dispatch.
 *
 * <p>Generic events expose their runtime arguments through {@link #eventType()} so subscriptions
 * can distinguish otherwise erased parameterizations. Runtime metadata describes a contract;
 * the event publisher remains responsible for the corresponding payload values.
 *
 * @see EventContext
 * @see EventBus
 */
public interface Event {
  /**
   * Returns the runtime signature used to select compatible event subscriptions.
   *
   * <p>The default exposes the concrete runtime class. Generic events can retain and return an
   * immutable parameterized signature with that same raw class to distinguish their actual arguments.
   * Without explicit arguments, matching uses only what raw classes and declared bounds can prove.
   *
   * <p>The signature must remain immutable and value-equal across publications of the same type.
   * Construct and retain parameterized metadata once so repeated posts can reuse dispatch decisions.
   *
   * @return the concrete class or an immutable runtime signature whose raw type is that class
   */
  default Type eventType() {
    return getClass();
  }
}
