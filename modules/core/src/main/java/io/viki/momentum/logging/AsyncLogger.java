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

package io.viki.momentum.logging;

import io.viki.momentum.util.multithread.Parallel;

import java.time.LocalDateTime;
import java.util.Queue;
import java.util.concurrent.ConcurrentLinkedQueue;

/**
 * A {@link Logger} that formats on the calling thread but performs output I/O on a dedicated flusher thread.
 *
 * <p>{@code log()} captures the record (level, time, caller, formatted line — all immutable) and enqueues it; the
 * flusher thread drains the queue into the outputs. Caller detection and formatting stay on the calling thread
 * because they depend on the caller's stack; only the I/O moves.
 *
 * <p>Crash safety: {@link #close()} drains remaining records and joins the flusher. A {@link Runtime#addShutdownHook
 * shutdown hook} also drains the queue on JVM exit so a {@code fatal} right before death is not lost — a daemon
 * flusher thread would never get to write it otherwise.
 *
 * <p>This class is thread-safe: any number of threads may log concurrently.
 */
public final class AsyncLogger extends AbstractLogger {
  /** Sentinel enqueued by {@link #flush()}; never handed to outputs. */
  private static final LogRecord BARRIER = new LogRecord(Level.DEBUG, LocalDateTime.of(1970, 1, 1, 0, 0, 0),
      "flush-barrier", "", null, "");
  private final Queue<LogRecord> queue;
  private volatile boolean closed;
  private volatile boolean initialized;

  AsyncLogger(String name) {
    super(name);
    this.queue = new ConcurrentLinkedQueue<>();
    Runtime.getRuntime().addShutdownHook(new Thread(this::close, "momentum-logger-" + name() + "-shutdown"));
  }

  @Override
  protected void dispatch(LogRecord record) {
    if (closed) {
      return;
    }
    queue.add(record);

    if (!initialized) {
      Parallel.registerScheduledTask(1000, drainRemaining());
      initialized = true;
    }
  }

  @Override
  public void flush() {
    drainRemaining().run();
  }

  @Override
  public void close() {
    if (closed) {
      return;
    }
    closed = true;
    drainRemaining().run();
    closeOutputs();
  }

  private Runnable drainRemaining() {
    return () -> {
      LogRecord record;
      while ((record = queue.poll()) != null) {
        if (record != BARRIER) {
          writeToOutputs(record);
        }
      }
      flushOutputs();
    };
  }
}
