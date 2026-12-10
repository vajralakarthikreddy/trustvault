package com.trustvault.web.ui;

import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;

import com.trustvault.access.TrailService;
import com.trustvault.common.Actor;
import com.trustvault.vault.DocumentService;

@Controller
public class DashboardController {

    private final DocumentService documents;
    private final TrailService trails;

    public DashboardController(DocumentService documents, TrailService trails) {
        this.documents = documents;
        this.trails = trails;
    }

    @GetMapping("/")
    public String home() {
        return "redirect:/dashboard";
    }

    @GetMapping("/dashboard")
    public String dashboard(Actor actor, Model model) {
        model.addAttribute("nav", "overview");
        model.addAttribute("overview", documents.overview(actor));
        model.addAttribute("recent", trails.recentActivity(actor, 8));
        if (actor.admin()) {
            model.addAttribute("chain", trails.verify(actor));
        }
        return "dashboard";
    }
}
