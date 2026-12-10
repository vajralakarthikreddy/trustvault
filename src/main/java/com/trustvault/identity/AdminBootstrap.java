package com.trustvault.identity;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.stereotype.Component;

import com.trustvault.common.Text;
import com.trustvault.config.VaultProperties;

/**
 * Creates the first admin from TV_ADMIN_EMAIL / TV_ADMIN_PASSWORD if no admin exists yet.
 * There is no other way to become an admin: sign-up always creates USER accounts.
 */
@Component
public class AdminBootstrap implements ApplicationRunner {

    private static final Logger log = LoggerFactory.getLogger(AdminBootstrap.class);

    private final VaultProperties props;
    private final UserRepository users;
    private final SignupService signups;

    public AdminBootstrap(VaultProperties props, UserRepository users, SignupService signups) {
        this.props = props;
        this.users = users;
        this.signups = signups;
    }

    @Override
    public void run(ApplicationArguments args) {
        String email = Text.email(props.adminEmail());
        String password = props.adminPassword();
        if (email.isBlank() || password == null || password.isBlank()) {
            return;
        }
        if (users.adminExists()) {
            return;
        }
        if (users.findByEmail(email).isPresent()) {
            log.warn("TV_ADMIN_EMAIL belongs to an existing ordinary account; not promoting it. Use another email.");
            return;
        }
        signups.createAdmin(email, password);
        log.info("Created the first admin account for {}", email);
    }
}
