package org.tv.douyin.playerlab;

/** Per-player/output lifetime gate. No source reuse or seek is allowed while armed. */
public final class FrameGate {
    private boolean decoded, closed;
    private long timestamp = -1, frame;
    public void decoded() { if (!closed) decoded = true; }
    public boolean texture(long timestampNs) {
        if (closed || timestampNs <= 0 || timestampNs <= timestamp) return false;
        timestamp = timestampNs; frame++; return true;
    }
    public boolean ready() { return !closed && decoded && frame > 0; }
    public long frame() { return frame; }
    public long timestamp() { return timestamp; }
    public void close() { closed = true; }
}
