package com.krikbuzz.chat;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class RateLimiterTest {
    @Test
    void fivePerTenSecondsAndTheWindowSlides() {
        RateLimiter limiter = new RateLimiter(5, 10_000);
        for (int i = 0; i < 5; i++) assertTrue(limiter.allow(1, 1_000 + i));
        assertFalse(limiter.allow(1, 5_000));     // 6th inside the window
        assertTrue(limiter.allow(2, 5_000));      // other fans are not affected
        assertTrue(limiter.allow(1, 11_000));     // the first message has left the window
        assertFalse(limiter.allow(1, 11_000));    // full again: 4 old ones plus that one
    }
}
