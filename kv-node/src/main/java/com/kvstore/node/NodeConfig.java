package com.kvstore.node;

import java.util.Arrays;
import java.util.List;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/**
 * Who this node is and how many nodes a read / write must touch.
 * Every node runs the same jar; only these settings differ.
 */
@Component
public class NodeConfig {

    public enum Role { LEADER, FOLLOWER, LEADERLESS }

    private static final Logger log = LoggerFactory.getLogger(NodeConfig.class);

    private final Role role;
    private final List<String> followerUrls;
    private final List<String> peerUrls;
    private final int writeQuorum;
    private final int readQuorum;

    public NodeConfig(@Value("${kv.role}") String role,
                      @Value("${kv.follower-urls}") String followerUrls,
                      @Value("${kv.peer-urls}") String peerUrls,
                      @Value("${kv.write-quorum}") int writeQuorum,
                      @Value("${kv.read-quorum}") int readQuorum) {
        this.role = Role.valueOf(role.trim().toUpperCase());
        this.followerUrls = splitUrls(followerUrls);
        this.peerUrls = splitUrls(peerUrls);
        this.writeQuorum = writeQuorum;
        this.readQuorum = readQuorum;
        validate();
        log.info("node role={} N={} W={} R={} followers={} peers={}",
                this.role, clusterSize(), writeQuorum, readQuorum, this.followerUrls, this.peerUrls);
    }

    /** N: this node plus the nodes it replicates to. */
    public int clusterSize() {
        return 1 + replicaUrls().size();
    }

    /** Nodes that get a copy of every write this node coordinates. */
    public List<String> replicaUrls() {
        return switch (role) {
            case LEADER -> followerUrls;
            case LEADERLESS -> peerUrls;
            case FOLLOWER -> List.of();
        };
    }

    private void validate() {
        if (role == Role.FOLLOWER) {
            return;
        }
        int n = clusterSize();
        if (writeQuorum < 1 || writeQuorum > n || readQuorum < 1 || readQuorum > n) {
            throw new IllegalStateException(
                    "W and R must be between 1 and N=" + n + ", got W=" + writeQuorum + " R=" + readQuorum);
        }
    }

    private static List<String> splitUrls(String csv) {
        return Arrays.stream(csv.split(","))
                .map(String::trim)
                .filter(s -> !s.isEmpty())
                .map(s -> s.endsWith("/") ? s.substring(0, s.length() - 1) : s)
                .toList();
    }

    public Role role() { return role; }
    public List<String> followerUrls() { return followerUrls; }
    public List<String> peerUrls() { return peerUrls; }
    public int writeQuorum() { return writeQuorum; }
    public int readQuorum() { return readQuorum; }
}
