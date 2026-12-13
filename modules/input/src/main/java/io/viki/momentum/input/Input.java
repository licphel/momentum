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

package io.viki.momentum.input;

import io.viki.momentum.math.Direction;
import io.viki.momentum.math.Vector2d;

import java.util.Map;

/**
 * Unified digital and analog input state exposed by an input mapping.
 * Implementations are read from the thread that owns their input mapping.
 */
public interface Input {
  /** Inert input state returned when no control contributes a value. */
  Input EMPTY = new Input() {
  };

  /**
   * Combines live directional inputs into a two-axis input; opposing directions cancel.
   *
   * @param inputMap inputs keyed by their movement directions
   * @return live composite input that reads the supplied inputs when queried
   */
  static Input compositeVector2d(Map<Direction, Input> inputMap) {
    Direction[] directions = new Direction[inputMap.size()];
    Input[] inputs = new Input[directions.length];
    int index = 0;
    for (Map.Entry<Direction, Input> entry : inputMap.entrySet()) {
      directions[index] = entry.getKey();
      inputs[index] = entry.getValue();
      index++;
    }
    return new Input() {
      @Override
      public float value() {
        return (float) Math.min(1.0, Math.hypot(x(), y()));
      }

      @Override
      public boolean isDown() {
        return x() != 0 || y() != 0;
      }

      @Override
      public boolean pressed() {
        for (Input input : inputs) {
          if (input.pressed()) {
            return true;
          }
        }
        return false;
      }

      @Override
      public boolean repeated() {
        for (Input input : inputs) {
          if (input.repeated()) {
            return true;
          }
        }
        return false;
      }

      @Override
      public boolean released() {
        for (Input input : inputs) {
          if (input.released()) {
            return true;
          }
        }
        return false;
      }

      @Override
      public double x() {
        double x = 0;
        for (int i = 0; i < inputs.length; i++) {
          x += inputs[i].value() * directions[i].dirVec.x();
        }
        return x;
      }

      @Override
      public double y() {
        double y = 0;
        for (int i = 0; i < inputs.length; i++) {
          y += inputs[i].value() * directions[i].dirVec.y();
        }
        return y;
      }
    };
  }

  /**
   * Returns the strongest scalar value represented by this input.
   *
   * @return normalized scalar value, or zero when the input has no scalar component
   */
  default float value() {
    return 0.0F;
  }

  /**
   * Returns the latest sampled held state. A completed tap leaves this false.
   *
   * @return {@code true} when the input is held
   */
  default boolean isDown() {
    return false;
  }

  /**
   * Returns whether a press occurred this frame, even if the input was later released.
   *
   * @return {@code true} when a press transition occurred
   */
  default boolean pressed() {
    return false;
  }

  /**
   * Returns whether the input generated a repeat during this frame.
   *
   * @return {@code true} when a repeat event occurred
   */
  default boolean repeated() {
    return false;
  }

  /**
   * Returns whether the input was pressed or repeated during this frame.
   *
   * @return {@code true} when a press or repeat event occurred
   */
  default boolean pressedOrRepeated() {
    return pressed() || repeated();
  }

  /**
   * Returns whether a release occurred this frame. Both this and {@link #pressed()} can be true.
   *
   * @return {@code true} when a release transition occurred
   */
  default boolean released() {
    return false;
  }

  /**
   * Returns the retained or relative horizontal coordinate.
   *
   * @return horizontal coordinate, or zero when the input has no position component
   */
  default double x() {
    return 0.0;
  }

  /**
   * Returns the retained or relative vertical coordinate.
   *
   * @return vertical coordinate, or zero when the input has no position component
   */
  default double y() {
    return 0.0;
  }

  /**
   * Returns the current two-axis value as a double-precision vector.
   *
   * @return current position vector, using {@link Vector2d#ZERO} when both components are zero
   */
  default Vector2d position() {
    double x = x();
    double y = y();
    return x == 0.0 && y == 0.0 ? Vector2d.ZERO : new Vector2d(x, y);
  }

  /**
   * Returns the horizontal delta accumulated during this frame.
   *
   * @return horizontal frame delta, or zero when unsupported
   */
  default double deltaX() {
    return 0.0;
  }

  /**
   * Returns the vertical delta accumulated during this frame.
   *
   * @return vertical frame delta, or zero when unsupported
   */
  default double deltaY() {
    return 0.0;
  }

  /**
   * Returns this frame's two-axis change as a double-precision vector.
   *
   * @return current frame delta vector, using {@link Vector2d#ZERO} when both components are zero
   */
  default Vector2d delta() {
    double deltaX = deltaX();
    double deltaY = deltaY();
    return deltaX == 0.0 && deltaY == 0.0 ? Vector2d.ZERO : new Vector2d(deltaX, deltaY);
  }

  /**
   * Returns whether coordinates persist between frames.
   *
   * @return {@code true} when position values persist between frames
   */
  default boolean persistent() {
    return false;
  }
}
