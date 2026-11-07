package io.viki.momentum.gfx.ui;

import io.viki.momentum.input.Action;

/**
 * Logical UI controls; physical bindings belong to the application.
 */
public final class UIActions {
  public static final Action UP = new Action("ui.up");
  public static final Action DOWN = new Action("ui.down");
  public static final Action LEFT = new Action("ui.left");
  public static final Action RIGHT = new Action("ui.right");
  public static final Action SCROLL = new Action("ui.scroll");
  public static final Action NEXT = new Action("ui.next");
  public static final Action PREVIOUS = new Action("ui.previous");
  public static final Action CONFIRM = new Action("ui.confirm");
  public static final Action CANCEL = new Action("ui.cancel");
  public static final Action SECONDARY = new Action("ui.secondary");
  public static final Action MIDDLE = new Action("ui.middle");
  public static final Action BACKSPACE = new Action("ui.backspace");
  public static final Action DELETE = new Action("ui.delete");
  public static final Action SUBMIT = new Action("ui.submit");
  public static final Action HOME = new Action("ui.home");
  public static final Action END = new Action("ui.end");
  public static final Action SELECT_ALL = new Action("ui.select_all");
  public static final Action UNDO = new Action("ui.undo");
  public static final Action REDO = new Action("ui.redo");
  public static final Action COPY = new Action("ui.copy");
  public static final Action CUT = new Action("ui.cut");
  public static final Action PASTE = new Action("ui.paste");

  private UIActions() {
  }
}
