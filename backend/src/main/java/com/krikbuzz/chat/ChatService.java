package com.krikbuzz.chat;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.krikbuzz.auth.User;
import com.krikbuzz.common.ApiException;
import com.krikbuzz.live.MatchHub;
import com.krikbuzz.match.LiveMatchService;
import java.time.OffsetDateTime;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

@Service
public class ChatService {
    public record ChatMessage(int id, int userId, String name, String text, OffsetDateTime createdAt) {}

    private final JdbcTemplate db;
    private final LiveMatchService live;
    private final MatchHub hub;
    private final ChatModerator moderator;
    private final ObjectMapper json;
    private final RateLimiter limiter = new RateLimiter(5, 10_000);

    public ChatService(JdbcTemplate db, LiveMatchService live, MatchHub hub, ChatModerator moderator,
                       ObjectMapper json) {
        this.db = db;
        this.live = live;
        this.hub = hub;
        this.moderator = moderator;
        this.json = json;
    }

    /** Order: check the text, then the rate limit, then moderation, then save and send. */
    public ChatMessage post(User user, String matchId, String rawText) {
        live.find(matchId);
        String text = rawText == null ? "" : rawText.strip();
        if (text.isEmpty() || text.length() > 280) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "Message must be 1 to 280 characters");
        }
        // Blocked messages count too, so nobody can hammer the moderator.
        if (!limiter.allow(user.getId(), System.currentTimeMillis())) {
            throw new ApiException(HttpStatus.TOO_MANY_REQUESTS, "Slow down: 5 messages per 10 seconds");
        }
        if (moderator.isAbusive(text)) {
            throw new ApiException(HttpStatus.UNPROCESSABLE_ENTITY, "Message blocked by moderation");
        }
        ChatMessage saved = db.queryForObject("""
                INSERT INTO chat_messages (match_id, user_id, text) VALUES (?, ?, ?)
                RETURNING id, created_at""",
                (rs, i) -> new ChatMessage(rs.getInt("id"), user.getId(), user.getName(), text,
                        rs.getObject("created_at", OffsetDateTime.class)),
                matchId, user.getId(), text);
        try {
            Map<String, Object> message = new LinkedHashMap<>();
            message.put("type", "chat");
            message.put("message", saved);
            hub.broadcastInfo(matchId, json.writeValueAsString(message));
        } catch (Exception ignored) {
            // The message is saved; fans who missed the push see it in the chat history.
        }
        return saved;
    }

    /** The newest 50 messages, oldest first. */
    public List<ChatMessage> recent(String matchId) {
        live.find(matchId);
        return db.query("""
                SELECT * FROM (
                    SELECT c.id, c.user_id, u.name, c.text, c.created_at
                    FROM chat_messages c JOIN users u ON u.id = c.user_id
                    WHERE c.match_id = ? ORDER BY c.id DESC LIMIT 50) newest
                ORDER BY id""",
                (rs, i) -> new ChatMessage(rs.getInt("id"), rs.getInt("user_id"), rs.getString("name"),
                        rs.getString("text"), rs.getObject("created_at", OffsetDateTime.class)),
                matchId);
    }
}
