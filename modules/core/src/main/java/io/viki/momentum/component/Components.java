package io.viki.momentum.component;

import org.jspecify.annotations.Nullable;

import java.lang.invoke.MethodHandle;
import java.util.*;

/**
 * Immutable dispatch plans shared by all instances of one definition. Construction sorts
 * once in O(n log n); dispatch is O(k) for handlers of the requested trigger only.
 * Concurrent and recursive dispatch use caller-owned argument arrays. Receiver thread
 * safety is not imposed by this dispatcher. Dispatch is synchronous and stops on failure.
 */
public final class Components {
  /** Empty dispatch plan shared by definitions without component bindings. */
  public static final Components EMPTY = new Components(List.of());

  private final List<ComponentBinding> bindings;
  private final List<Component> ordered;
  private final Map<Class<?>, Component> instances;
  private final Map<Trigger, ComponentCall[]> calls;

  private Components(List<ComponentBinding> components) {
    var sorted = new ArrayList<>(components);
    sorted.sort(Comparator.comparingInt(ComponentBinding::priority).reversed());
    bindings = List.copyOf(sorted);
    var values = new ArrayList<Component>(sorted.size());
    var index = new IdentityHashMap<Class<?>, Component>();
    for (var binding : sorted) {
      var value = binding.component();
      var previous = index.putIfAbsent(value.getClass(), value);
      if (previous != null && value instanceof DataComponent) {
        throw new IllegalArgumentException("Duplicate data component class: " + value.getClass().getName());
      }
      values.add(value);
    }
    ordered = List.copyOf(values);
    instances = Map.copyOf(index);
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
   */
  public static Components of(List<ComponentBinding> components) {
    return components.isEmpty() ? EMPTY : new Components(components);
  }

  /**
   * Returns the component bindings in descending priority order.
   *
   * @return an immutable ordered list of the bindings in this plan
   */
  public List<Component> ordered() {
    return ordered;
  }

  /**
   * Loading-time composition metadata. The returned list is an immutable snapshot.
   *
   * @return component bindings
   */
  public List<ComponentBinding> bindings() {
    return bindings;
  }

  /**
   * Finds any component by exact implementation class in O(1). Repeated dynamic classes
   * select the first in dispatch order. Data component classes are unique within a plan.
   * Interfaces and superclasses are not indexed. The returned instance is shared, not copied.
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
