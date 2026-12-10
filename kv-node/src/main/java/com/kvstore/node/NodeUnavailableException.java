package com.kvstore.node;

/** Another node did not answer. The client gets 503, there are no retries. */
public class NodeUnavailableException extends RuntimeException {

    public NodeUnavailableException(String nodeUrl, Throwable cause) {
        super("node unavailable: " + nodeUrl, cause);
    }
}
