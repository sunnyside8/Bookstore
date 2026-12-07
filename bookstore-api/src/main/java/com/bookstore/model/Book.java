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
import org.springframework.data.mongodb.core.mapping.Field;
import org.springframework.data.mongodb.core.mapping.FieldType;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.Locale;

@Document("books")
@Getter
@Setter
@Accessors(chain = true)
public class Book {

    @Id
    private ObjectId id;

    private String title;
    private String author;

    /**
     * Lower-cased, trimmed title and author. Together with {@link #releaseDate} they carry a unique index, so
     * the same edition of a book can't be added twice, ignoring case. Derived from {@link #setTitle} and
     * {@link #setAuthor}.
     */
    @Setter(AccessLevel.NONE)
    private String normalizedTitle;

    @Setter(AccessLevel.NONE)
    private String normalizedAuthor;

    private String description;

    /** Tells editions apart: the same title and author may appear once per release date. Stored as UTC midnight. */
    private LocalDate releaseDate;

    /** Stored as Decimal128 so that sorting and range queries are numeric. */
    @Field(targetType = FieldType.DECIMAL128)
    private BigDecimal price;

    private int stock;
    private ObjectId categoryId;
    private String coverImageUrl;

    @Version
    private Long version;

    @CreatedDate
    private Instant createdAt;

    @LastModifiedDate
    private Instant updatedAt;

    /** Also sets {@link #normalizedTitle}, so it can never drift from the title. */
    public Book setTitle(String title) {
        this.title = title;
        this.normalizedTitle = title == null ? null : normalize(title);
        return this;
    }

    /** Also sets {@link #normalizedAuthor}, so it can never drift from the author. */
    public Book setAuthor(String author) {
        this.author = author;
        this.normalizedAuthor = author == null ? null : normalize(author);
        return this;
    }

    /**
     * The form stored in {@link #normalizedTitle} and {@link #normalizedAuthor}; also used by partial updates
     * and duplicate checks. {@link Locale#ROOT} keeps the result the same whatever the server's locale is.
     */
    public static String normalize(String text) {
        return text.trim().toLowerCase(Locale.ROOT);
    }
}
