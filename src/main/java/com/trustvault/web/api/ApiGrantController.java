package com.trustvault.web.api;

import java.util.List;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.trustvault.access.AccessLevel;
import com.trustvault.access.ShareOutcome;
import com.trustvault.access.SharingService;
import com.trustvault.common.Actor;
import com.trustvault.web.api.ApiDtos.GrantDto;
import com.trustvault.web.api.ApiDtos.ShareRequest;
import com.trustvault.web.api.ApiDtos.ShareResponse;

/**
 * Grants are always addressed through their document: /api/documents/{docId}/grants/{userId}.
 * There is deliberately no /api/grants/{grantId} route (that design invites grant IDOR).
 */
@RestController
@RequestMapping("/api/documents/{docId}/grants")
public class ApiGrantController {

    private final SharingService sharing;

    public ApiGrantController(SharingService sharing) {
        this.sharing = sharing;
    }

    @GetMapping
    public List<GrantDto> list(Actor actor, @PathVariable("docId") String docId) {
        return sharing.grants(actor, docId).stream().map(GrantDto::of).toList();
    }

    @PostMapping
    public ResponseEntity<ShareResponse> share(Actor actor, @PathVariable("docId") String docId,
            @RequestBody ShareRequest body) {
        ShareOutcome outcome = sharing.share(actor, docId, body.email(), AccessLevel.parseOrNull(body.level()));
        return ResponseEntity.status(outcome.updated() ? HttpStatus.OK : HttpStatus.CREATED)
                .body(ShareResponse.of(outcome));
    }

    @DeleteMapping("/{userId}")
    public ResponseEntity<Void> revoke(Actor actor, @PathVariable("docId") String docId,
            @PathVariable("userId") String userId) {
        sharing.revoke(actor, docId, userId);
        return ResponseEntity.noContent().build();
    }
}
