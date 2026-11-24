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

package io.viki.momentum.gfx.shader;

import java.util.function.Consumer;

/**
 * A compiled shader module representing a single programmable stage of the graphics pipeline.
 *
 * <p>A {@code ShaderModule} is the result of compiling GLSL (or other shading
 * language) source code for one stage — vertex, fragment, geometry, or compute. Modules are linked together into a
 * {@link ShaderProgram} before they can be used in a render pipeline.
 *
 * <p>Creation may enqueue compilation. Register {@link #checkCompilationError(Consumer)}
 * to receive the result on the backend execution thread rather than polling before completion.
 *
 * <p><b>Thread safety:</b> the descriptor is immutable. Register checks through the device's
 * supported submission threads; callbacks run on its backend execution thread.
 *
 * @see ShaderModuleDesc
 * @see ShaderProgram
 */
public interface ShaderModule extends AutoCloseable {
  /**
   * Returns the descriptor that was used to create this shader module.
   *
   * @return the immutable shader module descriptor
   */
  ShaderModuleDesc desc();

  /**
   * Reports compilation failure after the queued compilation completes. Successful compilation
   * does not invoke the callback. Each registration is checked once, including late registrations.
   * OpenGL invokes callbacks on its context thread; marshal UI/world changes to their owner thread.
   *
   * @param onError receives stage information and the compiler log
   */
  void checkCompilationError(Consumer<String> onError);

  @Override
  void close();
}
