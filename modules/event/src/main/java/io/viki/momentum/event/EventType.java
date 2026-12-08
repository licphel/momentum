package io.viki.momentum.event;

import org.jspecify.annotations.Nullable;

import java.lang.reflect.ParameterizedType;
import java.lang.reflect.Type;
import java.util.Arrays;
import java.util.Objects;

/**
 * Retains an event subscription's full generic signature when a class token would erase it.
 *
 * <p>A directly parameterized subclass captures the desired event type, including nested arguments
 * and wildcard bounds. {@link #of(Class)} represents a raw class subscription instead. The token is
 * reusable across buses and registrations; it does not register a listener or own its lifecycle.
 *
 * <p>Generic arguments are invariant unless a subscription declares a wildcard. Free type variables
 * are rejected, so a generic helper cannot infer its caller's event argument from erasure.
 *
 * <p>Tokens are immutable and safe to share between threads. Runtime metadata passed to
 * {@link #parameterized(Class, Type...)} must also have stable equality and remain immutable.
 *
 * @param <T> event contract received by the subscription
 */
public abstract class EventType<T extends Event> {
  private final Type type;

  /**
   * Captures the event signature declared by a directly parameterized subclass.
   *
   * <p>The captured signature must identify an event and contain no unresolved type variables.
   * Create or retain the token at the point where the concrete subscription type is known.
   *
   * @throws IllegalArgumentException if the subclass does not directly parameterize {@code EventType},
   *     the captured type is not an event, or a subscription argument remains unresolved
   */
  protected EventType() {
    Type parent = getClass().getGenericSuperclass();
    if (!(parent instanceof ParameterizedType parameterized) || parameterized.getRawType() != EventType.class) {
      throw new IllegalArgumentException("EventType must directly declare its event type argument");
    }
    type = parameterized.getActualTypeArguments()[0];
    EventTypeMatcher.validateSubscription(type);
  }

  private EventType(Type type) {
    this.type = type;
    EventTypeMatcher.validateSubscription(type);
  }

  /**
   * Creates a reusable subscription token for a raw event class.
   *
   * <p>The class token carries no generic arguments. A subscription made with it therefore receives
   * all parameterizations assignable to that class, as with class-based bus registration.
   *
   * @param type event class or interface to subscribe to
   * @param <T> subscribed event contract
   * @return an immutable raw subscription token
   * @throws IllegalArgumentException if the supplied class does not implement {@link Event}
   */
  public static <T extends Event> EventType<T> of(Class<T> type) {
    return new Resolved<>(type);
  }

  /**
   * Builds value-equal runtime type metadata for a generic event or one of its nested arguments.
   *
   * <p>The number of arguments must match the raw declaration. The argument array is copied;
   * individual types must provide stable equality and remain immutable. Validation checks argument
   * count and rejects primitive arguments; the publisher supplies the authoritative runtime signature.
   *
   * <p>The declaring class, when present, supplies the owner. Retain the resulting type on the event
   * so publication can reuse its dispatch signature.
   *
   * @param rawType generic class or interface represented by the signature
   * @param arguments actual generic arguments in declaration order
   * @return immutable metadata structurally equal to an equivalent {@link ParameterizedType}
   * @throws IllegalArgumentException if the argument count differs from the declaration or an argument
   *     is a primitive class
   * @throws NullPointerException if an argument element is {@code null}
   */
  public static ParameterizedType parameterized(Class<?> rawType, Type... arguments) {
    return new Signature(rawType.getDeclaringClass(), rawType, arguments);
  }

  /**
   * Preserves an explicit owner while specializing a parameterized type for inherited matching.
   *
   * @param owner enclosing type, or {@code null} for a top-level declaration
   * @param rawType generic declaration represented by the signature
   * @param arguments actual generic arguments in declaration order
   * @return immutable metadata retaining the supplied owner
   * @throws IllegalArgumentException if the argument count is incorrect or an argument is primitive
   * @throws NullPointerException if an argument element is {@code null}
   */
  static ParameterizedType parameterizedWithOwner(@Nullable Type owner, Class<?> rawType, Type[] arguments) {
    return new Signature(owner, rawType, arguments);
  }

  /**
   * Returns the immutable subscription signature retained by this token.
   *
   * @return the raw or parameterized event subscription type
   */
  public final Type type() {
    return type;
  }

  private static final class Resolved<T extends Event> extends EventType<T> {
    private Resolved(Type type) {
      super(type);
    }
  }

  private static final class Signature implements ParameterizedType {
    private final @Nullable Type owner;
    private final Class<?> raw;
    private final Type[] arguments;
    private final int hash;

    /**
     * Retains a structural signature whose argument array cannot be changed by its caller.
     *
     * @param owner enclosing type, or {@code null} for a top-level declaration
     * @param raw generic class or interface represented by this signature
     * @param arguments actual generic arguments in declaration order
     * @throws IllegalArgumentException if the argument count is incorrect or an argument is primitive
     * @throws NullPointerException if an argument element is {@code null}
     */
    private Signature(@Nullable Type owner, Class<?> raw, Type[] arguments) {
      if (raw.getTypeParameters().length != arguments.length) {
        throw new IllegalArgumentException("Wrong type argument count for " + raw.getName());
      }
      this.owner = owner;
      this.raw = raw;
      this.arguments = arguments.clone();
      for (Type argument : this.arguments) {
        Objects.requireNonNull(argument);
        if (argument instanceof Class<?> clazz && clazz.isPrimitive()) {
          throw new IllegalArgumentException("Primitive generic argument: " + clazz.getName());
        }
      }
      hash = Arrays.hashCode(this.arguments) ^ Objects.hashCode(owner) ^ raw.hashCode();
    }

    @Override
    public Type[] getActualTypeArguments() {
      return arguments.clone();
    }

    @Override
    public Type getRawType() {
      return raw;
    }

    @Override
    public @Nullable Type getOwnerType() {
      return owner;
    }

    @Override
    public int hashCode() {
      return hash;
    }

    @Override
    public boolean equals(@Nullable Object other) {
      return other instanceof ParameterizedType signature && raw.equals(signature.getRawType())
          && Objects.equals(owner, signature.getOwnerType())
          && Arrays.equals(arguments, signature.getActualTypeArguments());
    }

    @Override
    public String toString() {
      return getTypeName();
    }

    @Override
    public String getTypeName() {
      return raw.getTypeName() + "<" + String.join(", ", Arrays.stream(arguments).map(Type::getTypeName).toList()) + ">";
    }
  }
}
