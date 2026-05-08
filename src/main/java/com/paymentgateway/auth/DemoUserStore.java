package com.paymentgateway.auth;

import com.paymentgateway.exception.PaymentProcessingException;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.core.userdetails.User;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;

@Service
public class DemoUserStore {

    private final PasswordEncoder passwordEncoder;
    private final ConcurrentMap<String, DemoUserCredentials> users = new ConcurrentHashMap<>();

    public DemoUserStore(PasswordEncoder passwordEncoder,
                         @Value("${security.demo.email}") String email,
                         @Value("${security.demo.password}") String password) {
        this.passwordEncoder = passwordEncoder;
        createInitialUser(email, password);
    }

    public UserDetails loadUser(String email) {
        DemoUserCredentials credentials = users.get(normalizeEmail(email));
        if (credentials == null) {
            throw new PaymentProcessingException("Invalid email or password");
        }

        return User.withUsername(credentials.email())
                .password(credentials.passwordHash())
                .authorities(List.of())
                .build();
    }

    public void createUser(String email, String password) {
        validatePassword(password);
        String normalizedEmail = normalizeEmail(email);
        DemoUserCredentials newCredentials = new DemoUserCredentials(email.trim(), passwordEncoder.encode(password));
        DemoUserCredentials existing = users.putIfAbsent(normalizedEmail, newCredentials);
        if (existing != null) {
            throw new PaymentProcessingException("Account already exists");
        }
    }

    public void resetPassword(String email, String newPassword) {
        String normalizedEmail = normalizeEmail(email);
        DemoUserCredentials credentials = users.get(normalizedEmail);
        if (credentials == null) {
            throw new PaymentProcessingException("Email not found");
        }
        validatePassword(newPassword);

        users.put(normalizedEmail, new DemoUserCredentials(credentials.email(), passwordEncoder.encode(newPassword)));
    }

    private void createInitialUser(String email, String password) {
        users.put(normalizeEmail(email), new DemoUserCredentials(email.trim(), passwordEncoder.encode(password)));
    }

    private String normalizeEmail(String email) {
        return email == null ? "" : email.trim().toLowerCase(Locale.ROOT);
    }

    private void validatePassword(String password) {
        if (password == null || password.length() < 6) {
            throw new PaymentProcessingException("Password must be at least 6 characters");
        }
    }

    private record DemoUserCredentials(String email, String passwordHash) {
    }
}
