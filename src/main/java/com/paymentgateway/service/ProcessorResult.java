package com.paymentgateway.service;

public record ProcessorResult(
        boolean success,
        String processorReference,
        String message
) {
}
