package com.bookstore.model;

import lombok.AccessLevel;
import lombok.Getter;
import lombok.Setter;
import lombok.experimental.Accessors;
import org.bson.types.ObjectId;
import org.springframework.data.annotation.CreatedDate;
import org.springframework.data.annotation.Id;
import org.springframework.data.annotation.LastModifiedDate;
import org.springframework.data.annotation.Version;
import org.springframework.data.mongodb.core.mapping.Document;

import java.time.Instant;
import java.util.Locale;

@Document("categories")
@Getter
@Setter
@Accessors(chain = true)
public class Category {

    @Id
    private ObjectId id;

    private String name;

    /** Lower-cased name, used to enforce case-insensitive uniqueness. Derived from {@link #setName}. */
    @Setter(AccessLevel.NONE)
    private String normalizedName;

    private String description;

    @Version
    private Long version;

    @CreatedDate
    private Instant createdAt;

    @LastModifiedDate
    private Instant updatedAt;

    /** Also sets {@link #normalizedName}, so the normalized name can never drift from the name. */
    public Category setName(String name) {
        this.name = name;
        this.normalizedName = name == null ? null : normalize(name);
        return this;
    }

    /**
     * The form stored in {@link #normalizedName}; also used by partial updates and duplicate checks.
     * {@link Locale#ROOT} keeps the result the same whatever the server's locale is.
     */
    public static String normalize(String name) {
        return name.trim().toLowerCase(Locale.ROOT);
    }
}
