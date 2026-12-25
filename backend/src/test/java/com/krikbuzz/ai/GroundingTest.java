package com.krikbuzz.ai;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class GroundingTest {
    private final String facts = "{\"name\":\"Arjun\",\"runs\":34,\"balls\":20,\"runRate\":9.0}";

    @Test
    void numbersFromTheDataAreAllowed() {
        assertTrue(Grounding.onlyKnownNumbers("Arjun has 34 off 20 balls.", facts));
        assertTrue(Grounding.onlyKnownNumbers("The run rate is 9.", facts)); // 9.0 written as 9
        assertTrue(Grounding.onlyKnownNumbers("Arjun is on fire.", facts));
    }

    @Test
    void anInventedNumberIsCaught() {
        assertFalse(Grounding.onlyKnownNumbers("Arjun has 35 off 20 balls.", facts));
        assertFalse(Grounding.onlyKnownNumbers("He hit it at 140 km/h.", facts));
    }
}
