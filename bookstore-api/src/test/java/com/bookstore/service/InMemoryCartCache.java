package com.bookstore.service;

import com.bookstore.model.Cart;
import com.bookstore.repository.CartCache;
import org.bson.types.ObjectId;

import java.util.HashMap;
import java.util.Map;
import java.util.Optional;

/** {@link CartCache} backed by a map, for unit tests without Redis. */
class InMemoryCartCache extends CartCache {

    private final Map<ObjectId, Cart> carts = new HashMap<>();

    InMemoryCartCache() {
        super(null, null, null);
    }

    @Override
    public Optional<Cart> get(ObjectId userId) {
        return Optional.ofNullable(carts.get(userId));
    }

    @Override
    public void put(Cart cart) {
        carts.put(cart.getUserId(), cart);
    }

    @Override
    public void evict(ObjectId userId) {
        carts.remove(userId);
    }
}
