package com.example.payments.domain;

import com.example.payments.api.dto.CreatePaymentRequest;
import com.example.payments.messaging.PaymentEventPublisher;
import com.example.payments.persistence.PaymentEntity;
import com.example.payments.persistence.PaymentRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.dao.DataIntegrityViolationException;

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
class PaymentIngestionServiceTest {

    @Mock
    private PaymentRepository paymentRepository;

    @Mock
    private PaymentEventPublisher eventPublisher;

    private PaymentIngestionService service;

    @BeforeEach
    void setUp() {
        service = new PaymentIngestionService(paymentRepository, eventPublisher);
    }

    @Test
    void createsPaymentAndPublishesInitiatedEvent() {
        CreatePaymentRequest request = request();
        when(paymentRepository.findByIdempotencyKey("key-1")).thenReturn(Optional.empty());
        when(paymentRepository.saveAndFlush(any(PaymentEntity.class))).thenAnswer(invocation -> invocation.getArgument(0));

        CreatePaymentResult result = service.create("key-1", request);

        assertThat(result.created()).isTrue();
        assertThat(result.payment().getStatus()).isEqualTo(PaymentStatus.PENDING);
        assertThat(result.payment().getIdempotencyKey()).isEqualTo("key-1");
        verify(eventPublisher).publishInitiated(result.payment());
    }

    @Test
    void duplicateIdempotencyKeyReturnsExistingPaymentWithoutRepublish() {
        PaymentEntity existing = existingPayment("key-dup");
        when(paymentRepository.findByIdempotencyKey("key-dup")).thenReturn(Optional.of(existing));

        CreatePaymentResult result = service.create("key-dup", request());

        assertThat(result.created()).isFalse();
        assertThat(result.payment().getId()).isEqualTo(existing.getId());
        verify(paymentRepository, never()).saveAndFlush(any());
        verify(eventPublisher, never()).publishInitiated(any());
    }

    @Test
    void concurrentDuplicateKeyReloadsExistingPaymentWithoutRepublish() {
        PaymentEntity existing = existingPayment("key-race");
        when(paymentRepository.findByIdempotencyKey("key-race"))
                .thenReturn(Optional.empty())
                .thenReturn(Optional.of(existing));
        when(paymentRepository.saveAndFlush(any(PaymentEntity.class)))
                .thenThrow(new DataIntegrityViolationException("duplicate"));

        CreatePaymentResult result = service.create("key-race", request());

        assertThat(result.created()).isFalse();
        assertThat(result.payment().getId()).isEqualTo(existing.getId());
        verify(eventPublisher, never()).publishInitiated(any());
    }

    @Test
    void persistsPendingPaymentBeforePublish() {
        when(paymentRepository.findByIdempotencyKey("key-2")).thenReturn(Optional.empty());
        when(paymentRepository.saveAndFlush(any(PaymentEntity.class))).thenAnswer(invocation -> invocation.getArgument(0));

        service.create("key-2", request());

        ArgumentCaptor<PaymentEntity> captor = ArgumentCaptor.forClass(PaymentEntity.class);
        verify(paymentRepository).saveAndFlush(captor.capture());
        assertThat(captor.getValue().getFromAccount()).isEqualTo("ACC-1");
        assertThat(captor.getValue().getToAccount()).isEqualTo("ACC-2");
    }

    private static CreatePaymentRequest request() {
        return new CreatePaymentRequest("ACC-1", "ACC-2", new BigDecimal("25.50"), "USD", null);
    }

    private static PaymentEntity existingPayment(String key) {
        return new PaymentEntity(
                UUID.randomUUID(),
                key,
                "ACC-1",
                "ACC-2",
                new BigDecimal("25.50"),
                "USD",
                null,
                Instant.now()
        );
    }
}
