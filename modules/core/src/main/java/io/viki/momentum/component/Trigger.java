package io.viki.momentum.component;

import org.jspecify.annotations.Nullable;

import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;

/**
 * Identity token and exact parameter signature for one synchronous three-result trigger.
 * Immutable and thread-safe. Define and share a token once; names are diagnostic only.
 * Argument values are checked by the method-handle adapter, not by Java varargs generics.
 */
public final class Trigger {
  private final String name;
  private final MethodType methodType;
  private final MethodHandle emptyHandler;

  private Trigger(String name, MethodType methodType) {
    this.name = name;
    this.methodType = methodType;
    MethodHandle pass = MethodHandles.constant(TriggerResult.class, TriggerResult.PASS);
    emptyHandler = spread(MethodHandles.dropArguments(pass, 0, methodType.parameterList()));
  }

  /**
   * Creates an immutable trigger token with an exact argument signature.
   *
   * @param name       diagnostic name for the trigger, which must not be blank
   * @param parameters parameter types in the order supplied to dispatchers
   * @return a shared trigger token returning {@link TriggerResult}
   * @throws IllegalArgumentException if {@code name} is blank
   */
  public static Trigger of(String name, Class<?>... parameters) {
    if (name.isBlank()) {
      throw new IllegalArgumentException("Trigger name must not be blank");
    }
    return new Trigger(name, MethodType.methodType(TriggerResult.class, parameters));
  }

  /**
   * Returns the exact method type accepted by handlers for this trigger.
   *
   * @return the trigger's return and parameter types
   */
  public MethodType methodType() {
    return methodType;
  }

  /**
   * Borrows an array of exactly the required length. Fill every slot before dispatch.
   * Own it exclusively until release, and never retain it in a handler. Nested dispatch
   * needs a separate acquisition. Primitive parameters use their boxed values.
   *
   * @return an exclusively owned argument array with this trigger's required length
   */
  public @Nullable Object[] acquireArguments() {
    return ArgumentPool.acquire(methodType.parameterCount());
  }

  /**
   * Clears references and returns an exclusively owned borrowed array exactly once.
   *
   * @param arguments the array previously acquired for this trigger
   * @throws IllegalArgumentException if the array length does not match this trigger's arity
   */
  public void releaseArguments(@Nullable Object[] arguments) {
    checkCount(arguments);
    ArgumentPool.release(arguments);
  }

  /**
   * Adapts a strongly typed handler to this trigger's reusable array calling convention.
   *
   * @param handler a receiver-bound handler with this trigger's exact method type
   * @return an array-based handler returning {@link TriggerResult}
   * @throws IllegalArgumentException if the handler type does not match this trigger
   */
  MethodHandle spread(MethodHandle handler) {
    if (!handler.type().equals(methodType)) {
      throw new IllegalArgumentException("Trigger " + name + " requires " + methodType
          + ", received " + handler.type() + "; bind the receiver before registration");
    }
    return handler.asFixedArity().asSpreader(Object[].class, methodType.parameterCount());
  }

  /**
   * Verifies that an argument array has this trigger's required arity.
   *
   * @param arguments the arguments to validate
   * @throws IllegalArgumentException if the array length does not match this trigger
   */
  void checkCount(@Nullable Object[] arguments) {
    if (arguments.length != methodType.parameterCount()) {
      throw new IllegalArgumentException("Trigger " + name + " expects " + methodType.parameterCount()
          + " arguments, received " + arguments.length);
    }
  }

  /**
   * Invokes the no-handler response for a validated argument array.
   *
   * @param arguments the arguments matching this trigger's arity
   * @return {@link TriggerResult#PASS}, because no component handler is registered
   * @throws Throwable if the empty handler invocation fails
   */
  TriggerResult validateEmpty(@Nullable Object[] arguments) throws Throwable {
    return (TriggerResult) emptyHandler.invokeExact(arguments);
  }

  @Override
  public String toString() {
    return name + methodType;
  }
}
