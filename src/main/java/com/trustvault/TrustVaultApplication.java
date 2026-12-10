package com.trustvault;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.properties.ConfigurationPropertiesScan;

/**
 * TrustVault: secure document sharing.
 *
 * Map of the code:
 *  - access/     Gatekeeper (every authorization decision), sharing, revoke
 *  - ledger/     append-only, HMAC hash-chained audit trail
 *  - vault/      documents, GridFS file bytes, upload inspection, previews
 *  - identity/   accounts, login auditing, login throttling
 *  - web/        UI (Thymeleaf) and JSON API controllers, both thin
 *  - migration/  versioned database migrations (indexes, ledger genesis)
 */
@SpringBootApplication
@ConfigurationPropertiesScan
public class TrustVaultApplication {

    public static void main(String[] args) {
        SpringApplication.run(TrustVaultApplication.class, args);
    }
}
