package com.krikbuzz;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.autoconfigure.security.servlet.UserDetailsServiceAutoConfiguration;

// We log users in ourselves with JWT, so Spring's default generated user is switched off.
@SpringBootApplication(exclude = UserDetailsServiceAutoConfiguration.class)
public class KrikbuzzApplication {
    public static void main(String[] args) {
        SpringApplication.run(KrikbuzzApplication.class, args);
    }
}
