package com.paymentgateway.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;

public record VerifyMpinRequest(
        @NotBlank(message = "mpin is required")
        @Pattern(regexp = "^(\\d{4}|\\d{6})$", message = "mpin must contain 4 or 6 digits")
        String mpin
) {
}
