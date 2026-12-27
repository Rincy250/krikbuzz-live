package com.krikbuzz.ai;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.krikbuzz.live.MatchHub;
import com.krikbuzz.match.Ball;
import com.krikbuzz.match.BallRepository;
import com.krikbuzz.match.LiveMatchService;
import java.time.Duration;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * Writes one line of commentary for every ball, on its own timer, so the live feed
 * never waits for the AI. New balls are sent to the AI in one batch per run to stay
 * inside the free plan's limits. A line that mentions a number not in the ball's data
 * is thrown away, and a plain line from the data is used instead.
 */
@Component
@ConditionalOnProperty(name = "app.simulator-enabled", havingValue = "true")
public class CommentaryWorker {
    private static final Logger log = LoggerFactory.getLogger(CommentaryWorker.class);
    private static final int AI_BATCH = 30;

    private static final String SYSTEM = """
            You are a lively cricket commentator. For each ball in the JSON array, write one short line
            (at most 15 words) using ONLY the facts given: names, runs, extras, wickets. Never invent
            shots, fielders, scores, speeds or any number that is not in the facts.
            Reply with only a JSON array like [{"seq": 12, "line": "..."}], one item per ball.""";

    private final LiveMatchService live;
    private final LlmClient llm;
    private final MatchHub hub;
    private final ObjectMapper json;

    @org.springframework.beans.factory.annotation.Value("${app.commentary-ai-every-ms:120000}")
    long aiEveryMs;
    private long lastAiCall;

    public CommentaryWorker(LiveMatchService live, LlmClient llm, MatchHub hub, ObjectMapper json) {
        this.live = live;
        this.llm = llm;
        this.hub = hub;
        this.json = json;
    }

    @Scheduled(initialDelay = 5000, fixedDelayString = "${app.commentary-every-ms}")
    public void run() {
        try {
            String matchId = "demo";
            BallRepository balls = live.balls();
            int last = live.lastSeq(matchId);
            // 1. The newest balls first: one AI call writes all their lines.
            List<Ball> fresh = balls.withoutCommentary(matchId, last - AI_BATCH, last, AI_BATCH);
            if (!fresh.isEmpty()) {
                long now = System.currentTimeMillis();
                Map<Integer, String> aiLines = Map.of();
                if (now - lastAiCall >= aiEveryMs) {
                    lastAiCall = now;
                    aiLines = askAi(fresh);
                }
                for (Ball b : fresh) {
                    String line = aiLines.get(b.seq());
                    if (line != null) save(balls, matchId, b, line, "ai");
                    else save(balls, matchId, b, Commentary.plain(b), "plain");
                }
            }
            // 2. Then a few older balls the AI never got to (for example after a restart)
            //    get a plain line, newest first.
            for (Ball b : balls.olderWithoutCommentary(matchId, last - AI_BATCH, 100)) {
                save(balls, matchId, b, Commentary.plain(b), "plain");
            }
        } catch (RuntimeException e) {
            log.warn("Commentary run failed, will retry: {}", e.getMessage());
        }
    }

    Map<Integer, String> askAi(List<Ball> fresh) {
        Map<Integer, String> lines = new HashMap<>();
        try {
            List<Map<String, Object>> facts = fresh.stream().map(Commentary::facts).toList();
            String reply = llm.complete(SYSTEM, json.writeValueAsString(facts), 900, Duration.ofSeconds(10)).orElse(null);
            if (reply == null) return lines;
            String array = reply.substring(Math.max(0, reply.indexOf('[')), reply.lastIndexOf(']') + 1);
            Map<Integer, Ball> bySeq = new HashMap<>();
            fresh.forEach(b -> bySeq.put(b.seq(), b));
            for (JsonNode item : json.readTree(array)) {
                Ball b = bySeq.get(item.path("seq").asInt());
                String line = item.path("line").asText("").replaceAll("\\s+", " ").trim();
                if (b == null || line.isEmpty() || line.length() > 160) continue;
                String ballFacts = json.writeValueAsString(Commentary.facts(b));
                // Ignore the seq and over numbers the AI might repeat, check everything else.
                if (Grounding.onlyKnownNumbers(line, ballFacts)) lines.put(b.seq(), line);
            }
        } catch (Exception e) {
            log.warn("AI commentary unusable, using plain lines: {}", e.getMessage());
        }
        return lines;
    }

    private void save(BallRepository balls, String matchId, Ball b, String line, String source) {
        if (!balls.setCommentary(matchId, b.seq(), line)) return;
        try {
            hub.broadcastInfo(matchId, json.writeValueAsString(
                    Map.of("type", "commentary", "seq", b.seq(), "text", line, "source", source)));
        } catch (Exception ignored) {
            // Saved; it reaches fans with the ball on replay.
        }
    }
}
