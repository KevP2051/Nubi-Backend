package com.numi.common.ratelimit;

import io.github.bucket4j.Bandwidth;
import io.github.bucket4j.BucketConfiguration;
import io.github.bucket4j.ConsumptionProbe;
import io.github.bucket4j.distributed.BucketProxy;
import io.github.bucket4j.distributed.proxy.ProxyManager;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Service;

import java.time.Duration;

@Service
@Slf4j
public class RateLimitService {

    private final ObjectProvider<ProxyManager<String>> proxyManagerProvider;
    private final RateLimitProperties properties;

    public RateLimitService(ObjectProvider<ProxyManager<String>> proxyManagerProvider,
                            RateLimitProperties properties) {
        this.proxyManagerProvider = proxyManagerProvider;
        this.properties = properties;

        if (!properties.enabled()) {
            log.warn("RATE LIMITING DESACTIVADO (numi.rate-limit.enabled=false). "
                    + "No usar así en producción: /login queda expuesto a fuerza bruta.");
        }
    }

    public boolean isEnabled() {
        return properties.enabled();
    }

    public RateLimitResult tryConsume(String key, RateLimitProperties.Policy policy) {
        if (!properties.enabled()) {
            return RateLimitResult.unlimited();
        }

        ProxyManager<String> proxyManager = proxyManagerProvider.getIfAvailable();
        if (proxyManager == null) {
            log.error("Rate limiting activado pero sin conexión a Redis configurada: no hay límite aplicándose");
            return RateLimitResult.unlimited();
        }

        try {
            BucketProxy bucket = proxyManager.builder().build(key, () -> configFor(policy));
            ConsumptionProbe probe = bucket.tryConsumeAndReturnRemaining(1);

            if (probe.isConsumed()) {
                return RateLimitResult.allowed(probe.getRemainingTokens());
            }
            return RateLimitResult.denied(Duration.ofNanos(probe.getNanosToWaitForRefill()));

        } catch (Exception e) {
            log.error("Rate limiting no disponible (Redis): se deja pasar la petición sin límite. Clave: {}",
                    key, e);
            return RateLimitResult.unlimited();
        }
    }

    public void requireAllowed(String key, RateLimitProperties.Policy policy) {
        RateLimitResult result = tryConsume(key, policy);
        if (!result.allowed()) {
            throw new RateLimitExceededException(result.retryAfter());
        }
    }

    private BucketConfiguration configFor(RateLimitProperties.Policy policy) {
        return BucketConfiguration.builder()
                .addLimit(Bandwidth.builder()
                        .capacity(policy.capacity())
                        .refillIntervally(policy.capacity(), policy.window())
                        .build())
                .build();
    }
}
