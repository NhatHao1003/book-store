package com.bookstore.security;

import jakarta.servlet.*;
import jakarta.servlet.http.*;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.util.Set;


@Component
public class WriteRequestFilter extends OncePerRequestFilter {
    @Override
    protected boolean shouldNotFilter(HttpServletRequest req) {
        return "POST".equals(req.getMethod()) && "/api/payments/sepay/ipn".equals(req.getRequestURI());
    }

    @Override
    protected void doFilterInternal(HttpServletRequest req, HttpServletResponse res,
                                    FilterChain chain) throws ServletException, IOException {
        if (req.getRequestURI().startsWith("/api/") && !Set.of("GET", "HEAD", "OPTIONS").contains(req.getMethod()) &&
                !"XMLHttpRequest".equals(req.getHeader("X-Requested-With"))) {
            res.setStatus(403);
            res.setContentType("application/problem+json;charset=UTF-8");
            res.getWriter()
                    .write("{\"status\":403,\"code\":\"REQUEST_HEADER_REQUIRED\",\"detail\":\"Thiếu header X-Requested-With.\"}");
            return;
        }
        chain.doFilter(req, res);
    }
}
