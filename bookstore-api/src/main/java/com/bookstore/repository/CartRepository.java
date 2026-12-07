package com.bookstore.repository;

import com.bookstore.model.Cart;
import org.bson.Document;
import org.bson.types.ObjectId;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Update;
import org.springframework.stereotype.Repository;

import java.util.Optional;

import static org.springframework.data.mongodb.core.query.Criteria.where;
import static org.springframework.data.mongodb.core.query.Query.query;

@Repository
public class CartRepository extends AbstractMongoRepository<Cart> {

    public CartRepository(MongoTemplate mongoTemplate) {
        super(mongoTemplate, Cart.class);
    }

    public Optional<Cart> findByUserId(ObjectId userId) {
        return findOne(query(where("userId").is(userId)));
    }

    /** Removes a book from every cart (called when the book is deleted), in one multi-document update. */
    public void removeBookFromAllCarts(ObjectId bookId) {
        Update update = new Update().pull("items", new Document("bookId", bookId)).inc("version", 1);
        mongoTemplate.updateMulti(query(where("items.bookId").is(bookId)), update, Cart.class);
    }
}
