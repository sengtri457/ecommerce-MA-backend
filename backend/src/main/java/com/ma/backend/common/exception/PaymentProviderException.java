package com.ma.backend.common.exception;

public class PaymentProviderException extends RuntimeException {

    private final Integer upstreamStatus;
    private final Long retryAfterSeconds;

    public PaymentProviderException(String message, Throwable cause) {
        this(message, null, null, cause);
    }

    public PaymentProviderException(String message) {
        this(message, null, null, null);
    }

    public PaymentProviderException(String message, Integer upstreamStatus, Long retryAfterSeconds, Throwable cause) {
        super(message, cause);
        this.upstreamStatus = upstreamStatus;
        this.retryAfterSeconds = retryAfterSeconds;
    }

    public Integer getUpstreamStatus() {
        return upstreamStatus;
    }

    public Long getRetryAfterSeconds() {
        return retryAfterSeconds;
    }
}
