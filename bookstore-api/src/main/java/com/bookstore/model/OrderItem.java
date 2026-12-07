package com.bookstore.model;

import lombok.AllArgsConstructor;
import lombok.Getter;
import lombok.NoArgsConstructor;
import org.bson.types.ObjectId;
import org.springframework.data.mongodb.core.mapping.Field;
import org.springframework.data.mongodb.core.mapping.FieldType;

import java.math.BigDecimal;

/**
 * Snapshot of a book at purchase time, so later edits to the book don't rewrite history.
 * Immutable once created: getters only.
 */
@Getter
@NoArgsConstructor
@AllArgsConstructor
public class OrderItem {

    private ObjectId bookId;
    private String title;
    private String author;

    @Field(targetType = FieldType.DECIMAL128)
    private BigDecimal unitPrice;

    private int quantity;

    public BigDecimal getSubtotal() {
        return unitPrice.multiply(BigDecimal.valueOf(quantity));
    }
}
