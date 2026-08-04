package com.numi.common.ratelimit;

import io.github.bucket4j.distributed.ExpirationAfterWriteStrategy;
import io.github.bucket4j.distributed.proxy.ProxyManager;
import io.github.bucket4j.redis.lettuce.Bucket4jLettuce;
import io.lettuce.core.RedisClient;
import io.lettuce.core.RedisURI;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.util.StringUtils;

import java.nio.charset.StandardCharsets;
import java.time.Duration;


@Configuration
@Slf4j
@ConditionalOnProperty(prefix = "numi.rate-limit", name = "enabled", havingValue = "true", matchIfMissing = true)
public class RateLimitConfig {

    private static final Duration EXPIRATION_MARGIN = Duration.ofSeconds(10);

    @Value("${numi.rate-limit.redis.url:}")
    private String redisUrl;

    @Value("${numi.rate-limit.redis.host:localhost}")
    private String redisHost;

    @Value("${numi.rate-limit.redis.port:6379}")
    private int redisPort;

    @Value("${numi.rate-limit.redis.timeout:500ms}")
    private Duration redisTimeout;

    @Bean(destroyMethod = "shutdown")
    RedisClient rateLimitRedisClient() {
        RedisURI uri = buildUri();

        log.info("Rate limiting: conectando a Redis en {}:{} (TLS: {})",
                uri.getHost(), uri.getPort(), uri.isSsl());
        return RedisClient.create(uri);
    }

    private RedisURI buildUri() {
        if (StringUtils.hasText(redisUrl)) {
            RedisURI uri = RedisURI.create(redisUrl.trim());
            uri.setTimeout(redisTimeout);
            return uri;
        }

        return RedisURI.builder()
                .withHost(redisHost)
                .withPort(redisPort)
                .withTimeout(redisTimeout)
                .build();
    }

    @Bean
    ProxyManager<String> rateLimitProxyManager(RedisClient redisClient) {
        return Bucket4jLettuce.casBasedBuilder(redisClient)
                .expirationAfterWrite(
                        ExpirationAfterWriteStrategy.basedOnTimeForRefillingBucketUpToMax(EXPIRATION_MARGIN))
                .requestTimeout(redisTimeout)
                .build()
                .withMapper(key -> key.getBytes(StandardCharsets.UTF_8));
    }
}
