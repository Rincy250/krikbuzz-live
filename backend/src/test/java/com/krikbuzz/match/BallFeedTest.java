package com.krikbuzz.match;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;

/** Uses its own match in the real database, and deletes it afterwards. */
@SpringBootTest(properties = {"app.simulator-enabled=false", "app.llm-api-key=", "spring.datasource.hikari.maximum-pool-size=2"})
@AutoConfigureMockMvc
class BallFeedTest {
    @Autowired MockMvc mvc;
    @Autowired JdbcTemplate db;
    @Autowired LiveMatchService live;
    @Autowired MatchRepository matches;
    @Autowired BallRepository balls;

    private final String id = "test-" + System.nanoTime();

    @BeforeEach
    void createMatch() {
        db.update("INSERT INTO matches (id, team_a, team_b, overs) VALUES (?, 'Reds', 'Blues', 1)", id);
    }

    @AfterEach
    void removeMatch() {
        db.update("DELETE FROM balls WHERE match_id = ?", id);
        db.update("DELETE FROM matches WHERE id = ?", id);
    }

    @Test
    void sinceReturnsEveryLaterBallInOrder() throws Exception {
        live.bowlMany(id, 5);
        mvc.perform(get("/api/matches/" + id + "/balls?since=2")).andExpect(status().isOk())
                .andExpect(jsonPath("$.balls.length()").value(3))
                .andExpect(jsonPath("$.balls[0].seq").value(3))
                .andExpect(jsonPath("$.balls[2].seq").value(5))
                .andExpect(jsonPath("$.balls[0].type").value("ball"));
    }

    @Test
    void scoreSurvivesARestart() {
        live.bowlMany(id, 8);
        LiveMatchService afterRestart = new LiveMatchService(matches, balls);
        assertEquals(live.detail(id), afterRestart.detail(id));
    }

    @Test
    void twoServersNeverSaveTheSameSeq() {
        LiveMatchService otherServer = new LiveMatchService(matches, balls);
        live.bowl(id);
        otherServer.bowl(id);                    // knows about ball 1, saves ball 2
        assertTrue(live.bowl(id).isEmpty());     // tries ball 2 as well, and is refused
        assertEquals(3, live.bowl(id).get().seq()); // has reloaded, so it saves ball 3
    }

    @Test
    void badRequestsGetClearErrors() throws Exception {
        mvc.perform(get("/api/matches/no-such-match/balls")).andExpect(status().isNotFound());
        mvc.perform(get("/api/matches/" + id + "/balls?since=abc")).andExpect(status().isBadRequest());
    }
}
