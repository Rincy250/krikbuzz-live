package com.krikbuzz.live;

import java.util.ArrayList;
import java.util.List;

/**
 * One fan's place in the feed. Only one thread ever sends to a fan at a time:
 * the connecting thread while catching up, then the broadcaster once live.
 */
public class FanConnection {
    private record Waiting(int seq, String message) {}

    final MatchHub.Fan fan;
    private volatile int lastSent;
    private boolean live; // guarded by this
    private List<Waiting> waiting = new ArrayList<>(); // guarded by this

    FanConnection(MatchHub.Fan fan, int since) {
        this.fan = fan;
        this.lastSent = since;
    }

    /** Catching up: sends a stored ball. */
    void sendMissed(int seq, String message) throws Exception {
        if (seq <= lastSent) return;
        fan.send(message);
        lastSent = seq;
    }

    /** A new ball. Queued while the fan is still catching up. */
    void offer(int seq, String message) throws Exception {
        synchronized (this) {
            if (!live) {
                waiting.add(new Waiting(seq, message));
                return;
            }
        }
        if (seq <= lastSent) return;
        fan.send(message);
        lastSent = seq;
    }

    /** A message that is not a ball. Only live fans get it; it is never replayed. */
    void sendInfo(String message) throws Exception {
        synchronized (this) {
            if (!live) return;
        }
        fan.send(message);
    }

    /** Sends whatever queued up while catching up, then switches to live. */
    void goLive() throws Exception {
        while (true) {
            List<Waiting> batch;
            synchronized (this) {
                if (waiting.isEmpty()) {
                    live = true;
                    waiting = null;
                    return;
                }
                batch = waiting;
                waiting = new ArrayList<>();
            }
            for (Waiting w : batch) sendMissed(w.seq(), w.message()); // skips duplicates
        }
    }

    int lastSent() {
        return lastSent;
    }
}
