package com.kvstore.node;

import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;

import org.springframework.stereotype.Component;

/** The in-memory hashtable of one node. Nothing is persisted. */
@Component
public class KvStore {

    private final ConcurrentMap<String, VersionedValue> data = new ConcurrentHashMap<>();

    public Optional<VersionedValue> get(String key) {
        return Optional.ofNullable(data.get(key));
    }

    /**
     * Stores the value under the next version of the key.
     * Atomic per key, so two concurrent writes never get the same version.
     */
    public VersionedValue writeNextVersion(String key, String value) {
        return data.compute(key, (k, old) ->
                new VersionedValue(value, old == null ? 1 : old.version() + 1));
    }
}
