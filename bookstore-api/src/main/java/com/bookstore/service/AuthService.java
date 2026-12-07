package com.bookstore.service;

import com.bookstore.constants.ErrorMessages;
import com.bookstore.dto.AuthDtos.AuthResponse;
import com.bookstore.dto.AuthDtos.LoginRequest;
import com.bookstore.dto.AuthDtos.RegisterRequest;
import com.bookstore.dto.UserDtos.UserResponse;
import com.bookstore.exception.ConflictException;
import com.bookstore.model.Role;
import com.bookstore.model.User;
import com.bookstore.repository.UserRepository;
import com.bookstore.security.AppUserDetails;
import com.bookstore.security.JwtService;
import lombok.RequiredArgsConstructor;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import java.util.Locale;

@Service
@RequiredArgsConstructor
public class AuthService {

    private final UserRepository userRepository;
    private final PasswordEncoder passwordEncoder;
    private final AuthenticationManager authenticationManager;
    private final JwtService jwtService;

    public AuthResponse register(RegisterRequest request) {
        String email = normalizeEmail(request.email());
        if (userRepository.existsByEmail(email)) {
            throw new ConflictException(ErrorMessages.EMAIL_ALREADY_REGISTERED);
        }
        User user;
        try {
            user = userRepository.save(newUser(email, request));
        } catch (DuplicateKeyException e) {
            throw new ConflictException(ErrorMessages.EMAIL_ALREADY_REGISTERED); // lost a race with a concurrent register
        }
        return tokenFor(user);
    }

    private User newUser(String email, RegisterRequest request) {
        return new User()
                .setEmail(email)
                .setPassword(passwordEncoder.encode(request.password()))
                .setFullName(request.fullName().trim())
                .setPhone(trimToNull(request.phone()))
                .setAddress(trimToNull(request.address()))
                .setRole(Role.USER); // self-registration can never grant ADMIN
    }

    public AuthResponse login(LoginRequest request) {
        Authentication auth = authenticationManager.authenticate(
                new UsernamePasswordAuthenticationToken(normalizeEmail(request.email()), request.password()));
        AppUserDetails principal = (AppUserDetails) auth.getPrincipal();
        User user = userRepository.findById(principal.id()).orElseThrow();
        return tokenFor(user);
    }

    AuthResponse tokenFor(User user) {
        String token = jwtService.generateToken(AppUserDetails.from(user), user.getTokenVersion());
        return new AuthResponse(token, "Bearer", jwtService.expiresInSeconds(), UserResponse.from(user));
    }

    /** Optional text fields: trimmed, and a blank value is not stored (as with {@code PATCH /api/users/me}). */
    private static String trimToNull(String value) {
        return StringUtils.hasText(value) ? value.trim() : null;
    }

    static String normalizeEmail(String email) {
        return email.trim().toLowerCase(Locale.ROOT);
    }
}
