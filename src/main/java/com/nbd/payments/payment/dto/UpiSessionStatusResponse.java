package com.nbd.payments.payment.dto;

import java.time.OffsetDateTime;

public record UpiSessionStatusResponse(
        String sessionId,
        String status,
        String errorCode,
        OffsetDateTime completedAt
) {}