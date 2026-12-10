package com.kvstore.loadtest;

import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;

/**
 * What the client knows about each key: the newest version a write was acknowledged with,
 * and when the key was last written / read. Shared by all threads.
 */
final class KeyHistory {

    private record State(int lastWrittenVersion, long lastWriteMs, long lastReadMs) {
    }

    private static final State EMPTY = new State(0, -1, -1);

    private final ConcurrentMap<String, State> keys = new ConcurrentHashMap<>();

    /** Newest acknowledged version of the key, 0 if it was never written. */
    int lastWrittenVersion(String key) {
        return keys.getOrDefault(key, EMPTY).lastWrittenVersion();
    }

    long lastWriteMs(String key) {
        return keys.getOrDefault(key, EMPTY).lastWriteMs();
    }

    long lastReadMs(String key) {
        return keys.getOrDefault(key, EMPTY).lastReadMs();
    }

    void writeAcked(String key, int version, long atMs) {
        keys.merge(key, new State(version, atMs, -1), (old, n) ->
                new State(Math.max(old.lastWrittenVersion(), version), atMs, old.lastReadMs()));
    }

    void readDone(String key, long atMs) {
        keys.merge(key, new State(0, -1, atMs), (old, n) ->
                new State(old.lastWrittenVersion(), old.lastWriteMs(), atMs));
    }
}
