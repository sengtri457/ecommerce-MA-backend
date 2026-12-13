package com.ma.backend.modules.order.service;

import com.ma.backend.modules.order.dto.request.OrderActionNoteRequest;
import com.ma.backend.modules.order.dto.request.OrderFilterRequest;
import com.ma.backend.modules.order.dto.response.OrderDetailResponse;
import com.ma.backend.modules.order.dto.response.OrderSummaryResponse;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;

import java.util.UUID;

public interface OrderService {

    Page<OrderSummaryResponse> getCustomerOrders(OrderFilterRequest filter, Pageable pageable);

    OrderDetailResponse getCustomerOrderDetail(UUID orderId);

    OrderDetailResponse cancelCustomerOrder(UUID orderId, OrderActionNoteRequest request);

    Page<OrderSummaryResponse> getAdminOrders(OrderFilterRequest filter, Pageable pageable);

    OrderDetailResponse getAdminOrderDetail(UUID orderId);

    OrderDetailResponse markProcessing(UUID orderId, OrderActionNoteRequest request);

    OrderDetailResponse markReadyForPickup(UUID orderId, OrderActionNoteRequest request);

    OrderDetailResponse markDispatched(UUID orderId, OrderActionNoteRequest request);

    OrderDetailResponse markOutForDelivery(UUID orderId, OrderActionNoteRequest request);

    OrderDetailResponse markDelivered(UUID orderId, OrderActionNoteRequest request);

    OrderDetailResponse cancelAdminOrder(UUID orderId, OrderActionNoteRequest request);

    OrderDetailResponse refundOrder(UUID orderId, OrderActionNoteRequest request);

    OrderDetailResponse markOrderPaid(UUID orderId, String paymentTransactionId, String note);

    OrderDetailResponse expireUnpaidOrder(UUID orderId, String note);
}
