package com.ma.backend.modules.order.controller;

import com.ma.backend.common.response.PaginationResponse;
import com.ma.backend.common.response.SuccessResponse;
import com.ma.backend.common.util.ApiResponseUtil;
import com.ma.backend.modules.order.dto.request.OrderActionNoteRequest;
import com.ma.backend.modules.order.dto.request.OrderFilterRequest;
import com.ma.backend.modules.order.dto.response.OrderDetailResponse;
import com.ma.backend.modules.order.dto.response.OrderSummaryResponse;
import com.ma.backend.modules.order.service.OrderService;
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
@RequestMapping("/api/v1/admin/orders")
@RequiredArgsConstructor
@PreAuthorize("hasRole('ADMIN')")
public class AdminOrderController {

    private final OrderService orderService;

    @GetMapping
    public ResponseEntity<PaginationResponse<List<OrderSummaryResponse>>> getAdminOrders(
            @Valid @ModelAttribute OrderFilterRequest filter,
            @PageableDefault(size = 20, sort = "createdAt", direction = Sort.Direction.DESC) Pageable pageable
    ) {
        return ResponseEntity.ok(
                ApiResponseUtil.pagination(
                        "Orders retrieved successfully",
                        orderService.getAdminOrders(filter, pageable)
                )
        );
    }

    @GetMapping("/{orderId}")
    public ResponseEntity<SuccessResponse<OrderDetailResponse>> getAdminOrderDetail(
            @PathVariable UUID orderId
    ) {
        return ResponseEntity.ok(
                ApiResponseUtil.success(
                        "Order retrieved successfully",
                        orderService.getAdminOrderDetail(orderId)
                )
        );
    }

    @PostMapping("/{orderId}/process")
    public ResponseEntity<SuccessResponse<OrderDetailResponse>> markProcessing(
            @PathVariable UUID orderId,
            @Valid @RequestBody(required = false) OrderActionNoteRequest request
    ) {
        return ResponseEntity.ok(
                ApiResponseUtil.success(
                        "Order moved to processing",
                        orderService.markProcessing(orderId, request)
                )
        );
    }

    @PostMapping("/{orderId}/ready-for-pickup")
    public ResponseEntity<SuccessResponse<OrderDetailResponse>> markReadyForPickup(
            @PathVariable UUID orderId,
            @Valid @RequestBody(required = false) OrderActionNoteRequest request
    ) {
        return ResponseEntity.ok(
                ApiResponseUtil.success(
                        "Order marked ready for pickup",
                        orderService.markReadyForPickup(orderId, request)
                )
        );
    }

    @PostMapping("/{orderId}/dispatch")
    public ResponseEntity<SuccessResponse<OrderDetailResponse>> markDispatched(
            @PathVariable UUID orderId,
            @Valid @RequestBody(required = false) OrderActionNoteRequest request
    ) {
        return ResponseEntity.ok(
                ApiResponseUtil.success(
                        "Order dispatched",
                        orderService.markDispatched(orderId, request)
                )
        );
    }

    @PostMapping("/{orderId}/out-for-delivery")
    public ResponseEntity<SuccessResponse<OrderDetailResponse>> markOutForDelivery(
            @PathVariable UUID orderId,
            @Valid @RequestBody(required = false) OrderActionNoteRequest request
    ) {
        return ResponseEntity.ok(
                ApiResponseUtil.success(
                        "Order marked out for delivery",
                        orderService.markOutForDelivery(orderId, request)
                )
        );
    }

    @PostMapping("/{orderId}/deliver")
    public ResponseEntity<SuccessResponse<OrderDetailResponse>> markDelivered(
            @PathVariable UUID orderId,
            @Valid @RequestBody(required = false) OrderActionNoteRequest request
    ) {
        return ResponseEntity.ok(
                ApiResponseUtil.success(
                        "Order delivered",
                        orderService.markDelivered(orderId, request)
                )
        );
    }

    @PostMapping("/{orderId}/cancel")
    public ResponseEntity<SuccessResponse<OrderDetailResponse>> cancelAdminOrder(
            @PathVariable UUID orderId,
            @Valid @RequestBody(required = false) OrderActionNoteRequest request
    ) {
        return ResponseEntity.ok(
                ApiResponseUtil.success(
                        "Order cancelled",
                        orderService.cancelAdminOrder(orderId, request)
                )
        );
    }

    @PostMapping("/{orderId}/refund")
    public ResponseEntity<SuccessResponse<OrderDetailResponse>> refundOrder(
            @PathVariable UUID orderId,
            @Valid @RequestBody(required = false) OrderActionNoteRequest request
    ) {
        return ResponseEntity.ok(
                ApiResponseUtil.success(
                        "Order refunded",
                        orderService.refundOrder(orderId, request)
                )
        );
    }
}
