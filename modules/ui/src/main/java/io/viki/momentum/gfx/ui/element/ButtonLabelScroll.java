package io.viki.momentum.gfx.ui.element;

import io.viki.momentum.gfx.text.Text;
import io.viki.momentum.gfx.util.Alignment;
import io.viki.momentum.gfx.util.impl.Graphics;
import io.viki.momentum.math.shape.Rectangle;
import org.jspecify.annotations.Nullable;

import java.util.function.LongSupplier;

/** Per-button presentation state, confined to the UI thread. Does not own text or fonts. */
final class ButtonLabelScroll {
  /** Hold each endpoint long enough to read the first/last words. */
  private static final double EDGE_PAUSE_SECONDS = .7;
  /** Average logical-pixel travel rate; easing slows down near the endpoints. */
  private static final double PIXELS_PER_SECOND = 24;
  /** Avoid rapid oscillation when only a few pixels overflow. */
  private static final double MIN_TRAVEL_SECONDS = .6;
  /** A label that was not drawn for this long starts again at its leading edge. */
  private static final long HIDDEN_RESET_NANOS = 1_000_000_000L;
  private final LongSupplier clock;
  private @Nullable Text previousLabel;
  private float previousTextWidth;
  private float previousViewportWidth;
  private long previousDraw;
  private double elapsed;

  ButtonLabelScroll() {
    this(System::nanoTime);
  }

  ButtonLabelScroll(LongSupplier clock) {
    this.clock = clock;
  }

  private static float ease(double amount) {
    return (float) (amount * amount * (3 - 2 * amount));
  }

  void draw(Graphics graphics, Text label, Rectangle area, Alignment alignment) {
    Rectangle text = label.raster().bounds();
    long now = clock.getAsLong();
    boolean changed = !label.equals(previousLabel) || previousTextWidth != text.width()
        || previousViewportWidth != area.width();
    if (changed || now - previousDraw > HIDDEN_RESET_NANOS) {
      elapsed = 0;
    } else {
      elapsed += Math.max(0L, now - previousDraw) * 1.0E-9;
    }
    previousLabel = label;
    previousTextWidth = text.width();
    previousViewportWidth = area.width();
    previousDraw = now;
    if (area.width() <= 0F || area.height() <= 0F) {
      return;
    }

    float overflow = Math.max(0F, text.width() - area.width());
    float x;
    if (overflow > 0F) {
      x = area.minX() - offset(overflow);
      // Preserve the caller's vertical alignment without constructing a new Alignment.
      if (alignment.horizontal() == 0) {
        x += text.width() * .5F;
      } else if (alignment.horizontal() > 0) {
        x += text.width();
      }
    } else {
      elapsed = 0;
      x = alignment.horizontal() < 0 ? area.minX()
          : alignment.horizontal() > 0 ? area.maxX() : area.centralX();
    }
    float y = alignment.vertical() < 0 ? area.minY()
        : alignment.vertical() > 0 ? area.maxY() : area.centralY();
    boolean clipped = overflow > 0F || text.height() > area.height();
    if (clipped) {
      graphics.pushScissor(area);
    }
    try {
      graphics.drawText(label, x, y, alignment);
    } finally {
      if (clipped) {
        graphics.popScissor();
      }
    }
  }

  private float offset(float overflow) {
    double travel = Math.max(MIN_TRAVEL_SECONDS, overflow / PIXELS_PER_SECOND);
    double phase = elapsed % (2 * (EDGE_PAUSE_SECONDS + travel));
    if (phase <= EDGE_PAUSE_SECONDS) {
      return 0F;
    }
    phase -= EDGE_PAUSE_SECONDS;
    if (phase < travel) {
      return overflow * ease(phase / travel);
    }
    phase -= travel;
    if (phase <= EDGE_PAUSE_SECONDS) {
      return overflow;
    }
    phase -= EDGE_PAUSE_SECONDS;
    return overflow * (1F - ease(phase / travel));
  }
}
