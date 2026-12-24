package com.krikbuzz.chat;

import com.krikbuzz.auth.User;
import com.krikbuzz.chat.ChatService.ChatMessage;
import java.util.List;
import java.util.Map;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/matches/{id}/chat")
public class ChatController {
    private final ChatService chat;

    public ChatController(ChatService chat) {
        this.chat = chat;
    }

    public record ChatRequest(String text) {}

    /** Logged-in fans only. 400 bad text, 429 too fast, 422 blocked by moderation. */
    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public ChatMessage post(@PathVariable("id") String matchId, @AuthenticationPrincipal User user,
                            @RequestBody ChatRequest request) {
        return chat.post(user, matchId, request.text());
    }

    @GetMapping
    public Map<String, List<ChatMessage>> recent(@PathVariable("id") String matchId) {
        return Map.of("messages", chat.recent(matchId));
    }
}
