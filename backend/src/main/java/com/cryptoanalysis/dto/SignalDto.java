package com.cryptoanalysis.dto;

import java.time.Instant;
import java.util.List;

public record SignalDto(
        Long id,
        String symbol,
        String marketSymbol,
        String side,
        String signalType,
        String reason,
        String summaryTr,
        String analysisDetail,
        String relatedNewsTitle,
        String relatedNewsUrl,
        Instant relatedNewsPublishedAt,
        Double priceAtSignal,
        Double changePercent24h,
        Double rsi,
        Double smaFast,
        Double smaSlow,
        List<CandleDto> chartSnapshot,
        Instant createdAt,
        boolean read,
        Integer suggestBuyPct,
        Integer suggestSellPct,
        String allocationHint
) {}
