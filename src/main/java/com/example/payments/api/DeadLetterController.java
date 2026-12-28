package com.example.payments.api;

import com.example.payments.api.dto.DeadLetterResponse;
import com.example.payments.domain.DeadLetterService;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping("/api/v1/dead-letters")
public class DeadLetterController {

    private final DeadLetterService deadLetterService;

    public DeadLetterController(DeadLetterService deadLetterService) {
        this.deadLetterService = deadLetterService;
    }

    @GetMapping
    public List<DeadLetterResponse> list() {
        return deadLetterService.latest().stream()
                .map(DeadLetterResponse::from)
                .toList();
    }
}
