package io.viki.momentum.gfx.ui.present;

import io.viki.momentum.gfx.text.Meta;
import io.viki.momentum.gfx.text.Text;
import java.util.List;
import java.util.function.Supplier;

/**
 * Lazily supplied rich-text content opened when the pointer enters an inline span.
 *
 * <p>The UI thread evaluates the supplier when the link is opened. Keys are compared by equality
 * to prevent a tooltip path from recursively reopening an ancestor link.
 *
 * @param key stable identity used to detect repeated links in one tooltip path
 * @param content supplier for the linked tooltip's rich-text lines
 */
public record TooltipLink(Object key, Supplier<List<Text>> content) implements Meta {
}
