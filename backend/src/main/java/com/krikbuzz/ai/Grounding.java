package com.krikbuzz.ai;

import java.util.HashSet;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** The guardrail against invented stats: every number in an AI answer must appear in the data it was given. */
public final class Grounding {
    private static final Pattern NUMBER = Pattern.compile("\\d+(?:\\.\\d+)?");

    private Grounding() {}

    public static boolean onlyKnownNumbers(String answer, String... sources) {
        Set<String> known = new HashSet<>();
        for (String source : sources) {
            Matcher m = NUMBER.matcher(source);
            while (m.find()) known.addAll(forms(m.group()));
        }
        Matcher m = NUMBER.matcher(answer);
        while (m.find()) {
            if (!known.contains(m.group())) return false;
        }
        return true;
    }

    /** "12.0" and "12" are the same number, so either spelling is accepted. */
    private static Set<String> forms(String number) {
        Set<String> forms = new HashSet<>(Set.of(number));
        if (number.contains(".")) {
            String trimmed = number.replaceAll("0+$", "").replaceAll("\\.$", "");
            forms.add(trimmed);
        }
        return forms;
    }
}
