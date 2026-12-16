package com.ma.backend.modules.wishlist.service;

import com.ma.backend.modules.wishlist.dto.response.WishlistCheckResponse;
import com.ma.backend.modules.wishlist.dto.response.WishlistItemResponse;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;

public interface WishlistService {

    Page<WishlistItemResponse> getWishlist(Pageable pageable);

    WishlistItemResponse addToWishlist(Integer productId);

    void removeFromWishlist(Integer productId);

    WishlistCheckResponse checkWishlist(Integer productId);
}
