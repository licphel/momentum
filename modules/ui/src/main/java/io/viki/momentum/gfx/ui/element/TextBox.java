/*
 * MIT License
 *
 * Copyright (c) 2026 Licphel
 *
 * Permission is hereby granted, free of charge, to any person obtaining a copy
 * of this software and associated documentation files (the "Software"), to deal
 * in the Software without restriction, including without limitation the rights
 * to use, copy, modify, merge, publish, distribute, sublicense, and/or sell
 * copies of the Software, and to permit persons to whom the Software is
 * furnished to do so, subject to the following conditions:
 *
 * The above copyright notice and this permission notice shall be included in all
 * copies or substantial portions of the Software.
 *
 * THE SOFTWARE IS PROVIDED "AS IS", WITHOUT WARRANTY OF ANY KIND, EXPRESS OR
 * IMPLIED, INCLUDING BUT NOT LIMITED TO THE WARRANTIES OF MERCHANTABILITY,
 * FITNESS FOR A PARTICULAR PURPOSE AND NONINFRINGEMENT. IN NO EVENT SHALL THE
 * AUTHORS OR COPYRIGHT HOLDERS BE LIABLE FOR ANY CLAIM, DAMAGES OR OTHER
 * LIABILITY, WHETHER IN AN ACTION OF CONTRACT, TORT OR OTHERWISE, ARISING FROM,
 * OUT OF OR IN CONNECTION WITH THE SOFTWARE OR THE USE OR OTHER DEALINGS IN THE
 * SOFTWARE.
 */

package io.viki.momentum.gfx.ui.element;

import io.viki.momentum.gfx.text.Literal;
import io.viki.momentum.gfx.text.Text;
import io.viki.momentum.gfx.text.raster.Rasterizer;
import io.viki.momentum.gfx.text.TextFormat;
import io.viki.momentum.gfx.text.raster.Raster;
import io.viki.momentum.gfx.ui.HeadlessTextEditor;
import io.viki.momentum.gfx.ui.UIActions;
import io.viki.momentum.gfx.ui.look.auto.AutoTextBoxRenderer;
import io.viki.momentum.gfx.ui.present.ElementRenderer;
import io.viki.momentum.gfx.ui.present.TextBoxPresentation;
import io.viki.momentum.input.Action;
import io.viki.momentum.math.shape.Rectangle;
import org.jspecify.annotations.Nullable;

import java.util.Objects;
import java.util.function.BiFunction;
import java.util.function.Consumer;

/**
 * Provides an editable or read-only text control backed by {@link HeadlessTextEditor}.
 *
 * <p>The control supplies pointer selection, keyboard editing, clipboard integration, scrolling,
 * and cached text presentation while delegating text semantics to the headless editor. Mutable
 * state is intended for one owning UI thread.
 */
public class TextBox extends Element {
  private final HeadlessTextEditor editor;
  private final float minimumContentWidth;
  private final float minimumContentHeight;
  private float cachedWidth;
  private String cachedContent = "";
  private @Nullable TextFormat cachedFormat;
  private @Nullable Raster actualLayout;
  private @Nullable Raster displayLayout;
  private boolean enabled = true;
  private boolean focused;
  private boolean draggingSelection;
  private String placeholder = "";
  private float horizontalScroll;
  private BiFunction<String, TextFormat, Text> textFormatter = (value, format) -> Literal.of(value).with(format);
  private @Nullable Consumer<String> onChanged;
  private @Nullable Consumer<String> onSubmit;

  /**
   * Creates a text box initialized with the supplied text.
   *
   * @param bounds the text box's local bounds
   * @param text   the initial text
   */
  @SuppressWarnings("this-escape") // Only registers editor callbacks; they run after construction.
  public TextBox(Rectangle bounds, String text) {
    super(bounds);
    minimumContentWidth = bounds.width();
    minimumContentHeight = bounds.height();
    editor = new HeadlessTextEditor(text);
    editor.setOnChanged(value -> {
      invalidateLayout();
      if (onChanged != null) {
        onChanged.accept(value);
      }
      presentation().scrollCursorIntoView(this);
    });
    editor.setOnSubmit(value -> {
      if (onSubmit != null) {
        onSubmit.accept(value);
      }
    });
  }

  /**
   * Returns the rendering-independent editor state owned by this control.
   *
   * <p>The editor can be configured directly when a caller needs editing behavior without
   * replacing the text box's renderer.
   *
   * @return headless text editor
   */
  public HeadlessTextEditor editor() {
    return editor;
  }

  /**
   * Returns the cached actual-text layout for rendering or hit testing.
   *
   * @param format text style used for the actual value
   * @param width  available content width
   * @return cached or newly built actual-text layout
   */
  public Raster actualLayoutForRender(TextFormat format, float width) {
    return ensureLayout(actualLayout, text(), format, width, true);
  }

  /**
   * Returns the cached display layout for placeholder or actual text.
   *
   * @param value  text to display
   * @param format text style used for the display value
   * @param width  available content width
   * @return cached or newly built display layout
   */
  public Raster displayLayoutForRender(String value, TextFormat format, float width) {
    return ensureLayout(displayLayout, value, format, width, false);
  }

  /**
   * Returns a matching cached layout or builds and stores a replacement layout.
   *
   * @param cached previously built layout, or {@code null} when no layout is cached
   * @param value  source text represented by the layout
   * @param format text style used by the layout
   * @param width  available content width
   * @param actual whether the actual-text formatter should be applied
   * @return cached or newly built layout
   */
  private Raster ensureLayout(@Nullable Raster cached, String value, TextFormat format,
                              float width, boolean actual) {
    float layoutWidth = editor.wrapText() ? Math.max(1.0F, width) : Float.MAX_VALUE;
    if (cached != null && Objects.equals(cachedContent, value) && Objects.equals(cachedFormat, format)
        && Float.compare(cachedWidth, layoutWidth) == 0) {
      return cached;
    }
    Text component = actual ? textFormatter.apply(value, format) : Literal.of(value).with(format);
    Rasterizer rasterizer = new Rasterizer();
    rasterizer.maxWidth = layoutWidth;
    rasterizer.justify = editor.wrapText();
    rasterizer.lineFont = format.font();
    Raster result = rasterizer.render(component.spans());
    cachedContent = value;
    cachedWidth = layoutWidth;
    cachedFormat = format;
    if (actual) {
      actualLayout = result;
    } else {
      displayLayout = result;
    }
    return result;
  }

  private void invalidateLayout() {
    actualLayout = null;
    displayLayout = null;
  }

  /**
   * Sets the formatter used to create the renderable text for the editor value.
   *
   * <p>The formatter must preserve the exact source text and character order so hit testing can
   * map rendered positions back to editor indices.
   *
   * @param formatter formatter receiving the source value and text style
   */
  public void setTextFormatter(BiFunction<String, TextFormat, Text> formatter) {
    textFormatter = formatter;
    invalidateLayout();
  }

  /**
   * Returns the current horizontal scroll offset.
   *
   * @return horizontal scroll offset in logical units
   */
  public float horizontalScroll() {
    return horizontalScroll;
  }

  /**
   * Sets the horizontal scroll offset.
   *
   * @param offset requested horizontal offset; negative values are treated as zero
   */
  public void setHorizontalScroll(float offset) {
    horizontalScroll = Math.max(0, offset);
  }

  /**
   * Returns the current editor text.
   *
   * @return current text
   */
  public String text() {
    return editor.text();
  }

  /**
   * Returns the configured undo/redo history limit.
   *
   * @return maximum retained history entries per direction
   */
  public int historyLimit() {
    return editor.historyLimit();
  }

  /**
   * Sets the undo/redo history limit.
   *
   * @param value the non-negative history limit
   * @throws IllegalArgumentException if {@code value} is negative
   */
  public void setHistoryLimit(int value) {
    editor.setHistoryLimit(value);
  }

  /**
   * Reports whether an undo state is available.
   *
   * @return whether undo can change the editor state
   */
  public boolean canUndo() {
    return editor.canUndo();
  }

  /**
   * Reports whether a redo state is available.
   *
   * @return whether redo can change the editor state
   */
  public boolean canRedo() {
    return editor.canRedo();
  }

  /**
   * Restores the most recent undo state.
   *
   * @return whether a state was restored
   */
  public boolean undo() {
    boolean changed = editor.undo();
    if (changed) {
      presentation().scrollCursorIntoView(this);
    }
    return changed;
  }

  /**
   * Restores the most recently undone state.
   *
   * @return whether a state was restored
   */
  public boolean redo() {
    boolean changed = editor.redo();
    if (changed) {
      presentation().scrollCursorIntoView(this);
    }
    return changed;
  }

  /**
   * Inserts text at the current caret, replacing any selected range.
   *
   * <p>The editor normalizes line endings and applies its editability, multiline, and length rules.
   *
   * @param text text to insert
   * @return {@code true} if any text was inserted
   */
  public boolean insertText(String text) {
    return editor.insertText(text);
  }

  /**
   * Deletes the selected range or the code point preceding the caret.
   *
   * @return {@code true} if the editor accepted the deletion
   */
  public boolean deleteBackward() {
    return editor.deleteBackward();
  }

  /**
   * Replaces the complete editor text.
   *
   * @param value replacement text
   * @throws IllegalArgumentException if the replacement exceeds the configured maximum length
   */
  public void setText(String value) {
    editor.setText(value);
  }

  /**
   * Reports whether newline characters are accepted.
   *
   * @return whether multiline editing is enabled
   */
  public boolean multiline() {
    return editor.multiline();
  }

  /**
   * Enables or disables multiline editing.
   *
   * @param value whether newline input is enabled
   * @throws IllegalStateException if automatic trailing newlines conflict with the new mode
   */
  public void setMultiline(boolean value) {
    editor.setMultiline(value);
    invalidateLayout();
    ScrollPane scrollPane = enclosingScrollPaneForRender();
    if (scrollPane != null) {
      scrollPane.contentLayoutChanged();
    }
    presentation().scrollCursorIntoView(this);
  }

  /**
   * Reports whether long visual lines are wrapped.
   *
   * @return whether wrapping is enabled
   */
  public boolean wrapText() {
    return editor.wrapText();
  }

  /**
   * Enables or disables visual line wrapping.
   *
   * @param value whether long lines should wrap
   */
  public void setWrapText(boolean value) {
    editor.setWrapText(value);
    invalidateLayout();
    ScrollPane scrollPane = enclosingScrollPaneForRender();
    if (scrollPane != null) {
      scrollPane.contentLayoutChanged();
    }
    presentation().scrollCursorIntoView(this);
  }

  /**
   * Reports whether a trailing newline is maintained automatically.
   *
   * @return whether automatic trailing-newline mode is enabled
   */
  public boolean automaticTrailingNewline() {
    return editor.automaticTrailingNewline();
  }

  /**
   * Enables or disables automatic trailing newlines.
   *
   * @param value whether a multiline value should end in a newline
   * @throws IllegalStateException if enabled while multiline editing is disabled
   */
  public void setAutomaticTrailingNewline(boolean value) {
    editor.setAutomaticTrailingNewline(value);
    invalidateLayout();
    presentation().scrollCursorIntoView(this);
  }

  /**
   * Reports whether text mutation is enabled.
   *
   * @return whether the editor is editable
   */
  public boolean editable() {
    return editor.editable();
  }

  /**
   * Enables or disables text mutation.
   *
   * @param value whether editing should be accepted
   */
  public void setEditable(boolean value) {
    editor.setEditable(value);
  }

  /**
   * Reports whether this control accepts pointer and keyboard input.
   *
   * @return whether the text box is enabled
   */
  public boolean enabled() {
    return enabled;
  }

  /**
   * Enables or disables input handling.
   *
   * @param value whether input should be accepted
   */
  public void setEnabled(boolean value) {
    enabled = value;
    if (!value) {
      draggingSelection = false;
    }
  }

  /**
   * Reports whether this text box currently owns keyboard focus.
   *
   * @return whether the text box is focused
   */
  public boolean focused() {
    return focused;
  }

  /**
   * Returns the maximum accepted text length.
   *
   * @return maximum length in Unicode code points
   */
  public int maximumLength() {
    return editor.maximumLength();
  }

  /**
   * Sets the maximum accepted text length.
   *
   * @param value the non-negative maximum length
   * @throws IllegalArgumentException if the value is negative
   * @throws IllegalStateException    if existing text exceeds the value
   */
  public void setMaximumLength(int value) {
    editor.setMaximumLength(value);
  }

  /**
   * Returns the current caret index.
   *
   * @return caret position as a UTF-16 offset
   */
  public int cursorIndex() {
    return editor.cursorIndex();
  }

  /**
   * Moves the caret and clears the selection.
   *
   * @param value the target UTF-16 index
   * @throws IndexOutOfBoundsException if the index is invalid
   */
  public void setCursorIndex(int value) {
    editor.setCursorIndex(value);
    presentation().scrollCursorIntoView(this);
  }

  /**
   * Returns the lower selection boundary.
   *
   * @return lower selection boundary as a UTF-16 offset
   */
  public int selectionStart() {
    return editor.selectionStart();
  }

  /**
   * Returns the upper selection boundary.
   *
   * @return upper selection boundary as a UTF-16 offset
   */
  public int selectionEnd() {
    return editor.selectionEnd();
  }

  /**
   * Returns the selected substring.
   *
   * @return selected text, or an empty string when no range is selected
   */
  public String selectedText() {
    return editor.selectedText();
  }

  /**
   * Selects a UTF-16 range.
   *
   * @param start the anchor index
   * @param end   the active end index
   * @throws IndexOutOfBoundsException if either index is invalid
   */
  public void select(int start, int end) {
    editor.select(start, end);
    presentation().scrollCursorIntoView(this);
  }

  /**
   * Selects all editable text and scrolls the caret into view.
   */
  public void selectAll() {
    editor.selectAll();
    presentation().scrollCursorIntoView(this);
  }

  /**
   * Clears the current selection while retaining the caret position.
   */
  public void clearSelection() {
    editor.clearSelection();
  }

  /**
   * Installs or removes the text-change listener.
   *
   * @param value the listener, or {@code null} to remove it
   */
  public void setOnChanged(@Nullable Consumer<String> value) {
    onChanged = value;
  }

  /**
   * Installs or removes the submit listener.
   *
   * @param value the listener, or {@code null} to remove it
   */
  public void setOnSubmit(@Nullable Consumer<String> value) {
    onSubmit = value;
  }

  /**
   * Returns the placeholder displayed when the text is empty and unfocused.
   *
   * @return configured placeholder text
   */
  public String placeholder() {
    return placeholder;
  }

  /**
   * Sets the empty-text placeholder.
   *
   * @param value the placeholder text
   */
  public void setPlaceholder(String value) {
    placeholder = value;
    invalidateLayout();
  }

  @Override
  public void setBounds(Rectangle value) {
    Rectangle previous = bounds();
    super.setBounds(value);
    if (previous.width() != value.width() || previous.height() != value.height()) {
      invalidateLayout();
    }
  }

  @Override
  protected ElementRenderer defaultRenderer() {
    return AutoTextBoxRenderer.INSTANCE;
  }

  void placeCaretAtPointer(float x, float y) {
    if (!enabled) {
      return;
    }
    int index = Math.min(presentation().hitIndex(this, x, y), editor.text().length());
    editor.setCursorIndex(index, false);
    presentation().scrollCursorIntoView(this);
  }

  void beginPointerSelection() {
    draggingSelection = true;
  }

  void endPointerSelection() {
    draggingSelection = false;
  }

  @Override
  public boolean onAction(Action action) {
    if (!enabled) {
      return false;
    }
    if (action.equals(UIActions.CONFIRM)) {
      return editor.onAction(UIActions.SUBMIT);
    }
    if (action.equals(UIActions.COPY)) {
      copySelection();
      return true;
    }
    if (action.equals(UIActions.CUT)) {
      copySelection();
      return editor.deleteSelection();
    }
    if (action.equals(UIActions.PASTE) && editor.editable()) {
      Canvas canvas = owningCanvas();
      return canvas != null && editor.insertText(canvas.pasteFromClipboard());
    }
    boolean handled = editor.onAction(action);
    if (handled) {
      presentation().scrollCursorIntoView(this);
    }
    return handled;
  }

  @Override
  public boolean onMouseMove(float x, float y) {
    if (enabled && draggingSelection) {
      editor.setCursorIndex(Math.min(presentation().hitIndex(this, x, y),
          editor.text().length()), true);
      presentation().scrollCursorIntoView(this);
    }
    return enabled;
  }

  @Override
  public boolean handleDrag(double x, double y) {
    return onMouseMove((float) x, (float) y);
  }

  @Override
  public boolean onCharacter(int codepoint) {
    if (!enabled) {
      return false;
    }
    return editor.onCharacter(codepoint);
  }

  @Override
  public boolean acceptsFocus() {
    return enabled;
  }

  @Override
  public void onFocusChanged(boolean value) {
    focused = value;
    if (!value) {
      draggingSelection = false;
    }
  }

  /**
   * Returns the initial width retained as the minimum scroll-content width.
   *
   * @return minimum content width in logical units
   */
  public float minimumContentWidthForRender() {
    return minimumContentWidth;
  }

  /**
   * Returns the initial height retained as the minimum scroll-content height.
   *
   * @return minimum content height in logical units
   */
  public float minimumContentHeightForRender() {
    return minimumContentHeight;
  }

  /**
   * Returns the placeholder used by the renderer while the editor is empty and unfocused.
   *
   * @return placeholder text
   */
  public String placeholderForRender() {
    return placeholder;
  }

  /**
   * Finds the nearest scrolling ancestor.
   *
   * @return the nearest enclosing scroll pane, or {@code null} when unattached to one
   */
  public @Nullable ScrollPane enclosingScrollPaneForRender() {
    @Nullable Element current = parent();
    while (current != null) {
      if (current instanceof ScrollPane scrollPane) {
        return scrollPane;
      }
      current = current.parent();
    }
    return null;
  }

  private TextBoxPresentation presentation() {
    // Resolve dynamically: changing an override or inherited look also changes editor metrics.
    ElementRenderer renderer = renderer();
    return renderer instanceof TextBoxPresentation presentation
        ? presentation : AutoTextBoxRenderer.INSTANCE;
  }

  private void copySelection() {
    if (editor.selectionStart() == editor.selectionEnd()) {
      return;
    }
    Canvas canvas = owningCanvas();
    if (canvas != null) {
      canvas.copyToClipboard(editor.selectedText());
    }
  }
}
