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

package io.viki.momentum.codec.nbt.primitives;

import io.viki.momentum.codec.Codec;
import io.viki.momentum.codec.DataResult;
import io.viki.momentum.codec.nbt.CompoundNBT;
import io.viki.momentum.codec.nbt.DataType;
import io.viki.momentum.codec.nbt.ListNBT;
import io.viki.momentum.codec.nbt.NBT;
import io.viki.momentum.codec.streaming.BinaryBuffer;

import java.util.Arrays;

/**
 * An NBT byte array tag wrapper — a type-safe alternative to storing a raw {@code byte[]}
 * as an {@code Object} in a {@link CompoundNBT} map or {@link ListNBT} list.
 * The array is cloned on construction to prevent external mutation.
 */
public final class ByteArrayNBT implements NBT {
  public static final Codec<ByteArrayNBT> CODEC = new Codec<>() {
    @Override
    public NBT serialize(ByteArrayNBT value) {
      return value;
    }

    @Override
    public DataResult<ByteArrayNBT> deserialize(NBT nbt) {
      return nbt instanceof ByteArrayNBT value ? DataResult.success(value)
          : DataResult.failure("Expected ByteArrayNBT, got " + nbt.dataType());
    }

    @Override
    public void serialize(ByteArrayNBT value, BinaryBuffer buffer) {
      byte[] bytes = value.get();
      buffer.writeInt(bytes.length);
      buffer.writeBytes(bytes);
    }

    @Override
    public DataResult<ByteArrayNBT> deserialize(BinaryBuffer buffer) {
      return DataResult.attempt(buffer::readInt).flatMap(size -> {
        if (size < 0 || size > buffer.readableBytes()) {
          return DataResult.failure("Invalid byte array size " + size);
        }
        return DataResult.success(new ByteArrayNBT(buffer.readBytes(size)));
      });
    }
  };

  private final byte[] value;

  /**
   * Wraps the given byte array.
   *
   * <p>We DO NOT copy intentionally for efficiency. If you want to secure, copy it yourself.
   *
   * @param value the binary value
   */
  public ByteArrayNBT(byte[] value) {
    this.value = value;
  }

  /**
   * Returns the wrapped byte array (copy). Modifying the returned array does not
   * affect the internal storage.
   *
   * @return the value
   */
  public byte[] get() {
    return value;
  }

  @Override
  public DataType dataType() {
    return DataType.BYTE_ARRAY;
  }

  @Override
  public Object asObject() {
    return value.clone();
  }

  @Override
  public NBT copy() {
    return new ByteArrayNBT(value.clone());
  }

  @Override
  public int hashCode() {
    return Arrays.hashCode(value);
  }

  @Override
  public boolean equals(Object obj) {
    if (this == obj) {
      return true;
    }
    if (!(obj instanceof ByteArrayNBT other)) {
      return false;
    }
    return Arrays.equals(value, other.value);
  }

  @Override
  public String toString() {
    return Arrays.toString(value);
  }
}