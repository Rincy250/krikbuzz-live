package com.krikbuzz.match;

import java.util.List;

/** The JSON shapes for the scoreboard and the full scorecard. */
public class Scorecard {

    /** The headline score that is always on screen. */
    public record Score(int gameNo, int innings, String battingTeam, String bowlingTeam,
                        int runs, int wickets, String overs, double runRate, Integer target,
                        String striker, String nonStriker, String bowler, String result, int lastSeq) {}

    public record BatterLine(String name, int runs, int balls, int fours, int sixes,
                             double strikeRate, String howOut) {}

    public record BowlerLine(String name, String overs, int runs, int wickets, double economy) {}

    public record InningsCard(int innings, String battingTeam, int runs, int wickets, String overs,
                              double runRate, int extras, List<BatterLine> batting, List<BowlerLine> bowling) {}

    /** One over of one game, e.g. game 3, innings 1, over 4. */
    public record Over(int gameNo, int innings, int over) {}

    /** openOver is the first over fans can still predict. */
    public record MatchView(String id, String teamA, String teamB, int overs, String status, Score score,
                            Over openOver) {}

    public record MatchDetail(MatchView match, List<InningsCard> innings) {}

    private Scorecard() {}
}
