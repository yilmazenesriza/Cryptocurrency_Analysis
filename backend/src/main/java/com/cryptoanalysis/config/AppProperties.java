package com.cryptoanalysis.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties(prefix = "app")
public record AppProperties(
        String binanceTrBaseUrl,
        String binanceMeBaseUrl,
        long newsRefreshMs,
        long signalRefreshMs,
        long marketRefreshMs
) {}
