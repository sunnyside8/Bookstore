package com.bookstore.controller;

import com.bookstore.dto.AuthDtos.AuthResponse;
import com.bookstore.dto.UserDtos.ChangePasswordRequest;
import com.bookstore.dto.UserDtos.UpdateProfileRequest;
import com.bookstore.dto.UserDtos.UserResponse;
import com.bookstore.security.AppUserDetails;
import com.bookstore.service.UserService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@Tag(name = "Profile", description = "The logged-in user's own profile and password.")
@RestController
@RequestMapping("/api/users/me")
@RequiredArgsConstructor
public class UserController {

    private final UserService userService;

    @Operation(summary = "Get my profile")
    @GetMapping
    public UserResponse me(@AuthenticationPrincipal AppUserDetails user) {
        return userService.getProfile(user.id());
    }

    /** Updates only the fields present in the body. */
    @Operation(summary = "Update my profile", description = "Only the fields sent change. An empty string clears phone or address.")
    @PatchMapping
    public UserResponse updateProfile(@AuthenticationPrincipal AppUserDetails user,
            @Valid @RequestBody UpdateProfileRequest request) {
        return userService.updateProfile(user.id(), request);
    }

    /** Returns a new token; all previously issued tokens stop working. */
    @Operation(summary = "Change my password", description = "Returns a new token. Every token issued before stops working.")
    @PatchMapping("/password")
    public AuthResponse changePassword(@AuthenticationPrincipal AppUserDetails user,
            @Valid @RequestBody ChangePasswordRequest request) {
        return userService.changePassword(user.id(), request);
    }
}
