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

package io.viki.momentum.tag;

import io.viki.momentum.codec.nbt.CompoundNBT;
import io.viki.momentum.codec.nbt.ListNBT;
import io.viki.momentum.codec.nbt.primitives.StringNBT;
import io.viki.momentum.jsonm.Jsonm;
import io.viki.momentum.registry.Registry;
import io.viki.momentum.registry.RegistryEntry;
import io.viki.momentum.util.Identifier;
import org.jspecify.annotations.Nullable;

import java.util.*;
import java.util.function.Function;

/**
 * Collects named groups of entries from one registry and resolves their membership together.
 * A definition may reference a tag loaded later. {@link #resolve()} expands these references
 * through {@link Jsonm} before exposing the resulting tags to readers.
 *
 * <p>In both {@code values} and {@code mappings}, an unqualified entry name or
 * {@code #} reference inherits the namespace of the tag declaring it. Explicit namespaces
 * are preserved. Each referenced tag resolves its own names in its own namespace.
 * References use exact tag identifiers without a document extension being appended.
 *
 * <p>Confine loading and resolution to one thread. Safely publish the resolved manager
 * before reading it from other threads.
 *
 * @param <T> the registry entry type shared by all tags
 */
public final class TagManager<T extends RegistryEntry<?>> {
  private final Registry<T> registry;
  private final Map<Identifier, Jsonm.Source> sources = new LinkedHashMap<>();
  private final Map<Identifier, Function<Jsonm, Tag<T>>> mappings = new LinkedHashMap<>();
  private Map<Identifier, Tag<T>> tags = Map.of();
  private boolean resolved;

  /**
   * Creates an empty manager. Populate the registry before resolving the definitions.
   *
   * @param registry the registry supplying tag members
   */
  public TagManager(Registry<T> registry) {
    this.registry = registry;
  }

  private static Identifier resolveId(Identifier key, String name) {
    return name.contains(":") ? Identifier.of(name) : key.namespace().resolve(name);
  }

  /**
   * Replaces the definition for a key with the tag's {@code values} list.
   * An absent list defines an empty tag. See {@link #load(Identifier, ListNBT)} for name resolution.
   *
   * @param key the tag name and default namespace
   * @param tag the tag document
   * @throws IllegalArgumentException if a list element is not a string or names an invalid identifier
   * @throws IllegalStateException if resolution has completed
   */
  public void load(Identifier key, CompoundNBT tag) {
    load(key, tag.getList("values", ListNBT.EMPTY));
  }

  /**
   * Defines a group of registry entries, replacing any previous definition for this key.
   * A leading {@code #} refers to another tag. Unqualified names inherit the defining tag's
   * namespace. Direct entries precede expanded references, with duplicates counted once.
   *
   * @param key the tag name and default namespace
   * @param values the entry and tag names to resolve
   * @throws IllegalArgumentException if an element is not a string or names an invalid identifier
   * @throws IllegalStateException if resolution has completed
   */
  public void load(Identifier key, ListNBT values) {
    if (resolved) {
      throw new IllegalStateException("Already resolved " + key);
    }
    var entries = new ListNBT();
    var references = new ArrayList<Identifier>();
    for (var value : values) {
      if (!(value instanceof StringNBT text)) {
        throw new IllegalArgumentException("Expected entry ID in " + key);
      }
      String name = text.get();
      if (name.startsWith("#")) {
        references.add(resolveId(key, name.substring(1)));
      } else {
        entries.add(new StringNBT(resolveId(key, name).toString()));
      }
    }
    sources.put(key, Jsonm.concat(entries, references));
    mappings.remove(key);
  }

  /**
   * Defines a tag whose members carry values from the document's {@code mappings} object.
   * Each {@code #} reference assigns its own value to every member of the referenced tag.
   * Referenced groups override direct assignments, and later groups win on overlap.
   * Values are converted during loading, so members of a group share the converted value.
   *
   * @param <V> the mapped value type
   * @param key the tag name and default namespace
   * @param tag the document mapping entry or tag names to values
   * @param extractor converts each non-null mapping value
   * @throws IllegalArgumentException if a mapping key names an invalid identifier
   * @throws IllegalStateException if resolution has completed
   */
  public <V> void loadMap(Identifier key, CompoundNBT tag, Function<Object, V> extractor) {
    if (resolved) {
      throw new IllegalStateException("Already resolved " + key);
    }
    var direct = new LinkedHashMap<Identifier, V>();
    var refs = new LinkedHashMap<Identifier, V>();
    var keys = new ListNBT();
    for (var entry : tag.getCompound("mappings", CompoundNBT.EMPTY)) {
      Object raw = entry.getValue().asObject();
      if (raw == null) {
        continue;
      }
      String name = entry.getKey();
      keys.add(new StringNBT(name));
      if (name.startsWith("#")) {
        refs.put(resolveId(key, name.substring(1)), extractor.apply(raw));
      } else {
        direct.put(resolveId(key, name), extractor.apply(raw));
      }
    }
    load(key, keys);
    mappings.put(key, compiler -> {
      var result = new LinkedHashMap<T, V>();
      direct.forEach((id, value) -> {
        T entry = registry.get(id);
        if (entry != null) {
          result.put(entry, value);
        }
      });
      refs.forEach((id, value) -> members(compiler, id).forEach(entry -> result.put(entry, value)));
      return new SimpleTagMap<>(key, result);
    });
  }

  /**
   * Collects distinct registered members in expansion order. Unknown entry IDs contribute no members.
   *
   * @param compiler the expansion context for the pending definitions
   * @param key the tag to expand
   * @return the registered entries in first-occurrence order
   * @throws IllegalArgumentException if a reference is missing or cyclic
   */
  private Set<T> members(Jsonm compiler, Identifier key) {
    var entries = new LinkedHashSet<T>();
    for (var value : (ListNBT) compiler.expand(key)) {
      T entry = registry.get(Identifier.of(((StringNBT) value).get()));
      if (entry != null) {
        entries.add(entry);
      }
    }
    return entries;
  }

  /**
   * Resolves all pending definitions and closes the manager to further loading on success.
   * Unknown registry entries are skipped. Missing tags and cycles fail the entire resolution,
   * leaving definitions available for correction. Repeated calls after success have no effect.
   *
   * @throws IllegalArgumentException if a referenced tag is undefined or references form a cycle
   */
  public void resolve() {
    if (resolved) {
      return;
    }
    var compiler = new Jsonm(id -> Objects.requireNonNull(sources.get(id), "Unknown tag " + id));
    var result = new LinkedHashMap<Identifier, Tag<T>>();
    for (Identifier key : sources.keySet()) {
      var mapping = mappings.get(key);
      result.put(key, mapping == null ? new SimpleTag<>(key, members(compiler, key)) : mapping.apply(compiler));
    }
    tags = Collections.unmodifiableMap(result);
    sources.clear();
    mappings.clear();
    resolved = true;
  }

  /**
   * Returns the tag for the given key.
   *
   * @param key the tag key
   * @return the tag, or {@code null} if not loaded
   */
  public @Nullable Tag<T> get(Identifier key) {
    return tags.get(key);
  }

  /**
   * Returns the tag map for the given key.
   *
   * @param key the tag key
   * @param <V> mapped value type
   * @return the tag map, or {@code null} if not loaded or not a tag map
   */
  @SuppressWarnings("unchecked")
  public <V> @Nullable TagMap<T, V> getMap(Identifier key) {
    Tag<T> tag = tags.get(key);
    if (tag instanceof TagMap<?, ?> tagMap) {
      return (TagMap<T, V>) tagMap;
    }
    return null;
  }

  /**
   * Returns whether an entry belongs to the given tag.
   *
   * @param key   the tag key
   * @param value the entry to test
   * @return {@code true} if the entry is tagged
   */
  public boolean isIn(Identifier key, T value) {
    Tag<T> tag = get(key);
    return tag != null && tag.contains(value);
  }

  /**
   * Returns all loaded tag keys.
   *
   * @return an unmodifiable set of tag keys
   */
  public Set<Identifier> keys() {
    return Collections.unmodifiableSet(tags.keySet());
  }
}
