package com.krikbuzz.ai;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.krikbuzz.match.Ball;
import com.krikbuzz.match.BallSimulator;
import com.krikbuzz.match.MatchState;
import com.krikbuzz.match.Scorecard.BatterLine;
import com.krikbuzz.match.Scorecard.MatchDetail;
import com.krikbuzz.match.Scorecard.MatchView;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Random;
import org.junit.jupiter.api.Test;

/** No database and no real AI: a played-out match in memory and a pretend AI. */
class AiFeaturesTest {
    private static LlmClient fakeAi(String reply) {
        return new LlmClient("http://unused", "key", "model", 100) {
            @Override
            public Optional<String> complete(String system, String user, int maxTokens, Duration timeout) {
                return Optional.ofNullable(reply);
            }
        };
    }

    private final List<Ball> played = new ArrayList<>();

    private MatchDetail matchAfter(int balls) {
        MatchState state = new MatchState("Reds", "Blues", 5, List.of());
        BallSimulator simulator = new BallSimulator(new Random(11));
        for (int i = 0; i < balls; i++) {
            Ball b = simulator.bowl(state);
            state.add(b);
            played.add(b);
        }
        MatchView view = new MatchView("t", "Reds", "Blues", 5, "live", state.score(), state.openOver());
        return new MatchDetail(view, state.cards());
    }

    @Test
    void topScorerComesStraightFromTheScorecard() {
        MatchDetail detail = matchAfter(25);
        BatterLine top = detail.innings().stream().flatMap(c -> c.batting().stream())
                .max(Comparator.comparingInt(BatterLine::runs)).orElseThrow();
        String answer = MatchAnswers.answer(detail, "Who is the top scorer?").orElseThrow();
        assertTrue(answer.startsWith(top.name()), answer);
        assertTrue(answer.contains(" " + top.runs() + " "), answer);
    }

    @Test
    void scoreAndWicketsQuestionsAreAnsweredWithoutAi() {
        MatchDetail detail = matchAfter(25);
        assertTrue(MatchAnswers.answer(detail, "what's the score").isPresent());
        assertTrue(MatchAnswers.answer(detail, "who has the most wickets?").isPresent());
        assertTrue(MatchAnswers.answer(detail, "who will win the world cup in 2030").isEmpty());
    }

    @Test
    void commentaryLinesUseOnlyTheBallsData() {
        matchAfter(40);
        for (Ball b : played) {
            String line = Commentary.plain(b);
            assertFalse(line.isBlank());
            assertTrue(Grounding.onlyKnownNumbers(line, new ObjectMapper().valueToTree(Commentary.facts(b)).toString()),
                    line);
        }
    }

    @Test
    void anAiCommentaryLineWithAnInventedNumberIsReplaced() throws Exception {
        matchAfter(2);
        Ball b = played.get(1);
        String goodLine = "Lovely stuff from " + b.batter() + ".";
        String reply = "[{\"seq\": " + b.seq() + ", \"line\": \"" + goodLine + "\"},"
                + " {\"seq\": " + played.get(0).seq() + ", \"line\": \"Bowled at 151 km/h!\"}]";
        CommentaryWorker worker = new CommentaryWorker(null, fakeAi(reply), null, new ObjectMapper());
        Map<Integer, String> lines = worker.askAi(played);
        assertEquals(goodLine, lines.get(b.seq()));
        assertFalse(lines.containsKey(played.get(0).seq())); // falls back to the plain line
    }

    @Test
    void cricketOverNumbersLookRight() {
        matchAfter(1);
        Ball first = played.get(0);
        assertEquals("0." + (first.legal() ? 1 : 1), Commentary.overText(first)); // first ball is 0.1, wide or not
    }
}
