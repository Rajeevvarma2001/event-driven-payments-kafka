package com.example.payments.messaging;

import com.example.payments.domain.PaymentProcessingService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.messaging.handler.annotation.Header;
import org.springframework.messaging.handler.annotation.Payload;
import org.springframework.kafka.support.KafkaHeaders;
import org.springframework.stereotype.Component;

@Component
public class PaymentInitiatedConsumer {

    private static final Logger log = LoggerFactory.getLogger(PaymentInitiatedConsumer.class);

    private final PaymentProcessingService paymentProcessingService;

    public PaymentInitiatedConsumer(PaymentProcessingService paymentProcessingService) {
        this.paymentProcessingService = paymentProcessingService;
    }

    @KafkaListener(
            topics = "${app.kafka.topics.initiated}",
            groupId = "${app.kafka.consumer-groups.processor}"
    )
    public void onPaymentInitiated(
            @Payload PaymentInitiatedEvent event,
            @Header(name = KafkaHeaders.RECEIVED_KEY, required = false) String key
    ) {
        MDC.put("paymentId", event.paymentId().toString());
        MDC.put("eventId", event.eventId().toString());
        try {
            log.info("Consuming PaymentInitiatedEvent key={}", key);
            paymentProcessingService.process(event);
        } finally {
            MDC.remove("paymentId");
            MDC.remove("eventId");
        }
    }
}
