package com.kvstore.node;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import java.util.concurrent.CompletableFuture;

import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import com.kvstore.node.TestCluster.Reply;

/**
 * Leader-Follower with W=1, R=1: the leader answers after writing only itself,
 * followers get the value later (200 ms each, one by one). Reading them right away shows stale data.
 */
class InconsistencyWindowTest {

    private static TestCluster cluster;

    @BeforeAll
    static void startCluster() {
        cluster = TestCluster.leaderFollower(4, 1, 1);
    }

    @AfterAll
    static void stopCluster() {
        cluster.close();
    }

    @Test
    void test3_followersAreStaleRightAfterWrite() throws Exception {
        String leader = cluster.urls.get(0);
        List<String> followers = cluster.urls.subList(1, cluster.urls.size());

        // first write: a stale follower answers 404
        Reply first = TestCluster.put(leader, "t3", "v1");
        List<Reply> afterFirst = readAllAtOnce(followers, "t3");
        assertThat(first.status()).isEqualTo(201);
        assertThat(afterFirst).anyMatch(r -> !r.found());

        Thread.sleep(1500); // let replication finish: now every follower has v1

        // second write: a stale follower answers the old version
        Reply second = TestCluster.put(leader, "t3", "v2");
        List<Reply> afterSecond = readAllAtOnce(followers, "t3");
        assertThat(afterSecond).anyMatch(r -> r.found() && r.version() < second.version());

        Thread.sleep(1500);
        assertThat(readAllAtOnce(followers, "t3")).allMatch(r -> r.version() == second.version());
    }

    /** local_read on every follower in parallel, well inside the 1 s window. */
    private static List<Reply> readAllAtOnce(List<String> nodes, String key) {
        List<CompletableFuture<Reply>> calls = nodes.stream()
                .map(url -> CompletableFuture.supplyAsync(() -> TestCluster.localRead(url, key)))
                .toList();
        return calls.stream().map(CompletableFuture::join).toList();
    }
}
