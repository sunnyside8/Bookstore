package com.bookstore.service;

import com.bookstore.constants.ErrorMessages;
import com.bookstore.dto.OrderDtos.OrderResponse;
import com.bookstore.dto.OrderDtos.PlaceOrderRequest;
import com.bookstore.dto.PageResponse;
import com.bookstore.exception.BadRequestException;
import com.bookstore.exception.ConflictException;
import com.bookstore.exception.ResourceNotFoundException;
import com.bookstore.model.Book;
import com.bookstore.model.Cart;
import com.bookstore.model.CartItem;
import com.bookstore.model.Order;
import com.bookstore.messaging.OrderStatusChangedEvent;
import com.bookstore.model.OrderItem;
import com.bookstore.model.OrderStatus;
import com.bookstore.model.OrderStatusChange;
import com.bookstore.model.User;
import com.bookstore.repository.BookRepository;
import com.bookstore.repository.OrderRepository;
import com.bookstore.repository.UserRepository;
import com.bookstore.security.AppUserDetails;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.bson.types.ObjectId;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * Order placement without multi-document transactions (which would require a MongoDB replica set):
 * each book's stock is decremented with an atomic conditional update ({@code stock >= qty}), and if any
 * line fails the decrements already applied are rolled back before the error is returned.
 */
@Service
@RequiredArgsConstructor
@Slf4j
public class OrderService {

    private final OrderRepository orderRepository;
    private final BookRepository bookRepository;
    private final UserRepository userRepository;
    private final CartService cartService;
    private final Clock clock;

    public OrderResponse placeOrder(ObjectId userId, PlaceOrderRequest request) {
        Cart cart = cartService.loadForCheckout(userId);
        if (cart.getItems().isEmpty()) {
            throw new BadRequestException(ErrorMessages.CART_EMPTY);
        }
        String shippingAddress = resolveShippingAddress(userId, request);

        Map<ObjectId, Book> books = bookRepository.findAllById(
                        cart.getItems().stream().map(CartItem::getBookId).toList())
                .stream().collect(Collectors.toMap(Book::getId, Function.identity()));

        List<OrderItem> orderItems = new ArrayList<>();
        for (CartItem item : cart.getItems()) {
            Book book = books.get(item.getBookId());
            if (book == null) {
                throw new ConflictException(String.format(ErrorMessages.BOOK_NO_LONGER_AVAILABLE, item.getBookId()));
            }
            orderItems.add(new OrderItem(book.getId(), book.getTitle(), book.getAuthor(), book.getPrice(),
                    item.getQuantity()));
        }

        // Claim the cart first. Clearing it is version-checked, so a concurrent checkout of the same cart
        // fails here with an optimistic-lock conflict instead of producing a second order.
        List<CartItem> cartItems = List.copyOf(cart.getItems());
        cart.getItems().clear();
        cart = cartService.save(cart);

        Order order;
        try {
            reserveStock(orderItems);
            try {
                order = orderRepository.save(newOrder(userId, orderItems, shippingAddress, clock.instant()));
            } catch (RuntimeException e) {
                releaseStock(orderItems);
                throw e;
            }
        } catch (RuntimeException e) {
            restoreCart(cart, cartItems);
            throw e;
        }
        return OrderResponse.from(order);
    }

    private static Order newOrder(ObjectId userId, List<OrderItem> items, String shippingAddress, Instant now) {
        Order order = new Order()
                .setUserId(userId)
                .setItems(items)
                .setTotalAmount(items.stream().map(OrderItem::getSubtotal).reduce(BigDecimal.ZERO, BigDecimal::add))
                .setShippingAddress(shippingAddress)
                .setStatus(OrderStatus.PENDING)
                .setStatusOccurredAt(now);
        order.getStatusHistory().add(OrderStatusChange.builder()
                .status(OrderStatus.PENDING).occurredAt(now).source(OrderStatusChange.SOURCE_CUSTOMER).build());
        return order;
    }

    private void restoreCart(Cart cart, List<CartItem> items) {
        try {
            cart.getItems().addAll(items);
            cartService.save(cart);
        } catch (RuntimeException e) {
            log.warn("Could not restore cart for user {} after failed checkout", cart.getUserId(), e);
        }
    }

    public PageResponse<OrderResponse> findForUser(ObjectId userId, OrderStatus status, Pageable pageable) {
        var page = status == null
                ? orderRepository.findByUserId(userId, pageable)
                : orderRepository.findByUserIdAndStatus(userId, status, pageable);
        return PageResponse.of(page, OrderResponse::from);
    }

    public PageResponse<OrderResponse> findAll(OrderStatus status, ObjectId userId, Pageable pageable) {
        if (userId != null) {
            return findForUser(userId, status, pageable);
        }
        var page = status == null ? orderRepository.findAll(pageable) : orderRepository.findByStatus(status, pageable);
        return PageResponse.of(page, OrderResponse::from);
    }

    /** Users can only see their own orders; admins can see any. Others' orders look like 404, not 403. */
    public OrderResponse findById(ObjectId orderId, AppUserDetails requester) {
        return OrderResponse.from(loadVisible(orderId, requester));
    }

    /** A user may cancel their own order while it is still PENDING. */
    public OrderResponse cancelByUser(ObjectId orderId, AppUserDetails requester) {
        Order order = loadVisible(orderId, requester);
        if (order.getStatus() != OrderStatus.PENDING) {
            throw new ConflictException(String.format(ErrorMessages.ONLY_PENDING_CANCELLABLE, order.getStatus()));
        }
        return OrderResponse.from(transition(order, OrderStatusChange.builder()
                .status(OrderStatus.CANCELLED).occurredAt(clock.instant()).source(OrderStatusChange.SOURCE_CUSTOMER)
                .build()));
    }

    public OrderResponse updateStatus(ObjectId orderId, OrderStatus target) {
        Order order = orderRepository.findById(orderId)
                .orElseThrow(() -> ResourceNotFoundException.of("Order", orderId));
        return OrderResponse.from(transition(order, OrderStatusChange.builder()
                .status(target).occurredAt(clock.instant()).source(OrderStatusChange.SOURCE_ADMIN).build()));
    }

    /**
     * Applies a status change reported by another system through Kafka ({@code OrderStatusEventListener}).
     * Events of one order can arrive out of order (e.g. the courier's DELIVERED before the warehouse's SHIPPED).
     * The order stores when its current status happened ({@code statusOccurredAt}), and an event that happened
     * before that never changes the status, so a late event can't roll the order back:
     * <ul>
     *   <li>{@code eventId} already in the history: delivered twice, ignored.</li>
     *   <li>{@code occurredAt} before the order's {@code statusOccurredAt}: a late event. Kept in the history as
     *       {@code late}; the status doesn't change, and its tracking number and carrier fill in only what the
     *       order is missing.</li>
     *   <li>Same status as the order's: kept in the history; tracking number and carrier are updated.</li>
     *   <li>Status is ahead of the order's ({@link OrderStatus#canReach}), even by more than one step
     *       (PENDING → DELIVERED): the order moves to it and {@code statusOccurredAt} becomes the event's.</li>
     *   <li>Anything else (e.g. SHIPPED for a CANCELLED order) throws {@link ConflictException} and the event
     *       goes to the dead-letter topic.</li>
     * </ul>
     * The order is saved with its {@code @Version}: if it changed in the database since it was read, the save
     * fails, the event is retried and these checks run again against the stored order.
     *
     * <h4>Why it works this way</h4>
     * Status events come from more than one system (warehouse, courier), so Kafka's per-key ordering doesn't
     * guarantee they arrive in the order they happened: the courier's DELIVERED can arrive before the
     * warehouse's SHIPPED. Arrival order therefore can't decide the status; the time the change happened
     * ({@code occurredAt}, required in every event) does. Keeping the newest status means:
     * <ul>
     *   <li><b>No rollback.</b> An older event can never move an order back (e.g. a late SHIPPED turning a
     *       DELIVERED order back into SHIPPED).</li>
     *   <li><b>No lost information.</b> A late event is still stored in the history, and its tracking number
     *       and carrier are used if the order doesn't have them yet, because a late SHIPPED is often the only
     *       event that carries them.</li>
     *   <li><b>No waiting.</b> A newer status is applied even if a step in between hasn't arrived
     *       (DELIVERED implies SHIPPED). Holding the event back until the missing one arrives would stop
     *       every other event on the same partition, and would wait forever if the missing event never comes.</li>
     *   <li><b>Real conflicts reach a person.</b> A newer event the table doesn't allow (SHIPPED after
     *       CANCELLED) means the systems disagree; it goes to the dead-letter topic instead of being guessed.</li>
     * </ul>
     * This relies on the senders' clocks being roughly correct: a sender whose clock runs behind has its
     * events treated as late.
     */
    public void applyStatusEvent(OrderStatusChangedEvent event) {
        Order order = orderRepository.findById(event.orderId())
                .orElseThrow(() -> ResourceNotFoundException.of("Order", event.orderId()));
        if (order.getStatusHistory().stream().anyMatch(change -> event.eventId().equals(change.getEventId()))) {
            log.info("Order status event {} was already applied to order {}; ignoring it", event.eventId(), order.getId());
            return;
        }
        OrderStatusChange.OrderStatusChangeBuilder change = OrderStatusChange.builder()
                .status(event.status())
                .occurredAt(event.occurredAt())
                .source(StringUtils.hasText(event.source()) ? event.source() : OrderStatusChangedEvent.DEFAULT_SOURCE)
                .trackingNumber(event.trackingNumber())
                .carrier(event.carrier())
                .note(event.note())
                .eventId(event.eventId());
        OrderStatus current = order.getStatus();

        if (event.occurredAt().isBefore(statusOccurredAt(order))) {
            record(order, change.late(true).build(), true);
            log.info("Order {} is {} since {}; recorded late {} event {} from {}", order.getId(), current,
                    statusOccurredAt(order), event.status(), event.eventId(), event.occurredAt());
        } else if (current == event.status()) {
            record(order, change.build(), false);
            log.info("Order {} is already {}; recorded event {}", order.getId(), current, event.eventId());
        } else if (current.canReach(event.status())) {
            apply(order, change.build());
            log.info("Order {} is now {} (event {})", order.getId(), event.status(), event.eventId());
        } else {
            throw new ConflictException(String.format(ErrorMessages.INVALID_STATUS_TRANSITION, current, event.status()));
        }
    }

    /** Customer and admin changes: one step at a time ({@link OrderStatus#canTransitionTo}). */
    private Order transition(Order order, OrderStatusChange change) {
        if (!order.getStatus().canTransitionTo(change.getStatus())) {
            throw new ConflictException(
                    String.format(ErrorMessages.INVALID_STATUS_TRANSITION, order.getStatus(), change.getStatus()));
        }
        return apply(order, change);
    }

    /** Sets the status, records the change and saves the order; a cancelled order's stock is put back. */
    private Order apply(Order order, OrderStatusChange change) {
        order.setStatus(change.getStatus()).setStatusOccurredAt(change.getOccurredAt());
        // @Version makes a concurrent double-cancel fail instead of restoring stock twice
        Order saved = record(order, change, false);
        if (change.getStatus() == OrderStatus.CANCELLED) {
            releaseStock(saved.getItems());
        }
        return saved;
    }

    /**
     * Adds the change to the history (ordered by {@code occurredAt}) and saves the order. Tracking number and
     * carrier are copied to the order when sent; with {@code fillOnly}, only where the order has none yet.
     */
    private Order record(Order order, OrderStatusChange change, boolean fillOnly) {
        order.getStatusHistory().add(change);
        order.getStatusHistory().sort(Comparator.comparing(OrderStatusChange::getOccurredAt));
        if (StringUtils.hasText(change.getTrackingNumber()) && !(fillOnly && order.getTrackingNumber() != null)) {
            order.setTrackingNumber(change.getTrackingNumber());
        }
        if (StringUtils.hasText(change.getCarrier()) && !(fillOnly && order.getCarrier() != null)) {
            order.setCarrier(change.getCarrier());
        }
        return orderRepository.save(order);
    }

    private static Instant statusOccurredAt(Order order) {
        return order.getStatusOccurredAt() != null ? order.getStatusOccurredAt() : order.getCreatedAt();
    }

    private void reserveStock(List<OrderItem> items) {
        List<OrderItem> reserved = new ArrayList<>();
        for (OrderItem item : items) {
            if (!bookRepository.decrementStock(item.getBookId(), item.getQuantity())) {
                releaseStock(reserved);
                throw new ConflictException(String.format(ErrorMessages.INSUFFICIENT_STOCK, item.getTitle()));
            }
            reserved.add(item);
        }
    }

    private void releaseStock(List<OrderItem> items) {
        items.forEach(item -> {
            try {
                bookRepository.incrementStock(item.getBookId(), item.getQuantity());
            } catch (RuntimeException e) {
                log.error("Failed to restore {} units of stock for book {}", item.getQuantity(), item.getBookId(), e);
            }
        });
    }

    private Order loadVisible(ObjectId orderId, AppUserDetails requester) {
        return orderRepository.findById(orderId)
                .filter(order -> requester.isAdmin() || order.getUserId().equals(requester.id()))
                .orElseThrow(() -> ResourceNotFoundException.of("Order", orderId));
    }

    private String resolveShippingAddress(ObjectId userId, PlaceOrderRequest request) {
        if (request != null && StringUtils.hasText(request.shippingAddress())) {
            return request.shippingAddress().trim();
        }
        return userRepository.findById(userId)
                .map(User::getAddress)
                .filter(StringUtils::hasText)
                .orElseThrow(() -> new BadRequestException(
                        "No shipping address: provide one in the request or set it on your profile"));
    }
}
