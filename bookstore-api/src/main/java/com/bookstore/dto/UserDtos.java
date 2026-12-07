package com.bookstore.dto;

import com.bookstore.constants.ValidationConstants;
import com.bookstore.model.Role;
import com.bookstore.model.User;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import lombok.AccessLevel;
import lombok.NoArgsConstructor;
import org.bson.types.ObjectId;

import java.time.Instant;

@NoArgsConstructor(access = AccessLevel.PRIVATE)
public final class UserDtos {

    public record UserResponse(
            ObjectId id,
            String email,
            String fullName,
            String phone,
            String address,
            Role role,
            Instant createdAt) {

        public static UserResponse from(User user) {
            return new UserResponse(user.getId(), user.getEmail(), user.getFullName(),
                    user.getPhone(), user.getAddress(), user.getRole(), user.getCreatedAt());
        }
    }

    /**
     * Partial update (PATCH): a field that is left out or {@code null} stays unchanged; an empty string
     * clears {@code phone} or {@code address}. {@code fullName} can be left out but never blanked.
     */
    public record UpdateProfileRequest(
            @Schema(example = "Jane Reader") @Pattern(regexp = ValidationConstants.NOT_BLANK_IF_PRESENT, message = ValidationConstants.NOT_BLANK_MESSAGE) @Size(max = 100) String fullName,
            @Schema(example = "+359 888 123 456", description = "Empty string clears it") @Size(max = 30) String phone,
            @Schema(example = "12 Book Street, Sofia", description = "Empty string clears it") @Size(max = 500) String address) {
    }

    public record ChangePasswordRequest(
            @Schema(example = "Password123") @NotBlank String currentPassword,
            @Schema(example = "NewPassword456", description = "8 to 72 characters") @NotBlank @Size(min = 8, max = 72) String newPassword) {
    }
}
