package io.viki.momentum.math.shape;

import io.viki.momentum.math.Vector2;

/**
 * Represents an immutable, thread-safe finite two-dimensional line segment as a shape.
 *
 * <p>This type belongs to the shape API because its domain is limited to the bounded interval between
 * two endpoints in two-dimensional space. It has no curvature or curve-specific behavior; values outside
 * the segment are available only when explicitly evaluating its supporting line.
 *
 * @param x1 first endpoint x coordinate
 * @param y1 first endpoint y coordinate
 * @param x2 second endpoint x coordinate
 * @param y2 second endpoint y coordinate
 */
public record Line(float x1, float y1, float x2, float y2) implements Shape<Line> {
  /** Absolute distance tolerance used by containment and contact tests. */
  private static final float EPSILON = 1.0E-6F;

  /**
   * Creates a segment from two endpoints.
   *
   * @param start first endpoint
   * @param end   second endpoint
   */
  public Line(Vector2 start, Vector2 end) {
    this(start.x(), start.y(), end.x(), end.y());
  }

  /**
   * Creates a segment from two endpoints.
   *
   * @param start first endpoint
   * @param end   second endpoint
   * @return new segment
   */
  public static Line of(Vector2 start, Vector2 end) {
    return new Line(start, end);
  }

  /**
   * Creates a segment from endpoint coordinates.
   *
   * @param x1 first endpoint x coordinate
   * @param y1 first endpoint y coordinate
   * @param x2 second endpoint x coordinate
   * @param y2 second endpoint y coordinate
   * @return new segment
   */
  public static Line of(float x1, float y1, float x2, float y2) {
    return new Line(x1, y1, x2, y2);
  }

  private static float cross(float ax, float ay, float bx, float by) {
    return ax * by - ay * bx;
  }

  /**
   * Returns the first endpoint.
   *
   * @return first endpoint
   */
  public Vector2 start() {
    return new Vector2(x1, y1);
  }

  /**
   * Returns the second endpoint.
   *
   * @return second endpoint
   */
  public Vector2 end() {
    return new Vector2(x2, y2);
  }

  /**
   * Returns the change in x coordinate from the first endpoint to the second.
   *
   * @return x-coordinate difference
   */
  public float deltaX() {
    return x2 - x1;
  }

  /**
   * Returns the change in y coordinate from the first endpoint to the second.
   *
   * @return y-coordinate difference
   */
  public float deltaY() {
    return y2 - y1;
  }

  /**
   * Returns the squared segment length.
   *
   * @return squared length
   */
  public float lengthSquared() {
    return deltaX() * deltaX() + deltaY() * deltaY();
  }

  /**
   * Returns the segment length.
   *
   * @return length
   */
  public float length() {
    return (float) Math.hypot(deltaX(), deltaY());
  }

  /**
   * Returns a point at the given position along the supporting line.
   *
   * <p>Values outside {@code [0, 1]} extrapolate beyond the segment.
   *
   * @param t interpolation parameter, where {@code 0} is the first endpoint and {@code 1} is the second
   * @return point at the requested position
   */
  public Vector2 pointAt(float t) {
    return new Vector2(x1 + deltaX() * t, y1 + deltaY() * t);
  }

  /**
   * Returns the projection parameter of a point onto this segment, clamped to the segment endpoints.
   *
   * <p>A segment whose endpoints coincide returns {@code 0}.
   *
   * @param x point x coordinate
   * @param y point y coordinate
   * @return clamped projection parameter in {@code [0, 1]}
   */
  public float closestParameter(float x, float y) {
    float squared = lengthSquared();
    if (squared == 0) {
      return 0;
    }
    return Math.max(0, Math.min(1, ((x - x1) * deltaX() + (y - y1) * deltaY()) / squared));
  }

  /**
   * Returns the point on this segment closest to the given coordinates.
   *
   * @param x point x coordinate
   * @param y point y coordinate
   * @return closest point on the segment
   */
  public Vector2 closestPoint(float x, float y) {
    return pointAt(closestParameter(x, y));
  }

  /**
   * Returns the point on this segment closest to the given point.
   *
   * @param point point to measure from
   * @return closest point on the segment
   */
  public Vector2 closestPoint(Vector2 point) {
    return closestPoint(point.x(), point.y());
  }

  /**
   * Returns the squared distance from this segment to the given coordinates.
   *
   * @param x point x coordinate
   * @param y point y coordinate
   * @return squared distance to the segment
   */
  public float distanceSquared(float x, float y) {
    float t = closestParameter(x, y);
    float dx = (x - x1) - deltaX() * t, dy = (y - y1) - deltaY() * t;
    return dx * dx + dy * dy;
  }

  /**
   * Returns the distance from this segment to the given coordinates.
   *
   * @param x point x coordinate
   * @param y point y coordinate
   * @return distance to the segment
   */
  public float distance(float x, float y) {
    return (float) Math.sqrt(distanceSquared(x, y));
  }

  /**
   * Returns the distance from this segment to the given point.
   *
   * @param point point to measure from
   * @return distance to the segment
   */
  public float distance(Vector2 point) {
    return distance(point.x(), point.y());
  }

  /**
   * Returns whether this segment intersects another segment.
   *
   * <p>Endpoint contact and collinear overlap count as intersections.
   *
   * @param other segment to test against
   * @return {@code true} if the segments intersect
   */
  public boolean intersects(Line other) {
    if (maxX() + EPSILON < other.minX() || other.maxX() + EPSILON < minX()
        || maxY() + EPSILON < other.minY() || other.maxY() + EPSILON < minY()) {
      return false;
    }
    if (contains(other.x1, other.y1) || contains(other.x2, other.y2)
        || other.contains(x1, y1) || other.contains(x2, y2)) {
      return true;
    }
    float a = cross(deltaX(), deltaY(), other.x1 - x1, other.y1 - y1);
    float b = cross(deltaX(), deltaY(), other.x2 - x1, other.y2 - y1);
    float c = cross(other.deltaX(), other.deltaY(), x1 - other.x1, y1 - other.y1);
    float d = cross(other.deltaX(), other.deltaY(), x2 - other.x1, y2 - other.y1);
    return (a < 0 && b > 0 || a > 0 && b < 0) && (c < 0 && d > 0 || c > 0 && d < 0);
  }

  @Override
  public float area() {
    return 0;
  }

  @Override
  public float centralX() {
    return x1 + deltaX() * 0.5F;
  }

  @Override
  public float centralY() {
    return y1 + deltaY() * 0.5F;
  }

  @Override
  public Vector2 center() {
    return new Vector2(centralX(), centralY());
  }

  @Override
  public boolean contains(float x, float y) {
    return distanceSquared(x, y) <= EPSILON * EPSILON;
  }

  @Override
  public Line scale(float sx, float sy) {
    return new Line(x1 * sx, y1 * sy, x2 * sx, y2 * sy);
  }

  @Override
  public Line translate(float tx, float ty) {
    return new Line(x1 + tx, y1 + ty, x2 + tx, y2 + ty);
  }

  @Override
  public float minX() {
    return Math.min(x1, x2);
  }

  @Override
  public float minY() {
    return Math.min(y1, y2);
  }

  @Override
  public float maxX() {
    return Math.max(x1, x2);
  }

  @Override
  public float maxY() {
    return Math.max(y1, y2);
  }

  /**
   * Returns the axis-aligned rectangle enclosing this segment.
   *
   * @return segment bounds
   */
  public Rectangle bounds() {
    return new Rectangle(minX(), minY(), maxX(), maxY());
  }

  /**
   * Converts this segment to double precision.
   *
   * @return double-precision segment
   */
  public Lined toLined() {
    return new Lined(x1, y1, x2, y2);
  }
}
