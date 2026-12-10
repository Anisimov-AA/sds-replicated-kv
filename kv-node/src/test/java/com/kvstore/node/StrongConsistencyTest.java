package com.kvstore.node;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import com.kvstore.node.TestCluster.Reply;

/** Leader-Follower with W=5, R=1: once the leader says 201, every node has the value. */
class StrongConsistencyTest {

    private static TestCluster cluster;

    @BeforeAll
    static void startCluster() {
        cluster = TestCluster.leaderFollower(4, 5, 1);
    }

    @AfterAll
    static void stopCluster() {
        cluster.close();
    }

    @Test
    void test1_readFromLeaderAfterWriteSeesNewValue() {
        String leader = cluster.urls.get(0);

        Reply first = TestCluster.put(leader, "t1", "v1");
        Reply second = TestCluster.put(leader, "t1", "v2");

        assertThat(first.status()).isEqualTo(201);
        assertThat(second.version()).isEqualTo(first.version() + 1);
        Reply read = TestCluster.get(leader, "t1");
        assertThat(read.found()).isTrue();
        assertThat(read.version()).isEqualTo(second.version());
    }

    @Test
    void test2_readFromAnyFollowerAfterWriteSeesNewValue() {
        String leader = cluster.urls.get(0);

        Reply write = TestCluster.put(leader, "t2", "v1");

        assertThat(write.status()).isEqualTo(201);
        for (String follower : cluster.urls.subList(1, cluster.urls.size())) {
            Reply read = TestCluster.get(follower, "t2");
            assertThat(read.found()).as("follower %s", follower).isTrue();
            assertThat(read.version()).as("follower %s", follower).isEqualTo(write.version());
        }
    }
}
