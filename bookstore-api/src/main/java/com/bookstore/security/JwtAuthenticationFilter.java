package com.bookstore.security;

import com.bookstore.model.User;
import com.bookstore.repository.UserRepository;
import io.jsonwebtoken.Claims;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import org.bson.types.ObjectId;
import org.springframework.http.HttpHeaders;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.web.authentication.WebAuthenticationDetailsSource;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.util.Optional;

/**
 * Authenticates requests carrying a Bearer token. The user is reloaded on every request so that role
 * changes, deletions and password changes take effect immediately rather than when the token expires.
 */
@Component
@RequiredArgsConstructor
public class JwtAuthenticationFilter extends OncePerRequestFilter {

    private static final String BEARER = "Bearer ";

    private final JwtService jwtService;
    private final UserRepository userRepository;

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        String header = request.getHeader(HttpHeaders.AUTHORIZATION);
        if (header != null && header.startsWith(BEARER)
                && SecurityContextHolder.getContext().getAuthentication() == null) {
            jwtService.parse(header.substring(BEARER.length()))
                    .flatMap(this::loadValidUser)
                    .ifPresent(user -> {
                        AppUserDetails principal = AppUserDetails.from(user);
                        var auth = new UsernamePasswordAuthenticationToken(principal, null, principal.getAuthorities());
                        auth.setDetails(new WebAuthenticationDetailsSource().buildDetails(request));
                        SecurityContextHolder.getContext().setAuthentication(auth);
                    });
        }
        chain.doFilter(request, response);
    }

    private Optional<User> loadValidUser(Claims claims) {
        return Optional.ofNullable(claims.getSubject())
                .filter(ObjectId::isValid)
                .map(ObjectId::new)
                .flatMap(userRepository::findById)
                .filter(user -> hasCurrentTokenVersion(claims, user));
    }

    /** A password change increments the user's {@code tokenVersion}, so tokens issued before it stop matching. */
    private static boolean hasCurrentTokenVersion(Claims claims, User user) {
        Integer tokenVersion = claims.get(JwtService.TOKEN_VERSION_CLAIM, Integer.class);
        return tokenVersion != null && tokenVersion == user.getTokenVersion();
    }
}
