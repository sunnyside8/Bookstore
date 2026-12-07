package com.bookstore.controller;

import com.bookstore.dto.CartDtos.AddCartItemRequest;
import com.bookstore.dto.CartDtos.CartResponse;
import com.bookstore.dto.CartDtos.UpdateCartItemRequest;
import com.bookstore.security.AppUserDetails;
import com.bookstore.service.CartService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.bson.types.ObjectId;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@Tag(name = "Cart", description = "The logged-in user's shopping cart. Prices and stock are always current.")
@RestController
@RequestMapping("/api/cart")
@RequiredArgsConstructor
public class CartController {

    private final CartService cartService;

    @Operation(summary = "Get my cart")
    @GetMapping
    public CartResponse get(@AuthenticationPrincipal AppUserDetails user) {
        return cartService.getCart(user.id());
    }

    /** Adds to the existing quantity if the book is already in the cart. */
    @Operation(summary = "Add a book to my cart", description = "Adds to the existing quantity if the book is already in the cart.")
    @PostMapping("/items")
    public CartResponse add(@AuthenticationPrincipal AppUserDetails user,
            @Valid @RequestBody AddCartItemRequest request) {
        return cartService.addItem(user.id(), request);
    }

    @Operation(summary = "Set the quantity of a book in my cart")
    @PatchMapping("/items/{bookId}")
    public CartResponse update(@AuthenticationPrincipal AppUserDetails user, @PathVariable ObjectId bookId,
            @Valid @RequestBody UpdateCartItemRequest request) {
        return cartService.updateItem(user.id(), bookId, request);
    }

    @Operation(summary = "Remove a book from my cart")
    @DeleteMapping("/items/{bookId}")
    public CartResponse remove(@AuthenticationPrincipal AppUserDetails user, @PathVariable ObjectId bookId) {
        return cartService.removeItem(user.id(), bookId);
    }

    @Operation(summary = "Empty my cart")
    @DeleteMapping
    public CartResponse clear(@AuthenticationPrincipal AppUserDetails user) {
        return cartService.clear(user.id());
    }
}
