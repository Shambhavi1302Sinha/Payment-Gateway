package com.paymentgateway.service;

import java.math.BigDecimal;
import java.util.UUID;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

@Component
@ConditionalOnProperty(name = "payment.processor.mode", havingValue = "mock")
public class MockPaymentProcessor implements PaymentProcessor {

    @Override
    public ProcessorResult charge(String paymentId, BigDecimal amount, String cardNumber) {
        if (cardNumber.endsWith("0000")) {
            return new ProcessorResult(false, "DECLINED-" + paymentId, "Payment declined by processor");
        }
        return new ProcessorResult(
                true,
                "TXN-" + UUID.randomUUID().toString().substring(0, 8).toUpperCase(),
                "Payment captured successfully"
        );
    }

    @Override
    public ProcessorResult refund(String paymentId, BigDecimal amount) {
        return new ProcessorResult(
                true,
                "RFND-" + UUID.randomUUID().toString().substring(0, 8).toUpperCase(),
                "Refund processed successfully"
        );
    }
}
