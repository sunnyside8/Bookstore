package com.bookstore.model;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;

import java.time.Instant;

/** One entry in an order's status history: the status, when it happened, who reported it, and shipping details. */
@Getter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class OrderStatusChange {

    public static final String SOURCE_CUSTOMER = "customer";
    public static final String SOURCE_ADMIN = "admin";

    private OrderStatus status;
    /** When the change happened: the request time for customers and admins, the event's {@code occurredAt} for Kafka */
    private Instant occurredAt;
    /** {@value #SOURCE_CUSTOMER}, {@value #SOURCE_ADMIN}, or the system that sent the Kafka event */
    private String source;
    private String trackingNumber;
    private String carrier;
    private String note;
    /** Id of the Kafka event that made this change; used to ignore the same event delivered twice */
    private String eventId;
    /**
     * {@code true} for a Kafka event that happened before the order's current status (e.g. SHIPPED arriving
     * after DELIVERED): it is kept in the history but didn't change the order's status. Not stored otherwise.
     */
    private Boolean late;
}
