package com.kvstore.node;

import java.io.IOException;
import java.net.ServerSocket;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.context.ConfigurableApplicationContext;

/**
 * Starts real nodes inside the test JVM, each on its own random port,
 * with the real 200 ms / 50 ms delays. Small HTTP helpers for the tests.
 */
final class TestCluster implements AutoCloseable {

    /** What a node answered: HTTP status and, if present, the version in the body. */
    record Reply(int status, int version) {
        boolean found() {
            return status == 200;
        }
    }

    private static final Pattern VERSION = Pattern.compile("\"version\"\\s*:\\s*(\\d+)");
    private static final HttpClient HTTP = HttpClient.newHttpClient();

    private final List<ConfigurableApplicationContext> contexts = new ArrayList<>();
    final List<String> urls = new ArrayList<>();

    /** 1 leader (urls[0]) + followers (urls[1..]). */
    static TestCluster leaderFollower(int followers, int w, int r) {
        TestCluster c = new TestCluster();
        List<String> followerUrls = new ArrayList<>();
        for (int i = 0; i < followers; i++) {
            followerUrls.add(c.start(Map.of("kv.role", "follower")));
        }
        String leader = c.start(Map.of(
                "kv.role", "leader",
                "kv.follower-urls", String.join(",", followerUrls),
                "kv.write-quorum", String.valueOf(w),
                "kv.read-quorum", String.valueOf(r)));
        c.urls.add(0, leader);
        return c;
    }

    /** Leaderless nodes, every node knows all the others, W = N, R = 1. */
    static TestCluster leaderless(int nodes) {
        TestCluster c = new TestCluster();
        List<Integer> ports = new ArrayList<>();
        for (int i = 0; i < nodes; i++) {
            ports.add(freePort());
        }
        for (int port : ports) {
            String peers = ports.stream().filter(p -> p != port)
                    .map(p -> "http://localhost:" + p).collect(Collectors.joining(","));
            c.start(Map.of(
                    "server.port", String.valueOf(port),
                    "kv.role", "leaderless",
                    "kv.peer-urls", peers,
                    "kv.write-quorum", String.valueOf(nodes),
                    "kv.read-quorum", "1"));
        }
        return c;
    }

    /** A leader whose only follower is a port where nothing listens. */
    static TestCluster leaderWithDeadFollower() {
        TestCluster c = new TestCluster();
        c.start(Map.of(
                "kv.role", "leader",
                "kv.follower-urls", "http://localhost:" + freePort(),
                "kv.write-quorum", "2",
                "kv.read-quorum", "2"));
        return c;
    }

    private String start(Map<String, String> props) {
        Map<String, String> all = new HashMap<>(props);
        all.putIfAbsent("server.port", "0");
        // as command-line args, so they win over application.properties
        String[] args = all.entrySet().stream()
                .map(e -> "--" + e.getKey() + "=" + e.getValue())
                .toArray(String[]::new);
        ConfigurableApplicationContext ctx = new SpringApplicationBuilder(KvNodeApplication.class).run(args);
        contexts.add(ctx);
        String url = "http://localhost:" + ctx.getEnvironment().getProperty("local.server.port");
        urls.add(url);
        return url;
    }

    private static int freePort() {
        try (ServerSocket s = new ServerSocket(0)) {
            return s.getLocalPort();
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
    }

    static Reply put(String nodeUrl, String key, String value) {
        String body = "{\"key\":\"" + key + "\",\"value\":\"" + value + "\"}";
        return send(HttpRequest.newBuilder(URI.create(nodeUrl + "/kv"))
                .header("Content-Type", "application/json")
                .PUT(HttpRequest.BodyPublishers.ofString(body)).build());
    }

    static Reply get(String nodeUrl, String key) {
        return send(HttpRequest.newBuilder(URI.create(nodeUrl + "/kv?key=" + key)).GET().build());
    }

    static Reply localRead(String nodeUrl, String key) {
        return send(HttpRequest.newBuilder(URI.create(nodeUrl + "/kv/local_read?key=" + key)).GET().build());
    }

    private static Reply send(HttpRequest request) {
        try {
            HttpResponse<String> res = HTTP.send(request, HttpResponse.BodyHandlers.ofString());
            Matcher m = VERSION.matcher(res.body());
            return new Reply(res.statusCode(), m.find() ? Integer.parseInt(m.group(1)) : 0);
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }

    @Override
    public void close() {
        contexts.forEach(ConfigurableApplicationContext::close);
    }
}
