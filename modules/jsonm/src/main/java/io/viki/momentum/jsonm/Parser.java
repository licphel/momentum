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

/** Single-use parser. Only line-conditional bodies retain source text for later selection. */
final class Parser {
  private static final Pattern NAME = Pattern.compile("[a-zA-Z_]\\w*");
  private static final Pattern PATH = Pattern.compile("(?:[$][{]\\w+[}]|[a-zA-Z0-9_./:+-])+");
  private static final Pattern NUMBER = Pattern.compile("-?\\d+(?:\\.\\d+)?(?:[eE][+-]?\\d+)?");
  private static final Pattern ENV_NUMBER = Pattern.compile("(?:\\d+(?:\\.\\d*)?|\\.\\d+)(?:[eE][+-]?\\d+)?[fFdD]?");
  private static final Pattern OPERATOR = Pattern.compile("&&|\\|\\||==|!=|<=|>=|[<>+*/%-]");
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
    var includes = new ArrayList<String>();
    var definitions = new LinkedHashMap<String, Jsonm.Source>();
    var exports = new HashSet<String>();
    while (directive("@include")) {
      if (!quoted()) throw error("Expected quoted resource identifier after @include");
      includes.add(string());
    }
    while (true) {
      boolean local = directive("@definelocal");
      if (!local && !directive("@define")) break;
      String name = token(NAME);
      if (Builtins.NAMES.contains(name) || Set.of("choice", "expr", "filter", "mapi", "params", "include", "define", "definelocal").contains(name)) {
        throw error("Reserved macro name @" + name);
      }
      if (definitions.containsKey(name)) throw error("Duplicate macro @" + name);
      skip();
      var parameters = text.startsWith("(", pos) ? parameters() : Map.<String, Expression>of();
      definitions.put(name, new Jsonm.Source(parameters, value()));
      if (!local) exports.add(name);
    }
    skip();
    if (!definitions.isEmpty() && pos == text.length()) {
      return new Jsonm.Source(Map.of(), scope -> {
        throw new IllegalArgumentException("Macro library requires @include");
      }, includes, definitions, exports);
    }
    int start = pos;
    Map<String, @Nullable Expression> params = Map.of();
    if (take("@params") && take("(")) {
      pos--;
      params = parameters();
    } else {
      pos = start;
    }
    var lines = ConditionalLines.compile(text);
    if (lines == null) return new Jsonm.Source(params, body(), includes, definitions, exports);
    int offset = pos;
    return new Jsonm.Source(params, scope -> {
      var selected = new Parser(lines.select(scope));
      selected.pos = offset;
      return selected.body().eval(scope);
    }, includes, definitions, exports);
  }

  private boolean directive(String keyword) {
    skip();
    int end = pos + keyword.length();
    if (!text.startsWith(keyword, pos) || end >= text.length() || !Character.isWhitespace(text.charAt(end))) return false;
    pos = end;
    return true;
  }

  private Map<String, @Nullable Expression> parameters() {
    expect("(");
    var params = new LinkedHashMap<String, @Nullable Expression>();
    boolean optional = false;
    while (!take(")")) {
      String name = token(NAME);
      if (params.containsKey(name) || Set.of("source", "namespace", "self").contains(name)) {
        throw error("Duplicate or reserved parameter " + name);
      }
      boolean hasDefault = take("=");
      if (optional && !hasDefault) throw error("Required parameter after default");
      optional = hasDefault;
      params.put(name, hasDefault ? value() : null);
      if (!take(",")) {
        expect(")");
        break;
      }
    }
    return params;
  }

  private Expression body() {
    Expression body = value();
    skip();
    if (pos != text.length()) {
      throw error("Unexpected input");
    }
    return body;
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
      if (name.equals("mapi")) {
        expect("(");
        Expression source = value();
        expect(",");
        Expression body = value();
        expect(")");
        return scope -> scope.mapIndexed(source.eval(scope), body);
      }
      if (name.equals("filter")) {
        expect("(");
        Expression source = value();
        expect(",");
        var predicate = expression(0);
        expect(")");
        return scope -> predicate.filter(scope, source.eval(scope));
      }
      if (name.equals("choice") || name.equals("expr")) {
        expect("(");
        var expression = expression(0);
        if (name.equals("expr")) {
          expect(")");
          return scope -> NBT.wrap(expression.value(new EnvExpression.Context(scope)));
        }
        expect(",");
        Expression yes = value();
        expect(",");
        Expression no = value();
        expect(")");
        return scope -> expression.test(new EnvExpression.Context(scope)) ? yes.eval(scope) : no.eval(scope);
      }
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

  EnvExpression condition() {
    var result = expression(0);
    skip();
    if (pos != text.length()) throw error("Unexpected condition input");
    return result;
  }

  /** Precedence climbing. Operators on the same level associate to the left. */
  private EnvExpression expression(int minimum) {
    EnvExpression left = operand();
    while (true) {
      skip();
      var match = OPERATOR.matcher(text).region(pos, text.length());
      if (!match.lookingAt()) return left;
      String op = match.group();
      int precedence = switch (op) {
        case "||" -> 1;
        case "&&" -> 2;
        case "==", "!=" -> 3;
        case "<", "<=", ">", ">=" -> 4;
        case "+", "-" -> 5;
        case "*", "/", "%" -> 6;
        default -> throw error("Unknown operator " + op);
      };
      if (precedence < minimum) return left;
      pos = match.end();
      left = EnvExpression.binary(op, left, expression(precedence + 1));
    }
  }

  private EnvExpression operand() {
    if (take("$")) {
      String name = token(NAME);
      return env -> env.scope().variable(name).asObject();
    }
    if (take("@contains")) {
      expect("(");
      Expression source = value();
      expect(",");
      var candidate = expression(0);
      expect(")");
      return env -> env.contains(source, candidate.value(env));
    }
    if (take("!")) {
      var inner = operand();
      return env -> !inner.test(env);
    }
    if (take("-")) return EnvExpression.binary("*", env -> -1, operand());
    if (take("(")) {
      var inner = expression(0);
      expect(")");
      return inner;
    }
    if (quoted()) {
      String literal = string();
      return env -> literal;
    }
    if (ENV_NUMBER.matcher(text).region(pos, text.length()).lookingAt()) {
      String raw = token(ENV_NUMBER);
      Number literal;
      if (raw.endsWith("f") || raw.endsWith("F")) literal = Float.valueOf(raw);
      else if (raw.contains(".") || raw.contains("e") || raw.contains("E")
          || raw.endsWith("d") || raw.endsWith("D")) literal = Double.valueOf(raw);
      else literal = Integer.valueOf(raw);
      return env -> literal;
    }
    String name = token(NAME);
    if (name.equals("true") || name.equals("false")) {
      boolean value = Boolean.parseBoolean(name);
      return env -> value;
    }
    if (name.equals("defined") && take("(")) {
      String variable = token(NAME);
      expect(")");
      return env -> env.variables().containsKey(variable);
    }
    return EnvExpression.variable(name);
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
