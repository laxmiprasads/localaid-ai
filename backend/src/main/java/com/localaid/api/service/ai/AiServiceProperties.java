package com.localaid.api.service.ai;

import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties(prefix = "app.ai")
public record AiServiceProperties(
        boolean enabled,
        String serviceUrl,
        String internalKey,
        long timeoutMs
) {
}
