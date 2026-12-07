package com.bookstore.util;

import lombok.AccessLevel;
import lombok.NoArgsConstructor;
import org.springframework.data.mongodb.core.query.Update;
import org.springframework.util.StringUtils;

import java.util.function.Consumer;

/**
 * Helpers for PATCH (partial update) requests. The caller passes what to do with a value as a function
 * ({@code Consumer}); it is only called when the request contains that field. With {@link #field} that
 * function adds the field to a MongoDB {@link Update}, so the database writes only the fields that were
 * sent ({@code $set}/{@code $unset}).
 * <p>
 * A field that is left out of the JSON and one sent as {@code null} both arrive as {@code null}, so both
 * mean "leave unchanged".
 */
@NoArgsConstructor(access = AccessLevel.PRIVATE)
public final class PartialUpdate {

    /** {@code null}: leave unchanged. Anything else: set it. */
    public static <T> void setIfPresent(T value, Consumer<? super T> setter) {
        if (value != null) {
            setter.accept(value);
        }
    }

    /**
     * A function that writes its value to {@code fieldName} in {@code update}: {@code $set} for a value,
     * {@code $unset} (remove the field) for {@code null}, which is how a cleared text field arrives.
     */
    public static <T> Consumer<T> field(Update update, String fieldName) {
        return value -> {
            if (value == null) {
                update.unset(fieldName);
            } else {
                update.set(fieldName, value);
            }
        };
    }

    /**
     * {@code null}: leave unchanged. Blank: clear the field (pass {@code null}). Anything else: pass it trimmed.
     * For fields that must never be empty, reject blanks in validation
     * ({@link com.bookstore.constants.ValidationConstants#NOT_BLANK_IF_PRESENT}).
     */
    public static void setTextIfPresent(String value, Consumer<String> setter) {
        if (value != null) {
            setter.accept(StringUtils.hasText(value) ? value.trim() : null);
        }
    }
}
