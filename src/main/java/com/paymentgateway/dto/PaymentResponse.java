package com.paymentgateway.dto;

import com.paymentgateway.model.PaymentStatus;
import java.math.BigDecimal;
import java.time.Instant;

public record PaymentResponse(
        String paymentId,
        String merchantId,
        String customerEmail,
        BigDecimal amount,
        BigDecimal refundedAmount,
        String currency,
        String paymentMethod,
        String maskedCardNumber,
        String maskedUpiId,
        PaymentStatus status,
        String processorReference,
        String message,
        boolean otpRequired,
        boolean mpinRequired,
        boolean otpVerified,
        String demoOtp,
        String demoMpin,
        Instant otpExpiresAt,
        boolean checkoutEnabled,
        String checkoutKeyId,
        String checkoutOrderId,
        BigDecimal pendingRefundAmount,
        String refundRequestedByAccountId,
        String refundApproverAccountId,
        Instant refundRequestedAt,
        boolean refundEligible,
        Instant refundDeadline,
        Instant createdAt,
        Instant updatedAt
) {
}
