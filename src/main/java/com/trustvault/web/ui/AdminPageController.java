package com.trustvault.web.ui;

import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;

import com.trustvault.access.TrailService;
import com.trustvault.common.Actor;
import com.trustvault.ledger.LedgerAction;

/** The full ledger with a chain verification banner. /admin/** is ROLE_ADMIN only (SecurityConfig). */
@Controller
public class AdminPageController {

    private final TrailService trails;

    public AdminPageController(TrailService trails) {
        this.trails = trails;
    }

    @GetMapping("/admin/ledger")
    public String ledger(Actor actor,
            @RequestParam(name = "page", defaultValue = "0") int page,
            @RequestParam(name = "action", required = false) String action,
            Model model) {
        model.addAttribute("nav", "ledger");
        model.addAttribute("chain", trails.verify(actor));
        model.addAttribute("events", trails.everything(actor, action, page));
        model.addAttribute("actions", LedgerAction.values());
        model.addAttribute("selectedAction", LedgerAction.parseOrNull(action) == null ? "" : action.toUpperCase());
        return "admin/ledger";
    }
}
