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
     * Used by the node that owns the write (leader / write coordinator):
     * stores the value under the next version of the key.
     * Atomic per key, so two concurrent writes never get the same version.
     */
    public VersionedValue writeNextVersion(String key, String value) {
        return data.compute(key, (k, old) ->
                new VersionedValue(value, old == null ? 1 : old.version() + 1));
    }

    /**
     * Used by replicas: keeps the incoming value only if it is newer.
     * Replication messages can arrive out of order, an older one must not overwrite a newer one.
     */
    public VersionedValue applyIfNewer(String key, String value, int version) {
        return data.merge(key, new VersionedValue(value, version),
                (old, incoming) -> incoming.version() > old.version() ? incoming : old);
    }
}
