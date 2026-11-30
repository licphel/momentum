package io.viki.momentum.gfx.opengl;

import io.viki.momentum.util.perf.Analysis;

import java.nio.ByteBuffer;

import static org.lwjgl.system.MemoryUtil.memAlloc;
import static org.lwjgl.system.MemoryUtil.memFree;

/**
 * One reusable upload command and its exclusively owned native memory.
 * Queue submission publishes producer writes to the GL thread; the cache publishes
 * completion before this command can be borrowed again. Never recycle before run ends.
 */
final class OpenGLBufferUpload implements Runnable, AutoCloseable {
  /** A matrix-sized minimum avoids the previous 64 KiB allocation for tiny uniforms. */
  private static final int MIN_CAPACITY = 64;
  final OpenGLBufferCache cache;
  ByteBuffer bytes;
  int offset;
  boolean replacement;
  // Reset only while holding the owning buffer's submission lock, not when a writer borrows bytes.
  volatile boolean executed;

  OpenGLBufferUpload(OpenGLBufferCache cache, int size) {
    this.cache = cache;
    bytes = memAlloc(capacityFor(size));
  }

  void ensureCapacity(int size) {
    if (size > bytes.capacity()) {
      ByteBuffer larger = memAlloc(capacityFor(size));
      memFree(bytes);
      bytes = larger;
    }
  }

  private static int capacityFor(int size) {
    if (size <= MIN_CAPACITY) {
      return MIN_CAPACITY;
    }
    // Round reusable allocations geometrically without overflowing near Integer.MAX_VALUE.
    return size > (1 << 30) ? size : Integer.highestOneBit(size - 1) << 1;
  }

  @Override
  public void run() {
    executed = true;
    Analysis.start("gl.upload.buffer");
    try {
      cache.buffer.upload(bytes, offset, replacement);
    } finally {
      try {
        Analysis.start("gl.staging.release");
        try {
          cache.release(this);
        } finally {
          Analysis.end("gl.staging.release");
        }
      } finally {
        Analysis.end("gl.upload.buffer");
      }
    }
  }

  /** Frees an idle command's memory. The cache calls this exactly once. */
  @Override
  public void close() {
    memFree(bytes);
  }
}
