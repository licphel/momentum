package io.viki.momentum.jsonm;

import io.viki.momentum.codec.nbt.CompoundNBT;
import io.viki.momentum.codec.nbt.ListNBT;
import io.viki.momentum.codec.nbt.NBT;
import io.viki.momentum.codec.nbt.primitives.StringNBT;

import org.jspecify.annotations.Nullable;

import java.util.*;
import java.util.function.Predicate;
import java.util.regex.Pattern;

/**
 * Defines JSONM operations on evaluated values. Calls have no shared mutable state,
 * but callers must own mutable arguments that an operation may modify.
 */
final class Builtins {
  /** Call names reserved for built-in operations before resource lookup. */
  static final Set<String> NAMES = Set.of("get", "put", "concact", "flatten", "keys", "vals",
      "concat", "repeat", "split", "join", "upper", "lower", "cap", "uncap", "contains",
      "map", "select", "discard", "remove", "union");

  static ListNBT list(NBT value) {
    if (value instanceof ListNBT list) {
      return list;
    }
    throw new IllegalArgumentException("Expected a list");
  }

  static CompoundNBT object(NBT value) {
    if (value instanceof CompoundNBT object) {
      return object;
    }
    throw new IllegalArgumentException("Expected an object");
  }

  static String key(NBT value) {
    if (value instanceof StringNBT text) {
      return text.get();
    }
    throw new IllegalArgumentException("Expected a string key");
  }

  private static int subscript(NBT key) {
    if (key.asObject() instanceof Integer index && index >= 0) return index;
    throw new IllegalArgumentException("Expected nonnegative integer list index, got " + key.asObject());
  }

  private static @Nullable NBT child(NBT parent, NBT step) {
    if (parent instanceof ListNBT list) return list.get(subscript(step));
    return object(parent).directGet(key(step));
  }

  private static NBT access(String name, List<NBT> args) {
    boolean write = name.equals("put");
    if (args.size() < 2 || args.size() > 3 || write && args.size() != 3) {
      throw new IllegalArgumentException(write ? "Expected @put(value, path, replacement)"
          : "Expected @get(value, path[, default])");
    }
    NBT root = args.get(0);
    NBT path = args.get(1);
    int length = path instanceof ListNBT steps ? steps.size() : 1;
    if (length == 0) throw new IllegalArgumentException("Empty @" + name + " path");
    NBT cursor = root;
    for (int i = 0; i < length; i++) {
      NBT step = path instanceof ListNBT steps ? Objects.requireNonNull(steps.get(i)) : path;
      try {
        if (write && i == length - 1) {
          NBT replacement = args.get(2);
          if (cursor instanceof ListNBT list) {
            int index = subscript(step);
            if (index >= list.size()) throw new IllegalArgumentException("Index outside list: " + index);
            list.set(index, replacement);
          } else {
            object(cursor).directPut(key(step), replacement);
          }
          return root;
        }
        NBT next = child(cursor, step);
        if (next == null) {
          if (!write && args.size() == 3) return args.get(2);
          if (!write || !(cursor instanceof CompoundNBT parent)) {
            throw new IllegalArgumentException("Missing key or index " + step.asObject());
          }
          next = new CompoundNBT();
          parent.directPut(key(step), next);
        }
        cursor = next;
      } catch (IllegalArgumentException cause) {
        throw new IllegalArgumentException("@" + name + " step " + (i + 1) + " -> " + cause.getMessage(), cause);
      }
    }
    return cursor;
  }

  private static String text(NBT value) {
    if (value instanceof StringNBT string) return string.get();
    throw new IllegalArgumentException("Expected a string, got " + value);
  }

  private static StringNBT changeCase(String name, NBT input) {
    String value = text(input);
    if (value.isEmpty()) return new StringNBT(value);
    int end = switch (name) {
      case "cap", "uncap" -> value.offsetByCodePoints(0, 1);
      default -> value.length();
    };
    String prefix = value.substring(0, end);
    String changed = switch (name) {
      case "upper", "cap" -> prefix.toUpperCase(Locale.ROOT);
      default -> prefix.toLowerCase(Locale.ROOT);
    };
    return new StringNBT(changed + value.substring(end));
  }

  /** Index a tag once per predicate evaluation scope, independent of candidate count. */
  static Predicate<NBT> membership(NBT source) {
    if (source instanceof CompoundNBT map) return item -> map.directGet(key(item)) != null;
    if (source instanceof StringNBT string) return item -> string.get().contains(text(item));
    var members = new HashSet<NBT>();
    list(source).forEach(members::add);
    return members::contains;
  }

  private static NBT concat(List<NBT> args) {
    Iterable<NBT> parts = args.size() == 1 && args.get(0) instanceof ListNBT packed ? packed : args;
    var strings = new StringBuilder();
    var items = new ListNBT();
    boolean lists = false;
    boolean texts = false;
    for (NBT part : parts) {
      if (part instanceof ListNBT values) {
        lists = true;
        values.forEach(items::add);
      } else {
        texts = true;
        strings.append(text(part));
      }
      if (lists && texts) throw new IllegalArgumentException("@concat cannot mix lists and strings");
    }
    return lists ? items : new StringNBT(strings.toString());
  }

  /**
   * Evaluates a built-in call on positional arguments. Results may share input values,
   * and {@code @put} and {@code @discard} modify their owned input. For discard, missing keys at any
   * depth silently skip only the affected path. Empty paths, non-string keys and
   * existing non-object parents are invalid.
   *
   * @param name the reserved operation name
   * @param args the evaluated arguments in call order
   * @return the operation result
   * @throws IllegalArgumentException if the operation, arguments, or requested path is invalid
   */
  static NBT apply(String name, List<NBT> args) {
    if (args.isEmpty()) {
      throw new IllegalArgumentException("Missing arguments to @" + name);
    }
    NBT first = args.get(0);
    var rest = args.subList(1, args.size());
    if (name.equals("get") || name.equals("put")) return access(name, args);
    var result = new CompoundNBT();
    switch (name) {
      case "concat" -> {
        return concat(args);
      }
      case "upper", "lower", "cap", "uncap" -> {
        if (args.size() != 1) throw new IllegalArgumentException("Expected one argument to @" + name);
        if (!(first instanceof ListNBT values)) return changeCase(name, first);
        var output = new ListNBT();
        for (NBT item : values) output.add(changeCase(name, item));
        return output;
      }
      case "repeat", "split", "join", "contains" -> {
        if (args.size() != 2) throw new IllegalArgumentException("Expected two arguments to @" + name);
        NBT second = args.get(1);
        if (name.equals("contains")) return NBT.wrap(membership(first).test(second));
        if (name.equals("repeat")) {
          if (!(second.asObject() instanceof Integer count) || count < 0) {
            throw new IllegalArgumentException("@repeat requires a nonnegative integer count");
          }
          return new StringNBT(text(first).repeat(count));
        }
        String separator = text(second);
        if (name.equals("join")) {
          var joined = new StringJoiner(separator);
          for (NBT item : list(first)) joined.add(text(item));
          return new StringNBT(joined.toString());
        }
        var parts = new ListNBT();
        String input = text(first);
        if (separator.isEmpty()) {
          input.codePoints().forEach(cp -> parts.add(new StringNBT(Character.toString(cp))));
        } else {
          for (String part : input.split(Pattern.quote(separator), -1)) parts.add(new StringNBT(part));
        }
        return parts;
      }
      case "concact" -> {
        var joined = new ListNBT();
        for (NBT arg : args) list(arg).forEach(joined::add);
        return joined;
      }
      case "flatten", "keys", "vals" -> {
        if (args.size() != 1) throw new IllegalArgumentException("Expected @" + name + "(object)");
        var values = new ListNBT();
        for (var entry : object(first).entrySet()) {
          if (name.equals("keys")) {
            values.add(new StringNBT(entry.getKey()));
          } else if (name.equals("vals")) {
            values.add(entry.getValue());
          } else {
            var pair = new ListNBT();
            pair.add(new StringNBT(entry.getKey()));
            pair.add(entry.getValue());
            values.add(pair);
          }
        }
        return values;
      }
      case "map" -> {
        if (args.size() != 2) {
          throw new IllegalArgumentException("Expected @map(keys, value)");
        }
        for (NBT k : list(first)) {
          result.directPut(key(k), args.get(1).copy());
        }
      }
      case "select" -> {
        object(first);
        for (NBT k : rest) {
          NBT value = child(first, k);
          if (value == null) throw new IllegalArgumentException("Missing key " + key(k));
          result.directPut(key(k), value);
        }
      }
      case "discard" -> {
        var base = object(first);
        paths: for (NBT k : rest) {
          var parent = base;
          if (k instanceof ListNBT path) {
            for (int i = 0; i < path.size() - 1; i++) {
              NBT child = parent.directGet(key(Objects.requireNonNull(path.get(i))));
              if (child == null) {
                continue paths;
              }
              parent = object(child);
            }
            if (path.isEmpty()) {
              throw new IllegalArgumentException("Empty discard path");
            }
            k = Objects.requireNonNull(path.get(path.size() - 1));
          }
          parent.remove(key(k));
        }
        return base;
      }
      case "union" -> {
        var seen = new LinkedHashSet<NBT>();
        for (NBT arg : args) {
          for (NBT entry : list(arg)) {
            seen.add(entry);
          }
        }
        return new ListNBT(new ArrayList<>(seen));
      }
      case "remove" -> {
        var removed = new HashSet<>(rest);
        var kept = new ListNBT();
        for (NBT entry : list(first)) {
          if (!removed.contains(entry)) {
            kept.add(entry);
          }
        }
        return kept;
      }
      default -> throw new IllegalArgumentException(name);
    }
    return result;
  }
}
