package com.ma.backend.modules.payment.client;

public interface BakongApiClient {

    BakongTransactionCheckResult checkTransactionByMd5(String md5);

    /** A link that opens this QR in the Bakong app, or null. A missing link must never stop a payment. */
    default String createDeepLink(String qrPayload) {
        return null;
    }
}
