package com.example.payments.exception;

public class FatalPaymentException extends RuntimeException {

    public FatalPaymentException(String message) {
        super(message);
    }
}
