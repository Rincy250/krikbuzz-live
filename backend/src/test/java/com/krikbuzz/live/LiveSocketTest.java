package com.krikbuzz.live;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.krikbuzz.match.LiveMatchService;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.web.socket.CloseStatus;
import org.springframework.web.socket.TextMessage;
import org.springframework.web.socket.WebSocketSession;
import org.springframework.web.socket.client.standard.StandardWebSocketClient;
import org.springframework.web.socket.handler.TextWebSocketHandler;

/** Starts the real server on a free port and connects real WebSocket clients to it. */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
        properties = {"app.simulator-enabled=false", "app.llm-api-key=", "spring.datasource.hikari.maximum-pool-size=2"})
class LiveSocketTest {
    @LocalServerPort int port;
    @Autowired JdbcTemplate db;
    @Autowired LiveMatchService live;
    @Autowired MatchHub hub;

    private final ObjectMapper json = new ObjectMapper();
    private final String id = "ws-" + System.nanoTime();
    private final List<WebSocketSession> open = new ArrayList<>();

    /** A test fan: keeps every message it gets, and how the connection closed. */
    static class Listener extends TextWebSocketHandler {
        final BlockingQueue<String> messages = new LinkedBlockingQueue<>();
        final CompletableFuture<CloseStatus> closed = new CompletableFuture<>();

        @Override
        protected void handleTextMessage(WebSocketSession session, TextMessage message) {
            messages.add(message.getPayload());
        }

        @Override
        public void afterConnectionClosed(WebSocketSession session, CloseStatus status) {
            closed.complete(status);
        }
    }

    private Listener connect(String query) throws Exception {
        Listener listener = new Listener();
        open.add(new StandardWebSocketClient()
                .execute(listener, "ws://localhost:" + port + "/ws?" + query).get(5, TimeUnit.SECONDS));
        return listener;
    }

    /** The server registers a fan just after the handshake, so wait until it has. */
    private void waitForFans(int count) throws Exception {
        long deadline = System.currentTimeMillis() + 60_000;
        while (hub.fanCount(id) < count) {
            assertTrue(System.currentTimeMillis() < deadline, "fans were not registered in time");
            Thread.sleep(20);
        }
    }

    private JsonNode next(Listener listener) throws Exception {
        String message = listener.messages.poll(5, TimeUnit.SECONDS);
        assertNotNull(message, "no ball arrived");
        return json.readTree(message);
    }

    @BeforeEach
    void createMatch() {
        db.update("INSERT INTO matches (id, team_a, team_b, overs) VALUES (?, 'Reds', 'Blues', 1)", id);
    }

    @AfterEach
    void cleanUp() throws Exception {
        for (WebSocketSession s : open) if (s.isOpen()) s.close();
        db.update("DELETE FROM balls WHERE match_id = ?", id);
        db.update("DELETE FROM matches WHERE id = ?", id);
    }

    @Test
    void reconnectingFanGetsMissedBallsInOrderThenLiveOnes() throws Exception {
        live.bowlMany(id, 4);
        Listener fan = connect("matchId=" + id + "&since=1");
        live.bowlMany(id, 2);
        for (int expected = 2; expected <= 6; expected++) {
            JsonNode ball = next(fan);
            assertEquals("ball", ball.get("type").asText());
            assertEquals(expected, ball.get("seq").asInt());
        }
    }

    @Test
    void fiftyFansEachGetANewBallWithinOneSecond() throws Exception {
        List<Listener> fans = new ArrayList<>();
        for (int i = 0; i < 50; i++) fans.add(connect("matchId=" + id + "&since=0"));
        waitForFans(50);
        int seq = live.bowl(id).orElseThrow().seq(); // the save itself is not part of the 1 second
        long start = System.nanoTime();
        for (Listener fan : fans) {
            String message = fan.messages.poll(1, TimeUnit.SECONDS);
            assertNotNull(message, "a fan did not get the ball within 1 second");
            assertEquals(seq, json.readTree(message).get("seq").asInt());
        }
        assertTrue(System.nanoTime() - start < 1_000_000_000L);
    }

    @Test
    void liveBallsCarryTheNewScore() throws Exception {
        Listener fan = connect("matchId=" + id + "&since=0");
        waitForFans(1);
        live.bowl(id);
        assertEquals(1, next(fan).get("score").get("lastSeq").asInt());
    }

    @Test
    void unknownMatchOrBadSinceIsRefused() throws Exception {
        Listener noMatch = connect("matchId=no-such-match");
        assertEquals(CloseStatus.POLICY_VIOLATION.getCode(), noMatch.closed.get(5, TimeUnit.SECONDS).getCode());
        Listener badSince = connect("matchId=" + id + "&since=abc");
        assertEquals(CloseStatus.BAD_DATA.getCode(), badSince.closed.get(5, TimeUnit.SECONDS).getCode());
    }
}
