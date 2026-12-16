package com.cryptoanalysis.dto;

import java.time.Instant;

public record MarketPairDto(
        String symbol,
        String marketSymbol,
        String baseAsset,
        String quoteAsset,
        Double lastPrice,
        Double priceChange,
        Double priceChangePercent,
        Double highPrice,
        Double lowPrice,
        Double volume,
        Double quoteVolume,
        Instant updatedAt
) {}
