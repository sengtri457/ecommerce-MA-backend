package com.ma.backend.modules.payment.service;

import com.ma.backend.modules.payment.dto.request.AdminPaymentFilterRequest;
import com.ma.backend.modules.payment.dto.request.InitiateKhqrPaymentRequest;
import com.ma.backend.modules.payment.dto.response.AdminPaymentDetailResponse;
import com.ma.backend.modules.payment.dto.response.AdminPaymentSummaryResponse;
import com.ma.backend.modules.payment.dto.response.KhqrPaymentResponse;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;

import java.util.UUID;

public interface BakongPaymentService {

    KhqrPaymentResponse initiateKhqrPayment(InitiateKhqrPaymentRequest request);

    KhqrPaymentResponse getCustomerPaymentStatus(UUID orderId);

    KhqrPaymentResponse verifyCustomerPayment(UUID orderId);

    Page<AdminPaymentSummaryResponse> getAdminPayments(AdminPaymentFilterRequest filter, Pageable pageable);

    AdminPaymentDetailResponse getAdminPaymentDetail(UUID orderId);

    AdminPaymentDetailResponse reconcileAdminPayment(UUID orderId);

    /** Last check before an unpaid order is cancelled. Throws PaymentProviderException when Bakong cannot answer. */
    boolean confirmPaidBeforeExpiry(UUID orderId);

    /**
     * Asks whether the QR of an order that changed to cash was paid after all. If so the order goes back to KHQR, or
     * is noted for a refund when the cash was already collected. Throws PaymentProviderException when Bakong cannot answer.
     */
    void settleQrAfterSwitchToCash(UUID orderId);
}
