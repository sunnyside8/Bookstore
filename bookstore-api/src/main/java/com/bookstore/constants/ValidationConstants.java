package com.bookstore.constants;

import lombok.AccessLevel;
import lombok.NoArgsConstructor;

/** Values used in bean-validation annotations. */
@NoArgsConstructor(access = AccessLevel.PRIVATE)
public final class ValidationConstants {

    public static final String MIN_PRICE = "0.00";

    /**
     * For optional PATCH fields that must not be emptied: {@code null} (not sent) passes, but a value must
     * contain at least one non-space character. Use with {@code @Pattern}.
     */
    public static final String NOT_BLANK_IF_PRESENT = ".*\\S.*";
    public static final String NOT_BLANK_MESSAGE = "must not be blank";
}
