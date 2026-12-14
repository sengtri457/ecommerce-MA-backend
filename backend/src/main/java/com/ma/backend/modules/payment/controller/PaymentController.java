package com.ma.backend.modules.payment.controller;

import com.ma.backend.common.response.SuccessResponse;
import com.ma.backend.common.util.ApiResponseUtil;
import com.ma.backend.modules.payment.dto.request.InitiateKhqrPaymentRequest;
import com.ma.backend.modules.payment.dto.response.KhqrPaymentResponse;
import com.ma.backend.modules.payment.service.BakongPaymentService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.UUID;

@RestController
@RequestMapping("/api/v1/payments/khqr")
@RequiredArgsConstructor
public class PaymentController {

    private final BakongPaymentService bakongPaymentService;

    @PostMapping("/initiate")
    public ResponseEntity<SuccessResponse<KhqrPaymentResponse>> initiateKhqrPayment(
            @Valid @RequestBody InitiateKhqrPaymentRequest request
    ) {
        return ResponseEntity.status(HttpStatus.CREATED).body(
                ApiResponseUtil.success(
                        HttpStatus.CREATED,
                        "KHQR payment initiated successfully",
                        bakongPaymentService.initiateKhqrPayment(request)
                )
        );
    }

    @GetMapping("/status/{orderId}")
    public ResponseEntity<SuccessResponse<KhqrPaymentResponse>> getCustomerPaymentStatus(
            @PathVariable UUID orderId
    ) {
        return ResponseEntity.ok(
                ApiResponseUtil.success(
                        "Payment status retrieved successfully",
                        bakongPaymentService.getCustomerPaymentStatus(orderId)
                )
        );
    }

    @PostMapping("/verify/{orderId}")
    public ResponseEntity<SuccessResponse<KhqrPaymentResponse>> verifyCustomerPayment(
            @PathVariable UUID orderId
    ) {
        return ResponseEntity.ok(
                ApiResponseUtil.success(
                        "Payment verification completed",
                        bakongPaymentService.verifyCustomerPayment(orderId)
                )
        );
    }
}
