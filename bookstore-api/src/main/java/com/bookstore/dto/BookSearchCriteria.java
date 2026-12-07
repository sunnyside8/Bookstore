package com.bookstore.dto;

import org.bson.types.ObjectId;

import java.math.BigDecimal;
import java.util.List;

/**
 * @param keyword free text matched against title OR author
 * @param categoryIds a book matches if it is in any of them; null or empty means "no category filter"
 */
public record BookSearchCriteria(
        String keyword,
        String title,
        String author,
        List<ObjectId> categoryIds,
        BigDecimal minPrice,
        BigDecimal maxPrice,
        Boolean inStock) {
}
