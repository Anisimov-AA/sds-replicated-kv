package com.kvstore.loadtest;

import java.io.IOException;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ThreadLocalRandom;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * One client thread: takes request numbers until the total is reached;
 * each request is a write with probability write-ratio, otherwise a read.
 */
final class Worker implements Runnable {

    private static final Pattern VERSION = Pattern.compile("\"version\"\\s*:\\s*(\\d+)");

    private final Options opt;
    private final KeyChooser keys;
    private final KeyHistory history;
    private final AtomicInteger issued;
    private final AtomicInteger readTurn;
    private final HttpClient http;
    private final List<RequestRecord> records = new ArrayList<>();

    Worker(Options opt, KeyChooser keys, KeyHistory history, AtomicInteger issued, AtomicInteger readTurn) {
        this.opt = opt;
        this.keys = keys;
        this.history = history;
        this.issued = issued;
        this.readTurn = readTurn;
        this.http = HttpClient.newBuilder()
                .version(HttpClient.Version.HTTP_1_1)
                .connectTimeout(Duration.ofSeconds(5))
                .build();
    }

    List<RequestRecord> records() {
        return records;
    }

    @Override
    public void run() {
        while (issued.getAndIncrement() < opt.requests()) {
            String key = keys.next();
            if (ThreadLocalRandom.current().nextDouble() < opt.writeRatio()) {
                write(key);
            } else {
                read(key);
            }
        }
    }

    private void write(String key) {
        String value = "v" + System.nanoTime();
        HttpRequest req = HttpRequest.newBuilder(URI.create(opt.writeUrl() + "/kv"))
                .timeout(Duration.ofSeconds(30))
                .header("Content-Type", "application/json")
                .PUT(HttpRequest.BodyPublishers.ofString("{\"key\":\"" + key + "\",\"value\":\"" + value + "\"}"))
                .build();
        long lastRead = history.lastReadMs(key);
        long start = System.currentTimeMillis();
        Reply reply = send(req);
        long end = System.currentTimeMillis();
        if (reply.status() == 201) {
            history.writeAcked(key, reply.version(), end);
        }
        records.add(new RequestRecord(start, "WRITE", opt.writeUrl(), key, end - start,
                reply.status(), reply.version(), 0, 0, false, false, lastRead < 0 ? -1 : start - lastRead));
    }

    private void read(String key) {
        String node = opt.readUrls().get(Math.floorMod(readTurn.getAndIncrement(), opt.readUrls().size()));
        HttpRequest req = HttpRequest.newBuilder(
                        URI.create(node + "/kv?key=" + URLEncoder.encode(key, StandardCharsets.UTF_8)))
                .timeout(Duration.ofSeconds(30))
                .GET()
                .build();
        int expectedStart = history.lastWrittenVersion(key);
        long lastWrite = history.lastWriteMs(key);
        long start = System.currentTimeMillis();
        Reply reply = send(req);
        long end = System.currentTimeMillis();
        int expectedEnd = history.lastWrittenVersion(key);
        history.readDone(key, end);
        boolean answered = reply.status() == 200 || reply.status() == 404;
        records.add(new RequestRecord(start, "READ", node, key, end - start, reply.status(),
                reply.version(), expectedStart, expectedEnd,
                answered && reply.version() < expectedEnd,
                answered && reply.version() < expectedStart,
                lastWrite < 0 ? -1 : start - lastWrite));
    }

    private record Reply(int status, int version) {
    }

    private Reply send(HttpRequest req) {
        try {
            HttpResponse<String> res = http.send(req, HttpResponse.BodyHandlers.ofString());
            Matcher m = VERSION.matcher(res.body());
            return new Reply(res.statusCode(), m.find() ? Integer.parseInt(m.group(1)) : 0);
        } catch (IOException e) {
            return new Reply(-1, 0);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return new Reply(-1, 0);
        }
    }
}
