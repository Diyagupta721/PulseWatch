package com.pulsewatch;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

@Component
public class RateLimitFilter extends OncePerRequestFilter {
    private final int limit;
    private final Map<String, long[]> hits = new ConcurrentHashMap<>();

    public RateLimitFilter(@Value("${pulsewatch.ratelimit:1200}") int limit) {
        this.limit = limit;
    }

    @Override
    protected boolean shouldNotFilter(HttpServletRequest req) {
        return !req.getRequestURI().startsWith("/api/");
    }

    @Override
    protected void doFilterInternal(HttpServletRequest req, HttpServletResponse res, FilterChain chain)
            throws ServletException, IOException {
        boolean auth = req.getRequestURI().startsWith("/api/auth/");
        int max = auth ? Math.min(limit, 20) : limit;
        long window = System.currentTimeMillis() / 60000;
        String key = req.getRemoteAddr() + (auth ? "|a" : "|b");
        long[] h = hits.compute(key, (k, v) -> (v == null || v[0] != window) ? new long[]{window, 1} : new long[]{window, v[1] + 1});
        if (hits.size() > 20000) hits.entrySet().removeIf(e -> e.getValue()[0] != window);
        if (h[1] > max) {
            res.setStatus(429);
            res.setContentType("application/json");
            res.setHeader("Retry-After", "60");
            res.getWriter().write("{\"message\":\"Too many requests. Please wait a minute and try again.\"}");
            return;
        }
        chain.doFilter(req, res);
    }
}
