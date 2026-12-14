package com.ma.backend.modules.payment.service;

import com.ma.backend.modules.payment.dto.request.InitiateKhqrPaymentRequest;
import com.ma.backend.modules.payment.dto.response.AdminPaymentDetailResponse;
import com.ma.backend.modules.payment.dto.response.KhqrPaymentResponse;

import java.util.UUID;

public interface BakongPaymentService {

    KhqrPaymentResponse initiateKhqrPayment(InitiateKhqrPaymentRequest request);

    KhqrPaymentResponse getCustomerPaymentStatus(UUID orderId);

    KhqrPaymentResponse verifyCustomerPayment(UUID orderId);

    AdminPaymentDetailResponse getAdminPaymentDetail(UUID orderId);

    AdminPaymentDetailResponse reconcileAdminPayment(UUID orderId);
}
