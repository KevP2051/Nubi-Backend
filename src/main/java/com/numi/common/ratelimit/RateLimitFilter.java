package com.numi.common.ratelimit;

import com.numi.common.exception.ErrorCode;
import com.numi.common.exception.ProblemDetailWriter;
import com.numi.common.exception.ProblemDetails;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.NonNull;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpMethod;
import org.springframework.http.ProblemDetail;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.util.Map;

// Solo por IP: el límite por email vive en los servicios (AuthService, PasswordResetService),
// donde el cuerpo ya está parseado sin necesidad de envolver el request para releerlo.
@Component
@RequiredArgsConstructor
@Slf4j
public class RateLimitFilter extends OncePerRequestFilter {

    private static final String LOGIN_PATH = "/api/v1/auth/login";
    private static final String REGISTER_PATH = "/api/v1/auth/register";
    private static final String FORGOT_PASSWORD_PATH = "/api/v1/auth/forgot-password";
    private static final String RESET_PASSWORD_PATH = "/api/v1/auth/reset-password";

    private final RateLimitService rateLimitService;
    private final ClientIpResolver ipResolver;
    private final RateLimitProperties properties;
    private final ProblemDetailWriter writer;

    @Override
    protected boolean shouldNotFilter(HttpServletRequest request) {
        if (!HttpMethod.POST.matches(request.getMethod())) {
            return true;
        }
        return policyFor(request.getRequestURI()) == null;
    }

    @Override
    protected void doFilterInternal(@NonNull HttpServletRequest request,
                                    @NonNull HttpServletResponse response,
                                    @NonNull FilterChain filterChain) throws ServletException, IOException {

        String path = request.getRequestURI();
        RateLimitProperties.Policy policy = policyFor(path);

        String ip = ipResolver.resolve(request);
        String key = "rl:ip:%s:%s".formatted(scopeFor(path), ip);

        RateLimitResult result = rateLimitService.tryConsume(key, policy);

        if (!result.allowed()) {
            log.warn("Rate limit superado en {} desde {}: {} intentos en {}",
                    path, ip, policy.capacity(), policy.window());
            reject(request, response, result);
            return;
        }

        // Cabeceras informativas del cupo por IP; no reflejan el límite por cuenta (más estricto).
        response.setHeader("X-RateLimit-Limit", String.valueOf(policy.capacity()));
        response.setHeader("X-RateLimit-Remaining", String.valueOf(result.remainingTokens()));

        filterChain.doFilter(request, response);
    }

    private void reject(HttpServletRequest request, HttpServletResponse response, RateLimitResult result)
            throws IOException {

        long retryAfterSeconds = Math.max(1, result.retryAfter().toSeconds());

        response.setHeader("Retry-After", String.valueOf(retryAfterSeconds));
        response.setHeader("X-RateLimit-Remaining", "0");

        ProblemDetail problem = ProblemDetails.of(
                ErrorCode.RATE_LIMIT_EXCEEDED,
                "Demasiados intentos. Vuelve a probar en %d segundos.".formatted(retryAfterSeconds),
                request.getRequestURI());

        problem.setProperty("retryAfterSeconds", retryAfterSeconds);

        writer.write(response, problem);
    }

    private RateLimitProperties.Policy policyFor(String path) {
        return switch (path) {
            case LOGIN_PATH -> properties.loginPerIp();
            case REGISTER_PATH -> properties.register();
            case FORGOT_PASSWORD_PATH, RESET_PASSWORD_PATH -> properties.passwordReset();
            default -> null;
        };
    }

    private String scopeFor(String path) {
        return switch (path) {
            case LOGIN_PATH -> "login";
            case REGISTER_PATH -> "register";
            case FORGOT_PASSWORD_PATH, RESET_PASSWORD_PATH -> "pwreset";
            default -> "other";
        };
    }
}
