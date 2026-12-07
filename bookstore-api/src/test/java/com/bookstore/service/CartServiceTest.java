package com.bookstore.service;

import com.bookstore.dto.CartDtos.AddCartItemRequest;
import com.bookstore.dto.CartDtos.CartResponse;
import com.bookstore.dto.CartDtos.UpdateCartItemRequest;
import com.bookstore.exception.ConflictException;
import com.bookstore.exception.ResourceNotFoundException;
import com.bookstore.model.Book;
import com.bookstore.model.Cart;
import com.bookstore.model.CartItem;
import com.bookstore.repository.BookRepository;
import com.bookstore.repository.CartRepository;
import org.bson.types.ObjectId;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.dao.OptimisticLockingFailureException;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.Spy;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class CartServiceTest {

    static final ObjectId B1 = new ObjectId();
    static final ObjectId U1 = new ObjectId();
    static final ObjectId UNKNOWN = new ObjectId();

    @Mock CartRepository cartRepository;
    @Mock BookRepository bookRepository;
    @Spy InMemoryCartCache cartCache = new InMemoryCartCache();
    @InjectMocks CartService cartService;

    Book book;
    Cart cart;

    @BeforeEach
    void setUp() {
        book = new Book();
        book.setId(B1);
        book.setTitle("Dune");
        book.setPrice(new BigDecimal("9.99"));
        book.setStock(3);
        cart = new Cart(U1);
        lenient().when(cartRepository.findByUserId(U1)).thenReturn(Optional.of(cart));
        lenient().when(cartRepository.save(any())).thenAnswer(invocation -> invocation.getArgument(0));
        lenient().when(bookRepository.findById(B1)).thenReturn(Optional.of(book));
        lenient().when(bookRepository.findAllById(any())).thenReturn(List.of(book));
    }

    @Test
    void addingSameBookTwice_accumulatesQuantity_andComputesTotals() {
        cartService.addItem(U1, new AddCartItemRequest(B1, 1));
        CartResponse response = cartService.addItem(U1, new AddCartItemRequest(B1, 2));

        assertThat(cart.getItems()).hasSize(1);
        assertThat(response.totalItems()).isEqualTo(3);
        assertThat(response.totalAmount()).isEqualByComparingTo("29.97");
    }

    @Test
    void cannotAddMoreThanStock() {
        assertThatThrownBy(() -> cartService.addItem(U1, new AddCartItemRequest(B1, 4)))
                .isInstanceOf(ConflictException.class).hasMessageContaining("3 copies");
    }

    @Test
    void updatingItemNotInCart_is404() {
        assertThatThrownBy(() -> cartService.updateItem(U1, B1, new UpdateCartItemRequest(1)))
                .isInstanceOf(ResourceNotFoundException.class);
    }

    @Test
    void updateAndRemove() {
        cart.getItems().add(new CartItem(B1, 1));

        assertThat(cartService.updateItem(U1, B1, new UpdateCartItemRequest(2)).totalItems()).isEqualTo(2);
        assertThat(cartService.removeItem(U1, B1).items()).isEmpty();
    }

    @Test
    void addingUnknownBook_is404() {
        when(bookRepository.findById(UNKNOWN)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> cartService.addItem(U1, new AddCartItemRequest(UNKNOWN, 1)))
                .isInstanceOf(ResourceNotFoundException.class);
    }

    @Test
    void cartIsLoadedOnce_thenServedFromTheCache() {
        cartService.getCart(U1);
        cartService.addItem(U1, new AddCartItemRequest(B1, 1));
        cartService.getCart(U1);

        verify(cartRepository, times(1)).findByUserId(U1);
        assertThat(cartCache.get(U1)).containsSame(cart);
    }

    @Test
    void eachUserHasTheirOwnCachedCart() {
        cartService.getCart(U1);
        ObjectId otherUser = new ObjectId();
        Cart otherCart = new Cart(otherUser);
        when(cartRepository.findByUserId(otherUser)).thenReturn(Optional.of(otherCart));

        cartService.getCart(otherUser);

        assertThat(cartCache.get(U1)).containsSame(cart);
        assertThat(cartCache.get(otherUser)).containsSame(otherCart);
    }

    @Test
    void staleCachedCopy_isReloadedFromMongo_andTheChangeRetried() {
        cartService.getCart(U1); // cache the current copy
        Cart fresh = new Cart(U1);
        fresh.getItems().add(new CartItem(B1, 1)); // changed in MongoDB, e.g. by a book deletion
        when(cartRepository.save(cart)).thenThrow(new OptimisticLockingFailureException("stale"));
        when(cartRepository.findByUserId(U1)).thenReturn(Optional.of(fresh));

        CartResponse response = cartService.addItem(U1, new AddCartItemRequest(B1, 1));

        assertThat(response.totalItems()).isEqualTo(2);
        assertThat(cartCache.get(U1)).containsSame(fresh);
    }

    @Test
    void failedChange_evictsTheCachedCopy() {
        cartService.getCart(U1);

        assertThatThrownBy(() -> cartService.addItem(U1, new AddCartItemRequest(B1, 4)))
                .isInstanceOf(ConflictException.class);
        assertThat(cartCache.get(U1)).isEmpty();
    }
}
