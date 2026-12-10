package com.trustvault.web.api;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import com.trustvault.access.TrailService;
import com.trustvault.common.Actor;
import com.trustvault.web.api.ApiDtos.ChainDto;
import com.trustvault.web.api.ApiDtos.EventPage;

/**
 * Read-only ledger endpoints. There are no PUT, PATCH or DELETE mappings for events anywhere,
 * so any attempt to change one is answered 405 Method Not Allowed (G5).
 */
@RestController
public class ApiLedgerController {

    private final TrailService trails;

    public ApiLedgerController(TrailService trails) {
        this.trails = trails;
    }

    @GetMapping("/api/documents/{docId}/events")
    public EventPage documentTrail(Actor actor, @PathVariable("docId") String docId,
            @RequestParam(name = "page", defaultValue = "0") int page) {
        return EventPage.of(trails.documentTrail(actor, docId, page));
    }

    @GetMapping("/api/activity")
    public EventPage activity(Actor actor, @RequestParam(name = "page", defaultValue = "0") int page,
            @RequestParam(name = "action", required = false) String action) {
        return EventPage.of(trails.myActivity(actor, action, page));
    }

    @GetMapping("/api/admin/ledger")
    public EventPage everything(Actor actor, @RequestParam(name = "page", defaultValue = "0") int page,
            @RequestParam(name = "action", required = false) String action) {
        return EventPage.of(trails.everything(actor, action, page));
    }

    @GetMapping("/api/admin/ledger/verify")
    public ChainDto verify(Actor actor) {
        return ChainDto.of(trails.verify(actor));
    }
}
