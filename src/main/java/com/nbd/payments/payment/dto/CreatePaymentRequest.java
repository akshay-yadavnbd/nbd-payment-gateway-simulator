package com.nbd.payments.payment.dto;

import java.util.List;

import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

public record CreatePaymentRequest(

    @NotNull
    @Min(value = 100, message = "Amount can't be blank, minimum amount should be ₹1.00")
    Long amountPaise,

    @NotNull
    @Pattern(regexp = "INR", message = "Only INR is supported")
    String currency,

    String returnUrl,

    @Size(min = 1, message = "At least one payment method must be selected")
    List<String> paymentMethods



) {
    public CreatePaymentRequest {
        paymentMethods = paymentMethods == null
                ? List.of("CARD")
                : List.copyOf(paymentMethods);
    }
}
