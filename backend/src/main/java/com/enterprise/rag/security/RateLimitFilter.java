package com.enterprise.rag.security;

import com.enterprise.rag.security.RateLimiterService.RateLimitDecision;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Map;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

/**
 * Enforces HTTP 429 rate limits on login attempts and RAG query executions.
 */
@Component
public class RateLimitFilter extends OncePerRequestFilter {

    private final ObjectProvider<RateLimiterService> rateLimiterServiceProvider;
    private final ObjectMapper objectMapper;

    public RateLimitFilter(ObjectProvider<RateLimiterService> rateLimiterServiceProvider, ObjectMapper objectMapper) {
        this.rateLimiterServiceProvider = rateLimiterServiceProvider;
        this.objectMapper = objectMapper;
    }

    @Override
    protected void doFilterInternal(
            HttpServletRequest request,
            HttpServletResponse response,
            FilterChain filterChain
    ) throws ServletException, IOException {
        RateLimiterService rateLimiterService = rateLimiterServiceProvider.getIfAvailable();
        if (rateLimiterService == null || !HttpMethod.POST.matches(request.getMethod())) {
            filterChain.doFilter(request, response);
            return;
        }

        String path = request.getRequestURI();
        RateLimitDecision decision = null;

        if ("/api/auth/login".equals(path)) {
            decision = rateLimiterService.checkLoginLimit(resolveClientIp(request));
        } else if ("/api/rag/query".equals(path) || "/api/query".equals(path)) {
            String key = resolveUserOrIp(request);
            decision = rateLimiterService.checkQueryLimit(key);
        }

        if (decision != null) {
            response.setHeader("X-RateLimit-Remaining", String.valueOf(decision.remaining()));
            if (!decision.allowed()) {
                response.setStatus(429);
                response.setHeader("Retry-After", String.valueOf(decision.retryAfterSeconds()));
                response.setContentType(MediaType.APPLICATION_JSON_VALUE);

                Map<String, Object> body = new LinkedHashMap<>();
                body.put("timestamp", Instant.now().toString());
                body.put("status", 429);
                body.put("error", "Too Many Requests");
                body.put("message", "Rate limit exceeded. Please wait " + decision.retryAfterSeconds() + "s before retrying.");
                body.put("path", path);
                response.getWriter().write(objectMapper.writeValueAsString(body));
                return;
            }
        }

        filterChain.doFilter(request, response);
    }

    private String resolveUserOrIp(HttpServletRequest request) {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth != null && auth.isAuthenticated() && auth.getName() != null) {
            return auth.getName();
        }
        return resolveClientIp(request);
    }

    private String resolveClientIp(HttpServletRequest request) {
        String forwarded = request.getHeader("X-Forwarded-For");
        if (forwarded != null && !forwarded.isBlank()) {
            return forwarded.split(",")[0].trim();
        }
        return request.getRemoteAddr() != null ? request.getRemoteAddr() : "unknown";
    }
}
