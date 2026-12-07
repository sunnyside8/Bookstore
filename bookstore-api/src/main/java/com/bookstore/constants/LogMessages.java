package com.bookstore.constants;

import lombok.AccessLevel;
import lombok.NoArgsConstructor;

/** SLF4J log message templates ({@code {}} placeholders). */
@NoArgsConstructor(access = AccessLevel.PRIVATE)
public final class LogMessages {

    public static final String UNHANDLED_EXCEPTION = "Unhandled exception";
    public static final String CART_RESTORE_FAILED = "Could not restore cart for user {} after failed checkout";
    public static final String STOCK_RESTORE_FAILED = "Failed to restore {} units of stock for book {}";
}
