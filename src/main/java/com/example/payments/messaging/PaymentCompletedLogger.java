package com.example.payments.messaging;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;

@Component
public class PaymentCompletedLogger {

    private static final Logger log = LoggerFactory.getLogger(PaymentCompletedLogger.class);

    @KafkaListener(
            topics = "${app.kafka.topics.completed}",
            groupId = "${app.kafka.consumer-groups.completed}"
    )
    public void onPaymentCompleted(PaymentCompletedEvent event) {
        MDC.put("paymentId", event.paymentId().toString());
        MDC.put("eventId", event.eventId().toString());
        try {
            log.info("Observed PaymentCompletedEvent amount={} currency={}", event.amount(), event.currency());
        } finally {
            MDC.remove("paymentId");
            MDC.remove("eventId");
        }
    }
}
