package com.kvstore.loadtest;

import java.util.concurrent.ThreadLocalRandom;

/**
 * Makes reads and writes of the same key happen close together in time.
 *
 * Time is cut into windows (default 2 s). In each window only a few keys are alive
 * (default 10): key-0..key-9 in the first window, key-10..key-19 in the next, and so on.
 * All threads pick from the same small set, so a key gets many reads and writes within
 * milliseconds of each other, while over the whole run many different keys are used.
 */
final class KeyChooser {

    private final int keysPerWindow;
    private final long windowMs;
    private final long startMs;

    KeyChooser(int keysPerWindow, long windowMs) {
        this.keysPerWindow = keysPerWindow;
        this.windowMs = windowMs;
        this.startMs = System.currentTimeMillis();
    }

    String next() {
        long window = (System.currentTimeMillis() - startMs) / windowMs;
        long index = window * keysPerWindow + ThreadLocalRandom.current().nextInt(keysPerWindow);
        return "key-" + index;
    }
}
