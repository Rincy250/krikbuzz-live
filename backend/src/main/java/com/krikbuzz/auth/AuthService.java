package com.krikbuzz.auth;

import com.krikbuzz.auth.AuthDtos.AuthResponse;
import com.krikbuzz.auth.AuthDtos.LoginRequest;
import com.krikbuzz.auth.AuthDtos.SignupRequest;
import com.krikbuzz.auth.AuthDtos.UserView;
import com.krikbuzz.common.ApiException;
import java.nio.charset.StandardCharsets;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;

@Service
public class AuthService {
    private final UserRepository users;
    private final PasswordEncoder encoder;
    private final JwtService jwt;
    private final String dummyHash;

    public AuthService(UserRepository users, PasswordEncoder encoder, JwtService jwt) {
        this.users = users;
        this.encoder = encoder;
        this.jwt = jwt;
        this.dummyHash = encoder.encode("no-such-user");
    }

    public AuthResponse signup(SignupRequest request) {
        // bcrypt only accepts 72 bytes, and letters like Telugu ones take more than one
        if (request.password().getBytes(StandardCharsets.UTF_8).length > 72) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "Password is too long");
        }
        User user = new User(cleanEmail(request.email()), encoder.encode(request.password()),
                request.name().trim(), "fan");
        try {
            return response(users.saveAndFlush(user));
        } catch (DataIntegrityViolationException e) {
            // The UNIQUE rule on email refused it
            throw new ApiException(HttpStatus.CONFLICT, "Email already registered");
        }
    }

    public AuthResponse login(LoginRequest request) {
        User user = users.findByEmail(cleanEmail(request.email())).orElse(null);
        // Check a hash even when the user doesn't exist, so timing doesn't reveal registered emails.
        String hash = user == null ? dummyHash : user.getPasswordHash();
        boolean correct = encoder.matches(request.password(), hash);
        if (user == null || !correct) {
            throw new ApiException(HttpStatus.UNAUTHORIZED, "Wrong email or password");
        }
        return response(user);
    }

    private AuthResponse response(User user) {
        return new AuthResponse(jwt.createToken(user), UserView.of(user));
    }

    static String cleanEmail(String email) {
        return email.trim().toLowerCase();
    }
}
