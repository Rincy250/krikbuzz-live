package com.krikbuzz.match;

import com.krikbuzz.match.MatchState.NextBall;
import java.util.Random;

/** Decides what happens on the next ball, using random numbers. */
public class BallSimulator {
    private static final String[] WICKETS = {"bowled", "caught", "lbw"};
    private final Random random;

    public BallSimulator(Random random) {
        this.random = random;
    }

    public Ball bowl(MatchState state) {
        NextBall next = state.nextBall();
        int roll = random.nextInt(100);
        if (roll < 28) return hit(next, 0);
        if (roll < 60) return hit(next, 1);
        if (roll < 69) return hit(next, 2);
        if (roll < 70) return hit(next, 3);
        if (roll < 82) return hit(next, 4);
        if (roll < 88) return hit(next, 6);
        if (roll < 94) return ball(next, 0, 0, null, WICKETS[random.nextInt(3)]);
        if (roll < 97) return ball(next, 0, 1, "wide", null);
        if (roll < 98) return ball(next, random.nextBoolean() ? 1 : 0, 1, "noball", null);
        if (roll < 99) return ball(next, 0, 1, "bye", null);
        return ball(next, 0, 1, "legbye", null);
    }

    private Ball hit(NextBall next, int runs) {
        return ball(next, runs, 0, null, null);
    }

    static Ball ball(NextBall next, int runsBat, int extras, String extraType, String wicketType) {
        boolean legal = !"wide".equals(extraType) && !"noball".equals(extraType);
        return new Ball(next.seq(), next.gameNo(), next.innings(), next.over(),
                next.legalBallsInOver() + (legal ? 1 : 0), next.battingTeam(), next.batter(), next.bowler(),
                runsBat, extras, extraType, legal, wicketType,
                wicketType == null ? null : next.batter(), null);
    }
}
