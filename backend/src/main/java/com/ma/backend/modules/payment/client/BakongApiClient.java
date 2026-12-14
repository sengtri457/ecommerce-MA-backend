package com.ma.backend.modules.payment.client;

public interface BakongApiClient {

    BakongTransactionCheckResult checkTransactionByMd5(String md5);
}
