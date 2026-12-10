package com.trustvault.config;

import java.time.Duration;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * All TrustVault settings, bound from the {@code tv.*} keys in application.yml
 * (which in turn read environment variables such as TV_LEDGER_KEY).
 */
@ConfigurationProperties(prefix = "tv")
public record VaultProperties(
        String ledgerKey,
        String adminEmail,
        String adminPassword,
        boolean transactions,
        String displayZone,
        long maxUploadBytes,
        int throttleMaxFailures,
        int throttleMaxFailuresPerEmail,
        Duration throttleWindow,
        int previewMaxPages,
        int previewDpi) {
}
