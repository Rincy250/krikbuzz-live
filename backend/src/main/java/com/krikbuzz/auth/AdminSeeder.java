package com.krikbuzz.auth;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.CommandLineRunner;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;

/** Creates the admin from .env on startup. This is the only way to become admin. */
@Component
public class AdminSeeder implements CommandLineRunner {
    private final UserRepository users;
    private final PasswordEncoder encoder;
    private final String email;
    private final String password;

    public AdminSeeder(UserRepository users, PasswordEncoder encoder,
                       @Value("${app.admin-email}") String email,
                       @Value("${app.admin-password}") String password) {
        this.users = users;
        this.encoder = encoder;
        this.email = AuthService.cleanEmail(email);
        this.password = password;
    }

    @Override
    public void run(String... args) {
        if (email.isEmpty() || password.isEmpty()) return;
        String hash = encoder.encode(password);
        User admin = users.findByEmail(email).orElseGet(() -> new User(email, hash, "Admin", "admin"));
        admin.makeAdmin(hash);
        users.save(admin);
    }
}
