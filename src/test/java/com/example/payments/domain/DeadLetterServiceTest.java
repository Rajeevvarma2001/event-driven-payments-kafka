package com.example.payments.domain;

import com.example.payments.messaging.PaymentInitiatedEvent;
import com.example.payments.persistence.DeadLetterEventEntity;
import com.example.payments.persistence.DeadLetterEventRepository;
import com.example.payments.persistence.PaymentEntity;
import com.example.payments.persistence.PaymentRepository;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class DeadLetterServiceTest {

    @Mock
    private DeadLetterEventRepository deadLetterEventRepository;

    @Mock
    private PaymentRepository paymentRepository;

    private DeadLetterService service;

    @BeforeEach
    void setUp() {
        ObjectMapper mapper = new ObjectMapper().registerModule(new JavaTimeModule());
        service = new DeadLetterService(deadLetterEventRepository, paymentRepository, mapper);
    }

    @Test
    void persistsDeadLetterAndMarksPaymentFailed() {
        PaymentInitiatedEvent event = event();
        PaymentEntity payment = payment(event.paymentId());
        when(deadLetterEventRepository.existsBySourceTopicAndPartitionIdAndRecordOffset("payments.initiated", 0, 12L))
                .thenReturn(false);
        when(paymentRepository.findById(event.paymentId())).thenReturn(Optional.of(payment));

        service.persistAndFailPayment(
                event,
                "payments.initiated",
                0,
                12L,
                FatalPaymentExceptionName(),
                "Simulated fatal settlement failure"
        );

        ArgumentCaptor<DeadLetterEventEntity> captor = ArgumentCaptor.forClass(DeadLetterEventEntity.class);
        verify(deadLetterEventRepository).save(captor.capture());
        assertThat(captor.getValue().getPaymentId()).isEqualTo(event.paymentId());
        assertThat(captor.getValue().getExceptionMessage()).contains("fatal");
        assertThat(payment.getStatus()).isEqualTo(PaymentStatus.FAILED);
        verify(paymentRepository).save(payment);
    }

    @Test
    void duplicateDeadLetterDoesNotInsertAgain() {
        PaymentInitiatedEvent event = event();
        PaymentEntity payment = payment(event.paymentId());
        when(deadLetterEventRepository.existsBySourceTopicAndPartitionIdAndRecordOffset("payments.initiated", 1, 4L))
                .thenReturn(true);
        when(paymentRepository.findById(event.paymentId())).thenReturn(Optional.of(payment));

        service.persistAndFailPayment(event, "payments.initiated", 1, 4L, "ex", "already stored");

        verify(deadLetterEventRepository, never()).save(any());
        assertThat(payment.getStatus()).isEqualTo(PaymentStatus.FAILED);
    }

    private static String FatalPaymentExceptionName() {
        return "com.example.payments.exception.FatalPaymentException";
    }

    private static PaymentInitiatedEvent event() {
        return new PaymentInitiatedEvent(UUID.randomUUID(), UUID.randomUUID(), "key-dlt", Instant.now());
    }

    private static PaymentEntity payment(UUID id) {
        return new PaymentEntity(
                id,
                "key-dlt",
                "ACC-1",
                "ACC-2",
                new BigDecimal("9.99"),
                "EUR",
                SimulateFailureMode.FATAL,
                Instant.now()
        );
    }
}
