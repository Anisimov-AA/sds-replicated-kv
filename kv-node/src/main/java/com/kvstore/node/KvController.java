package com.kvstore.node;

import java.util.Map;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/kv")
public class KvController {

    public record PutRequest(String key, String value) {
    }

    public record PutResponse(String key, int version) {
    }

    public record GetResponse(String key, String value, int version) {
    }

    private final KvStore store;
    private final StorageDelay delay;

    public KvController(KvStore store, StorageDelay delay) {
        this.store = store;
        this.delay = delay;
    }

    /** write: 201 with the new version. Empty key is rejected, empty value is fine. */
    @PutMapping
    public ResponseEntity<?> put(@RequestBody PutRequest request) {
        if (request.key() == null || request.key().isEmpty()) {
            return ResponseEntity.badRequest().body(Map.of("error", "key must not be empty"));
        }
        if (request.value() == null) {
            return ResponseEntity.badRequest().body(Map.of("error", "value is required"));
        }
        delay.onWrite();
        VersionedValue saved = store.writeNextVersion(request.key(), request.value());
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(new PutResponse(request.key(), saved.version()));
    }

    /** read: 200 with value and version, or 404 if the key was never written. */
    @GetMapping
    public ResponseEntity<GetResponse> get(@RequestParam String key) {
        return readLocal(key);
    }

    /**
     * Test-only door: the value on THIS node, never asks other nodes.
     * Lets tests see a follower that has not got the write yet.
     */
    @GetMapping("/local_read")
    public ResponseEntity<GetResponse> localRead(@RequestParam String key) {
        return readLocal(key);
    }

    private ResponseEntity<GetResponse> readLocal(String key) {
        delay.onRead();
        return store.get(key)
                .map(v -> ResponseEntity.ok(new GetResponse(key, v.value(), v.version())))
                .orElse(ResponseEntity.notFound().build());
    }
}
