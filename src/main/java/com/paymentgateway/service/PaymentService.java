package com.paymentgateway.service;

import com.paymentgateway.dto.PaymentRequest;
import com.paymentgateway.dto.PaymentResponse;
import com.paymentgateway.dto.RefundRequest;
import com.paymentgateway.dto.HostedPaymentVerificationRequest;
import com.paymentgateway.dto.VerifyMpinRequest;
import com.paymentgateway.dto.VerifyOtpRequest;
import com.paymentgateway.exception.PaymentNotFoundException;
import com.paymentgateway.exception.PaymentProcessingException;
import com.paymentgateway.model.Payment;
import com.paymentgateway.model.PaymentStatus;
import com.paymentgateway.repository.PaymentRepository;
import java.math.BigDecimal;
import java.time.Duration;
import java.time.Instant;
import java.time.YearMonth;
import java.util.List;
import java.util.Locale;
import java.util.Random;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class PaymentService {
    private static final Duration OTP_TTL = Duration.ofMinutes(5);
    private static final String PAYMENT_METHOD_CARD = "CARD";
    private static final String PAYMENT_METHOD_UPI = "UPI";
    private static final String PROCESSOR_REFERENCE_OTP_PENDING = "OTP-PENDING";
    private static final String PROCESSOR_REFERENCE_MPIN_PENDING = "MPIN-PENDING";

    private final PaymentRepository paymentRepository;
    private final PaymentProcessor paymentProcessor;
    private final Duration refundWindow;
    private final Random random = new Random();

    public PaymentService(PaymentRepository paymentRepository,
                          PaymentProcessor paymentProcessor,
                          @Value("${payment.refund.window-hours:24}") long refundWindowHours) {
        this.paymentRepository = paymentRepository;
        this.paymentProcessor = paymentProcessor;
        this.refundWindow = Duration.ofHours(refundWindowHours);
    }

    public boolean isHostedCheckoutEnabled() {
        return paymentProcessor.supportsHostedCheckout();
    }

    public String getCheckoutKeyId() {
        return paymentProcessor.getPublicKey();
    }

    @Transactional
    public PaymentResponse createPayment(PaymentRequest request) {
        validatePaymentRequest(request);
        String normalizedMethod = request.paymentMethod().toUpperCase(Locale.ROOT);
        boolean hostedCheckout = paymentProcessor.supportsHostedCheckout();

        Payment payment = new Payment();
        payment.setId(UUID.randomUUID().toString());
        payment.setMerchantId(request.merchantId());
        payment.setCustomerEmail(deriveCustomerEmail(request, hostedCheckout));
        payment.setAmount(request.amount());
        payment.setRefundedAmount(BigDecimal.ZERO);
        payment.setCurrency(request.currency().toUpperCase(Locale.ROOT));
        payment.setPaymentMethod(normalizedMethod);
        payment.setMaskedCardNumber(hostedCheckout ? null : maskCard(request.cardNumber()));
        payment.setMaskedUpiId(hostedCheckout ? null : maskUpiId(request.upiId()));

        if (hostedCheckout) {
            ProcessorResult result = paymentProcessor.createCheckoutOrder(
                    payment.getId(),
                    request.amount(),
                    payment.getCurrency(),
                    normalizedMethod,
                    request.merchantId()
            );
            payment.setStatus(PaymentStatus.INITIATED);
            payment.setProcessorReference(result.processorReference());
            payment.setMessage(result.message());
        } else if (isCardPayment(request)) {
            payment.setStatus(PaymentStatus.OTP_PENDING);
            payment.setProcessorReference(PROCESSOR_REFERENCE_OTP_PENDING);
            payment.setOtpCode(generateOtp());
            payment.setOtpExpiresAt(Instant.now().plus(OTP_TTL));
            payment.setMessage("OTP sent to card holder. Verify OTP to complete payment");
        } else {
            payment.setStatus(PaymentStatus.MPIN_PENDING);
            payment.setProcessorReference(PROCESSOR_REFERENCE_MPIN_PENDING);
            payment.setOtpCode(generateMpin());
            payment.setOtpExpiresAt(Instant.now().plus(OTP_TTL));
            payment.setMessage("UPI MPIN required. Verify MPIN to complete payment");
        }

        Payment savedPayment = paymentRepository.save(payment);
        return toResponse(savedPayment);
    }

    @Transactional
    public PaymentResponse confirmHostedPayment(String paymentId, HostedPaymentVerificationRequest request) {
        if (!paymentProcessor.supportsHostedCheckout()) {
            throw new PaymentProcessingException("Hosted payment verification is not enabled");
        }

        Payment payment = findPayment(paymentId);
        if (payment.getStatus() != PaymentStatus.INITIATED) {
            throw new PaymentProcessingException("Payment is not awaiting Razorpay confirmation");
        }

        if (!request.razorpayOrderId().equals(payment.getProcessorReference())) {
            throw new PaymentProcessingException("Razorpay order ID does not match this payment");
        }

        ProcessorResult result = paymentProcessor.verifyHostedPayment(
                paymentId,
                request.razorpayOrderId(),
                request.razorpayPaymentId(),
                request.razorpaySignature()
        );

        payment.setProcessorReference(result.processorReference());
        payment.setMessage(result.message());
        payment.setStatus(result.success() ? PaymentStatus.CAPTURED : PaymentStatus.FAILED);

        return toResponse(paymentRepository.save(payment));
    }

    @Transactional
    public PaymentResponse verifyOtp(String paymentId, VerifyOtpRequest request) {
        Payment payment = findPayment(paymentId);

        if (payment.getStatus() != PaymentStatus.OTP_PENDING) {
            throw new PaymentProcessingException("OTP verification is not pending for this payment");
        }

        return completeAuthentication(payment, request.otp(), "OTP expired", "Invalid OTP");
    }

    @Transactional
    public PaymentResponse verifyMpin(String paymentId, VerifyMpinRequest request) {
        Payment payment = findPayment(paymentId);

        if (payment.getStatus() != PaymentStatus.MPIN_PENDING) {
            throw new PaymentProcessingException("MPIN verification is not pending for this payment");
        }

        return completeAuthentication(payment, request.mpin(), "MPIN expired", "Invalid MPIN");
    }

    @Transactional(readOnly = true)
    public PaymentResponse getPayment(String paymentId) {
        return toResponse(findPayment(paymentId));
    }

    @Transactional(readOnly = true)
    public List<PaymentResponse> getAllPayments() {
        return paymentRepository.findAll()
                .stream()
                .map(this::toResponse)
                .toList();
    }

    @Transactional
    public PaymentResponse refundPayment(String paymentId, RefundRequest request) {
        Payment payment = findPayment(paymentId);
        validateRefundablePayment(payment);

        if (payment.getStatus() == PaymentStatus.REFUND_PENDING_APPROVAL) {
            throw new PaymentProcessingException("A refund request is already pending approval");
        }

        if (request.requestedByAccountId().equalsIgnoreCase(request.approverAccountId())) {
            throw new PaymentProcessingException("Refund approver must be a different account");
        }

        BigDecimal remainingRefundable = payment.getAmount().subtract(payment.getRefundedAmount());
        if (request.amount().compareTo(remainingRefundable) > 0) {
            throw new PaymentProcessingException("Refund amount exceeds captured amount");
        }

        payment.setPendingRefundAmount(request.amount());
        payment.setRefundRequestedByAccountId(request.requestedByAccountId());
        payment.setRefundApproverAccountId(request.approverAccountId());
        payment.setRefundRequestedAt(Instant.now());
        payment.setStatus(PaymentStatus.REFUND_PENDING_APPROVAL);
        payment.setMessage("Refund request pending approval from " + request.approverAccountId());

        return toResponse(paymentRepository.save(payment));
    }

    private Payment findPayment(String paymentId) {
        return paymentRepository.findById(paymentId)
                .orElseThrow(() -> new PaymentNotFoundException(paymentId));
    }

    private PaymentResponse toResponse(Payment payment) {
        return new PaymentResponse(
                payment.getId(),
                payment.getMerchantId(),
                payment.getCustomerEmail(),
                payment.getAmount(),
                payment.getRefundedAmount(),
                payment.getCurrency(),
                payment.getPaymentMethod(),
                payment.getMaskedCardNumber(),
                payment.getMaskedUpiId(),
                payment.getStatus(),
                payment.getProcessorReference(),
                payment.getMessage(),
                payment.getStatus() == PaymentStatus.OTP_PENDING,
                payment.getStatus() == PaymentStatus.MPIN_PENDING,
                payment.getOtpVerifiedAt() != null,
                payment.getStatus() == PaymentStatus.OTP_PENDING ? payment.getOtpCode() : null,
                payment.getStatus() == PaymentStatus.MPIN_PENDING ? payment.getOtpCode() : null,
                payment.getOtpExpiresAt(),
                paymentProcessor.supportsHostedCheckout() && payment.getStatus() == PaymentStatus.INITIATED,
                paymentProcessor.supportsHostedCheckout() ? paymentProcessor.getPublicKey() : null,
                paymentProcessor.supportsHostedCheckout() && payment.getStatus() == PaymentStatus.INITIATED
                        ? payment.getProcessorReference()
                        : null,
                payment.getPendingRefundAmount(),
                payment.getRefundRequestedByAccountId(),
                payment.getRefundApproverAccountId(),
                payment.getRefundRequestedAt(),
                isRefundEligible(payment),
                getRefundDeadline(payment),
                payment.getCreatedAt(),
                payment.getUpdatedAt()
        );
    }

    private void validateRefundablePayment(Payment payment) {
        if (payment.getStatus() == PaymentStatus.FAILED) {
            throw new PaymentProcessingException("Cannot refund a failed payment");
        }

        if (payment.getStatus() == PaymentStatus.OTP_PENDING) {
            throw new PaymentProcessingException("Cannot refund a payment before OTP verification");
        }

        if (payment.getStatus() == PaymentStatus.MPIN_PENDING) {
            throw new PaymentProcessingException("Cannot refund a payment before MPIN verification");
        }

        if (payment.getStatus() == PaymentStatus.REFUNDED) {
            throw new PaymentProcessingException("Payment is already fully refunded");
        }

        if (!isRefundWithinWindow(payment)) {
            throw new PaymentProcessingException("Refund window has expired for this payment");
        }
    }

    private boolean isRefundEligible(Payment payment) {
        return payment.getStatus() != PaymentStatus.FAILED
                && payment.getStatus() != PaymentStatus.OTP_PENDING
                && payment.getStatus() != PaymentStatus.MPIN_PENDING
                && payment.getStatus() != PaymentStatus.REFUNDED
                && payment.getStatus() != PaymentStatus.REFUND_PENDING_APPROVAL
                && payment.getAmount().compareTo(payment.getRefundedAmount()) > 0
                && isRefundWithinWindow(payment);
    }

    private boolean isRefundWithinWindow(Payment payment) {
        return Instant.now().isBefore(getRefundDeadline(payment));
    }

    private Instant getRefundDeadline(Payment payment) {
        return payment.getCreatedAt().plus(refundWindow);
    }

    private String maskCard(String cardNumber) {
        if (cardNumber == null || cardNumber.isBlank()) {
            return null;
        }
        return "************" + cardNumber.substring(cardNumber.length() - 4);
    }

    private String maskUpiId(String upiId) {
        if (upiId == null || upiId.isBlank()) {
            return null;
        }
        int atIndex = upiId.indexOf('@');
        if (atIndex <= 1) {
            return "***" + upiId.substring(Math.max(0, atIndex));
        }
        return upiId.substring(0, 2) + "***" + upiId.substring(atIndex);
    }

    private String deriveCustomerEmail(PaymentRequest request, boolean hostedCheckout) {
        if (hostedCheckout) {
            return "checkout-" + request.paymentMethod().toLowerCase(Locale.ROOT) + "@payment.local";
        }
        if (isCardPayment(request)) {
            String lastFour = request.cardNumber().substring(request.cardNumber().length() - 4);
            return "customer-" + lastFour + "@card.local";
        }
        String upiHandle = request.upiId().replace("@", "-at-").toLowerCase(Locale.ROOT);
        return "upi-" + upiHandle + "@upi.local";
    }

    private String generateOtp() {
        return "%06d".formatted(random.nextInt(1_000_000));
    }

    private String generateMpin() {
        return "%04d".formatted(random.nextInt(10_000));
    }

    private PaymentResponse completeAuthentication(Payment payment,
                                                   String providedCode,
                                                   String expiredMessage,
                                                   String invalidMessage) {
        if (payment.getOtpExpiresAt() == null || Instant.now().isAfter(payment.getOtpExpiresAt())) {
            payment.setStatus(PaymentStatus.FAILED);
            payment.setMessage(expiredMessage);
            paymentRepository.save(payment);
            throw new PaymentProcessingException(expiredMessage);
        }

        if (!providedCode.equals(payment.getOtpCode())) {
            throw new PaymentProcessingException(invalidMessage);
        }

        payment.setStatus(PaymentStatus.AUTHORIZED);
        payment.setOtpVerifiedAt(Instant.now());
        payment.setMessage(PAYMENT_METHOD_CARD.equals(payment.getPaymentMethod()) ? "OTP verified" : "MPIN verified");

        ProcessorResult result = paymentProcessor.charge(payment.getId(), payment.getAmount(), resolveProcessorPaymentSource(payment));
        payment.setProcessorReference(result.processorReference());
        payment.setMessage(result.message());
        payment.setStatus(result.success() ? PaymentStatus.CAPTURED : PaymentStatus.FAILED);
        payment.setOtpCode(null);

        return toResponse(paymentRepository.save(payment));
    }

    private String resolveProcessorPaymentSource(Payment payment) {
        if (payment.getCustomerEmail().contains("0000")) {
            return "4111111111110000";
        }
        if (PAYMENT_METHOD_UPI.equals(payment.getPaymentMethod()) && payment.getMaskedUpiId() != null) {
            return payment.getCustomerEmail();
        }
        return "4111111111111111";
    }

    private void validatePaymentRequest(PaymentRequest request) {
        if (isBlank(request.merchantId())) {
            throw new PaymentProcessingException("merchantId is required");
        }
        if (request.amount() == null || request.amount().compareTo(new BigDecimal("1.00")) < 0) {
            throw new PaymentProcessingException("amount must be at least 1.00");
        }
        if (isBlank(request.currency()) || !request.currency().matches("^[A-Z]{3}$")) {
            throw new PaymentProcessingException("currency must be a 3-letter ISO code");
        }
        if (isBlank(request.paymentMethod())) {
            throw new PaymentProcessingException("paymentMethod is required");
        }
        String paymentMethod = request.paymentMethod().toUpperCase(Locale.ROOT);
        if (!PAYMENT_METHOD_CARD.equals(paymentMethod) && !PAYMENT_METHOD_UPI.equals(paymentMethod)) {
            throw new PaymentProcessingException("paymentMethod must be CARD or UPI");
        }
        if (paymentProcessor.supportsHostedCheckout()) {
            return;
        }
        if (PAYMENT_METHOD_CARD.equals(paymentMethod)) {
            if (isBlank(request.cardNumber()) || !request.cardNumber().matches("^\\d{16}$")) {
                throw new PaymentProcessingException("cardNumber must contain exactly 16 digits");
            }
            if (isBlank(request.expiryMonth()) || !request.expiryMonth().matches("^(0[1-9]|1[0-2])$")) {
                throw new PaymentProcessingException("expiryMonth must be between 01 and 12");
            }
            if (isBlank(request.expiryYear()) || !request.expiryYear().matches("^\\d{4}$")) {
                throw new PaymentProcessingException("expiryYear must be a 4-digit year");
            }
            if (isBlank(request.cvv()) || !request.cvv().matches("^\\d{3}$")) {
                throw new PaymentProcessingException("cvv must contain exactly 3 digits");
            }
            validateCardExpiry(request.expiryMonth(), request.expiryYear());
            return;
        }
        if (isBlank(request.upiId()) || !request.upiId().matches("^[A-Za-z0-9._-]{2,}@[A-Za-z]{2,}$")) {
            throw new PaymentProcessingException("upiId must be a valid UPI ID");
        }
    }

    private boolean isCardPayment(PaymentRequest request) {
        return PAYMENT_METHOD_CARD.equalsIgnoreCase(request.paymentMethod());
    }

    private boolean isBlank(String value) {
        return value == null || value.isBlank();
    }

    private void validateCardExpiry(String month, String year) {
        YearMonth expiry = YearMonth.of(Integer.parseInt(year), Integer.parseInt(month));
        if (expiry.isBefore(YearMonth.now())) {
            throw new PaymentProcessingException("Card has expired");
        }
    }
}
