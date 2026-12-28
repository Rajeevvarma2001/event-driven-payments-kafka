package com.example.payments;

import com.example.payments.api.dto.CreatePaymentRequest;
import com.example.payments.api.dto.DeadLetterResponse;
import com.example.payments.api.dto.PaymentResponse;
import com.example.payments.domain.PaymentStatus;
import com.example.payments.domain.SimulateFailureMode;
import com.example.payments.persistence.PaymentRepository;
import com.example.payments.persistence.ProcessedEventRepository;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.client.TestRestTemplate;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.kafka.test.context.EmbeddedKafka;
import org.springframework.test.annotation.DirtiesContext;

import java.math.BigDecimal;
import java.time.Duration;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@EmbeddedKafka(
        partitions = 3,
        topics = {"payments.initiated", "payments.initiated.dlt", "payments.completed"},
        bootstrapServersProperty = "spring.kafka.bootstrap-servers"
)
@DirtiesContext
class PaymentFlowIntegrationTest {

    @Autowired
    private TestRestTemplate restTemplate;

    @Autowired
    private PaymentRepository paymentRepository;

    @Autowired
    private ProcessedEventRepository processedEventRepository;

    @Test
    void happyPathPaymentCompletes() {
        String key = "happy-" + UUID.randomUUID();
        ResponseEntity<PaymentResponse> created = postPayment(key, request(null));

        assertThat(created.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        assertThat(created.getBody()).isNotNull();
        UUID paymentId = created.getBody().id();

        await().atMost(Duration.ofSeconds(20)).untilAsserted(() -> {
            PaymentResponse current = getPayment(paymentId);
            assertThat(current.status()).isEqualTo(PaymentStatus.COMPLETED);
        });

        assertThat(processedEventRepository.count()).isGreaterThanOrEqualTo(1);
    }

    @Test
    void duplicateIdempotencyKeyReturnsSamePaymentWithoutSecondRecord() {
        String key = "dup-" + UUID.randomUUID();
        ResponseEntity<PaymentResponse> first = postPayment(key, request(null));
        assertThat(first.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        UUID paymentId = first.getBody().id();

        await().atMost(Duration.ofSeconds(20)).untilAsserted(() ->
                assertThat(getPayment(paymentId).status()).isEqualTo(PaymentStatus.COMPLETED));

        long paymentsBeforeReplay = paymentRepository.count();
        ResponseEntity<PaymentResponse> replay = postPayment(key, request(null));

        assertThat(replay.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(replay.getBody()).isNotNull();
        assertThat(replay.getBody().id()).isEqualTo(paymentId);
        assertThat(paymentRepository.count()).isEqualTo(paymentsBeforeReplay);
    }

    @Test
    void fatalFailureLandsInDeadLetterAndMarksPaymentFailed() {
        String key = "fatal-" + UUID.randomUUID();
        ResponseEntity<PaymentResponse> created = postPayment(key, request(SimulateFailureMode.FATAL));
        UUID paymentId = created.getBody().id();

        await().atMost(Duration.ofSeconds(20)).untilAsserted(() -> {
            PaymentResponse current = getPayment(paymentId);
            assertThat(current.status()).isEqualTo(PaymentStatus.FAILED);
            assertThat(current.failureReason()).contains("fatal");
        });

        await().atMost(Duration.ofSeconds(10)).untilAsserted(() -> {
            DeadLetterResponse[] deadLetters = restTemplate.getForObject("/api/v1/dead-letters", DeadLetterResponse[].class);
            assertThat(deadLetters).isNotNull();
            assertThat(deadLetters)
                    .anyMatch(item -> paymentId.equals(item.paymentId()));
        });
    }

    @Test
    void transientFailureRetriesThenDeadLetters() {
        String key = "transient-" + UUID.randomUUID();
        ResponseEntity<PaymentResponse> created = postPayment(key, request(SimulateFailureMode.TRANSIENT));
        UUID paymentId = created.getBody().id();

        await().atMost(Duration.ofSeconds(25)).untilAsserted(() -> {
            PaymentResponse current = getPayment(paymentId);
            assertThat(current.status()).isEqualTo(PaymentStatus.FAILED);
        });

        DeadLetterResponse[] deadLetters = restTemplate.getForObject("/api/v1/dead-letters", DeadLetterResponse[].class);
        assertThat(deadLetters)
                .anyMatch(item -> paymentId.equals(item.paymentId())
                        && item.exceptionMessage() != null
                        && item.exceptionMessage().toLowerCase().contains("timeout"));
    }

    private ResponseEntity<PaymentResponse> postPayment(String idempotencyKey, CreatePaymentRequest body) {
        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.APPLICATION_JSON);
        headers.set("Idempotency-Key", idempotencyKey);
        return restTemplate.exchange(
                "/api/v1/payments",
                HttpMethod.POST,
                new HttpEntity<>(body, headers),
                PaymentResponse.class
        );
    }

    private PaymentResponse getPayment(UUID id) {
        return restTemplate.getForObject("/api/v1/payments/{id}", PaymentResponse.class, id);
    }

    private static CreatePaymentRequest request(SimulateFailureMode mode) {
        return new CreatePaymentRequest("ACC-100", "ACC-200", new BigDecimal("42.00"), "USD", mode);
    }
}
