package io.viki.momentum.gfx.ui.look.custom;

import io.viki.momentum.gfx.text.Text;
import io.viki.momentum.gfx.texture.Drawable2D;
import io.viki.momentum.gfx.ui.present.TooltipLayout;
import io.viki.momentum.gfx.ui.present.TooltipRenderer;
import io.viki.momentum.gfx.util.impl.Graphics;
import io.viki.momentum.math.Vector2;
import io.viki.momentum.math.shape.Rectangle;

import java.util.List;

/**
 * Immutable borrowed tooltip skin; rich text measurement and drawing run on the UI thread.
 * The renderer can be shared between tooltips while its drawable remains caller-owned.
 */
public final class CustomTooltipRenderer implements TooltipRenderer {
  private final Drawable2D background;
  private final TooltipLayout.Settings settings;

  /**
   * Creates a tooltip renderer with explicit text spacing.
   *
   * @param background drawable used for the tooltip surface
   * @param paddingX   x inset between the surface edge and text
   * @param paddingY   y inset between the surface edge and text
   * @param lineGap    vertical spacing between adjacent rich-text entries
   */
  public CustomTooltipRenderer(Drawable2D background, int paddingX, int paddingY, int lineGap) {
    this(background, paddingX, paddingY, lineGap, TooltipLayout.DEFAULT_MAX_WIDTH);
  }

  /**
   * Creates a tooltip renderer with explicit text spacing.
   *
   * @param background drawable used for the tooltip surface
   * @param paddingX   x inset between the surface edge and text
   * @param paddingY   y inset between the surface edge and text
   * @param lineGap    vertical spacing between adjacent rich-text entries
   * @param maxWidth   maximum tooltip width including horizontal padding, in logical canvas units
   */
  public CustomTooltipRenderer(Drawable2D background, int paddingX, int paddingY, int lineGap, float maxWidth) {
    this.background = background;
    settings = new TooltipLayout.Settings(paddingX, paddingY, lineGap, maxWidth);
  }

  @Override
  public void render(Graphics graphics, List<Text> values, float x, float y, Rectangle canvas) {
    if (values.isEmpty() || canvas.width() <= 0 || canvas.height() <= 0) {
      return;
    }
    draw(graphics, layout(values, new Vector2(x, y), canvas), 0);
  }

  /**
   * Measures tooltip text without drawing it.
   *
   * <p>The returned layout uses this renderer's spacing and width settings and remains positioned
   * within the supplied canvas.
   *
   * @param values rich-text entries laid out as separate lines
   * @param origin requested top-left position in logical canvas coordinates
   * @param canvas visible logical area that contains the tooltip
   * @return the measured, canvas-constrained tooltip layout
   */
  public TooltipLayout layout(List<Text> values, Vector2 origin, Rectangle canvas) {
    return TooltipLayout.create(values, origin, canvas, settings);
  }

  /**
   * Draws a tooltip surface and its contents with a vertical content offset.
   *
   * <p>The surface stays fixed while the text moves and remains clipped to the layout's content
   * area.
   *
   * @param graphics graphics context that receives the tooltip
   * @param layout measured tooltip bounds and wrapped contents
   * @param offset vertical content scroll offset; positive values move text upward
   */
  public void draw(Graphics graphics, TooltipLayout layout, float offset) {
    graphics.draw(background, layout.bounds());
    layout.drawContents(graphics, offset);
  }
}
