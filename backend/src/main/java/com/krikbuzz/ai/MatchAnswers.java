package com.krikbuzz.ai;

import com.krikbuzz.match.Scorecard.BatterLine;
import com.krikbuzz.match.Scorecard.BowlerLine;
import com.krikbuzz.match.Scorecard.InningsCard;
import com.krikbuzz.match.Scorecard.MatchDetail;
import com.krikbuzz.match.Scorecard.Score;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;

/**
 * Answers the common questions straight from the scorecard, with no AI at all:
 * exact, instant, and free. Anything else goes to the AI.
 */
public final class MatchAnswers {
    private MatchAnswers() {}

    public static Optional<String> answer(MatchDetail detail, String question) {
        String q = question.toLowerCase();
        List<InningsCard> cards = detail.innings();
        Score s = detail.match().score();
        List<BatterLine> batters = cards.stream().flatMap(c -> c.batting().stream()).toList();
        List<BowlerLine> bowlers = cards.stream().flatMap(c -> c.bowling().stream()).toList();

        if (has(q, "top scorer", "highest scorer", "most runs", "top score", "highest score")) {
            return batters.stream().max(Comparator.comparingInt(BatterLine::runs)).map(b ->
                    b.runs() == 0 ? "Nobody has scored yet in this game."
                            : b.name() + " is the top scorer with " + b.runs() + " off " + b.balls()
                                + (b.balls() == 1 ? " ball." : " balls."));
        }
        if (has(q, "wicket") && has(q, "most", "best", "top", "highest", "leading")) {
            return bowlers.stream().max(Comparator.comparingInt(BowlerLine::wickets)
                            .thenComparing(Comparator.comparingInt(BowlerLine::runs).reversed()))
                    .map(b -> b.wickets() == 0 ? "No wickets have fallen yet in this game."
                            : b.name() + " has the most wickets: " + b.wickets() + " for " + b.runs()
                            + " in " + b.overs() + " overs.");
        }
        if (has(q, "best bowler", "best bowling")) {
            return answer(detail, "most wickets");
        }
        if (has(q, "six")) {
            return batters.stream().max(Comparator.comparingInt(BatterLine::sixes)).map(b ->
                    b.sixes() == 0 ? "No sixes yet in this game." : b.name() + " has hit the most sixes: " + b.sixes() + ".");
        }
        if (has(q, "four", "boundar")) {
            return batters.stream().max(Comparator.comparingInt(BatterLine::fours)).map(b ->
                    b.fours() == 0 ? "No fours yet in this game." : b.name() + " has hit the most fours: " + b.fours() + ".");
        }
        if (has(q, "who won", "winner", "result", "who is winning")) {
            return Optional.of(s.result() != null ? s.result() + "." : "The game is still going: "
                    + s.battingTeam() + " are " + s.runs() + "/" + s.wickets() + " after " + s.overs() + " overs.");
        }
        if (has(q, "target", "need", "chase", "required")) {
            if (s.target() == null) return Optional.of(s.battingTeam() + " are batting first, so there is no target yet.");
            int ballsLeft = detail.match().overs() * 6 - legalBalls(s.overs());
            int runsNeeded = Math.max(0, s.target() - s.runs());
            return Optional.of(s.battingTeam() + " need " + runsNeeded + " runs from " + ballsLeft
                    + " balls to reach the target of " + s.target() + ".");
        }
        if (has(q, "run rate")) {
            return Optional.of("The current run rate is " + s.runRate() + ".");
        }
        if (has(q, "batting", "on strike", "at the crease", "batter", "batsman")) {
            return Optional.of(s.striker() + " and " + s.nonStriker() + " are batting for " + s.battingTeam() + ".");
        }
        if (has(q, "bowling", "bowler")) {
            return Optional.of(s.bowler() + " is bowling for " + s.bowlingTeam() + ".");
        }
        if (has(q, "score")) {
            return Optional.of(s.battingTeam() + " are " + s.runs() + "/" + s.wickets() + " after " + s.overs() + " overs.");
        }
        return Optional.empty();
    }

    private static int legalBalls(String overs) {
        String[] parts = overs.split("\\.");
        return Integer.parseInt(parts[0]) * 6 + Integer.parseInt(parts[1]);
    }

    private static boolean has(String text, String... words) {
        for (String w : words) if (text.contains(w)) return true;
        return false;
    }
}
