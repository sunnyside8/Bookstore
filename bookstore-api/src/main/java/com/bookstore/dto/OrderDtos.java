package com.bookstore.dto;

import com.bookstore.model.Order;
import com.bookstore.model.OrderItem;
import com.bookstore.model.OrderStatus;
import com.bookstore.model.OrderStatusChange;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import lombok.AccessLevel;
import lombok.NoArgsConstructor;
import org.bson.types.ObjectId;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;

@NoArgsConstructor(access = AccessLevel.PRIVATE)
public final class OrderDtos {

    /** Optional body; falls back to the shipping address on the user's profile. */
    public record PlaceOrderRequest(
            @Schema(example = "12 Book Street, Sofia", description = "Leave out to use the address on your profile") @Size(max = 500) String shippingAddress) {
    }

    public record UpdateOrderStatusRequest(@NotNull OrderStatus status) {
    }

    public record OrderItemResponse(
            ObjectId bookId,
            String title,
            String author,
            BigDecimal unitPrice,
            int quantity,
            BigDecimal subtotal) {

        static OrderItemResponse from(OrderItem item) {
            return new OrderItemResponse(item.getBookId(), item.getTitle(), item.getAuthor(), item.getUnitPrice(),
                    item.getQuantity(), item.getSubtotal());
        }
    }

    public record StatusChangeResponse(
            OrderStatus status,
            Instant occurredAt,
            String source,
            String trackingNumber,
            String carrier,
            String note,
            boolean late) {

        static StatusChangeResponse from(OrderStatusChange change) {
            return new StatusChangeResponse(change.getStatus(), change.getOccurredAt(), change.getSource(),
                    change.getTrackingNumber(), change.getCarrier(), change.getNote(),
                    Boolean.TRUE.equals(change.getLate()));
        }
    }

    public record OrderResponse(
            ObjectId id,
            ObjectId userId,
            List<OrderItemResponse> items,
            BigDecimal totalAmount,
            OrderStatus status,
            Instant statusOccurredAt,
            String shippingAddress,
            String trackingNumber,
            String carrier,
            List<StatusChangeResponse> statusHistory,
            Instant createdAt,
            Instant updatedAt) {

        public static OrderResponse from(Order order) {
            return new OrderResponse(order.getId(), order.getUserId(),
                    order.getItems().stream().map(OrderItemResponse::from).toList(),
                    order.getTotalAmount(), order.getStatus(), order.getStatusOccurredAt(), order.getShippingAddress(),
                    order.getTrackingNumber(), order.getCarrier(),
                    order.getStatusHistory().stream().map(StatusChangeResponse::from).toList(),
                    order.getCreatedAt(), order.getUpdatedAt());
        }
    }
}
