package io.viki.momentum.jsonm;

import io.viki.momentum.util.Identifier;

/**
 * Resolves logical resource IDs synchronously during preprocessing. The same provider
 * serves all nested calls. Implementations determine which threads may expand sources.
 */
@FunctionalInterface
public interface JsonmProvider {
  /**
   * Resolves a document for the current expansion. Repeated references may request
   * the same document more than once.
   *
   * @param id the exact logical resource identifier
   * @return the source to evaluate
   */
  Jsonm.Source get(Identifier id);
}
