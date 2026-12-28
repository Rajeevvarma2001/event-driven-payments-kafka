package com.example.payments.domain;

import com.example.payments.exception.FatalPaymentException;
import com.example.payments.exception.TransientPaymentException;
import com.example.payments.messaging.PaymentEventPublisher;
import com.example.payments.messaging.PaymentInitiatedEvent;
import com.example.payments.persistence.PaymentEntity;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class PaymentProcessingServiceTest {

    @Mock
    private PaymentStateService paymentStateService;

    @Mock
    private PaymentEventPublisher eventPublisher;

    private PaymentProcessingService service;

    @BeforeEach
    void setUp() {
        service = new PaymentProcessingService(paymentStateService, eventPublisher);
    }

    @Test
    void completesPaymentAndPublishesCompletedEvent() {
        PaymentInitiatedEvent event = event();
        PaymentEntity payment = payment(event.paymentId(), null, PaymentStatus.PENDING);
        PaymentEntity completed = payment(event.paymentId(), null, PaymentStatus.COMPLETED);

        when(paymentStateService.alreadyProcessed(event.eventId())).thenReturn(false);
        when(paymentStateService.requirePayment(event.paymentId(), event.eventId()))
                .thenReturn(payment)
                .thenReturn(completed);
        when(paymentStateService.completeIfNew(event)).thenReturn(true);

        service.process(event);

        verify(paymentStateService).markProcessing(event.paymentId());
        verify(eventPublisher).publishCompleted(completed);
    }

    @Test
    void skipsDuplicateEventWithoutSideEffects() {
        PaymentInitiatedEvent event = event();
        when(paymentStateService.alreadyProcessed(event.eventId())).thenReturn(true);

        service.process(event);

        verify(paymentStateService, never()).markProcessing(event.paymentId());
        verify(paymentStateService, never()).completeIfNew(event);
        verify(eventPublisher, never()).publishCompleted(org.mockito.ArgumentMatchers.any());
    }

    @Test
    void transientFailureIsRetryableAndDoesNotComplete() {
        PaymentInitiatedEvent event = event();
        PaymentEntity payment = payment(event.paymentId(), SimulateFailureMode.TRANSIENT, PaymentStatus.PENDING);
        when(paymentStateService.alreadyProcessed(event.eventId())).thenReturn(false);
        when(paymentStateService.requirePayment(event.paymentId(), event.eventId())).thenReturn(payment);

        assertThatThrownBy(() -> service.process(event))
                .isInstanceOf(TransientPaymentException.class)
                .hasMessageContaining("gateway timeout");

        verify(paymentStateService).markProcessing(event.paymentId());
        verify(paymentStateService, never()).completeIfNew(event);
        verify(eventPublisher, never()).publishCompleted(org.mockito.ArgumentMatchers.any());
    }

    @Test
    void fatalFailureIsNotRetryableAndDoesNotComplete() {
        PaymentInitiatedEvent event = event();
        PaymentEntity payment = payment(event.paymentId(), SimulateFailureMode.FATAL, PaymentStatus.PENDING);
        when(paymentStateService.alreadyProcessed(event.eventId())).thenReturn(false);
        when(paymentStateService.requirePayment(event.paymentId(), event.eventId())).thenReturn(payment);

        assertThatThrownBy(() -> service.process(event))
                .isInstanceOf(FatalPaymentException.class)
                .hasMessageContaining("fatal settlement failure");

        verify(paymentStateService, never()).completeIfNew(event);
        verify(eventPublisher, never()).publishCompleted(org.mockito.ArgumentMatchers.any());
    }

    private static PaymentInitiatedEvent event() {
        return new PaymentInitiatedEvent(UUID.randomUUID(), UUID.randomUUID(), "key-1", Instant.now());
    }

    private static PaymentEntity payment(UUID id, SimulateFailureMode mode, PaymentStatus status) {
        PaymentEntity entity = new PaymentEntity(
                id,
                "key-1",
                "ACC-1",
                "ACC-2",
                new BigDecimal("10.00"),
                "USD",
                mode,
                Instant.now()
        );
        if (status == PaymentStatus.COMPLETED) {
            entity.markCompleted(Instant.now());
        }
        return entity;
    }
}
