package com.ma.backend.modules.payment.worker;

import com.ma.backend.modules.payment.service.PaymentExpiryService;
import lombok.RequiredArgsConstructor;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.time.Instant;

@Component
@RequiredArgsConstructor
@ConditionalOnProperty(name = "app.payment.expiry.enabled", havingValue = "true", matchIfMissing = true)
public class PaymentExpiryWorker {

    private final PaymentExpiryService paymentExpiryService;

    @Scheduled(fixedDelayString = "${app.payment.expiry.poll-interval-ms:60000}")
    public void runExpirySweep() {
        paymentExpiryService.processExpiredOrders(Instant.now());
    }
}
