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

package io.viki.momentum.network;

import io.viki.momentum.network.packet.Packet;

import java.util.UUID;

/**
 * A network session representing one endpoint of a client-server connection.
 *
 * <p>On the client side there is a single session that communicates with the server. On the server side there is one
 * session per connected client. Both endpoints of a connection share the same server-assigned identifier, exposed via
 * {@link #id()} and {@link #remoteId()}; the session (and the identifier) only becomes usable once the handshake
 * completes.
 *
 * <p>Sessions are thread-safe: {@link #send(Packet)} may be called from any thread, while lifecycle introspection
 * methods may be called from the main thread without external synchronization.
 *
 * @see ConnectionHost
 * @see ConnectionHost#connections()
 */
public interface Connection {
  /**
   * Returns the identifier assigned to this connection.
   *
   * @return the connection identifier
   */
  UUID id();

  /**
   * Sends a packet through this session.
   *
   * <p>The call returns immediately; the packet is enqueued for asynchronous transmission on the underlying channel.
   *
   * @param packet the packet to send
   */
  void send(Packet packet);

  /**
   * Initiates closing this session. Use {@link #close(Packet)} when a final message must be flushed first.
   */
  void close();

  /**
   * Sends a final packet, then closes after its write completes (including write failure).
   * Asynchronous transports must override this synchronous fallback. Completion means transport flush,
   * not confirmation that the remote application handled the packet. This operation is thread-safe.
   *
   * @param finalPacket final message, subject to the direction restrictions of {@link #send(Packet)}
   */
  default void close(Packet finalPacket) {
    send(finalPacket);
    close();
  }

  /**
   * Reports whether the session is currently able to carry data.
   *
   * @return {@code true} if the session is in the {@link ConnectionState#CONNECTED} state
   */
  boolean isActive();

  /**
   * Returns the current lifecycle state of this connection.
   *
   * @return the current connection state
   */
  ConnectionState state();

  /**
   * Returns the identity of the remote peer.
   *
   * <p>Both endpoints of a connection share the same server-assigned identifier, so by default this returns
   * {@link #id()}. Implementations that track a separate remote identity may override it.
   *
   * @return the shared connection identifier once the handshake completes
   */
  default UUID remoteId() {
    return id();
  }

  /**
   * Returns the last send or receive timestamp in {@link System#currentTimeMillis()} units.
   *
   * @return the timestamp of the most recent activity
   */
  long lastActivityTime();

  /**
   * Encoded transport bytes submitted since connection creation, including framing, excluding TCP/IP.
   *
   * @return sent byte count
   */
  default long sentBytes() {
    return 0L;
  }

  /**
   * Encoded transport bytes received since connection creation. In-process connections have no wire bytes.
   *
   * @return received byte count
   */
  default long receivedBytes() {
    return 0L;
  }
}
