package com.bookstore.exception;

import lombok.experimental.StandardException;

/** 409: the request is valid but conflicts with current state (duplicate, insufficient stock, bad transition). */
@StandardException
public class ConflictException extends RuntimeException {
}
