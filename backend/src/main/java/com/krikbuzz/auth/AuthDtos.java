package com.krikbuzz.auth;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/** The JSON shapes for signup and login. */
public class AuthDtos {

    // There is no role field here, so nobody can sign up as admin.
    public record SignupRequest(
            @NotBlank(message = "Enter a valid email")
            @Email(message = "Enter a valid email") String email,
            @NotNull(message = "Password is required")
            @Size(min = 6, max = 72, message = "Password must be 6 to 72 characters") String password,
            @NotBlank(message = "Name is required")
            @Size(max = 50, message = "Name must be 50 characters or less") String name) {}

    public record LoginRequest(
            @NotBlank(message = "Email is required") String email,
            @NotBlank(message = "Password is required") String password) {}

    // Has no password hash, so it can never leak to the client.
    public record UserView(Integer id, String email, String name, String role) {
        static UserView of(User user) {
            return new UserView(user.getId(), user.getEmail(), user.getName(), user.getRole());
        }
    }

    public record AuthResponse(String token, UserView user) {}
}
