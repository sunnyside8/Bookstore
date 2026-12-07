package com.bookstore.config;

import jakarta.validation.constraints.NotNull;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

import java.time.Duration;

/** @param ttl how long a cart stays cached in Redis after it was last read or written */
@Validated
@ConfigurationProperties("app.cart-cache")
public record CartCacheProperties(@NotNull Duration ttl) {
}
