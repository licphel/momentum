package io.viki.momentum.codec;

import io.viki.momentum.codec.nbt.NBT;
import java.util.EnumMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;

/**
 * Immutable lookup for explicit external names. Safe for concurrent use after construction.
 */
final class NamedEnumCodec<E extends Enum<E>> implements Codec<E> {
  private final Map<String, E> entries;
  private final List<String> names;
  private final EnumMap<E, String> keys;
  private final Class<E> type;

  NamedEnumCodec(Class<E> type, Function<E, String> key) {
    this.type = type;
    keys = new EnumMap<>(type);
    var values = new LinkedHashMap<String, E>();
    for (E entry : type.getEnumConstants()) {
      String name = key.apply(entry);
      keys.put(entry, name);
      if (name.isBlank() || values.putIfAbsent(name, entry) != null) {
        throw new IllegalArgumentException("Invalid or duplicate " + type.getSimpleName() + " name '" + name + "'");
      }
    }
    names = List.copyOf(values.keySet());
    entries = Map.copyOf(values);
  }

  public List<String> names() {
    return names;
  }

  public E byName(String name) {
    E value = entries.get(name);
    if (value == null) {
      throw new IllegalArgumentException("Unknown " + type.getSimpleName() + " '" + name + "', expected " + names);
    }
    return value;
  }

  @Override
  public NBT serialize(E value) {
    return Codec.STRING.serialize(keys.get(value));
  }

  @Override
  public E deserialize(NBT value) {
    return byName(Codec.STRING.deserialize(value));
  }
}
