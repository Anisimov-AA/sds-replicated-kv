package com.kvstore.node;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import com.kvstore.node.NodeConfig.Role;

import jakarta.annotation.PreDestroy;

/** What happens when a client write or read arrives at this node. */
@Service
public class KvService {

    /** A client sent a write to a follower: only the leader accepts writes. */
    public static class NotLeaderException extends RuntimeException {
        public NotLeaderException() {
            super("this node is a follower, send writes to the leader");
        }
    }

    private static final Logger log = LoggerFactory.getLogger(KvService.class);

    private final NodeConfig config;
    private final KvStore store;
    private final StorageDelay delay;
    private final ReplicaClient replicas;
    /** Finishes replication to the nodes that are not part of the write quorum. */
    private final ExecutorService background = Executors.newCachedThreadPool();

    public KvService(NodeConfig config, KvStore store, StorageDelay delay, ReplicaClient replicas) {
        this.config = config;
        this.store = store;
        this.delay = delay;
        this.replicas = replicas;
    }

    /**
     * Client write on the leader, or on any leaderless node (it becomes the write coordinator):
     * 1. store it here under the next version (200 ms) - that is 1 node of W,
     * 2. send it to the other nodes one by one (200 ms each) until W nodes have it,
     * 3. answer the client, the remaining nodes get it in the background.
     * Leaderless runs with W = N, so step 3 has nothing left to do there.
     */
    public VersionedValue write(String key, String value) {
        if (config.role() == Role.FOLLOWER) {
            throw new NotLeaderException();
        }
        delay.onWrite();
        VersionedValue saved = store.writeNextVersion(key, value);

        List<String> others = config.replicaUrls();
        int syncCount = config.writeQuorum() - 1;
        for (String url : others.subList(0, syncCount)) {
            replicas.replicate(url, key, value, saved.version());
        }
        List<String> rest = others.subList(syncCount, others.size());
        if (!rest.isEmpty()) {
            background.submit(() -> replicateQuietly(rest, key, value, saved.version()));
        }
        return saved;
    }

    /** Write coming from the leader / coordinator: just store it (200 ms), the version is already decided. */
    public void applyReplica(String key, String value, int version) {
        delay.onWrite();
        store.applyIfNewer(key, value, version);
    }

    /**
     * Client read.
     * Follower, leaderless node, or leader with R=1: the value on this node (50 ms).
     * Leader with R&gt;1: its own value plus R-1 random followers, asked one by one
     * (50 ms each); the highest version wins.
     */
    public Optional<VersionedValue> read(String key) {
        Optional<VersionedValue> newest = readLocal(key);
        if (config.role() != Role.LEADER || config.readQuorum() == 1) {
            return newest;
        }
        List<String> followers = new ArrayList<>(config.followerUrls());
        Collections.shuffle(followers);
        for (String url : followers.subList(0, config.readQuorum() - 1)) {
            newest = newer(newest, replicas.localRead(url, key));
        }
        return newest;
    }

    private static Optional<VersionedValue> newer(Optional<VersionedValue> a, Optional<VersionedValue> b) {
        if (a.isEmpty()) {
            return b;
        }
        if (b.isEmpty()) {
            return a;
        }
        return b.get().version() > a.get().version() ? b : a;
    }

    public Optional<VersionedValue> readLocal(String key) {
        delay.onRead();
        return store.get(key);
    }

    private void replicateQuietly(List<String> urls, String key, String value, int version) {
        for (String url : urls) {
            try {
                replicas.replicate(url, key, value, version);
            } catch (NodeUnavailableException e) {
                log.error("background replication of key={} v{} failed: {}", key, version, e.getMessage());
            }
        }
    }

    @PreDestroy
    void shutdown() {
        background.shutdownNow();
    }
}
