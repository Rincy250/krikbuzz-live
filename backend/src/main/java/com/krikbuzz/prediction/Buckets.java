package com.krikbuzz.prediction;

import java.util.List;

/** The three run buckets and how a prediction is scored. */
public final class Buckets {
    public static final List<String> ALL = List.of("0-5", "6-10", "11+");

    private Buckets() {}

    public static String of(int runsInOver) {
        if (runsInOver <= 5) return "0-5";
        if (runsInOver <= 10) return "6-10";
        return "11+";
    }

    /** 10 for the right bucket, 3 for the bucket next to it, 0 otherwise. */
    public static int points(String predicted, int runsInOver) {
        int distance = Math.abs(ALL.indexOf(predicted) - ALL.indexOf(of(runsInOver)));
        return distance == 0 ? 10 : distance == 1 ? 3 : 0;
    }
}
