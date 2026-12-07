package com.bookstore.controller;

import com.bookstore.dto.OrderDtos.OrderResponse;
import com.bookstore.dto.OrderDtos.PlaceOrderRequest;
import com.bookstore.dto.PageResponse;
import com.bookstore.model.OrderStatus;
import com.bookstore.security.AppUserDetails;
import com.bookstore.service.OrderService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.bson.types.ObjectId;
import org.springdoc.core.annotations.ParameterObject;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.web.PageableDefault;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** The current user's orders. */
@Tag(name = "Orders", description = "Check out and manage the logged-in user's own orders.")
@RestController
@RequestMapping("/api/orders")
@RequiredArgsConstructor
public class OrderController {

    private final OrderService orderService;

    /** Checks out the current cart. Body is optional. */
    @Operation(summary = "Place an order from my cart", description = "Body is optional: shippingAddress defaults to the profile address. Empties the cart and reserves stock.")
    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public OrderResponse place(@AuthenticationPrincipal AppUserDetails user,
            @Valid @RequestBody(required = false) PlaceOrderRequest request) {
        return orderService.placeOrder(user.id(), request);
    }

    @Operation(summary = "List my orders", description = "Newest first. Optional status filter.")
    @GetMapping
    public PageResponse<OrderResponse> history(@AuthenticationPrincipal AppUserDetails user,
            @RequestParam(required = false) OrderStatus status,
            @PageableDefault(size = 20, sort = "createdAt", direction = Sort.Direction.DESC) @ParameterObject Pageable pageable) {
        return orderService.findForUser(user.id(), status, pageable);
    }

    @Operation(summary = "Get one of my orders")
    @GetMapping("/{id}")
    public OrderResponse get(@AuthenticationPrincipal AppUserDetails user, @PathVariable ObjectId id) {
        return orderService.findById(id, user);
    }

    @Operation(summary = "Cancel my order", description = "Only while PENDING. Puts the stock back.")
    @PostMapping("/{id}/cancel")
    public OrderResponse cancel(@AuthenticationPrincipal AppUserDetails user, @PathVariable ObjectId id) {
        return orderService.cancelByUser(id, user);
    }
}
