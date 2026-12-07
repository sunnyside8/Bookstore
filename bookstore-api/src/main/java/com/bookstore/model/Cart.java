package com.bookstore.model;

import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import lombok.experimental.Accessors;
import org.bson.types.ObjectId;
import org.springframework.data.annotation.Id;
import org.springframework.data.annotation.LastModifiedDate;
import org.springframework.data.annotation.Version;
import org.springframework.data.mongodb.core.mapping.Document;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Optional;

@Document("carts")
@Getter
@Setter
@Accessors(chain = true)
@NoArgsConstructor
public class Cart {

    @Id
    private ObjectId id;

    private ObjectId userId;

    private List<CartItem> items = new ArrayList<>();

    @Version
    private Long version;

    @LastModifiedDate
    private Instant updatedAt;

    public Cart(ObjectId userId) {
        this.userId = Objects.requireNonNull(userId, "userId");
    }

    public Optional<CartItem> findItem(ObjectId bookId) {
        return items.stream().filter(item -> item.getBookId().equals(bookId)).findFirst();
    }

    public boolean removeItem(ObjectId bookId) {
        return items.removeIf(item -> item.getBookId().equals(bookId));
    }
}
