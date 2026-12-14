package io.viki.momentum.codec;

import io.viki.momentum.codec.nbt.NBT;

import java.util.EnumMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;

/**
 * Encodes enum constants as NBT strings using the external names supplied to
 * {@link Codec#enumOf(Class, Function)}. Keeping these names stable allows Java constants
 * to be renamed or reordered without changing the serialized representation.
 *
 * <p>Each constant has one unique, nonblank name. Lookup is case-sensitive and preserves
 * whitespace. The codec is immutable and safe for concurrent use after construction.
 *
 * @param <E> the enum type represented by this codec
 */
public final class NamedEnumCodec<E extends Enum<E>> implements Codec<E> {
  private final Map<String, E> entries;
  private final List<String> names;
  private final EnumMap<E, String> keys;
  private final Class<E> type;

  /**
   * Captures the external names in declaration order. Subsequent operations use these
   * names without calling the mapping function again.
   *
   * @param type the enum class whose constants define the accepted values
   * @param key  supplies the external name for each constant
   * @throws IllegalArgumentException if a name is blank or shared by multiple constants
   */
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

  /**
   * Lists the names accepted by {@link #byName(String)} in enum declaration order.
   *
   * @return an immutable list of external names
   */
  public List<String> names() {
    return names;
  }

  /**
   * Resolves an exact external name. An unknown name produces an error listing the
   * accepted alternatives in declaration order.
   *
   * @param name the external name to match
   * @return the corresponding enum constant
   */
  public DataResult<E> byName(String name) {
    E value = entries.get(name);
    if (value == null) {
      return DataResult.failure("Unknown " + type.getSimpleName() + " '" + name + "', expected " + names);
    }
    return DataResult.success(value);
  }

  /**
   * Encodes a constant using its external name. The resulting string can be passed
   * to {@link #deserialize(NBT)} to recover the same constant.
   *
   * @param value the constant to encode
   * @return an NBT string containing the external name
   */
  @Override
  public NBT serialize(E value) {
    return Codec.STRING.serialize(keys.get(value));
  }

  /**
   * Decodes an NBT string using the exact matching rules of {@link #byName(String)}.
   * Numeric ordinals are invalid.
   *
   * @param value the NBT string containing an external name
   * @return the corresponding enum constant
   */
  @Override
  public DataResult<E> deserialize(NBT value) {
    return Codec.STRING.deserialize(value).flatMap(this::byName);
  }
}
