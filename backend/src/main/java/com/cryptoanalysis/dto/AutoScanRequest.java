package com.cryptoanalysis.dto;

import java.util.List;

public record AutoScanRequest(
        String mode,
        List<String> symbols,
        String quote,
        String interval,
        Integer limit
) {}
