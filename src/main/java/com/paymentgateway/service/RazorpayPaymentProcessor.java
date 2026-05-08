package com.paymentgateway.service;

import com.paymentgateway.exception.PaymentProcessingException;
import com.razorpay.RazorpayClient;
import com.razorpay.RazorpayException;
import com.razorpay.Utils;
import java.math.BigDecimal;
import java.math.RoundingMode;
import org.json.JSONObject;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

@Component
@ConditionalOnProperty(name = "payment.processor.mode", havingValue = "razorpay", matchIfMissing = true)
public class RazorpayPaymentProcessor implements PaymentProcessor {
    private final String keyId;
    private final String keySecret;

    public RazorpayPaymentProcessor(@Value("${razorpay.key.id}") String keyId,
                                    @Value("${razorpay.key.secret}") String keySecret) {
        this.keyId = keyId;
        this.keySecret = keySecret;
    }

    @Override
    public boolean supportsHostedCheckout() {
        return true;
    }

    @Override
    public String getPublicKey() {
        return keyId;
    }

    @Override
    public ProcessorResult createCheckoutOrder(String paymentId,
                                               BigDecimal amount,
                                               String currency,
                                               String paymentMethod,
                                               String merchantId) {
        try {
            JSONObject orderRequest = new JSONObject();
            orderRequest.put("amount", toSubunits(amount));
            orderRequest.put("currency", currency);
            orderRequest.put("receipt", paymentId);
            orderRequest.put("payment_capture", 1);

            JSONObject notes = new JSONObject();
            notes.put("paymentId", paymentId);
            notes.put("merchantId", merchantId);
            notes.put("paymentMethod", paymentMethod);
            orderRequest.put("notes", notes);

            String orderId = getClient().orders.create(orderRequest).get("id");
            return new ProcessorResult(true, orderId, "Razorpay order created");
        } catch (RazorpayException ex) {
            throw new PaymentProcessingException("Unable to create Razorpay order: " + ex.getMessage());
        }
    }

    @Override
    public ProcessorResult verifyHostedPayment(String paymentId,
                                               String orderId,
                                               String providerPaymentId,
                                               String signature) {
        try {
            JSONObject attributes = new JSONObject();
            attributes.put("razorpay_order_id", orderId);
            attributes.put("razorpay_payment_id", providerPaymentId);
            attributes.put("razorpay_signature", signature);

            boolean valid = Utils.verifyPaymentSignature(attributes, keySecret);
            if (!valid) {
                return new ProcessorResult(false, providerPaymentId, "Razorpay signature verification failed");
            }

            return new ProcessorResult(true, providerPaymentId, "Payment captured successfully via Razorpay");
        } catch (RazorpayException ex) {
            throw new PaymentProcessingException("Unable to verify Razorpay payment: " + ex.getMessage());
        }
    }

    @Override
    public ProcessorResult charge(String paymentId, BigDecimal amount, String cardNumber) {
        throw new UnsupportedOperationException("Hosted checkout handles payment capture for Razorpay");
    }

    @Override
    public ProcessorResult refund(String paymentId, BigDecimal amount) {
        throw new UnsupportedOperationException("Refund approval remains outside this application");
    }

    private RazorpayClient getClient() throws RazorpayException {
        return new RazorpayClient(keyId, keySecret);
    }

    private int toSubunits(BigDecimal amount) {
        return amount.multiply(BigDecimal.valueOf(100))
                .setScale(0, RoundingMode.HALF_UP)
                .intValueExact();
    }
}
