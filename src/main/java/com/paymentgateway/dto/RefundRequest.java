package com.paymentgateway.dto;

import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import java.math.BigDecimal;

public record RefundRequest(
        @NotNull(message = "amount is required")
        @DecimalMin(value = "0.01", message = "refund amount must be at least 0.01")
        BigDecimal amount,

        @NotBlank(message = "requestedByAccountId is required")
        String requestedByAccountId,

        @NotBlank(message = "approverAccountId is required")
        String approverAccountId
) {
}
