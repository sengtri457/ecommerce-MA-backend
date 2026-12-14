package com.ma.backend.modules.payment.service;

import com.ma.backend.modules.order.entity.Order;
import com.ma.backend.modules.payment.dto.request.AdminRefundRejectRequest;
import com.ma.backend.modules.payment.dto.request.AdminRefundReviewRequest;
import com.ma.backend.modules.payment.dto.request.CompleteRefundRequest;
import com.ma.backend.modules.payment.dto.request.CreateRefundRequest;
import com.ma.backend.modules.payment.dto.request.RefundFilterRequest;
import com.ma.backend.modules.payment.dto.response.RefundResponse;
import com.ma.backend.modules.payment.enums.RefundStatus;
import com.ma.backend.modules.user.entity.User;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;

import java.util.UUID;

public interface RefundService {

    RefundResponse submitCustomerRefundRequest(UUID orderId, CreateRefundRequest request, String headerIdempotencyKey);

    RefundResponse getCustomerOrderRefund(UUID orderId);

    Page<RefundResponse> getCustomerRefunds(RefundStatus status, Pageable pageable);

    Page<RefundResponse> getAdminRefunds(RefundFilterRequest filter, Pageable pageable);

    RefundResponse getAdminRefundDetail(UUID refundId);

    RefundResponse approveRefund(UUID refundId, AdminRefundReviewRequest request);

    RefundResponse rejectRefund(UUID refundId, AdminRefundRejectRequest request);

    RefundResponse completeRefund(UUID refundId, CompleteRefundRequest request);

    void completeDirectAdminRefund(Order lockedOrder, User admin, String note);
}
