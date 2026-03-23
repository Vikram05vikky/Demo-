package com.agrosupply.service;

import com.agrosupply.dto.request.LoginRequest;
import com.agrosupply.dto.request.RegisterRequest;
import com.agrosupply.dto.response.AuthResponse;
import com.agrosupply.entity.User;
import com.agrosupply.enums.Role;
import com.agrosupply.enums.UserStatus;
import com.agrosupply.exception.BadRequestException;
import com.agrosupply.exception.UnauthorizedException;
import com.agrosupply.repository.UserRepository;
import com.agrosupply.security.JwtUtil;
import lombok.RequiredArgsConstructor;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;

@Service
@RequiredArgsConstructor
public class AuthService {

    private final UserRepository userRepository;
    private final PasswordEncoder passwordEncoder;  // BCrypt injected by SecurityConfig
    private final JwtUtil jwtUtil;

    public AuthResponse register(RegisterRequest request) {

        // Check duplicate email
        if (userRepository.existsByEmail(request.getEmail())) {
            throw new BadRequestException("Email already registered");
        }

        // Farmers auto-approved, all staff roles need admin approval
        UserStatus initialStatus = (request.getRole() == Role.FARMER)
                ? UserStatus.ACTIVE
                : UserStatus.PENDING;

        User user = User.builder()
                .name(request.getName())
                .email(request.getEmail())
                .password(passwordEncoder.encode(request.getPassword())) // BCrypt hash
                .phone(request.getPhone())
                .location(request.getLocation())
                .role(request.getRole())
                .status(initialStatus)
                .build();

        userRepository.save(user);

        // Farmers get token immediately, staff must wait for approval
        String token = (initialStatus == UserStatus.ACTIVE)
                ? jwtUtil.generateToken(user.getEmail())
                : null;

        return AuthResponse.builder()
                .token(token)
                .name(user.getName())
                .email(user.getEmail())
                .role(user.getRole())
                .status(user.getStatus())
                .message(initialStatus == UserStatus.ACTIVE
                        ? "Registration successful"
                        : "Registration successful. Awaiting admin approval.")
                .build();
    }

    public AuthResponse login(LoginRequest request) {

        // Find user by email
        User user = userRepository.findByEmail(request.getEmail())
                .orElseThrow(() -> new UnauthorizedException("Invalid email or password"));

        // Block PENDING users
        if (user.getStatus() == UserStatus.PENDING) {
            throw new UnauthorizedException("Your account is pending admin approval");
        }

        // Block INACTIVE users
        if (user.getStatus() == UserStatus.INACTIVE) {
            throw new UnauthorizedException("Your account has been deactivated. Contact admin.");
        }

        // Verify password using BCrypt
        if (!passwordEncoder.matches(request.getPassword(), user.getPassword())) {
            throw new UnauthorizedException("Invalid email or password");
        }

        // Generate JWT token
        String token = jwtUtil.generateToken(user.getEmail());

        return AuthResponse.builder()
                .token(token)
                .name(user.getName())
                .email(user.getEmail())
                .role(user.getRole())
                .status(user.getStatus())
                .message("Login successful")
                .build();
    }
}
