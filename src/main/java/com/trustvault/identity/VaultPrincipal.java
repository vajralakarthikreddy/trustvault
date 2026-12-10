package com.trustvault.identity;

import java.io.Serial;
import java.util.Collection;
import java.util.List;

import org.springframework.security.core.CredentialsContainer;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.userdetails.UserDetails;

import com.trustvault.common.Role;

/**
 * The signed-in user as stored in the server-side session. It holds identity only
 * (id, email, role), never document permissions. Those are read from the database on
 * every request, which is what makes revocation immediate.
 */
public final class VaultPrincipal implements UserDetails, CredentialsContainer {

    @Serial
    private static final long serialVersionUID = 1L;

    private final String userId;
    private final String email;
    private final String displayName;
    private final Role role;
    private String passwordHash;

    public VaultPrincipal(String userId, String email, String displayName, Role role, String passwordHash) {
        this.userId = userId;
        this.email = email;
        this.displayName = displayName;
        this.role = role;
        this.passwordHash = passwordHash;
    }

    public static VaultPrincipal from(User user) {
        return new VaultPrincipal(user.id(), user.email(), user.displayName(), user.role(), user.passwordHash());
    }

    public String userId() {
        return userId;
    }

    public String displayName() {
        return displayName;
    }

    public Role role() {
        return role;
    }

    @Override
    public Collection<? extends GrantedAuthority> getAuthorities() {
        return List.of(new SimpleGrantedAuthority("ROLE_" + role.name()));
    }

    @Override
    public String getPassword() {
        return passwordHash;
    }

    @Override
    public String getUsername() {
        return email;
    }

    @Override
    public boolean isAccountNonExpired() {
        return true;
    }

    @Override
    public boolean isAccountNonLocked() {
        return true;
    }

    @Override
    public boolean isCredentialsNonExpired() {
        return true;
    }

    @Override
    public boolean isEnabled() {
        return true;
    }

    /** Called by Spring Security after login so the hash is not kept in the session. */
    @Override
    public void eraseCredentials() {
        this.passwordHash = null;
    }
}
