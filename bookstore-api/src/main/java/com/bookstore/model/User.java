package com.bookstore.model;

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

@Document("users")
@Getter
@Setter
@Accessors(chain = true)
public class User {

    @Id
    private ObjectId id;

    private String email;
    private String password;
    private String fullName;
    private String phone;
    private String address;
    private Role role = Role.USER;

    /** When the password was last changed. */
    private Instant passwordChangedAt;

    /**
     * Copied into every token as the {@code tv} claim; a token is accepted only while it matches. Incremented on
     * password change, which revokes every token issued before it, however close in time.
     */
    private int tokenVersion;

    @Version
    private Long version;

    @CreatedDate
    private Instant createdAt;

    @LastModifiedDate
    private Instant updatedAt;
}
