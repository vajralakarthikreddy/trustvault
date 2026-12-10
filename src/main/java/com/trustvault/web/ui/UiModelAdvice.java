package com.trustvault.web.ui;

import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.bind.annotation.ControllerAdvice;
import org.springframework.web.bind.annotation.ModelAttribute;

import com.trustvault.identity.VaultPrincipal;

/** Adds "me" (the signed-in user, or null) to every UI page's model. */
@ControllerAdvice(basePackages = "com.trustvault.web.ui")
public class UiModelAdvice {

    @ModelAttribute("me")
    public CurrentUser me() {
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        if (authentication != null && authentication.getPrincipal() instanceof VaultPrincipal p) {
            return new CurrentUser(p.userId(), p.displayName(), p.getUsername(),
                    p.role() == com.trustvault.common.Role.ADMIN);
        }
        return null;
    }
}
