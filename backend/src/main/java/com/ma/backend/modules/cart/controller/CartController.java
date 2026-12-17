package com.ma.backend.modules.cart.controller;

import com.ma.backend.common.response.SuccessResponse;
import com.ma.backend.common.util.ApiResponseUtil;
import com.ma.backend.modules.cart.dto.request.AddCartItemRequest;
import com.ma.backend.modules.cart.dto.request.UpdateCartItemRequest;
import com.ma.backend.modules.cart.dto.response.CartResponse;
import com.ma.backend.modules.cart.service.CartService;
import io.swagger.v3.oas.annotations.Operation;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.UUID;

@RestController
@RequestMapping("/api/v1/cart")
@RequiredArgsConstructor
public class CartController {

    private final CartService cartService;

    @GetMapping
    public ResponseEntity<SuccessResponse<CartResponse>> getCurrentCart() {
        return ResponseEntity.ok(
                ApiResponseUtil.success(
                        "Shopping cart retrieved successfully",
                        cartService.getCurrentCart()
                )
        );
    }

    @PostMapping("/items")
    public ResponseEntity<SuccessResponse<CartResponse>> addItem(
            @Valid @RequestBody AddCartItemRequest request
    ) {
        return ResponseEntity.status(HttpStatus.CREATED).body(
                ApiResponseUtil.success(
                        HttpStatus.CREATED,
                        "Item added to cart successfully",
                        cartService.addItem(request)
                )
        );
    }

    @PutMapping("/items/{cartItemId}")
    public ResponseEntity<SuccessResponse<CartResponse>> updateItem(
            @PathVariable UUID cartItemId,
            @Valid @RequestBody UpdateCartItemRequest request
    ) {
        return ResponseEntity.ok(
                ApiResponseUtil.success(
                        "Cart item updated successfully",
                        cartService.updateItem(cartItemId, request)
                )
        );
    }

    @PatchMapping("/select-all")
    public ResponseEntity<SuccessResponse<CartResponse>> selectAllItems(
            @RequestParam boolean selected
    ) {
        return ResponseEntity.ok(
                ApiResponseUtil.success(
                        "Cart items selection updated successfully",
                        cartService.selectAllItems(selected)
                )
        );
    }

    @Operation(
            summary = "Move a cart item to wishlist",
            description = "Atomically adds the cart item's product to the customer's wishlist and removes the item from the shopping cart."
    )
    @PostMapping("/items/{cartItemId}/move-to-wishlist")
    public ResponseEntity<SuccessResponse<CartResponse>> moveItemToWishlist(
            @PathVariable UUID cartItemId
    ) {
        return ResponseEntity.ok(
                ApiResponseUtil.success(
                        "Cart item moved to wishlist successfully",
                        cartService.moveItemToWishlist(cartItemId)
                )
        );
    }

    @DeleteMapping("/items/{cartItemId}")
    public ResponseEntity<SuccessResponse<CartResponse>> removeItem(
            @PathVariable UUID cartItemId
    ) {
        return ResponseEntity.ok(
                ApiResponseUtil.success(
                        "Cart item removed successfully",
                        cartService.removeItem(cartItemId)
                )
        );
    }

    @DeleteMapping
    public ResponseEntity<Void> clearCart() {
        cartService.clearCart();
        return ResponseEntity.noContent().build();
    }
}
