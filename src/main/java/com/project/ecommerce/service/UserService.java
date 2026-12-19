package com.project.ecommerce.service;

import com.project.ecommerce.dto.UserProfileUpdateDTO;
import com.project.ecommerce.dto.UserRequestDTO;
import com.project.ecommerce.dto.UserResponseDTO;
import com.project.ecommerce.exception.ResourceNotFoundException;
import com.project.ecommerce.model.User;
import com.project.ecommerce.repo.UserRepository;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;

import java.util.Arrays;

@Service
public class UserService {

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private EmailService emailService;

    @Autowired
    private PasswordEncoder passwordEncoder;

    @Value("${admin.emails:admin@example.com}")
    private String adminEmails = "admin@example.com";

    // Check if an email is already associated with an account
    public boolean isEmailRegistered(String email) {
        if (email == null || email.trim().isEmpty()) {
            return false;
        }
        return userRepository.findByEmail(email.trim().toLowerCase()) != null;
    }

    public UserResponseDTO registerNewUser(UserRequestDTO requestDto) {
        String normalizedEmail = requestDto.getEmail().trim().toLowerCase();
        if (userRepository.findByEmail(normalizedEmail) != null) {
            throw new IllegalArgumentException("An account with this email address already exists. Please sign in instead.");
        }

        User user = new User();
        user.setName(requestDto.getName().trim());
        user.setEmail(normalizedEmail);
        user.setPhoneNumber(normalizeAndValidatePhone(requestDto.getPhoneNumber()));
        user.setPassword(passwordEncoder.encode(requestDto.getPassword()));
        user.setDob(requestDto.getDob());
        user.setAddress(requestDto.getAddress() != null ? requestDto.getAddress().trim() : null);
        user.setRole(isAdminEmail(normalizedEmail) ? "ADMIN" : "USER");
        user.setVerified(true);

        User savedUser = userRepository.save(user);

        try {
            emailService.sendRegistrationEmail(savedUser.getEmail(), savedUser.getName());
        } catch (Exception e) {
            System.err.println("Registration welcome email notification failed: " + e.getMessage());
        }

        return convertToResponseDTO(savedUser);
    }

    public UserResponseDTO loginUser(String email, String password) {
        if (email == null || password == null || email.trim().isEmpty() || password.isEmpty()) {
            throw new IllegalArgumentException("Email and password are required.");
        }
        User existingUser = userRepository.findByEmail(email.trim().toLowerCase());
        if (existingUser == null) {
            throw new ResourceNotFoundException("Account not found. Please create an account first.");
        }
        if (existingUser.getPassword() == null || existingUser.getPassword().isBlank()) {
            throw new IllegalArgumentException("This account uses Google Sign-In. Please click 'Continue with Google' to sign in.");
        }
        if (!passwordEncoder.matches(password, existingUser.getPassword())) {
            throw new SecurityException("Invalid credentials. Please verify your password.");
        }
        return convertToResponseDTO(existingUser);
    }

    public UserResponseDTO getUserByEmail(String email) {
        if (email == null || email.trim().isEmpty()) {
            throw new IllegalArgumentException("Email address is required.");
        }
        User user = userRepository.findByEmail(email.trim().toLowerCase());
        if (user == null) {
            throw new ResourceNotFoundException("User not found with email: " + email);
        }
        return convertToResponseDTO(user);
    }

    public UserResponseDTO updateUserProfile(String id, UserProfileUpdateDTO updateDto) {
        User existingUser = userRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("User account not found"));

        if (updateDto.getName() != null && !updateDto.getName().trim().isEmpty()) {
            String trimmedName = updateDto.getName().trim();
            if (trimmedName.length() < 2 || trimmedName.length() > 50) {
                throw new IllegalArgumentException("Name must be between 2 and 50 characters.");
            }
            existingUser.setName(trimmedName);
        }
        if (updateDto.getPhoneNumber() != null) {
            existingUser.setPhoneNumber(normalizeAndValidatePhone(updateDto.getPhoneNumber()));
        }
        if (updateDto.getDob() != null) {
            existingUser.setDob(updateDto.getDob());
        }
        if (updateDto.getAddress() != null) {
            String trimmedAddress = updateDto.getAddress().trim();
            if (trimmedAddress.length() > 250) {
                throw new IllegalArgumentException("Address cannot exceed 250 characters.");
            }
            existingUser.setAddress(trimmedAddress);
        }
        if (updateDto.getProfileImageUrl() != null && !updateDto.getProfileImageUrl().trim().isEmpty()) {
            existingUser.setProfileImageUrl(updateDto.getProfileImageUrl().trim());
        }

        // Handle secure password modification
        if (updateDto.getNewPassword() != null && !updateDto.getNewPassword().isBlank()) {
            if (existingUser.getPassword() == null || existingUser.getPassword().isBlank()) {
                throw new IllegalArgumentException("Accounts created with Google Sign-In do not have a local password.");
            }
            if (updateDto.getCurrentPassword() == null || updateDto.getCurrentPassword().isEmpty()) {
                throw new IllegalArgumentException("Current password is required to set a new password.");
            }
            if (!passwordEncoder.matches(updateDto.getCurrentPassword(), existingUser.getPassword())) {
                throw new SecurityException("The current password entered is incorrect.");
            }
            String nextPassword = updateDto.getNewPassword();
            if (nextPassword.length() < 6 || nextPassword.length() > 32) {
                throw new IllegalArgumentException("New password must be between 6 and 32 characters.");
            }
            existingUser.setPassword(passwordEncoder.encode(nextPassword));
        }

        User savedUser = userRepository.save(existingUser);
        return convertToResponseDTO(savedUser);
    }

    // Permanently remove a user account from MongoDB
    public void deleteUserAccount(String id) {
        if (!userRepository.existsById(id)) {
            throw new ResourceNotFoundException("User account not found for deletion.");
        }
        userRepository.deleteById(id);
    }

    public void processOAuthPostLogin(String email, String name, String picture) {
        if (email == null || email.trim().isEmpty()) {
            throw new IllegalArgumentException("Google account email is required for sign-in.");
        }
        String cleanEmail = email.trim().toLowerCase();
        String fallbackName = cleanEmail.contains("@") ? cleanEmail.substring(0, cleanEmail.indexOf('@')) : cleanEmail;
        String safeName = (name != null && !name.trim().isEmpty()) ? name.trim() : fallbackName;

        User existingUser = userRepository.findByEmail(cleanEmail);
        if (existingUser == null) {
            User newUser = new User();
            newUser.setEmail(cleanEmail);
            newUser.setName(safeName);
            if (picture != null && !picture.trim().isEmpty()) {
                newUser.setProfileImageUrl(picture.trim());
            }
            newUser.setRole(isAdminEmail(cleanEmail) ? "ADMIN" : "USER");
            newUser.setVerified(true);
            userRepository.save(newUser);
            try {
                emailService.sendRegistrationEmail(cleanEmail, safeName);
            } catch (Exception e) {
                System.err.println("Google welcome email notification failed: " + e.getMessage());
            }
            return;
        }

        boolean modified = false;
        if (existingUser.getName() == null || existingUser.getName().trim().isEmpty()) {
            existingUser.setName(safeName);
            modified = true;
        }
        if ((existingUser.getProfileImageUrl() == null || existingUser.getProfileImageUrl().trim().isEmpty())
                && picture != null && !picture.trim().isEmpty()) {
            existingUser.setProfileImageUrl(picture.trim());
            modified = true;
        }
        if (!existingUser.isVerified()) {
            existingUser.setVerified(true);
            modified = true;
        }
        if (isAdminEmail(cleanEmail) && !"ADMIN".equals(existingUser.getRole())) {
            existingUser.setRole("ADMIN");
            modified = true;
        }
        if (modified) {
            userRepository.save(existingUser);
        }
    }

    private boolean isAdminEmail(String normalizedEmail) {
        if (normalizedEmail == null || normalizedEmail.isEmpty() || adminEmails == null || adminEmails.isBlank()) {
            return false;
        }
        return Arrays.stream(adminEmails.split(","))
                .map(String::trim)
                .filter(entry -> !entry.isEmpty())
                .anyMatch(entry -> entry.equalsIgnoreCase(normalizedEmail));
    }

    private String normalizeAndValidatePhone(String rawPhone) {
        if (rawPhone == null) {
            return null;
        }
        String trimmed = rawPhone.trim();
        if (trimmed.isEmpty()) {
            return null;
        }
        String normalized = trimmed.replaceAll("[\\s-]+", "");
        if (!normalized.matches("^(\\+91)?[6-9]\\d{9}$")) {
            throw new IllegalArgumentException("Please provide a valid 10-digit mobile number");
        }
        return normalized;
    }

    private UserResponseDTO convertToResponseDTO(User user) {
        boolean hasPassword = user.getPassword() != null && !user.getPassword().isBlank();
        return new UserResponseDTO(
                user.getId(),
                user.getName(),
                user.getEmail(),
                user.getPhoneNumber(),
                user.getRole(),
                user.getProfileImageUrl(),
                user.getDob(),
                user.getAddress(),
                hasPassword
        );
    }
}