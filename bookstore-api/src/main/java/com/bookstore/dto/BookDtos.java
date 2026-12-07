package com.bookstore.dto;

import com.bookstore.model.Book;
import io.swagger.v3.oas.annotations.media.ArraySchema;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import lombok.AccessLevel;
import lombok.NoArgsConstructor;
import org.bson.types.ObjectId;
import org.hibernate.validator.constraints.URL;

import java.math.BigDecimal;
import java.util.List;
import java.time.Instant;
import java.time.LocalDate;

import static com.bookstore.constants.ValidationConstants.NOT_BLANK_IF_PRESENT;
import static com.bookstore.constants.ValidationConstants.NOT_BLANK_MESSAGE;

@NoArgsConstructor(access = AccessLevel.PRIVATE)
public final class BookDtos {

    public record BookRequest(
            @Schema(example = "Dune") @NotBlank @Size(max = 255) String title,
            @Schema(example = "Frank Herbert") @NotBlank @Size(max = 255) String author,
            @Schema(example = "A desert planet, a noble family and the spice that rules the galaxy.") @Size(max = 5000) String description,
            @Schema(description = "Optional. Tells editions apart: the same title and author may exist once per release date (books without one count as one edition)", example = "1965-08-01") LocalDate releaseDate,
            @Schema(example = "12.99") @NotNull @DecimalMin(value = "0.00") @Digits(integer = 8, fraction = 2) BigDecimal price,
            @Schema(example = "5") @NotNull @Min(0) Integer stock,
            @Schema(description = "Id of an existing category, from GET /api/categories") @NotNull ObjectId categoryId,
            @Schema(example = "https://example.com/covers/dune.jpg") @URL @Size(max = 2048) String coverImageUrl) {
    }

    /**
     * Partial update (PATCH): a field that is left out or {@code null} stays unchanged. An empty string
     * clears {@code description} or {@code coverImageUrl}; {@code title} and {@code author} can't be blanked.
     */
    public record BookUpdateRequest(
            @Schema(example = "Dune Messiah") @Pattern(regexp = NOT_BLANK_IF_PRESENT, message = NOT_BLANK_MESSAGE) @Size(max = 255) String title,
            @Schema(example = "Frank Herbert") @Pattern(regexp = NOT_BLANK_IF_PRESENT, message = NOT_BLANK_MESSAGE) @Size(max = 255) String author,
            @Schema(description = "Empty string clears it") @Size(max = 5000) String description,
            @Schema(example = "1969-10-01") LocalDate releaseDate,
            @Schema(example = "9.99") @DecimalMin(value = "0.00") @Digits(integer = 8, fraction = 2) BigDecimal price,
            @Schema(example = "10") @Min(0) Integer stock,
            @Schema(description = "Id of an existing category, from GET /api/categories") ObjectId categoryId,
            @Schema(description = "Empty string clears it") @URL @Size(max = 2048) String coverImageUrl) {
    }

    /**
     * Search filters for {@code GET /api/books}. Spring fills each field from the query parameter of the
     * same name ({@code ?keyword=tolkien&minPrice=5}); every filter is optional, {@code null} means "not set".
     *
     * @param keyword    free text matched against title OR author
     * @param categoryIds category ids from {@code GET /api/categories}; a book matches if it is in any of them.
     *                    Sent as {@code ?categoryIds=a&categoryIds=b} or {@code ?categoryIds=a,b}
     */
    public record BookSearchRequest(
            @Schema(description = "Matches title OR author, any part, ignoring case", example = "herbert") String keyword,
            @Schema(description = "Matches any part of the title, ignoring case") String title,
            @Schema(description = "Matches any part of the author, ignoring case") String author,
            @ArraySchema(arraySchema = @Schema(description = "Category ids from GET /api/categories; books in any of them"),
                    schema = @Schema(type = "string", example = "665f1c2a7b3e81d2c4f9a10b"))
            List<ObjectId> categoryIds,
            @Schema(description = "Lowest price, inclusive") BigDecimal minPrice,
            @Schema(description = "Highest price, inclusive") BigDecimal maxPrice,
            @Schema(description = "true: only books with stock > 0; false: only sold-out books") Boolean inStock) {
    }

    public record BookResponse(
            ObjectId id,
            String title,
            String author,
            String description,
            LocalDate releaseDate,
            BigDecimal price,
            int stock,
            CategoryDtos.CategoryResponse category,
            String coverImageUrl,
            Instant createdAt,
            Instant updatedAt) {

        public static BookResponse from(Book book, CategoryDtos.CategoryResponse category) {
            return new BookResponse(book.getId(), book.getTitle(), book.getAuthor(),
                    book.getDescription(), book.getReleaseDate(), book.getPrice(), book.getStock(), category, book.getCoverImageUrl(),
                    book.getCreatedAt(), book.getUpdatedAt());
        }
    }
}
