package com.bookstore.repository;

import com.bookstore.config.CartCacheProperties;
import com.bookstore.model.Cart;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.bson.types.ObjectId;
import org.springframework.dao.DataAccessException;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Component;

import java.util.Optional;

/**
 * Redis cache of each user's cart: the cart as JSON under {@code cart:<userId>}, expiring after
 * {@code app.cart-cache.ttl} without use.
 * <p>
 * MongoDB is the source of truth. {@code CartService} writes every change to MongoDB first and then puts the
 * saved cart here. A cached copy goes stale when MongoDB changes the cart directly (deleting a book removes it
 * from every cart); the cart's {@code @Version} then rejects the next save, and {@code CartService} reloads it.
 * <p>
 * Best effort: when Redis is unavailable or holds data that can't be read, a read is a miss and a write is
 * skipped, so carts keep working from MongoDB alone.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class CartCache {

    static final String KEY_PREFIX = "cart:";

    private final StringRedisTemplate redis;
    private final ObjectMapper objectMapper;
    private final CartCacheProperties properties;

    public Optional<Cart> get(ObjectId userId) {
        try {
            String json = redis.opsForValue().get(key(userId));
            if (json == null) {
                return Optional.empty();
            }
            // reading counts as use: keep an active cart cached
            redis.expire(key(userId), properties.ttl());
            return Optional.of(objectMapper.readValue(json, Cart.class));
        } catch (DataAccessException | JsonProcessingException e) {
            log.warn("Cart cache read failed for user {}; loading from MongoDB", userId, e);
            return Optional.empty();
        }
    }

    public void put(Cart cart) {
        try {
            redis.opsForValue().set(key(cart.getUserId()), objectMapper.writeValueAsString(cart), properties.ttl());
        } catch (DataAccessException | JsonProcessingException e) {
            log.warn("Cart cache write failed for user {}", cart.getUserId(), e);
            evict(cart.getUserId()); // don't leave an older copy behind
        }
    }

    public void evict(ObjectId userId) {
        try {
            redis.delete(key(userId));
        } catch (DataAccessException e) {
            log.warn("Cart cache eviction failed for user {}", userId, e);
        }
    }

    static String key(ObjectId userId) {
        return KEY_PREFIX + userId.toHexString();
    }
}
