package io.viki.momentum.component;

import org.jspecify.annotations.Nullable;

import java.lang.invoke.MethodHandle;
import java.util.*;

/**
 * Immutable component composition supporting typed lookup and synchronous trigger dispatch.
 *
 * <p>Bindings run in descending priority, retaining configuration order for ties. All component
 * instances remain in {@link #ordered()}, including repeated active component classes. Lookup selects
 * the first instance for each exact class or inherited component interface; superclass classes are
 * excluded. Multiple data components with the same concrete class are rejected.
 *
 * <p>Construction fixes the composition and captures fast lookup declarations available at that time.
 * The plan retains the supplied component instances and bound receivers without copying their state or
 * managing their cleanup. Definitions may share a plan when the components' own contracts permit it.
 *
 * <p>The plan's read-only lookup and dispatch metadata can be safely shared between threads after
 * publication. Concurrent or recursive dispatch requires independently owned argument arrays and
 * component receivers that support that use; dispatch itself provides no receiver synchronization.
 * Calls are synchronous, and handler failures propagate according to {@link #trigger(Trigger, Object...)}.
 *
 * <p>Construction orders bindings once in {@code O(n log n)}, in addition to indexing their contracts
 * and handlers. Class-based lookup is expected {@code O(1)}, and captured fast-key lookup is
 * {@code O(1)}. Dispatch visits only handlers bound to the requested trigger.
 */
public final class Components {
  /** Empty dispatch plan shared by definitions without component bindings. */
  public static final Components EMPTY = new Components(List.of());

  private final List<ComponentBinding> bindings;
  private final List<Component> ordered;
  private final @Nullable Component[] fast;
  private final Map<Class<?>, Component> instances;
  private final Map<Trigger, ComponentCall[]> calls;

  /**
   * Captures a fixed component composition and its lookup and dispatch contracts.
   *
   * @param components bindings in configuration order before priority ordering
   * @throws IllegalArgumentException if a concrete data component class occurs more than once
   */
  private Components(List<ComponentBinding> components) {
    var sorted = new ArrayList<>(components);
    sorted.sort(Comparator.comparingInt(ComponentBinding::priority).reversed());
    bindings = List.copyOf(sorted);
    var values = new ArrayList<Component>(sorted.size());
    instances = new IdentityHashMap<>(sorted.size());
    for (var binding : sorted) {
      var value = binding.component();
      var previous = instances.putIfAbsent(value.getClass(), value);
      if (previous != null && value instanceof DataComponent) {
        throw new IllegalArgumentException("Duplicate data component class: " + value.getClass().getName());
      }
      if (previous == null) {
        for (Class<?> type = value.getClass(); type != null; type = type.getSuperclass()) {
          indexInterfaces(type, value);
        }
      }
      values.add(value);
    }
    ordered = List.copyOf(values);
    fast = ComponentKey.snapshot(instances);
    var pending = new IdentityHashMap<Trigger, List<ComponentCall>>();
    for (var component : bindings) {
      component.handlers().forEach((trigger, handler) -> pending
          .computeIfAbsent(trigger, ignored -> new ArrayList<>())
          .add(new ComponentCall(handler, component.cascade())));
    }
    var compiled = new IdentityHashMap<Trigger, ComponentCall[]>();
    pending.forEach((trigger, handlers) -> compiled.put(trigger, handlers.toArray(ComponentCall[]::new)));
    calls = Map.copyOf(compiled);
  }

  /**
   * Creates an immutable dispatch plan from component bindings.
   *
   * @param components bindings to order and dispatch, in configuration order for priority ties
   * @return an empty shared plan when no bindings are supplied, or a new immutable plan
   * @throws IllegalArgumentException if a concrete data component class occurs more than once
   */
  public static Components of(List<ComponentBinding> components) {
    return components.isEmpty() ? EMPTY : new Components(components);
  }

  /**
   * Makes inherited component contracts available without changing an earlier lookup selection.
   *
   * @param type  declaration whose component interfaces are being exposed
   * @param value shared component instance implementing those contracts
   */
  private void indexInterfaces(Class<?> type, Component value) {
    for (var contract : type.getInterfaces()) {
      if (Component.class.isAssignableFrom(contract) && instances.putIfAbsent(contract, value) == null) {
        indexInterfaces(contract, value);
      }
    }
  }

  /**
   * Returns all component instances in descending priority, retaining configuration order for ties.
   *
   * <p>The list includes both active and data-only components. Repeated active component classes remain
   * separate entries, although typed lookup selects only the first matching instance.
   *
   * @return the immutable ordered list retaining this plan's shared component instances
   */
  public List<Component> ordered() {
    return ordered;
  }

  /**
   * Returns binding metadata for inspecting or reconstructing this plan's composition.
   *
   * <p>The list is fixed in dispatch order and includes data-only bindings. Its components and bound
   * receivers are the same shared instances used by this plan.
   *
   * @return the immutable binding snapshot in descending priority and configuration order for ties
   */
  public List<ComponentBinding> bindings() {
    return bindings;
  }

  /**
   * Finds the first binding in dispatch order by exact class or inherited component
   * interface in expected O(1). Superclasses are excluded. The index is read-only
   * after construction and returns shared instances.
   *
   * @param type the class key
   * @param <T>  component class type
   * @return the component, {@code null} if missing
   */
  @SuppressWarnings("all")
  public <T extends Component> @Nullable T get(Class<T> type) {
    return type.cast(instances.get(type));
  }

  /**
   * Finds the same shared component as class-based lookup using a reusable typed key.
   *
   * <p>A fast key captured when this plan was constructed uses its reserved slot. Ordinary keys and
   * fast keys declared later use the class index. Both paths select the first matching binding in
   * dispatch order and return {@code null} when the declared type has no matching component.
   *
   * @param key descriptor for an exact component class or inherited component interface
   * @param <T> component class or interface described by the key
   * @return the selected shared component, or {@code null} if no component matches the key
   */
  @SuppressWarnings("unchecked")
  public <T extends Component> @Nullable T get(ComponentKey<T> key) {
    int index = key.index();
    if (index < 0 || index >= fast.length) {
      return get(key.type());
    }
    return (T) fast[index];
  }

  /**
   * Checks the immutable dispatch table in expected O(1) before callers build arguments.
   *
   * @param trigger the shared trigger token to dispatch
   * @return whether the component group should handle this trigger
   */
  public boolean handles(Trigger trigger) {
    return calls.containsKey(trigger);
  }

  /**
   * Invokes matching handlers in descending priority, retaining list order for ties.
   * PASS continues. FAIL stops immediately. SUCCESS stops unless that component cascades.
   * A cascading SUCCESS survives later PASS responses, but a later FAIL takes precedence.
   * Returns PASS when no handler responds. Arguments are borrowed only for this call;
   * this method neither clears nor releases them. Ordinary varargs syntax allocates an
   * array; hot callers should pass an array acquired from the trigger and release in finally.
   *
   * @param trigger   the shared trigger token to dispatch
   * @param arguments argument values matching the trigger's declared parameter count and types
   * @return the combined result of the matching handlers
   * @throws IllegalArgumentException     if the argument count does not match the trigger
   * @throws IllegalStateException        if a handler returns {@code null}
   * @throws ComponentInvocationException if a handler throws a checked exception
   */
  public TriggerResult trigger(Trigger trigger, @Nullable Object... arguments) {
    trigger.checkCount(arguments);
    try {
      ComponentCall[] handlers = calls.get(trigger);
      if (handlers == null) {
        return trigger.validateEmpty(arguments);
      }
      TriggerResult handled = TriggerResult.PASS;
      for (ComponentCall call : handlers) {
        MethodHandle handler = call.handler();
        @Nullable TriggerResult result = (TriggerResult) handler.invokeExact(arguments);
        if (result == null) {
          throw new IllegalStateException("Component handler returned null for trigger " + trigger);
        }
        if (result == TriggerResult.FAIL) {
          return TriggerResult.FAIL;
        }
        if (result == TriggerResult.SUCCESS) {
          handled = TriggerResult.SUCCESS;
          if (!call.cascade()) {
            break;
          }
        }
      }
      return handled;
    } catch (RuntimeException | Error failure) {
      throw failure;
    } catch (Throwable failure) {
      throw new ComponentInvocationException(trigger, failure);
    }
  }
}
