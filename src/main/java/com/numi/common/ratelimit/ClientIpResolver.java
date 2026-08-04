package com.numi.common.ratelimit;

import jakarta.servlet.http.HttpServletRequest;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
@Slf4j
public class ClientIpResolver {

    private static final String FORWARDED_FOR = "X-Forwarded-For";

    private final RateLimitProperties properties;

    public String resolve(HttpServletRequest request) {
        if (!properties.trustForwardedFor()) {
            return request.getRemoteAddr();
        }

        String forwarded = request.getHeader(FORWARDED_FOR);
        if (forwarded == null || forwarded.isBlank()) {
            return request.getRemoteAddr();
        }

        int comma = forwarded.indexOf(',');
        String first = (comma > 0 ? forwarded.substring(0, comma) : forwarded).trim();

        return first.isEmpty() ? request.getRemoteAddr() : first;
    }
}
