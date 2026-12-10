package com.trustvault.identity;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/**
 * Sign-up form. Deliberately has NO role field: a request that adds "role=ADMIN"
 * has nothing to bind to (mass-assignment protection, threat T08).
 */
public class SignupForm {

    @NotBlank(message = "Enter your name.")
    @Size(min = 2, max = 60, message = "Name must be 2 to 60 characters.")
    private String displayName;

    @NotBlank(message = "Enter your email.")
    @Email(message = "Enter a valid email address.")
    @Size(max = 254, message = "Email is too long.")
    private String email;

    @NotBlank(message = "Choose a password.")
    @Size(min = 10, max = 128, message = "Password must be 10 to 128 characters.")
    private String password;

    @NotBlank(message = "Repeat your password.")
    private String confirmPassword;

    public String getDisplayName() {
        return displayName;
    }

    public void setDisplayName(String displayName) {
        this.displayName = displayName;
    }

    public String getEmail() {
        return email;
    }

    public void setEmail(String email) {
        this.email = email;
    }

    public String getPassword() {
        return password;
    }

    public void setPassword(String password) {
        this.password = password;
    }

    public String getConfirmPassword() {
        return confirmPassword;
    }

    public void setConfirmPassword(String confirmPassword) {
        this.confirmPassword = confirmPassword;
    }
}
