package io.viki.momentum.component;

import org.jspecify.annotations.Nullable;

import java.util.Arrays;
import java.util.Map;
import java.util.Objects;

/**
 * Immutable descriptor for component lookup by a concrete class or component interface.
 *
 * <p>{@link #of(Class)} retains a class without reserving a fast slot. {@link #fast(Class)} reserves
 * one distinct process-local slot per declaration, including repeated declarations for the same type.
 * Declare and retain fast keys before constructing plans that capture their slots. Existing plans,
 * including a previously initialized {@link Components#EMPTY}, retain their original captured slots.
 *
 * <p>Fast declarations remain reserved for the lifetime of the component runtime. Slot numbers identify
 * lookup declarations rather than persistent component identities. {@link Components#get(ComponentKey)}
 * uses the class index for ordinary keys and fast keys declared after a plan captured its slots, so
 * declaration timing changes the lookup cost rather than its result.
 *
 * <p>Keys are immutable and safe to share between threads. Fast-key declaration is coordinated across
 * threads; component instances returned by a plan retain their own thread-safety requirements.
 *
 * @param <T> component class or interface described by this key
 */
public final class ComponentKey<T extends Component> {
  /** Marks a class-only key that has no reserved fast lookup slot. */
  private static final int UNINDEXED = -1;
  /** Process-wide fast-key declarations captured by newly constructed dispatch plans. */
  private static volatile Class<?>[] types = new Class<?>[0];

  private final Class<T> type;
  /** Reserved fast slot, or the unindexed sentinel for a class-only descriptor. */
  private final int index;

  private ComponentKey(Class<T> type, int index) {
    this.type = Objects.requireNonNull(type);
    this.index = index;
  }

  /**
   * Creates a typed class descriptor without reserving a process-local fast slot.
   *
   * <p>{@link Components#get(ComponentKey)} resolves this descriptor through the class index, with the
   * same selection and expected constant-time lookup as {@link Components#get(Class)}.
   *
   * @param type concrete component class or inherited component interface to identify
   * @param <T>  component class or interface described by the key
   * @return a new unindexed descriptor retaining the supplied class
   */
  public static <T extends Component> ComponentKey<T> of(Class<T> type) {
    return new ComponentKey<>(type, UNINDEXED);
  }

  /**
   * Reserves a new fast lookup declaration for a component class or interface.
   *
   * <p>Declare the key once and retain it before constructing plans that will capture its slot.
   * Repeated calls for the same type reserve independent slots; they do not retrieve an existing key.
   * Declaring a key does not expand the slots already captured by an existing plan. Such plans resolve
   * the key through the class index with the same lookup result.
   *
   * @param type concrete component class or inherited component interface to identify
   * @param <T>  component class or interface described by the key
   * @return a new immutable key with a distinct process-local slot
   */
  public static synchronized <T extends Component> ComponentKey<T> fast(Class<T> type) {
    int index = types.length;
    var key = new ComponentKey<>(type, index);
    var next = Arrays.copyOf(types, index + 1);
    next[index] = type;
    types = next;
    return key;
  }

  /**
   * Captures the values available for the fast declarations visible when a plan is constructed.
   *
   * <p>The returned array has one slot per captured declaration and retains the supplied component
   * references. Later fast declarations leave this snapshot unchanged.
   *
   * @param instances component values selected by exact class and supported interface aliases
   * @return a new snapshot whose elements are {@code null} when their declared type has no component
   */
  static @Nullable Component[] snapshot(Map<Class<?>, Component> instances) {
    var snapshot = types;
    var values = new Component[snapshot.length];
    for (int i = 0; i < snapshot.length; i++) {
      values[i] = instances.get(snapshot[i]);
    }
    return values;
  }

  /**
   * Returns the component class or interface retained by this descriptor.
   *
   * @return the declared component lookup type
   */
  public Class<T> type() {
    return type;
  }

  /**
   * Returns this declaration's reserved fast slot, when one exists.
   *
   * @return the process-local slot, or the unindexed sentinel for a class-only key
   */
  int index() {
    return index;
  }
}
