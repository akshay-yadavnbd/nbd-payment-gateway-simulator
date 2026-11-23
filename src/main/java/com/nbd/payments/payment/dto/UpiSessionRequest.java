package com.nbd.payments.payment.dto;

import jakarta.validation.constraints.NotBlank;

public record UpiSessionRequest(

        @NotBlank(message = "UPI payment outcome is required")
        String selectedOutcome

) {}