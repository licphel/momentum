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

package io.viki.momentum.gfx.buffer;

import io.viki.momentum.gfx.Device;
import io.viki.momentum.gfx.cmd.Encoder;
import org.jspecify.annotations.Nullable;

import java.nio.ByteBuffer;

/**
 * A GPU buffer holding vertex, index, or uniform data.
 *
 * <p>{@code BufferObject} represents a linear allocation in GPU memory that
 * the CPU can write to and the GPU can read from during draw calls or compute dispatches. The buffer's type —
 * {@code VERTEX}, {@code INDEX}, or {@code UNIFORM} — is declared once at creation time via {@link BufferObjectDesc}.
 *
 * <p><b>Lifecycle:</b>
 * <ol>
 *   <li>Create with {@link Device#getBuffer device.createBuffer(desc)}.
 *   <li>Allocate storage with {@link #allocate(int, byte[])} or upload immediately
 *       with {@link #submit(byte[], int, int)} (which auto-allocates if needed).
 *   <li>Bind the buffer to an {@link Encoder} for drawing.
 *   <li>Update contents each frame with {@link #submit}.
 *   <li>Call {@link #close()} when the buffer is no longer needed.
 * </ol>
 *
 * <p>{@link #replace(ByteBuffer)} explicitly discards previous contents. The backend may replace
 * storage to avoid pending GPU reads. {@link #submit} updates a region; frequency hints do not
 * authorize discarding the remaining contents. Neither operation guarantees a nonblocking upload.
 *
 * <p><b>Thread safety:</b> creation and mutation must happen on the render
 * thread (or be submitted to it via the backend queue). Reading
 * {@link #desc()}, {@link #capacity()}, and {@link #canExpand()} is safe
 * from any thread.
 *
 * @see BufferObjectDesc
 */
public interface BufferObject extends AutoCloseable {
  /**
   * Returns this buffer's lazily created CPU upload cache.
   *
   * <p>The same cache is returned until explicitly closed. Closing this buffer
   * closes its cache, rejects further uploads, and lets accepted uploads finish
   * before releasing their storage. Cache allocation does not allocate GPU storage.
   *
   * @return the cache owned exclusively by this buffer
   * @throws IllegalStateException if this buffer is closed
   */
  BufferCache getOrCreateCache();

  /**
   * Replaces contents by transferring the cache's current write to the backend.
   *
   * <p>Flip the writable buffer before calling. Its remaining range becomes the
   * new contents, with no CPU staging copy. After transfer, the caller must not
   * access that buffer or any of its views. The cache can immediately begin a new
   * write using other storage. Empty replacement discards previous contents too.
   *
   * @param cache this buffer's active cache, with one prepared write
   * @throws IllegalArgumentException if the cache belongs to another buffer or was replaced
   * @throws IllegalStateException if the buffer/cache is closed or no write is prepared
   */
  void replace(BufferCache cache);

  /**
   * Transfers the cache's remaining bytes into a region of this GPU buffer.
   *
   * <p>Ownership transfers as for {@link #replace(BufferCache)}. Empty updates
   * consume and recycle the prepared write without issuing an upload. A backend
   * submission failure after transfer also releases the storage; start a new write
   * to retry. Validation failures before transfer leave the write with the caller.
   *
   * @param cache this buffer's active cache, with one prepared write
   * @param offset nonnegative destination byte offset
   */
  void submit(BufferCache cache, int offset);

  /**
   * Transfers a prepared cache write to destination offset zero.
   *
   * @param cache this buffer's active cache, with one prepared write
   */
  default void submit(BufferCache cache) {
    submit(cache, 0);
  }

  /**
   * Returns the immutable descriptor that was used to create this buffer.
   *
   * @return the buffer's type, frequency, and size hint
   */
  BufferObjectDesc desc();

  /**
   * Returns the current capacity of this buffer in bytes.
   *
   * <p>The capacity may grow beyond the initial allocation if
   * {@link #canExpand()} returns {@code true} and a {@link #submit} call overflows.
   *
   * @return current byte capacity
   */
  int capacity();

  /**
   * Returns whether this buffer automatically expands on {@link #submit}.
   *
   * <p>When {@code true}, an upload that would overflow the current capacity
   * triggers a reallocation before the data is written. The new capacity is at least double the previous size, or
   * exactly the required size if larger.
   *
   * @return {@code true} if the buffer grows automatically
   */
  boolean canExpand();

  /**
   * Allocates (or reallocates) GPU storage for this buffer.
   *
   * <p>Any previous contents are discarded. If {@code data} is non-null,
   * its length must equal {@code capacity} and the bytes are copied into the new allocation; otherwise the storage is
   * left uninitialized.
   *
   * <p>This is a potentially expensive operation — prefer {@link #submit}
   * for incremental updates.
   *
   * @param capacity new size in bytes
   * @param data     initial contents, or {@code null} to leave uninitialized
   */
  void allocate(int capacity, byte @Nullable [] data);

  /**
   * Replaces all contents with the buffer's remaining bytes.
   *
   * <p>Bytes beyond the supplied data become undefined, and the existing capacity
   * may be retained. The buffer position advances as the upload is consumed.
   * The remaining bytes are captured before this method returns, so the caller
   * can immediately reuse its memory. Use {@link #replace(BufferCache)} to transfer
   * backend-owned storage without this snapshot copy.
   *
   * @param data the bytes that become the beginning of the buffer contents
   */
  void replace(ByteBuffer data);

  /**
   * Replaces all contents with the supplied bytes.
   *
   * <p>Bytes beyond the supplied data become undefined.
   *
   * @param data the bytes that become the beginning of the buffer contents
   */
  default void replace(byte[] data) {
    replace(ByteBuffer.wrap(data));
  }

  /**
   * Replaces all contents with the first {@code size} bytes of the supplied array.
   *
   * <p>Bytes beyond the supplied data become undefined.
   *
   * @param data the source bytes
   * @param size the number of source bytes to use
   */
  default void replace(byte[] data, int size) {
    replace(ByteBuffer.wrap(data, 0, size));
  }

  /**
   * Uploads bytes into the buffer at the given offset.
   *
   * <p>If the upload overflows the current capacity and {@link #canExpand()}
   * returns {@code true}, the buffer is transparently reallocated.
   *
   * <p>Use {@link #replace(ByteBuffer)} when previous contents can be discarded.
   *
   * @param data   the bytes to upload.
   * @param offset byte offset within the buffer to start writing
   * @param size   bytes that will be uploaded
   */
  default void submit(byte[] data, int offset, int size) {
    submit(ByteBuffer.wrap(data).slice(0, size), offset);
  }

  /**
   * Uploads bytes into the buffer at the given offset.
   *
   * <p>If the upload overflows the current capacity and {@link #canExpand()}
   * returns {@code true}, the buffer is transparently reallocated.
   *
   * <p>Use {@link #replace(ByteBuffer)} when previous contents can be discarded.
   *
   * @param data   the bytes to upload.
   * @param offset byte offset within the buffer to start writing
   */
  default void submit(byte[] data, int offset) {
    submit(data, offset, data.length);
  }

  /**
   * Uploads bytes starting at offset 0.
   *
   * <p>Equivalent to {@link #submit(byte[], int, int) submit(data, 0)}.
   *
   * @param data the bytes to upload.
   */
  default void submit(byte[] data) {
    submit(data, 0, data.length);
  }

  /**
   * Uploads bytes into the buffer at the given offset.
   *
   * <p>If the upload overflows the current capacity and {@link #canExpand()}
   * returns {@code true}, the buffer is transparently reallocated.
   *
   * <p>Use {@link #replace(ByteBuffer)} when previous contents can be discarded.
   *
   * <p>The remaining bytes are captured before return, and the source position
   * advances to its limit. The caller may immediately modify or release its memory.
   * A cache overload instead transfers storage owned by this buffer.
   *
   * @param memory the bytes to upload.
   * @param offset byte offset within the buffer to start writing
   */
  void submit(ByteBuffer memory, int offset);

  /**
   * Uploads bytes starting at offset 0.
   *
   * <p>Equivalent to {@link #submit(byte[], int, int) submit(data, 0)}.
   *
   * @param memory the bytes to upload.
   */
  default void submit(ByteBuffer memory) {
    submit(memory, 0);
  }

  @Override
  void close();
}
