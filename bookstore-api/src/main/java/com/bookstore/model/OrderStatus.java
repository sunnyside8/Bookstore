package com.bookstore.model;

import java.util.Map;
import java.util.Set;

/**
 * Order lifecycle. Which status may follow which:
 * <pre>
 * PENDING   → SHIPPED, CANCELLED    order placed, waiting to be shipped
 * SHIPPED   → DELIVERED, CANCELLED  handed to the courier
 * DELIVERED → (final)               received by the customer
 * CANCELLED → (final)               cancelled; its stock is put back
 * </pre>
 * Customers and admins change a status one step at a time ({@link #canTransitionTo}). A Kafka event may
 * also skip steps ({@link #canReach}): a DELIVERED event for a PENDING order means it was shipped too.
 */
public enum OrderStatus {
    PENDING,
    SHIPPED,
    DELIVERED,
    CANCELLED;

    private static final Map<OrderStatus, Set<OrderStatus>> NEXT_STATUSES = Map.of(
            PENDING, Set.of(SHIPPED, CANCELLED),
            SHIPPED, Set.of(DELIVERED, CANCELLED),
            DELIVERED, Set.of(),
            CANCELLED, Set.of());

    /** The statuses this one may change to; empty for a final status. */
    public Set<OrderStatus> nextStatuses() {
        return NEXT_STATUSES.get(this);
    }

    /** One step in the table, e.g. PENDING → SHIPPED. */
    public boolean canTransitionTo(OrderStatus target) {
        return nextStatuses().contains(target);
    }

    /** One or more steps forward in the table, e.g. PENDING → DELIVERED (through SHIPPED). */
    public boolean canReach(OrderStatus target) {
        return nextStatuses().stream().anyMatch(next -> next == target || next.canReach(target));
    }
}
