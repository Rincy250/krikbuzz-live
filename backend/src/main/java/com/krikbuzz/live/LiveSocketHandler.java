package com.krikbuzz.live;

import com.krikbuzz.common.ApiException;
import java.net.URI;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.util.MultiValueMap;
import org.springframework.web.socket.CloseStatus;
import org.springframework.web.socket.PingMessage;
import org.springframework.web.socket.TextMessage;
import org.springframework.web.socket.WebSocketSession;
import org.springframework.web.socket.handler.ConcurrentWebSocketSessionDecorator;
import org.springframework.web.socket.handler.TextWebSocketHandler;
import org.springframework.web.util.UriComponentsBuilder;

/** Handles /ws?matchId=demo&since=42 and passes each fan to MatchHub. */
@Component
public class LiveSocketHandler extends TextWebSocketHandler {
    private static final String CONNECTION = "connection";
    private static final String MATCH = "matchId";
    private final MatchHub hub;

    public LiveSocketHandler(MatchHub hub) {
        this.hub = hub;
    }

    @Override
    public void afterConnectionEstablished(WebSocketSession session) throws Exception {
        URI uri = session.getUri();
        MultiValueMap<String, String> query = UriComponentsBuilder.fromUri(uri).build().getQueryParams();
        String matchId = query.getFirst("matchId");
        Integer since;
        try {
            String raw = query.getFirst("since");
            since = raw == null || raw.isBlank() ? null : Integer.valueOf(raw);
        } catch (NumberFormatException e) {
            session.close(CloseStatus.BAD_DATA.withReason("since must be a number"));
            return;
        }
        if (matchId == null || matchId.isBlank()) {
            session.close(CloseStatus.BAD_DATA.withReason("matchId is required"));
            return;
        }

        // Lets the broadcaster and the ping timer send safely at the same time.
        // A fan who falls 10 s or 1 MB behind is disconnected instead of slowing everyone.
        WebSocketSession safe = new ConcurrentWebSocketSessionDecorator(session, 10_000, 1024 * 1024);
        MatchHub.Fan fan = new MatchHub.Fan() {
            public void send(String json) throws Exception { safe.sendMessage(new TextMessage(json)); }
            public void ping() throws Exception { safe.sendMessage(new PingMessage()); }
            public void close() {
                try { safe.close(); } catch (Exception ignored) { /* already closed */ }
            }
        };
        try {
            session.getAttributes().put(MATCH, matchId);
            session.getAttributes().put(CONNECTION, hub.join(matchId, since, fan));
        } catch (ApiException e) {
            session.close(CloseStatus.POLICY_VIOLATION.withReason(e.getMessage()));
        }
    }

    @Override
    public void afterConnectionClosed(WebSocketSession session, CloseStatus status) {
        Object connection = session.getAttributes().get(CONNECTION);
        if (connection instanceof FanConnection c) {
            hub.leave((String) session.getAttributes().get(MATCH), c);
        }
    }

    @Override
    protected void handleTextMessage(WebSocketSession session, TextMessage message) {
        // Fans only listen. Anything they send just counts as activity.
    }

    @Scheduled(fixedRate = 25_000)
    public void keepAlive() {
        hub.pingAll();
    }
}
