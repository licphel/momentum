package io.viki.momentum.gfx.buffer;

import java.nio.ByteBuffer;

/**
 * Reusable CPU upload storage owned by one {@link BufferObject}.
 *
 * <p>Begin a write, fill the returned buffer, flip it, then pass this cache to
 * {@link BufferObject#replace(BufferCache)} or {@link BufferObject#submit(BufferCache, int)}.
 * Submission transfers the remaining bytes to the backend without a staging copy.
 * The returned buffer and all of its views become inaccessible to the caller at
 * submission or cancellation; retaining a reference does not extend their lifetime.
 *
 * <p>Completed uploads return their storage for reuse. Another write can begin
 * while previous uploads are pending, using different storage. A cache never waits
 * for queued uploads merely to obtain writable space. Completed storage stays
 * available until explicit close; memory usage follows the peak outstanding writes
 * and their capacities. Pending uploads retain their storage until consumption.
 *
 * <p>The owner closes this cache automatically. Explicit close also releases idle
 * storage and cancels an unfinished write, while pending uploads remain valid until
 * completion. Closing is terminal for this cache; an open owner can create another
 * cache through {@link BufferObject#getOrCreateCache()}.
 *
 * <p>One producer owns the complete begin/write/submit sequence. Callers must
 * coordinate close with direct writes. Backend completion may run concurrently;
 * implementations synchronize storage recycling, not access through a returned buffer.
 */
public interface BufferCache extends AutoCloseable {
  /**
   * Starts one upload without initializing its contents.
   *
   * @param size writable byte count, including zero for an empty upload
   * @return direct buffer in native byte order, positioned at zero with limit {@code size}
   * @throws IllegalArgumentException if {@code size} is negative
   * @throws IllegalStateException if closed or another write has not been submitted or canceled
   */
  ByteBuffer beginWrite(int size);

  /**
   * Cancels the current write; does nothing when there is no unfinished write.
   */
  void cancelWrite();

  /**
   * Releases owned idle storage and cancels an unfinished write. Repeated close is harmless.
   */
  @Override
  void close();
}
