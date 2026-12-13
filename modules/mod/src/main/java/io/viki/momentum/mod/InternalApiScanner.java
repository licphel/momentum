package io.viki.momentum.mod;

import io.viki.momentum.util.InternalApi;
import org.jspecify.annotations.Nullable;

import java.io.DataInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.function.Consumer;
import java.util.jar.JarFile;

/** Load-time diagnostic only; each scan owns its cache and runs on the loading thread. */
final class InternalApiScanner {
  // Magic header specified by the JVM class-file format.
  private static final int CLASS_FILE_MAGIC = 0xCAFEBABE;
  private InternalApiScanner() {
  }

  static void scan(Path path, ClassLoader loader, Consumer<String> warning) {
    Map<String, Boolean> internal = new HashMap<>();
    try (JarFile jar = new JarFile(path.toFile())) {
      var entries = jar.entries();
      while (entries.hasMoreElements()) {
        var entry = entries.nextElement();
        String name = entry.getName();
        if (!name.endsWith(".class") || name.startsWith("META-INF/") || name.equals("module-info.class")) {
          continue;
        }
        try (InputStream stream = jar.getInputStream(entry)) {
          for (String reference : references(stream)) {
            if (internal.computeIfAbsent(reference, key -> isInternal(key, loader, warning))) {
              warning.accept(name.substring(0, name.length() - 6).replace('/', '.')
                  + " references @InternalApi type " + reference.replace('/', '.')
                  + "; this is not a supported mod API");
            }
          }
        } catch (IOException | RuntimeException e) {
          warning.accept("Cannot scan " + name + ": " + e);
        }
      }
    } catch (IOException e) {
      warning.accept("Cannot scan JAR " + path + ": " + e);
    }
  }

  private static boolean isInternal(String name, ClassLoader loader, Consumer<String> warning) {
    try {
      // No initialization, including for classes mentioned only in a descriptor.
      Class<?> type = Class.forName(name.replace('/', '.'), false, loader);
      for (Class<?> enclosing = type; enclosing != null; enclosing = enclosing.getEnclosingClass()) {
        if (enclosing.isAnnotationPresent(InternalApi.class)) {
          return true;
        }
      }
    } catch (ClassNotFoundException | LinkageError e) {
      warning.accept("Cannot inspect referenced type " + name.replace('/', '.') + ": " + e);
    }
    return false;
  }

  private static Set<String> references(InputStream stream) throws IOException {
    DataInputStream in = new DataInputStream(stream);
    if (in.readInt() != CLASS_FILE_MAGIC) {
      throw new IOException("Not a class file");
    }
    in.readUnsignedShort();
    in.readUnsignedShort();
    int count = in.readUnsignedShort();
    @Nullable String[] utf = new String[count];
    int[] classes = new int[count];
    Set<Integer> descriptors = new HashSet<>();
    for (int i = 1; i < count; i++) {
      int tag = in.readUnsignedByte();
      switch (tag) {
        case 1 -> utf[i] = in.readUTF();
        case 7 -> classes[i] = in.readUnsignedShort();
        case 12, 16 -> {
          if (tag == 12) {
            in.readUnsignedShort();
          }
          descriptors.add(in.readUnsignedShort());
        }
        case 3, 4, 9, 10, 11, 17, 18 -> in.skipNBytes(4);
        case 5, 6 -> {
          in.skipNBytes(8);
          i++;
        }
        case 8, 19, 20 -> in.skipNBytes(2);
        case 15 -> in.skipNBytes(3);
        default -> throw new IOException("Unknown constant pool tag " + tag);
      }
    }
    Set<String> result = new HashSet<>();
    for (int index : classes) {
      if (index == 0) {
        continue;
      }
      String name = utf[index];
      if (name != null) {
        if (name.startsWith("[")) {
          descriptor(name, result);
        } else {
          result.add(name);
        }
      }
    }
    in.skipNBytes(6);
    in.skipNBytes(in.readUnsignedShort() * 2L);
    // Field/method declaration descriptors may have no CONSTANT_Class entry.
    for (int section = 0; section < 2; section++) {
      int members = in.readUnsignedShort();
      for (int member = 0; member < members; member++) {
        in.skipNBytes(4);
        descriptors.add(in.readUnsignedShort());
        attributes(in, utf, descriptors);
      }
    }
    attributes(in, utf, descriptors);
    for (int index : descriptors) {
      String text = utf[index];
      if (text != null) {
        descriptor(text, result);
      }
    }
    return result;
  }

  private static void attributes(DataInputStream in, @Nullable String[] utf, Set<Integer> descriptors)
      throws IOException {
    int count = in.readUnsignedShort();
    for (int i = 0; i < count; i++) {
      String name = utf[in.readUnsignedShort()];
      long length = Integer.toUnsignedLong(in.readInt());
      if ("Signature".equals(name) && length == 2) {
        descriptors.add(in.readUnsignedShort());
      } else {
        in.skipNBytes(length);
      }
    }
  }

  private static void descriptor(String text, Set<String> result) {
    for (int i = 0; i < text.length(); i++) {
      if (text.charAt(i) != 'L' || i > 0 && "[();<:>+-^".indexOf(text.charAt(i - 1)) < 0) {
        continue;
      }
      int end = i + 1;
      while (end < text.length() && text.charAt(end) != ';' && text.charAt(end) != '<') {
        end++;
      }
      // Formal type parameter names (e.g. <LONG:...>) are not class names.
      if (end < text.length() && text.substring(i + 1, end).indexOf(':') < 0) {
        result.add(text.substring(i + 1, end));
        i = end - 1;
      }
    }
  }
}
