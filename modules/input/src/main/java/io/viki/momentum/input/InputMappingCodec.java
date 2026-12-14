package io.viki.momentum.input;

import io.viki.momentum.codec.DataResult;
import io.viki.momentum.codec.Codec;
import io.viki.momentum.codec.nbt.CompoundNBT;
import io.viki.momentum.codec.nbt.NBT;
import io.viki.momentum.codec.streaming.BinaryBuffer;
import io.viki.momentum.util.InternalApi;

import java.util.HashMap;
import java.util.Map;

/**
 * Immutable session schema. The action order must match at both endpoints. Thread-safe.
 */
@InternalApi
final class InputMappingCodec implements Codec<HeadlessInputMapping> {
  private static final int DOWN = 1;
  private static final int PRESSED = 1 << 1;
  private static final int REPEATED = 1 << 2;
  private static final int RELEASED = 1 << 3;
  private static final int PERSISTENT = 1 << 4;
  private static final int VALUE = 1 << 5;
  private static final int X = 1 << 6;
  private static final int Y = 1 << 7;
  private static final int DX = 1 << 8;
  private static final int DY = 1 << 9;

  private final Action[] actions;
  private final Map<Action, Integer> indices = new HashMap<>();

  /**
   * Creates a codec for the supplied ordered action schema.
   *
   * @param actions actions whose order defines the binary representation
   * @throws IllegalArgumentException if the schema contains a duplicate action
   */
  InputMappingCodec(Action[] actions) {
    this.actions = actions.clone();
    for (int i = 0; i < actions.length; i++) {
      if (indices.put(actions[i], i) != null) {
        throw new IllegalArgumentException("Duplicate action: " + actions[i]);
      }
    }
  }

  /**
   * Encodes the supported state kind and transient flags into one byte.
   *
   * @param input input state to encode
   * @return packed state flags
   */
  private static int flags(Input input) {
    return (input.isDown() ? DOWN : 0) | (input.pressed() ? PRESSED : 0)
        | (input.repeated() ? REPEATED : 0) | (input.released() ? RELEASED : 0)
        | (input.persistent() ? PERSISTENT : 0) | (input.value() != 0 ? VALUE : 0)
        | (input.x() != 0 ? X : 0) | (input.y() != 0 ? Y : 0)
        | (input.deltaX() != 0 ? DX : 0) | (input.deltaY() != 0 ? DY : 0);
  }

  /**
   * Reconstructs an immutable unified state from packed flags.
   *
   * @param f     packed key flags
   * @param value normalized key value
   * @return decoded input state
   */
  private static Input state(int f, float value, double x, double y,
                             double deltaX, double deltaY) {
    return new HeadlessInputMapping.Snapshot(value,
        (f & DOWN) != 0, (f & PRESSED) != 0, (f & REPEATED) != 0, (f & RELEASED) != 0,
        x, y, deltaX, deltaY, (f & PERSISTENT) != 0);
  }

  @Override
  public NBT serialize(HeadlessInputMapping mapping) {
    CompoundNBT tag = new CompoundNBT();
    mapping.inputs.forEach((action, input) -> {
      CompoundNBT entry = new CompoundNBT();
      entry.putInt("flags", flags(input));
      entry.putFloat("value", input.value());
      entry.putDouble("x", input.x());
      entry.putDouble("y", input.y());
      entry.putDouble("dx", input.deltaX());
      entry.putDouble("dy", input.deltaY());
      entry.putBoolean("persistent", input.persistent());
      tag.putCompound(action.name(), entry);
    });
    return tag;
  }

  @Override
  public DataResult<HeadlessInputMapping> deserialize(NBT nbt) {
    if (!(nbt instanceof CompoundNBT tag)) {
      return DataResult.failure("Expected input compound");
    }
    HeadlessInputMapping result = new HeadlessInputMapping();
    for (Action action : actions) {
      tag.getCompound(action.name()).ifPresent(e -> {
        int f = e.getInt("flags", 0);
        result.set(action, state(f, e.getFloat("value", 0F), e.getDouble("x", 0D),
            e.getDouble("y", 0D), e.getDouble("dx", 0D), e.getDouble("dy", 0D)));
      });
    }
    return DataResult.success(result);
  }

  @Override
  public void serialize(HeadlessInputMapping mapping, BinaryBuffer buffer) {
    buffer.writeVarInt(mapping.inputs.size());
    mapping.inputs.forEach((action, input) -> {
      Integer index = indices.get(action);
      if (index == null) {
        throw new IllegalArgumentException("Action outside input schema: " + action);
      }
      buffer.writeVarInt(index);
      int f = flags(input);
      buffer.writeVarInt(f);
      {
        if ((f & VALUE) != 0) {
          buffer.write((byte) Math.round(Math.max(-1, Math.min(1, input.value())) * 127));
        }
      }
      {
        if (input.x() != 0) {
          buffer.writeDoubleAsFloat16(input.x());
        }
        if (input.y() != 0) {
          buffer.writeDoubleAsFloat16(input.y());
        }
        if (input.deltaX() != 0) {
          buffer.writeDoubleAsFloat16(input.deltaX());
        }
        if (input.deltaY() != 0) {
          buffer.writeDoubleAsFloat16(input.deltaY());
        }
      }
    });
  }

  @Override
  public DataResult<HeadlessInputMapping> deserialize(BinaryBuffer buffer) {
    try {
      return readMapping(buffer);
    } catch (RuntimeException error) {
      return DataResult.failure(error.toString());
    }
  }

  private DataResult<HeadlessInputMapping> readMapping(BinaryBuffer buffer) {
    int count = buffer.readVarInt();
    if (count < 0 || count > actions.length) {
      return DataResult.failure("Invalid input count: " + count);
    }
    HeadlessInputMapping result = new HeadlessInputMapping();
    for (int i = 0; i < count; i++) {
      int index = buffer.readVarInt();
      if (index < 0 || index >= actions.length || result.inputs.containsKey(actions[index])) {
        return DataResult.failure("Invalid or duplicate input index: " + index);
      }
      int f = buffer.readVarInt();
      float value = (f & VALUE) == 0 ? 0 : buffer.read() / 127F;
      double x = (f & X) == 0 ? 0 : buffer.readDoubleFromFloat16();
      double y = (f & Y) == 0 ? 0 : buffer.readDoubleFromFloat16();
      double dx = (f & DX) == 0 ? 0 : buffer.readDoubleFromFloat16();
      double dy = (f & DY) == 0 ? 0 : buffer.readDoubleFromFloat16();
      Input input = state(f, value, x, y, dx, dy);
      result.set(actions[index], input);
    }
    return DataResult.success(result);
  }
}
