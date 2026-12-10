package com.trustvault.web.api;

import java.io.IOException;
import java.net.URI;
import java.util.List;

import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

import com.trustvault.common.Actor;
import com.trustvault.vault.DocumentService;
import com.trustvault.vault.VaultDocument;
import com.trustvault.web.DownloadWriter;
import com.trustvault.web.api.ApiDtos.DocumentDto;
import com.trustvault.web.api.ApiDtos.SharedDto;
import com.trustvault.web.api.ApiDtos.ViewDto;

import jakarta.servlet.http.HttpServletResponse;

/** JSON API for documents. Same services, same Gatekeeper checks as the UI. */
@RestController
@RequestMapping("/api/documents")
public class ApiDocumentController {

    private final DocumentService documents;

    public ApiDocumentController(DocumentService documents) {
        this.documents = documents;
    }

    @GetMapping
    public List<DocumentDto> mine(Actor actor) {
        return documents.myDocuments(actor).stream().map(DocumentDto::ofRow).toList();
    }

    @GetMapping("/shared")
    public List<SharedDto> sharedWithMe(Actor actor) {
        return documents.sharedWithMe(actor).stream().map(SharedDto::of).toList();
    }

    @PostMapping(consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ResponseEntity<DocumentDto> upload(Actor actor,
            @RequestParam(name = "file", required = false) MultipartFile file) {
        VaultDocument document = documents.upload(actor, file);
        return ResponseEntity.created(URI.create("/api/documents/" + document.id()))
                .body(DocumentDto.of(document, 0));
    }

    /** Metadata plus the watermarked preview (VIEW). Writes one VIEW event. */
    @GetMapping("/{docId}")
    public ViewDto view(Actor actor, @PathVariable("docId") String docId) {
        return ViewDto.of(documents.view(actor, docId));
    }

    /** The original bytes (DOWNLOAD). Writes one DOWNLOAD event. */
    @GetMapping("/{docId}/download")
    public void download(Actor actor, @PathVariable("docId") String docId, HttpServletResponse response)
            throws IOException {
        DownloadWriter.write(documents.download(actor, docId), response);
    }

    @DeleteMapping("/{docId}")
    public ResponseEntity<Void> delete(Actor actor, @PathVariable("docId") String docId) {
        documents.delete(actor, docId);
        return ResponseEntity.noContent().build();
    }
}
