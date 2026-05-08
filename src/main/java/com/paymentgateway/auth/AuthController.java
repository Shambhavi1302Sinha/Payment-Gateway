package com.paymentgateway.auth;

import com.paymentgateway.auth.dto.AuthResponse;
import com.paymentgateway.auth.dto.CreateAccountRequest;
import com.paymentgateway.auth.dto.ForgotPasswordRequest;
import com.paymentgateway.auth.dto.LoginRequest;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;
import jakarta.validation.Valid;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContext;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/auth")
public class AuthController {

    private final AuthenticationManager authenticationManager;
    private final DemoUserStore demoUserStore;

    public AuthController(AuthenticationManager authenticationManager, DemoUserStore demoUserStore) {
        this.authenticationManager = authenticationManager;
        this.demoUserStore = demoUserStore;
    }

    @PostMapping("/login")
    public AuthResponse login(@Valid @RequestBody LoginRequest request, HttpServletRequest httpRequest) {
        Authentication authentication = authenticationManager.authenticate(
                UsernamePasswordAuthenticationToken.unauthenticated(request.email(), request.password())
        );

        SecurityContext context = SecurityContextHolder.createEmptyContext();
        context.setAuthentication(authentication);
        SecurityContextHolder.setContext(context);

        HttpSession session = httpRequest.getSession(true);
        session.setAttribute("SPRING_SECURITY_CONTEXT", context);

        return new AuthResponse(authentication.getName(), true, "Login successful");
    }

    @PostMapping("/register")
    public AuthResponse register(@Valid @RequestBody CreateAccountRequest request) {
        demoUserStore.createUser(request.email(), request.password());
        return new AuthResponse(request.email(), false, "Account created successfully. Please log in.");
    }

    @PostMapping("/logout")
    public AuthResponse logout(HttpServletRequest request, HttpServletResponse response) {
        HttpSession session = request.getSession(false);
        if (session != null) {
            session.invalidate();
        }
        SecurityContextHolder.clearContext();
        return new AuthResponse(null, false, "Logged out");
    }

    @GetMapping("/session")
    public AuthResponse session(Authentication authentication) {
        boolean authenticated = authentication != null && authentication.isAuthenticated();
        String email = authenticated ? authentication.getName() : null;
        return new AuthResponse(email, authenticated, authenticated ? "Session active" : "Login required");
    }

    @PostMapping("/forgot-password")
    public AuthResponse forgotPassword(@Valid @RequestBody ForgotPasswordRequest request) {
        demoUserStore.resetPassword(request.email(), request.newPassword());
        return new AuthResponse(request.email(), false, "Password reset successful. Please log in.");
    }
}
