package com.cryptoanalysis.dto;

import java.time.Instant;

public record NewsDto(
        Long id,
        String title,
        String body,
        String summaryTr,
        String url,
        String source,
        String categories,
        boolean delistRelated,
        Instant publishedAt
) {}
