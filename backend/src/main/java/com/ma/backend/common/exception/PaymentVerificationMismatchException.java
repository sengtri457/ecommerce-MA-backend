package com.ma.backend.common.exception;

public class PaymentVerificationMismatchException extends ConflictException {

    public PaymentVerificationMismatchException(String message) {
        super(message);
    }
}
