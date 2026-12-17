package com.ma.backend.modules.cart.service;

import com.ma.backend.modules.cart.dto.request.AddCartItemRequest;
import com.ma.backend.modules.cart.dto.request.UpdateCartItemRequest;
import com.ma.backend.modules.cart.dto.response.CartResponse;

import java.util.UUID;

public interface CartService {

    CartResponse getCurrentCart();

    CartResponse addItem(AddCartItemRequest request);

    CartResponse updateItem(UUID cartItemId, UpdateCartItemRequest request);

    CartResponse selectAllItems(boolean selected);

    CartResponse moveItemToWishlist(UUID cartItemId);

    CartResponse removeItem(UUID cartItemId);

    void clearCart();
}
