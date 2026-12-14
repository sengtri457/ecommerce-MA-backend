package com.ma.backend.modules.payment.controller;

import com.ma.backend.common.response.SuccessResponse;
import com.ma.backend.common.util.ApiResponseUtil;
import com.ma.backend.modules.payment.dto.response.AdminPaymentDetailResponse;
import com.ma.backend.modules.payment.service.BakongPaymentService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.UUID;

@RestController
@RequestMapping("/api/v1/admin/payments")
@RequiredArgsConstructor
@PreAuthorize("hasRole('ADMIN')")
public class AdminPaymentController {

    private final BakongPaymentService bakongPaymentService;

    @GetMapping("/{orderId}")
    public ResponseEntity<SuccessResponse<AdminPaymentDetailResponse>> getAdminPaymentDetail(
            @PathVariable UUID orderId
    ) {
        return ResponseEntity.ok(
                ApiResponseUtil.success(
                        "Payment details retrieved successfully",
                        bakongPaymentService.getAdminPaymentDetail(orderId)
                )
        );
    }

    @PostMapping("/{orderId}/reconcile")
    public ResponseEntity<SuccessResponse<AdminPaymentDetailResponse>> reconcileAdminPayment(
            @PathVariable UUID orderId
    ) {
        return ResponseEntity.ok(
                ApiResponseUtil.success(
                        "Payment reconciled successfully",
                        bakongPaymentService.reconcileAdminPayment(orderId)
                )
        );
    }
}
