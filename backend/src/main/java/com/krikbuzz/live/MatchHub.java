package com.krikbuzz.live;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.krikbuzz.match.Ball;
import com.krikbuzz.match.LiveMatchService;
import com.krikbuzz.match.Scorecard.Score;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

/**
 * Sends every ball to every fan watching a match. Knows nothing about WebSockets:
 * a Fan is anything that can receive a JSON text. That keeps this easy to test.
 */
@Component
public class MatchHub {
    private static final Logger log = LoggerFactory.getLogger(MatchHub.class);
    private static final int PAGE = 1000;

    /** One connected fan. LiveSocketHandler turns a WebSocket into one of these. */
    public interface Fan {
        void send(String json) throws Exception;
        void ping() throws Exception;
        void close();
    }

    private final LiveMatchService live;
    private final ObjectMapper json;
    private final Map<String, Set<FanConnection>> rooms = new ConcurrentHashMap<>();
    // One thread sends the live balls, so they always go out in seq order,
    // and a slow fan can never slow down the simulator.
    private final ExecutorService broadcaster = Executors.newSingleThreadExecutor(r -> {
        Thread t = new Thread(r, "ball-broadcaster");
        t.setDaemon(true);
        return t;
    });

    public MatchHub(LiveMatchService live, ObjectMapper json) {
        this.live = live;
        this.json = json;
        live.onBall(this::bowled);
    }

    /**
     * A fan connects. Order matters here:
     * 1. Join the room first, so no new ball can be missed. New balls wait in a queue.
     * 2. Send every stored ball after `since`, oldest first.
     * 3. Send the queued balls, skipping any already sent, and only then go live.
     * Throws ApiException if the match does not exist.
     */
    public FanConnection join(String matchId, Integer since, Fan fan) {
        live.find(matchId);
        int start = since == null ? live.lastSeq(matchId) : Math.max(0, since);
        FanConnection connection = new FanConnection(fan, start);
        rooms.computeIfAbsent(matchId, id -> ConcurrentHashMap.newKeySet()).add(connection);
        try {
            // Only read the database if this fan really missed balls. A new fan, or one
            // who was away for a moment, connects without touching the database at all.
            if (start < live.lastSeq(matchId)) {
                int from = start;
                List<Ball> page;
                do {
                    page = live.ballsAfter(matchId, from, PAGE);
                    for (Ball ball : page) {
                        connection.sendMissed(ball.seq(), json.writeValueAsString(ball));
                        from = ball.seq();
                    }
                } while (page.size() == PAGE);
            }
            connection.goLive();
        } catch (Exception e) {
            leave(matchId, connection);
            fan.close();
        }
        return connection;
    }

    public void leave(String matchId, FanConnection connection) {
        Set<FanConnection> room = rooms.get(matchId);
        if (room != null) room.remove(connection);
    }

    public int fanCount(String matchId) {
        Set<FanConnection> room = rooms.get(matchId);
        return room == null ? 0 : room.size();
    }

    /** Keeps idle connections open through proxies. Called on a timer. */
    public void pingAll() {
        rooms.forEach((matchId, room) -> room.forEach(c -> {
            try {
                c.fan.ping();
            } catch (Exception e) {
                drop(matchId, c);
            }
        }));
    }

    /** Sends a non-ball message, like a leaderboard update, to every live fan of a match. */
    public void broadcastInfo(String matchId, String message) {
        broadcaster.execute(() -> {
            Set<FanConnection> room = rooms.get(matchId);
            if (room == null) return;
            for (FanConnection c : room) {
                try {
                    c.sendInfo(message);
                } catch (Exception e) {
                    drop(matchId, c);
                }
            }
        });
    }

    private void bowled(String matchId, Ball ball, Score score, boolean overFinished) {
        broadcaster.execute(() -> {
            Set<FanConnection> room = rooms.get(matchId);
            if (room == null || room.isEmpty()) return;
            String message;
            try {
                Map<String, Object> body = json.convertValue(ball, new TypeReference<Map<String, Object>>() {});
                body.put("score", score); // live balls also carry the new score
                message = json.writeValueAsString(body);
            } catch (Exception e) {
                log.error("Could not write ball {}", ball.seq(), e);
                return;
            }
            for (FanConnection c : room) {
                try {
                    c.offer(ball.seq(), message);
                } catch (Exception e) {
                    drop(matchId, c);
                }
            }
        });
    }

    private void drop(String matchId, FanConnection c) {
        leave(matchId, c);
        c.fan.close();
    }
}
