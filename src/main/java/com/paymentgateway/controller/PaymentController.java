package com.paymentgateway.controller;

import com.paymentgateway.dto.HostedPaymentVerificationRequest;
import com.paymentgateway.dto.PaymentRequest;
import com.paymentgateway.dto.PaymentConfigResponse;
import com.paymentgateway.dto.PaymentResponse;
import com.paymentgateway.dto.RefundRequest;
import com.paymentgateway.dto.VerifyMpinRequest;
import com.paymentgateway.dto.VerifyOtpRequest;
import com.paymentgateway.service.PaymentService;
import jakarta.validation.Valid;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/payments")
public class PaymentController {

    private final PaymentService paymentService;

    public PaymentController(PaymentService paymentService) {
        this.paymentService = paymentService;
    }

    @GetMapping("/config")
    public PaymentConfigResponse getConfig() {
        return new PaymentConfigResponse(
                paymentService.isHostedCheckoutEnabled(),
                paymentService.getCheckoutKeyId()
        );
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public PaymentResponse createPayment(@Valid @RequestBody PaymentRequest request) {
        return paymentService.createPayment(request);
    }

    @PostMapping("/{paymentId}/otp/verify")
    public PaymentResponse verifyOtp(@PathVariable String paymentId,
                                     @Valid @RequestBody VerifyOtpRequest request) {
        return paymentService.verifyOtp(paymentId, request);
    }

    @PostMapping("/{paymentId}/mpin/verify")
    public PaymentResponse verifyMpin(@PathVariable String paymentId,
                                      @Valid @RequestBody VerifyMpinRequest request) {
        return paymentService.verifyMpin(paymentId, request);
    }

    @PostMapping("/{paymentId}/confirm")
    public PaymentResponse confirmHostedPayment(@PathVariable String paymentId,
                                                @Valid @RequestBody HostedPaymentVerificationRequest request) {
        return paymentService.confirmHostedPayment(paymentId, request);
    }

    @GetMapping("/{paymentId}")
    public PaymentResponse getPayment(@PathVariable String paymentId) {
        return paymentService.getPayment(paymentId);
    }

    @GetMapping
    public List<PaymentResponse> listPayments() {
        return paymentService.getAllPayments();
    }

    @PostMapping("/{paymentId}/refund")
    public PaymentResponse refundPayment(@PathVariable String paymentId,
                                         @Valid @RequestBody RefundRequest request) {
        return paymentService.refundPayment(paymentId, request);
    }
}
