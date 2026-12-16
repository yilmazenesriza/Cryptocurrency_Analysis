package com.cryptoanalysis.dto;

public record CandleDto(
        long time,
        double open,
        double high,
        double low,
        double close,
        double volume
) {}
