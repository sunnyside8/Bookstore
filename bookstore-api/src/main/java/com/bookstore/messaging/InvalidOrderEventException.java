package com.bookstore.messaging;

import lombok.experimental.StandardException;

/** A Kafka message that can never be applied (unreadable or invalid); it goes to the dead-letter topic. */
@StandardException
public class InvalidOrderEventException extends RuntimeException {
}
