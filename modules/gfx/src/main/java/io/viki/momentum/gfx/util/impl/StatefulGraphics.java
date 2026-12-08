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

package io.viki.momentum.gfx.util.impl;

import io.viki.momentum.gfx.GraphicsException;
import io.viki.momentum.gfx.math.Camera2D;
import io.viki.momentum.gfx.math.TransformHandler;
import io.viki.momentum.gfx.pass.RenderTarget;
import io.viki.momentum.gfx.pipe.Pipeline;
import io.viki.momentum.gfx.pipe.Scissor;
import io.viki.momentum.gfx.shader.ResourceSet;
import io.viki.momentum.gfx.texture.Sampler;
import io.viki.momentum.gfx.text.raster.Glyph;
import io.viki.momentum.gfx.util.VertexStore;
import io.viki.momentum.math.Matrix4x4;
import io.viki.momentum.math.Vector2;
import io.viki.momentum.math.shape.Rectangle;
import io.viki.momentum.util.InternalApi;
import org.jspecify.annotations.Nullable;

import java.util.ArrayDeque;
import java.util.Deque;

/**
 * Base implementation of {@link Graphics} that tracks render state and detects changes.
 *
 * <p>When the primitive type, texture, pipeline, or resource set changes, pending draws are
 * flushed automatically before the state is updated. Subclasses provide the actual flush
 * behavior and GPU submission logic.
 */
@InternalApi
abstract class StatefulGraphics extends Graphics {
  private static final float TEXT_AXIS_EPSILON = 1E-6F;
  private final Deque<Scissor> scissorStack = new ArrayDeque<>();
  private @Nullable Matrix4x4 textProjection;
  private @Nullable Matrix4x4 textTransform;
  private @Nullable Rectangle textViewport;
  private boolean alignTextPixels;
  private float textPixelScaleX;
  private float textPixelScaleY;
  private float textPixelOffsetX;
  private float textPixelOffsetY;
  protected @Nullable Pipeline currentPipeline;
  protected @Nullable ResourceSet currentResourceSet;
  protected @Nullable Camera2D camera;
  protected @Nullable Sampler sampler;
  protected @Nullable RenderTarget renderTarget;
  protected Rectangle viewport = Rectangle.ZERO;
  protected Scissor scissor = Scissor.DISABLED;

  /**
   * Creates a new {@code StatefulGraphics}.
   *
   * @param data             the staging area receiving vertices and indices
   * @param transformHandler the backend-specific transform handler
   */
  public StatefulGraphics(VertexStore data, TransformHandler transformHandler) {
    super(data, transformHandler);
  }

  @Override
  protected void flush0() {
    flush();
  }

  @Override
  protected void drawTextGlyph(Glyph glyph, Rectangle bounds, float x, float y, boolean pixel) {
    if (pixel && camera != null) {
      updateTextPixelAlignment();
      if (alignTextPixels) {
        float screenX = (x + bounds.minX()) * textPixelScaleX + textPixelOffsetX;
        float screenY = (y + bounds.minY()) * textPixelScaleY + textPixelOffsetY;
        // Translate the complete glyph by at most half a framebuffer pixel. Keeping its size
        // intact avoids stretching the bitmap or changing cached layout/hit-test coordinates.
        x += (Math.round(screenX) - screenX) / textPixelScaleX;
        y += (Math.round(screenY) - screenY) / textPixelScaleY;
      }
    }
    super.drawTextGlyph(glyph, bounds, x, y, pixel);
  }

  private void updateTextPixelAlignment() {
    assert camera != null;
    Matrix4x4 projection = camera.viewProjectionMatrix();
    Matrix4x4 transform = matrixStack.top();
    if (projection == textProjection && transform == textTransform && viewport == textViewport) {
      return;
    }
    textProjection = projection;
    textTransform = transform;
    textViewport = viewport;
    Matrix4x4 combined = projection.multiply(transform);
    // The encoder uses integral viewport dimensions. Rotated/sheared text keeps its original
    // geometry instead of snapping corners independently and distorting the glyph.
    int width = (int) viewport.width();
    int height = (int) viewport.height();
    alignTextPixels = width > 0 && height > 0
        && Math.abs(combined.m01()) <= TEXT_AXIS_EPSILON
        && Math.abs(combined.m10()) <= TEXT_AXIS_EPSILON;
    textPixelScaleX = combined.m00() * width * 0.5F;
    textPixelScaleY = combined.m11() * height * 0.5F;
    textPixelOffsetX = (combined.m03() * 0.5F + 0.5F) * width + (int) viewport.minX();
    textPixelOffsetY = (combined.m13() * 0.5F + 0.5F) * height + (int) viewport.minY();
    alignTextPixels &= textPixelScaleX != 0F && textPixelScaleY != 0F;
  }

  @Override
  public @Nullable Camera2D camera() {
    return camera == null ? null : camera.copy();
  }

  /**
   * Captures the supplied camera before applying it to subsequent draw calls.
   *
   * <p>The copy isolates the graphics state from later mutations of the caller-owned camera.
   * Pending geometry is flushed before the snapshot and its vertical UV convention are changed.
   *
   * @param c the camera to snapshot and bind
   */
  @Override
  public void setCamera(Camera2D c) {
    flush();
    camera = c.copy();
    setUvYFlipped(camera.isYFlipped());
    onCameraChanged();
  }

  @Override
  public @Nullable Sampler sampler() {
    return sampler;
  }

  @Override
  public void setSampler(@Nullable Sampler s) {
    sampler = s;
  }

  @Override
  public @Nullable RenderTarget renderTarget() {
    return renderTarget;
  }

  @Override
  public void setRenderTarget(RenderTarget t) {
    renderTarget = t;
  }

  @Override
  public Rectangle currentViewport() {
    return viewport;
  }

  @Override
  public Scissor currentScissor() {
    return scissor;
  }

  @Override
  public void setViewport(Rectangle vp) {
    viewport = vp;
  }

  /**
   * Pushes a scissor rectangle in world coordinates onto the scissor stack.
   *
   * <p>The rectangle is projected to screen coordinates using the current camera and
   * viewport. Pending draws are flushed before the new rectangle is applied.
   *
   * @param worldBox the scissor rectangle in world coordinates
   * @throws GraphicsException if no camera is set
   */
  @Override
  public void pushScissor(Rectangle worldBox) {
    if (camera == null) {
      throw new GraphicsException("Cannot scissor without a camera set");
    }
    flush();
    Vector2 min = camera.project(new Vector2(worldBox.minX(), worldBox.minY()), viewport);
    Vector2 max = camera.project(new Vector2(worldBox.maxX(), worldBox.maxY()), viewport);
    scissorStack.push(scissor);
    int x = (int) Math.min(min.x(), max.x());
    int y = (int) Math.min(min.y(), max.y());
    int width = (int) Math.abs(max.x() - min.x());
    int height = (int) Math.abs(max.y() - min.y());
    if (scissor.enable()) {
      int maxX = Math.min(x + width, scissor.x() + scissor.width());
      int maxY = Math.min(y + height, scissor.y() + scissor.height());
      x = Math.max(x, scissor.x());
      y = Math.max(y, scissor.y());
      width = Math.max(0, maxX - x);
      height = Math.max(0, maxY - y);
    }
    scissor = new Scissor(x, y, width, height, true);
  }

  /**
   * Restores the previous scissor rectangle from the stack, or disables the scissor test
   * if the stack is empty. Pending draws are flushed before applying.
   */
  @Override
  public void popScissor() {
    flush();
    scissor = !scissorStack.isEmpty() ? scissorStack.pop() : Scissor.DISABLED;
  }

  /**
   * Sets the pipeline and resource set, flushing pending draws if either differs from
   * the current state.
   *
   * @param pipe the pipeline
   * @param rs   the resource set
   */
  @Override
  public void setPipeline(@Nullable Pipeline pipe, @Nullable ResourceSet rs) {
    if (pipe != currentPipeline || rs != currentResourceSet) {
      flush();
      currentPipeline = pipe;
      currentResourceSet = rs;
    }
  }

  @Override
  public @Nullable Pipeline currentPipeline() {
    return currentPipeline;
  }

  @Override
  public @Nullable ResourceSet currentResourceSet() {
    return currentResourceSet;
  }

  /**
   * Default no-op close. Subclasses may override to release GPU resources.
   */
  @Override
  public void close() {
  }

  protected void onCameraChanged() {
  }
}
