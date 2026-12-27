package com.krikbuzz.ai;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/**
 * Talks to any OpenAI-style chat API: Gemini, Groq and OpenRouter all offer one,
 * so switching provider is just a change of LLM_BASE_URL, LLM_API_KEY and LLM_MODEL.
 * It never throws: if the AI is off, over budget, slow or broken, it returns empty
 * and the caller falls back to something safe.
 */
@Component
public class LlmClient {
    private static final Logger log = LoggerFactory.getLogger(LlmClient.class);

    private final HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(3)).build();
    private final ObjectMapper json = new ObjectMapper();
    private final String baseUrl;
    private final String apiKey;
    private final String model;
    private final int maxPerMinute;
    private final Deque<Long> recentCalls = new ArrayDeque<>();
    /** After a 429 (quota used up) every AI call is skipped until this time. */
    private volatile long pausedUntil;

    public LlmClient(@Value("${app.llm-base-url}") String baseUrl,
                     @Value("${app.llm-api-key}") String apiKey,
                     @Value("${app.llm-model}") String model,
                     @Value("${app.llm-max-per-minute}") int maxPerMinute) {
        this.baseUrl = baseUrl.replaceAll("/+$", "");
        this.apiKey = apiKey.trim();
        this.model = model;
        this.maxPerMinute = maxPerMinute;
    }

    public boolean enabled() {
        return !apiKey.isEmpty();
    }

    /** Asks the model. Empty if the AI is off, over budget, too slow or returned an error. */
    public Optional<String> complete(String system, String user, int maxTokens, Duration timeout) {
        if (!enabled() || System.currentTimeMillis() < pausedUntil || !takeBudget()) return Optional.empty();
        try {
            String body = json.writeValueAsString(Map.of(
                    "model", model,
                    "temperature", 0,
                    "max_tokens", maxTokens,
                    "messages", List.of(
                            Map.of("role", "system", "content", system),
                            Map.of("role", "user", "content", user))));
            HttpRequest request = HttpRequest.newBuilder(URI.create(baseUrl + "/chat/completions"))
                    .timeout(timeout)
                    .header("Authorization", "Bearer " + apiKey)
                    .header("Content-Type", "application/json")
                    .POST(HttpRequest.BodyPublishers.ofString(body))
                    .build();
            HttpResponse<String> response = http.send(request, HttpResponse.BodyHandlers.ofString());
            if (response.statusCode() == 429) {
                pausedUntil = System.currentTimeMillis() + 10 * 60_000;
                log.warn("AI quota used up (429). Pausing AI calls for 10 minutes; plain answers meanwhile.");
                return Optional.empty();
            }
            if (response.statusCode() != 200) {
                log.warn("AI returned {}: {}", response.statusCode(), shorten(response.body()));
                return Optional.empty();
            }
            JsonNode text = json.readTree(response.body()).path("choices").path(0).path("message").path("content");
            return text.isTextual() && !text.asText().isBlank() ? Optional.of(text.asText().trim()) : Optional.empty();
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return Optional.empty();
        } catch (Exception e) {
            log.warn("AI call failed: {}", e.toString());
            return Optional.empty();
        }
    }

    /** Free plans allow only a few calls a minute, so we never send more than maxPerMinute. */
    private synchronized boolean takeBudget() {
        long now = System.currentTimeMillis();
        while (!recentCalls.isEmpty() && now - recentCalls.peekFirst() > 60_000) recentCalls.pollFirst();
        if (recentCalls.size() >= maxPerMinute) return false;
        recentCalls.addLast(now);
        return true;
    }

    private static String shorten(String s) {
        return s == null ? "" : s.length() > 200 ? s.substring(0, 200) : s;
    }
}
