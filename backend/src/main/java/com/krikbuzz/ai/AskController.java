package com.krikbuzz.ai;

import jakarta.servlet.http.HttpServletRequest;
import java.util.Map;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

@RestController
public class AskController {
    private final AskService ask;

    public AskController(AskService ask) {
        this.ask = ask;
    }

    public record AskRequest(String question) {}

    /** Open to everyone, limited per address. On Render the real address is in X-Forwarded-For. */
    @PostMapping("/api/matches/{id}/ask")
    public Map<String, String> ask(@PathVariable("id") String matchId, @RequestBody AskRequest request,
                                   HttpServletRequest http) {
        String forwarded = http.getHeader("X-Forwarded-For");
        String address = forwarded != null ? forwarded.split(",")[0].trim() : http.getRemoteAddr();
        return Map.of("answer", ask.ask(matchId, request.question(), address));
    }
}
