package com.krikbuzz.chat;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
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

/** The AI is switched off in all tests, so results never depend on a network call. */
@SpringBootTest(properties = {"app.simulator-enabled=false", "app.llm-api-key=", "spring.datasource.hikari.maximum-pool-size=2"})
@AutoConfigureMockMvc
class ChatTest {
    @Autowired MockMvc mvc;
    @Autowired JdbcTemplate db;

    private final String id = "chat-" + System.nanoTime();
    private final String email = "chat" + System.nanoTime() + "@test.krikbuzz";
    private String token;

    private ResultActions say(String text, String withToken) throws Exception {
        var request = post("/api/matches/" + id + "/chat").contentType(MediaType.APPLICATION_JSON)
                .content("{\"text\":\"" + text + "\"}");
        if (withToken != null) request.header("Authorization", "Bearer " + withToken);
        return mvc.perform(request);
    }

    @BeforeEach
    void setUp() throws Exception {
        db.update("INSERT INTO matches (id, team_a, team_b, overs) VALUES (?, 'Reds', 'Blues', 1)", id);
        String body = mvc.perform(post("/api/auth/signup").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"" + email + "\",\"password\":\"secret123\",\"name\":\"Chatty\"}"))
                .andReturn().getResponse().getContentAsString();
        token = JsonPath.read(body, "$.token");
    }

    @AfterEach
    void cleanUp() {
        db.update("DELETE FROM chat_messages WHERE match_id = ?", id);
        db.update("DELETE FROM matches WHERE id = ?", id);
        db.update("DELETE FROM users WHERE email = ?", email);
    }

    @Test
    void fansCanChatAndEveryoneCanRead() throws Exception {
        say("What a six!", null).andExpect(status().isUnauthorized());
        say("What a six!", token).andExpect(status().isCreated()).andExpect(jsonPath("$.name").value("Chatty"));
        mvc.perform(get("/api/matches/" + id + "/chat")).andExpect(status().isOk())
                .andExpect(jsonPath("$.messages[0].text").value("What a six!"));
    }

    @Test
    void abuseIsBlockedWith422AndNotSaved() throws Exception {
        say("you are an idiot", token).andExpect(status().isUnprocessableEntity());
        mvc.perform(get("/api/matches/" + id + "/chat")).andExpect(jsonPath("$.messages.length()").value(0));
    }

    @Test
    void sixthMessageInTenSecondsGets429() throws Exception {
        for (int i = 1; i <= 5; i++) say("message " + i, token).andExpect(status().isCreated());
        say("message 6", token).andExpect(status().isTooManyRequests());
    }

    @Test
    void emptyOrHugeMessagesAreRejected() throws Exception {
        say("   ", token).andExpect(status().isBadRequest());
        say("x".repeat(281), token).andExpect(status().isBadRequest());
    }
}
