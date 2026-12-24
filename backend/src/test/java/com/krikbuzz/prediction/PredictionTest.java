package com.krikbuzz.prediction;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
import com.krikbuzz.match.Ball;
import com.krikbuzz.match.LiveMatchService;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

@SpringBootTest(properties = {"app.simulator-enabled=false", "app.llm-api-key=", "spring.datasource.hikari.maximum-pool-size=2"})
@AutoConfigureMockMvc
class PredictionTest {
    @Autowired MockMvc mvc;
    @Autowired JdbcTemplate db;
    @Autowired LiveMatchService live;

    private final String id = "pr-" + System.nanoTime();
    private final String tag = System.nanoTime() + "@test.krikbuzz";
    private String fan1;
    private String fan2;

    private String signUp(String email) throws Exception {
        String body = mvc.perform(post("/api/auth/signup").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"" + email + "\",\"password\":\"secret123\",\"name\":\"Fan\"}"))
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        return JsonPath.read(body, "$.token");
    }

    private ResultActions predict(String token, int innings, int over, String bucket) throws Exception {
        var request = post("/api/matches/" + id + "/predictions").contentType(MediaType.APPLICATION_JSON)
                .content("{\"innings\":" + innings + ",\"over\":" + over + ",\"bucket\":\"" + bucket + "\"}");
        if (token != null) request.header("Authorization", "Bearer " + token);
        return mvc.perform(request);
    }

    @BeforeEach
    void setUp() throws Exception {
        db.update("INSERT INTO matches (id, team_a, team_b, overs) VALUES (?, 'Reds', 'Blues', 2)", id);
        fan1 = signUp("a" + tag);
        fan2 = signUp("b" + tag);
    }

    @AfterEach
    void cleanUp() {
        db.update("DELETE FROM predictions WHERE match_id = ?", id);
        db.update("DELETE FROM balls WHERE match_id = ?", id);
        db.update("DELETE FROM matches WHERE id = ?", id);
        db.update("DELETE FROM users WHERE email IN (?, ?)", "a" + tag, "b" + tag);
    }

    @Test
    void theOpenOverIsShownWithTheMatch() throws Exception {
        mvc.perform(get("/api/matches/" + id)).andExpect(status().isOk())
                .andExpect(jsonPath("$.match.openOver.innings").value(1))
                .andExpect(jsonPath("$.match.openOver.over").value(1));
    }

    @Test
    void onePredictionPerFanPerOverAndOnlyForLoggedInFans() throws Exception {
        predict(null, 1, 1, "0-5").andExpect(status().isUnauthorized());
        predict(fan1, 1, 1, "0-5").andExpect(status().isCreated()).andExpect(jsonPath("$.points").isEmpty());
        predict(fan1, 1, 1, "6-10").andExpect(status().isConflict());
        predict(fan1, 1, 1, "7-9").andExpect(status().isBadRequest());
        predict(fan1, 1, 3, "0-5").andExpect(status().isBadRequest()); // only 2 overs
    }

    @Test
    void anOverLocksWhenItsFirstBallIsBowled() throws Exception {
        live.bowl(id);
        predict(fan2, 1, 1, "0-5").andExpect(status().isLocked());
        predict(fan2, 1, 2, "0-5").andExpect(status().isCreated());
    }

    @Test
    void theOverIsScoredWhenItEndsAndTheLeaderboardUpdates() throws Exception {
        predict(fan1, 1, 1, "0-5").andExpect(status().isCreated());
        predict(fan2, 1, 1, "11+").andExpect(status().isCreated());

        int runs = 0;
        Ball ball;
        do {
            ball = live.bowl(id).orElseThrow();
            runs += ball.runs();
        } while (!(ball.legal() && ball.ballInOver() == 6) && !overEndedEarly());

        int expected1 = Buckets.points("0-5", runs);
        int expected2 = Buckets.points("11+", runs);
        mvc.perform(get("/api/matches/" + id + "/predictions").header("Authorization", "Bearer " + fan1))
                .andExpect(jsonPath("$.predictions[0].points").value(expected1));
        String board = mvc.perform(get("/api/matches/" + id + "/leaderboard")).andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        assertEquals(2, (int) JsonPath.read(board, "$.leaderboard.length()"));
        assertEquals(Math.max(expected1, expected2), (int) JsonPath.read(board, "$.leaderboard[0].points"));
    }

    /** All out inside the first over would also end it. Practically never happens. */
    private boolean overEndedEarly() {
        return live.openOver(id).innings() == 2;
    }
}
