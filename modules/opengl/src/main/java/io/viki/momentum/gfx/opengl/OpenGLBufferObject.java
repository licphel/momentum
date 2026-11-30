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

package io.viki.momentum.gfx.opengl;

import io.viki.momentum.gfx.GraphicsMetrics;
import io.viki.momentum.gfx.buffer.BufferCache;
import io.viki.momentum.gfx.buffer.BufferFrequency;
import io.viki.momentum.gfx.buffer.BufferObject;
import io.viki.momentum.gfx.buffer.BufferObjectDesc;
import io.viki.momentum.gfx.buffer.BufferUsage;
import io.viki.momentum.util.Handle;
import io.viki.momentum.util.InternalApi;
import org.jspecify.annotations.Nullable;

import java.nio.ByteBuffer;

import static org.lwjgl.opengl.GL33.*;

/**
 * OpenGL buffer object implementation supporting vertex, index, and uniform buffer usage.
 *
 * <p>Every buffer has a target ({@code GL_ARRAY_BUFFER}, {@code GL_ELEMENT_ARRAY_BUFFER},
 * or {@code GL_UNIFORM_BUFFER}) and a usage hint derived from its {@link BufferFrequency}. All GL calls are enqueued
 * via {@link OpenGLDevice#submit(Runnable)} for execution on the render thread.
 *
 * <p>{@link #replace(ByteBuffer)} replaces storage with {@code glBufferData}. Partial
 * {@link #submit(ByteBuffer, int)} updates use {@code glBufferSubData}; update frequency is only
 * a driver hint and does not imply that previous contents can be discarded.
 *
 * <p><b>Auto-expansion:</b> {@link #canExpand()} always returns {@code true}.
 * If a {@link #submit} would overflow the current capacity, the buffer is transparently reallocated to at least double
 * the previous size.
 *
 * <p><b>Thread safety:</b> creation, mutation ({@link #allocate}, {@link #submit}),
 * and {@link #close()} submit work to the render thread and are safe to call from any thread. Reads ({@link #desc()},
 * {@link #capacity()}) reflect executed work. A cache write sequence has one producer,
 * coordinated with close. Submitted cache memory remains alive until the upload finishes.
 */
@InternalApi
public final class OpenGLBufferObject implements BufferObject, Handle {
  private final OpenGLDevice ctx;
  private final BufferObjectDesc desc;
  private final int target;
  private final int hint;
  private @Nullable OpenGLBufferCache uploadCache;
  private boolean closed;

  /**
   * The active GL buffer handle (0 until the render thread creates it).
   */
  int handle = 0;
  private volatile int capacity = 0;

  /**
   * Creates a new OpenGL buffer.
   *
   * <p>The GL handle is allocated asynchronously on the render thread.
   *
   * @param ctx  the GL context that owns this buffer
   * @param desc the buffer type, frequency, and initial-size hint
   */
  OpenGLBufferObject(OpenGLDevice ctx, BufferObjectDesc desc) {
    this.ctx = ctx;
    this.desc = desc;
    target = OpenGLUtils.bufferTarget(desc.type());
    boolean gpuWrite = (desc.usage() & BufferUsage.GPU_WRITE) != 0;
    hint = OpenGLUtils.bufferUsage(desc.frequency(), gpuWrite);
    ctx.submit(() -> handle = glGenBuffers());
  }

  @Override
  public BufferObjectDesc desc() {
    return desc;
  }

  @Override
  public int capacity() {
    return capacity;
  }

  @Override
  public boolean canExpand() {
    return true;
  }

  @Override
  public synchronized BufferCache getOrCreateCache() {
    requireOpen();
    if (uploadCache == null || uploadCache.isClosed()) {
      uploadCache = new OpenGLBufferCache(this);
    }
    return uploadCache;
  }

  @Override
  public synchronized void allocate(int cap, byte @Nullable [] data) {
    requireOpen();
    if (cap < 0) {
      throw new IllegalArgumentException("Negative GPU buffer capacity: " + cap);
    }
    if (data != null && data.length == cap) {
      // Capture initial bytes now, just like submit; callers may reuse their array immediately.
      replace(ByteBuffer.wrap(data));
      return;
    }
    ctx.submit(() -> {
      ctx.cache.bindBuffer(target, handle);
      glBufferData(target, cap, hint);
      capacity = cap;
    });
  }

  @Override
  public synchronized void submit(ByteBuffer memory, int offset) {
    queueCopy(memory, offset, false);
  }

  @Override
  public synchronized void replace(ByteBuffer memory) {
    queueCopy(memory, 0, true);
  }

  @Override
  public synchronized void submit(BufferCache cache, int offset) {
    queueCache(cache, offset, false);
  }

  @Override
  public synchronized void replace(BufferCache cache) {
    queueCache(cache, 0, true);
  }

  private void queueCopy(ByteBuffer memory, int offset, boolean replacement) {
    requireOpen();
    checkOffset(offset);
    if (!memory.hasRemaining() && !replacement) {
      return;
    }
    OpenGLBufferCache cache = (OpenGLBufferCache) getOrCreateCache();
    queueUpload(cache.copy(memory), offset, replacement);
  }

  private void queueCache(BufferCache cache, int offset, boolean replacement) {
    requireOpen();
    checkOffset(offset);
    if (cache != uploadCache) {
      throw new IllegalArgumentException("Upload cache must be the current cache of this GPU buffer");
    }
    OpenGLBufferUpload upload = ((OpenGLBufferCache) cache).take();
    if (!upload.bytes.hasRemaining() && !replacement) {
      upload.cache.release(upload);
      return;
    }
    queueUpload(upload, offset, replacement);
  }

  private void queueUpload(OpenGLBufferUpload upload, int offset, boolean replacement) {
    upload.offset = offset;
    upload.replacement = replacement;
    upload.executed = false;
    try {
      ctx.submit(upload);
    } catch (RuntimeException | Error failure) {
      // submit may execute inline on the GL thread. run already recycles in that case.
      if (!upload.executed) {
        upload.cache.release(upload);
      }
      throw failure;
    }
  }

  private static void checkOffset(int offset) {
    if (offset < 0) {
      throw new IllegalArgumentException("Negative GPU buffer upload offset: " + offset);
    }
  }

  private void requireOpen() {
    if (closed) {
      throw new IllegalStateException("GPU buffer is closed");
    }
  }

  // GL-thread only. Cache bytes remain exclusively owned by the command through this call.
  @SuppressWarnings("all") // Synchornized here
  void upload(ByteBuffer bytes, int offset, boolean replacement) {
    ctx.cache.bindBuffer(target, handle);
    int size = bytes.remaining();
    if (replacement) {
      glBufferData(target, bytes, hint);
      capacity = size;
    } else {
      int needed = Math.addExact(offset, size);
      if (needed > capacity) {
        capacity = (int) Math.max(needed, Math.min(Integer.MAX_VALUE, (long) capacity * 2));
        glBufferData(target, capacity, hint);
      }
      glBufferSubData(target, offset, bytes);
    }
    GraphicsMetrics.recordBufferUpload(size);
  }

  @Override
  public synchronized void close() {
    if (closed) {
      return;
    }
    closed = true;
    if (uploadCache != null) {
      uploadCache.close();
    }
    // Prior commands still own their bytes. Queue deletion behind them, even though
    // the cache is already closed to new writes and will free returns instead of retaining them.
    ctx.submit(() -> {
      if (handle != 0) {
        ctx.vaos.invalidateBuffer(handle);
        glDeleteBuffers(handle);
        ctx.cache.invalidateBuffer(handle);
      }
      handle = 0;
      capacity = 0;
    });
  }

  @Override
  public int handle(int slot) {
    return slot == 0 ? handle : target;
  }
}
