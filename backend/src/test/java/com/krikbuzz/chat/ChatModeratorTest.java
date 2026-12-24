package com.krikbuzz.chat;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.krikbuzz.ai.LlmClient;
import java.time.Duration;
import java.util.Optional;
import org.junit.jupiter.api.Test;

class ChatModeratorTest {
    /** A pretend AI that always gives the same answer. */
    private static LlmClient fakeAi(String reply) {
        return new LlmClient("http://unused", "key", "model", 100) {
            @Override
            public Optional<String> complete(String system, String user, int maxTokens, Duration timeout) {
                return Optional.ofNullable(reply);
            }
        };
    }

    @Test
    void obviousAbuseIsCaughtWithoutTheAi() {
        ChatModerator moderator = new ChatModerator(fakeAi("OK"));
        assertTrue(moderator.isAbusive("you are an idiot"));
        assertTrue(moderator.isAbusive("F u c k this team"));
        assertTrue(moderator.isAbusive("what a sh1t umpire"));
        assertTrue(moderator.isAbusive("fuuuuuck"));
        assertTrue(moderator.isAbusive("just kill yourself"));
    }

    @Test
    void normalCricketTalkIsFine() {
        ChatModerator moderator = new ChatModerator(fakeAi("OK"));
        assertFalse(moderator.isAbusive("What a shot! Six over long on"));
        assertFalse(moderator.isAbusive("Scunthorpe fans watching too"));
        assertFalse(moderator.isAbusive("that bowler is having a bad day"));
    }

    @Test
    void theAiDecidesTheSubtleCases() {
        assertTrue(new ChatModerator(fakeAi("BLOCK")).isAbusive("people from that city are dirty"));
        assertFalse(new ChatModerator(fakeAi("OK")).isAbusive("great over"));
        assertFalse(new ChatModerator(fakeAi(null)).isAbusive("great over")); // AI down
    }
}
