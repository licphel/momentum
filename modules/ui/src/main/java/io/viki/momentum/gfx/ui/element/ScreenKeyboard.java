package io.viki.momentum.gfx.ui.element;

import io.viki.momentum.gfx.text.Literal;
import io.viki.momentum.gfx.tint.Color;
import io.viki.momentum.gfx.ui.UIActions;
import io.viki.momentum.input.Action;
import io.viki.momentum.math.shape.Rectangle;

/**
 * A modal character keyboard, owned and used only by its canvas thread.
 */
final class ScreenKeyboard extends Element {
  private static final int KEY_WIDTH = 24;
  private static final int KEY_HEIGHT = 20;
  private final Canvas canvas;
  private final TextBox target;
  private final String original;
  private boolean uppercase;

  ScreenKeyboard(Canvas canvas, TextBox target) {
    super(canvas.bounds());
    this.canvas = canvas;
    this.target = target;
    setRenderer((graphics, element, area) -> {
      var tint = graphics.gradient();
      graphics.setTint(new Color(0F, 0F, 0F, .8F));
      graphics.drawRectangle(area);
      graphics.setTint(tint);
    });
    original = target.text();
    String[] rows = {"1234567890", "qwertyuiop", "asdfghjkl", "zxcvbnm.,"};
    float x = Math.max(0, (bounds().width() - 10 * KEY_WIDTH) / 2);
    float y = Math.max(0, (bounds().height() - 5 * KEY_HEIGHT) / 2);
    for (int row = 0; row < rows.length; row++) {
      for (int column = 0; column < rows[row].length(); column++) {
        char character = rows[row].charAt(column);
        button(x + column * KEY_WIDTH, y + row * KEY_HEIGHT, String.valueOf(character),
            () -> target.onCharacter(uppercase ? Character.toUpperCase(character) : character));
      }
    }
    button(x, y + 4 * KEY_HEIGHT, "Aa", () -> uppercase = !uppercase);
    button(x + KEY_WIDTH, y + 4 * KEY_HEIGHT, "_", () -> target.onCharacter(' '));
    button(x + 2 * KEY_WIDTH, y + 4 * KEY_HEIGHT, "←", target::deleteBackward);
    button(x + 3 * KEY_WIDTH, y + 4 * KEY_HEIGHT, "✓", () -> canvas.closeKeyboard(false));
    button(x + 4 * KEY_WIDTH, y + 4 * KEY_HEIGHT, "×", () -> canvas.closeKeyboard(true));
  }

  @Override
  public boolean onAction(Action action) {
    if (action.equals(UIActions.CANCEL)) {
      canvas.closeKeyboard(false);
      return true;
    }
    return super.onAction(action);
  }

  private void button(float x, float y, String label, Runnable action) {
    Button button = new Button(Rectangle.of(x, y, KEY_WIDTH, KEY_HEIGHT), Literal.of(label));
    button.setOnClick(action);
    addChild(button);
  }

  void restore() {
    target.setText(original);
  }
}
