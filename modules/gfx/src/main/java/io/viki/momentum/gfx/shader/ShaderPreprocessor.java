package io.viki.momentum.gfx.shader;

import io.viki.momentum.gfx.GraphicsException;
import io.viki.momentum.resource.Resource;
import io.viki.momentum.util.InternalApi;

import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * Per-invocation include expansion.
 */
@InternalApi
final class ShaderPreprocessor {
  /** Bounds native compiler input expansion on deeply nested or recursive resource trees. */
  private static final int MAX_INCLUDE_DEPTH = 64;
  private static final Pattern INCLUDE = Pattern.compile("\\s*#include\\s+(?:\"([^\"]+)\"|<([^>]+)>)\\s*(?://.*)?");
  private final Resource root;
  private final Map<String, Integer> sourceIds = new LinkedHashMap<>();
  private final Set<String> active = new LinkedHashSet<>();

  ShaderPreprocessor(Resource root) {
    this.root = root;
    sourceIds.put("", 0);
  }

  String process(String source) {
    return expand(source, "");
  }

  private String expand(String source, String path) {
    if (active.size() >= MAX_INCLUDE_DEPTH) {
      throw new GraphicsException("Shader include depth exceeds " + MAX_INCLUDE_DEPTH + ": " + path);
    }
    if (!active.add(path)) {
      throw new GraphicsException("Cyclic shader include: " + active + " -> " + path);
    }
    int sourceId = sourceIds.get(path);
    StringBuilder output = new StringBuilder(source.length());
    String[] lines = source.split("\n", -1);
    for (int i = 0; i < lines.length; i++) {
      var match = INCLUDE.matcher(lines[i]);
      if (!match.matches()) {
        output.append(lines[i]).append('\n');
        continue;
      }
      String included = match.group(1) == null ? match.group(2) : match.group(1);
      Path parent = Path.of(path).getParent();
      String resolved = Resource.normalizePath(
          (parent == null ? Path.of(included) : parent.resolve(included)).normalize().toString());
      String child;
      try {
        child = root.readString(resolved);
      } catch (RuntimeException failure) {
        throw new GraphicsException("Cannot read shader include '" + resolved + "' from '"
            + (path.isEmpty() ? "<source>" : path) + "' at line " + (i + 1) + ": " + failure.getMessage());
      }
      int childId = sourceIds.computeIfAbsent(resolved, ignored -> sourceIds.size());
      output.append("#line 1 ").append(childId).append('\n').append(expand(child, resolved));
      output.append("#line ").append(i + 2).append(' ').append(sourceId).append('\n');
    }
    active.remove(path);
    return output.toString();
  }
}
