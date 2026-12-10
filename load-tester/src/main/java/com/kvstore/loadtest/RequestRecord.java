package com.kvstore.loadtest;

/**
 * One request, one CSV line.
 *
 * @param gapMs         time since the other kind of request on the same key
 *                      (read: since the last write was acked, write: since the last read), -1 if none yet
 * @param expectedStart read only: newest version acked before this read was sent
 * @param expectedEnd   read only: newest version acked when this read came back
 *                      (the check from the assignment: response_version &lt; last_written_version)
 * @param stale         read only: version &lt; expectedEnd (404 counts as version 0)
 * @param staleStrict   read only: version &lt; expectedStart, the write was finished before the read began
 */
record RequestRecord(long startMs, String type, String node, String key, long latencyMs,
                     int status, int version, int expectedStart, int expectedEnd,
                     boolean stale, boolean staleStrict, long gapMs) {

    static final String CSV_HEADER = "start_ms,type,node,key,latency_ms,status,version,"
            + "expected_start,expected_end,stale,stale_strict,gap_ms";

    String toCsv() {
        return startMs + "," + type + "," + node + "," + key + "," + latencyMs + "," + status + ","
                + version + "," + expectedStart + "," + expectedEnd + ","
                + (stale ? 1 : 0) + "," + (staleStrict ? 1 : 0) + "," + gapMs;
    }
}
