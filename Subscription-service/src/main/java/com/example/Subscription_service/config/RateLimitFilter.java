package com.example.Subscription_service.config;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.util.AntPathMatcher;
import org.springframework.util.StringUtils;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.TimeUnit;

/**
 * In-memory, per-client-IP rate limiter based on a token bucket.
 *
 * <p>Runs as the very first filter (before Spring Security) so that floods are
 * rejected before any authentication or database work happens. Requests that are
 * over the limit get a 429 response with a {@code Retry-After} header.</p>
 *
 * <p>State is kept in the JVM, so the limit applies per instance. If the service
 * is scaled out, put a shared limiter (Redis, API gateway) in front of it.</p>
 */
@Component
@Order(Ordered.HIGHEST_PRECEDENCE)
public class RateLimitFilter extends OncePerRequestFilter {

    private static final Logger log = LoggerFactory.getLogger(RateLimitFilter.class);

    private static final AntPathMatcher PATH_MATCHER = new AntPathMatcher();
    private static final long SWEEP_INTERVAL_NANOS = TimeUnit.MINUTES.toNanos(1);
    private static final long IDLE_NANOS = TimeUnit.MINUTES.toNanos(15);

    private final boolean enabled;
    private final long capacity;
    private final double refillPerSecond;
    private final long strictCapacity;
    private final double strictRefillPerSecond;
    private final List<String> strictPaths;
    private final List<String> excludePaths;

    private final Map<String, TokenBucket> buckets = new ConcurrentHashMap<>();
    private volatile long lastSweepNanos = System.nanoTime();

    public RateLimitFilter(
            @Value("${rate-limit.enabled:true}") boolean enabled,
            @Value("${rate-limit.capacity:60}") long capacity,
            @Value("${rate-limit.refill-per-minute:60}") long refillPerMinute,
            @Value("${rate-limit.strict-capacity:5}") long strictCapacity,
            @Value("${rate-limit.strict-refill-per-minute:10}") long strictRefillPerMinute,
            @Value("${rate-limit.strict-paths:}") String strictPaths,
            @Value("${rate-limit.exclude-paths:/actuator/**}") String excludePaths) {
        this.enabled = enabled;
        this.capacity = Math.max(1L, capacity);
        this.refillPerSecond = Math.max(0.01d, refillPerMinute / 60.0d);
        this.strictCapacity = Math.max(1L, strictCapacity);
        this.strictRefillPerSecond = Math.max(0.01d, strictRefillPerMinute / 60.0d);
        this.strictPaths = splitCsv(strictPaths);
        this.excludePaths = splitCsv(excludePaths);
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request,
                                    HttpServletResponse response,
                                    FilterChain filterChain) throws ServletException, IOException {

        if (!enabled
                || "OPTIONS".equalsIgnoreCase(request.getMethod()) // CORS preflight
                || matchesAny(excludePaths, path(request))) {
            filterChain.doFilter(request, response);
            return;
        }

        maybeSweep();

        String path = path(request);
        boolean strict = matchesAny(strictPaths, path);
        long limit = strict ? strictCapacity : capacity;
        double refill = strict ? strictRefillPerSecond : refillPerSecond;

        // The tier is part of the key so a client can never mix bucket configurations.
        String key = (strict ? "strict|" : "default|") + clientIp(request);
        TokenBucket bucket = buckets.computeIfAbsent(key, k -> new TokenBucket(limit, refill));

        Decision decision = bucket.take();

        response.setHeader("X-RateLimit-Limit", Long.toString(limit));
        response.setHeader("X-RateLimit-Remaining", Long.toString(decision.remaining()));

        if (!decision.allowed()) {
            long retryAfter = decision.retryAfterSeconds();
            response.setStatus(429);
            response.setHeader("Retry-After", Long.toString(retryAfter));
            response.setContentType(MediaType.APPLICATION_JSON_VALUE);
            response.setCharacterEncoding("UTF-8");
            response.getWriter().write("{\"status\":429,\"error\":\"Too Many Requests\","
                    + "\"message\":\"Rate limit exceeded. Retry after " + retryAfter + " second(s).\","
                    + "\"path\":\"" + jsonSafe(path) + "\"}");
            log.warn("Rate limit exceeded for {} on {} ({})", key, path, request.getMethod());
            return;
        }

        filterChain.doFilter(request, response);
    }

    private static String path(HttpServletRequest request) {
        String uri = request.getRequestURI();
        String contextPath = request.getContextPath();
        if (StringUtils.hasLength(contextPath) && uri.startsWith(contextPath)) {
            return uri.substring(contextPath.length());
        }
        return uri;
    }

    private static boolean matchesAny(List<String> patterns, String path) {
        for (String pattern : patterns) {
            if (PATH_MATCHER.match(pattern, path)) {
                return true;
            }
        }
        return false;
    }

    private static String clientIp(HttpServletRequest request) {
        String forwarded = request.getHeader("X-Forwarded-For");
        if (StringUtils.hasText(forwarded)) {
            int comma = forwarded.indexOf(',');
            String first = comma > 0 ? forwarded.substring(0, comma) : forwarded;
            if (StringUtils.hasText(first)) {
                return first.trim();
            }
        }
        String realIp = request.getHeader("X-Real-IP");
        if (StringUtils.hasText(realIp)) {
            return realIp.trim();
        }
        return request.getRemoteAddr();
    }

    private static List<String> splitCsv(String value) {
        List<String> result = new ArrayList<>();
        if (!StringUtils.hasText(value)) {
            return result;
        }
        for (String part : value.split(",")) {
            String trimmed = part.trim();
            if (!trimmed.isEmpty()) {
                result.add(trimmed);
            }
        }
        return result;
    }

    private static String jsonSafe(String value) {
        return value.replace("\\", "\\\\").replace("\"", "\\\"");
    }

    /** Drops buckets that have not been used for a while so the map cannot grow forever. */
    private void maybeSweep() {
        long now = System.nanoTime();
        if (now - lastSweepNanos < SWEEP_INTERVAL_NANOS) {
            return;
        }
        lastSweepNanos = now;
        buckets.entrySet().removeIf(entry -> entry.getValue().isIdle(now));
    }

    private record Decision(boolean allowed, long remaining, long retryAfterSeconds) {
    }

    private static final class TokenBucket {

        private final long capacity;
        private final double refillPerSecond;
        private double tokens;
        private long lastRefillNanos;
        private long lastAccessNanos;

        TokenBucket(long capacity, double refillPerSecond) {
            this.capacity = capacity;
            this.refillPerSecond = refillPerSecond;
            this.tokens = capacity;
            this.lastRefillNanos = System.nanoTime();
            this.lastAccessNanos = this.lastRefillNanos;
        }

        synchronized Decision take() {
            long now = System.nanoTime();
            lastAccessNanos = now;

            double elapsedSeconds = (now - lastRefillNanos) / 1_000_000_000.0d;
            if (elapsedSeconds > 0) {
                tokens = Math.min(capacity, tokens + elapsedSeconds * refillPerSecond);
                lastRefillNanos = now;
            }

            if (tokens >= 1.0d) {
                tokens -= 1.0d;
                return new Decision(true, (long) Math.floor(tokens), 0L);
            }

            long retryAfter = (long) Math.ceil((1.0d - tokens) / refillPerSecond);
            return new Decision(false, 0L, Math.max(1L, retryAfter));
        }

        synchronized boolean isIdle(long now) {
            return now - lastAccessNanos > IDLE_NANOS;
        }
    }
}