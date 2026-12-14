package com.ma.backend.modules.payment.controller;

import com.ma.backend.common.response.PaginationResponse;
import com.ma.backend.common.response.SuccessResponse;
import com.ma.backend.common.util.ApiResponseUtil;
import com.ma.backend.modules.payment.dto.request.AdminPaymentFilterRequest;
import com.ma.backend.modules.payment.dto.response.AdminPaymentDetailResponse;
import com.ma.backend.modules.payment.dto.response.AdminPaymentSummaryResponse;
import com.ma.backend.modules.payment.service.BakongPaymentService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.web.PageableDefault;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/admin/payments")
@RequiredArgsConstructor
@PreAuthorize("hasRole('ADMIN')")
public class AdminPaymentController {

    private final BakongPaymentService bakongPaymentService;

    @GetMapping
    public ResponseEntity<PaginationResponse<List<AdminPaymentSummaryResponse>>> getAdminPayments(
            @Valid @ModelAttribute AdminPaymentFilterRequest filter,
            @PageableDefault(size = 20, sort = "createdAt", direction = Sort.Direction.DESC) Pageable pageable
    ) {
        return ResponseEntity.ok(
                ApiResponseUtil.pagination(
                        "Payments retrieved successfully",
                        bakongPaymentService.getAdminPayments(filter, pageable)
                )
        );
    }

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
