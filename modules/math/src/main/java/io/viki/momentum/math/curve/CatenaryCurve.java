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

package io.viki.momentum.math.curve;

import io.viki.momentum.math.Vector3;

/**
 * Immutable, thread-safe hanging catenary. Y increases upwards; Z is interpolated.
 * Vertical or coincident endpoints evaluate as a straight segment.
 *
 * @param vertex lowest point of the unbounded catenary
 * @param a      positive catenary constant
 * @param start  endpoint at the lower x bound
 * @param end    endpoint at the upper x bound
 */
public record CatenaryCurve(Vector3 vertex, float a, Vector3 start, Vector3 end) implements Curve {
  private static final double VERTICAL_EPSILON = 1E-6;
  private static final int SOLVER_ITERATIONS = 48;

  /**
   * Validates the catenary parameters.
   *
   * @param vertex the lowest point of the catenary in the x/y plane
   * @param a      the positive catenary constant
   * @param start  the endpoint at the lower x bound
   * @param end    the endpoint at the upper x bound
   */
  public CatenaryCurve {
    if (a <= 0) {
      throw new IllegalArgumentException("Catenary constant a must be positive, got: " + a);
    }
    if (start.x() > end.x()) {
      throw new IllegalArgumentException("Catenary start x must not exceed end x");
    }
  }

  /**
   * Creates a symmetric catenary through two points at equal height,
   * with the vertex sagging by {@code sag} below their midpoint.
   *
   * @param p1  first endpoint
   * @param p2  second endpoint
   * @param sag vertical drop from the line midpoint to the vertex; positive
   * @return a new catenary curve
   * @throws IllegalArgumentException if {@code sag} is not positive
   */
  public static CatenaryCurve create(Vector3 p1, Vector3 p2, float sag) {
    if (sag <= 0) {
      throw new IllegalArgumentException("Sag must be positive, got: " + sag);
    }
    Vector3 start = p1.x() <= p2.x() ? p1 : p2;
    Vector3 end = p1.x() <= p2.x() ? p2 : p1;
    double span = (double) end.x() - start.x();
    double midX = start.x() + span / 2;
    double midY = ((double) start.y() + end.y()) / 2;
    float midZ = (float) (((double) start.z() + end.z()) / 2);
    if (span < VERTICAL_EPSILON) {
      return new CatenaryCurve(new Vector3((float) midX, (float) midY, midZ), sag, start, end);
    }
    double halfSpan = span / 2;
    double halfRise = ((double) end.y() - start.y()) / 2;
    // Solve in dimensionless u=halfSpan/a; bisection avoids unstable Newton steps.
    double low = 0;
    double high = Math.min(1, 2 * sag / Math.hypot(halfSpan, halfRise));
    while (midpointSag(halfSpan, halfRise, high) < sag) {
      high *= 2;
    }
    for (int i = 0; i < SOLVER_ITERATIONS; i++) {
      double u = (low + high) / 2;
      if (midpointSag(halfSpan, halfRise, u) < sag) {
        low = u;
      } else {
        high = u;
      }
    }
    double u = (low + high) / 2;
    double constant = halfSpan / u;
    double slope = halfRise / (constant * Math.sinh(u));
    double shift = Math.copySign(Math.log(Math.abs(slope) + Math.hypot(slope, 1)), slope);
    double vertexX = midX - constant * shift;
    double vertexY = start.y() - constant * (Math.cosh(shift - u) - 1);
    return new CatenaryCurve(new Vector3((float) vertexX, (float) vertexY, midZ), (float) constant, start, end);
  }

  private static double midpointSag(double halfSpan, double halfRise, double u) {
    return Math.hypot(halfSpan * Math.sinh(u) / u, halfRise) * Math.tanh(u / 2);
  }

  @Override
  public Vector3 evaluate(float t) {
    if (t == 0) {
      return start;
    }
    if (t == 1) {
      return end;
    }
    double span = (double) end.x() - start.x();
    double x = start.x() + span * t;
    double y = start.y() + ((double) end.y() - start.y()) * t;
    if (span >= VERTICAL_EPSILON) {
      double left = ((double) start.x() - vertex.x()) / a;
      double right = ((double) end.x() - vertex.x()) / a;
      // Remove the endpoint chord to avoid vertical drift from float parameter rounding.
      double leftHeight = Math.cosh(left);
      double rightHeight = Math.cosh(right);
      y += a * (Math.cosh(left + (right - left) * t)
          - (leftHeight + (rightHeight - leftHeight) * t));
    }
    float z = (float) (start.z() + ((double) end.z() - start.z()) * t);
    return new Vector3((float) x, (float) y, z);
  }
}
