package com.kvstore.loadtest;

import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Command line: --name value pairs.
 *
 * <pre>
 * --write-url   where writes go (the leader, or the load balancer for leaderless)
 * --read-urls   comma-separated, reads go round-robin over them (all 5 nodes, or the load balancer)
 * --write-ratio share of writes, 0.01 / 0.1 / 0.5 / 0.9
 * --requests    total requests (default 3000)
 * --threads     concurrent clients (default 16)
 * --keys        keys alive at the same time (default 10)
 * --window-ms   how long a set of keys stays alive before the next one (default 2000)
 * --out         CSV file for every request
 * </pre>
 */
record Options(String writeUrl, List<String> readUrls, double writeRatio, int requests,
               int threads, int keys, long windowMs, String out) {

    static Options parse(String[] args) {
        Map<String, String> m = new HashMap<>();
        for (int i = 0; i + 1 < args.length; i += 2) {
            if (!args[i].startsWith("--")) {
                throw new IllegalArgumentException("expected --name value, got " + args[i]);
            }
            m.put(args[i].substring(2), args[i + 1]);
        }
        String writeUrl = require(m, "write-url");
        List<String> readUrls = Arrays.stream(m.getOrDefault("read-urls", writeUrl).split(","))
                .map(String::trim).filter(s -> !s.isEmpty()).toList();
        return new Options(
                writeUrl,
                readUrls,
                Double.parseDouble(require(m, "write-ratio")),
                Integer.parseInt(m.getOrDefault("requests", "3000")),
                Integer.parseInt(m.getOrDefault("threads", "16")),
                Integer.parseInt(m.getOrDefault("keys", "10")),
                Long.parseLong(m.getOrDefault("window-ms", "2000")),
                m.getOrDefault("out", "results.csv"));
    }

    private static String require(Map<String, String> m, String name) {
        String v = m.get(name);
        if (v == null) {
            throw new IllegalArgumentException("missing --" + name);
        }
        return v;
    }
}
