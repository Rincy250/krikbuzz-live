package com.krikbuzz.match;

import com.krikbuzz.match.Scorecard.BatterLine;
import com.krikbuzz.match.Scorecard.BowlerLine;
import com.krikbuzz.match.Scorecard.InningsCard;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** One innings. Feed it balls in order and it keeps the score. All cricket rules live here. */
class Innings {
    final int number;
    final String battingTeam;
    final String bowlingTeam;
    final Integer target; // null in the first innings

    int runs;
    int wickets;
    int legalBalls;
    int extras;
    int deliveriesInOver; // every ball in the current over, wides and no-balls included

    private final int maxBalls;
    private final List<String> batters;
    private final List<String> fielders;
    private int striker = 0;
    private int nonStriker = 1;
    private int lastBatterIn = 1;

    private final Map<String, BatterStats> batting = new LinkedHashMap<>();
    private final Map<String, BowlerStats> bowling = new LinkedHashMap<>();

    private static class BatterStats { int runs, balls, fours, sixes; String howOut = "not out"; }
    private static class BowlerStats { int legalBalls, runs, wickets; }

    Innings(int number, String battingTeam, String bowlingTeam, int overs, Integer target) {
        this.number = number;
        this.battingTeam = battingTeam;
        this.bowlingTeam = bowlingTeam;
        this.maxBalls = overs * 6;
        this.target = target;
        this.batters = Squads.of(battingTeam);
        this.fielders = Squads.of(bowlingTeam);
        batting.put(striker(), new BatterStats());
        batting.put(nonStriker(), new BatterStats());
    }

    void add(Ball ball) {
        runs += ball.runs();
        extras += ball.extras();
        if (ball.legal()) legalBalls++;
        deliveriesInOver++;

        BatterStats batter = batting.get(striker());
        batter.runs += ball.runsBat();
        if (!"wide".equals(ball.extraType())) batter.balls++; // a wide is not a ball faced
        if (ball.runsBat() == 4) batter.fours++;
        if (ball.runsBat() == 6) batter.sixes++;

        BowlerStats bowler = bowling.computeIfAbsent(ball.bowler(), name -> new BowlerStats());
        if (ball.legal()) bowler.legalBalls++;
        boolean byes = "bye".equals(ball.extraType()) || "legbye".equals(ball.extraType());
        bowler.runs += byes ? ball.runsBat() : ball.runs(); // byes are not the bowler's fault

        if (ball.wicketType() != null) {
            wickets++;
            bowler.wickets++;
            batter.howOut = ball.wicketType() + " b " + ball.bowler();
            if (wickets < 10) { // the new batter takes strike
                striker = ++lastBatterIn;
                batting.put(striker(), new BatterStats());
            }
        }

        // The batters cross on odd runs. The one run for a wide or no-ball is not run.
        int ranBetweenWickets = byes ? ball.extras() : ball.runsBat();
        if (ranBetweenWickets % 2 == 1) swapEnds();
        if (ball.legal() && legalBalls % 6 == 0) {
            swapEnds();
            deliveriesInOver = 0;
        }
    }

    private void swapEnds() {
        int old = striker;
        striker = nonStriker;
        nonStriker = old;
    }

    boolean isFinished() {
        return wickets == 10 || legalBalls == maxBalls || (target != null && runs >= target);
    }

    String striker() { return batters.get(striker); }
    String nonStriker() { return batters.get(nonStriker); }
    int currentOver() { return legalBalls / 6 + 1; }

    /** The last five players take one over each, in turn. */
    String bowlerFor(int over) { return fielders.get(10 - (over - 1) % 5); }

    double runRate() { return perOver(runs, legalBalls); }

    static String oversText(int legalBalls) {
        return legalBalls / 6 + "." + legalBalls % 6;
    }

    private static double perOver(int runs, int legalBalls) {
        return legalBalls == 0 ? 0 : round(runs * 6.0 / legalBalls);
    }

    private static double round(double value) {
        return Math.round(value * 100) / 100.0;
    }

    InningsCard card() {
        List<BatterLine> batterLines = batting.entrySet().stream().map(e -> {
            BatterStats b = e.getValue();
            double strikeRate = b.balls == 0 ? 0 : round(b.runs * 100.0 / b.balls);
            return new BatterLine(e.getKey(), b.runs, b.balls, b.fours, b.sixes, strikeRate, b.howOut);
        }).toList();
        List<BowlerLine> bowlerLines = bowling.entrySet().stream().map(e -> {
            BowlerStats b = e.getValue();
            return new BowlerLine(e.getKey(), oversText(b.legalBalls), b.runs, b.wickets,
                    perOver(b.runs, b.legalBalls));
        }).toList();
        return new InningsCard(number, battingTeam, runs, wickets, oversText(legalBalls), runRate(),
                extras, batterLines, bowlerLines);
    }
}
