package com.kvstore.node;

import java.util.Map;
import java.util.Optional;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import com.kvstore.node.KvService.NotLeaderException;
import com.kvstore.node.ReplicaClient.ReplicaWrite;

@RestController
@RequestMapping("/kv")
public class KvController {

    public record PutRequest(String key, String value) {
    }

    public record PutResponse(String key, int version) {
    }

    public record GetResponse(String key, String value, int version) {
    }

    private static final Logger log = LoggerFactory.getLogger(KvController.class);

    private final KvService service;

    public KvController(KvService service) {
        this.service = service;
    }

    /** write: 201 with the new version. Empty key is rejected, empty value is fine. */
    @PutMapping
    public ResponseEntity<?> put(@RequestBody PutRequest request) {
        if (request.key() == null || request.key().isEmpty()) {
            return error(HttpStatus.BAD_REQUEST, "key must not be empty");
        }
        if (request.value() == null) {
            return error(HttpStatus.BAD_REQUEST, "value is required");
        }
        VersionedValue saved = service.write(request.key(), request.value());
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(new PutResponse(request.key(), saved.version()));
    }

    /** read: 200 with value and version, or 404 if the key was never written. */
    @GetMapping
    public ResponseEntity<GetResponse> get(@RequestParam String key) {
        return toResponse(key, service.read(key));
    }

    /**
     * Test-only door: the value on THIS node, never asks other nodes.
     * Lets tests see a follower that has not got the write yet.
     */
    @GetMapping("/local_read")
    public ResponseEntity<GetResponse> localRead(@RequestParam String key) {
        return toResponse(key, service.readLocal(key));
    }

    /** Internal: a write pushed by the leader / write coordinator. */
    @PutMapping("/replica")
    public ResponseEntity<Void> replica(@RequestBody ReplicaWrite write) {
        service.applyReplica(write.key(), write.value(), write.version());
        return ResponseEntity.status(HttpStatus.CREATED).build();
    }

    @ExceptionHandler(NotLeaderException.class)
    public ResponseEntity<Map<String, String>> notLeader(NotLeaderException e) {
        return error(HttpStatus.CONFLICT, e.getMessage());
    }

    @ExceptionHandler(NodeUnavailableException.class)
    public ResponseEntity<Map<String, String>> unavailable(NodeUnavailableException e) {
        log.error(e.getMessage());
        return error(HttpStatus.SERVICE_UNAVAILABLE, e.getMessage());
    }

    private static ResponseEntity<GetResponse> toResponse(String key, Optional<VersionedValue> value) {
        return value
                .map(v -> ResponseEntity.ok(new GetResponse(key, v.value(), v.version())))
                .orElse(ResponseEntity.notFound().build());
    }

    private static ResponseEntity<Map<String, String>> error(HttpStatus status, String message) {
        return ResponseEntity.status(status).body(Map.of("error", message));
    }
}
