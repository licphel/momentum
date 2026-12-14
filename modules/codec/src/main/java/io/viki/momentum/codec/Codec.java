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

package io.viki.momentum.codec;

import io.viki.momentum.codec.nbt.*;
import io.viki.momentum.codec.nbt.primitives.*;
import io.viki.momentum.codec.streaming.BinaryBuffer;
import io.viki.momentum.util.Identifier;

import java.util.*;
import java.util.function.Function;
import java.util.function.Predicate;
import java.util.function.Supplier;

/**
 * Converts values to NBT and decodes NBT into {@link DataResult} instances.
 * Any NBT type can serve as the root. The default JSON and binary methods use the
 * same NBT mapping. Binary decoding can advance the buffer even on failure.
 * Discard a failed frame before retrying.
 *
 * <p>Diagnostics may accompany a partial value. Use {@link DataResult#orThrow()} when
 * only complete results are acceptable. Encoding errors propagate to the caller.
 *
 * <p>Implementations must be stateless and thread-safe. Supplied functions must
 * support concurrent calls when a codec is shared.
 *
 * @param <A> the value type
 */
public interface Codec<A> {
  /** Codec for string values. */
  Codec<String> STRING = ofResult(StringNBT::new, tag -> {
    if (tag instanceof StringNBT value) {
      return DataResult.success(value.get());
    }
    return DataResult.failure("Expected a string, got " + tag.dataType());
  });
  /** Codec for integer values. */
  Codec<Integer> INT = ofResult(IntNBT::new, tag -> {
    if (tag instanceof NumericNBT value) {
      return DataResult.success(value.asInt());
    }
    return DataResult.failure("Expected a number, got " + tag.dataType());
  });
  /** Codec for byte values. */
  Codec<Byte> BYTE = ofResult(ByteNBT::new, tag -> {
    if (tag instanceof NumericNBT value) {
      return DataResult.success(value.asByte());
    }
    return DataResult.failure("Expected a number, got " + tag.dataType());
  });
  /** Codec for short values. */
  Codec<Short> SHORT = ofResult(ShortNBT::new, tag -> {
    if (tag instanceof NumericNBT value) {
      return DataResult.success(value.asShort());
    }
    return DataResult.failure("Expected a number, got " + tag.dataType());
  });
  /** Codec for long values. */
  Codec<Long> LONG = ofResult(LongNBT::new, tag -> {
    if (tag instanceof NumericNBT value) {
      return DataResult.success(value.asLong());
    }
    return DataResult.failure("Expected a number, got " + tag.dataType());
  });
  /** Codec for float values. */
  Codec<Float> FLOAT = ofResult(FloatNBT::new, tag -> {
    if (tag instanceof NumericNBT value) {
      return DataResult.success(value.asFloat());
    }
    return DataResult.failure("Expected a number, got " + tag.dataType());
  });
  /** Codec for double values. */
  Codec<Double> DOUBLE = ofResult(DoubleNBT::new, tag -> {
    if (tag instanceof NumericNBT value) {
      return DataResult.success(value.asDouble());
    }
    return DataResult.failure("Expected a number, got " + tag.dataType());
  });
  /** Codec for boolean values. */
  Codec<Boolean> BOOLEAN = ofResult(BooleanNBT::new, tag -> {
    if (tag instanceof BooleanNBT value) {
      return DataResult.success(value.get());
    }
    return DataResult.failure("Expected a boolean, got " + tag.dataType());
  });
  /** Codec for identifiers represented by their string form. */
  Codec<Identifier> IDENTIFIER = STRING.xmap(Identifier::of, Identifier::toString);
  /** Codec for finite double values and string representations of positive or negative infinity. */
  Codec<Double> EXTENDED_DOUBLE = ifElse(value -> Double.isInfinite(value), tag -> tag instanceof StringNBT,
      STRING.flatXmap(text -> switch (text.toLowerCase(Locale.ROOT)) {
        case "inf", "+inf" -> DataResult.success(Double.POSITIVE_INFINITY);
        case "-inf", "ninf" -> DataResult.success(Double.NEGATIVE_INFINITY);
        default -> DataResult.failure("Expected inf/+inf/-inf, got " + text);
      }, value -> value > 0 ? "+inf" : "-inf"), DOUBLE);
  /** Codec for integer values and string representations of the minimum and maximum bounds. */
  Codec<Integer> INT_BOUND = ifElse(value -> value == Integer.MIN_VALUE || value == Integer.MAX_VALUE,
      tag -> tag instanceof StringNBT,
      STRING.flatXmap(text -> switch (text.toLowerCase(Locale.ROOT)) {
        case "inf", "+inf" -> DataResult.success(Integer.MAX_VALUE);
        case "-inf", "ninf" -> DataResult.success(Integer.MIN_VALUE);
        default -> DataResult.failure("Expected an integer bound, got " + text);
      }, value -> value == Integer.MIN_VALUE ? "-inf" : "+inf"), INT);

  /**
   * Creates a codec for integer lists.
   *
   * @return a list codec using {@link #INT} for each element
   */
  static Codec<List<Integer>> intList() {
    return INT.listOf();
  }

  /**
   * Creates a codec for long lists.
   *
   * @return a list codec using {@link #LONG} for each element
   */
  static Codec<List<Long>> longList() {
    return LONG.listOf();
  }

  /**
   * Creates a codec for float lists.
   *
   * @return a list codec using {@link #FLOAT} for each element
   */
  static Codec<List<Float>> floatList() {
    return FLOAT.listOf();
  }

  /**
   * Creates a codec for double lists.
   *
   * @return a list codec using {@link #DOUBLE} for each element
   */
  static Codec<List<Double>> doubleList() {
    return DOUBLE.listOf();
  }

  /**
   * Creates a codec for string lists.
   *
   * @return a list codec using {@link #STRING} for each element
   */
  static Codec<List<String>> stringList() {
    return STRING.listOf();
  }

  /**
   * Returns the codec for byte arrays.
   *
   * @return the byte-array codec
   */
  static Codec<byte[]> byteArray() {
    return PrimitiveArrayCodecs.BYTE;
  }

  /**
   * Returns the codec for integer arrays.
   *
   * @return the integer-array codec
   */
  static Codec<int[]> intArray() {
    return PrimitiveArrayCodecs.INT;
  }

  /**
   * Returns the codec for long arrays.
   *
   * @return the long-array codec
   */
  static Codec<long[]> longArray() {
    return PrimitiveArrayCodecs.LONG;
  }

  /**
   * Returns the codec for float arrays.
   *
   * @return the float-array codec
   */
  static Codec<float[]> floatArray() {
    return PrimitiveArrayCodecs.FLOAT;
  }

  /**
   * Returns the codec for double arrays.
   *
   * @return the double-array codec
   */
  static Codec<double[]> doubleArray() {
    return PrimitiveArrayCodecs.DOUBLE;
  }

  /**
   * Starts an immutable schema for mutable objects. The factory must return a fresh instance for each decode.
   *
   * @param factory creates the object populated during decoding
   * @param <A>     the object type
   * @return an empty object schema
   */
  static <A> ObjectCodec<A> object(Supplier<A> factory) {
    return new ObjectCodec<>(factory);
  }

  /**
   * Starts an immutable schema for records and other constructor-created values.
   *
   * @param <A> the value type
   * @return an empty constructor-based schema
   */
  static <A> RecordCodec<A> record() {
    return new RecordCodec<>();
  }

  /**
   * Selects a codec branch independently for encoding and decoding. Encoding may canonicalize shorthand accepted
   * by decoding.
   *
   * @param valueCondition selects the encoding branch from a value
   * @param dataCondition  selects the decoding branch from an NBT value
   * @param whenTrue       the branch used when its corresponding condition is true
   * @param whenFalse      the branch used when its corresponding condition is false
   * @param <A>            the value type
   * @return a codec that delegates to the selected branch
   */
  static <A> Codec<A> ifElse(Predicate<A> valueCondition, Predicate<NBT> dataCondition,
                             Codec<A> whenTrue, Codec<A> whenFalse) {
    return ofResult(value -> (valueCondition.test(value) ? whenTrue : whenFalse).serialize(value),
        tag -> (dataCondition.test(tag) ? whenTrue : whenFalse).deserialize(tag));
  }

  /**
   * Defers codec lookup until conversion, allowing recursive schemas without initialization cycles.
   *
   * @param supplier provides the codec used for each conversion
   * @param <A>      the value type
   * @return a codec that delegates conversions to the supplied codec
   */
  static <A> Codec<A> lazy(Supplier<? extends Codec<A>> supplier) {
    return ofResult(value -> supplier.get().serialize(value), tag -> supplier.get().deserialize(tag));
  }

  /**
   * Binds each constant once to an explicit, case-sensitive external name.
   * The names must be nonblank and unique. No Java constant names are inferred.
   *
   * @param type the enum class
   * @param key  supplies the external name for each constant
   * @param <E>  concrete enum type
   * @return a codec that matches the supplied names exactly
   * @throws IllegalArgumentException if a name is blank or shared by multiple constants
   */
  static <E extends Enum<E>> NamedEnumCodec<E> enumOf(Class<E> type, Function<E, String> key) {
    return new NamedEnumCodec<>(type, key);
  }

  /**
   * Dispatches an object schema by a discriminator field. The selected subtype receives
   * the entire compound during decoding. Encoding with the returned codec throws
   * {@link IllegalArgumentException} if a subtype produces a non-compound root or
   * defines the reserved discriminator field.
   *
   * @param field    the literal discriminator field name
   * @param keyCodec encodes and decodes discriminator values
   * @param keyOf    obtains the discriminator value for an object
   * @param variants selects the subtype codec for a discriminator value
   * @param <A>      the common value type
   * @param <K>      the discriminator type
   * @return a codec that reads and writes the discriminator with the selected subtype
   */
  static <A, K> Codec<A> dispatch(String field, Codec<K> keyCodec, Function<A, K> keyOf,
                                  Function<K, ? extends Codec<? extends A>> variants) {
    return objectResult(value -> {
      K key = keyOf.apply(value);
      NBT encoded = encodeVariant(variants.apply(key), value);
      if (!(encoded instanceof CompoundNBT object)) {
        throw new IllegalArgumentException("Dispatch variant must encode an object: " + key);
      }
      CompoundNBT result = object.copy();
      if (result.directGet(field) != null) {
        throw new IllegalArgumentException("Dispatch field conflicts with variant field: " + field);
      }
      keyCodec.writeField(result, field, key);
      return result;
    }, data -> keyCodec.readField(data, field).flatMap(key -> variants.apply(key).deserialize(data)));
  }

  /**
   * Encodes a value with the subtype codec selected by its discriminator.
   * The caller must pair the value with a codec for its actual subtype.
   *
   * @param <A> the common value type
   * @param codec the selected subtype codec
   * @param value the matching subtype instance
   * @return the encoded subtype before insertion of the discriminator
   */
  @SuppressWarnings("unchecked")
  private static <A> NBT encodeVariant(Codec<? extends A> codec, A value) {
    // The discriminator's keyOf/variants pair owns the association between subtype and codec.
    return ((Codec<A>) codec).serialize(value);
  }

  /**
   * Creates an object codec that requires a compound root before decoding.
   *
   * @param encoder converts a value to a compound tag
   * @param decoder converts a compound tag to a value
   * @param <A>     the value type
   * @return a codec with the supplied object mappings
   */
  static <A> Codec<A> object(Function<A, CompoundNBT> encoder, Function<CompoundNBT, A> decoder) {
    return objectResult(encoder, data -> DataResult.attempt(() -> decoder.apply(data)));
  }

  /**
   * Creates a codec whose decoder accepts only compound roots. Other roots produce a failure
   * without invoking the decoder. Partial values and diagnostics from the decoder are retained.
   *
   * @param <A> the value type
   * @param encoder converts a value to a compound tag
   * @param decoder decodes a compound into a complete, partial, or failed result
   * @return a compound codec with the supplied mappings
   */
  static <A> Codec<A> objectResult(Function<A, CompoundNBT> encoder, Function<CompoundNBT, DataResult<A>> decoder) {
    return ofResult(encoder::apply, tag -> tag instanceof CompoundNBT object
        ? decoder.apply(object) : DataResult.failure("Expected an object, got " + tag.dataType()));
  }

  /**
   * Creates a codec from the two NBT mapping functions directly.
   *
   * @param encoder converts a value to its NBT representation
   * @param decoder converts an NBT tree back to a value
   * @param <A>     the value type
   * @return the codec
   */
  static <A> Codec<A> of(Function<A, NBT> encoder, Function<NBT, A> decoder) {
    return ofResult(encoder, data -> DataResult.attempt(() -> decoder.apply(data)));
  }

  /**
   * Creates a codec that preserves partial values and diagnostics supplied by the decoder.
   * Runtime exceptions from the decoder become failures without a value. Exceptions from
   * the encoder propagate to the caller.
   *
   * @param <A> the value type
   * @param encoder converts a value to an NBT tree
   * @param decoder interprets an NBT tree and reports any diagnostics
   * @return a codec using the supplied conversions
   */
  static <A> Codec<A> ofResult(Function<A, NBT> encoder, Function<NBT, DataResult<A>> decoder) {
    return new Codec<>() {
      @Override
      public NBT serialize(A value) {
        return encoder.apply(value);
      }

      @Override
      public DataResult<A> deserialize(NBT nbt) {
        try {
          return decoder.apply(nbt);
        } catch (RuntimeException error) {
          return DataResult.failure(error.toString());
        }
      }
    };
  }

  /**
   * Creates a codec for a list of values, backed by a {@link ListNBT} root.
   * Diagnostics identify the original indices. Complete and partial elements retain
   * their relative order. Elements without a value are omitted from the result.
   *
   * @param element the element codec
   * @param <A>     the element type
   * @return a codec that converts lists using {@code element} for each item
   */
  static <A> Codec<List<A>> listOf(Codec<A> element) {
    return Codec.ofResult(
        values -> {
          ListNBT list = new ListNBT();
          int index = 0;
          for (A value : values) {
            try {
              list.add(element.serialize(value));
            } catch (IllegalArgumentException exception) {
              throw new IllegalArgumentException("Element [" + index + "]: " + exception.getMessage(), exception);
            }
            index++;
          }
          return list;
        },
        nbt -> {
          if (!(nbt instanceof ListNBT list)) {
            return DataResult.failure("Expected list, got " + nbt.dataType());
          }
          List<A> result = new ArrayList<>(list.size());
          var errors = new ArrayList<String>();
          for (int i = 0; i < list.size(); i++) {
            var item = element.deserialize(Objects.<NBT>requireNonNull(list.get(i)));
            if (item.error() != null) {
              for (String reason : item.error()) errors.add("[" + i + "]: " + reason);
            }
            if (item.value() != null) {
              result.add(item.value());
            }
          }
          return new DataResult<>(result, errors);
        });
  }

  /**
   * Represents an absent value as JSON/NBT null. Optional object fields may also be omitted.
   *
   * @return a codec that maps empty optionals to NBT null and back
   */
  default Codec<Optional<A>> optional() {
    return ofResult(value -> value.map(this::serialize).orElse(NullNBT.INSTANCE),
        tag -> tag instanceof NullNBT ? DataResult.success(Optional.empty()) : deserialize(tag).map(Optional::of));
  }

  /**
   * Checks a domain constraint in both directions. A rejected value produces a diagnostic
   * during decoding and an {@link IllegalArgumentException} during encoding.
   *
   * @param condition accepts values that satisfy the constraint
   * @param message   explains why a value is rejected
   * @return a codec that validates values both before encoding and after decoding
   */
  default Codec<A> validate(Predicate<? super A> condition, String message) {
    Function<A, A> checked = value -> {
      if (!condition.test(value)) {
        throw new IllegalArgumentException(message);
      }
      return value;
    };
    return flatXmap(value -> condition.test(value) ? DataResult.success(value) : DataResult.failure(message), checked);
  }

  /**
   * Replaces any decode result carrying diagnostics with a successful fallback.
   * This discards both the diagnostics and any partial value. Encoding is unchanged.
   *
   * @param fallback the value returned on decoding failure
   * @return a codec that uses the fallback for invalid input
   */
  default Codec<A> orElse(A fallback) {
    return orElseGet(() -> fallback);
  }

  /**
   * Requests a fallback for each decode result carrying diagnostics. A successful fallback
   * replaces both the diagnostics and any partial value. Encoding is unchanged.
   *
   * @param fallback supplies a value on decoding failure
   * @return a codec that uses a supplied fallback for invalid input
   */
  default Codec<A> orElseGet(Supplier<? extends A> fallback) {
    return ofResult(this::serialize, tag -> {
      var result = deserialize(tag);
      return result.error() == null ? result : DataResult.success(fallback.get());
    });
  }

  /**
   * Encodes a string-keyed object map. Keys are literal names, never compound paths.
   * Decoding retains complete and partial values, omits entries without values,
   * and reports diagnostics with their field names.
   *
   * @return a codec for maps whose values use this codec
   */
  default Codec<Map<String, A>> mapOf() {
    return objectResult(values -> {
      CompoundNBT data = new CompoundNBT();
      values.forEach((key, value) -> writeField(data, key, value));
      return data;
    }, data -> {
      Map<String, A> result = new LinkedHashMap<>();
      var errors = new ArrayList<String>();
      for (String key : data.keySet()) {
        var item = readField(data, key);
        if (item.error() != null) errors.addAll(item.error());
        if (item.value() != null) {
          result.put(key, item.value());
        }
      }
      return new DataResult<>(result, errors);
    });
  }

  /**
   * Reads a required field. Field names are literal, including names starting with {@code '$'}.
   *
   * @param object the compound value containing the field
   * @param name   the literal field name
   * @return the field result with contextual diagnostics, or a failure if the field is absent
   */
  default DataResult<A> readField(CompoundNBT object, String name) {
    NBT value = object.directGet(name);
    if (value == null) {
      return DataResult.failure("Missing field '" + name + "'");
    }
    var result = deserialize(value);
    return result.error() == null ? result : result.prefix("Field '" + name + "': ");
  }

  /**
   * Reads a field with a fallback used only when the field is absent.
   * Explicit null and invalid values are decoded normally.
   *
   * @param object   the compound value containing the field
   * @param name     the literal field name
   * @param fallback the value returned when the field is absent
   * @return the field result, or a successful result containing {@code fallback} if absent
   */
  default DataResult<A> readField(CompoundNBT object, String name, A fallback) {
    return object.directGet(name) != null ? readField(object, name) : DataResult.success(fallback);
  }

  /**
   * Encodes a value into a compound field using its literal name.
   *
   * @param object the compound value to update
   * @param name   the literal field name
   * @param value  the value to encode
   * @throws IllegalArgumentException if the value cannot be encoded
   */
  default void writeField(CompoundNBT object, String name, A value) {
    try {
      object.directPut(name, serialize(value));
    } catch (IllegalArgumentException exception) {
      throw new IllegalArgumentException("Field '" + name + "': " + exception.getMessage(), exception);
    }
  }

  /**
   * Creates a codec for lists of this codec's value type.
   *
   * @return a list codec that uses this codec for each element
   */
  default Codec<List<A>> listOf() {
    return listOf(this);
  }

  /**
   * Encodes a value as JSON. Any NBT root is supported; registry names in this format are persistent identifiers.
   *
   * @param value  the value to encode
   * @param pretty whether to include formatting whitespace
   * @return the JSON representation
   */
  default String toJson(A value, boolean pretty) {
    return JsonUtil.dump(serialize(value), pretty);
  }

  /**
   * Decodes one JSON value. A syntax error produces a failure without a value.
   *
   * @param json the JSON text to decode
   * @return the decoding result with any parsing or conversion diagnostics
   */
  default DataResult<A> fromJson(String json) {
    return DataResult.attempt(() -> JsonUtil.parseValue(json)).flatMap(this::deserialize);
  }

  /**
   * Converts a value to its NBT representation.
   *
   * @param value the value to encode
   * @return the NBT tree
   */
  NBT serialize(A value);

  /**
   * Converts an NBT tree back to a value.
   *
   * @param nbt the NBT tree to decode
   * @return a complete value or a failure that may include a partial value
   */
  DataResult<A> deserialize(NBT nbt);

  /**
   * Writes the value to a binary stream, using the NBT binary format.
   *
   * @param value  the value to encode
   * @param buffer the destination buffer
   */
  default void serialize(A value, BinaryBuffer buffer) {
    NBT nbt = serialize(value);
    buffer.write(nbt.dataType().id());
    buffer.writeNBT(nbt);
  }

  /**
   * Reads one binary NBT value. Failure does not restore the buffer position.
   *
   * @param buffer the source buffer
   * @return the decoding result with any stream or conversion diagnostics
   */
  default DataResult<A> deserialize(BinaryBuffer buffer) {
    return DataResult.attempt(() -> DataType.fromID(buffer.read()))
        .flatMap(type -> type.codec().deserialize(buffer))
        .flatMap(this::deserialize);
  }

  /**
   * Maps this codec to a different value type through a bidirectional conversion.
   *
   * <p>Encoding converts the target value back through {@code from} before
   * {@link #serialize}, and decoding applies {@code to} to complete and partial values
   * according to {@link DataResult#map(Function)}.
   * This is useful for wrapping raw types (UUIDs, instants) on top of an
   * existing codec.
   *
   * @param to   converts a value of this codec to the target type
   * @param from converts a value of the target type back to this codec's type
   * @param <B>  the target value type
   * @return the mapped codec
   */
  default <B> Codec<B> xmap(Function<? super A, ? extends B> to, Function<? super B, ? extends A> from) {
    return ofResult(value -> serialize(from.apply(value)), nbt -> deserialize(nbt).map(to));
  }

  /**
   * Adds a decoding step that can report diagnostics or produce a partial value.
   * The conversion follows {@link DataResult#flatMap(Function)} and retains earlier diagnostics.
   * Encoding applies the reverse conversion before using this codec.
   *
   * @param <B> the target value type
   * @param to converts an available value to a result of the target type
   * @param from converts a target value back to the original type
   * @return a codec that combines diagnostics from both decoding steps
   */
  default <B> Codec<B> flatXmap(Function<? super A, DataResult<B>> to, Function<? super B, ? extends A> from) {
    return ofResult(value -> serialize(from.apply(value)), nbt -> deserialize(nbt).flatMap(to));
  }
}
