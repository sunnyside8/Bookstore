package com.bookstore.service;

import com.bookstore.constants.ErrorMessages;
import com.bookstore.dto.CartDtos.AddCartItemRequest;
import com.bookstore.dto.CartDtos.CartItemResponse;
import com.bookstore.dto.CartDtos.CartResponse;
import com.bookstore.dto.CartDtos.UpdateCartItemRequest;
import com.bookstore.exception.ConflictException;
import com.bookstore.exception.ResourceNotFoundException;
import com.bookstore.model.Book;
import com.bookstore.model.Cart;
import com.bookstore.model.CartItem;
import com.bookstore.repository.BookRepository;
import com.bookstore.repository.CartCache;
import com.bookstore.repository.CartRepository;
import lombok.RequiredArgsConstructor;
import org.bson.types.ObjectId;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.stream.Collectors;

import static com.bookstore.dto.CartDtos.MAX_QUANTITY_PER_ITEM;

@Service
@RequiredArgsConstructor
public class CartService {

    private final CartRepository cartRepository;
    private final BookRepository bookRepository;
    private final CartCache cartCache;

    public CartResponse getCart(ObjectId userId) {
        return toResponse(getOrCreate(userId));
    }

    public CartResponse addItem(ObjectId userId, AddCartItemRequest request) {
        Book book = loadBook(request.bookId());
        return toResponse(update(userId, cart -> {
            int newQuantity = cart.findItem(book.getId()).map(CartItem::getQuantity).orElse(0) + request.quantity();
            setQuantity(cart, book, newQuantity);
        }));
    }

    public CartResponse updateItem(ObjectId userId, ObjectId bookId, UpdateCartItemRequest request) {
        return toResponse(update(userId, cart -> {
            if (cart.findItem(bookId).isEmpty()) {
                throw ResourceNotFoundException.of("Cart item", bookId);
            }
            setQuantity(cart, loadBook(bookId), request.quantity());
        }));
    }

    public CartResponse removeItem(ObjectId userId, ObjectId bookId) {
        return toResponse(update(userId, cart -> {
            if (!cart.removeItem(bookId)) {
                throw ResourceNotFoundException.of("Cart item", bookId);
            }
        }));
    }

    public CartResponse clear(ObjectId userId) {
        return toResponse(update(userId, cart -> cart.getItems().clear()));
    }

    // --- used by OrderService ---

    /**
     * The user's cart read from MongoDB (created if missing), skipping the cache; the cache is refreshed with it.
     * Checkout must see what MongoDB holds: a cached copy can still list a book an admin has since deleted.
     */
    Cart loadForCheckout(ObjectId userId) {
        return loadOrCreate(userId);
    }

    /** Writes through to MongoDB and caches the saved cart; a failed save evicts the cached copy. */
    Cart save(Cart cart) {
        try {
            Cart saved = cartRepository.save(cart);
            cartCache.put(saved);
            return saved;
        } catch (RuntimeException e) {
            cartCache.evict(cart.getUserId());
            throw e;
        }
    }

    /** The user's cart from the Redis cache, or from MongoDB (created if missing), which is then cached. */
    private Cart getOrCreate(ObjectId userId) {
        return cartCache.get(userId).orElseGet(() -> loadOrCreate(userId));
    }

    /**
     * Applies {@code change} to the cart and saves it. If the cached copy turns out to be stale (the
     * optimistic lock rejects the save), the change is applied once more to a fresh copy from MongoDB.
     */
    private Cart update(ObjectId userId, Consumer<Cart> change) {
        try {
            return applyAndSave(getOrCreate(userId), change);
        } catch (OptimisticLockingFailureException staleCopy) {
            return applyAndSave(loadOrCreate(userId), change);
        }
    }

    private Cart applyAndSave(Cart cart, Consumer<Cart> change) {
        try {
            change.accept(cart);
        } catch (RuntimeException e) {
            cartCache.evict(cart.getUserId()); // don't keep a copy a failed change may have touched
            throw e;
        }
        return save(cart);
    }

    private Cart loadOrCreate(ObjectId userId) {
        Cart cart = cartRepository.findByUserId(userId).orElseGet(() -> {
            try {
                return cartRepository.save(new Cart(userId));
            } catch (DuplicateKeyException e) {
                return cartRepository.findByUserId(userId).orElseThrow(); // created concurrently
            }
        });
        cartCache.put(cart);
        return cart;
    }

    private void setQuantity(Cart cart, Book book, int quantity) {
        if (quantity > MAX_QUANTITY_PER_ITEM) {
            throw new ConflictException(String.format(ErrorMessages.MAX_QUANTITY_EXCEEDED, MAX_QUANTITY_PER_ITEM));
        }
        if (quantity > book.getStock()) {
            throw new ConflictException(String.format(ErrorMessages.NOT_ENOUGH_STOCK, book.getStock(), book.getTitle()));
        }
        cart.findItem(book.getId()).ifPresentOrElse(
                item -> item.setQuantity(quantity),
                () -> cart.getItems().add(new CartItem(book.getId(), quantity)));
    }

    private Book loadBook(ObjectId bookId) {
        return bookRepository.findById(bookId).orElseThrow(() -> ResourceNotFoundException.of("Book", bookId));
    }

    /** Prices and titles are read live from the catalogue; the cart only stores book ids and quantities. */
    private CartResponse toResponse(Cart cart) {
        Map<ObjectId, Book> books = bookRepository.findAllById(
                        cart.getItems().stream().map(CartItem::getBookId).toList())
                .stream().collect(Collectors.toMap(Book::getId, Function.identity()));

        List<CartItemResponse> items = cart.getItems().stream()
                .filter(item -> books.containsKey(item.getBookId())) // skip books deleted after they were added
                .map(item -> toItemResponse(books.get(item.getBookId()), item.getQuantity()))
                .toList();
        int totalItems = items.stream().mapToInt(CartItemResponse::quantity).sum();
        BigDecimal total = items.stream().map(CartItemResponse::subtotal).reduce(BigDecimal.ZERO, BigDecimal::add);
        return new CartResponse(items, totalItems, total);
    }

    private static CartItemResponse toItemResponse(Book book, int quantity) {
        BigDecimal subtotal = book.getPrice().multiply(BigDecimal.valueOf(quantity));
        return new CartItemResponse(book.getId(), book.getTitle(), book.getAuthor(), book.getCoverImageUrl(),
                book.getPrice(), quantity, book.getStock(), subtotal);
    }
}
