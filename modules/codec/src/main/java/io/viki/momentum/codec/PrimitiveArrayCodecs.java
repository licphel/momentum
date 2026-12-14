package io.viki.momentum.codec;

import io.viki.momentum.codec.nbt.ListNBT;
import io.viki.momentum.codec.nbt.NBT;
import io.viki.momentum.codec.nbt.primitives.ByteArrayNBT;

import java.util.ArrayList;
import java.util.Objects;

/** Primitive array conversion without intermediate boxed collections. Stateless and thread-safe. */
final class PrimitiveArrayCodecs {
  static final Codec<byte[]> BYTE = Codec.ofResult(ByteArrayNBT::new, tag -> {
    if (tag instanceof ByteArrayNBT bytes) {
      return DataResult.success(bytes.get());
    }
    if (!(tag instanceof ListNBT list)) {
      return DataResult.failure("Expected list, got " + tag.dataType());
    }
    var errors = new ArrayList<String>();
    byte[] result = new byte[list.size()];
    for (int i = 0; i < result.length; i++) {
      var entry = Codec.BYTE.deserialize(Objects.<NBT>requireNonNull(list.get(i)));
      if (entry.error() != null) {
        for (String reason : entry.error()) errors.add("[" + i + "]: " + reason);
      }
      if (entry.value() != null) {
        result[i] = entry.value();
      }
    }
    return new DataResult<>(result, errors);
  });

  static final Codec<int[]> INT = Codec.ofResult(values -> {
    ListNBT list = new ListNBT();
    for (int value : values) {
      list.addInt(value);
    }
    return list;
  }, tag -> {
    if (!(tag instanceof ListNBT list)) {
      return DataResult.failure("Expected list, got " + tag.dataType());
    }
    var errors = new ArrayList<String>();
    int[] result = new int[list.size()];
    for (int i = 0; i < result.length; i++) {
      var entry = Codec.INT.deserialize(Objects.<NBT>requireNonNull(list.get(i)));
      if (entry.error() != null) {
        for (String reason : entry.error()) errors.add("[" + i + "]: " + reason);
      }
      if (entry.value() != null) {
        result[i] = entry.value();
      }
    }
    return new DataResult<>(result, errors);
  });

  static final Codec<long[]> LONG = Codec.ofResult(values -> {
    ListNBT list = new ListNBT();
    for (long value : values) {
      list.addLong(value);
    }
    return list;
  }, tag -> {
    if (!(tag instanceof ListNBT list)) {
      return DataResult.failure("Expected list, got " + tag.dataType());
    }
    var errors = new ArrayList<String>();
    long[] result = new long[list.size()];
    for (int i = 0; i < result.length; i++) {
      var entry = Codec.LONG.deserialize(Objects.<NBT>requireNonNull(list.get(i)));
      if (entry.error() != null) {
        for (String reason : entry.error()) errors.add("[" + i + "]: " + reason);
      }
      if (entry.value() != null) {
        result[i] = entry.value();
      }
    }
    return new DataResult<>(result, errors);
  });

  static final Codec<float[]> FLOAT = Codec.ofResult(values -> {
    ListNBT list = new ListNBT();
    for (float value : values) {
      list.addFloat(value);
    }
    return list;
  }, tag -> {
    if (!(tag instanceof ListNBT list)) {
      return DataResult.failure("Expected list, got " + tag.dataType());
    }
    var errors = new ArrayList<String>();
    float[] result = new float[list.size()];
    for (int i = 0; i < result.length; i++) {
      var entry = Codec.FLOAT.deserialize(Objects.<NBT>requireNonNull(list.get(i)));
      if (entry.error() != null) {
        for (String reason : entry.error()) errors.add("[" + i + "]: " + reason);
      }
      if (entry.value() != null) {
        result[i] = entry.value();
      }
    }
    return new DataResult<>(result, errors);
  });

  static final Codec<double[]> DOUBLE = Codec.ofResult(values -> {
    ListNBT list = new ListNBT();
    for (double value : values) {
      list.addDouble(value);
    }
    return list;
  }, tag -> {
    if (!(tag instanceof ListNBT list)) {
      return DataResult.failure("Expected list, got " + tag.dataType());
    }
    var errors = new ArrayList<String>();
    double[] result = new double[list.size()];
    for (int i = 0; i < result.length; i++) {
      var entry = Codec.DOUBLE.deserialize(Objects.<NBT>requireNonNull(list.get(i)));
      if (entry.error() != null) {
        for (String reason : entry.error()) errors.add("[" + i + "]: " + reason);
      }
      if (entry.value() != null) {
        result[i] = entry.value();
      }
    }
    return new DataResult<>(result, errors);
  });

  private PrimitiveArrayCodecs() {
  }
}
