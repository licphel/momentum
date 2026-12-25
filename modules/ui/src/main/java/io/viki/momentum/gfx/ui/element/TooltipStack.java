package io.viki.momentum.gfx.ui.element;

import io.viki.momentum.gfx.text.Text;
import io.viki.momentum.gfx.ui.look.custom.CustomTooltipRenderer;
import io.viki.momentum.gfx.ui.present.TooltipLayout;
import io.viki.momentum.gfx.ui.present.TooltipLink;
import io.viki.momentum.gfx.util.impl.Graphics;
import io.viki.momentum.math.Vector2;
import io.viki.momentum.math.shape.Rectangle;
import java.util.ArrayList;
import java.util.List;
import org.jspecify.annotations.Nullable;

/**
 * Manages one pinned tooltip path for a canvas.
 *
 * <p>Tooltip bounds and pointer coordinates use logical canvas units. The mutable layer list and
 * delayed exit state are accessed only on the UI thread.
 */
final class TooltipStack {
  /** Gap between a parent tooltip and its linked child, in logical canvas units. */
  private static final float GAP = 3;
  /** Vertical scroll distance for one wheel unit, in logical canvas units. */
  private static final float SCROLL_STEP = 16;
  /** Delay before a child panel closes after the pointer leaves its source link, in nanoseconds. */
  private long exitDelayNanos;
  private final List<Layer> layers = new ArrayList<>();
  private int exitParent = -1;
  private long exitAt;
  private float previousX;

  /** One tooltip panel and its independent scroll position. */
  private static final class Layer {
    final TooltipLayout layout;
    final @Nullable TooltipLink source;
    final float overflow;
    float offset;

    /**
     * Creates a layer and calculates the amount of content that can be scrolled.
     *
     * @param layout measured panel and wrapped text
     * @param source link that opened this layer, or {@code null} for the root
     */
    Layer(TooltipLayout layout, @Nullable TooltipLink source) {
      this.layout = layout;
      this.source = source;
      overflow = Math.max(0, layout.contentHeight() + 2 * layout.paddingY() - layout.bounds().height());
    }
  }

  /** Removes all panels and resets any pending child exit. */
  void clear() {
    layers.clear();
    exitParent = -1;
  }

  /**
   * Reports whether a pinned tooltip path is present.
   *
   * @return {@code true} when at least one panel is active
   */
  boolean active() {
    return !layers.isEmpty();
  }

  /**
   * Finds the topmost panel containing a logical canvas point.
   *
   * @param x logical horizontal canvas coordinate
   * @param y logical vertical canvas coordinate
   * @return the panel index, or {@code -1} when the point is outside the path
   */
  int hit(float x, float y) {
    for (int i = layers.size() - 1; i >= 0; i--) {
      Rectangle r = layers.get(i).layout.bounds();
      if (x >= r.minX() && x < r.maxX() && y >= r.minY() && y < r.maxY()) return i;
    }
    return -1;
  }

  /**
   * Scrolls the panel under the pointer and closes its descendants when its content moves.
   *
   * @param x logical horizontal canvas coordinate
   * @param y logical vertical canvas coordinate
   * @param delta vertical wheel movement in input units
   */
  void scroll(float x, float y, double delta) {
    int index = hit(x, y);
    if (index < 0) return;
    Layer layer = layers.get(index);
    float offset = Math.max(0, Math.min(layer.overflow, layer.offset - (float) delta * SCROLL_STEP));
    if (offset != layer.offset) {
      layer.offset = offset;
      exitParent = -1;
      layers.subList(index + 1, layers.size()).clear();
    }
  }

  /**
   * Replaces the current path with a root panel and sets the linked-child exit delay.
   *
   * @param root measured root tooltip layout
   * @param delayMillis delay before a linked child closes after pointer exit, in milliseconds
   */
  void pin(TooltipLayout root, int delayMillis) {
    exitDelayNanos = delayMillis * 1_000_000L;
    clear();
    layers.add(new Layer(root, null));
  }

  /**
   * Updates linked panels from the pointer position and draws the active path.
   *
   * <p>The path stays available while the pointer moves between a parent link and its child panel.
   *
   * @param graphics graphics context that receives tooltip surfaces and text
   * @param skin renderer shared by panels in this path
   * @param canvas visible logical area containing the panels
   * @param x logical horizontal pointer coordinate
   * @param y logical vertical pointer coordinate
   */
  void draw(Graphics graphics, CustomTooltipRenderer skin, Rectangle canvas, float x, float y) {
    update(skin, canvas, x, y, System.nanoTime());
    for (Layer layer : layers) skin.draw(graphics, layer.layout, layer.offset);
  }

  void update(CustomTooltipRenderer skin, Rectangle canvas, float x, float y, long now) {
    int index = hit(x, y);
    float dx = x - previousX;
    previousX = x;
    if (index != exitParent) exitParent = -1;
    if (index < 0) return;

    Layer layer = layers.get(index);
    TooltipLink link = layer.layout.linkAt(x, y, layer.offset);
    Rectangle parent = layer.layout.bounds();
    if (index + 1 < layers.size()) {
      Layer child = layers.get(index + 1);
      // Crossing sibling icons on the way to the child must not replace the destination.
      Rectangle target = child.layout.bounds();
      boolean approaching = dx > 0 && x < target.minX() || dx < 0 && x >= target.maxX();
      if (child.source == link || approaching) {
        exitParent = -1;
        return;
      }
      if (exitParent != index) {
        exitParent = index;
        exitAt = now + exitDelayNanos;
      }
      if (now - exitAt < 0) return;
      layers.subList(index + 1, layers.size()).clear();
      exitParent = -1;
    }
    if (link != null) expand(skin, canvas, link, parent, y);
  }

  /**
   * Opens a linked panel beside its parent unless the link repeats an ancestor key.
   *
   * @param skin renderer used to measure and draw the child panel
   * @param canvas visible logical area containing the panels
   * @param link link whose content should be evaluated
   * @param parent bounds of the panel exposing the link
   * @param y pointer height used to align the child panel
   */
  private void expand(CustomTooltipRenderer skin, Rectangle canvas, TooltipLink link, Rectangle parent, float y) {
    for (Layer ancestor : layers) {
      if (ancestor.source != null && ancestor.source.key().equals(link.key())) return;
    }
    List<Text> values = link.content().get();
    if (values.isEmpty()) return;
    float right = parent.maxX() + GAP;
    TooltipLayout layout = skin.layout(values, new Vector2(right, y), canvas);
    if (layout.bounds().minX() < right && parent.minX() - canvas.minX() > canvas.maxX() - parent.maxX()) {
      float left = parent.minX() - GAP - layout.bounds().width();
      layout = skin.layout(values, new Vector2(left, y), canvas);
    }
    layers.add(new Layer(layout, link));
  }
}
