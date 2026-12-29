package com.ma.backend.modules.order.controller;

import com.ma.backend.common.response.PaginationResponse;
import com.ma.backend.common.response.SuccessResponse;
import com.ma.backend.common.util.ApiResponseUtil;
import com.ma.backend.modules.order.dto.request.OrderActionNoteRequest;
import com.ma.backend.modules.order.dto.request.OrderFilterRequest;
import com.ma.backend.modules.order.dto.response.CheckoutOrderResponse;
import com.ma.backend.modules.order.dto.response.OrderDetailResponse;
import com.ma.backend.modules.order.dto.response.OrderSummaryResponse;
import com.ma.backend.modules.order.service.CheckoutService;
import com.ma.backend.modules.order.service.OrderService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.web.PageableDefault;
import org.springframework.http.ResponseEntity;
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
@RequestMapping("/api/v1/orders")
@RequiredArgsConstructor
public class CustomerOrderController {

    private final OrderService orderService;
    private final CheckoutService checkoutService;

    @GetMapping
    public ResponseEntity<PaginationResponse<List<OrderSummaryResponse>>> getCustomerOrders(
            @Valid @ModelAttribute OrderFilterRequest filter,
            @PageableDefault(size = 20, sort = "createdAt", direction = Sort.Direction.DESC) Pageable pageable
    ) {
        return ResponseEntity.ok(
                ApiResponseUtil.pagination(
                        "Orders retrieved successfully",
                        orderService.getCustomerOrders(filter, pageable)
                )
        );
    }

    @GetMapping("/{orderId}")
    public ResponseEntity<SuccessResponse<OrderDetailResponse>> getCustomerOrderDetail(
            @PathVariable UUID orderId
    ) {
        return ResponseEntity.ok(
                ApiResponseUtil.success(
                        "Order retrieved successfully",
                        orderService.getCustomerOrderDetail(orderId)
                )
        );
    }

    @PostMapping("/{orderId}/pay-on-delivery")
    public ResponseEntity<SuccessResponse<CheckoutOrderResponse>> switchToCashOnDelivery(
            @PathVariable UUID orderId
    ) {
        return ResponseEntity.ok(
                ApiResponseUtil.success(
                        "Order payment method updated successfully",
                        checkoutService.switchToCashOnDelivery(orderId)
                )
        );
    }

    @PostMapping("/{orderId}/cancel")
    public ResponseEntity<SuccessResponse<OrderDetailResponse>> cancelCustomerOrder(
            @PathVariable UUID orderId,
            @Valid @RequestBody(required = false) OrderActionNoteRequest request
    ) {
        return ResponseEntity.ok(
                ApiResponseUtil.success(
                        "Order cancelled successfully",
                        orderService.cancelCustomerOrder(orderId, request)
                )
        );
    }
}
