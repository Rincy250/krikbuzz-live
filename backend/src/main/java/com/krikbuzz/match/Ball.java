package com.krikbuzz.match;

import com.fasterxml.jackson.annotation.JsonProperty;

/** One delivery, exactly as it is stored and sent to fans. Never changes after it is bowled. */
public record Ball(
        int seq,            // 1, 2, 3... never resets, even when the match loops
        int gameNo,         // which loop of the demo match
        int innings,        // 1 or 2
        int over,           // 1 = first over
        int ballInOver,     // legal balls bowled in this over, including this one
        String battingTeam,
        String batter,
        String bowler,
        int runsBat,        // runs credited to the batter
        int extras,         // runs not credited to the batter
        String extraType,   // wide, noball, bye, legbye or null
        boolean legal,      // false for wides and no-balls
        String wicketType,  // bowled, caught, lbw or null
        String playerOut,
        String commentary) {

    /** The contract wants "type": "ball" in every message. */
    @JsonProperty("type")
    public String type() {
        return "ball";
    }

    /** Everything the team gets from this ball. */
    @JsonProperty("runs")
    public int runs() {
        return runsBat + extras;
    }
}
