package com.trustvault.web.ui;

import java.util.List;

import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.validation.BindingResult;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PostMapping;

import com.trustvault.common.BadRequestException;
import com.trustvault.common.ConflictException;
import com.trustvault.identity.SignupForm;
import com.trustvault.identity.SignupService;
import com.trustvault.identity.VaultPrincipal;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;

/** Sign-in and sign-up pages. The POST /login itself is handled by Spring Security. */
@Controller
public class AuthPageController {

    private final SignupService signups;

    public AuthPageController(SignupService signups) {
        this.signups = signups;
    }

    @GetMapping("/login")
    public String login() {
        return signedIn() ? "redirect:/dashboard" : "auth/login";
    }

    @GetMapping("/signup")
    public String signupForm(Model model) {
        if (signedIn()) {
            return "redirect:/dashboard";
        }
        model.addAttribute("form", new SignupForm());
        return "auth/signup";
    }

    @PostMapping("/signup")
    public String signup(@Valid @ModelAttribute("form") SignupForm form, BindingResult binding, Model model,
            HttpServletRequest request) {
        if (binding.hasErrors()) {
            List<String> errors = binding.getFieldErrors().stream()
                    .map(error -> error.getDefaultMessage())
                    .distinct()
                    .toList();
            model.addAttribute("errors", errors);
            return "auth/signup";
        }
        try {
            signups.register(form, request.getRemoteAddr());
        } catch (BadRequestException | ConflictException e) {
            model.addAttribute("errors", List.of(e.getMessage()));
            return "auth/signup";
        }
        return "redirect:/login?registered";
    }

    private static boolean signedIn() {
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        return authentication != null && authentication.getPrincipal() instanceof VaultPrincipal;
    }
}
