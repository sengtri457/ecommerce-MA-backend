package com.ma.backend.modules.payment.controller;

import com.ma.backend.common.response.PaginationResponse;
import com.ma.backend.common.response.SuccessResponse;
import com.ma.backend.common.util.ApiResponseUtil;
import com.ma.backend.modules.payment.dto.request.CreateRefundRequest;
import com.ma.backend.modules.payment.dto.response.RefundResponse;
import com.ma.backend.modules.payment.enums.RefundStatus;
import com.ma.backend.modules.payment.service.RefundService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.web.PageableDefault;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1")
@RequiredArgsConstructor
public class CustomerRefundController {

    private final RefundService refundService;

    @PostMapping("/orders/{orderId}/refund-request")
    public ResponseEntity<SuccessResponse<RefundResponse>> submitRefundRequest(
            @PathVariable UUID orderId,
            @RequestHeader(value = "Idempotency-Key", required = false) String idempotencyKey,
            @Valid @RequestBody CreateRefundRequest request
    ) {
        return ResponseEntity.status(HttpStatus.CREATED).body(
                ApiResponseUtil.success(
                        HttpStatus.CREATED,
                        "Refund request submitted successfully",
                        refundService.submitCustomerRefundRequest(orderId, request, idempotencyKey)
                )
        );
    }

    @GetMapping("/orders/{orderId}/refund-request")
    public ResponseEntity<SuccessResponse<RefundResponse>> getCustomerOrderRefund(
            @PathVariable UUID orderId
    ) {
        return ResponseEntity.ok(
                ApiResponseUtil.success(
                        "Refund request retrieved successfully",
                        refundService.getCustomerOrderRefund(orderId)
                )
        );
    }

    @GetMapping("/refunds")
    public ResponseEntity<PaginationResponse<List<RefundResponse>>> getCustomerRefunds(
            @RequestParam(required = false) RefundStatus status,
            @PageableDefault(size = 20, sort = "createdAt", direction = Sort.Direction.DESC) Pageable pageable
    ) {
        return ResponseEntity.ok(
                ApiResponseUtil.pagination(
                        "Refund requests retrieved successfully",
                        refundService.getCustomerRefunds(status, pageable)
                )
        );
    }
}
