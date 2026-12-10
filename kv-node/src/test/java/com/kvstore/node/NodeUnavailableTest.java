package com.kvstore.node;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

/** A node that must be contacted does not answer: the client gets 503, no retries. */
class NodeUnavailableTest {

    private static TestCluster cluster;

    @BeforeAll
    static void startCluster() {
        cluster = TestCluster.leaderWithDeadFollower();
    }

    @AfterAll
    static void stopCluster() {
        cluster.close();
    }

    @Test
    void writeNeedingDeadFollowerReturns503() {
        assertThat(TestCluster.put(cluster.urls.get(0), "d1", "v1").status()).isEqualTo(503);
    }

    @Test
    void readNeedingDeadFollowerReturns503() {
        assertThat(TestCluster.get(cluster.urls.get(0), "d1").status()).isEqualTo(503);
    }
}
