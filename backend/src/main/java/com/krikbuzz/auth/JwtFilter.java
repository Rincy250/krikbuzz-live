package com.krikbuzz.auth;

import io.jsonwebtoken.JwtException;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.util.List;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.filter.OncePerRequestFilter;

/** Runs before every request: reads the token and tells Spring who the user is. */
public class JwtFilter extends OncePerRequestFilter {
    private final JwtService jwt;
    private final UserRepository users;

    public JwtFilter(JwtService jwt, UserRepository users) {
        this.jwt = jwt;
        this.users = users;
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response,
                                    FilterChain chain) throws ServletException, IOException {
        String header = request.getHeader("Authorization");
        if (header != null && header.startsWith("Bearer ")) {
            try {
                Integer userId = jwt.readUserId(header.substring(7));
                // The role comes from the database, never from the client or the token.
                users.findById(userId).ifPresent(this::logIn);
            } catch (JwtException | IllegalArgumentException e) {
                // Bad token: stay logged out. SecurityConfig then answers 401.
            }
        }
        chain.doFilter(request, response);
    }

    private void logIn(User user) {
        var role = new SimpleGrantedAuthority("ROLE_" + user.getRole().toUpperCase());
        SecurityContextHolder.getContext().setAuthentication(
                new UsernamePasswordAuthenticationToken(user, null, List.of(role)));
    }
}
