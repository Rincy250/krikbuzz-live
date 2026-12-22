package com.krikbuzz.match;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.krikbuzz.match.Scorecard.InningsCard;
import com.krikbuzz.match.Scorecard.Score;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import org.junit.jupiter.api.Test;

/** Checks the cricket rules. Needs no database, so it runs in a moment. */
class MatchStateTest {
    private final MatchState match = new MatchState("Hyderabad Hawks", "Mumbai Mariners", 5, List.of());

    private void bowl(int runsBat, int extras, String extraType, String wicket) {
        match.add(BallSimulator.ball(match.nextBall(), runsBat, extras, extraType, wicket));
    }

    private void hit(int runs) {
        bowl(runs, 0, null, null);
    }

    @Test
    void widesAndNoBallsAddRunsButNotBalls() {
        hit(4);
        bowl(0, 1, "wide", null);
        bowl(1, 1, "noball", null);
        Score score = match.score();
        assertEquals(7, score.runs());
        assertEquals("0.1", score.overs());
    }

    @Test
    void overEndsAfterSixLegalBalls() {
        for (int i = 0; i < 5; i++) hit(0);
        bowl(0, 1, "wide", null);
        assertEquals("0.5", match.score().overs());
        assertEquals(1, match.nextBall().over());
        hit(0);
        assertEquals("1.0", match.score().overs());
        assertEquals(2, match.nextBall().over());
    }

    @Test
    void runRateUsesLegalBalls() {
        hit(4);
        hit(6);
        hit(0);
        bowl(0, 1, "wide", null);
        assertEquals(22.0, match.score().runRate()); // 11 runs in 3 legal balls
    }

    @Test
    void strikeChangesOnOddRunsAndAtTheEndOfAnOver() {
        String first = match.score().striker();
        String second = match.score().nonStriker();
        hit(1);
        assertEquals(second, match.score().striker());
        bowl(0, 1, "wide", null); // nobody ran, so no change
        assertEquals(second, match.score().striker());
        for (int i = 0; i < 5; i++) hit(0);
        assertEquals(first, match.score().striker()); // over finished
    }

    @Test
    void byesDoNotCountAgainstTheBowlerOrForTheBatter() {
        bowl(0, 1, "bye", null);
        InningsCard card = match.cards().get(0);
        assertEquals(1, card.runs());
        assertEquals(0, card.bowling().get(0).runs());
        assertEquals(0, card.batting().get(0).runs());
        assertEquals(1, card.batting().get(0).balls());
    }

    @Test
    void tenWicketsEndTheInningsAndSetTheTarget() {
        hit(4);
        for (int i = 0; i < 10; i++) bowl(0, 0, null, "bowled");
        assertEquals(10, match.score().wickets());
        assertEquals(2, match.nextBall().innings());
        hit(2);
        assertEquals(5, match.score().target());
        assertNull(match.score().result());
        hit(4);
        assertEquals("Mumbai Mariners won by 10 wickets", match.score().result());
    }

    @Test
    void matchLoopsAndSeqKeepsGrowing() {
        for (int i = 0; i < 60; i++) hit(0);
        assertEquals("Match tied", match.score().result());
        assertEquals(61, match.nextBall().seq());
        assertEquals(2, match.nextBall().gameNo());
        hit(1);
        assertEquals(1, match.score().runs());
        assertEquals(2, match.score().gameNo());
        assertEquals(61, match.score().lastSeq());
    }

    @Test
    void replayingStoredBallsGivesTheSameScorecard() {
        BallSimulator simulator = new BallSimulator(new Random(7));
        List<Ball> game = new ArrayList<>();
        for (int i = 0; i < 20000; i++) {
            Ball ball = simulator.bowl(match);
            assertEquals(i + 1, ball.seq());
            match.add(ball);
            if (!game.isEmpty() && game.get(0).gameNo() != ball.gameNo()) game.clear();
            game.add(ball);

            // The card must always add up to the score
            for (InningsCard card : match.cards()) {
                int batterRuns = card.batting().stream().mapToInt(b -> b.runs()).sum();
                assertEquals(card.runs(), batterRuns + card.extras());
                assertTrue(card.wickets() <= 10);
            }
            if (i % 50 == 0) {
                MatchState rebuilt = new MatchState("Hyderabad Hawks", "Mumbai Mariners", 5, game);
                assertEquals(match.score(), rebuilt.score());
                assertEquals(match.cards(), rebuilt.cards());
                assertEquals(match.nextBall(), rebuilt.nextBall());
            }
        }
    }
}
