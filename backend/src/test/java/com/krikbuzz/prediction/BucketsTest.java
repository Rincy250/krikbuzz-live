package com.krikbuzz.prediction;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.Test;

class BucketsTest {
    @Test
    void runsFallIntoTheRightBucket() {
        assertEquals("0-5", Buckets.of(0));
        assertEquals("0-5", Buckets.of(5));
        assertEquals("6-10", Buckets.of(6));
        assertEquals("6-10", Buckets.of(10));
        assertEquals("11+", Buckets.of(11));
        assertEquals("11+", Buckets.of(36));
    }

    @Test
    void rightBucketGets10AndTheNextOneGets3() {
        assertEquals(10, Buckets.points("6-10", 8));
        assertEquals(3, Buckets.points("0-5", 8));
        assertEquals(3, Buckets.points("11+", 8));
        assertEquals(0, Buckets.points("11+", 2));
        assertEquals(0, Buckets.points("0-5", 14));
    }
}
