package com.bookstore.exception;

import lombok.experimental.StandardException;
import org.bson.types.ObjectId;

@StandardException
public class ResourceNotFoundException extends RuntimeException {

    /** e.g. {@code ResourceNotFoundException.of("Book", id)} → "Book not found: 42" */
    public static ResourceNotFoundException of(String resource, ObjectId id) {
        return new ResourceNotFoundException(resource + " not found: " + id);
    }
}
