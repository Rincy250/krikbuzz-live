package com.krikbuzz;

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

@SpringBootTest(properties = {"app.simulator-enabled=false", "app.llm-api-key=", "spring.datasource.hikari.maximum-pool-size=2"})
@AutoConfigureMockMvc
class AuthTest {
    @Autowired MockMvc mvc;
    @Autowired JdbcTemplate db;

    private final String email = "fan" + System.nanoTime() + "@test.krikbuzz";
    private String token;

    private ResultActions send(String path, String json) throws Exception {
        return mvc.perform(post(path).contentType(MediaType.APPLICATION_JSON).content(json));
    }

    private String signupJson(String withEmail) {
        // Sends role=admin on purpose: the server must ignore it
        return "{\"email\":\"" + withEmail + "\",\"password\":\"secret123\",\"name\":\"Fan\",\"role\":\"admin\"}";
    }

    @BeforeEach
    void signUpFan() throws Exception {
        String body = send("/api/auth/signup", signupJson(email))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.user.role").value("fan"))
                .andExpect(jsonPath("$.user.passwordHash").doesNotExist())
                .andReturn().getResponse().getContentAsString();
        token = JsonPath.read(body, "$.token");
    }

    @AfterEach
    void removeFan() {
        db.update("DELETE FROM users WHERE email = ?", email);
    }

    @Test
    void healthIsOk() throws Exception {
        mvc.perform(get("/api/health")).andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("ok"));
    }

    @Test
    void sameEmailCannotSignUpTwice() throws Exception {
        send("/api/auth/signup", signupJson(email.toUpperCase())).andExpect(status().isConflict());
    }

    @Test
    void badSignupIsRejected() throws Exception {
        send("/api/auth/signup", signupJson("not-an-email")).andExpect(status().isBadRequest());
        send("/api/auth/signup", "{broken").andExpect(status().isBadRequest());
    }

    @Test
    void loginChecksThePassword() throws Exception {
        send("/api/auth/login", "{\"email\":\"" + email + "\",\"password\":\"secret123\"}")
                .andExpect(status().isOk()).andExpect(jsonPath("$.token").isNotEmpty());
        send("/api/auth/login", "{\"email\":\"" + email + "\",\"password\":\"wrong\"}")
                .andExpect(status().isUnauthorized());
    }

    @Test
    void onlyAdminsCanSimulate() throws Exception {
        String path = "/api/matches/no-such-match/simulate";
        mvc.perform(post(path)).andExpect(status().isUnauthorized());
        mvc.perform(post(path).header("Authorization", "Bearer fake")).andExpect(status().isUnauthorized());
        mvc.perform(post(path).header("Authorization", "Bearer " + token)).andExpect(status().isForbidden());

        db.update("UPDATE users SET role = 'admin' WHERE email = ?", email);
        // 404 means the admin got past security, and then the match was not found
        mvc.perform(post(path).header("Authorization", "Bearer " + token)).andExpect(status().isNotFound());
    }

    @Test
    void demoMatchIsListed() throws Exception {
        mvc.perform(get("/api/matches")).andExpect(status().isOk())
                .andExpect(jsonPath("$.matches[?(@.id == 'demo')]").isNotEmpty());
    }
}
