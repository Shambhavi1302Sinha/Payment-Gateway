package com.paymentgateway.auth.dto;

public record AuthResponse(
        String email,
        boolean authenticated,
        String message
) {
}
