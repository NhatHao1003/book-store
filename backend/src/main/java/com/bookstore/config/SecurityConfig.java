package com.bookstore.config;

import com.bookstore.security.JwtAuthenticationFilter;
import com.bookstore.exception.GlobalExceptionHandler;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.servlet.DispatcherType;
import org.springframework.context.annotation.*;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpMethod;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.UsernamePasswordAuthenticationFilter;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.web.cors.*;
import org.springframework.boot.web.servlet.FilterRegistrationBean;

import java.util.List;

@Configuration
public class SecurityConfig {
    @Bean
    PasswordEncoder passwordEncoder() {
        return new BCryptPasswordEncoder();
    }

    @Bean
    FilterRegistrationBean<JwtAuthenticationFilter> disableServletRegistration(JwtAuthenticationFilter filter) {
        var registration = new FilterRegistrationBean<>(filter);
        registration.setEnabled(false);
        return registration;
    }

    @Bean
    CorsConfigurationSource cors(@Value("${app.allowed-origins}") List<String> origins) {
        var c = new CorsConfiguration();
        c.setAllowedOrigins(origins);
        c.setAllowedMethods(List.of("GET", "POST", "PUT", "DELETE", "OPTIONS"));
        c.setAllowedHeaders(List.of("Authorization", "Content-Type", "Idempotency-Key", "X-Requested-With"));
        c.setAllowCredentials(true);
        var source = new UrlBasedCorsConfigurationSource();
        source.registerCorsConfiguration("/**", c);
        return source;
    }

    @Bean
    SecurityFilterChain security(HttpSecurity http, JwtAuthenticationFilter jwt, ObjectMapper json) throws Exception {
        return http.csrf(c -> c.disable()).cors(c -> {
        }).sessionManagement(s -> s.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .formLogin(f -> f.disable()).httpBasic(b -> b.disable()).logout(l -> l.disable())
                .authorizeHttpRequests(a -> a
                        // Preserve the original 404/500 instead of reporting an expired login on error dispatch.
                        .dispatcherTypeMatchers(DispatcherType.ERROR).permitAll()
                        .requestMatchers("/api/ping", "/api/auth/register", "/api/auth/login", "/actuator/health",
                                "/v3/api-docs/**", "/swagger-ui/**", "/swagger-ui.html")
                        .permitAll()
                        .requestMatchers(HttpMethod.POST, "/api/auth/verify-email", "/api/auth/resend-verification")
                        .permitAll()
                        .requestMatchers(HttpMethod.POST, "/api/payments/sepay/ipn").permitAll()
                        .requestMatchers(HttpMethod.GET, "/api/recommendations").permitAll()
                        .requestMatchers(HttpMethod.GET, "/api/books/*/reviews/me").authenticated()
                        .requestMatchers(HttpMethod.GET, "/api/books/**", "/api/categories").permitAll()
                        .requestMatchers(HttpMethod.POST, "/api/cart/guest/preview", "/api/cart/guest/items")
                        .permitAll()
                        .requestMatchers("/api/cart/merge").hasRole("CUSTOMER")
                        .requestMatchers("/api/cart/**").authenticated()
                        .requestMatchers("/api/ai/chat").permitAll()
                        .requestMatchers(HttpMethod.POST, "/api/tracking/visitor", "/api/tracking/events").permitAll()
                        .requestMatchers("/api/admin/**").hasRole("ADMIN")
                        .requestMatchers("/api/orders/**", "/api/me/**", "/api/promotions/**").hasRole("CUSTOMER")
                        .anyRequest().authenticated())
                .exceptionHandling(e -> e.authenticationEntryPoint((req, res, ex) -> {
                    res.setStatus(401);
                    res.setContentType("application/problem+json;charset=UTF-8");
                    json.writeValue(res.getOutputStream(),
                            GlobalExceptionHandler.problem(401, "UNAUTHENTICATED", "Vui lòng đăng nhập để tiếp tục."));
                })
                        .accessDeniedHandler((req, res, ex) -> {
                            res.setStatus(403);
                            res.setContentType("application/problem+json;charset=UTF-8");
                            json.writeValue(res.getOutputStream(), GlobalExceptionHandler.problem(403, "FORBIDDEN",
                                    "Bạn không có quyền thực hiện thao tác này."));
                        }))
                .addFilterBefore(jwt, UsernamePasswordAuthenticationFilter.class).build();
    }
}
