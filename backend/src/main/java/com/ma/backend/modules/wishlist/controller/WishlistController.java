package com.ma.backend.modules.wishlist.controller;

import com.ma.backend.common.response.PaginationResponse;
import com.ma.backend.common.response.SuccessResponse;
import com.ma.backend.common.util.ApiResponseUtil;
import com.ma.backend.modules.wishlist.dto.response.WishlistCheckResponse;
import com.ma.backend.modules.wishlist.dto.response.WishlistItemResponse;
import com.ma.backend.modules.wishlist.service.WishlistService;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.web.PageableDefault;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping("/api/v1/wishlist")
@RequiredArgsConstructor
public class WishlistController {

    private final WishlistService wishlistService;

    @GetMapping
    public ResponseEntity<PaginationResponse<List<WishlistItemResponse>>> getWishlist(
            @PageableDefault(size = 20, sort = "createdAt", direction = Sort.Direction.DESC) Pageable pageable
    ) {
        return ResponseEntity.ok(
                ApiResponseUtil.pagination(
                        "Wishlist retrieved successfully",
                        wishlistService.getWishlist(pageable)
                )
        );
    }

    @PostMapping("/{productId}")
    public ResponseEntity<SuccessResponse<WishlistItemResponse>> addToWishlist(
            @PathVariable Integer productId
    ) {
        return ResponseEntity.status(HttpStatus.CREATED).body(
                ApiResponseUtil.success(
                        HttpStatus.CREATED,
                        "Product added to wishlist successfully",
                        wishlistService.addToWishlist(productId)
                )
        );
    }

    @DeleteMapping("/{productId}")
    public ResponseEntity<Void> removeFromWishlist(
            @PathVariable Integer productId
    ) {
        wishlistService.removeFromWishlist(productId);
        return ResponseEntity.noContent().build();
    }

    @GetMapping("/check/{productId}")
    public ResponseEntity<SuccessResponse<WishlistCheckResponse>> checkWishlist(
            @PathVariable Integer productId
    ) {
        return ResponseEntity.ok(
                ApiResponseUtil.success(
                        "Wishlist status retrieved successfully",
                        wishlistService.checkWishlist(productId)
                )
        );
    }
}
