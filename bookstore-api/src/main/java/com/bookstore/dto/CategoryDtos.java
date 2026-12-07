package com.bookstore.dto;

import com.bookstore.constants.ValidationConstants;
import com.bookstore.model.Category;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import lombok.AccessLevel;
import lombok.NoArgsConstructor;
import org.bson.types.ObjectId;

@NoArgsConstructor(access = AccessLevel.PRIVATE)
public final class CategoryDtos {

    public record CategoryRequest(
            @Schema(example = "Science Fiction") @NotBlank @Size(max = 100) String name,
            @Schema(example = "Space, time travel and other futures") @Size(max = 1000) String description) {
    }

    /** Partial update (PATCH): a field left out stays unchanged; an empty description clears it. */
    public record CategoryUpdateRequest(
            @Schema(example = "Sci-Fi") @Pattern(regexp = ValidationConstants.NOT_BLANK_IF_PRESENT, message = ValidationConstants.NOT_BLANK_MESSAGE) @Size(max = 100) String name,
            @Schema(description = "Empty string clears it") @Size(max = 1000) String description) {
    }

    public record CategoryResponse(ObjectId id, String name, String description) {
        public static CategoryResponse from(Category category) {
            return new CategoryResponse(category.getId(), category.getName(), category.getDescription());
        }
    }
}
