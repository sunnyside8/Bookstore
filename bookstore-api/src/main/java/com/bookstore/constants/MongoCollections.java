package com.bookstore.constants;

import lombok.AccessLevel;
import lombok.NoArgsConstructor;

/** MongoDB collection names. */
@NoArgsConstructor(access = AccessLevel.PRIVATE)
public final class MongoCollections {

    public static final String USERS = "users";
    public static final String CATEGORIES = "categories";
    public static final String BOOKS = "books";
    public static final String CARTS = "carts";
    public static final String ORDERS = "orders";
}
