package com.bookstore.constants;

import lombok.AccessLevel;
import lombok.NoArgsConstructor;

/** REST endpoint paths, shared by controller mappings and security rules. */
@NoArgsConstructor(access = AccessLevel.PRIVATE)
public final class ApiPaths {

    public static final String API = "/api";
    public static final String ALL_BELOW = "/**";
    public static final String ERROR = "/error";

    public static final String BY_ID = "/{id}";
    public static final String STATUS = BY_ID + "/status";
    public static final String CANCEL = BY_ID + "/cancel";

    public static final String AUTH = API + "/auth";
    public static final String LOGIN = "/login";
    public static final String REGISTER = "/register";
    public static final String AUTH_LOGIN = AUTH + LOGIN;
    public static final String AUTH_REGISTER = AUTH + REGISTER;

    public static final String BOOKS = API + "/books";
    public static final String CATEGORIES = API + "/categories";

    public static final String CART = API + "/cart";
    public static final String CART_ITEMS = "/items";
    public static final String CART_ITEM = CART_ITEMS + "/{bookId}";

    public static final String ORDERS = API + "/orders";

    public static final String ADMIN = API + "/admin";
    public static final String ADMIN_ORDERS = ADMIN + "/orders";

    public static final String CURRENT_USER = API + "/users/me";
    public static final String PASSWORD = "/password";
}
