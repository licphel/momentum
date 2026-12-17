package io.viki.momentum.jsonm;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Pattern;
import org.jspecify.annotations.Nullable;

/** Immutable directive plan. Each expansion selects its own lines before parsing the body. */
final class ConditionalLines {
  private static final Pattern START = Pattern.compile("(?m)^\\h*@(if|elif|else|endif)(?![\\w:/.-])");
  private static final Pattern END = Pattern.compile("\\h*(?://.*)?");
  private static final Pattern COMMENTS = Pattern.compile(
      "\"(?:[^\"\\\\\\r\\n]|\\\\.)*+\"|'(?:[^'\\\\\\r\\n]|\\\\.)*+'|//[^\\r\\n]*|/\\*(?s:.*?)\\*/");

  private final String text;
  private final List<Directive> directives;

  private ConditionalLines(String text, List<Directive> directives) {
    this.text = text;
    this.directives = List.copyOf(directives);
  }

  static @Nullable ConditionalLines compile(String text) {
    var start = START.matcher(text);
    if (!start.find()) return null;
    var comments = COMMENTS.matcher(text);
    boolean hasComment = comments.find();
    var directives = new ArrayList<Directive>();
    var nesting = new ArrayDeque<Directive>();
    int line = 1;
    int cursor = 0;
    do {
      while (hasComment && comments.end() <= start.start()) hasComment = comments.find();
      if (hasComment && comments.start() <= start.start()) continue;
      while (cursor < start.start()) {
        if (text.charAt(cursor++) == '\n') line++;
      }
      int end = text.indexOf('\n', start.end());
      if (end < 0) end = text.length();
      String kind = start.group(1);
      String tail = text.substring(start.end(), end).stripTrailing();
      EnvExpression condition = env -> true;
      if (kind.equals("if") || kind.equals("elif")) {
        try {
          condition = new Parser(tail).condition();
        } catch (IllegalArgumentException cause) {
          throw error(line, "Invalid @" + kind + " expression: " + cause.getMessage());
        }
      } else if (!END.matcher(tail).matches()) {
        throw error(line, "Unexpected text after @" + kind);
      }
      var directive = new Directive(start.start(), end, line, kind, condition);
      if (!kind.equals("if")) {
        if (nesting.isEmpty()) throw error(line, "Unexpected @" + kind);
        if (nesting.pop().kind.equals("else") && !kind.equals("endif")) {
          throw error(line, "Unexpected @" + kind + " after @else");
        }
      }
      if (!kind.equals("endif")) nesting.push(directive);
      directives.add(directive);
    } while (start.find());
    if (!nesting.isEmpty()) throw error(nesting.peek().line, "Missing @endif");
    return directives.isEmpty() ? null : new ConditionalLines(text, directives);
  }

  private static IllegalArgumentException error(int line, String message) {
    return new IllegalArgumentException(message + " at " + line + ":1");
  }

  /** Mask excluded text so diagnostics retain original offsets and line numbers. */
  String select(Jsonm.Scope scope) {
    var environment = new EnvExpression.Context(scope);
    var output = new StringBuilder(text);
    var stack = new ArrayDeque<Branch>();
    boolean active = true;
    int cursor = 0;
    for (var directive : directives) {
      for (int i = active ? directive.start : cursor; i < directive.end; i++) {
        if (text.charAt(i) != '\n') output.setCharAt(i, ' ');
      }
      cursor = directive.end;
      if (directive.kind.equals("endif")) {
        active = stack.pop().parent;
      } else {
        var previous = directive.kind.equals("if") ? new Branch(active, false) : stack.pop();
        active = previous.parent && !previous.taken
            && directive.condition.test(environment);
        stack.push(new Branch(previous.parent, previous.taken || active));
      }
    }
    return output.toString();
  }

  private record Directive(int start, int end, int line, String kind, EnvExpression condition) {}
  private record Branch(boolean parent, boolean taken) {}
}
