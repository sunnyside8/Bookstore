package com.bookstore.messaging;

import com.bookstore.service.OrderService;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.validation.ConstraintViolation;
import jakarta.validation.Validator;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;

import java.util.Set;
import java.util.stream.Collectors;

/**
 * Consumes {@link OrderStatusChangedEvent}s from {@code app.kafka.order-status-topic} and applies each one to the
 * order in MongoDB. Messages are JSON strings, read with the application's {@link ObjectMapper} so ids and dates
 * use the same format as the REST API.
 * <p>
 * Failures are handled by the error handler in {@code KafkaConfig}: invalid events go straight to the dead-letter
 * topic; temporary failures (e.g. a concurrent update of the same order) are retried first.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class OrderStatusEventListener {

    private final ObjectMapper objectMapper;
    private final Validator validator;
    private final OrderService orderService;

    // idIsGroup = false: the consumer group comes from spring.kafka.consumer.group-id, not from the listener id
    @KafkaListener(id = "order-status-listener", idIsGroup = false, topics = "${app.kafka.order-status-topic}",
            autoStartup = "${app.kafka.listener-enabled:true}")
    public void onOrderStatusChanged(String payload) {
        OrderStatusChangedEvent event;
        try {
            event = parse(payload);
        } catch (InvalidOrderEventException e) {
            log.warn("Rejecting order status event, it goes to the dead-letter topic: {}", e.getMessage());
            throw e;
        }
        log.info("Received order status event {}: order {} -> {}", event.eventId(), event.orderId(), event.status());
        orderService.applyStatusEvent(event);
    }

    OrderStatusChangedEvent parse(String payload) {
        if (payload == null) {
            throw new InvalidOrderEventException("Empty order status event");
        }
        OrderStatusChangedEvent event;
        try {
            event = objectMapper.readValue(payload, OrderStatusChangedEvent.class);
        } catch (JsonProcessingException e) {
            throw new InvalidOrderEventException("Unreadable order status event: " + e.getOriginalMessage(), e);
        }
        Set<ConstraintViolation<OrderStatusChangedEvent>> violations = validator.validate(event);
        if (!violations.isEmpty()) {
            throw new InvalidOrderEventException("Invalid order status event " + event.eventId() + ": "
                    + violations.stream().map(v -> v.getPropertyPath() + " " + v.getMessage())
                            .sorted().collect(Collectors.joining(", ")));
        }
        return event;
    }
}
