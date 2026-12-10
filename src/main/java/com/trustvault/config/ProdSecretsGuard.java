package com.trustvault.config;

import java.util.ArrayList;
import java.util.Base64;
import java.util.List;

import org.springframework.beans.factory.InitializingBean;
import org.springframework.context.annotation.Profile;
import org.springframework.core.env.Environment;
import org.springframework.stereotype.Component;

/**
 * Fail fast: in production the app refuses to start with a missing or weak secret,
 * instead of silently running with a default.
 */
@Component
@Profile("prod")
public class ProdSecretsGuard implements InitializingBean {

    private final VaultProperties props;
    private final Environment env;

    public ProdSecretsGuard(VaultProperties props, Environment env) {
        this.props = props;
        this.env = env;
    }

    @Override
    public void afterPropertiesSet() {
        List<String> problems = new ArrayList<>();
        if (env.getProperty("spring.mongodb.uri", "").isBlank()) {
            problems.add("MONGODB_URI is not set");
        }
        if (decodedLength(props.ledgerKey()) < 32) {
            problems.add("TV_LEDGER_KEY must be base64 of at least 32 random bytes (openssl rand -base64 48)");
        }
        if (props.adminEmail() == null || props.adminEmail().isBlank()) {
            problems.add("TV_ADMIN_EMAIL is not set");
        }
        if (props.adminPassword() == null || props.adminPassword().length() < 12) {
            problems.add("TV_ADMIN_PASSWORD must be at least 12 characters");
        }
        if (!env.getProperty("server.servlet.session.cookie.secure", Boolean.class, false)) {
            problems.add("session cookie must be Secure in production");
        }
        if (!problems.isEmpty()) {
            throw new IllegalStateException("Refusing to start in prod: " + String.join("; ", problems));
        }
    }

    private static int decodedLength(String base64) {
        if (base64 == null || base64.isBlank()) {
            return 0;
        }
        try {
            return Base64.getDecoder().decode(base64.trim()).length;
        } catch (IllegalArgumentException notBase64) {
            return 0;
        }
    }
}
