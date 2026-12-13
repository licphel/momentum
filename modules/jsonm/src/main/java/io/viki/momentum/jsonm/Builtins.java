package io.viki.momentum.jsonm;

import io.viki.momentum.codec.nbt.CompoundNBT;
import io.viki.momentum.codec.nbt.ListNBT;
import io.viki.momentum.codec.nbt.NBT;
import io.viki.momentum.codec.nbt.primitives.StringNBT;

import java.util.*;

/**
 * Defines JSONM operations on evaluated values. Calls have no shared mutable state,
 * but callers must own mutable arguments that an operation may modify.
 */
final class Builtins {
  /** Call names reserved for built-in operations before resource lookup. */
  static final Set<String> NAMES = Set.of("get", "map", "select", "discard", "remove", "union");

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

  /**
   * Selects one required child. An object key is interpreted literally, even when it contains dots.
   *
   * @param value the list or object to inspect
   * @param key the zero-based integer index or string key
   * @return the selected value
   * @throws IllegalArgumentException if the key is incompatible or the child is absent
   */
  private static NBT index(NBT value, NBT key) {
    NBT result;
    if (value instanceof ListNBT list) {
      if (!(key.asObject() instanceof Integer i)) {
        throw new IllegalArgumentException("Expected integer list index, got " + key.asObject());
      }
      if (i < 0 || i >= list.size()) {
        throw new IllegalArgumentException("Index " + i + " outside list of size " + list.size());
      }
      result = list.get(i);
    } else {
      result = object(value).directGet(key(key));
    }
    if (result == null) {
      throw new IllegalArgumentException("Missing key " + key.asObject());
    }
    return result;
  }

  /**
   * Evaluates a built-in call on positional arguments. Results may share input values,
   * and {@code @discard} removes fields from the supplied object. Missing keys at any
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
    if (name.equals("get")) {
      if (rest.isEmpty()) {
        throw new IllegalArgumentException("Expected @get(value, key, ...)");
      }
      NBT current = first;
      for (int i = 0; i < rest.size(); i++) {
        try {
          current = index(current, rest.get(i));
        } catch (IllegalArgumentException cause) {
          throw new IllegalArgumentException("@get step " + (i + 1) + " -> " + cause.getMessage(), cause);
        }
      }
      return current;
    }
    var result = new CompoundNBT();
    switch (name) {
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
          result.directPut(key(k), index(first, k));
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
