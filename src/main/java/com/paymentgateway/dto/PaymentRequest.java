package com.paymentgateway.dto;

import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotNull;
import java.math.BigDecimal;

public record PaymentRequest(
        String merchantId,

        @NotNull(message = "amount is required")
        @DecimalMin(value = "1.00", message = "amount must be at least 1.00")
        BigDecimal amount,

        String currency,

        String paymentMethod,

        String cardNumber,

        String upiId,

        String expiryMonth,

        String expiryYear,

        String cvv
) {
}
