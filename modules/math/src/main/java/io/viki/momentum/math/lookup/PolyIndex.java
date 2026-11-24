package io.viki.momentum.math.lookup;

import io.viki.momentum.math.shape.Polyd;
import io.viki.momentum.math.shape.Rectangled;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.function.Consumer;

/**
 * Provides a query-oriented, median-split AABB hierarchy for world-space polygons.
 * Point queries include boundary contact; polygon queries test interior overlap.
 * Bounds queries return broad-phase candidates, including touching bounds.
 *
 * <p>Confined to one owner thread during modification and lazy rebuilding. After an explicit
 * rebuild and safe publication, concurrent read-only queries are supported. Query callbacks
 * must not modify this index. Queries allocate nothing after rebuilding, excluding callbacks.
 * Typical query cost is O(log n + candidates), worst case O(n), plus exact shape tests.
 *
 * @param <T> value type associated with each registered polygon
 */
public final class PolyIndex<T> {
  /** Initial capacity for registered polygons and hierarchy nodes. */
  private static final int INITIAL_CAPACITY = 16;
  /** Rebuild when total branch perimeter doubles relative to the last balanced build. */
  private static final double REBUILD_COST_RATIO = 2;
  private final ArrayList<Entry<T>> entries = new ArrayList<>();
  private double[] minX = new double[INITIAL_CAPACITY], minY = new double[INITIAL_CAPACITY];
  private double[] maxX = new double[INITIAL_CAPACITY], maxY = new double[INITIAL_CAPACITY];
  private int[] parent = new int[INITIAL_CAPACITY], escape = new int[INITIAL_CAPACITY];
  private @Nullable Object[] leaves = new Object[INITIAL_CAPACITY];
  private int nodes;
  private boolean dirty;
  private double buildCost, currentCost;

  /**
   * Registers a polygon and its associated value.
   *
   * <p>Empty polygons are valid registrations but never match a query. Each call creates an independent
   * registration, even when the polygon and value match an existing registration.
   *
   * @param polygon polygon to register
   * @param value value supplied to callbacks for matching queries
   * @return handle for updating or removing the registration
   */
  public Entry<T> add(Polyd polygon, T value) {
    Entry<T> entry = new Entry<>(this, polygon, value, entries.size());
    entries.add(entry);
    dirty = true;
    return entry;
  }

  /**
   * Returns the number of active registrations.
   *
   * @return active registration count
   */
  public int size() {
    return entries.size();
  }

  /**
   * Removes all registrations and invalidates their handles.
   */
  public void clear() {
    for (Entry<T> entry : entries) {
      entry.active = false;
      entry.node = -1;
    }
    entries.clear();
    Arrays.fill(leaves, 0, nodes, null);
    nodes = 0;
    dirty = false;
    currentCost = buildCost = 0;
  }

  /**
   * Rebuilds a balanced, compact hierarchy from the current registrations.
   *
   * <p>The operation is expected to take O(n log n) time and retain O(n) hierarchy storage. An explicit
   * rebuild is required before publishing the index for concurrent read-only queries.
   */
  public void rebuild() {
    Arrays.fill(leaves, 0, nodes, null);
    nodes = 0;
    currentCost = 0;
    int count = entries.size();
    ensureCapacity(Math.max(0, count * 2 - 1));
    if (count != 0) {
      build(0, count, -1);
    }
    buildCost = currentCost;
    dirty = false;
  }

  /**
   * Reports values whose polygons contain the specified point.
   *
   * <p>Boundary contact counts as containment. A pending rebuild is performed before the query.
   *
   * @param x point x coordinate
   * @param y point y coordinate
   * @param result callback receiving each matching value
   */
  public void queryPoint(double x, double y, Consumer<? super T> result) {
    if (dirty) {
      rebuild();
    }
    for (int node = 0; node < nodes; ) {
      if (x < minX[node] || x > maxX[node] || y < minY[node] || y > maxY[node]) {
        node = escape[node];
        continue;
      }
      Entry<T> entry = leaf(node++);
      if (entry != null && entry.polygon.contains(x, y)) {
        result.accept(entry.value);
      }
    }
  }

  /**
   * Reports values whose polygons have interior overlap with the specified area.
   *
   * <p>Boundary-only contact does not count as an overlap. A pending rebuild is performed before the
   * query, and an empty area produces no results.
   *
   * @param area polygon area to test
   * @param result callback receiving each matching value
   */
  public void query(Polyd area, Consumer<? super T> result) {
    if (dirty) {
      rebuild();
    }
    if (area.isEmpty()) {
      return;
    }
    Rectangled bounds = area.bounds();
    for (int node = 0; node < nodes; ) {
      if (!overlaps(node, bounds)) {
        node = escape[node];
        continue;
      }
      Entry<T> entry = leaf(node++);
      if (entry != null && entry.polygon.intersects(area)) {
        result.accept(entry.value);
      }
    }
  }

  /**
   * Reports values whose non-empty polygon bounds overlap the specified inclusive bounds.
   *
   * <p>This is a broad-phase query only; callers must perform any additional narrow-phase shape test.
   *
   * @param area bounds to test
   * @param result callback receiving each candidate value
   */
  public void queryBounds(Rectangled area, Consumer<? super T> result) {
    if (dirty) {
      rebuild();
    }
    for (int node = 0; node < nodes; ) {
      if (!overlaps(node, area)) {
        node = escape[node];
        continue;
      }
      Entry<T> entry = leaf(node++);
      if (entry != null && !entry.polygon.isEmpty()) {
        result.accept(entry.value);
      }
    }
  }

  private boolean overlaps(int node, Rectangled area) {
    return minX[node] <= area.maxX() && maxX[node] >= area.minX()
        && minY[node] <= area.maxY() && maxY[node] >= area.minY();
  }

  @SuppressWarnings("unchecked")
  private @Nullable Entry<T> leaf(int node) {
    return (Entry<T>) leaves[node];
  }

  /**
   * Builds a subtree for a range of registrations.
   *
   * @param from inclusive start of the registration range
   * @param to exclusive end of the registration range
   * @param ancestor parent node index, or {@code -1} for the root
   * @return root node index of the built subtree
   */
  private int build(int from, int to, int ancestor) {
    int node = nodes++;
    parent[node] = ancestor;
    if (to - from == 1) {
      Entry<T> entry = entries.get(from);
      entry.node = node;
      leaves[node] = entry;
      setBounds(node, entry.polygon);
    } else {
      double lowX = Double.POSITIVE_INFINITY, lowY = lowX;
      double highX = Double.NEGATIVE_INFINITY, highY = highX;
      for (int i = from; i < to; i++) {
        Polyd p = entries.get(i).polygon;
        lowX = Math.min(lowX, p.centralX());
        highX = Math.max(highX, p.centralX());
        lowY = Math.min(lowY, p.centralY());
        highY = Math.max(highY, p.centralY());
      }
      int middle = (from + to) >>> 1;
      partition(from, to, middle, highX - lowX >= highY - lowY);
      int left = build(from, middle, node);
      int right = build(middle, to, node);
      mergeBounds(node, left, right);
      currentCost += cost(node);
    }
    escape[node] = nodes;
    return node;
  }

  /**
   * Partitions registrations around their median centroid along one coordinate axis.
   *
   * <p>Three-way median selection handles coincident centroids without quadratic partitioning.
   *
   * @param from inclusive start of the registration range
   * @param to exclusive end of the registration range
   * @param middle target median position
   * @param xAxis whether to partition by x coordinates instead of y coordinates
   */
  private void partition(int from, int to, int middle, boolean xAxis) {
    while (to - from > 1) {
      double pivot = center(entries.get((from + to) >>> 1), xAxis);
      int low = from, cursor = from, high = to;
      while (cursor < high) {
        int comparison = Double.compare(center(entries.get(cursor), xAxis), pivot);
        if (comparison < 0) {
          swap(low++, cursor++);
        } else if (comparison > 0) {
          swap(cursor, --high);
        } else {
          cursor++;
        }
      }
      if (middle < low) {
        to = low;
      } else if (middle >= high) {
        from = high;
      } else {
        return;
      }
    }
  }

  private double center(Entry<T> entry, boolean xAxis) {
    return xAxis ? entry.polygon.centralX() : entry.polygon.centralY();
  }

  private void swap(int a, int b) {
    Entry<T> first = entries.get(a), second = entries.get(b);
    entries.set(a, second);
    second.slot = a;
    entries.set(b, first);
    first.slot = b;
  }

  /**
   * Updates hierarchy bounds after a registered polygon changes.
   *
   * @param entry registration whose polygon changed
   */
  private void refit(Entry<T> entry) {
    int node = entry.node;
    setBounds(node, entry.polygon);
    for (node = parent[node]; node >= 0; node = parent[node]) {
      double previous = cost(node);
      int left = node + 1, right = escape[left];
      double a = minX[node], b = minY[node], c = maxX[node], d = maxY[node];
      mergeBounds(node, left, right);
      currentCost += cost(node) - previous;
      if (a == minX[node] && b == minY[node] && c == maxX[node] && d == maxY[node]) {
        break;
      }
    }
    if (currentCost > buildCost * REBUILD_COST_RATIO) {
      dirty = true;
    }
  }

  private void setBounds(int node, Polyd shape) {
    minX[node] = shape.minX();
    minY[node] = shape.minY();
    maxX[node] = shape.maxX();
    maxY[node] = shape.maxY();
  }

  private void mergeBounds(int node, int left, int right) {
    minX[node] = Math.min(minX[left], minX[right]);
    minY[node] = Math.min(minY[left], minY[right]);
    maxX[node] = Math.max(maxX[left], maxX[right]);
    maxY[node] = Math.max(maxY[left], maxY[right]);
  }

  private double cost(int node) {
    return maxX[node] - minX[node] + maxY[node] - minY[node];
  }

  private void ensureCapacity(int required) {
    if (required <= leaves.length) {
      return;
    }
    int capacity = Math.max(required, leaves.length * 2);
    leaves = Arrays.copyOf(leaves, capacity);
    minX = Arrays.copyOf(minX, capacity);
    minY = Arrays.copyOf(minY, capacity);
    maxX = Arrays.copyOf(maxX, capacity);
    maxY = Arrays.copyOf(maxY, capacity);
    parent = Arrays.copyOf(parent, capacity);
    escape = Arrays.copyOf(escape, capacity);
  }

  /**
   * Represents an independent polygon registration and its associated value.
   *
   * <p>Identical polygons and values may be registered more than once. Closing an entry removes only
   * that registration from its owning index.
   *
   * @param <T> value type associated with the polygon
   */
  public static final class Entry<T> implements AutoCloseable {
    private final PolyIndex<T> owner;
    private final T value;
    private Polyd polygon;
    private int slot, node = -1;
    private boolean active = true;

    private Entry(PolyIndex<T> owner, Polyd polygon, T value, int slot) {
      this.owner = owner;
      this.polygon = polygon;
      this.value = value;
      this.slot = slot;
    }

    /**
     * Returns the value associated with this registration.
     *
     * @return registered value
     */
    public T value() {
      return value;
    }

    /**
     * Returns the current polygon for this registration.
     *
     * @return current polygon
     */
    public Polyd polygon() {
      return polygon;
    }

    /**
     * Replaces the polygon associated with this registration.
     *
     * <p>The index is updated immediately unless a batch rebuild is already pending.
     *
     * @param polygon replacement polygon
     * @throws IllegalStateException if this registration has been closed
     */
    public void update(Polyd polygon) {
      if (!active) {
        throw new IllegalStateException("Cannot update a removed polygon registration");
      }
      this.polygon = polygon;
      if (!owner.dirty) {
        owner.refit(this);
      }
    }

    /**
     * Removes this registration from its owning index.
     *
     * <p>Closing an already closed registration has no effect. Rebuilding is deferred until the next
     * query or an explicit call to {@link PolyIndex#rebuild()}.
     */
    @Override
    public void close() {
      if (!active) {
        return;
      }
      active = false;
      int last = owner.entries.size() - 1;
      Entry<T> moved = owner.entries.remove(last);
      if (slot != last) {
        owner.entries.set(slot, moved);
        moved.slot = slot;
      }
      if (node >= 0) {
        owner.leaves[node] = null;
      }
      node = -1;
      owner.dirty = true;
    }
  }
}
