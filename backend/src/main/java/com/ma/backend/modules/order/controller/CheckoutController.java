package com.ma.backend.modules.order.controller;

import com.ma.backend.common.response.SuccessResponse;
import com.ma.backend.common.util.ApiResponseUtil;
import com.ma.backend.modules.order.dto.request.CheckoutPreviewRequest;
import com.ma.backend.modules.order.dto.request.PlaceOrderRequest;
import com.ma.backend.modules.order.dto.response.CheckoutOrderResponse;
import com.ma.backend.modules.order.dto.response.CheckoutPreviewResponse;
import com.ma.backend.modules.order.service.CheckoutService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/checkout")
@RequiredArgsConstructor
public class CheckoutController {

    private final CheckoutService checkoutService;

    @PostMapping("/preview")
    public ResponseEntity<SuccessResponse<CheckoutPreviewResponse>> previewCheckout(
            @Valid @RequestBody CheckoutPreviewRequest request
    ) {
        return ResponseEntity.ok(
                ApiResponseUtil.success(
                        "Checkout preview calculated successfully",
                        checkoutService.previewCheckout(request)
                )
        );
    }

    @PostMapping("/place-order")
    public ResponseEntity<SuccessResponse<CheckoutOrderResponse>> placeOrder(
            @RequestHeader(value = "Idempotency-Key", required = false) String idempotencyKey,
            @Valid @RequestBody PlaceOrderRequest request
    ) {
        return ResponseEntity.status(HttpStatus.CREATED).body(
                ApiResponseUtil.success(
                        HttpStatus.CREATED,
                        "Order placed successfully",
                        checkoutService.placeOrder(request, idempotencyKey)
                )
        );
    }
}
