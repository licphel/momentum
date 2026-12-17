package io.viki.momentum.jsonm;

import io.viki.momentum.codec.nbt.CompoundNBT;
import io.viki.momentum.codec.nbt.ListNBT;
import io.viki.momentum.codec.nbt.NBT;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.Map;
import java.util.function.Predicate;

/**
 * Pure, reusable expression over one immutable expansion environment.
 */
@FunctionalInterface
interface EnvExpression {
  /** Local to one evaluation. A filter reuses its own bindings and tag indexes across rows. */
  record Context(Jsonm.Scope scope, Map<String, ?> variables,
                 Map<Jsonm.Expression, Predicate<NBT>> indexes) {
    Context(Jsonm.Scope scope) {
      this(scope, scope.environment(), new IdentityHashMap<>());
    }

    boolean contains(Jsonm.Expression source, Object item) {
      return indexes.computeIfAbsent(source, expression -> Builtins.membership(expression.eval(scope)))
          .test(NBT.wrap(item));
    }
  }

  default NBT filter(Jsonm.Scope scope, NBT source) {
    var bindings = new HashMap<String, Object>(scope.environment());
    var context = new Context(scope, bindings, new IdentityHashMap<>());
    int index = 0;
    if (source instanceof ListNBT list) {
      var output = new ListNBT();
      for (NBT item : list) {
        bindings.put("index", index++);
        bindings.put("value", scalar(item));
        if (test(context)) output.add(item);
      }
      return output;
    }
    var output = new CompoundNBT();
    for (var entry : Builtins.object(source).entrySet()) {
      bindings.put("index", index++);
      bindings.put("key", entry.getKey());
      bindings.put("value", scalar(entry.getValue()));
      if (test(context)) output.directPut(entry.getKey(), entry.getValue());
    }
    return output;
  }

  private static Object scalar(NBT value) {
    Object raw = value.asObject();
    return raw == null ? value : raw;
  }

  Object eval(Context env);

  default Object value(Context env) {
    Object result = eval(env);
    if (result instanceof Undefined missing) {
      throw new IllegalArgumentException("Undefined environment variable " + missing.name);
    }
    return result;
  }

  default boolean test(Context env) {
    Object result = eval(env);
    if (result instanceof Undefined) return false;
    if (result instanceof Boolean flag) return flag;
    if (result instanceof Number number) return number.doubleValue() != 0;
    if (result instanceof String string) return !string.isEmpty();
    throw new IllegalArgumentException("Expected a scalar condition, got " + result);
  }

  static EnvExpression variable(String name) {
    return env -> {
      Object value = env.variables.get(name);
      return value == null ? new Undefined(name) : value;
    };
  }

  static EnvExpression binary(String op, EnvExpression left, EnvExpression right) {
    return switch (op) {
      case "&&" -> env -> left.test(env) && right.test(env);
      case "||" -> env -> left.test(env) || right.test(env);
      default -> env -> apply(op, left.value(env), right.value(env));
    };
  }

  private static Object apply(String op, Object a, Object b) {
    if (op.equals("+") && (a instanceof String || b instanceof String)) return a.toString() + b;
    if (a instanceof Number x && b instanceof Number y) {
      if (x instanceof Double || y instanceof Double) return decimal(op, x.doubleValue(), y.doubleValue());
      if (x instanceof Float || y instanceof Float) {
        Object result = decimal(op, x.floatValue(), y.floatValue());
        if (result instanceof Double value) return value.floatValue();
        return result;
      }
      int first = x.intValue();
      int second = y.intValue();
      return switch (op) {
        case "+" -> first + second;
        case "-" -> first - second;
        case "*" -> first * second;
        case "/" -> first / second;
        case "%" -> first % second;
        default -> decimal(op, first, second);
      };
    }
    return switch (op) {
      case "==" -> a.equals(b);
      case "!=" -> !a.equals(b);
      default -> throw new IllegalArgumentException("Expected numbers for " + op + ", got " + a + " and " + b);
    };
  }

  private static Object decimal(String op, double a, double b) {
    return switch (op) {
      case "+" -> a + b;
      case "-" -> a - b;
      case "*" -> a * b;
      case "/" -> a / b;
      case "%" -> a % b;
      case "<" -> a < b;
      case "<=" -> a <= b;
      case ">" -> a > b;
      case ">=" -> a >= b;
      case "==" -> a == b;
      case "!=" -> a != b;
      default -> throw new IllegalArgumentException("Unknown operator " + op);
    };
  }

  /**
   * Distinguishes absent flags from variables explicitly bound to false.
   *
   * @param name a code-referred name
   */
  record Undefined(String name) {}
}
