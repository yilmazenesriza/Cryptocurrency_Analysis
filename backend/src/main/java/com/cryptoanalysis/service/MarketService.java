package com.cryptoanalysis.service;

import com.cryptoanalysis.client.BinanceTrClient;
import com.cryptoanalysis.dto.AutoScanOpportunityDto;
import com.cryptoanalysis.dto.AutoScanRequest;
import com.cryptoanalysis.dto.CandleDto;
import com.cryptoanalysis.dto.MarketPairDto;
import com.cryptoanalysis.dto.TechnicalAnalysisDto;
import com.cryptoanalysis.entity.TradingPair;
import com.cryptoanalysis.repository.TradingPairRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

@Service
public class MarketService {

    private static final Logger log = LoggerFactory.getLogger(MarketService.class);

    private final BinanceTrClient binanceTrClient;
    private final TradingPairRepository repository;
    private final TechnicalAnalysisService technicalAnalysisService;

    public MarketService(
            BinanceTrClient binanceTrClient,
            TradingPairRepository repository,
            TechnicalAnalysisService technicalAnalysisService
    ) {
        this.binanceTrClient = binanceTrClient;
        this.repository = repository;
        this.technicalAnalysisService = technicalAnalysisService;
    }

    @Transactional
    public synchronized int refreshMarkets() {
        List<BinanceTrClient.SymbolInfo> symbols = binanceTrClient.fetchSymbols();
        Map<String, BinanceTrClient.Ticker24h> tickers = binanceTrClient.fetchAllTickers();
        Instant now = Instant.now();
        int count = 0;

        Map<String, TradingPair> existing = new java.util.HashMap<>();
        for (TradingPair pair : repository.findAll()) {
            existing.put(pair.getSymbol(), pair);
        }

        for (BinanceTrClient.SymbolInfo info : symbols) {
            TradingPair pair = existing.getOrDefault(info.symbol(), new TradingPair());
            pair.setSymbol(info.symbol());
            pair.setMarketSymbol(info.marketSymbol());
            pair.setBaseAsset(info.baseAsset());
            pair.setQuoteAsset(info.quoteAsset());
            pair.setSymbolType(info.type());
            pair.setTradingEnabled(info.trading());

            BinanceTrClient.Ticker24h ticker = tickers.get(info.marketSymbol());
            if (ticker != null) {
                pair.setLastPrice(ticker.lastPrice());
                pair.setPriceChange(ticker.priceChange());
                pair.setPriceChangePercent(ticker.priceChangePercent());
                pair.setHighPrice(ticker.highPrice());
                pair.setLowPrice(ticker.lowPrice());
                pair.setVolume(ticker.volume());
                pair.setQuoteVolume(ticker.quoteVolume());
            }
            pair.setUpdatedAt(now);
            repository.save(pair);
            count++;
        }
        log.info("Market refresh complete. Pairs: {}, tickers: {}", count, tickers.size());
        return count;
    }

    @Transactional(readOnly = true)
    public List<MarketPairDto> listPairs(String quote, String sort) {
        List<TradingPair> pairs = repository.findAll().stream()
                .filter(p -> Boolean.TRUE.equals(p.getTradingEnabled()))
                .filter(p -> quote == null || quote.isBlank() || quote.equalsIgnoreCase(p.getQuoteAsset()))
                .toList();

        Comparator<TradingPair> comparator = switch (sort == null ? "change" : sort) {
            case "volume" -> Comparator.comparing(
                    (TradingPair p) -> p.getQuoteVolume() == null ? 0d : p.getQuoteVolume()).reversed();
            case "name", "pair", "symbol" -> Comparator.comparing(
                    (TradingPair p) -> p.getSymbol() == null ? "" : p.getSymbol(), String.CASE_INSENSITIVE_ORDER);
            case "name_desc" -> Comparator.comparing(
                    (TradingPair p) -> p.getSymbol() == null ? "" : p.getSymbol(), String.CASE_INSENSITIVE_ORDER).reversed();
            case "price" -> Comparator.comparing(
                    (TradingPair p) -> p.getLastPrice() == null ? 0d : p.getLastPrice()).reversed();
            case "price_asc" -> Comparator.comparing(
                    (TradingPair p) -> p.getLastPrice() == null ? 0d : p.getLastPrice());
            case "change", "change_desc", "gainers" -> Comparator.comparing(
                    (TradingPair p) -> p.getPriceChangePercent() == null ? 0d : p.getPriceChangePercent()).reversed();
            case "change_asc", "losers" -> Comparator.comparing(
                    (TradingPair p) -> p.getPriceChangePercent() == null ? 0d : p.getPriceChangePercent());
            case "abs_change" -> Comparator.comparing(
                    (TradingPair p) -> Math.abs(p.getPriceChangePercent() == null ? 0d : p.getPriceChangePercent()))
                    .reversed();
            default -> Comparator.comparing(
                    (TradingPair p) -> p.getPriceChangePercent() == null ? 0d : p.getPriceChangePercent()).reversed();
        };

        return pairs.stream().sorted(comparator).map(this::toDto).toList();
    }

    @Transactional(readOnly = true)
    public MarketPairDto getPair(String symbol) {
        return repository.findById(symbol)
                .or(() -> repository.findAll().stream()
                        .filter(p -> p.getMarketSymbol().equalsIgnoreCase(symbol)
                                || p.getSymbol().equalsIgnoreCase(symbol))
                        .findFirst())
                .map(this::toDto)
                .orElse(null);
    }

    public List<CandleDto> getCandles(String symbolOrMarket, String interval, int limit) {
        String marketSymbol = resolveMarketSymbol(symbolOrMarket);
        return binanceTrClient.fetchKlines(marketSymbol, interval, Math.min(limit, 1000));
    }

    @Transactional(readOnly = true)
    public TechnicalAnalysisDto analyze(String symbolOrMarket, String interval) {
        TradingPair pair = repository.findById(symbolOrMarket)
                .or(() -> repository.findAll().stream()
                        .filter(p -> p.getMarketSymbol().equalsIgnoreCase(symbolOrMarket)
                                || p.getSymbol().equalsIgnoreCase(symbolOrMarket))
                        .findFirst())
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Pair not found"));
        List<CandleDto> candles = getCandles(pair.getMarketSymbol(), interval, 120);
        return technicalAnalysisService.analyze(pair, candles, interval);
    }

    public List<AutoScanOpportunityDto> autoScan(AutoScanRequest request) {
        String mode = request != null && request.mode() != null
                ? request.mode().toLowerCase(Locale.ROOT) : "all";
        String quote = request != null && request.quote() != null && !request.quote().isBlank()
                ? request.quote() : "TRY";
        String interval = request != null && request.interval() != null && !request.interval().isBlank()
                ? request.interval() : TechnicalAnalysisService.DEFAULT_ANALYSIS_INTERVAL;
        int maxPairs = "favorites".equals(mode) ? 80 : 30;
        int limit = request != null && request.limit() != null
                ? Math.min(Math.max(request.limit(), 5), maxPairs) : Math.min(30, maxPairs);

        boolean buyFocus = "buy".equals(mode) || "alim".equals(mode) || "alim_firsati".equals(mode);
        // Buy-focus: load a wider TRY universe then ticker-prefilter (eleme önce)
        int loadLimit = buyFocus ? Math.min(Math.max(limit, 40), 80) : limit;
        List<TradingPair> candidates = loadScanCandidates(
                buyFocus ? "all" : mode, quote, loadLimit, request);

        // Ticker-level eleme: mild positive 24h only (SMA/RSI/hacim mumda doğrulanır)
        List<TradingPair> prefiltered = buyFocus
                ? candidates.stream()
                    .filter(p -> AnalysisCardBuilder.passesTickerBuyPrefilter(p.getPriceChangePercent()))
                    .toList()
                : candidates;
        if (buyFocus) {
            log.info("Buy-focus ticker prefilter: {} → {}", candidates.size(), prefiltered.size());
        }

        ExecutorService pool = Executors.newFixedThreadPool(Math.min(8, Math.max(2, prefiltered.size())));
        try {
            List<CompletableFuture<Optional<AutoScanOpportunityDto>>> futures = prefiltered.stream()
                    .map(pair -> CompletableFuture.supplyAsync(
                            () -> scanPairOpportunity(pair, interval, buyFocus), pool))
                    .toList();

            List<AutoScanOpportunityDto> opportunities = futures.stream()
                    .map(CompletableFuture::join)
                    .flatMap(Optional::stream)
                    .collect(java.util.stream.Collectors.toCollection(ArrayList::new));

            // Buy-focus: keep BUY + constructive WATCH; drop hard SELL noise
            if (buyFocus) {
                opportunities.removeIf(o -> "SELL".equalsIgnoreCase(o.side())
                        && o.trend() != null
                        && o.trend().contains("DÜŞÜŞ"));
            }

            opportunities.sort(Comparator
                    .comparing((AutoScanOpportunityDto o) -> "BUY".equalsIgnoreCase(o.side()) ? 0
                            : "WATCH".equalsIgnoreCase(o.side()) ? 1 : 2)
                    .thenComparing((AutoScanOpportunityDto o) ->
                            o.trend() != null && o.trend().contains("ALIM FIRSATI") ? 0
                                    : o.trend() != null && o.trend().contains("ALIM İZLEME") ? 1 : 2)
                    .thenComparing((AutoScanOpportunityDto o) ->
                            o.changePercent24h() == null ? 0d : Math.abs(o.changePercent24h())).reversed());
            log.info("Auto-scan mode={} scanned={} opportunities={}", mode, prefiltered.size(), opportunities.size());
            return opportunities;
        } finally {
            pool.shutdown();
            try {
                if (!pool.awaitTermination(5, TimeUnit.SECONDS)) {
                    pool.shutdownNow();
                }
            } catch (InterruptedException e) {
                pool.shutdownNow();
                Thread.currentThread().interrupt();
            }
        }
    }

    private Optional<AutoScanOpportunityDto> scanPairOpportunity(
            TradingPair pair, String interval, boolean buyFocus
    ) {
        try {
            List<CandleDto> candles = getCandles(pair.getMarketSymbol(), interval, 60);
            if (candles.size() < 25) {
                return Optional.empty();
            }

            // Mum sonrası ön filtre (buy-focus): şart tutmazsa yine de kart üretilebilir;
            // zorlama ALIM FIRSATI yok — detectOpportunity etiketi düşürebilir.
            if (buyFocus) {
                Double rsi = technicalAnalysisService.rsi(candles, 14);
                Double sma9 = technicalAnalysisService.sma(candles, 9);
                Double sma21 = technicalAnalysisService.sma(candles, 21);
                double last = candles.get(candles.size() - 1).close();
                double avgVol = technicalAnalysisService.avgVolume(candles, 20);
                double lastVol = candles.get(candles.size() - 1).volume();
                boolean volOk = technicalAnalysisService.isVolumeSpike(lastVol, avgVol);
                if (!AnalysisCardBuilder.passesBuyOpportunityPrefilter(
                        last, sma9, sma21, rsi, pair.getPriceChangePercent(), volOk)) {
                    if (pair.getPriceChangePercent() != null && pair.getPriceChangePercent() <= -5) {
                        return Optional.empty();
                    }
                }
            }

            return technicalAnalysisService.detectOpportunity(pair, candles, interval);
        } catch (Exception e) {
            log.debug("Auto-scan skipped for {}: {}", pair.getSymbol(), e.getMessage());
            return Optional.empty();
        }
    }

    private List<TradingPair> loadScanCandidates(String mode, String quote, int limit, AutoScanRequest request) {
        if ("favorites".equals(mode)) {
            Set<String> wanted = new HashSet<>();
            if (request != null && request.symbols() != null) {
                for (String s : request.symbols()) {
                    if (s != null && !s.isBlank()) wanted.add(s.trim().toUpperCase(Locale.ROOT));
                }
            }
            return repository.findAll().stream()
                    .filter(p -> Boolean.TRUE.equals(p.getTradingEnabled()))
                    .filter(p -> wanted.contains(p.getSymbol().toUpperCase(Locale.ROOT))
                            || wanted.contains(p.getMarketSymbol().toUpperCase(Locale.ROOT)))
                    .sorted(Comparator.comparing(
                            (TradingPair p) -> p.getQuoteVolume() == null ? 0d : p.getQuoteVolume()).reversed())
                    .limit(limit)
                    .toList();
        }
        return repository.findAll().stream()
                .filter(p -> Boolean.TRUE.equals(p.getTradingEnabled()))
                .filter(p -> quote.equalsIgnoreCase(p.getQuoteAsset()))
                .sorted(Comparator.comparing(
                        (TradingPair p) -> p.getQuoteVolume() == null ? 0d : p.getQuoteVolume()).reversed())
                .limit(limit)
                .toList();
    }

    @Transactional(readOnly = true)
    public List<TradingPair> activePairs() {
        return repository.findAll().stream()
                .filter(p -> Boolean.TRUE.equals(p.getTradingEnabled()))
                .toList();
    }

    private String resolveMarketSymbol(String input) {
        if (input == null) return "";
        return repository.findById(input)
                .map(TradingPair::getMarketSymbol)
                .orElseGet(() -> BinanceTrClient.toMarketSymbol(input));
    }

    private MarketPairDto toDto(TradingPair p) {
        return new MarketPairDto(
                p.getSymbol(),
                p.getMarketSymbol(),
                p.getBaseAsset(),
                p.getQuoteAsset(),
                p.getLastPrice(),
                p.getPriceChange(),
                p.getPriceChangePercent(),
                p.getHighPrice(),
                p.getLowPrice(),
                p.getVolume(),
                p.getQuoteVolume(),
                p.getUpdatedAt()
        );
    }
}
