package com.kvstore.node;

import java.net.http.HttpClient;
import java.time.Duration;
import java.util.Optional;

import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

/** HTTP calls from one node to another. */
@Component
public class ReplicaClient {

    /** Body of a replication message: the version is already decided by the sender. */
    public record ReplicaWrite(String key, String value, int version) {
    }

    private record ReadBody(String key, String value, int version) {
    }

    private final RestClient http;

    public ReplicaClient() {
        HttpClient client = HttpClient.newBuilder()
                .connectTimeout(Duration.ofSeconds(2))
                .build();
        JdkClientHttpRequestFactory factory = new JdkClientHttpRequestFactory(client);
        factory.setReadTimeout(Duration.ofSeconds(10));
        this.http = RestClient.builder().requestFactory(factory).build();
    }

    /** Sends the write to one node and waits until that node has stored it. */
    public void replicate(String nodeUrl, String key, String value, int version) {
        try {
            http.put()
                    .uri(nodeUrl + "/kv/replica")
                    .contentType(MediaType.APPLICATION_JSON)
                    .body(new ReplicaWrite(key, value, version))
                    .retrieve()
                    .toBodilessEntity();
        } catch (RestClientException e) {
            throw new NodeUnavailableException(nodeUrl, e);
        }
    }

    /** The value stored on one node only, empty if that node does not have the key. */
    public Optional<VersionedValue> localRead(String nodeUrl, String key) {
        try {
            ReadBody body = http.get()
                    .uri(nodeUrl + "/kv/local_read?key={key}", key)
                    .retrieve()
                    .body(ReadBody.class);
            return Optional.ofNullable(body).map(b -> new VersionedValue(b.value(), b.version()));
        } catch (HttpClientErrorException e) {
            if (e.getStatusCode() == HttpStatus.NOT_FOUND) {
                return Optional.empty();
            }
            throw new NodeUnavailableException(nodeUrl, e);
        } catch (RestClientException e) {
            throw new NodeUnavailableException(nodeUrl, e);
        }
    }
}
