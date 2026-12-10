package com.kvstore.loadtest;

import java.io.BufferedWriter;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Sends a mix of reads and writes to the key-value store, records every request in a CSV
 * and prints latency and stale-read statistics.
 *
 * Example (leader-follower, 10% writes):
 *   java -jar load-tester.jar --write-url http://leader:8080
 *        --read-urls http://leader:8080,http://f1:8080,http://f2:8080,http://f3:8080,http://f4:8080
 *        --write-ratio 0.1 --out results/w5r1-10.csv
 */
public final class LoadTester {

    public static void main(String[] args) throws Exception {
        Locale.setDefault(Locale.ROOT);   // 14.3 s, not 14,3 s
        Options opt = Options.parse(args);
        KeyChooser keys = new KeyChooser(opt.keys(), opt.windowMs());
        KeyHistory history = new KeyHistory();
        AtomicInteger issued = new AtomicInteger();
        AtomicInteger readTurn = new AtomicInteger();

        List<Worker> workers = new ArrayList<>();
        List<Thread> threads = new ArrayList<>();
        long start = System.currentTimeMillis();
        for (int i = 0; i < opt.threads(); i++) {
            Worker w = new Worker(opt, keys, history, issued, readTurn);
            Thread t = new Thread(w, "worker-" + i);
            workers.add(w);
            threads.add(t);
            t.start();
        }
        for (Thread t : threads) {
            t.join();
        }
        long wallMs = System.currentTimeMillis() - start;

        List<RequestRecord> all = new ArrayList<>();
        workers.forEach(w -> all.addAll(w.records()));
        writeCsv(Path.of(opt.out()), all);
        printSummary(opt, all, wallMs);
    }

    private static void writeCsv(Path file, List<RequestRecord> records) throws IOException {
        if (file.getParent() != null) {
            Files.createDirectories(file.getParent());
        }
        try (BufferedWriter out = Files.newBufferedWriter(file)) {
            out.write(RequestRecord.CSV_HEADER);
            out.newLine();
            for (RequestRecord r : records) {
                out.write(r.toCsv());
                out.newLine();
            }
        }
    }

    private static void printSummary(Options opt, List<RequestRecord> all, long wallMs) {
        List<RequestRecord> reads = all.stream().filter(r -> r.type().equals("READ")).toList();
        List<RequestRecord> writes = all.stream().filter(r -> r.type().equals("WRITE")).toList();
        long stale = reads.stream().filter(RequestRecord::stale).count();
        long strict = reads.stream().filter(RequestRecord::staleStrict).count();
        long errors = all.stream().filter(r -> r.status() != 200 && r.status() != 201 && r.status() != 404).count();

        System.out.printf("write ratio %.0f%%, %d requests, %d threads, %d keys per %d ms window%n",
                opt.writeRatio() * 100, all.size(), opt.threads(), opt.keys(), opt.windowMs());
        System.out.printf("wall time   %.1f s, throughput %.1f req/s, errors %d%n",
                wallMs / 1000.0, all.size() / (wallMs / 1000.0), errors);
        System.out.println("reads       " + Stats.of(reads));
        System.out.println("writes      " + Stats.of(writes));
        System.out.printf("stale reads %d of %d (%.2f%%) - older than the newest write acked by the end of the read%n",
                stale, reads.size(), percent(stale, reads.size()));
        System.out.printf("  strict    %d (%.2f%%) - older than a write acked before the read was sent%n",
                strict, percent(strict, reads.size()));
        System.out.println("csv         " + Path.of(opt.out()).toAbsolutePath());
    }

    private static double percent(long part, long whole) {
        return whole == 0 ? 0.0 : 100.0 * part / whole;
    }

    /** Latency summary of a list of requests. */
    private record Stats(int n, double mean, long p50, long p99, long max) {
        static Stats of(List<RequestRecord> rs) {
            if (rs.isEmpty()) {
                return new Stats(0, 0, 0, 0, 0);
            }
            long[] l = rs.stream().mapToLong(RequestRecord::latencyMs).sorted().toArray();
            double mean = Arrays.stream(l).average().orElse(0);
            return new Stats(l.length, mean, l[(l.length - 1) / 2], l[(int) Math.ceil(0.99 * l.length) - 1], l[l.length - 1]);
        }

        @Override
        public String toString() {
            return String.format("n=%d mean=%.1f ms p50=%d ms p99=%d ms max=%d ms", n, mean, p50, p99, max);
        }
    }
}
