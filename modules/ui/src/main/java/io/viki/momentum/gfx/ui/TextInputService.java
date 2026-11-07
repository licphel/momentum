package io.viki.momentum.gfx.ui;

/**
 * Platform keyboard bridge. Input arrives through the normal character events.
 * Implementations are owned by the platform and called on the UI thread.
 */
public interface TextInputService {
  /** Platform service that declines opening a keyboard and performs no work when dismissed. */
  TextInputService NONE = multiline -> false;

  /**
   * Requests that the platform text keyboard be shown.
   *
   * @param multiline whether the focused control accepts line breaks
   * @return {@code true} when the platform keyboard is active for the request
   */
  boolean open(boolean multiline);

  /**
   * Reports whether this service currently owns an active platform keyboard.
   *
   * @return {@code true} when platform text input is active
   */
  default boolean isActive() {
    return false;
  }

  /** Dismisses the platform keyboard, if one is active. */
  default void dismiss() {
  }
}
