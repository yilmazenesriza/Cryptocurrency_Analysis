package com.cryptoanalysis.controller;

import com.cryptoanalysis.dto.AutoScanOpportunityDto;
import com.cryptoanalysis.dto.AutoScanRequest;
import com.cryptoanalysis.dto.CandleDto;
import com.cryptoanalysis.dto.MarketPairDto;
import com.cryptoanalysis.dto.TechnicalAnalysisDto;
import com.cryptoanalysis.service.MarketService;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/markets")
public class MarketController {

    private final MarketService marketService;

    public MarketController(MarketService marketService) {
        this.marketService = marketService;
    }

    @GetMapping
    public List<MarketPairDto> list(
            @RequestParam(required = false) String quote,
            @RequestParam(defaultValue = "change") String sort
    ) {
        return marketService.listPairs(quote, sort);
    }

    @GetMapping("/{symbol}")
    public MarketPairDto get(@PathVariable String symbol) {
        MarketPairDto dto = marketService.getPair(symbol);
        if (dto == null) throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Pair not found");
        return dto;
    }

    @GetMapping("/{symbol}/candles")
    public List<CandleDto> candles(
            @PathVariable String symbol,
            @RequestParam(defaultValue = "15m") String interval,
            @RequestParam(defaultValue = "200") int limit
    ) {
        return marketService.getCandles(symbol, interval, Math.min(limit, 1000));
    }

    @GetMapping("/{symbol}/analysis")
    public TechnicalAnalysisDto analysis(
            @PathVariable String symbol,
            @RequestParam(defaultValue = "4h") String interval
    ) {
        return marketService.analyze(symbol, interval);
    }

    @PostMapping("/auto-scan")
    public List<AutoScanOpportunityDto> autoScan(@RequestBody(required = false) AutoScanRequest request) {
        return marketService.autoScan(request != null ? request
                : new AutoScanRequest("all", null, "TRY",
                        com.cryptoanalysis.service.TechnicalAnalysisService.DEFAULT_ANALYSIS_INTERVAL, 25));
    }

    @PostMapping("/refresh")
    public Map<String, Object> refresh() {
        return Map.of("pairs", marketService.refreshMarkets());
    }
}
