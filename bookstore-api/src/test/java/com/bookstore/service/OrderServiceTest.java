package com.bookstore.service;

import com.bookstore.dto.OrderDtos.OrderResponse;
import com.bookstore.dto.OrderDtos.PlaceOrderRequest;
import com.bookstore.exception.BadRequestException;
import com.bookstore.exception.ConflictException;
import com.bookstore.exception.ResourceNotFoundException;
import com.bookstore.model.Book;
import com.bookstore.model.Cart;
import com.bookstore.model.CartItem;
import com.bookstore.messaging.OrderStatusChangedEvent;
import com.bookstore.model.Order;
import com.bookstore.model.OrderItem;
import com.bookstore.model.OrderStatus;
import com.bookstore.model.OrderStatusChange;
import com.bookstore.model.Role;
import com.bookstore.repository.BookRepository;
import com.bookstore.repository.OrderRepository;
import com.bookstore.repository.UserRepository;
import com.bookstore.security.AppUserDetails;
import org.bson.types.ObjectId;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.Spy;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class OrderServiceTest {

    static final ObjectId B1 = new ObjectId();
    static final ObjectId B2 = new ObjectId();
    static final ObjectId U1 = new ObjectId();
    static final ObjectId O1 = new ObjectId();
    static final Instant PLACED_AT = Instant.parse("2026-12-08T08:00:00Z");
    static final Instant AT_10 = Instant.parse("2026-12-08T10:00:00Z");
    static final Instant AT_12 = Instant.parse("2026-12-08T12:00:00Z");
    static final ObjectId C1 = new ObjectId();
    static final ObjectId OTHER_USER = new ObjectId();
    static final ObjectId ADMIN_ID = new ObjectId();

    @Mock OrderRepository orderRepository;
    @Mock BookRepository bookRepository;
    @Mock UserRepository userRepository;
    @Mock CartService cartService;
    @Spy Clock clock = Clock.fixed(Instant.parse("2026-12-08T10:00:00Z"), ZoneOffset.UTC);
    @InjectMocks OrderService orderService;

    Book dune;
    Book emma;
    Cart cart;

    @BeforeEach
    void setUp() {
        dune = book(B1, "Dune", "10.50", 5);
        emma = book(B2, "Emma", "7.25", 1);
        cart = new Cart(U1);
        cart.getItems().add(new CartItem(B1, 2));
        cart.getItems().add(new CartItem(B2, 1));
    }

    @Test
    void placeOrder_deductsStock_snapshotsPrices_andClearsCart() {
        when(cartService.loadForCheckout(U1)).thenReturn(cart);
        when(cartService.save(any())).thenAnswer(invocation -> invocation.getArgument(0));
        when(bookRepository.findAllById(any())).thenReturn(List.of(dune, emma));
        when(bookRepository.decrementStock(any(ObjectId.class), anyInt())).thenReturn(true);
        when(orderRepository.save(any())).thenAnswer(invocation -> invocation.getArgument(0));

        OrderResponse order = orderService.placeOrder(U1, new PlaceOrderRequest("1 Main St"));

        assertThat(order.status()).isEqualTo(OrderStatus.PENDING);
        assertThat(order.totalAmount()).isEqualByComparingTo("28.25");
        assertThat(order.items()).extracting("title").containsExactly("Dune", "Emma");
        assertThat(order.shippingAddress()).isEqualTo("1 Main St");
        verify(bookRepository).decrementStock(B1, 2);
        verify(bookRepository).decrementStock(B2, 1);
        assertThat(cart.getItems()).isEmpty();
    }

    @Test
    void placeOrder_withEmptyCart_isRejected() {
        when(cartService.loadForCheckout(U1)).thenReturn(new Cart(U1));

        assertThatThrownBy(() -> orderService.placeOrder(U1, null))
                .isInstanceOf(BadRequestException.class).hasMessageContaining("empty");
        verify(orderRepository, never()).save(any());
    }

    @Test
    void placeOrder_withInsufficientStock_rollsBackEarlierDecrements_andRestoresCart() {
        when(cartService.loadForCheckout(U1)).thenReturn(cart);
        when(cartService.save(any())).thenAnswer(invocation -> invocation.getArgument(0));
        when(bookRepository.findAllById(any())).thenReturn(List.of(dune, emma));
        when(bookRepository.decrementStock(B1, 2)).thenReturn(true);
        when(bookRepository.decrementStock(B2, 1)).thenReturn(false);

        assertThatThrownBy(() -> orderService.placeOrder(U1, new PlaceOrderRequest("addr")))
                .isInstanceOf(ConflictException.class).hasMessageContaining("Emma");

        verify(bookRepository).incrementStock(B1, 2);
        verify(bookRepository, never()).incrementStock(B2, 1);
        verify(orderRepository, never()).save(any());
        assertThat(cart.getItems()).extracting(CartItem::getBookId).containsExactly(B1, B2);
    }

    @Test
    void placeOrder_whenSavingTheOrderFails_releasesAllStock_andRestoresCart() {
        when(cartService.loadForCheckout(U1)).thenReturn(cart);
        when(cartService.save(any())).thenAnswer(invocation -> invocation.getArgument(0));
        when(bookRepository.findAllById(any())).thenReturn(List.of(dune, emma));
        when(bookRepository.decrementStock(any(ObjectId.class), anyInt())).thenReturn(true);
        when(orderRepository.save(any())).thenThrow(new org.springframework.dao.DataAccessResourceFailureException("MongoDB down"));

        assertThatThrownBy(() -> orderService.placeOrder(U1, new PlaceOrderRequest("addr")))
                .isInstanceOf(org.springframework.dao.DataAccessResourceFailureException.class);

        // every copy taken for this order is given back, and the customer keeps the cart
        verify(bookRepository).incrementStock(B1, 2);
        verify(bookRepository).incrementStock(B2, 1);
        assertThat(cart.getItems()).extracting(CartItem::getBookId).containsExactly(B1, B2);
        verify(cartService, times(2)).save(cart);
    }

    @Test
    void placeOrder_withoutAnyShippingAddress_isRejected() {
        when(cartService.loadForCheckout(U1)).thenReturn(cart);
        when(userRepository.findById(U1)).thenReturn(Optional.of(new com.bookstore.model.User()));

        assertThatThrownBy(() -> orderService.placeOrder(U1, null))
                .isInstanceOf(BadRequestException.class).hasMessageContaining("shipping address");
    }

    @Test
    void cancellingAPendingOrder_restoresStock() {
        Order order = order(O1, U1, OrderStatus.PENDING);
        when(orderRepository.findById(O1)).thenReturn(Optional.of(order));
        when(orderRepository.save(any())).thenAnswer(invocation -> invocation.getArgument(0));

        OrderResponse result = orderService.cancelByUser(O1, principal(U1, Role.USER));

        assertThat(result.status()).isEqualTo(OrderStatus.CANCELLED);
        verify(bookRepository).incrementStock(B1, 3);
    }

    @Test
    void userCannotCancelShippedOrder() {
        when(orderRepository.findById(O1)).thenReturn(Optional.of(order(O1, U1, OrderStatus.SHIPPED)));

        assertThatThrownBy(() -> orderService.cancelByUser(O1, principal(U1, Role.USER)))
                .isInstanceOf(ConflictException.class);
        verify(bookRepository, never()).incrementStock(any(ObjectId.class), anyInt());
    }

    @Test
    void userCannotSeeAnotherUsersOrder() {
        when(orderRepository.findById(O1)).thenReturn(Optional.of(order(O1, OTHER_USER, OrderStatus.PENDING)));

        assertThatThrownBy(() -> orderService.findById(O1, principal(U1, Role.USER)))
                .isInstanceOf(ResourceNotFoundException.class);
    }

    @Test
    void adminCanSeeAnyOrder() {
        when(orderRepository.findById(O1)).thenReturn(Optional.of(order(O1, OTHER_USER, OrderStatus.PENDING)));

        assertThat(orderService.findById(O1, principal(ADMIN_ID, Role.ADMIN)).id()).isEqualTo(O1);
    }

    @Test
    void invalidStatusTransition_isRejected() {
        when(orderRepository.findById(O1)).thenReturn(Optional.of(order(O1, U1, OrderStatus.DELIVERED)));

        assertThatThrownBy(() -> orderService.updateStatus(O1, OrderStatus.SHIPPED))
                .isInstanceOf(ConflictException.class).hasMessageContaining("DELIVERED");
    }

    // --- status events from Kafka ---

    @Test
    void shippedEvent_setsStatusAndTracking_andRecordsTheChange() {
        Order order = order(O1, U1, OrderStatus.PENDING);
        when(orderRepository.findById(O1)).thenReturn(Optional.of(order));
        when(orderRepository.save(any())).thenAnswer(invocation -> invocation.getArgument(0));
        Instant shippedAt = Instant.parse("2026-12-08T09:30:00Z");

        orderService.applyStatusEvent(new OrderStatusChangedEvent("evt-1", O1, OrderStatus.SHIPPED, shippedAt,
                "1Z999AA10123456784", "DHL", "Left the warehouse", "warehouse"));

        assertThat(order.getStatus()).isEqualTo(OrderStatus.SHIPPED);
        assertThat(order.getTrackingNumber()).isEqualTo("1Z999AA10123456784");
        assertThat(order.getCarrier()).isEqualTo("DHL");
        OrderStatusChange change = order.getStatusHistory().get(order.getStatusHistory().size() - 1);
        assertThat(change.getOccurredAt()).isEqualTo(shippedAt);
        assertThat(order.getStatusOccurredAt()).isEqualTo(shippedAt);
        assertThat(change.getSource()).isEqualTo("warehouse");
        assertThat(change.getNote()).isEqualTo("Left the warehouse");
        assertThat(change.getEventId()).isEqualTo("evt-1");
    }

    @Test
    void eventWithOnlyRequiredFields_isApplied() {
        Order order = order(O1, U1, OrderStatus.PENDING);
        when(orderRepository.findById(O1)).thenReturn(Optional.of(order));
        when(orderRepository.save(any())).thenAnswer(invocation -> invocation.getArgument(0));

        orderService.applyStatusEvent(new OrderStatusChangedEvent("evt-1", O1, OrderStatus.SHIPPED, AT_10,
                null, null, null, null));

        assertThat(order.getStatus()).isEqualTo(OrderStatus.SHIPPED);
        assertThat(order.getStatusOccurredAt()).isEqualTo(AT_10);
        assertThat(order.getTrackingNumber()).isNull();
        assertThat(order.getCarrier()).isNull();
        OrderStatusChange change = order.getStatusHistory().get(order.getStatusHistory().size() - 1);
        assertThat(change.getSource()).isEqualTo("kafka");
        assertThat(change.getNote()).isNull();
        assertThat(change.getLate()).isNull();
    }

    @Test
    void deliveredArrivingBeforeShipped_endsDelivered_andTheLateShippedFillsInTracking() {
        Order order = order(O1, U1, OrderStatus.PENDING);
        when(orderRepository.findById(O1)).thenReturn(Optional.of(order));
        when(orderRepository.save(any())).thenAnswer(invocation -> invocation.getArgument(0));

        orderService.applyStatusEvent(new OrderStatusChangedEvent("courier-1", O1, OrderStatus.DELIVERED, AT_12,
                null, null, null, "courier"));
        orderService.applyStatusEvent(new OrderStatusChangedEvent("warehouse-1", O1, OrderStatus.SHIPPED, AT_10,
                "TRK-1", "DHL", null, "warehouse"));

        assertThat(order.getStatus()).isEqualTo(OrderStatus.DELIVERED);
        assertThat(order.getStatusOccurredAt()).isEqualTo(AT_12);
        assertThat(order.getTrackingNumber()).isEqualTo("TRK-1");
        assertThat(order.getCarrier()).isEqualTo("DHL");
        assertThat(order.getStatusHistory()).extracting(OrderStatusChange::getStatus)
                .containsExactly(OrderStatus.SHIPPED, OrderStatus.DELIVERED); // ordered by occurredAt
        assertThat(order.getStatusHistory().get(0).getLate()).isTrue();
        verify(bookRepository, never()).incrementStock(any(), anyInt());
    }

    @Test
    void eventThatHappenedBeforeTheCurrentStatus_neverRollsItBack() {
        Order order = order(O1, U1, OrderStatus.SHIPPED).setStatusOccurredAt(AT_12).setTrackingNumber("TRK-1");
        when(orderRepository.findById(O1)).thenReturn(Optional.of(order));
        when(orderRepository.save(any())).thenAnswer(invocation -> invocation.getArgument(0));

        orderService.applyStatusEvent(new OrderStatusChangedEvent("evt-1", O1, OrderStatus.CANCELLED, AT_10,
                "TRK-OLD", null, null, null));

        assertThat(order.getStatus()).isEqualTo(OrderStatus.SHIPPED);
        assertThat(order.getStatusOccurredAt()).isEqualTo(AT_12);
        assertThat(order.getTrackingNumber()).isEqualTo("TRK-1");
        verify(bookRepository, never()).incrementStock(any(), anyInt());
    }

    @Test
    void sameStatusAgain_updatesTracking() {
        Order order = order(O1, U1, OrderStatus.SHIPPED).setTrackingNumber("TRK-1");
        when(orderRepository.findById(O1)).thenReturn(Optional.of(order));
        when(orderRepository.save(any())).thenAnswer(invocation -> invocation.getArgument(0));

        orderService.applyStatusEvent(new OrderStatusChangedEvent("evt-2", O1, OrderStatus.SHIPPED, AT_12,
                "TRK-2", "UPS", "Handed to another courier", "warehouse"));

        assertThat(order.getStatus()).isEqualTo(OrderStatus.SHIPPED);
        assertThat(order.getTrackingNumber()).isEqualTo("TRK-2");
        assertThat(order.getCarrier()).isEqualTo("UPS");
    }

    @Test
    void sameEventDeliveredTwice_isAppliedOnce() {
        Order order = order(O1, U1, OrderStatus.PENDING);
        when(orderRepository.findById(O1)).thenReturn(Optional.of(order));
        when(orderRepository.save(any())).thenAnswer(invocation -> invocation.getArgument(0));
        OrderStatusChangedEvent shipped = new OrderStatusChangedEvent("evt-1", O1, OrderStatus.SHIPPED,
                Instant.now(clock), "TRK-1", "DHL", null, "warehouse");

        orderService.applyStatusEvent(shipped);
        orderService.applyStatusEvent(shipped);

        verify(orderRepository, times(1)).save(order);
        assertThat(order.getStatusHistory()).hasSize(1);
    }

    @Test
    void eventWithAStatusChangeThatIsNotAllowed_isRejected() {
        when(orderRepository.findById(O1)).thenReturn(Optional.of(order(O1, U1, OrderStatus.DELIVERED)));

        assertThatThrownBy(() -> orderService.applyStatusEvent(new OrderStatusChangedEvent("evt-1", O1,
                OrderStatus.SHIPPED, Instant.now(clock), "TRK-1", null, null, null)))
                .isInstanceOf(ConflictException.class);
        verify(orderRepository, never()).save(any());
    }

    @Test
    void cancelledEvent_restoresStock() {
        when(orderRepository.findById(O1)).thenReturn(Optional.of(order(O1, U1, OrderStatus.SHIPPED)));
        when(orderRepository.save(any())).thenAnswer(invocation -> invocation.getArgument(0));

        orderService.applyStatusEvent(new OrderStatusChangedEvent("evt-9", O1, OrderStatus.CANCELLED,
                Instant.now(clock), null, null, "Returned to sender", "courier"));

        verify(bookRepository).incrementStock(B1, 3);
    }

    @Test
    void eventForUnknownOrder_isNotFound() {
        when(orderRepository.findById(O1)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> orderService.applyStatusEvent(new OrderStatusChangedEvent("evt-1", O1,
                OrderStatus.SHIPPED, Instant.now(clock), null, null, null, null)))
                .isInstanceOf(ResourceNotFoundException.class);
    }

    private static Book book(ObjectId id, String title, String price, int stock) {
        Book book = new Book();
        book.setId(id);
        book.setTitle(title);
        book.setAuthor("Author");
        book.setPrice(new BigDecimal(price));
        book.setStock(stock);
        book.setCategoryId(C1);
        return book;
    }

    private static Order order(ObjectId id, ObjectId userId, OrderStatus status) {
        Order order = new Order();
        order.setId(id);
        order.setUserId(userId);
        order.setStatus(status);
        order.setItems(List.of(new OrderItem(B1, "Dune", "Herbert", new BigDecimal("10.00"), 3)));
        order.setTotalAmount(new BigDecimal("30.00"));
        order.setStatusOccurredAt(PLACED_AT);
        return order;
    }

    private static AppUserDetails principal(ObjectId id, Role role) {
        return new AppUserDetails(id, id.toHexString() + "@x.com", "pw", role);
    }
}
