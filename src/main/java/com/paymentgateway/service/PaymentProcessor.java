package com.paymentgateway.service;

import java.math.BigDecimal;

public interface PaymentProcessor {
    default boolean supportsHostedCheckout() {
        return false;
    }

    default String getPublicKey() {
        return null;
    }

    default ProcessorResult createCheckoutOrder(String paymentId,
                                                BigDecimal amount,
                                                String currency,
                                                String paymentMethod,
                                                String merchantId) {
        throw new UnsupportedOperationException("Hosted checkout is not supported by this processor");
    }

    default ProcessorResult verifyHostedPayment(String paymentId,
                                                String orderId,
                                                String providerPaymentId,
                                                String signature) {
        throw new UnsupportedOperationException("Hosted checkout verification is not supported by this processor");
    }

    ProcessorResult charge(String paymentId, BigDecimal amount, String cardNumber);

    ProcessorResult refund(String paymentId, BigDecimal amount);
}
