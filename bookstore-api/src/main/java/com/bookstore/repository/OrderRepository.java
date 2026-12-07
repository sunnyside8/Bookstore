package com.bookstore.repository;

import com.bookstore.model.Order;
import com.bookstore.model.OrderStatus;
import org.bson.types.ObjectId;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.stereotype.Repository;

import static org.springframework.data.mongodb.core.query.Criteria.where;
import static org.springframework.data.mongodb.core.query.Query.query;

@Repository
public class OrderRepository extends AbstractMongoRepository<Order> {

    public OrderRepository(MongoTemplate mongoTemplate) {
        super(mongoTemplate, Order.class);
    }

    public Page<Order> findByUserId(ObjectId userId, Pageable pageable) {
        return page(query(where("userId").is(userId)), pageable);
    }

    public Page<Order> findByStatus(OrderStatus status, Pageable pageable) {
        return page(query(where("status").is(status)), pageable);
    }

    public Page<Order> findByUserIdAndStatus(ObjectId userId, OrderStatus status, Pageable pageable) {
        return page(query(where("userId").is(userId).and("status").is(status)), pageable);
    }
}
