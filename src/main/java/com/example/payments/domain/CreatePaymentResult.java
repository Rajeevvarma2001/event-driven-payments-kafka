package com.example.payments.domain;

import com.example.payments.persistence.PaymentEntity;

public record CreatePaymentResult(PaymentEntity payment, boolean created) {
}
