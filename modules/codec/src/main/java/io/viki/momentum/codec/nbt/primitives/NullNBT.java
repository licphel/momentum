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
import io.viki.momentum.codec.nbt.DataType;
import io.viki.momentum.codec.nbt.NBT;
import io.viki.momentum.codec.streaming.BinaryBuffer;
import org.jspecify.annotations.Nullable;

/**
 * Null tag value, per-program singleton.
 */
public final class NullNBT implements NBT {
  public static final NullNBT INSTANCE = new NullNBT();
  public static final Codec<NullNBT> CODEC = new Codec<>() {
    @Override
    public NBT serialize(NullNBT value) {
      return value;
    }

    @Override
    public DataResult<NullNBT> deserialize(NBT nbt) {
      return nbt instanceof NullNBT value ? DataResult.success(value)
          : DataResult.failure("Expected NullNBT, got " + nbt.dataType());
    }

    @Override
    public void serialize(NullNBT value, BinaryBuffer buffer) {
    }

    @Override
    public DataResult<NullNBT> deserialize(BinaryBuffer buffer) {
      return DataResult.attempt(() -> INSTANCE);
    }
  };

  private NullNBT() {
  }

  @Override
  public DataType dataType() {
    return DataType.NULL;
  }

  @Override
  public @Nullable Object asObject() {
    return null;
  }

  @Override
  public NBT copy() {
    return INSTANCE;
  }

  @Override
  public String toString() {
    return "null";
  }
}
