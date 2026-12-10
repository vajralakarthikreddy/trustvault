package com.trustvault.web.ui;

import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;

import com.trustvault.access.TrailService;
import com.trustvault.common.Actor;
import com.trustvault.ledger.LedgerAction;

/** "Activity": everything that happened to my documents, plus my own actions. Read-only. */
@Controller
public class ActivityPageController {

    private final TrailService trails;

    public ActivityPageController(TrailService trails) {
        this.trails = trails;
    }

    @GetMapping("/activity")
    public String activity(Actor actor,
            @RequestParam(name = "page", defaultValue = "0") int page,
            @RequestParam(name = "action", required = false) String action,
            Model model) {
        model.addAttribute("nav", "activity");
        model.addAttribute("events", trails.myActivity(actor, action, page));
        model.addAttribute("actions", LedgerAction.values());
        model.addAttribute("selectedAction", LedgerAction.parseOrNull(action) == null ? "" : action.toUpperCase());
        return "activity";
    }
}
