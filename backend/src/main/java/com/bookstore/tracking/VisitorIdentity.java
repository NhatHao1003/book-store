package com.bookstore.tracking;

import jakarta.servlet.http.*;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.*;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Component;

import java.time.Duration;
import java.util.UUID;

@Component
public class VisitorIdentity {
    private final boolean secure;

    public VisitorIdentity(@Value("${server.servlet.session.cookie.secure:false}") boolean secure) {
        this.secure = secure;
    }

    public static boolean isUuid(String value) {
        return value != null && value.matches("(?i)[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}");
    }

    public TrackingDtos.Context resolve(HttpServletRequest request, HttpServletResponse response, Authentication auth) {
        String visitor = null;
        if (request.getCookies() != null)
            for (var cookie : request.getCookies())
                if ("visitor_id".equals(cookie.getName()) && isUuid(cookie.getValue())) {
                    visitor = cookie.getValue().toLowerCase(java.util.Locale.ROOT);
                    break;
                }
        if (visitor == null) {
            visitor = UUID.randomUUID().toString();
            response.addHeader(HttpHeaders.SET_COOKIE, ResponseCookie.from("visitor_id", visitor)
                    .httpOnly(true).secure(secure).sameSite("Lax").path("/")
                    .maxAge(Duration.ofDays(30)).build().toString());
        }
        Long account = auth != null && auth.isAuthenticated() && auth.getPrincipal() instanceof Long id ? id : null;
        return new TrackingDtos.Context(visitor, account);
    }
}
