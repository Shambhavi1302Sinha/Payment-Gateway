package com.paymentgateway.model;

public enum PaymentStatus {
    INITIATED,
    OTP_PENDING,
    MPIN_PENDING,
    AUTHORIZED,
    CAPTURED,
    REFUND_PENDING_APPROVAL,
    FAILED,
    REFUNDED,
    PARTIALLY_REFUNDED
}
