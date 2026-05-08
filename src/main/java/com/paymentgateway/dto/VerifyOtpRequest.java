package com.paymentgateway.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;

public record VerifyOtpRequest(
        @NotBlank(message = "otp is required")
        @Pattern(regexp = "^\\d{6}$", message = "otp must contain exactly 6 digits")
        String otp
) {
}
