package com.cryptoanalysis.dto;

import java.util.List;

public record AutoScanOpportunityDto(
        String symbol,
        String marketSymbol,
        String baseAsset,
        String quoteAsset,
        String side,
        String reason,
        String summaryTr,
        Double lastPrice,
        Double changePercent24h,
        Double rsi,
        Double sma9,
        Double sma21,
        Double macd,
        String trend,
        List<String> signals,
        /** Candle interval used for this signal, e.g. 1h / 15m / 4h. */
        String interval,
        /** e.g. 3/4 (Hacim ✗) — optional display. */
        String scoreLabel,
        /** Sistem eşikleri — Dikkat listesinde değil. */
        String confirmThreshold,
        String cancelThreshold,
        /** Portföyden önerilen alım % (0 = yok). */
        Integer suggestBuyPct,
        /** Mevcut pozisyondan önerilen satım/küçültme % (0 = zorunlu değil). */
        Integer suggestSellPct,
        String allocationHint
) {}
