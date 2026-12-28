package com.example.payments.api;

import com.example.payments.api.dto.CreatePaymentRequest;
import com.example.payments.domain.CreatePaymentResult;
import com.example.payments.domain.PaymentIngestionService;
import com.example.payments.domain.PaymentStatus;
import com.example.payments.exception.GlobalExceptionHandler;
import com.example.payments.exception.PaymentNotFoundException;
import com.example.payments.persistence.PaymentEntity;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(controllers = PaymentController.class)
@Import(GlobalExceptionHandler.class)
class PaymentControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @MockitoBean
    private PaymentIngestionService paymentIngestionService;

    @Test
    void createReturns201ForNewPayment() throws Exception {
        PaymentEntity payment = payment("key-1", PaymentStatus.PENDING);
        when(paymentIngestionService.create(eq("key-1"), any(CreatePaymentRequest.class)))
                .thenReturn(new CreatePaymentResult(payment, true));

        mockMvc.perform(post("/api/v1/payments")
                        .header("Idempotency-Key", "key-1")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(validBody())))
                .andExpect(status().isCreated())
                .andExpect(header().exists("Location"))
                .andExpect(jsonPath("$.id").value(payment.getId().toString()))
                .andExpect(jsonPath("$.status").value("PENDING"));
    }

    @Test
    void duplicateIdempotencyKeyReturns200WithExistingPayment() throws Exception {
        PaymentEntity payment = payment("key-dup", PaymentStatus.COMPLETED);
        when(paymentIngestionService.create(eq("key-dup"), any(CreatePaymentRequest.class)))
                .thenReturn(new CreatePaymentResult(payment, false));

        mockMvc.perform(post("/api/v1/payments")
                        .header("Idempotency-Key", "key-dup")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(validBody())))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(payment.getId().toString()))
                .andExpect(jsonPath("$.status").value("COMPLETED"));
    }

    @Test
    void missingIdempotencyKeyReturnsProblemDetail() throws Exception {
        mockMvc.perform(post("/api/v1/payments")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(validBody())))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.title").value("Bad request"))
                .andExpect(jsonPath("$.status").value(400));
    }

    @Test
    void invalidBodyReturnsProblemDetail() throws Exception {
        mockMvc.perform(post("/api/v1/payments")
                        .header("Idempotency-Key", "key-bad")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"fromAccount":"","toAccount":"ACC-2","amount":0,"currency":"US"}
                                """))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.title").value("Validation failed"))
                .andExpect(jsonPath("$.errors").exists());
    }

    @Test
    void getUnknownPaymentReturns404ProblemDetail() throws Exception {
        UUID id = UUID.randomUUID();
        when(paymentIngestionService.getById(id)).thenThrow(new PaymentNotFoundException(id));

        mockMvc.perform(get("/api/v1/payments/{id}", id))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.title").value("Payment not found"))
                .andExpect(jsonPath("$.status").value(404));
    }

    private static CreatePaymentRequest validBody() {
        return new CreatePaymentRequest("ACC-1", "ACC-2", new BigDecimal("15.00"), "USD", null);
    }

    private static PaymentEntity payment(String key, PaymentStatus status) {
        PaymentEntity entity = new PaymentEntity(
                UUID.randomUUID(),
                key,
                "ACC-1",
                "ACC-2",
                new BigDecimal("15.00"),
                "USD",
                null,
                Instant.parse("2026-01-01T00:00:00Z")
        );
        if (status == PaymentStatus.COMPLETED) {
            entity.markCompleted(Instant.parse("2026-01-01T00:00:01Z"));
        }
        return entity;
    }
}
