package com.bookstore.constants;

import lombok.AccessLevel;
import lombok.NoArgsConstructor;

/**
 * Messages returned to API clients. Templates take {@link String#format} arguments in the order
 * their placeholders appear.
 */
@NoArgsConstructor(access = AccessLevel.PRIVATE)
public final class ErrorMessages {

    // --- resource names, for "<resource> not found: <id>" ---
    public static final String RESOURCE_BOOK = "Book";
    public static final String RESOURCE_CATEGORY = "Category";
    public static final String RESOURCE_ORDER = "Order";
    public static final String RESOURCE_USER = "User";
    public static final String RESOURCE_CART_ITEM = "Cart item";
    public static final String RESOURCE_NOT_FOUND = "%s not found: %s";

    // --- generic (GlobalExceptionHandler, ProblemDetailAuthHandlers) ---
    public static final String VALIDATION_FAILED = "Validation failed";
    public static final String MALFORMED_JSON = "Request body is not valid JSON";
    public static final String INVALID_ID = "must be a 24-character hex id, e.g. 665f1c2a7b3e81d2c4f9a10b";
    public static final String INVALID_VALUE = "must be a valid %s";
    public static final String VALIDATION_ERRORS_PROPERTY = "errors";
    public static final String DUPLICATE_KEY = "A resource with the same unique value already exists";
    public static final String CONCURRENT_MODIFICATION = "The resource was modified concurrently; reload and retry";
    public static final String INVALID_CREDENTIALS = "Invalid email or password";
    public static final String ACCESS_DENIED = "You do not have permission to perform this action";
    public static final String AUTHENTICATION_REQUIRED = "Authentication is required to access this resource";
    public static final String UNEXPECTED_ERROR = "An unexpected error occurred";
    public static final String USER_NOT_FOUND = "User not found";

    // --- auth / users ---
    public static final String EMAIL_ALREADY_REGISTERED = "Email is already registered";
    public static final String CURRENT_PASSWORD_INCORRECT = "Current password is incorrect";
    public static final String NEW_PASSWORD_SAME_AS_CURRENT = "New password must differ from the current password";

    // --- catalogue ---
    public static final String MIN_PRICE_ABOVE_MAX_PRICE = "minPrice must not be greater than maxPrice";
    public static final String CATEGORY_ALREADY_EXISTS = "Category '%s' already exists";
    public static final String BOOK_ALREADY_EXISTS = "'%s' by %s released on %s already exists";
    public static final String BOOK_WITHOUT_RELEASE_DATE_ALREADY_EXISTS = "'%s' by %s with no release date already exists";
    public static final String UNKNOWN_SORT_PROPERTY = "Cannot sort by '%s'; sortable fields: %s";
    public static final String CATEGORY_HAS_BOOKS = "Category '%s' still has books; move or delete them first";

    // --- cart ---
    public static final String MAX_QUANTITY_EXCEEDED = "At most %d copies of a book per order";
    public static final String NOT_ENOUGH_STOCK = "Only %d copies of '%s' in stock";

    // --- orders ---
    public static final String CART_EMPTY = "Cart is empty";
    public static final String BOOK_NO_LONGER_AVAILABLE = "A book in your cart is no longer available: %s";
    public static final String INSUFFICIENT_STOCK = "Insufficient stock for '%s'";
    public static final String ONLY_PENDING_CANCELLABLE = "Only PENDING orders can be cancelled; this order is %s";
    public static final String INVALID_STATUS_TRANSITION = "Cannot change order status from %s to %s";
    public static final String NO_SHIPPING_ADDRESS =
            "No shipping address: provide one in the request or set it on your profile";
}
