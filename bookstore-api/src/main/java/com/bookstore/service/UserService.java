package com.bookstore.service;

import com.bookstore.constants.ErrorMessages;
import com.bookstore.dto.AuthDtos.AuthResponse;
import com.bookstore.dto.UserDtos.ChangePasswordRequest;
import com.bookstore.dto.UserDtos.UpdateProfileRequest;
import com.bookstore.dto.UserDtos.UserResponse;
import com.bookstore.exception.BadRequestException;
import com.bookstore.exception.ResourceNotFoundException;
import com.bookstore.model.User;
import com.bookstore.repository.UserRepository;
import lombok.RequiredArgsConstructor;
import org.bson.types.ObjectId;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;

import java.time.Clock;

@Service
@RequiredArgsConstructor
public class UserService {

    private final UserRepository userRepository;
    private final PasswordEncoder passwordEncoder;
    private final AuthService authService;
    private final Clock clock;

    public UserResponse getProfile(ObjectId userId) {
        return UserResponse.from(load(userId));
    }

    /** Partial update: only the fields present in the request change. */
    public UserResponse updateProfile(ObjectId userId, UpdateProfileRequest request) {
        return UserResponse.from(userRepository.updateProfile(userId, request)
                .orElseThrow(() -> ResourceNotFoundException.of("User", userId)));
    }

    /**
     * Changes the password and invalidates every previously issued token.
     * @return a fresh token so the caller stays logged in
     */
    public AuthResponse changePassword(ObjectId userId, ChangePasswordRequest request) {
        User user = load(userId);
        if (!passwordEncoder.matches(request.currentPassword(), user.getPassword())) {
            throw new BadRequestException(ErrorMessages.CURRENT_PASSWORD_INCORRECT);
        }
        if (passwordEncoder.matches(request.newPassword(), user.getPassword())) {
            throw new BadRequestException(ErrorMessages.NEW_PASSWORD_SAME_AS_CURRENT);
        }
        user.setPassword(passwordEncoder.encode(request.newPassword()))
                .setPasswordChangedAt(clock.instant())
                .setTokenVersion(user.getTokenVersion() + 1);
        return authService.tokenFor(userRepository.save(user));
    }

    private User load(ObjectId userId) {
        return userRepository.findById(userId).orElseThrow(() -> ResourceNotFoundException.of("User", userId));
    }
}
