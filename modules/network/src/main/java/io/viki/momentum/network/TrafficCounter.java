package io.viki.momentum.network;

import io.netty.buffer.ByteBuf;
import io.netty.channel.ChannelDuplexHandler;
import io.netty.channel.ChannelHandlerContext;
import io.netty.channel.ChannelPromise;

/** One event-loop writer; volatile totals may be read by diagnostics on other threads. */
final class TrafficCounter extends ChannelDuplexHandler {
  private volatile long sent;
  private volatile long received;

  long sent() {
    return sent;
  }

  long received() {
    return received;
  }

  @Override
  public void channelRead(ChannelHandlerContext context, Object message) throws Exception {
    if (message instanceof ByteBuf bytes) received += bytes.readableBytes();
    super.channelRead(context, message);
  }

  @Override
  public void write(ChannelHandlerContext context, Object message, ChannelPromise promise) throws Exception {
    if (message instanceof ByteBuf bytes) sent += bytes.readableBytes();
    super.write(context, message, promise);
  }
}
