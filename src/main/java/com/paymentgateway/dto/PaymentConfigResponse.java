package com.paymentgateway.dto;

public record PaymentConfigResponse(
        boolean hostedCheckoutEnabled,
        String checkoutKeyId
) {
}
