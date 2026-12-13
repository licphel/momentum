package io.viki.momentum.jsonm;

import io.viki.momentum.codec.nbt.CompoundNBT;
import io.viki.momentum.codec.nbt.JsonUtil;
import io.viki.momentum.codec.nbt.ListNBT;
import io.viki.momentum.codec.nbt.NBT;
import io.viki.momentum.codec.nbt.primitives.StringNBT;
import io.viki.momentum.jsonm.Jsonm.Expression;
import io.viki.momentum.jsonm.Jsonm.Scope;
import org.jspecify.annotations.Nullable;

import java.util.*;
import java.util.function.BiConsumer;
import java.util.regex.Pattern;

/** Single-use parser. Captured expressions never retain the input or parser cursor. */
final class Parser {
  private static final Pattern NAME = Pattern.compile("[a-zA-Z_]\\w*");
  private static final Pattern PATH = Pattern.compile("(?:[$][{]\\w+[}]|[a-zA-Z0-9_./:+-])+");
  private static final Pattern NUMBER = Pattern.compile("-?\\d+(?:\\.\\d+)?(?:[eE][+-]?\\d+)?");
  private static final Pattern SPACE = Pattern.compile("(?:\\s+|//[^\\n]*|/\\*(?s:.*?)\\*/)*");
  private final String text;
  private int pos;

  Parser(String text) {
    this.text = text;
  }

  /**
   * Evaluates arguments in source order. List spreads contribute individual positional values.
   *
   * @param scope the caller's bindings
   * @param args the argument expressions
   * @param named receives values supplied by name
   * @return the expanded positional values
   * @throws IllegalArgumentException if an expression fails or a spread value is not a list
   */
  private static List<NBT> evaluate(Scope scope, List<Argument> args, Map<String, NBT> named) {
    var values = new ArrayList<NBT>();
    for (Argument arg : args) {
      NBT value = arg.value.eval(scope);
      if (arg.spread) {
        Builtins.list(value).forEach(values::add);
      } else if (arg.name != null) {
        named.put(arg.name, value);
      } else {
        values.add(value);
      }
    }
    return values;
  }

  /**
   * Reads a complete document. Required parameters must precede those with defaults.
   *
   * @return the source ready for deferred evaluation
   * @throws IllegalArgumentException if declarations, the body, or trailing input are invalid
   */
  Jsonm.Source parse() {
    var params = new LinkedHashMap<String, @Nullable Expression>();
    int start = pos;
    if (take("@params") && take("(")) {
      boolean optional = false;
      while (!take(")")) {
        String name = token(NAME);
        if (params.containsKey(name) || Set.of("source", "namespace", "self").contains(name)) {
          throw error("Duplicate or reserved parameter " + name);
        }
        boolean hasDefault = take("=");
        if (optional && !hasDefault) {
          throw error("Required parameter after default");
        }
        optional = hasDefault;
        params.put(name, hasDefault ? value() : null);
        if (!take(",")) {
          expect(")");
          break;
        }
      }
    } else {
      pos = start;
    }
    Expression body = value();
    skip();
    if (pos != text.length()) {
      throw error("Unexpected input");
    }
    return new Jsonm.Source(params, body);
  }

  /**
   * Reads one value expression. Variable references preserve their value type while
   * interpolated text produces a string.
   *
   * @return the expression to evaluate in the caller's scope
   * @throws IllegalArgumentException if a value cannot be parsed
   */
  private Expression value() {
    if (take("{")) {
      return object();
    }
    if (take("[")) {
      var entries = arguments("]", false);
      return scope -> new ListNBT(evaluate(scope, entries, new HashMap<>()));
    }
    if (take("@")) {
      String name = token(PATH);
      List<Argument> args = take("(") ? arguments(")", true) : List.of();
      return scope -> {
        var named = new LinkedHashMap<String, NBT>();
        return scope.call(name, evaluate(scope, args, named), named);
      };
    }
    if (text.startsWith("...", pos)) {
      throw error("Expected * or ** spread");
    }
    if (!text.startsWith("${", pos) && take("$")) {
      String name = token(NAME);
      return scope -> scope.variable(name);
    }
    boolean quoted = quoted();
    String raw = quoted ? string() : token(PATH);
    if (!quoted && (raw.equals("true") || raw.equals("false") || raw.equals("null")
        || NUMBER.matcher(raw).matches())) {
      NBT literal = JsonUtil.parseValue(raw);
      return scope -> literal;
    }
    return scope -> new StringNBT(scope.interpolate(raw));
  }

  /**
   * Reads fields and object spreads after an opening brace. Later fields replace earlier
   * values with the same expanded key.
   *
   * @return an expression producing a new object on each evaluation
   * @throws IllegalArgumentException if the object syntax is invalid
   */
  private Expression object() {
    var fields = new ArrayList<BiConsumer<Scope, CompoundNBT>>();
    while (!take("}")) {
      if (take("**")) {
        Expression spread = value();
        fields.add((scope, out) -> Builtins.object(spread.eval(scope)).entrySet()
            .forEach(entry -> out.directPut(entry.getKey(), entry.getValue())));
      } else {
        String key = quoted() ? string() : token(NAME);
        expect(":");
        Expression field = value();
        fields.add((scope, out) -> out.directPut(scope.interpolate(key), field.eval(scope)));
      }
      if (!take(",")) {
        expect("}");
        break;
      }
    }
    return scope -> {
      var result = new CompoundNBT();
      for (var field : fields) {
        field.accept(scope, result);
      }
      return result;
    };
  }

  /**
   * Reads list elements or call arguments through the closing delimiter. Named arguments
   * must be unique and follow all positional arguments and spreads.
   *
   * @param end the closing delimiter to consume
   * @param allowNames whether arguments may have names
   * @return the arguments in source order
   * @throws IllegalArgumentException if the argument list is malformed
   */
  private List<Argument> arguments(String end, boolean allowNames) {
    var args = new ArrayList<Argument>();
    var names = new HashSet<String>();
    while (!take(end)) {
      boolean spread = take("*");
      String name = null;
      int start = pos;
      if (allowNames && !spread && NAME.matcher(text).region(pos, text.length()).lookingAt()) {
        String candidate = token(NAME);
        if (take("=")) {
          name = candidate;
        } else {
          pos = start;
        }
      }
      if (name == null && !names.isEmpty()) {
        throw error("Positional argument after named argument");
      }
      if (name != null && !names.add(name)) {
        throw error("Duplicate argument " + name);
      }
      args.add(new Argument(name, spread, value()));
      if (!take(",")) {
        expect(end);
        break;
      }
    }
    return args;
  }

  private boolean quoted() {
    skip();
    return text.startsWith("\"", pos) || text.startsWith("'", pos);
  }

  /**
   * Decodes a single- or double-quoted string. Interpolation remains deferred until evaluation.
   *
   * @return the decoded text without its delimiters
   * @throws IllegalArgumentException if the string is unterminated or invalid
   */
  private String string() {
    char delimiter = text.charAt(pos++);
    var json = new StringBuilder("\"");
    while (pos < text.length()) {
      char c = text.charAt(pos++);
      if (c == delimiter) {
        return ((StringNBT) JsonUtil.parseValue(json.append('"').toString())).get();
      }
      if (c == '\\' && pos < text.length()) {
        char escaped = text.charAt(pos++);
        if (escaped != '\'' || delimiter != '\'') {
          json.append('\\');
        }
        json.append(escaped);
      } else {
        if (c == '"') {
          json.append('\\');
        }
        json.append(c);
      }
    }
    throw error("Unterminated string");
  }

  private String token(Pattern pattern) {
    skip();
    var match = pattern.matcher(text).region(pos, text.length());
    if (!match.lookingAt()) {
      throw error("Expected name or value");
    }
    pos = match.end();
    return match.group();
  }

  private void skip() {
    var match = SPACE.matcher(text).region(pos, text.length());
    match.lookingAt();
    pos = match.end();
  }

  private boolean take(String part) {
    skip();
    if (!text.startsWith(part, pos)) {
      return false;
    }
    pos += part.length();
    return true;
  }

  private void expect(String part) {
    if (!take(part)) {
      throw error("Expected " + part);
    }
  }

  private IllegalArgumentException error(String reason) {
    long line = text.substring(0, pos).chars().filter(c -> c == '\n').count() + 1;
    return new IllegalArgumentException(reason + " at " + line + ":" + (pos - text.lastIndexOf('\n', pos - 1)));
  }

  /**
   * Describes one unevaluated argument or list element. Its values belong to the enclosing expression.
   *
   * @param name the parameter name, or {@code null} for a positional value
   * @param spread whether to expand a list into positional values
   * @param value the expression supplying the argument
   */
  private record Argument(@Nullable String name, boolean spread, Expression value) {
  }
}
