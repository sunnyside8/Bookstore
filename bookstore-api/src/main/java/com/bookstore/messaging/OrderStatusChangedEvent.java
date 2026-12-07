package com.bookstore.messaging;

import com.bookstore.model.OrderStatus;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import org.bson.types.ObjectId;

import java.time.Instant;

/**
 * Kafka message reporting that an order's status changed in another system (warehouse, courier).
 * {@code eventId}, {@code orderId}, {@code status} and {@code occurredAt} are required:
 * <pre>{@code
 * {"eventId": "e7c1...", "orderId": "665f...", "status": "SHIPPED", "occurredAt": "2026-12-08T10:15:30Z"}
 * }</pre>
 * Any optional field that is sent is stored on the order; one that is left out is not written:
 * <pre>{@code
 * {"eventId": "e7c1...", "orderId": "665f...", "status": "SHIPPED", "occurredAt": "2026-12-08T10:15:30Z",
 *  "trackingNumber": "1Z999AA10123456784", "carrier": "DHL", "note": "Left the warehouse", "source": "warehouse"}
 * }</pre>
 * Allowed status changes are listed in {@link OrderStatus}; how events that arrive out of order are handled is
 * described on {@code OrderService.applyStatusEvent}.
 * Producers should use the order id as the message key, so all events of one order stay in order.
 *
 * @param eventId        unique per event; an event delivered twice is applied once
 * @param occurredAt     when the change happened in the sending system; decides whether an event is late
 * @param trackingNumber the courier's tracking number, usually sent with SHIPPED
 * @param carrier        the courier's name
 * @param source         the sending system, stored in the order's status history; {@value #DEFAULT_SOURCE} if absent
 */
public record OrderStatusChangedEvent(
        @NotBlank @Size(max = 100) String eventId,
        @NotNull ObjectId orderId,
        @NotNull OrderStatus status,
        @NotNull Instant occurredAt,
        @Size(max = 100) String trackingNumber,
        @Size(max = 100) String carrier,
        @Size(max = 500) String note,
        @Size(max = 100) String source) {

    public static final String DEFAULT_SOURCE = "kafka";
}
