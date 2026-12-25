package com.krikbuzz.ai;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.krikbuzz.match.LiveMatchService;
import org.hamcrest.Matchers;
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
class AskTest {
    @Autowired MockMvc mvc;
    @Autowired JdbcTemplate db;
    @Autowired LiveMatchService live;

    private final String id = "ask-" + System.nanoTime();

    private ResultActions ask(String question, String from) throws Exception {
        return mvc.perform(post("/api/matches/" + id + "/ask").contentType(MediaType.APPLICATION_JSON)
                .header("X-Forwarded-For", from).content("{\"question\":\"" + question + "\"}"));
    }

    @BeforeEach
    void createMatch() {
        db.update("INSERT INTO matches (id, team_a, team_b, overs) VALUES (?, 'Reds', 'Blues', 2)", id);
        live.bowlMany(id, 12);
    }

    @AfterEach
    void cleanUp() {
        db.update("DELETE FROM balls WHERE match_id = ?", id);
        db.update("DELETE FROM matches WHERE id = ?", id);
    }

    @Test
    void answersFromStoredData() throws Exception {
        ask("Who is the top scorer?", "10.0.0.1").andExpect(status().isOk())
                .andExpect(jsonPath("$.answer").value(Matchers.containsString("Reds Player")));
    }

    @Test
    void refusesWhatTheDataCannotAnswer() throws Exception {
        ask("Who will win the next World Cup?", "10.0.0.2").andExpect(status().isOk())
                .andExpect(jsonPath("$.answer").value(AskService.CANNOT_ANSWER));
    }

    @Test
    void badQuestionsAndFloodsAreRefused() throws Exception {
        ask("  ", "10.0.0.3").andExpect(status().isBadRequest());
        for (int i = 0; i < 5; i++) ask("what's the score", "10.0.0.4").andExpect(status().isOk());
        ask("what's the score", "10.0.0.4").andExpect(status().isTooManyRequests());
        mvc.perform(post("/api/matches/no-such-match/ask").contentType(MediaType.APPLICATION_JSON)
                .content("{\"question\":\"score?\"}")).andExpect(status().isNotFound());
    }
}
