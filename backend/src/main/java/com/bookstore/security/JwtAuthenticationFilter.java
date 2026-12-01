package com.bookstore.security;

import com.bookstore.repository.AccountRepository;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.servlet.*;
import jakarta.servlet.http.*;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import com.bookstore.exception.GlobalExceptionHandler;

import java.io.IOException;
import java.util.List;

@Component
public class JwtAuthenticationFilter extends OncePerRequestFilter {
    private final JwtService jwt;

    private final AccountRepository accounts;

    private final ObjectMapper json;

    public JwtAuthenticationFilter(JwtService j, AccountRepository a, ObjectMapper o) {
        jwt = j;
        accounts = a;
        json = o;
    }

    @Override
    protected void doFilterInternal(HttpServletRequest req, HttpServletResponse res,
                                    FilterChain chain) throws ServletException, IOException {
        String header = req.getHeader("Authorization");
        if (header != null && header.startsWith("Bearer ")) {
            try {
                var token = jwt.decode(header.substring(7));
                var account = accounts.findById(Long.parseLong(token.getSubject())).orElseThrow();
                if (!"ACTIVE".equals(account.getStatus())) {
                    if ("PENDING_VERIFICATION".equals(account.getStatus())) {
                        write(res, 403, "EMAIL_NOT_VERIFIED", "Email chưa được xác minh.");
                        return;
                    }
                    write(res, 403, "ACCOUNT_BLOCKED", "Tài khoản đã bị khóa.");
                    return;
                }
                if (token.getClaim("tv") == null || ((Number) token.getClaim("tv")).longValue() != account.getTokenVersion())
                    throw new IllegalArgumentException();
                SecurityContextHolder.getContext().setAuthentication(
                        new UsernamePasswordAuthenticationToken(account.getId(), null,
                                List.of(new SimpleGrantedAuthority("ROLE_" + account.getRole()))));
            } catch (org.springframework.security.oauth2.jwt.JwtException | IllegalArgumentException |
                     java.util.NoSuchElementException e) {
                write(res, 401, "INVALID_TOKEN", "Phiên đăng nhập không hợp lệ hoặc đã hết hạn.");
                return;
            }
        }
        chain.doFilter(req, res);
    }

    private void write(HttpServletResponse res, int status, String code, String detail) throws IOException {
        res.setStatus(status);
        res.setContentType("application/problem+json;charset=UTF-8");
        json.writeValue(res.getOutputStream(), GlobalExceptionHandler.problem(status, code, detail));
    }
}
