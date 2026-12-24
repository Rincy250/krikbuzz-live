package com.krikbuzz.match;

import com.krikbuzz.match.Scorecard.InningsCard;
import com.krikbuzz.match.Scorecard.Score;
import java.util.ArrayList;
import java.util.List;

/**
 * The live match in memory. It is built only by adding balls in order, so after a
 * restart we replay the stored balls and get exactly the same score back.
 */
public class MatchState {

    /** Where the next ball will be bowled. */
    public record NextBall(int seq, int gameNo, int innings, int over, int legalBallsInOver,
                           boolean overStarted, String battingTeam, String batter, String bowler) {}

    private final String teamA;
    private final String teamB;
    private final int overs;
    private int gameNo;
    private int lastSeq;
    private final List<Innings> innings = new ArrayList<>(); // one or two

    public MatchState(String teamA, String teamB, int overs, List<Ball> ballsOfCurrentGame) {
        this.teamA = teamA;
        this.teamB = teamB;
        this.overs = overs;
        this.gameNo = ballsOfCurrentGame.isEmpty() ? 1 : ballsOfCurrentGame.get(0).gameNo();
        innings.add(firstInnings());
        ballsOfCurrentGame.forEach(this::add);
    }

    public synchronized void add(Ball ball) {
        Innings target = inningsForNextBall();
        if (target != current()) {
            if (target.number == 1) { // the match ended, so loop: a new game begins
                gameNo++;
                innings.clear();
            }
            innings.add(target);
        }
        target.add(ball);
        lastSeq = ball.seq();
    }

    /** Only looks ahead. Nothing changes until the ball is saved and added. */
    public synchronized NextBall nextBall() {
        Innings next = inningsForNextBall();
        boolean newGame = next != current() && next.number == 1;
        int over = next.currentOver();
        boolean overStarted = next == current() && next.deliveriesInOver > 0;
        return new NextBall(lastSeq + 1, newGame ? gameNo + 1 : gameNo, next.number, over,
                next.legalBalls % 6, overStarted, next.battingTeam, next.striker(), next.bowlerFor(over));
    }

    /**
     * The first over that fans can still predict: the next over if no ball of it
     * has been bowled yet, otherwise the one after it.
     */
    public synchronized Scorecard.Over openOver() {
        NextBall next = nextBall();
        if (!next.overStarted()) return new Scorecard.Over(next.gameNo(), next.innings(), next.over());
        if (next.over() < overs) return new Scorecard.Over(next.gameNo(), next.innings(), next.over() + 1);
        if (next.innings() == 1) return new Scorecard.Over(next.gameNo(), 2, 1);
        return new Scorecard.Over(next.gameNo() + 1, 1, 1);
    }

    public int overs() {
        return overs;
    }

    private Innings current() {
        return innings.get(innings.size() - 1);
    }

    private Innings inningsForNextBall() {
        Innings now = current();
        if (!now.isFinished()) return now;
        if (now.number == 1) return new Innings(2, teamB, teamA, overs, now.runs + 1);
        return firstInnings();
    }

    private Innings firstInnings() {
        return new Innings(1, teamA, teamB, overs, null);
    }

    public synchronized Score score() {
        Innings now = current();
        // When the innings is over there is no next over, so show who bowled the last one.
        int over = now.legalBalls > 0 && now.isFinished() ? (now.legalBalls - 1) / 6 + 1 : now.currentOver();
        return new Score(gameNo, now.number, now.battingTeam, now.bowlingTeam, now.runs, now.wickets,
                Innings.oversText(now.legalBalls), now.runRate(), now.target,
                now.striker(), now.nonStriker(), now.bowlerFor(over), result(), lastSeq);
    }

    public synchronized List<InningsCard> cards() {
        return innings.stream().map(Innings::card).toList();
    }

    private String result() {
        Innings now = current();
        if (now.number == 1 || !now.isFinished()) return null;
        if (now.runs >= now.target) return now.battingTeam + " won by " + (10 - now.wickets) + " wickets";
        int margin = now.target - 1 - now.runs;
        return margin == 0 ? "Match tied" : now.bowlingTeam + " won by " + margin + " runs";
    }
}
