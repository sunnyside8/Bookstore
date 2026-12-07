package com.bookstore.constants;

import lombok.AccessLevel;
import lombok.NoArgsConstructor;

/** Roles, token and JWT claim names. */
@NoArgsConstructor(access = AccessLevel.PRIVATE)
public final class SecurityConstants {

    public static final String ROLE_ADMIN = "ADMIN";
    public static final String ROLE_PREFIX = "ROLE_";
    public static final String HAS_ROLE_ADMIN = "hasRole('" + ROLE_ADMIN + "')";

    public static final String TOKEN_TYPE = "Bearer";
    public static final String BEARER_PREFIX = TOKEN_TYPE + " ";

    public static final String CLAIM_EMAIL = "email";
    public static final String CLAIM_ROLE = "role";

    public static final String JWT_PROPERTIES_PREFIX = "app.jwt";
}
