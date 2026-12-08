package io.viki.momentum.event;

import io.viki.momentum.util.InternalApi;
import org.jspecify.annotations.Nullable;

import java.lang.reflect.*;
import java.util.Arrays;
import java.util.HashMap;
import java.util.Map;
import java.util.Objects;

/**
 * Defines generic compatibility between a subscription and a published event signature.
 *
 * <p>Subscriptions are validated before registration. Matching respects invariant arguments,
 * explicit wildcard bounds, and declared generic ancestry. Erased arguments remain unknown and
 * can match only requirements provable from their declared bounds.
 *
 * <p>This helper owns no mutable state and is safe for concurrent use with immutable type metadata.
 * Dispatch caching and listener lifetimes belong to {@link EventBus}.
 */
@InternalApi
final class EventTypeMatcher {
  private EventTypeMatcher() {
  }

  /**
   * Finds the erased class represented by a supported reflection type.
   *
   * @param type class, parameterized type, variable, wildcard, or generic array
   * @return the erased class, using an upper bound for variables and wildcards
   * @throws IllegalArgumentException if the reflection type cannot identify an erased class
   */
  static Class<?> raw(Type type) {
    if (type instanceof Class<?> clazz) {
      return clazz;
    }
    if (type instanceof ParameterizedType parameterized) {
      return (Class<?>) parameterized.getRawType();
    }
    if (type instanceof TypeVariable<?> variable) {
      return raw(variable.getBounds()[0]);
    }
    if (type instanceof WildcardType wildcard) {
      return raw(wildcard.getUpperBounds()[0]);
    }
    if (type instanceof GenericArrayType array) {
      return Array.newInstance(raw(array.getGenericComponentType()), 0).getClass();
    }
    throw new IllegalArgumentException("Not a concrete class signature: " + type.getTypeName());
  }

  /**
   * Rejects subscription metadata that cannot identify a stable event contract.
   *
   * @param type subscription signature, which may intentionally be a raw event class
   * @throws IllegalArgumentException if the signature is not an event or contains free type variables
   */
  static void validateSubscription(Type type) {
    if (!Event.class.isAssignableFrom(raw(type))) {
      throw new IllegalArgumentException("Subscription type must implement Event: " + type.getTypeName());
    }
    requireResolved(type);
  }

  /**
   * Checks that a declared handler context can expose the subscribed event safely.
   *
   * <p>Raw contexts carry no argument constraint. A parameterized context must accept the event
   * signature and contain no unresolved context argument.
   *
   * @param context declared type of the handler's first parameter
   * @param event declared event subscription type of the handler's second parameter
   * @throws IllegalArgumentException if the context argument is unresolved or cannot receive the event
   */
  static void validateContext(Type context, Type event) {
    if (!(context instanceof ParameterizedType parameterized)) {
      return;
    }
    Type argument = parameterized.getActualTypeArguments()[0];
    requireResolved(argument);
    if (!accepts(argument, event)) {
      throw new IllegalArgumentException("EventContext type " + argument.getTypeName()
          + " cannot receive subscription " + event.getTypeName());
    }
  }

  /**
   * Requires all explicit subscription arguments and owner bounds to be resolved.
   *
   * @param type subscription metadata to validate recursively
   * @throws IllegalArgumentException if any component is a free type variable
   */
  private static void requireResolved(Type type) {
    if (type instanceof TypeVariable<?>) {
      throw new IllegalArgumentException("Unresolved subscription type variable: " + type.getTypeName());
    }
    if (type instanceof ParameterizedType parameterized) {
      for (Type argument : parameterized.getActualTypeArguments()) {
        requireResolved(argument);
      }
      Type owner = parameterized.getOwnerType();
      if (owner != null) {
        requireResolved(owner);
      }
    } else if (type instanceof WildcardType wildcard) {
      for (Type bound : wildcard.getUpperBounds()) {
        requireResolved(bound);
      }
      for (Type bound : wildcard.getLowerBounds()) {
        requireResolved(bound);
      }
    } else if (type instanceof GenericArrayType array) {
      requireResolved(array.getGenericComponentType());
    }
  }

  /**
   * Tests whether a subscription can safely receive an event with the supplied metadata.
   *
   * <p>Concrete generic arguments remain invariant. Wildcards express the bounds that may receive
   * other types, and unknown source arguments are judged using their declared upper bounds.
   *
   * @param target subscription contract to satisfy
   * @param source published event signature or a projected argument
   * @return {@code true} if the supplied metadata proves compatibility
   */
  static boolean accepts(Type target, Type source) {
    if (target == source) {
      return true;
    }
    if (target instanceof WildcardType wildcard) {
      return contains(wildcard, source);
    }
    if (source instanceof TypeVariable<?> variable) {
      for (Type bound : variable.getBounds()) {
        if (accepts(target, bound)) {
          return true;
        }
      }
      return false;
    }
    if (source instanceof WildcardType wildcard) {
      for (Type bound : wildcard.getUpperBounds()) {
        if (accepts(target, bound)) {
          return true;
        }
      }
      return false;
    }
    if (target instanceof Class<?> clazz) {
      return clazz.isAssignableFrom(raw(source));
    }
    if (target instanceof GenericArrayType array) {
      Type component = component(source);
      return component != null && accepts(array.getGenericComponentType(), component);
    }
    if (!(target instanceof ParameterizedType required)) {
      return false;
    }
    Type projected = asSuper(source, raw(required));
    if (projected == null) {
      return false;
    }
    Type[] actual = projected instanceof ParameterizedType parameterized
        ? parameterized.getActualTypeArguments() : raw(projected).getTypeParameters();
    Type[] expected = required.getActualTypeArguments();
    for (int i = 0; i < expected.length; i++) {
      if (!argumentContains(expected[i], actual[i])) {
        return false;
      }
    }
    Type owner = required.getOwnerType();
    if (owner instanceof ParameterizedType) {
      return projected instanceof ParameterizedType parameterized && parameterized.getOwnerType() != null
          && argumentContains(owner, parameterized.getOwnerType());
    }
    return true;
  }

  /**
   * Checks containment for one invariant generic argument, allowing explicit wildcard bounds.
   *
   * @param target argument required by the subscription
   * @param source argument supplied by the event signature
   * @return whether the arguments are equal or the target wildcard contains the source
   */
  private static boolean argumentContains(Type target, Type source) {
    if (target.equals(source)) {
      return true;
    }
    if (target instanceof WildcardType wildcard) {
      return contains(wildcard, source);
    }
    // Invariant even for nested types: Box<List<?>> cannot receive Box<List<String>>.
    return false;
  }

  /**
   * Checks that the source satisfies both the upper and lower bounds of a subscription wildcard.
   *
   * @param target wildcard defining acceptable argument bounds
   * @param source event argument to test against those bounds
   * @return whether the source is provably contained by the wildcard
   */
  private static boolean contains(WildcardType target, Type source) {
    for (Type upper : target.getUpperBounds()) {
      if (!accepts(upper, source)) {
        return false;
      }
    }
    for (Type lower : target.getLowerBounds()) {
      if (source instanceof WildcardType wildcard) {
        Type[] bounds = wildcard.getLowerBounds();
        if (bounds.length == 0 || !accepts(bounds[0], lower)) {
          return false;
        }
      } else if (source instanceof TypeVariable<?> || !accepts(source, lower)) {
        return false;
      }
    }
    return true;
  }

  /**
   * Obtains array component metadata without discarding generic arguments.
   *
   * @param type possible ordinary or generic array type
   * @return the component type, or {@code null} when the input is not an array
   */
  private static @Nullable Type component(Type type) {
    if (type instanceof GenericArrayType array) {
      return array.getGenericComponentType();
    }
    if (type instanceof Class<?> clazz && clazz.isArray()) {
      return clazz.getComponentType();
    }
    return null;
  }

  /**
   * Projects a source signature onto a requested superclass or interface.
   *
   * <p>Available owner and argument bindings accompany the projected contract. Erased variables
   * remain unknown rather than being guessed from a listener's requested type.
   *
   * @param source signature whose declared ancestry is examined
   * @param target erased superclass or interface to project onto
   * @return the projected signature, or {@code null} when the target is outside the source ancestry
   */
  private static @Nullable Type asSuper(Type source, Class<?> target) {
    Class<?> clazz = raw(source);
    if (clazz == target) {
      return source;
    }
    if (!target.isAssignableFrom(clazz)) {
      return null;
    }
    Map<TypeVariable<?>, Type> arguments = new HashMap<>();
    bindings(source, arguments);
    for (Type parent : clazz.getGenericInterfaces()) {
      Type result = asSuper(substitute(parent, arguments), target);
      if (result != null) {
        return result;
      }
    }
    Type parent = clazz.getGenericSuperclass();
    return parent == null ? null : asSuper(substitute(parent, arguments), target);
  }

  /**
   * Collects the available argument bindings from a parameterized type and its enclosing owners.
   *
   * @param type signature whose declared arguments provide bindings
   * @param arguments destination receiving declaration-variable to actual-type mappings
   */
  private static void bindings(Type type, Map<TypeVariable<?>, Type> arguments) {
    if (!(type instanceof ParameterizedType parameterized)) {
      return;
    }
    Type owner = parameterized.getOwnerType();
    if (owner != null) {
      bindings(owner, arguments);
    }
    TypeVariable<?>[] variables = raw(type).getTypeParameters();
    Type[] values = parameterized.getActualTypeArguments();
    for (int i = 0; i < variables.length; i++) {
      arguments.put(variables[i], values[i]);
    }
  }

  /**
   * Specializes reflection metadata using the generic bindings available from a source signature.
   *
   * <p>Unbound variables retain their identity. Parameterized owners, wildcard bounds, and array
   * components preserve their structure while the available arguments are substituted.
   *
   * @param type metadata to specialize
   * @param arguments available declaration-variable to actual-type mappings
   * @return specialized metadata, or the original type when no specialization is required
   */
  private static Type substitute(Type type, Map<TypeVariable<?>, Type> arguments) {
    if (type instanceof TypeVariable<?>) {
      Type replacement = arguments.getOrDefault(type, type);
      return replacement.equals(type) ? type : substitute(replacement, arguments);
    }
    if (type instanceof ParameterizedType parameterized) {
      Type[] values = parameterized.getActualTypeArguments();
      for (int i = 0; i < values.length; i++) {
        values[i] = substitute(values[i], arguments);
      }
      Type owner = parameterized.getOwnerType();
      return EventType.parameterizedWithOwner(owner == null ? null : substitute(owner, arguments), raw(type), values);
    }
    if (type instanceof GenericArrayType array) {
      Type component = substitute(array.getGenericComponentType(), arguments);
      return component instanceof Class<?> clazz ? Array.newInstance(clazz, 0).getClass() : new ArraySignature(component);
    }
    if (type instanceof WildcardType wildcard) {
      Type[] upper = wildcard.getUpperBounds();
      Type[] lower = wildcard.getLowerBounds();
      for (int i = 0; i < upper.length; i++) {
        upper[i] = substitute(upper[i], arguments);
      }
      for (int i = 0; i < lower.length; i++) {
        lower[i] = substitute(lower[i], arguments);
      }
      return new WildcardSignature(upper, lower);
    }
    return type;
  }

  /**
   * Retains a specialized generic array component with structural reflection-type equality.
   *
   * @param genericComponentType the retained array component metadata
   */
  private record ArraySignature(Type genericComponentType) implements GenericArrayType {
    private ArraySignature {
      Objects.requireNonNull(genericComponentType);
    }

    @Override
    public Type getGenericComponentType() {
      return genericComponentType;
    }

    @Override
    public boolean equals(@Nullable Object other) {
      return other instanceof GenericArrayType array && genericComponentType.equals(array.getGenericComponentType());
    }

    @Override
    public int hashCode() {
      return genericComponentType.hashCode();
    }
  }

  /**
   * Retains specialized wildcard bounds while protecting the bound arrays from mutation.
   *
   * @param upper accepted upper bounds
   * @param lower accepted lower bounds
   */
  private record WildcardSignature(Type[] upper, Type[] lower) implements WildcardType {
      private WildcardSignature(Type[] upper, Type[] lower) {
        this.upper = upper.clone();
        this.lower = lower.clone();
      }

      @Override
      public Type[] getUpperBounds() {
        return upper.clone();
      }

      @Override
      public Type[] getLowerBounds() {
        return lower.clone();
      }

      @Override
      public int hashCode() {
        return Arrays.hashCode(upper) ^ Arrays.hashCode(lower);
      }

      @Override
      public boolean equals(@Nullable Object other) {
        return other instanceof WildcardType wildcard && Arrays.equals(upper, wildcard.getUpperBounds())
            && Arrays.equals(lower, wildcard.getLowerBounds());
      }
    }
}
