package com.cryptoanalysis.service;

import com.cryptoanalysis.dto.CandleDto;
import com.cryptoanalysis.dto.SignalDto;
import com.cryptoanalysis.entity.NewsArticle;
import com.cryptoanalysis.entity.TradeSignal;
import com.cryptoanalysis.entity.TradingPair;
import com.cryptoanalysis.repository.TradeSignalRepository;
import com.cryptoanalysis.util.TrFmt;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.Set;

@Service
public class SignalService {

    private static final Logger log = LoggerFactory.getLogger(SignalService.class);
    private static final int FAST = 9;
    private static final int SLOW = 21;
    private static final int RSI_PERIOD = 14;

    private final MarketService marketService;
    private final NewsService newsService;
    private final TechnicalAnalysisService ta;
    private final TradeSignalRepository repository;
    private final ObjectMapper objectMapper;
    private final TurkishSummaryService turkishSummaryService;

    public SignalService(
            MarketService marketService,
            NewsService newsService,
            TechnicalAnalysisService ta,
            TradeSignalRepository repository,
            ObjectMapper objectMapper,
            TurkishSummaryService turkishSummaryService
    ) {
        this.marketService = marketService;
        this.newsService = newsService;
        this.ta = ta;
        this.repository = repository;
        this.objectMapper = objectMapper;
        this.turkishSummaryService = turkishSummaryService;
    }

    @Transactional
    public int scanOpportunities() {
        List<TradingPair> pairs = marketService.activePairs();
        // Prefer TRY pairs (Binance TR focus), then USDT — analyze top by volume
        List<TradingPair> focus = pairs.stream()
                .filter(p -> "TRY".equalsIgnoreCase(p.getQuoteAsset()) || "USDT".equalsIgnoreCase(p.getQuoteAsset()))
                .filter(p -> !AssetHints.isStablecoin(p.getBaseAsset()))
                .sorted((a, b) -> Double.compare(
                        b.getQuoteVolume() == null ? 0 : b.getQuoteVolume(),
                        a.getQuoteVolume() == null ? 0 : a.getQuoteVolume()))
                .limit(40)
                .toList();

        List<NewsArticle> recentNews = newsService.recentForSignals(40);
        int created = 0;

        for (TradingPair pair : focus) {
            try {
                created += analyzePair(pair, recentNews);
            } catch (Exception e) {
                log.debug("Signal scan skipped for {}: {}", pair.getSymbol(), e.getMessage());
            }
        }

        try {
            created += createNewsBasedSignals(recentNews, pairs);
        } catch (Exception e) {
            log.warn("News-based signal scan failed: {}", e.getMessage());
        }
        log.info("Signal scan complete. New signals: {}", created);
        return created;
    }

    private int analyzePair(TradingPair pair, List<NewsArticle> recentNews) throws Exception {
        // Sadece KAPANMIŞ mumlar: oluşmakta olan mumun hacmi/göstergeleri sinyal için güvenilir değil.
        List<CandleDto> candles = ta.closedCandles(
                marketService.getCandles(
                        pair.getMarketSymbol(), TechnicalAnalysisService.DEFAULT_ANALYSIS_INTERVAL, 80),
                TechnicalAnalysisService.DEFAULT_ANALYSIS_INTERVAL);
        if (candles.size() < 35) return 0;

        Double rsi = ta.rsi(candles, RSI_PERIOD);
        Double smaFast = ta.sma(candles, FAST);
        Double smaSlow = ta.sma(candles, SLOW);
        Double prevFast = ta.previousSma(candles, FAST);
        Double prevSlow = ta.previousSma(candles, SLOW);
        if (rsi == null || smaFast == null || smaSlow == null || prevFast == null || prevSlow == null) return 0;

        double lastClose = candles.get(candles.size() - 1).close();
        boolean volumeSpike = ta.volumeSpikeConfirmed(candles);
        Double ema12 = ta.ema(candles, 12);
        Double ema26 = ta.ema(candles, 26);
        Double macd = (ema12 != null && ema26 != null) ? ema12 - ema26 : null;
        TechnicalAnalysisService.MacdSnapshot macdSnap = ta.macdSnapshot(candles, 0);
        boolean bullishCross = ta.bullishCrossover(prevFast, prevSlow, smaFast, smaSlow);
        boolean bearishCross = ta.bearishCrossover(prevFast, prevSlow, smaFast, smaSlow);
        Double change = pair.getPriceChangePercent();
        TechnicalAnalysisService.BullScore bullScore =
                ta.computeBullScore(rsi, smaFast, smaSlow, lastClose, macdSnap, volumeSpike);

        Optional<NewsArticle> related = findRelatedNews(pair, recentNews);
        List<CandleDto> snapshot = ta.lastN(candles, 48);
        int created = 0;

        boolean goldLinked = AssetHints.isGoldLinked(pair.getBaseAsset());
        boolean tryQuote = AssetHints.isTryQuote(pair.getQuoteAsset());
        boolean crash = ta.isCrashMove(change);
        boolean rsiRecovery = ta.rsiCrossedAbove(candles, RSI_PERIOD, 30);
        boolean priceAboveSma9 = lastClose >= smaFast;

        boolean freefall = lastClose < smaFast && lastClose < smaSlow && smaFast < smaSlow
                && change != null && change <= -15;
        boolean extremeRsi = rsi < TechnicalAnalysisService.EXTREME_RSI;

        // Tek bildirim kuralı: aynı tarama turunda SAT + İZLE (veya AL + SAT) birlikte üretilmez.
        boolean highRisk = crash || freefall || (extremeRsi && change != null && change <= -15);

        if (highRisk) {
            String reason = buildCrashWatchReason(pair, rsi, smaFast, smaSlow, macd, lastClose, change, goldLinked, tryQuote);
            created += saveIfFresh(pair, "WATCH", "CRASH_RISK", reason, detail(rsi, smaFast, smaSlow, volumeSpike),
                    related.orElse(null), lastClose, change, rsi, smaFast, smaSlow, snapshot,
                    macdSnap, bullScore);
            return created;
        }

        if (rsiRecovery && rsi < 50 && (priceAboveSma9 || (macd != null && macd > 0))) {
            String reason = String.format(Locale.ROOT,
                    "%s için RSI 30’u aşağıdan yukarı kesti (RSI=%.1f) — aşırı satımdan dönüş teyidi. Fiyat/MACD destekliyor.",
                    pair.getSymbol(), rsi);
            reason = reason + " " + buildBuyReason(pair, rsi, smaFast, smaSlow, volumeSpike, bullishCross, change, related.orElse(null));
            created += saveIfFresh(pair, "BUY", "OVERSOLD_REVERSAL", reason, detail(rsi, smaFast, smaSlow, volumeSpike),
                    related.orElse(null), lastClose, change, rsi, smaFast, smaSlow, snapshot,
                    macdSnap, bullScore);
            return created;
        }

        if (rsi < 30) {
            String reason = String.format(Locale.ROOT,
                    "%s AŞIRI SATIM UYARISI (OVERSOLD_WATCH): RSI=%.1f — alım fırsatı değil. "
                            + "RSI 30↑, fiyat SMA9 üzerinde ve MACD toparlanması olmadan alım üretilmez.",
                    pair.getSymbol(), rsi);
            created += saveIfFresh(pair, "WATCH", "OVERSOLD_WATCH", reason, detail(rsi, smaFast, smaSlow, volumeSpike),
                    related.orElse(null), lastClose, change, rsi, smaFast, smaSlow, snapshot,
                    macdSnap, bullScore);
            return created;
        }

        boolean rsiLoss = ta.rsiCrossedBelow(candles, RSI_PERIOD, 70);
        boolean divergence = ta.bearishDivergence(candles, RSI_PERIOD, 20);
        boolean uptrend = ta.strongUptrend(smaFast, smaSlow, macd);

        boolean priceBelowSma9 = lastClose < smaFast;
        boolean macdBearish = ta.macdBearishConfirmed(candles);
        boolean structureBroken = priceBelowSma9 || ta.smaBearishState(smaFast, smaSlow) || bearishCross;
        int bearScore = 0;
        if (rsiLoss) bearScore++;
        if (macdBearish) bearScore++;
        if (bearishCross) bearScore++;
        if (priceBelowSma9) bearScore++;
        if (divergence) bearScore++;

        boolean lateEntry = change != null && change > AnalysisCardBuilder.CHANGE_HOT_PCT;

        // Ayı / boğa dalları birbirini dışlar — tek sinyal
        if (bearScore >= 3 && structureBroken) {
            String reason = buildConfirmedSellReason(pair, rsi, smaFast, smaSlow, rsiLoss, divergence,
                    volumeSpike, bearishCross, change, related.orElse(null), goldLinked, tryQuote);
            created += saveIfFresh(pair, "SELL", "STRONG_SELL", reason, detail(rsi, smaFast, smaSlow, volumeSpike),
                    related.orElse(null), lastClose, change, rsi, smaFast, smaSlow, snapshot,
                    macdSnap, bullScore);
        } else if (bearScore >= 2 && structureBroken) {
            String reason = buildConfirmedSellReason(pair, rsi, smaFast, smaSlow, rsiLoss, divergence,
                    volumeSpike, bearishCross, change, related.orElse(null), goldLinked, tryQuote);
            created += saveIfFresh(pair, "SELL", rsiLoss ? "RSI_MOMENTUM_LOSS" : "BEARISH_DIVERGENCE", reason,
                    detail(rsi, smaFast, smaSlow, volumeSpike),
                    related.orElse(null), lastClose, change, rsi, smaFast, smaSlow, snapshot,
                    macdSnap, bullScore);
        } else if (rsiLoss || divergence || (macdBearish && !uptrend)) {
            String reason = buildRsiWatchReason(pair, rsi, smaFast, smaSlow, macd, change, goldLinked, tryQuote);
            String watchType = (change != null && change >= 10 && !priceBelowSma9 && uptrend)
                    ? "PROFIT_TAKE_WATCH" : "SELL_WARNING";
            created += saveIfFresh(pair, "WATCH", watchType, reason, detail(rsi, smaFast, smaSlow, volumeSpike),
                    related.orElse(null), lastClose, change, rsi, smaFast, smaSlow, snapshot,
                    macdSnap, bullScore);
        } else if (rsi > 70 && !uptrend && (volumeSpike || (change != null && change > 8))) {
            String reason = buildSellReason(pair, rsi, smaFast, smaSlow, volumeSpike, bearishCross, change, related.orElse(null));
            created += saveIfFresh(pair, "WATCH", "OVERBOUGHT_WARNING", reason, detail(rsi, smaFast, smaSlow, volumeSpike),
                    related.orElse(null), lastClose, change, rsi, smaFast, smaSlow, snapshot,
                    macdSnap, bullScore);
        } else if (bullishCross && rsi >= AnalysisCardBuilder.RSI_BUY_MIN
                && rsi <= AnalysisCardBuilder.RSI_BUY_MAX && macd != null && macd > 0 && priceAboveSma9) {
            if (volumeSpike && !lateEntry) {
                String reason = String.format(Locale.ROOT,
                        "%s için SMA9 (%.4f) SMA21 (%.4f) boğa kesişimi + MACD>0 + hacim — alım teyidi. RSI=%.1f.%s",
                        pair.getSymbol(), smaFast, smaSlow, rsi,
                        tryQuote ? " " + AssetHints.tryPairContextTr(pair.getSymbol(), pair.getBaseAsset()) : "");
                created += saveIfFresh(pair, "BUY", "BULLISH_CROSSOVER", reason, detail(rsi, smaFast, smaSlow, volumeSpike),
                        related.orElse(null), lastClose, change, rsi, smaFast, smaSlow, snapshot,
                        macdSnap, bullScore);
            } else {
                String reason = String.format(Locale.ROOT,
                        "%s ALIM İZLEME: kısa vadeli boğa kesişimi — %s doğrudan ALIM FIRSATI değil.%s",
                        pair.getSymbol(),
                        lateEntry ? "24s aşırı şişmiş (geç giriş); " : "hacim/ek teyit eksik; ",
                        tryQuote ? " " + AssetHints.tryPairContextTr(pair.getSymbol(), pair.getBaseAsset()) : "");
                created += saveIfFresh(pair, "WATCH", "BUY_WATCH", reason, detail(rsi, smaFast, smaSlow, volumeSpike),
                        related.orElse(null), lastClose, change, rsi, smaFast, smaSlow, snapshot,
                        macdSnap, bullScore);
            }
        } else if (!bullishCross && !rsiRecovery && bullScore.score() >= 4) {
            String sideOut = lateEntry ? "WATCH" : "BUY";
            String typeOut = lateEntry ? "BUY_WATCH" : "STRONG_BUY_CONFIRM";
            String reason = lateEntry
                    ? String.format(Locale.ROOT,
                    "%s ALIM İZLEME: teknik skor 4/4 olsa da 24s aşırı şişmiş (geç giriş / kâr satışı riski) — ALIM FIRSATI değil.%s",
                    pair.getSymbol(),
                    tryQuote ? " " + AssetHints.tryPairContextTr(pair.getSymbol(), pair.getBaseAsset()) : "")
                    : String.format(Locale.ROOT,
                    "%s GÜÇLÜ ALIM TEYİDİ (bull skor=4/4): RSI %s · SMA+fiyat %s · MACD>sinyal %s · hacim %s.%s",
                    pair.getSymbol(),
                    bullScore.rsiOk() ? "✓" : "✗",
                    bullScore.smaOk() ? "✓" : "✗",
                    bullScore.macdOk() ? "✓" : "✗",
                    bullScore.volumeOk() ? "✓" : "✗",
                    tryQuote ? " " + AssetHints.tryPairContextTr(pair.getSymbol(), pair.getBaseAsset()) : "");
            created += saveIfFresh(pair, sideOut, typeOut, reason, detail(rsi, smaFast, smaSlow, volumeSpike),
                    related.orElse(null), lastClose, change, rsi, smaFast, smaSlow, snapshot,
                    macdSnap, bullScore);
        } else if (!bullishCross && !rsiRecovery && bullScore.score() >= 3) {
            String reason = String.format(Locale.ROOT,
                    "%s ALIM İZLEME (bull skor=%d/4): kısa vadeli yükseliş eğilimi — ALIM FIRSATI değil. "
                            + "RSI %s · SMA+fiyat %s · MACD>sinyal %s · hacim %s.%s",
                    pair.getSymbol(), bullScore.score(),
                    bullScore.rsiOk() ? "✓" : "✗",
                    bullScore.smaOk() ? "✓" : "✗",
                    bullScore.macdOk() ? "✓" : "✗",
                    bullScore.volumeOk() ? "✓" : "✗",
                    tryQuote ? " " + AssetHints.tryPairContextTr(pair.getSymbol(), pair.getBaseAsset()) : "");
            created += saveIfFresh(pair, "WATCH", "BUY_WATCH", reason, detail(rsi, smaFast, smaSlow, volumeSpike),
                    related.orElse(null), lastClose, change, rsi, smaFast, smaSlow, snapshot,
                    macdSnap, bullScore);
        } else if (bearishCross && bearScore < 2) {
            String reason = String.format(Locale.ROOT,
                    "%s için kısa vadeli ayı kesişimi OLAYI var ama ek teyit yetersiz. "
                            + "SMA9=%.4f SMA21=%.4f — karışık; güçlü satım değil.%s",
                    pair.getSymbol(), smaFast, smaSlow,
                    tryQuote ? " " + AssetHints.tryPairContextTr(pair.getSymbol(), pair.getBaseAsset()) : "");
            created += saveIfFresh(pair, "WATCH", "BEARISH_CROSS_WATCH", reason, detail(rsi, smaFast, smaSlow, volumeSpike),
                    related.orElse(null), lastClose, change, rsi, smaFast, smaSlow, snapshot,
                    macdSnap, bullScore);
        }

        return created;
    }

    private int createNewsBasedSignals(List<NewsArticle> news, List<TradingPair> pairs) throws Exception {
        int created = 0;
        Instant cutoff = Instant.now().minus(12, ChronoUnit.HOURS);
        String tf = TechnicalAnalysisService.DEFAULT_ANALYSIS_INTERVAL;
        for (NewsArticle article : news) {
            if (article.getPublishedAt() != null && article.getPublishedAt().isBefore(cutoff)) continue;
            String text = ((article.getTitle() == null ? "" : article.getTitle()) + " "
                    + (article.getBody() == null ? "" : article.getBody())).toUpperCase(Locale.ROOT);

            for (TradingPair pair : pairs) {
                String base = pair.getBaseAsset() == null ? "" : pair.getBaseAsset().toUpperCase(Locale.ROOT);
                if (!isMeaningfulBase(base)) continue;
                if (!mentionsAsset(text, base)) continue;

                List<CandleDto> candles = marketService.getCandles(pair.getMarketSymbol(), tf, 60);
                Double rsi = candles.size() >= 20 ? ta.rsi(candles, 14) : null;
                Double sma9 = ta.sma(candles, 9);
                Double sma21 = ta.sma(candles, 21);
                Double change = pair.getPriceChangePercent();
                boolean tryQuote = AssetHints.isTryQuote(pair.getQuoteAsset());

                if (article.isDelistRelated()) {
                    String reason = String.format(
                            "Delist/işlemden kaldırma haberi (%s). %s Binance TR’de riskli olabilir; satış veya pozisyon küçültme düşünülebilir.",
                            TurkishSummaryService.intervalShortTr(tf), pair.getSymbol());
                    String detail = buildNewsWatchDetail(pair, change, rsi, sma9, sma21, tryQuote, true);
                    created += saveIfFresh(pair, "SELL", "NEWS_DELIST", reason, detail, article,
                            pair.getLastPrice(), change, rsi, sma9, sma21, ta.lastN(candles, 48));
                    continue;
                }

                boolean dual = isDualSidedNews(text);
                boolean bullishTone = containsBullish(text) && !dual;
                // News alone never emits BUY: dual-sided, negative/flat 24h, or unconfirmed "bullish" → HABER / İZLEME
                boolean changeBlocksBuy = change == null || change <= 0.5;

                if (dual || bullishTone || mentionsAsset(text, base)) {
                    // Only create a watch when there is some news relevance; skip pure noise if neither dual nor bullish
                    if (!dual && !bullishTone) continue;

                    var card = AnalysisCardBuilder.build(new AnalysisCardBuilder.CardInput(
                            pair.getSymbol(),
                            pair.getBaseAsset(),
                            pair.getQuoteAsset(),
                            null,
                            pair.getLastPrice(),
                            change,
                            rsi,
                            sma9,
                            sma21,
                            null,
                            null,
                            null,
                            null,
                            false,
                            false,
                            true,
                            dual,
                            true,
                            article.getTitle(),
                            null,
                            null
                    ));
                    String reason = card.headline() + ". " + card.summary();
                    String detail = String.join(" ", card.attention());
                    if (detail.isBlank()) {
                        detail = buildNewsWatchDetail(pair, change, rsi, sma9, sma21, tryQuote, false);
                    }
                    // Never BUY from news alone — dual-sided or flat/down 24h always NEWS_WATCH
                    String type = (dual || changeBlocksBuy) ? "NEWS_WATCH" : "NEWS_BULLISH_WATCH";
                    created += saveIfFresh(pair, "WATCH", type, reason, detail, article,
                            pair.getLastPrice(), change, rsi, sma9, sma21, ta.lastN(candles, 48),
                            card.summary());
                }
            }
        }
        return created;
    }

    /** Clear-positive headlines — still not auto-BUY without price/tech confirm. */
    private boolean containsBullish(String upper) {
        return upper.contains("PARTNERSHIP") || upper.contains("LISTING") || upper.contains("APPROVAL")
                || upper.contains("ETF") || upper.contains("LAUNCH") || upper.contains("UPGRADE")
                || upper.contains("MAINNET") || upper.contains("ADOPTION");
    }

    /**
     * Dual-sided / ambiguous: can be read as infrastructure OR sell/unlock pressure
     * (e.g. staking exits, withdrawals awaiting, unlocks).
     */
    private boolean isDualSidedNews(String upper) {
        return upper.contains("WITHDRAW") || upper.contains("WITHDRAWAL")
                || upper.contains("STAKING EXIT") || upper.contains("UNSTAKE")
                || upper.contains("UNLOCK") || upper.contains("VESTING")
                || upper.contains("AWAITS WITHDRAWAL") || upper.contains("AWAITING WITHDRAWAL")
                || upper.contains("OUTFLOW") || upper.contains("SELL PRESSURE")
                || upper.contains("TOKEN UNLOCK") || upper.contains("CLIFF")
                || (upper.contains("STAKING") && (upper.contains("EXIT") || upper.contains("WITHDRAW")));
    }

    private String buildNewsWatchDetail(
            TradingPair pair,
            Double change,
            Double rsi,
            Double sma9,
            Double sma21,
            boolean tryQuote,
            boolean delist
    ) {
        StringBuilder sb = new StringBuilder();
        sb.append("Periyot: ").append(TurkishSummaryService.intervalShortTr(
                TechnicalAnalysisService.DEFAULT_ANALYSIS_INTERVAL)).append(". ");
        if (change != null) sb.append("24s ").append(TrFmt.pct(change)).append(". ");
        if (rsi != null) sb.append("RSI≈").append(TrFmt.rsi(rsi)).append(". ");
        if (sma9 != null && sma21 != null) {
            if (sma9 > sma21) sb.append("SMA9, SMA21 üzerinde. ");
            else sb.append("SMA9, SMA21 altında. ");
        }
        if (delist) {
            sb.append("Delist riski teknik teyitten bağımsız önceliklidir. ");
        } else {
            sb.append("Haber sonrası alım için ").append(pair.getBaseAsset())
                    .append("/USDT hacim ve kırılım teyidi bekleyin. ");
        }
        if (tryQuote) {
            sb.append(AssetHints.tryPairConfirmShort(pair.getBaseAsset()));
        }
        return sb.toString().trim();
    }

    private Optional<NewsArticle> findRelatedNews(TradingPair pair, List<NewsArticle> news) {
        String base = pair.getBaseAsset() == null ? "" : pair.getBaseAsset().toUpperCase(Locale.ROOT);
        if (!isMeaningfulBase(base)) return Optional.empty();
        return news.stream().filter(n -> {
            String t = ((n.getTitle() == null ? "" : n.getTitle()) + " " + (n.getBody() == null ? "" : n.getBody()))
                    .toUpperCase(Locale.ROOT);
            return mentionsAsset(t, base);
        }).findFirst();
    }

    private static boolean isMeaningfulBase(String base) {
        if (base == null || base.length() < 3) return false;
        // Avoid matching common English words that coincide with tickers
        return !Set.of("THE", "AND", "FOR", "ARE", "YOU", "ALL", "ONE", "NEW", "HOT", "GAS", "AI").contains(base);
    }

    private static boolean mentionsAsset(String upperText, String base) {
        return upperText.contains(" " + base + " ")
                || upperText.contains(base + "/")
                || upperText.contains("/" + base)
                || upperText.startsWith(base + " ")
                || upperText.contains("(" + base + ")")
                || upperText.contains("$" + base)
                || upperText.contains(base + "USDT")
                || upperText.contains(base + "TRY");
    }

    private int saveIfFresh(
            TradingPair pair,
            String side,
            String type,
            String reason,
            String detail,
            NewsArticle news,
            Double price,
            Double change,
            Double rsi,
            Double smaFast,
            Double smaSlow,
            List<CandleDto> snapshot
    ) throws Exception {
        return saveIfFresh(pair, side, type, reason, detail, news, price, change, rsi, smaFast, smaSlow, snapshot,
                null, null, null);
    }

    private int saveIfFresh(
            TradingPair pair,
            String side,
            String type,
            String reason,
            String detail,
            NewsArticle news,
            Double price,
            Double change,
            Double rsi,
            Double smaFast,
            Double smaSlow,
            List<CandleDto> snapshot,
            String summaryOverride
    ) throws Exception {
        return saveIfFresh(pair, side, type, reason, detail, news, price, change, rsi, smaFast, smaSlow, snapshot,
                summaryOverride, null, null);
    }

    private int saveIfFresh(
            TradingPair pair,
            String side,
            String type,
            String reason,
            String detail,
            NewsArticle news,
            Double price,
            Double change,
            Double rsi,
            Double smaFast,
            Double smaSlow,
            List<CandleDto> snapshot,
            TechnicalAnalysisService.MacdSnapshot macdSnap,
            TechnicalAnalysisService.BullScore bullScore
    ) throws Exception {
        return saveIfFresh(pair, side, type, reason, detail, news, price, change, rsi, smaFast, smaSlow, snapshot,
                null, macdSnap, bullScore);
    }

    private int saveIfFresh(
            TradingPair pair,
            String side,
            String type,
            String reason,
            String detail,
            NewsArticle news,
            Double price,
            Double change,
            Double rsi,
            Double smaFast,
            Double smaSlow,
            List<CandleDto> snapshot,
            String summaryOverride,
            TechnicalAnalysisService.MacdSnapshot macdSnap,
            TechnicalAnalysisService.BullScore bullScore
    ) throws Exception {
        Instant since = Instant.now().minus(6, ChronoUnit.HOURS);
        if (repository.findFirstBySymbolAndSignalTypeAndCreatedAtAfter(pair.getSymbol(), type, since).isPresent()) {
            return 0;
        }

        var card = buildSignalCard(pair, side, type, price, change, rsi, smaFast, smaSlow,
                macdSnap, bullScore, news, snapshot);

        // Kart etiketi BUY değilse zorlama ALIM FIRSATI kaydetme (geç giriş / hacim vb.)
        String outSide = side;
        String outType = type;
        if ("BUY".equals(side) && card != null && !"BUY".equals(card.side())) {
            outSide = "WATCH";
            if (!"BUY_WATCH".equals(type)) {
                outType = "BUY_WATCH";
            }
        }

        TradeSignal signal = new TradeSignal();
        signal.setSymbol(pair.getSymbol());
        signal.setMarketSymbol(pair.getMarketSymbol());
        signal.setSide(outSide);
        signal.setSignalType(outType);
        signal.setReason(reason);
        if (card != null) {
            signal.setAnalysisDetail(encodeCardDetail(card));
        } else {
            signal.setAnalysisDetail(detail == null ? "" : detail);
        }
        if (news != null) {
            signal.setRelatedNewsTitle(news.getTitle());
            signal.setRelatedNewsUrl(news.getUrl());
            signal.setRelatedNewsPublishedAt(news.getPublishedAt());
        }
        signal.setPriceAtSignal(price);
        signal.setChangePercent24h(change);
        signal.setRsi(rsi);
        signal.setSmaFast(smaFast);
        signal.setSmaSlow(smaSlow);
        if (summaryOverride != null && !summaryOverride.isBlank()) {
            signal.setSummaryTr(summaryOverride.trim());
        } else if (card != null && card.summary() != null && !card.summary().isBlank()) {
            // Tam kart özeti — reason kısaltması yok (yarım cümle / "kırılı…" sorunu)
            signal.setSummaryTr(card.summary());
        } else {
            signal.setSummaryTr(turkishSummaryService.summarizeSignal(
                    outSide, outType, pair.getSymbol(), null,
                    news != null ? news.getTitle() : null,
                    rsi, change));
        }
        signal.setChartSnapshotJson(objectMapper.writeValueAsString(snapshot == null ? List.of() : snapshot));
        signal.setCreatedAt(Instant.now());
        signal.setReadFlag(false);
        repository.save(signal);
        return 1;
    }

    /**
     * UI için yapılandırılmış JSON — ham ALOKASYON satırları Dikkat altında görünmez.
     * Eski tagged metinler frontend parseDetailBlocks ile hâlâ okunur.
     */
    private String encodeCardDetail(AnalysisCardBuilder.AnalysisCard card) {
        try {
            java.util.Map<String, Object> m = new java.util.LinkedHashMap<>();
            m.put("buyPct", card.suggestBuyPct() != null ? card.suggestBuyPct() : 0);
            m.put("sellPct", card.suggestSellPct() != null ? card.suggestSellPct() : 0);
            m.put("allocHint", card.allocationHint() != null ? card.allocationHint() : "");
            m.put("confirm", card.confirmThreshold() != null ? card.confirmThreshold() : "");
            m.put("cancel", card.cancelThreshold() != null ? card.cancelThreshold() : "");
            java.util.List<String> att = new java.util.ArrayList<>();
            if (card.attention() != null) {
                for (String a : card.attention()) {
                    if (a == null || a.isBlank()) continue;
                    if (a.startsWith("Pozitif teyit") || a.startsWith("Negatif iptal")) continue;
                    if (a.startsWith("ALOKASYON") || a.startsWith("ALIM_PCT") || a.startsWith("SATIM_PCT")) continue;
                    att.add(a.trim());
                }
            }
            m.put("attention", att);
            return objectMapper.writeValueAsString(m);
        } catch (Exception e) {
            return String.join("\n", card.attention() != null ? card.attention() : java.util.List.of());
        }
    }

    private AnalysisCardBuilder.AnalysisCard buildSignalCard(
            TradingPair pair,
            String side,
            String type,
            Double price,
            Double change,
            Double rsi,
            Double smaFast,
            Double smaSlow,
            TechnicalAnalysisService.MacdSnapshot macdSnap,
            TechnicalAnalysisService.BullScore bullScore,
            NewsArticle news,
            List<CandleDto> candles
    ) {
        boolean newsMode = type != null && type.startsWith("NEWS_");
        boolean crash = "CRASH_RISK".equals(type);
        boolean confirmedSell = "STRONG_SELL".equals(type)
                || "RSI_MOMENTUM_LOSS".equals(type)
                || "BEARISH_DIVERGENCE".equals(type);
        boolean dual = false;
        boolean mentions = news != null;
        if (news != null && news.getTitle() != null) {
            String upper = news.getTitle().toUpperCase(Locale.ROOT);
            dual = upper.contains("UNLOCK") || upper.contains("WITHDRAW") || upper.contains("VESTING");
            String base = pair.getBaseAsset() == null ? "" : pair.getBaseAsset().toUpperCase(Locale.ROOT);
            mentions = !base.isBlank() && mentionsAsset(upper, base);
        }
        Integer score = bullScore != null ? bullScore.score() : null;
        Boolean volOk = bullScore != null ? bullScore.volumeOk() : null;
        if (newsMode && score == null) {
            score = null; // haber-only: skor yok
        }
        return AnalysisCardBuilder.build(new AnalysisCardBuilder.CardInput(
                pair.getSymbol(),
                pair.getBaseAsset(),
                pair.getQuoteAsset(),
                TechnicalAnalysisService.DEFAULT_ANALYSIS_INTERVAL,
                price,
                change,
                rsi,
                smaFast,
                smaSlow,
                macdSnap != null ? macdSnap.line() : null,
                macdSnap != null ? macdSnap.signal() : null,
                score,
                volOk,
                confirmedSell,
                crash,
                newsMode,
                dual,
                mentions,
                news != null ? news.getTitle() : null,
                ta.changePercentOverHours(candles, TechnicalAnalysisService.DEFAULT_ANALYSIS_INTERVAL, 48),
                newsMode ? null : ta.youngListing(marketService.getCandles(pair.getMarketSymbol(), "1d", 30))
        ));
    }

    private String buildBuyReason(
            TradingPair pair, double rsi, double smaFast, double smaSlow,
            boolean volumeSpike, boolean bullishCross, Double change, NewsArticle news
    ) {
        List<String> parts = new ArrayList<>();
        parts.add(String.format(Locale.ROOT, "%s grafiğinde RSI=%.1f (aşırı satım <30).", pair.getSymbol(), rsi));
        if (bullishCross) {
            parts.add(String.format(Locale.ROOT,
                    "SMA9 (%.4f) SMA21 (%.4f) üstüne geçti — kısa vadeli boğa kesişimi.", smaFast, smaSlow));
        }
        if (volumeSpike) parts.add("Kapanmış mum hacmi 20 mum ortalamasının en az 1,3 katı (ilgi artışı).");
        if (change != null && change < -6) {
            parts.add(String.format(Locale.ROOT, "24s değişim %+.2f%% — sert düşüş sonrası tepki alımı ihtimali.", change));
        }
        if (news != null) parts.add("İlgili haber: \"" + news.getTitle() + "\".");
        parts.add("Bu bir tavsiye değildir; kendi risk analizinizi yapın.");
        return String.join(" ", parts);
    }

    private String buildSellReason(
            TradingPair pair, double rsi, double smaFast, double smaSlow,
            boolean volumeSpike, boolean bearishCross, Double change, NewsArticle news
    ) {
        List<String> parts = new ArrayList<>();
        parts.add(String.format(Locale.ROOT, "%s grafiğinde RSI=%.1f (aşırı alım >70).", pair.getSymbol(), rsi));
        if (bearishCross) {
            parts.add(String.format(Locale.ROOT,
                    "SMA9 (%.4f) SMA21 (%.4f) altına indi — kısa vadeli ayı kesişimi.", smaFast, smaSlow));
        }
        if (volumeSpike) parts.add("Hacim patlaması — dağıtım riski.");
        if (change != null && change > 8) {
            parts.add(String.format(Locale.ROOT, "24s değişim %+.2f%% — hızlı yükseliş sonrası kâr realizasyonu düşünülebilir.", change));
        }
        parts.add("Aşırı alım tek başına fiyatın hemen düşeceği anlamına gelmez.");
        if (news != null) parts.add("İlgili haber: \"" + news.getTitle() + "\".");
        parts.add("Bu bir tavsiye değildir; kendi risk analizinizi yapın.");
        return String.join(" ", parts);
    }

    private String buildConfirmedSellReason(
            TradingPair pair, double rsi, double smaFast, double smaSlow,
            boolean rsiLoss, boolean divergence, boolean volumeSpike, boolean bearishCross,
            Double change, NewsArticle news, boolean goldLinked, boolean tryQuote
    ) {
        List<String> parts = new ArrayList<>();
        parts.add(String.format(Locale.ROOT, "%s için satım zamanlaması güçlendi (RSI=%.1f).", pair.getSymbol(), rsi));
        if (rsiLoss) {
            parts.add("RSI 70 seviyesini yukarıdan aşağı kesti — aşırı alım sonrası ivme kaybı onaylandı.");
        }
        if (divergence) {
            parts.add("Negatif uyumsuzluk ek teyitle birlikte değerlendiriliyor.");
        }
        if (bearishCross) {
            parts.add(String.format(Locale.ROOT,
                    "SMA9 (%.4f) SMA21 (%.4f) altına indi — kısa vadeli ayı kesişimi.", smaFast, smaSlow));
        }
        if (volumeSpike) parts.add("Hacimde artış — dağıtım / kâr realizasyonu izleniyor.");
        if (change != null) {
            parts.add(String.format(Locale.ROOT, "24s değişim %+.2f%%.", change));
        }
        if (goldLinked) parts.add(AssetHints.goldContextTr(pair.getSymbol()));
        else if (tryQuote) parts.add(AssetHints.tryPairContextTr(pair.getSymbol(), pair.getBaseAsset()));
        if (news != null) parts.add("İlgili haber: \"" + news.getTitle() + "\".");
        parts.add("Bu bir tavsiye değildir; kendi risk analizinizi yapın.");
        return String.join(" ", parts);
    }

    private String buildWatchReason(
            TradingPair pair, double rsi, double smaFast, double smaSlow,
            Double change, boolean goldLinked, boolean tryQuote
    ) {
        List<String> parts = new ArrayList<>();
        parts.add(String.format(Locale.ROOT,
                "%s için izle / temkin uyarısı: negatif uyumsuzluk var ama SMA9 (%.4f) > SMA21 (%.4f) ve RSI=%.1f nötr/olumlu — trend bozulmuş sayılmaz.",
                pair.getSymbol(), smaFast, smaSlow, rsi));
        parts.add("Bu bir sat emri değildir; kısmi kâr veya ortalamalara geri çekilme beklemek daha dengeli olabilir.");
        if (change != null) {
            parts.add(String.format(Locale.ROOT, "24s değişim %+.2f%%.", change));
        }
        if (goldLinked) parts.add(AssetHints.goldContextTr(pair.getSymbol()));
        else if (tryQuote) parts.add(AssetHints.tryPairContextTr(pair.getSymbol(), pair.getBaseAsset()));
        parts.add("Bu bir tavsiye değildir; kendi risk analizinizi yapın.");
        return String.join(" ", parts);
    }

    private String buildCrashWatchReason(
            TradingPair pair, double rsi, double smaFast, double smaSlow,
            Double macd, double lastClose, Double change, boolean goldLinked, boolean tryQuote
    ) {
        List<String> parts = new ArrayList<>();
        parts.add(String.format(Locale.ROOT,
                "%s için OLAĞANÜSTÜ VOLATİLİTE / ÇÖKÜŞ RİSKİ: 24s %+.2f%%. Bu bir alım fırsatı değildir (düşen bıçak).",
                pair.getSymbol(), change == null ? 0 : change));
        parts.add(String.format(Locale.ROOT,
                "Fiyat %.4f, SMA9 %.4f, SMA21 %.4f — fiyat ortalamaların altında serbest düşüş yapısında.",
                lastClose, smaFast, smaSlow));
        parts.add(String.format(Locale.ROOT, "RSI=%.1f aşırı satımda olabilir ama çöküşte günlerce düşük kalabilir.", rsi));
        if (macd != null) {
            parts.add(String.format(Locale.ROOT, "MACD=%.6f — düşüş momentumu hâlâ baskın.", macd));
        }
        parts.add("Dönüş için RSI 30↑, fiyat>SMA9 veya MACD toparlanması aranmalı.");
        if (goldLinked) parts.add(AssetHints.goldContextTr(pair.getSymbol()));
        else if (tryQuote) parts.add(AssetHints.tryPairContextTr(pair.getSymbol(), pair.getBaseAsset()));
        parts.add("Bu bir tavsiye değildir; kendi risk analizinizi yapın.");
        return String.join(" ", parts);
    }

    private String buildRsiWatchReason(
            TradingPair pair, double rsi, double smaFast, double smaSlow,
            Double macd, Double change, boolean goldLinked, boolean tryQuote
    ) {
        List<String> parts = new ArrayList<>();
        boolean strongRally = change != null && change >= 10 && smaFast > smaSlow;
        if (strongRally) {
            parts.add(String.format(Locale.ROOT,
                    "%s için KÂR REALİZASYONU / DİNLENME UYARISI: RSI 70’i aşağı kesti (RSI=%.1f), 24s %+.2f%% ralli sonrası soluklanma.",
                    pair.getSymbol(), rsi, change));
        } else {
            parts.add(String.format(Locale.ROOT,
                    "%s için risk / ivme kaybı uyarısı: RSI 70’i yukarıdan aşağı kesti (RSI=%.1f).",
                    pair.getSymbol(), rsi));
        }
        parts.add(String.format(Locale.ROOT,
                "SMA9 (%.4f) hâlâ SMA21 (%.4f) üzerinde%s — yükseliş bozulmuş sayılmaz; bu ‘sat ve çık’ değil ‘kısmi kâr / stop’u yukarı çek’ sinyalidir.",
                smaFast, smaSlow,
                macd != null && macd >= 0 ? String.format(Locale.ROOT, " ve MACD=%.6f pozitif", macd) : ""));
        parts.add("Gerçek satım için MACD negatife veya fiyat SMA9 altına inmeli; ‘ek teyit’ yokken satım güçlendi denmez.");
        if (change != null) {
            parts.add(String.format(Locale.ROOT, "24s değişim %+.2f%%.", change));
        }
        if (goldLinked) parts.add(AssetHints.goldContextTr(pair.getSymbol()));
        else if (tryQuote) parts.add(AssetHints.tryPairContextTr(pair.getSymbol(), pair.getBaseAsset()));
        parts.add("Bu bir tavsiye değildir; kendi risk analizinizi yapın.");
        return String.join(" ", parts);
    }

    private String detail(double rsi, double smaFast, double smaSlow, boolean volumeSpike) {
        return String.format(Locale.ROOT,
                "Gösterge özeti — RSI(14)=%.2f, SMA(9)=%.6f, SMA(21)=%.6f, hacim spike=%s. Zaman dilimi: 4 saatlik kapanmış mumlar.",
                rsi, smaFast, smaSlow, volumeSpike);
    }

    @Transactional(readOnly = true)
    public List<SignalDto> list(String side, int limit) {
        // Fetch a wider window, then sort by news date (fallback: signal createdAt) newest -> oldest
        int fetch = Math.min(Math.max(limit * 3, 100), 300);
        List<TradeSignal> signals = (side == null || side.isBlank())
                ? repository.findAllByOrderByCreatedAtDesc(PageRequest.of(0, fetch))
                : repository.findBySideOrderByCreatedAtDesc(side.toUpperCase(Locale.ROOT), PageRequest.of(0, fetch));
        return signals.stream()
                .sorted(Comparator
                        .comparing((TradeSignal s) ->
                                        s.getRelatedNewsPublishedAt() != null
                                                ? s.getRelatedNewsPublishedAt()
                                                : s.getCreatedAt(),
                                Comparator.nullsLast(Comparator.reverseOrder()))
                        .thenComparing(TradeSignal::getCreatedAt, Comparator.nullsLast(Comparator.reverseOrder())))
                .limit(limit)
                .map(this::toDto)
                .toList();
    }

    @Transactional
    public void markRead(Long id) {
        repository.findById(id).ifPresent(s -> {
            s.setReadFlag(true);
            repository.save(s);
        });
    }

    @Transactional
    public boolean deleteById(Long id) {
        if (!repository.existsById(id)) return false;
        repository.deleteById(id);
        return true;
    }

    @Transactional
    public long deleteAll() {
        long count = repository.count();
        repository.deleteAllInBatch();
        return count;
    }

    @Transactional(readOnly = true)
    public long unreadCount() {
        return repository.countByReadFlagFalse();
    }

    private SignalDto toDto(TradeSignal s) {
        List<CandleDto> chart = List.of();
        try {
            if (s.getChartSnapshotJson() != null && !s.getChartSnapshotJson().isBlank()) {
                chart = objectMapper.readValue(s.getChartSnapshotJson(), new TypeReference<>() {});
            }
        } catch (Exception ignored) {}
        String summary = s.getSummaryTr();
        if (summary == null || summary.isBlank()) {
            summary = turkishSummaryService.summarizeSignal(
                    s.getSide(), s.getSignalType(), s.getSymbol(), s.getReason(),
                    s.getRelatedNewsTitle(), s.getRsi(), s.getChangePercent24h());
        }
        var alloc = parseAllocation(s.getAnalysisDetail());
        return new SignalDto(
                s.getId(),
                s.getSymbol(),
                s.getMarketSymbol(),
                s.getSide(),
                s.getSignalType(),
                s.getReason(),
                summary,
                s.getAnalysisDetail(),
                s.getRelatedNewsTitle(),
                s.getRelatedNewsUrl(),
                s.getRelatedNewsPublishedAt(),
                s.getPriceAtSignal(),
                s.getChangePercent24h(),
                s.getRsi(),
                s.getSmaFast(),
                s.getSmaSlow(),
                chart,
                s.getCreatedAt(),
                s.isReadFlag(),
                alloc.buyPct(),
                alloc.sellPct(),
                alloc.hint()
        );
    }

    private record AllocParse(Integer buyPct, Integer sellPct, String hint) {}

    private static AllocParse parseAllocation(String detail) {
        if (detail == null || detail.isBlank()) return new AllocParse(null, null, null);
        Integer buy = null;
        Integer sell = null;
        String hint = null;
        for (String line : detail.split("\n")) {
            String t = line.trim();
            if (t.startsWith("ALOKASYON:")) hint = t.substring("ALOKASYON:".length()).trim();
            else if (t.startsWith("ALIM_PCT:")) {
                try { buy = Integer.parseInt(t.substring("ALIM_PCT:".length()).trim()); } catch (Exception ignored) {}
            } else if (t.startsWith("SATIM_PCT:")) {
                try { sell = Integer.parseInt(t.substring("SATIM_PCT:".length()).trim()); } catch (Exception ignored) {}
            }
        }
        return new AllocParse(buy, sell, hint);
    }
}
