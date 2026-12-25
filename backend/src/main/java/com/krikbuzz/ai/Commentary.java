package com.krikbuzz.ai;

import com.krikbuzz.match.Ball;
import java.util.LinkedHashMap;
import java.util.Map;

/** Ball facts in cricket form, and a plain line written from them when the AI can't. */
public final class Commentary {
    private Commentary() {}

    /** "3.4" means the 4th ball of the 4th over, the way cricket writes it. */
    public static String overText(Ball b) {
        int ball = b.legal() ? b.ballInOver() : b.ballInOver() + 1;
        return (b.over() - 1) + "." + ball;
    }

    /** Exactly what the AI is allowed to know about one ball. */
    public static Map<String, Object> facts(Ball b) {
        Map<String, Object> f = new LinkedHashMap<>();
        f.put("seq", b.seq());
        f.put("over", overText(b));
        f.put("bowler", b.bowler());
        f.put("batter", b.batter());
        f.put("runsOffBat", b.runsBat());
        if (b.extraType() != null) f.put("extra", b.extraType() + " +" + b.extras());
        if (b.wicketType() != null) f.put("wicket", b.wicketType() + ", " + b.playerOut() + " out");
        return f;
    }

    /** Used when the AI is off, over its free limit, or wrote something we can't check. */
    public static String plain(Ball b) {
        String bowler = surname(b.bowler());
        String batter = surname(b.batter());
        if (b.wicketType() != null) {
            return "OUT! " + b.playerOut() + " is " + b.wicketType() + ", and " + bowler + " strikes.";
        }
        if ("wide".equals(b.extraType())) return "Wide from " + bowler + ", one extra.";
        if ("noball".equals(b.extraType())) {
            return "No-ball from " + bowler + (b.runsBat() > 0 ? ", and " + batter + " adds " + runs(b.runsBat()) + "." : ".");
        }
        if ("bye".equals(b.extraType()) || "legbye".equals(b.extraType())) {
            return ("bye".equals(b.extraType()) ? "Bye" : "Leg bye") + ", they scamper " + runs(b.extras()) + ".";
        }
        return switch (b.runsBat()) {
            case 0 -> "Dot ball. " + bowler + " keeps " + batter + " quiet.";
            case 4 -> "FOUR! " + batter + " finds the boundary off " + bowler + ".";
            case 6 -> "SIX! " + batter + " clears the rope off " + bowler + ".";
            default -> batter + " works " + bowler + " away for " + runs(b.runsBat()) + ".";
        };
    }

    private static String runs(int n) {
        return n == 1 ? "a single" : n + " runs";
    }

    private static String surname(String name) {
        String[] parts = name.trim().split(" ");
        String last = parts[parts.length - 1];
        return last.matches("\\d+") ? name : last; // "Blues Player 11" stays whole
    }
}
