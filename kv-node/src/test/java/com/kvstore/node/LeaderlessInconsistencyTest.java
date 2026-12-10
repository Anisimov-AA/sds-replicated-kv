package com.kvstore.node;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ThreadLocalRandom;

import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import com.kvstore.node.TestCluster.Reply;

/**
 * Leaderless, W=N=5, R=1: the node that gets the write (write coordinator) pushes it to the
 * other 4 one by one, about 1 s in total. Reads on other nodes during that time can be stale.
 */
class LeaderlessInconsistencyTest {

    private static TestCluster cluster;

    @BeforeAll
    static void startCluster() {
        cluster = TestCluster.leaderless(5);
    }

    @AfterAll
    static void stopCluster() {
        cluster.close();
    }

    @Test
    void readsDuringWriteCanBeStale_readsAfterAckAreConsistent() throws Exception {
        int coordinatorIndex = ThreadLocalRandom.current().nextInt(cluster.urls.size());
        String coordinator = cluster.urls.get(coordinatorIndex);
        List<String> others = new ArrayList<>(cluster.urls);
        others.remove(coordinatorIndex);

        // 1. write to a random node, it becomes the write coordinator
        CompletableFuture<Reply> write = CompletableFuture.supplyAsync(() -> TestCluster.put(coordinator, "l1", "v1"));

        // 2. inside the update window, read (plain GET) from the other nodes
        Thread.sleep(100);
        List<Reply> during = others.stream().map(url -> TestCluster.get(url, "l1")).toList();
        assertThat(during).anyMatch(r -> !r.found());

        // 3. after the ack, the coordinator has it
        Reply ack = write.get();
        assertThat(ack.status()).isEqualTo(201);
        assertThat(TestCluster.get(coordinator, "l1").version()).isEqualTo(ack.version());

        // 4. after the ack, any other node has it too (W = N)
        String another = others.get(ThreadLocalRandom.current().nextInt(others.size()));
        assertThat(TestCluster.get(another, "l1").version()).isEqualTo(ack.version());
    }
}
