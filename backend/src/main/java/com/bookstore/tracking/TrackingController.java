package com.bookstore.tracking;

import jakarta.servlet.http.*;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/tracking")
public class TrackingController {
    private final TrackingService tracking;
    private final VisitorIdentity visitors;

    public TrackingController(TrackingService tracking, VisitorIdentity visitors) {
        this.tracking = tracking;
        this.visitors = visitors;
    }

    @PostMapping("/visitor")
    public ResponseEntity<Void> visitor(HttpServletRequest request, HttpServletResponse response, Authentication auth) {
        if (tracking.enabled()) visitors.resolve(request, response, auth);
        return ResponseEntity.noContent().build();
    }

    @PostMapping("/events")
    public ResponseEntity<Void> record(@RequestBody TrackingDtos.ClientEvent event,
                                       HttpServletRequest request, HttpServletResponse response, Authentication auth) {
        if (tracking.enabled()) {
            // Reject spam before hitting the books database.
            var context = visitors.resolve(request, response, auth);
            tracking.quota(context.visitorId(), request.getRemoteAddr());
            tracking.validate(event);
            tracking.recordClient(event, context);
        }
        return ResponseEntity.noContent().build();
    }
}
