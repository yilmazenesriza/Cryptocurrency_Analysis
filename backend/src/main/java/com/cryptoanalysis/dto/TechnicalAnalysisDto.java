package com.cryptoanalysis.dto;

import java.util.List;

public record TechnicalAnalysisDto(
        String symbol,
        String marketSymbol,
        String interval,
        Double lastPrice,
        Double changePercent24h,
        Double rsi,
        Double sma9,
        Double sma21,
        Double ema12,
        Double ema26,
        Double macd,
        Double avgVolume20,
        Double lastVolume,
        boolean volumeSpike,
        String trend,
        String summaryTr,
        List<String> signals,
        List<CandleDto> recentCandles,
        /** e.g. 3/4 (Hacim ✗) */
        String scoreLabel,
        String confirmThreshold,
        String cancelThreshold
) {}
