package com.ma.backend.modules.payment.service;

import com.ma.backend.modules.payment.dto.PaymentExpiryRunSummary;

import java.time.Instant;

public interface PaymentExpiryService {

    PaymentExpiryRunSummary processExpiredOrders(Instant now);
}
