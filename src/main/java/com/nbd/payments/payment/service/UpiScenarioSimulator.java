package com.nbd.payments.payment.service;

import org.springframework.stereotype.Component;

import java.util.Map;
import java.util.Set;

@Component
public class UpiScenarioSimulator {

    private static final Set<String> SUPPORTED_OUTCOMES = Set.of(
            "SUCCESS",
            "UPI_INSUFFICIENT_BALANCE",
            "UPI_BANK_DECLINED",
            "UPI_APP_UNAVAILABLE",
            "UPI_LIMIT_EXCEEDED",
            "UPI_TECHNICAL_ERROR"
    );

    private static final Map<String, String> MESSAGES = Map.of(
            "SUCCESS", "UPI payment successful",
            "UPI_INSUFFICIENT_BALANCE", "Insufficient UPI account balance",
            "UPI_BANK_DECLINED", "UPI transaction declined by the bank",
            "UPI_APP_UNAVAILABLE", "UPI app or service is unavailable",
            "UPI_LIMIT_EXCEEDED", "UPI transaction limit exceeded",
            "UPI_TECHNICAL_ERROR", "UPI transaction could not be processed"
    );

    public boolean isSupported(String outcome) {
        return outcome != null && SUPPORTED_OUTCOMES.contains(outcome);
    }

    public String simulatedOutcomeFor(String selectedOutcome) {
        if (!isSupported(selectedOutcome)) {
            throw new IllegalArgumentException(
                    "Unsupported UPI payment outcome"
            );
        }

        return "SUCCESS".equals(selectedOutcome)
                ? "SUCCESS"
                : "FAIL";
    }

    public String errorCodeFor(String selectedOutcome) {
        if (!isSupported(selectedOutcome)) {
            throw new IllegalArgumentException(
                    "Unsupported UPI payment outcome"
            );
        }

        return "SUCCESS".equals(selectedOutcome)
                ? null
                : selectedOutcome;
    }

    public String messageFor(String selectedOutcome) {
        if (!isSupported(selectedOutcome)) {
            return "Unknown UPI payment outcome";
        }

        return MESSAGES.get(selectedOutcome);
    }
}
