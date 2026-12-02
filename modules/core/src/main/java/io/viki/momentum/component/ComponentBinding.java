package io.viki.momentum.component;

import java.lang.invoke.MethodHandle;
import java.util.IdentityHashMap;
import java.util.Map;

/**
 * Immutable instance and dispatch metadata. Bound receiver state belongs to the component's owner.
 *
 * @param component parent component
 * @param priority  component priority
 * @param cascade   does the component cascade
 * @param handlers  the bound triggers
 */
public record ComponentBinding(Component component, int priority, boolean cascade,
                               Map<Trigger, MethodHandle> handlers) {
  /**
   * Creates a component binding.
   *
   * @param component parent component
   * @param priority  component priority
   * @param cascade   does the component cascade
   * @param handlers  the bound triggers
   */
  public ComponentBinding {
    if (component instanceof DataComponent && !handlers.isEmpty()) {
      throw new IllegalArgumentException("Data component cannot bind triggers: " + component.getClass().getName());
    }
    var compiled = new IdentityHashMap<Trigger, MethodHandle>();
    handlers.forEach((trigger, handler) -> compiled.put(trigger, trigger.spread(handler)));
    handlers = Map.copyOf(compiled);
  }
}
