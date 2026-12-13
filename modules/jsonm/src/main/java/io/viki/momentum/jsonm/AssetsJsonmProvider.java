package io.viki.momentum.jsonm;

import io.viki.momentum.asset.Assets;
import io.viki.momentum.util.Identifier;

/** Resolves compiled sources by exact logical identifier on the asset owner thread. */
public final class AssetsJsonmProvider implements JsonmProvider {
  @Override
  public Jsonm.Source get(Identifier id) {
    if (!Assets.contains(id, Jsonm.Source.class)) {
      throw new IllegalArgumentException("Unknown JSONM resource " + id);
    }
    return Assets.getOrDefault(id, Jsonm.Source.class);
  }
}
