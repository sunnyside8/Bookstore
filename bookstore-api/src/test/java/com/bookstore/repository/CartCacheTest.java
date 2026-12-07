package com.bookstore.repository;

import com.bookstore.config.CartCacheProperties;
import com.bookstore.model.Cart;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.bson.types.ObjectId;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.redis.RedisConnectionFailureException;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.ValueOperations;

import java.time.Duration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/** The cache must never break the cart: Redis failures and unreadable entries fall back to MongoDB. */
@ExtendWith(MockitoExtension.class)
class CartCacheTest {

    static final ObjectId USER = new ObjectId();

    @Mock StringRedisTemplate redis;
    @Mock ValueOperations<String, String> values;
    CartCache cache;

    @BeforeEach
    void setUp() {
        when(redis.opsForValue()).thenReturn(values);
        cache = new CartCache(redis, new ObjectMapper(), new CartCacheProperties(Duration.ofMinutes(30)));
    }

    @Test
    void redisDown_readIsAMiss() {
        when(values.get(anyString())).thenThrow(new RedisConnectionFailureException("down"));

        assertThat(cache.get(USER)).isEmpty();
    }

    @Test
    void unreadableEntry_readIsAMiss() {
        when(values.get(CartCache.key(USER))).thenReturn("{not json");

        assertThat(cache.get(USER)).isEmpty();
    }

    @Test
    void redisDown_writeDoesNotFail() {
        org.mockito.Mockito.doThrow(new RedisConnectionFailureException("down"))
                .when(values).set(anyString(), anyString(), any(Duration.class));
        when(redis.delete(anyString())).thenThrow(new RedisConnectionFailureException("down"));

        assertThatCode(() -> cache.put(new Cart(USER))).doesNotThrowAnyException();
        verify(redis).delete(CartCache.key(USER)); // tried to drop the older copy
    }
}
