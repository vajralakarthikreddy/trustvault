package com.trustvault.web.ui;

import java.io.IOException;

import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import com.trustvault.access.AccessLevel;
import com.trustvault.access.GrantNotFoundException;
import com.trustvault.access.ShareOutcome;
import com.trustvault.access.SharingService;
import com.trustvault.access.TrailService;
import com.trustvault.common.Actor;
import com.trustvault.common.BadRequestException;
import com.trustvault.common.ConflictException;
import com.trustvault.vault.DocumentService;
import com.trustvault.vault.DocumentView;
import com.trustvault.vault.VaultDocument;
import com.trustvault.web.DownloadWriter;

import jakarta.servlet.http.HttpServletResponse;

/**
 * Document pages. Every handler is a thin wrapper: authorization happens inside the
 * service it calls (DocumentService / SharingService / TrailService, via the Gatekeeper).
 */
@Controller
public class DocumentPageController {

    private final DocumentService documents;
    private final SharingService sharing;
    private final TrailService trails;

    public DocumentPageController(DocumentService documents, SharingService sharing, TrailService trails) {
        this.documents = documents;
        this.sharing = sharing;
        this.trails = trails;
    }

    @GetMapping("/documents")
    public String mine(Actor actor, Model model) {
        model.addAttribute("nav", "documents");
        model.addAttribute("rows", documents.myDocuments(actor));
        return "documents/mine";
    }

    @GetMapping("/shared")
    public String shared(Actor actor, Model model) {
        model.addAttribute("nav", "shared");
        model.addAttribute("rows", documents.sharedWithMe(actor));
        return "documents/shared";
    }

    @GetMapping("/upload")
    public String uploadForm(Model model) {
        model.addAttribute("nav", "upload");
        return "documents/upload";
    }

    @PostMapping("/upload")
    public String upload(Actor actor, @RequestParam(name = "file", required = false) MultipartFile file,
            RedirectAttributes redirect) {
        try {
            VaultDocument document = documents.upload(actor, file);
            redirect.addFlashAttribute("flash",
                    Flash.ok("Uploaded \"" + document.fileName() + "\". It is private until you share it."));
            return "redirect:/d/" + document.id();
        } catch (BadRequestException e) {
            redirect.addFlashAttribute("flash", Flash.error(e.getMessage()));
            return "redirect:/upload";
        }
    }

    @GetMapping("/d/{docId}")
    public String view(Actor actor, @PathVariable("docId") String docId, Model model) {
        DocumentView view = documents.view(actor, docId);
        model.addAttribute("nav", view.relation().isOwner() ? "documents" : "shared");
        model.addAttribute("view", view);
        return "documents/view";
    }

    @GetMapping("/d/{docId}/download")
    public void download(Actor actor, @PathVariable("docId") String docId, HttpServletResponse response)
            throws IOException {
        DownloadWriter.write(documents.download(actor, docId), response);
    }

    @GetMapping("/d/{docId}/manage")
    public String manage(Actor actor, @PathVariable("docId") String docId,
            @RequestParam(name = "page", defaultValue = "0") int page, Model model) {
        model.addAttribute("nav", "documents");
        model.addAttribute("manage", sharing.manage(actor, docId));
        model.addAttribute("trail", trails.documentTrail(actor, docId, page));
        return "documents/manage";
    }

    @PostMapping("/d/{docId}/share")
    public String share(Actor actor, @PathVariable("docId") String docId,
            @RequestParam(name = "email", required = false) String email,
            @RequestParam(name = "level", required = false) String level,
            RedirectAttributes redirect) {
        try {
            ShareOutcome outcome = sharing.share(actor, docId, email, AccessLevel.parseOrNull(level));
            redirect.addFlashAttribute("flash", Flash.ok((outcome.updated() ? "Changed " : "Shared with ")
                    + outcome.granteeEmail() + (outcome.updated() ? " to " : " as ") + outcome.level() + "."));
        } catch (BadRequestException | ConflictException e) {
            redirect.addFlashAttribute("flash", Flash.error(e.getMessage()));
        }
        return "redirect:/d/" + docId + "/manage";
    }

    @PostMapping("/d/{docId}/grants/{userId}/revoke")
    public String revoke(Actor actor, @PathVariable("docId") String docId, @PathVariable("userId") String userId,
            RedirectAttributes redirect) {
        try {
            sharing.revoke(actor, docId, userId);
            redirect.addFlashAttribute("flash", Flash.ok("Access revoked. It stops working immediately."));
        } catch (GrantNotFoundException e) {
            // Only "that person no longer has access". A document-level 404/403 from the
            // Gatekeeper is NOT caught here and becomes a real error page.
            redirect.addFlashAttribute("flash", Flash.error(e.getMessage()));
        }
        return "redirect:/d/" + docId + "/manage";
    }

    @PostMapping("/d/{docId}/delete")
    public String delete(Actor actor, @PathVariable("docId") String docId, RedirectAttributes redirect) {
        documents.delete(actor, docId);
        redirect.addFlashAttribute("flash", Flash.ok("Document deleted. Everyone's access has ended."));
        return "redirect:/documents";
    }
}
