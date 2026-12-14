package com.ma.backend.modules.payment.controller;

import com.ma.backend.common.response.PaginationResponse;
import com.ma.backend.common.response.SuccessResponse;
import com.ma.backend.common.util.ApiResponseUtil;
import com.ma.backend.modules.payment.dto.request.AdminRefundRejectRequest;
import com.ma.backend.modules.payment.dto.request.AdminRefundReviewRequest;
import com.ma.backend.modules.payment.dto.request.CompleteRefundRequest;
import com.ma.backend.modules.payment.dto.request.RefundFilterRequest;
import com.ma.backend.modules.payment.dto.response.RefundResponse;
import com.ma.backend.modules.payment.service.RefundService;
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
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/admin/refunds")
@RequiredArgsConstructor
@PreAuthorize("hasRole('ADMIN')")
public class AdminRefundController {

    private final RefundService refundService;

    @GetMapping
    public ResponseEntity<PaginationResponse<List<RefundResponse>>> getAdminRefunds(
            @Valid @ModelAttribute RefundFilterRequest filter,
            @PageableDefault(size = 20, sort = "createdAt", direction = Sort.Direction.DESC) Pageable pageable
    ) {
        return ResponseEntity.ok(
                ApiResponseUtil.pagination(
                        "Refund requests retrieved successfully",
                        refundService.getAdminRefunds(filter, pageable)
                )
        );
    }

    @GetMapping("/{refundId}")
    public ResponseEntity<SuccessResponse<RefundResponse>> getAdminRefundDetail(
            @PathVariable UUID refundId
    ) {
        return ResponseEntity.ok(
                ApiResponseUtil.success(
                        "Refund request retrieved successfully",
                        refundService.getAdminRefundDetail(refundId)
                )
        );
    }

    @PostMapping("/{refundId}/approve")
    public ResponseEntity<SuccessResponse<RefundResponse>> approveRefund(
            @PathVariable UUID refundId,
            @Valid @RequestBody(required = false) AdminRefundReviewRequest request
    ) {
        return ResponseEntity.ok(
                ApiResponseUtil.success(
                        "Refund request approved",
                        refundService.approveRefund(refundId, request)
                )
        );
    }

    @PostMapping("/{refundId}/reject")
    public ResponseEntity<SuccessResponse<RefundResponse>> rejectRefund(
            @PathVariable UUID refundId,
            @Valid @RequestBody AdminRefundRejectRequest request
    ) {
        return ResponseEntity.ok(
                ApiResponseUtil.success(
                        "Refund request rejected",
                        refundService.rejectRefund(refundId, request)
                )
        );
    }

    @PostMapping("/{refundId}/complete")
    public ResponseEntity<SuccessResponse<RefundResponse>> completeRefund(
            @PathVariable UUID refundId,
            @Valid @RequestBody CompleteRefundRequest request
    ) {
        return ResponseEntity.ok(
                ApiResponseUtil.success(
                        "Refund completed",
                        refundService.completeRefund(refundId, request)
                )
        );
    }
}
