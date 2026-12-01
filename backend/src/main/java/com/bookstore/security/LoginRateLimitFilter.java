package com.bookstore.security;

import jakarta.servlet.*;
import jakarta.servlet.http.*;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.util.*;

@Component
public class LoginRateLimitFilter extends OncePerRequestFilter {
    private record Window(long start, int count) {
    }

    private final Map<String, Window> requests = new HashMap<>();

    private synchronized boolean allowed(String ip) {
        long now = System.currentTimeMillis();
        requests.entrySet().removeIf(e -> now - e.getValue().start() > 600000);
        var previous = requests.get(ip);
        if (previous == null && requests.size() >= 10000)
            return false;
        int count = previous == null ? 0 : previous.count();
        requests.put(ip, new Window(previous == null ? now : previous.start(), count + 1));
        return count < 20;
    }

    @Override
    protected void doFilterInternal(HttpServletRequest req, HttpServletResponse res,
                                    FilterChain chain) throws ServletException, IOException {
        if ("POST".equals(req.getMethod()) &&
                Set.of("/api/auth/login", "/api/auth/register", "/api/auth/verify-email",
                        "/api/auth/resend-verification").contains(req.getRequestURI()) &&
                !allowed(req.getRemoteAddr())) {
            res.setStatus(429);
            res.setHeader("Retry-After", "600");
            res.setContentType("application/problem+json;charset=UTF-8");
            res.getWriter()
                    .write("{\"status\":429,\"code\":\"RATE_LIMITED\",\"detail\":\"Bạn thử quá nhiều lần. Vui lòng thử lại sau.\"}");
            return;
        }
        chain.doFilter(req, res);
    }
}
