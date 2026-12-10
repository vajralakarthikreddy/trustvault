package com.trustvault.identity;

import java.time.Instant;
import java.util.Locale;
import java.util.Set;

import org.springframework.dao.DuplicateKeyException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;

import com.trustvault.common.BadRequestException;
import com.trustvault.common.ConflictException;
import com.trustvault.common.Ids;
import com.trustvault.common.Role;
import com.trustvault.common.Text;
import com.trustvault.ledger.AuditLedger;
import com.trustvault.ledger.LedgerAction;
import com.trustvault.ledger.LedgerEntry;
import com.trustvault.ledger.LedgerTransactions;
import com.trustvault.ledger.Outcome;

@Service
public class SignupService {

    private static final Set<String> TOO_COMMON = Set.of(
            "password123", "password1234", "1234567890", "12345678910", "qwertyuiop",
            "qwerty12345", "iloveyou123", "letmein1234", "welcome1234", "admin12345");

    private final UserRepository users;
    private final PasswordEncoder passwordEncoder;
    private final AuditLedger ledger;
    private final LedgerTransactions tx;

    public SignupService(UserRepository users, PasswordEncoder passwordEncoder, AuditLedger ledger,
            LedgerTransactions tx) {
        this.users = users;
        this.passwordEncoder = passwordEncoder;
        this.ledger = ledger;
        this.tx = tx;
    }

    /** Creates an ordinary USER account. The role is fixed here, never read from input. */
    public User register(SignupForm form, String ip) {
        String email = Text.email(form.getEmail());
        String password = form.getPassword() == null ? "" : form.getPassword();
        if (!password.equals(form.getConfirmPassword())) {
            throw new BadRequestException("Passwords do not match.");
        }
        if (TOO_COMMON.contains(password.toLowerCase(Locale.ROOT))) {
            throw new BadRequestException("That password is too common. Choose another.");
        }
        if (users.findByEmail(email).isPresent()) {
            throw new ConflictException("An account with this email already exists.");
        }
        User user = new User(Ids.newUserId(), email, Text.clean(form.getDisplayName(), 60),
                passwordEncoder.encode(password), Role.USER, Instant.now());
        return create(user, ip, "self sign-up");
    }

    /** Used once at startup (AdminBootstrap) to create the first admin from environment variables. */
    public User createAdmin(String rawEmail, String password) {
        String email = Text.email(rawEmail);
        User admin = new User(Ids.newUserId(), email, "Administrator", passwordEncoder.encode(password), Role.ADMIN,
                Instant.now());
        return create(admin, null, "admin created from environment at startup");
    }

    private User create(User user, String ip, String detail) {
        try {
            return tx.run(() -> {
                users.insert(user);
                ledger.append(new LedgerEntry(user.id(), user.email(), LedgerAction.USER_REGISTERED, null, null,
                        null, null, detail + " (role " + user.role() + ")", Outcome.ALLOWED, ip));
                return user;
            });
        } catch (DuplicateKeyException race) {
            throw new ConflictException("An account with this email already exists.");
        }
    }
}
