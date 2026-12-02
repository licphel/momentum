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
 * The above copyright notice and this permission notice shall be included in
 * all copies or substantial portions of the Software.
 *
 * THE SOFTWARE IS PROVIDED "AS IS", WITHOUT WARRANTY OF ANY KIND, EXPRESS OR
 * IMPLIED, INCLUDING BUT NOT LIMITED TO THE WARRANTIES OF MERCHANTABILITY,
 * FITNESS FOR A PARTICULAR PURPOSE AND NONINFRINGEMENT. IN NO EVENT SHALL THE
 * AUTHORS OR COPYRIGHT HOLDERS BE LIABLE FOR ANY CLAIM, DAMAGES OR OTHER
 * LIABILITY, WHETHER IN AN ACTION OF CONTRACT, TORT OR OTHERWISE, ARISING FROM,
 * OUT OF OR IN CONNECTION WITH THE SOFTWARE OR THE USE OR OTHER DEALINGS IN THE
 * SOFTWARE.
 */

package io.viki.momentum.gfx.ui.element;

import io.viki.momentum.gfx.text.Text;
import io.viki.momentum.gfx.text.TextBuilder;
import io.viki.momentum.gfx.tint.Color;
import io.viki.momentum.gfx.ui.UIActions;
import io.viki.momentum.gfx.ui.look.auto.AutoTextViewRenderer;
import io.viki.momentum.gfx.ui.present.ElementRenderer;
import io.viki.momentum.gfx.util.impl.Graphics;
import io.viki.momentum.input.Action;
import io.viki.momentum.math.shape.Rectangle;
import org.jspecify.annotations.Nullable;

import java.util.Objects;

/**
 * Displays rich text, optionally allowing selection and copying (never editing).
 *
 * <p>A text view has no background or border of its own. Its bounds are used as the clipping
 * region and text origin, so it can be placed directly inside a window or another container.
 * The element is mutable and is intended for one owning UI thread.
 */
public final class TextView extends Element {
  private static final Color SELECTION = new Color(0.2F, 0.45F, 0.85F, 0.55F);
  private Text text;
  private boolean wrapText;
  private @Nullable Text layout;
  private @Nullable Text layoutSource;
  private float layoutWidth;
  private boolean layoutWrap;
  private boolean selectable;
  private boolean dragging;
  private int anchor, cursor;

  /**
   * Creates a rich text view.
   *
   * @param bounds the view's local bounds
   * @param text   the rich content to display
   */
  public TextView(Rectangle bounds, Text text) {
    super(bounds);
    this.text = text;
  }

  /**
   * Returns whether text selection and copying are enabled.
   *
   * @return {@code true} when the view accepts selection input
   */
  public boolean selectable() {
    return selectable;
  }

  /**
   * Enables or disables text selection and copying.
   *
   * <p>Disabling selection also clears the current selection and cancels an active drag.
   *
   * @param value whether selection input should be accepted
   */
  public void setSelectable(boolean value) {
    selectable = value;
    if (!value) {
      dragging = false;
      anchor = cursor = 0;
    }
  }

  /**
   * Returns the lower boundary of the current selection.
   *
   * @return lower selection boundary as a UTF-16 offset
   */
  public int selectionStart() {
    return Math.min(anchor, cursor);
  }

  /**
   * Returns the upper boundary of the current selection.
   *
   * @return upper selection boundary as a UTF-16 offset
   */
  public int selectionEnd() {
    return Math.max(anchor, cursor);
  }

  /**
   * Returns the selected substring.
   *
   * @return selected text, or an empty string when no range is selected
   */
  public String selectedText() {
    return text.text().substring(selectionStart(), selectionEnd());
  }

  /**
   * Selects a UTF-16 range in the displayed text.
   *
   * @param start anchor index
   * @param end   active end index
   * @throws IndexOutOfBoundsException if either index is outside the text
   */
  public void select(int start, int end) {
    Objects.checkFromToIndex(Math.min(start, end), Math.max(start, end), text.text().length());
    anchor = start;
    cursor = end;
  }

  @Override
  public boolean onAction(Action action) {
    if (!selectable) {
      return false;
    }
    if (action.equals(UIActions.SELECT_ALL)) {
      select(0, text.text().length());
      return true;
    }
    if (action.equals(UIActions.COPY)) {
      Canvas canvas = owningCanvas();
      if (canvas != null && anchor != cursor) {
        canvas.copyToClipboard(selectedText());
      }
      return true;
    }
    return action.equals(UIActions.CONFIRM);
  }

  @Override
  public boolean onMouseMove(float x, float y) {
    if (dragging) {
      cursor = hitIndex(x, y);
    }
    return selectable;
  }

  @Override
  public boolean handleDragStart(double x, double y) {
    if (!selectable) {
      return false;
    }
    Canvas canvas = owningCanvas();
    if (canvas != null) {
      canvas.requestFocus(this);
    }
    anchor = cursor = hitIndex((float) x, (float) y);
    dragging = true;
    return true;
  }

  @Override
  public void handleDragEnd() {
    dragging = false;
  }

  @Override
  public boolean handleDrag(double x, double y) {
    if (!dragging) {
      return false;
    }
    cursor = hitIndex((float) x, (float) y);
    return true;
  }

  @Override
  public boolean acceptsFocus() {
    return selectable;
  }

  @Override
  public void onFocusChanged(boolean focused) {
    if (!focused) {
      dragging = false;
    }
  }

  private int hitIndex(float x, float y) {
    int hit = layoutForRender(bounds().width()).raster().hitTest(x, y);
    return hit < 0 ? y < 0 ? 0 : text.text().length() : Math.min(hit, text.text().length());
  }

  /**
   * Draws the current selection before the text at the layout origin and width.
   *
   * @param graphics graphics context receiving the selection highlight
   * @param area     rendering area whose origin and width match the text layout
   */
  public void drawSelection(Graphics graphics, Rectangle area) {
    if (!selectable || anchor == cursor) {
      return;
    }
    var previous = graphics.gradient();
    graphics.setTint(SELECTION);
    for (var run : layoutForRender(area.width()).raster().runs()) {
      int start = Math.max(selectionStart(), run.textStart());
      int end = Math.min(selectionEnd(), run.textStart() + run.text().length());
      if (start >= end) {
        continue;
      }
      float left = Float.POSITIVE_INFINITY, right = 0;
      for (var glyph : run.glyphs()) {
        int from = Math.max(start - run.textStart(), glyph.start());
        int to = Math.min(end - run.textStart(), glyph.end());
        if (from >= to) {
          continue;
        }
        float width = glyph.w() / Math.max(1, glyph.end() - glyph.start());
        left = Math.min(left, glyph.x() + width * (from - glyph.start()));
        right = Math.max(right, glyph.x() + width * (to - glyph.start()));
      }
      if (left != Float.POSITIVE_INFINITY) {
        graphics.drawRectangle(area.minX() + left, area.minY() + run.lineTop(), Math.max(1, right - left), run.lineHeight());
      }
    }
    graphics.setTint(previous);
  }

  /**
   * Returns the rich content currently displayed by this view.
   *
   * @return current rich content
   */
  public Text text() {
    return text;
  }

  /**
   * Replaces the rich content and invalidates its cached layout.
   *
   * @param value new rich content
   */
  public void setText(Text value) {
    if (text != value) {
      text = value;
      layout = null;
      anchor = Math.min(anchor, text.text().length());
      cursor = Math.min(cursor, text.text().length());
    }
  }

  /**
   * Reports whether long lines are wrapped to the view width.
   *
   * @return whether wrapping is enabled
   */
  public boolean wrapText() {
    return wrapText;
  }

  /**
   * Enables or disables width-constrained line wrapping.
   *
   * @param value whether long lines should wrap
   */
  public void setWrapText(boolean value) {
    if (wrapText != value) {
      wrapText = value;
      layout = null;
    }
  }

  @Override
  protected ElementRenderer defaultRenderer() {
    return AutoTextViewRenderer.INSTANCE;
  }

  /**
   * Returns the cached or newly built immutable text layout for rendering.
   *
   * @param width available width used when wrapping is enabled
   * @return cached or newly built directly renderable text
   */
  public Text layoutForRender(float width) {
    if (layout != null && layoutSource == text
        && layoutWidth == width && layoutWrap == wrapText) {
      return layout;
    }
    TextBuilder result = text.toBuilder();
    if (wrapText) {
      result.maxWidth(Math.min(result.maxWidth(), Math.max(1.0F, width)));
    }
    layout = result.flipY(true).build();
    layoutSource = text;
    layoutWidth = width;
    layoutWrap = wrapText;
    return layout;
  }
}
