package com.bookstore.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import lombok.AccessLevel;
import lombok.NoArgsConstructor;
import org.bson.types.ObjectId;

import java.math.BigDecimal;
import java.util.List;

@NoArgsConstructor(access = AccessLevel.PRIVATE)
public final class CartDtos {

    public static final int MAX_QUANTITY_PER_ITEM = 100;

    public record AddCartItemRequest(
            @Schema(description = "Id of a book, from GET /api/books") @NotNull ObjectId bookId,
            @Schema(example = "1") @NotNull @Min(1) @Max(MAX_QUANTITY_PER_ITEM) Integer quantity) {
    }

    public record UpdateCartItemRequest(
            @Schema(example = "2") @NotNull @Min(1) @Max(MAX_QUANTITY_PER_ITEM) Integer quantity) {
    }

    public record CartItemResponse(
            ObjectId bookId,
            String title,
            String author,
            String coverImageUrl,
            BigDecimal unitPrice,
            int quantity,
            int availableStock,
            BigDecimal subtotal) {
    }

    public record CartResponse(
            List<CartItemResponse> items,
            int totalItems,
            BigDecimal totalAmount) {
    }
}
