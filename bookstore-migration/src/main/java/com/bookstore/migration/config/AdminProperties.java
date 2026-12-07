package com.bookstore.migration.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

/** Initial admin account, used only by the {@code seed-admin-user} change unit. */
@ConfigurationProperties("app.admin")
public record AdminProperties(String email, String password, String fullName) {
}
