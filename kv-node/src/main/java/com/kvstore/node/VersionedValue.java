package com.kvstore.node;

/** A stored value together with its logical version (1 on first write, +1 on each next write). */
public record VersionedValue(String value, int version) {
}
