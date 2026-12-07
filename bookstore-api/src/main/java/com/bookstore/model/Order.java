package com.bookstore.model;

import lombok.Getter;
import lombok.Setter;
import lombok.experimental.Accessors;
import org.bson.types.ObjectId;
import org.springframework.data.annotation.CreatedDate;
import org.springframework.data.annotation.Id;
import org.springframework.data.annotation.LastModifiedDate;
import org.springframework.data.annotation.Version;
import org.springframework.data.mongodb.core.mapping.Document;
import org.springframework.data.mongodb.core.mapping.Field;
import org.springframework.data.mongodb.core.mapping.FieldType;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;

@Document("orders")
@Getter
@Setter
@Accessors(chain = true)
public class Order {

    @Id
    private ObjectId id;

    private ObjectId userId;

    private List<OrderItem> items = new ArrayList<>();

    @Field(targetType = FieldType.DECIMAL128)
    private BigDecimal totalAmount;

    private OrderStatus status = OrderStatus.PENDING;

    /** When the current status happened (the {@code occurredAt} of the change that set it). */
    private Instant statusOccurredAt;

    private String shippingAddress;

    /** The courier's tracking number and name, set when the order is shipped. */
    private String trackingNumber;
    private String carrier;

    /** Every status change, ordered by {@code occurredAt}, starting with PENDING when the order was placed. */
    private List<OrderStatusChange> statusHistory = new ArrayList<>();

    @Version
    private Long version;

    @CreatedDate
    private Instant createdAt;

    @LastModifiedDate
    private Instant updatedAt;
}
