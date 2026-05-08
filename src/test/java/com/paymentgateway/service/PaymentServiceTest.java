package com.paymentgateway.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.paymentgateway.dto.PaymentRequest;
import com.paymentgateway.dto.PaymentResponse;
import com.paymentgateway.dto.RefundRequest;
import com.paymentgateway.dto.VerifyMpinRequest;
import com.paymentgateway.dto.VerifyOtpRequest;
import com.paymentgateway.exception.PaymentProcessingException;
import com.paymentgateway.model.PaymentStatus;
import com.paymentgateway.repository.PaymentRepository;
import java.math.BigDecimal;
import java.time.Instant;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.annotation.DirtiesContext;

@SpringBootTest
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_EACH_TEST_METHOD)
class PaymentServiceTest {

    @Autowired
    private PaymentService paymentService;

    @Autowired
    private PaymentRepository paymentRepository;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Test
    void shouldCreatePaymentAndRequireOtpBeforeCapture() {
        PaymentResponse response = paymentService.createPayment(validRequest("4111111111111111"));

        assertThat(response.paymentId()).isNotBlank();
        assertThat(response.status()).isEqualTo(PaymentStatus.OTP_PENDING);
        assertThat(response.maskedCardNumber()).isEqualTo("************1111");
        assertThat(response.maskedUpiId()).isNull();
        assertThat(response.customerEmail()).isEqualTo("customer-1111@card.local");
        assertThat(response.otpRequired()).isTrue();
        assertThat(response.demoOtp()).hasSize(6);
        assertThat(response.pendingRefundAmount()).isNull();
        assertThat(response.refundEligible()).isFalse();
        assertThat(response.refundDeadline()).isAfter(response.createdAt());
        assertThat(paymentRepository.findAll()).hasSize(1);
    }

    @Test
    void shouldDeclinePaymentForConfiguredCardPattern() {
        PaymentResponse response = paymentService.createPayment(validRequest("4111111111110000"));
        PaymentResponse verified = paymentService.verifyOtp(
                response.paymentId(),
                new VerifyOtpRequest(response.demoOtp())
        );

        assertThat(verified.status()).isEqualTo(PaymentStatus.FAILED);
        assertThat(verified.message()).contains("declined");
    }

    @Test
    void shouldVerifyOtpAndCapturePayment() {
        PaymentResponse created = paymentService.createPayment(validRequest("4111111111111111"));

        PaymentResponse captured = paymentService.verifyOtp(
                created.paymentId(),
                new VerifyOtpRequest(created.demoOtp())
        );

        assertThat(captured.status()).isEqualTo(PaymentStatus.CAPTURED);
        assertThat(captured.otpRequired()).isFalse();
        assertThat(captured.otpVerified()).isTrue();
        assertThat(captured.demoOtp()).isNull();
        assertThat(captured.refundEligible()).isTrue();
    }

    @Test
    void shouldCreateUpiPaymentAndRequireMpinBeforeCapture() {
        PaymentResponse response = paymentService.createPayment(validUpiRequest("demo@upi"));

        assertThat(response.status()).isEqualTo(PaymentStatus.MPIN_PENDING);
        assertThat(response.paymentMethod()).isEqualTo("UPI");
        assertThat(response.otpRequired()).isFalse();
        assertThat(response.mpinRequired()).isTrue();
        assertThat(response.maskedCardNumber()).isNull();
        assertThat(response.maskedUpiId()).isEqualTo("de***@upi");
        assertThat(response.customerEmail()).isEqualTo("upi-demo-at-upi@upi.local");
        assertThat(response.demoMpin()).hasSize(4);
    }

    @Test
    void shouldVerifyMpinAndCaptureUpiPayment() {
        PaymentResponse created = paymentService.createPayment(validUpiRequest("demo@upi"));

        PaymentResponse captured = paymentService.verifyMpin(
                created.paymentId(),
                new VerifyMpinRequest(created.demoMpin())
        );

        assertThat(captured.status()).isEqualTo(PaymentStatus.CAPTURED);
        assertThat(captured.mpinRequired()).isFalse();
        assertThat(captured.demoMpin()).isNull();
    }

    @Test
    void shouldRejectInvalidOtp() {
        PaymentResponse created = paymentService.createPayment(validRequest("4111111111111111"));

        assertThatThrownBy(() -> paymentService.verifyOtp(
                created.paymentId(),
                new VerifyOtpRequest("000000")
        )).isInstanceOf(PaymentProcessingException.class)
                .hasMessageContaining("Invalid OTP");
    }

    @Test
    void shouldCreateRefundRequestWithoutProcessingRefund() {
        PaymentResponse created = capturePayment(validRequest("4111111111111111"));

        PaymentResponse partialRequested = paymentService.refundPayment(
                created.paymentId(),
                new RefundRequest(new BigDecimal("40.00"), "ops-maker", "ops-checker")
        );

        assertThat(partialRequested.status()).isEqualTo(PaymentStatus.REFUND_PENDING_APPROVAL);
        assertThat(partialRequested.pendingRefundAmount()).isEqualByComparingTo("40.00");
        assertThat(partialRequested.refundedAmount()).isEqualByComparingTo("0.00");
        assertThat(partialRequested.message()).contains("pending approval");
    }

    @Test
    void shouldRejectRefundOverCapturedAmount() {
        PaymentResponse created = capturePayment(validRequest("4111111111111111"));

        assertThatThrownBy(() -> paymentService.refundPayment(
                created.paymentId(),
                new RefundRequest(new BigDecimal("120.00"), "ops-maker", "ops-checker")
        )).isInstanceOf(PaymentProcessingException.class)
                .hasMessageContaining("exceeds");
    }

    @Test
    void shouldRejectRefundAfterRefundWindowExpires() {
        PaymentResponse created = capturePayment(validRequest("4111111111111111"));
        Instant expiredCreatedAt = Instant.now().minusSeconds(25L * 60L * 60L);
        jdbcTemplate.update(
                "update payments set created_at = ?, updated_at = ? where id = ?",
                expiredCreatedAt,
                expiredCreatedAt,
                created.paymentId()
        );

        assertThatThrownBy(() -> paymentService.refundPayment(
                created.paymentId(),
                new RefundRequest(new BigDecimal("10.00"), "ops-maker", "ops-checker")
        )).isInstanceOf(PaymentProcessingException.class)
                .hasMessageContaining("window has expired");

        PaymentResponse refreshed = paymentService.getPayment(created.paymentId());
        assertThat(refreshed.refundEligible()).isFalse();
    }

    private PaymentRequest validRequest(String cardNumber) {
        return new PaymentRequest(
                "merchant-demo",
                new BigDecimal("100.00"),
                "INR",
                "CARD",
                cardNumber,
                null,
                "12",
                "2099",
                "123"
        );
    }

    private PaymentRequest validUpiRequest(String upiId) {
        return new PaymentRequest(
                "merchant-demo",
                new BigDecimal("100.00"),
                "INR",
                "UPI",
                null,
                upiId,
                null,
                null,
                null
        );
    }

    private PaymentResponse capturePayment(PaymentRequest request) {
        PaymentResponse created = paymentService.createPayment(request);
        return paymentService.verifyOtp(created.paymentId(), new VerifyOtpRequest(created.demoOtp()));
    }
}
