package io.viki.momentum.gfx.shader;

import io.viki.momentum.resource.Resource;

/**
 * Optional shader source utilities; shader compilation never invokes them implicitly.
 */
public final class ShaderUtil {
  private ShaderUtil() {
  }

  /**
   * Expands literal quoted or angle-bracket includes below a resource root.
   * Top-level include paths are root-relative; nested includes are relative to their including file.
   * Numeric line directives preserve compiler diagnostics. Defines and conditional directives remain
   * for the shader compiler; this method does not evaluate them or macro-generated include names.
   * Each call owns its expansion state and never closes or retains the caller-owned resource.
   * Concurrent calls require a resource provider that supports concurrent reads.
   *
   * @param source source text, which need not correspond to a file
   * @param root   resource root used to resolve includes, including directory or JAR-backed providers
   * @return expanded source text
   * @throws io.viki.momentum.gfx.GraphicsException if an include is missing, cyclic or exceeds the depth limit
   */
  public static String preprocess(String source, Resource root) {
    return new ShaderPreprocessor(root).process(source);
  }
}
