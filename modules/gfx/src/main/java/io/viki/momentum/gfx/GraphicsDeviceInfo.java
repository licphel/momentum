package io.viki.momentum.gfx;

/**
 * Immutable backend identification, safe to read outside the graphics context thread.
 *
 * @param vendor   device vendor
 * @param renderer device renderer
 * @param version  device version
 */
public record GraphicsDeviceInfo(String vendor, String renderer, String version) {
  public static final GraphicsDeviceInfo UNKNOWN = new GraphicsDeviceInfo("Unknown", "Unknown", "Unknown");
}
