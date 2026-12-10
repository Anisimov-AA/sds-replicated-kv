package com.kvstore.node;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/**
 * Simulates slow storage. Without these pauses writes finish so fast
 * that stale reads are almost impossible to catch.
 */
@Component
public class StorageDelay {

    private final long writeDelayMs;
    private final long readDelayMs;

    public StorageDelay(@Value("${kv.write-delay-ms}") long writeDelayMs,
                        @Value("${kv.read-delay-ms}") long readDelayMs) {
        this.writeDelayMs = writeDelayMs;
        this.readDelayMs = readDelayMs;
    }

    public void onWrite() {
        sleep(writeDelayMs);
    }

    public void onRead() {
        sleep(readDelayMs);
    }

    private static void sleep(long ms) {
        try {
            Thread.sleep(ms);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }
}
