package io.viki.momentum.gfx.opengl;

import io.viki.momentum.gfx.buffer.BufferCache;
import org.jspecify.annotations.Nullable;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.ArrayDeque;

/**
 * Per-buffer upload storage and command pool. Recycling and state changes are
 * synchronized; the producer exclusively owns bytes between beginWrite and transfer.
 * Acquisition/recycling is amortized O(1), excluding native allocation and copying.
 * Completed storage is retained at its usage high-water mark until explicit close;
 * per-frame bursts must not cause eviction and reallocation on the next frame.
 */
final class OpenGLBufferCache implements BufferCache {
  final OpenGLBufferObject buffer;
  private final ArrayDeque<OpenGLBufferUpload> available = new ArrayDeque<>();
  private @Nullable OpenGLBufferUpload writing;
  private boolean closed;

  OpenGLBufferCache(OpenGLBufferObject buffer) {
    this.buffer = buffer;
  }

  @Override
  public synchronized ByteBuffer beginWrite(int size) {
    requireOpen();
    if (size < 0) {
      throw new IllegalArgumentException("Negative buffer cache write size: " + size);
    }
    if (writing != null) {
      throw new IllegalStateException("Submit or cancel the previous buffer cache write first");
    }
    writing = acquire(size);
    return writing.bytes;
  }

  // Snapshot uploads borrow independently, so they cannot overwrite a prepared cache write.
  synchronized OpenGLBufferUpload copy(ByteBuffer source) {
    requireOpen();
    OpenGLBufferUpload upload = acquire(source.remaining());
    try {
      upload.bytes.put(source);
      upload.bytes.flip();
      return upload;
    } catch (RuntimeException | Error failure) {
      release(upload);
      throw failure;
    }
  }

  synchronized OpenGLBufferUpload take() {
    requireOpen();
    if (writing == null) {
      throw new IllegalStateException("No buffer cache write is ready for submission");
    }
    OpenGLBufferUpload upload = writing;
    writing = null;
    return upload;
  }

  synchronized boolean isClosed() {
    return closed;
  }

  @Override
  public synchronized void cancelWrite() {
    if (writing != null) {
      OpenGLBufferUpload upload = writing;
      writing = null;
      release(upload);
    }
  }

  private OpenGLBufferUpload acquire(int size) {
    OpenGLBufferUpload upload = available.pollFirst();
    if (upload == null) {
      upload = new OpenGLBufferUpload(this, size);
    } else {
      try {
        upload.ensureCapacity(size);
      } catch (RuntimeException | Error failure) {
        upload.close();
        throw failure;
      }
    }
    upload.bytes.clear();
    upload.bytes.limit(size);
    upload.bytes.order(ByteOrder.nativeOrder());
    return upload;
  }

  // Called only after the GL upload no longer reads CPU memory, or on cancellation/rejection.
  synchronized void release(OpenGLBufferUpload upload) {
    if (closed) {
      upload.close();
      return;
    }
    available.addLast(upload);
  }

  @Override
  public synchronized void close() {
    if (closed) {
      return;
    }
    closed = true;
    cancelWrite();
    OpenGLBufferUpload upload;
    while ((upload = available.pollFirst()) != null) {
      upload.close();
    }
    // Detached commands keep this cache alive and free their own bytes on completion.
  }

  private void requireOpen() {
    if (closed) {
      throw new IllegalStateException("Buffer cache is closed");
    }
  }
}
