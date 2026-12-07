package com.bookstore.controller;

import com.bookstore.dto.OrderDtos.OrderResponse;
import com.bookstore.dto.OrderDtos.UpdateOrderStatusRequest;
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
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@Tag(name = "Admin: orders", description = "All users' orders. ADMIN only.")
@RestController
@RequestMapping("/api/admin/orders")
@PreAuthorize("hasRole('ADMIN')") // also enforced by URL in SecurityConfig; kept here as defence in depth
@RequiredArgsConstructor
public class AdminOrderController {

    private final OrderService orderService;

    @Operation(summary = "List all orders (admin)", description = "Optional filters: status, userId.")
    @GetMapping
    public PageResponse<OrderResponse> all(
            @RequestParam(required = false) OrderStatus status,
            @RequestParam(required = false) ObjectId userId,
            @PageableDefault(size = 20, sort = "createdAt", direction = Sort.Direction.DESC) @ParameterObject Pageable pageable) {
        return orderService.findAll(status, userId, pageable);
    }

    @Operation(summary = "Get any order (admin)")
    @GetMapping("/{id}")
    public OrderResponse get(@AuthenticationPrincipal AppUserDetails admin, @PathVariable ObjectId id) {
        return orderService.findById(id, admin);
    }

    /** Allowed: PENDING→SHIPPED|CANCELLED, SHIPPED→DELIVERED|CANCELLED. Cancelling restores stock. */
    @Operation(summary = "Change an order's status (admin)", description = "Allowed: PENDING to SHIPPED or CANCELLED, SHIPPED to DELIVERED or CANCELLED. Cancelling puts the stock back.")
    @PatchMapping("/{id}/status")
    public OrderResponse updateStatus(@PathVariable ObjectId id, @Valid @RequestBody UpdateOrderStatusRequest request) {
        return orderService.updateStatus(id, request.status());
    }
}
