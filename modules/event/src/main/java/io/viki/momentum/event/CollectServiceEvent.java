package io.viki.momentum.event;

import org.jspecify.annotations.Nullable;

import java.lang.reflect.Type;
import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Objects;
import java.util.function.Predicate;
import java.util.function.Supplier;

/**
 * Collects service contributions and edits for an owner, then resolves them after dispatch.
 *
 * <p>Listeners register contributions, relative insertions, and replacements without running factories
 * or looking up anchors. The requester calls {@link #consume()} after all listeners have finished.
 * Consumption starts with the ordinary contributions, resolves relative insertions, and finally
 * selects replacements against the complete collection before applying any replacement.
 * An anchor can therefore be contributed by a later listener or by another relative insertion.
 *
 * <p>Explicit anchor relationships determine relative placement. Ordinary contributions and unrelated
 * insertions sharing an anchor retain their registration-dependent ordering. Competing replacements
 * of the same entry are rejected rather than selecting a winner from listener order. A replacement
 * retains its target's position, and its runtime type is not an anchor for other edits in this batch.
 *
 * <p>Factories run only during consumption, and successfully created instances are retained for
 * retries. A successful consumption returns an unmodifiable list, caches it for later calls, and
 * closes registration. Failed consumption leaves registration open and retains successful factory
 * results. Service ownership remains with the requester; discarded instances are not closed here.
 *
 * <p>Instances are not thread-safe. Registration, dispatch, and consumption belong to the same thread.
 * Factories and predicates must not modify or recursively consume this event during consumption.
 *
 * @param <T> common contract implemented by the collected services
 */
public final class CollectServiceEvent<T> implements Event {
  private final Class<T> type;
  private final Type eventType;
  private final Object owner;
  private final List<Entry<T>> entries = new ArrayList<>();
  private final List<Insertion<T>> insertions = new ArrayList<>();
  private final List<Replacement<T>> replacements = new ArrayList<>();
  private @Nullable List<T> resolved;
  private boolean consuming;

  /**
   * Starts a collection with ordinary contributions in the supplied order.
   *
   * <p>Each initial factory is an independent contribution and remains deferred until consumption.
   *
   * @param type     runtime contract used to validate created services
   * @param owner    requester responsible for the services' lifecycle
   * @param fallback initial service factories, possibly empty
   */
  @SafeVarargs
  public CollectServiceEvent(Class<T> type, Object owner, Supplier<? extends T>... fallback) {
    this.type = type;
    eventType = EventType.parameterized(CollectServiceEvent.class, type);
    this.owner = owner;
    for (Supplier<? extends T> factory : fallback) {
      entries.add(new Entry<>(factory));
    }
  }

  /**
   * Returns the runtime contract used to validate created services.
   *
   * @return the service type token
   */
  public Class<T> type() {
    return type;
  }

  @Override
  public Type eventType() {
    return eventType;
  }

  /**
   * Returns the requester responsible for the collected services.
   *
   * @return the owner supplied at construction
   */
  public Object owner() {
    return owner;
  }

  /**
   * Registers an existing service at the end of the ordinary contributions.
   *
   * @param service instance to contribute without copying or deduplication
   * @throws IllegalStateException if consumption is running or has already succeeded
   */
  public void addLast(T service) {
    addLast(() -> service);
  }

  /**
   * Registers a factory at the end of the ordinary contributions without invoking it.
   *
   * @param factory factory producing the contributed service during consumption
   * @throws IllegalStateException if consumption is running or has already succeeded
   */
  public void addLast(Supplier<? extends T> factory) {
    ensureMutable();
    entries.add(new Entry<>(factory));
  }

  /**
   * Registers an existing service at the front of the ordinary contributions.
   *
   * @param service instance to contribute without copying or deduplication
   * @throws IllegalStateException if consumption is running or has already succeeded
   */
  public void addFirst(T service) {
    addFirst(() -> service);
  }

  /**
   * Registers a factory at the front of the ordinary contributions without invoking it.
   *
   * @param factory factory producing the contributed service during consumption
   * @throws IllegalStateException if consumption is running or has already succeeded
   */
  public void addFirst(Supplier<? extends T> factory) {
    ensureMutable();
    entries.add(0, new Entry<>(factory));
  }

  /**
   * Queues an instance to precede the first service assignable to the anchor during consumption.
   *
   * @param anchor  class or interface identifying a contribution from any listener
   * @param service instance to insert
   * @throws IllegalStateException if consumption is running or has already succeeded
   */
  public void insertBefore(Class<? extends T> anchor, T service) {
    insertBefore(anchor, () -> service);
  }

  /**
   * Queues a deferred contribution before an anchor that may be registered by a later listener.
   *
   * @param anchor  class or interface identifying a contribution from any listener
   * @param factory factory producing the inserted service during consumption
   * @throws IllegalStateException if consumption is running or has already succeeded
   */
  public void insertBefore(Class<? extends T> anchor, Supplier<? extends T> factory) {
    ensureMutable();
    insertions.add(new Insertion<>(anchor, new Entry<>(factory), false));
  }

  /**
   * Queues an instance to follow the first service assignable to the anchor during consumption.
   *
   * @param anchor  class or interface identifying a contribution from any listener
   * @param service instance to insert
   * @throws IllegalStateException if consumption is running or has already succeeded
   */
  public void insertAfter(Class<? extends T> anchor, T service) {
    insertAfter(anchor, () -> service);
  }

  /**
   * Queues a deferred contribution after an anchor that may be registered by a later listener.
   *
   * @param anchor  class or interface identifying a contribution from any listener
   * @param factory factory producing the inserted service during consumption
   * @throws IllegalStateException if consumption is running or has already succeeded
   */
  public void insertAfter(Class<? extends T> anchor, Supplier<? extends T> factory) {
    ensureMutable();
    insertions.add(new Insertion<>(anchor, new Entry<>(factory), true));
  }

  /**
   * Queues an instance to replace the first matching service after all insertions are resolved.
   *
   * @param predicate runtime-class test evaluated against the collection before replacements
   * @param service   replacement instance retaining the matched position
   * @throws IllegalStateException if consumption is running or has already succeeded
   */
  public void replace(Predicate<? super Class<? extends T>> predicate, T service) {
    replace(predicate, () -> service);
  }

  /**
   * Queues a deferred replacement without evaluating its predicate or invoking its factory.
   *
   * @param predicate runtime-class test evaluated against the collection before replacements
   * @param factory   factory producing the replacement service during consumption
   * @throws IllegalStateException if consumption is running or has already succeeded
   */
  public void replace(Predicate<? super Class<? extends T>> predicate, Supplier<? extends T> factory) {
    ensureMutable();
    replacements.add(new Replacement<>(predicate, new Entry<>(factory)));
  }

  /**
   * Consumes the complete batch of contributions and edits after synchronous event dispatch.
   *
   * <p>Successful calls return the same unmodifiable list and service instances. A failed call leaves
   * registration open and retains already created instances for another attempt. A missing anchor or
   * replacement target is diagnosed here, so listeners may reference contributions registered later.
   * Services themselves retain their own mutability and cleanup contracts.
   *
   * @return the final ordered services, possibly empty
   * @throws IllegalArgumentException if insertion dependencies cannot be satisfied or a replacement
   *                                  predicate matches no contribution
   * @throws IllegalStateException    if called recursively or multiple replacements target the same entry
   * @throws NullPointerException     if a service factory returns {@code null}
   * @throws ClassCastException       if a factory result does not implement the declared service type
   */
  public List<T> consume() {
    if (resolved != null) {
      return resolved;
    }
    if (consuming) {
      throw new IllegalStateException("Recursive service consumption: " + type.getName());
    }
    consuming = true;
    try {
      List<Entry<T>> ordered = new ArrayList<>(entries);
      List<Insertion<T>> pending = new ArrayList<>(insertions);
      while (!pending.isEmpty()) {
        int applied = 0;
        for (var iterator = pending.iterator(); iterator.hasNext(); ) {
          Insertion<T> insertion = iterator.next();
          int anchor = indexOf(ordered, insertion.anchor());
          if (anchor >= 0) {
            ordered.add(anchor + (insertion.after() ? 1 : 0), insertion.entry());
            iterator.remove();
            applied++;
          }
        }
        if (applied == 0) {
          throw new IllegalArgumentException("Unresolved service insertion anchors for " + type.getName()
              + ": " + pending.stream().map(insertion -> insertion.anchor().getName()).toList());
        }
      }
      var selected = new IdentityHashMap<Entry<T>, Entry<T>>();
      for (Replacement<T> replacement : replacements) {
        Entry<T> target = firstMatching(ordered, replacement.predicate());
        if (selected.put(target, replacement.entry()) != null) {
          throw new IllegalStateException("Conflicting replacements for service "
              + materialize(target).getClass().getName() + " in " + type.getName());
        }
      }
      List<T> result = new ArrayList<>(ordered.size());
      for (Entry<T> entry : ordered) {
        result.add(materialize(selected.getOrDefault(entry, entry)));
      }
      resolved = List.copyOf(result);
      return resolved;
    } finally {
      consuming = false;
    }
  }

  private void ensureMutable() {
    if (consuming || resolved != null) {
      throw new IllegalStateException("Service collection is consuming or consumed: " + type.getName());
    }
  }

  /**
   * Locates an available anchor while retaining any service instances needed to identify it.
   *
   * @param ordered contributions currently available for relative insertion
   * @param anchor  class or interface identifying the insertion target
   * @return the first matching position, or {@code -1} if the anchor is not yet available
   */
  private int indexOf(List<Entry<T>> ordered, Class<? extends T> anchor) {
    for (int i = 0; i < ordered.size(); i++) {
      if (anchor.isInstance(materialize(ordered.get(i)))) {
        return i;
      }
    }
    return -1;
  }

  /**
   * Selects a replacement target from the collection before any replacements have been applied.
   *
   * @param ordered   contributions with all relative insertions resolved
   * @param predicate runtime-class condition identifying the replacement target
   * @return the first matching contribution
   * @throws IllegalArgumentException if no contribution satisfies the predicate
   */
  private Entry<T> firstMatching(List<Entry<T>> ordered,
                                 Predicate<? super Class<? extends T>> predicate) {
    for (Entry<T> entry : ordered) {
      @SuppressWarnings("unchecked")
      Class<? extends T> runtime = (Class<? extends T>) materialize(entry).getClass();
      if (predicate.test(runtime)) {
        return entry;
      }
    }
    throw new IllegalArgumentException("No registered service matches replacement predicate in " + type.getName());
  }

  /**
   * Obtains a contribution and retains each successfully validated result for later consumption.
   *
   * @param entry contribution whose instance is required
   * @return the existing or newly created service
   * @throws NullPointerException if the factory returns {@code null}
   * @throws ClassCastException   if the result does not implement the declared service contract
   */
  private T materialize(Entry<T> entry) {
    T value = entry.value;
    if (value == null) {
      value = type.cast(Objects.requireNonNull(entry.factory.get(), "Service factory returned null"));
      entry.value = value;
    }
    return value;
  }

  private record Insertion<T>(Class<? extends T> anchor, Entry<T> entry, boolean after) {
  }

  private record Replacement<T>(Predicate<? super Class<? extends T>> predicate, Entry<T> entry) {
  }

  private static final class Entry<T> {
    final Supplier<? extends T> factory;
    @Nullable T value;

    Entry(Supplier<? extends T> factory) {
      this.factory = factory;
    }
  }
}
