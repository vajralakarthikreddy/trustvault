package com.trustvault.identity;

import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.core.userdetails.UsernameNotFoundException;
import org.springframework.stereotype.Service;

import com.trustvault.common.Text;

/** Loads accounts for Spring Security's form login (the "username" is the email). */
@Service
public class VaultUserDetailsService implements UserDetailsService {

    private final UserRepository users;

    public VaultUserDetailsService(UserRepository users) {
        this.users = users;
    }

    @Override
    public UserDetails loadUserByUsername(String username) throws UsernameNotFoundException {
        return users.findByEmail(Text.email(username))
                .map(VaultPrincipal::from)
                // Spring Security turns this into the same generic "bad credentials" failure
                // as a wrong password, and runs a dummy hash check to equalise timing.
                .orElseThrow(() -> new UsernameNotFoundException("no such account"));
    }
}
