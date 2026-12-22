package com.cryptoanalysis.service;

import com.cryptoanalysis.dto.AutoScanOpportunityDto;
import com.cryptoanalysis.dto.CandleDto;
import com.cryptoanalysis.dto.TechnicalAnalysisDto;
import com.cryptoanalysis.entity.TradingPair;
import com.cryptoanalysis.util.TrFmt;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

@Service
public class TechnicalAnalysisService {

    /** Default candle interval for auto-scan / bot signals (noise–signal balance). */
    public static final String DEFAULT_ANALYSIS_INTERVAL = "4h";

    /** Optional short-horizon interval (noisier; timing aid only). */
    public static final String SHORT_ANALYSIS_INTERVAL = "1h";

    /** Min relative gap between SMA9 and SMA21 to accept a crossover (~0.25%). Filters choppy fakeouts. */
    public static final double SMA_CROSS_MIN_SEP = 0.0015;

    /**
     * Dead-zone for SMA state labels: |(SMA9−SMA21)/SMA21| must be ≥ 0.3%.
     * Smaller gaps → yatay / nötr (sawtooth filter), even if SMA9 &gt; SMA21.
     */
    public static final double SMA_STATE_MIN_SEP = 0.003;

    /**
     * Closed-bar volume vs prior 20-bar average — bull confirmation threshold.
     * Literature: signal candle (or the one right after) at ≥1.3–1.5× average.
     */
    public static final double VOLUME_SPIKE_MULT = 1.3;

    /** 24h drop at/below this → never emit BUY (crash / falling-knife guard). */
    public static final double CRASH_CHANGE_PCT = -20.0;

    /** RSI below this is treated as extreme / sanity-check territory. */
    public static final double EXTREME_RSI = 5.0;

    public TechnicalAnalysisService() {
    }

    public boolean meaningfulSmaSeparation(Double fast, Double slow) {
        return meaningfulSmaSeparation(fast, slow, SMA_CROSS_MIN_SEP);
    }

    public boolean meaningfulSmaSeparation(Double fast, Double slow, double minSep) {
        if (fast == null || slow == null) return false;
        double denom = Math.abs(slow);
        if (denom < 1e-12) return false;
        return Math.abs(fast - slow) / denom >= minSep;
    }

    /** True when SMAs are too close to call a directional state (dead zone). */
    public boolean smaDeadZone(Double smaFast, Double smaSlow) {
        if (smaFast == null || smaSlow == null) return false;
        return !meaningfulSmaSeparation(smaFast, smaSlow, SMA_STATE_MIN_SEP);
    }

    /** Short-term bullish crossover (SMA9×SMA21) — not the 50/200 “golden cross”. */
    public boolean bullishCrossover(Double prevFast, Double prevSlow, Double smaFast, Double smaSlow) {
        return prevFast != null && prevSlow != null && smaFast != null && smaSlow != null
                && prevFast <= prevSlow && smaFast > smaSlow
                && meaningfulSmaSeparation(smaFast, smaSlow);
    }

    /** Short-term bearish crossover EVENT (SMA9 crosses from above to below SMA21) — not 50/200 death cross. */
    public boolean bearishCrossover(Double prevFast, Double prevSlow, Double smaFast, Double smaSlow) {
        return prevFast != null && prevSlow != null && smaFast != null && smaSlow != null
                && prevFast >= prevSlow && smaFast < smaSlow
                && meaningfulSmaSeparation(smaFast, smaSlow);
    }

    /** Current position: SMA9 below SMA21 with meaningful gap (not dead zone / not a fresh cross). */
    public boolean smaBearishState(Double smaFast, Double smaSlow) {
        return smaFast != null && smaSlow != null && smaFast < smaSlow
                && meaningfulSmaSeparation(smaFast, smaSlow, SMA_STATE_MIN_SEP);
    }

    /** Current position: SMA9 above SMA21 with ≥0.3% gap (dead zone → neither bullish nor bearish). */
    public boolean smaBullishState(Double smaFast, Double smaSlow) {
        return smaFast != null && smaSlow != null && smaFast > smaSlow
                && meaningfulSmaSeparation(smaFast, smaSlow, SMA_STATE_MIN_SEP);
    }

    public Double rsi(List<CandleDto> candles, int period) {
        return rsiAt(candles, period, 0);
    }

    /** RSI ending at candles.size()-1-offset (offset=0 → last bar). */
    public Double rsiAt(List<CandleDto> candles, int period, int offsetFromEnd) {
        if (candles == null) return null;
        int end = candles.size() - offsetFromEnd;
        if (end < period + 1) return null;
        double gain = 0, loss = 0;
        for (int i = end - period; i < end; i++) {
            double change = candles.get(i).close() - candles.get(i - 1).close();
            if (change >= 0) gain += change;
            else loss -= change;
        }
        if (loss == 0) return 100.0;
        double rs = (gain / period) / (loss / period);
        return 100.0 - (100.0 / (1.0 + rs));
    }

    public Double previousRsi(List<CandleDto> candles, int period) {
        return rsiAt(candles, period, 1);
    }

    /** RSI was above level and now at/below — momentum loss confirmation. */
    public boolean rsiCrossedBelow(List<CandleDto> candles, int period, double level) {
        Double prev = previousRsi(candles, period);
        Double curr = rsi(candles, period);
        return prev != null && curr != null && prev > level && curr <= level;
    }

    /** RSI was below level and now at/above — oversold recovery confirmation. */
    public boolean rsiCrossedAbove(List<CandleDto> candles, int period, double level) {
        Double prev = previousRsi(candles, period);
        Double curr = rsi(candles, period);
        return prev != null && curr != null && prev < level && curr >= level;
    }

    public boolean isCrashMove(Double changePercent24h) {
        return changePercent24h != null && changePercent24h <= CRASH_CHANGE_PCT;
    }

    /**
     * Price made a higher high while RSI made a lower high over the recent window
     * (classic bearish divergence — better sell timing than RSI>70 alone).
     */
    public boolean bearishDivergence(List<CandleDto> candles, int period, int lookback) {
        if (candles == null || candles.size() < period + lookback + 2) return false;
        int n = candles.size();
        int from = n - lookback;
        int mid = from + lookback / 2;

        int priceHigh1 = from;
        int priceHigh2 = mid;
        for (int i = from; i < mid; i++) {
            if (candles.get(i).close() >= candles.get(priceHigh1).close()) priceHigh1 = i;
        }
        for (int i = mid; i < n; i++) {
            if (candles.get(i).close() >= candles.get(priceHigh2).close()) priceHigh2 = i;
        }
        if (priceHigh2 <= priceHigh1) return false;

        Double rsi1 = rsiAt(candles, period, n - 1 - priceHigh1);
        Double rsi2 = rsiAt(candles, period, n - 1 - priceHigh2);
        if (rsi1 == null || rsi2 == null) return false;

        double priceHigher = candles.get(priceHigh2).close() - candles.get(priceHigh1).close();
        return priceHigher > 0 && rsi2 < rsi1 - 2.0;
    }

    public boolean strongUptrend(Double sma9, Double sma21, Double macd) {
        return smaBullishState(sma9, sma21) && (macd == null || macd >= 0);
    }

    public boolean isVolumeSpike(double lastVol, double avgVol) {
        return avgVol > 0 && lastVol >= avgVol * VOLUME_SPIKE_MULT;
    }

    /** Candle length in seconds for Binance-style interval strings (0 = unknown). */
    public static long intervalSeconds(String interval) {
        if (interval == null || interval.length() < 2) return 0;
        try {
            long n = Long.parseLong(interval.substring(0, interval.length() - 1));
            return switch (interval.charAt(interval.length() - 1)) {
                case 'm' -> n * 60;
                case 'h' -> n * 3600;
                case 'd' -> n * 86400;
                case 'w' -> n * 7 * 86400;
                default -> 0;
            };
        } catch (NumberFormatException e) {
            return 0;
        }
    }

    /**
     * Drops the still-forming last candle. Indicators and (especially) volume must be read on
     * CLOSED bars: a partial bar's volume almost never beats the 20-bar average, and RSI/SMA/MACD
     * flicker intrabar.
     */
    public List<CandleDto> closedCandles(List<CandleDto> candles, String interval) {
        if (candles == null || candles.isEmpty()) return candles == null ? List.of() : candles;
        long sec = intervalSeconds(interval);
        if (sec <= 0) return candles;
        CandleDto last = candles.get(candles.size() - 1);
        long now = java.time.Instant.now().getEpochSecond();
        if (last.time() + sec > now) {
            return new ArrayList<>(candles.subList(0, candles.size() - 1));
        }
        return candles;
    }

    /**
     * Best volume of the last two CLOSED bars divided by the average of the 20 bars before them
     * (signal candle or the one right after it). 0 when there is not enough history.
     */
    public double volumeRatio(List<CandleDto> closed) {
        final int base = 20;
        if (closed == null || closed.size() < base + 2) return 0;
        int n = closed.size();
        double sum = 0;
        for (int i = n - 2 - base; i < n - 2; i++) sum += closed.get(i).volume();
        double avg = sum / base;
        if (avg <= 0) return 0;
        double best = Math.max(closed.get(n - 1).volume(), closed.get(n - 2).volume());
        return best / avg;
    }

    public boolean volumeSpikeConfirmed(List<CandleDto> closed) {
        return volumeRatio(closed) >= VOLUME_SPIKE_MULT;
    }

    /** Close-to-close change over the last {@code hours}, using closed bars of {@code interval}. */
    public Double changePercentOverHours(List<CandleDto> closed, String interval, int hours) {
        long sec = intervalSeconds(interval);
        if (sec <= 0 || closed == null || closed.isEmpty() || hours <= 0) return null;
        int bars = (int) Math.max(1, Math.round(hours * 3600.0 / sec));
        if (closed.size() <= bars) return null;
        double prev = closed.get(closed.size() - 1 - bars).close();
        double last = closed.get(closed.size() - 1).close();
        if (prev == 0) return null;
        return (last - prev) / prev * 100.0;
    }

    /**
     * Fewer than {@link AnalysisCardBuilder#MIN_LISTING_DAYS} closed daily bars → new listing.
     * An empty fetch is treated as unknown, not young, so a data outage does not hide every pair.
     */
    public boolean youngListing(List<CandleDto> dailyCandles) {
        if (dailyCandles == null || dailyCandles.isEmpty()) return false;
        List<CandleDto> closed = closedCandles(dailyCandles, "1d");
        return closed.size() < AnalysisCardBuilder.MIN_LISTING_DAYS;
    }

    /**
     * Weighted bull confluence (ACT-style table):
     * RSI 50–70 +1; SMA9&gt;SMA21 (≥0.3%) and price≥SMA9 +1; MACD&gt;0 and MACD&gt;signal +1; volume spike +1.
     * 3 → ALIM İZLEME | 4 → GÜÇLÜ ALIM TEYİDİ.
     */
    public BullScore computeBullScore(Double rsi, Double sma9, Double sma21, double lastPrice,
                                      MacdSnapshot macd, boolean volumeSpike) {
        // Healthy buy band 50–68; 70+ is overbought (never ALIM FIRSATI via score alone)
        boolean rsiOk = rsi != null
                && rsi >= AnalysisCardBuilder.RSI_BUY_MIN
                && rsi <= AnalysisCardBuilder.RSI_BUY_MAX;
        boolean smaOk = smaBullishState(sma9, sma21) && lastPrice >= sma9;
        boolean macdOk = macd != null && macd.line() > 0 && macd.line() > macd.signal();
        boolean volumeOk = volumeSpike;
        int score = (rsiOk ? 1 : 0) + (smaOk ? 1 : 0) + (macdOk ? 1 : 0) + (volumeOk ? 1 : 0);
        return new BullScore(score, rsiOk, smaOk, macdOk, volumeOk);
    }

    public record BullScore(int score, boolean rsiOk, boolean smaOk, boolean macdOk, boolean volumeOk) {}

    public Double sma(List<CandleDto> candles, int period) {
        if (candles == null || candles.size() < period) return null;
        double sum = 0;
        for (int i = candles.size() - period; i < candles.size(); i++) {
            sum += candles.get(i).close();
        }
        return sum / period;
    }

    public Double previousSma(List<CandleDto> candles, int period) {
        if (candles == null || candles.size() < period + 1) return null;
        List<CandleDto> sliced = candles.subList(0, candles.size() - 1);
        return sma(sliced, period);
    }

    public Double ema(List<CandleDto> candles, int period) {
        List<Double> series = emaSeries(candles, period);
        if (series == null || series.isEmpty()) return null;
        return series.get(series.size() - 1);
    }

    /**
     * Progressive EMA over the full series (seed = SMA of first {@code period} closes).
     * Index i holds EMA ending at candle i; values before period-1 are unused (NaN).
     */
    public List<Double> emaSeries(List<CandleDto> candles, int period) {
        if (candles == null || candles.size() < period) return null;
        List<Double> out = new ArrayList<>(candles.size());
        for (int i = 0; i < candles.size(); i++) out.add(Double.NaN);
        double sum = 0;
        for (int i = 0; i < period; i++) sum += candles.get(i).close();
        double ema = sum / period;
        out.set(period - 1, ema);
        double k = 2.0 / (period + 1.0);
        for (int i = period; i < candles.size(); i++) {
            ema = candles.get(i).close() * k + ema * (1 - k);
            out.set(i, ema);
        }
        return out;
    }

    public Double previousMacd(List<CandleDto> candles) {
        MacdSnapshot snap = macdSnapshot(candles, 1);
        return snap == null ? null : snap.line();
    }

    /**
     * MACD line (EMA12−EMA26), signal (EMA9 of MACD), histogram — progressive series.
     * offsetFromEnd=0 → last bar; 1 → previous bar.
     */
    public MacdSnapshot macdSnapshot(List<CandleDto> candles, int offsetFromEnd) {
        if (candles == null || candles.size() < 35 + offsetFromEnd) return null;
        int endIdx = candles.size() - 1 - offsetFromEnd;
        if (endIdx < 33) return null; // need room for EMA26 + MACD EMA9 warm-up

        List<Double> ema12 = emaSeries(candles, 12);
        List<Double> ema26 = emaSeries(candles, 26);
        if (ema12 == null || ema26 == null) return null;

        // MACD line from first valid EMA26 bar
        List<Double> macdLine = new ArrayList<>();
        for (int i = 25; i <= endIdx; i++) {
            double a = ema12.get(i);
            double b = ema26.get(i);
            if (Double.isNaN(a) || Double.isNaN(b)) continue;
            macdLine.add(a - b);
        }
        if (macdLine.size() < 9) return null;

        // Signal = EMA9 of MACD (seed = SMA of first 9 MACD values)
        double signalSeed = 0;
        for (int i = 0; i < 9; i++) signalSeed += macdLine.get(i);
        double signal = signalSeed / 9.0;
        double k = 2.0 / (9 + 1.0);
        for (int i = 9; i < macdLine.size(); i++) {
            signal = macdLine.get(i) * k + signal * (1 - k);
        }
        double line = macdLine.get(macdLine.size() - 1);
        return new MacdSnapshot(line, signal, line - signal);
    }

    /** True only when MACD line is clearly below zero AND below its signal line. */
    public boolean macdBearishConfirmed(List<CandleDto> candles) {
        MacdSnapshot m = macdSnapshot(candles, 0);
        if (m == null) return false;
        // Near-zero MACD is indecisive — don't treat as bearish confirm
        if (Math.abs(m.line()) < nearZeroMacdThreshold(candles)) return false;
        return m.line() < 0 && m.line() < m.signal();
    }

    /** Adaptive near-zero band from recent price scale (~0.05% of last price, min 1e-5). */
    public double nearZeroMacdThreshold(List<CandleDto> candles) {
        if (candles == null || candles.isEmpty()) return 1e-4;
        double px = Math.abs(candles.get(candles.size() - 1).close());
        return Math.max(1e-5, px * 0.0005);
    }

    public record MacdSnapshot(double line, double signal, double histogram) {}

    public double avgVolume(List<CandleDto> candles, int period) {
        if (candles == null || candles.size() < period) return 0;
        double sum = 0;
        for (int i = candles.size() - period; i < candles.size(); i++) {
            sum += candles.get(i).volume();
        }
        return sum / period;
    }

    public List<CandleDto> lastN(List<CandleDto> candles, int n) {
        if (candles == null || candles.isEmpty()) return List.of();
        int from = Math.max(0, candles.size() - n);
        return new ArrayList<>(candles.subList(from, candles.size()));
    }

    public TechnicalAnalysisDto analyze(TradingPair pair, List<CandleDto> rawCandles, String interval) {
        return analyze(pair, rawCandles, interval, false);
    }

    public TechnicalAnalysisDto analyze(TradingPair pair, List<CandleDto> rawCandles, String interval, boolean youngListing) {
        List<CandleDto> chartCandles = rawCandles; // chart keeps the live bar
        List<CandleDto> candles = closedCandles(rawCandles, interval);
        Double rsi = rsi(candles, 14);
        Double sma9 = sma(candles, 9);
        Double sma21 = sma(candles, 21);
        Double ema12 = ema(candles, 12);
        Double ema26 = ema(candles, 26);
        MacdSnapshot macdLiveEarly = macdSnapshot(candles, 0);
        Double macd = macdLiveEarly != null ? macdLiveEarly.line()
                : ((ema12 != null && ema26 != null) ? ema12 - ema26 : null);
        double avgVol = avgVolume(candles, 20);
        double lastVol = candles.isEmpty() ? 0 : candles.get(candles.size() - 1).volume();
        boolean volumeSpike = volumeSpikeConfirmed(candles);
        Double change = pair.getPriceChangePercent();
        boolean uptrend = strongUptrend(sma9, sma21, macd);
        boolean rsiLoss = rsiCrossedBelow(candles, 14, 70);
        boolean divergence = bearishDivergence(candles, 14, 20);
        double lastPxAnalyze = candles.isEmpty() ? 0 : candles.get(candles.size() - 1).close();
        boolean priceAboveSma9A = sma9 != null && lastPxAnalyze >= sma9;
        boolean priceAboveBothA = sma9 != null && sma21 != null
                && lastPxAnalyze >= sma9 && lastPxAnalyze >= sma21;

        List<String> signals = new ArrayList<>();
        if (change != null && change <= CRASH_CHANGE_PCT) {
            signals.add("24s " + TrFmt.pct(change) + " — olağanüstü düşüş / çöküş riski (düşen bıçak; alım fırsatı değil)");
        }
        if (rsi != null && rsi < 30) {
            if (change != null && change <= CRASH_CHANGE_PCT) {
                signals.add("RSI aşırı satım ama çöküş ortamında — panik satışı; dönüş teyidi yoksa alım değil");
            } else {
                signals.add("RSI aşırı satım (30 altında)");
            }
        }
        if (rsi != null && rsi > 70) {
            if (uptrend) {
                signals.add("RSI aşırı alım (70 üstü) — güçlü trendde erken satış tuzağı olabilir; izle");
            } else {
                signals.add("RSI aşırı alım (70 üstü) — düzeltme riski artıyor");
            }
        }
        Double prevFastA = previousSma(candles, 9);
        Double prevSlowA = previousSma(candles, 21);
        boolean bullCrossEvent = bullishCrossover(prevFastA, prevSlowA, sma9, sma21);
        boolean bearCrossEvent = bearishCrossover(prevFastA, prevSlowA, sma9, sma21);

        if (rsiLoss) signals.add("RSI 70’i yukarıdan aşağı kesti (ivme kaybı onayı)");
        if (divergence) signals.add("Negatif uyumsuzluk: fiyat yüksek, RSI zayıf");
        if (bullCrossEvent) {
            signals.add("SMA9, SMA21’i aşağıdan yukarı kesti — kısa vadeli boğa kesişimi (olay; 50/200 golden cross değil)");
        } else if (smaDeadZone(sma9, sma21)) {
            signals.add("SMA9 ≈ SMA21 — ölü bölge / yatay (fark yüzde "
                    + TrFmt.n(SMA_STATE_MIN_SEP * 100, 2) + " altında; yön etiketi yok)");
        } else if (smaBullishState(sma9, sma21)) {
            if (priceAboveSma9A) {
                signals.add("SMA9, SMA21 üzerinde (en az %0,3) ve fiyat SMA9 üzerinde — kısa vadeli yükseliş konumu");
            } else {
                signals.add("SMA9, SMA21 üzerinde ama fiyat SMA9 altında — ortalamalar gecikmeli; geç yükseliş etiketi riski");
            }
        }
        if (bearCrossEvent) {
            signals.add("SMA9, SMA21’i yukarıdan aşağı kesti — kısa vadeli ayı kesişimi (olay; 50/200 death cross değil)");
        } else if (!smaDeadZone(sma9, sma21) && smaBearishState(sma9, sma21)) {
            signals.add("SMA9, SMA21 altında (kısa vadeli ortalama altta — konum; death cross / yeni kesişim değil)");
        }
        MacdSnapshot macdLive = macdLiveEarly != null ? macdLiveEarly : macdSnapshot(candles, 0);
        boolean weakAnalyze = !priceAboveSma9A && change != null && change <= -3
                && (smaBearishState(sma9, sma21) || !smaBullishState(sma9, sma21));
        boolean recoveryTestA = priceAboveBothA && smaBearishState(sma9, sma21)
                && change != null && change > 0;
        double macdEpsA = nearZeroMacdThreshold(candles);
        if (macdLive != null) {
            if (Math.abs(macdLive.line()) < macdEpsA) {
                signals.add("MACD sıfıra yakın (" + TrFmt.n(macdLive.line(), 4) + ", sinyal "
                        + TrFmt.n(macdLive.signal(), 4) + ") — yatay/kararsız momentum");
            } else if (macdLive.line() < 0 && macdLive.line() < macdLive.signal()) {
                signals.add("MACD " + TrFmt.n(macdLive.line(), 4) + " sıfırın altında ve sinyal ("
                        + TrFmt.n(macdLive.signal(), 4) + ") altında — satış teyidine aday");
            } else if (macdLive.line() < 0) {
                if (weakAnalyze) {
                    signals.add("MACD negatif (" + TrFmt.n(macdLive.line(), 4) + ") ve henüz sinyal ("
                            + TrFmt.n(macdLive.signal(), 4) + ") üzerinde — yapı zayıfken toparlanma teyidi sayılmaz");
                } else {
                    signals.add("MACD çizgisi negatif (" + TrFmt.n(macdLive.line(), 4) + ") ama sinyal ("
                            + TrFmt.n(macdLive.signal(), 4) + ") üzerinde — tek başına satış teyidi değil");
                }
            } else if (macdLive.line() > macdLive.signal()) {
                signals.add("MACD pozitif (" + TrFmt.n(macdLive.line(), 4) + ") ve sinyal ("
                        + TrFmt.n(macdLive.signal(), 4) + ") üzerinde — momentum teyidi");
            } else {
                signals.add("MACD pozitif (" + TrFmt.n(macdLive.line(), 4) + ") ama sinyal ("
                        + TrFmt.n(macdLive.signal(), 4) + ") altında — zayıf momentum");
            }
        } else if (macd != null && macd > 0) signals.add("MACD pozitif");
        else if (macd != null && macd < 0) signals.add("MACD negatif");
        if (volumeSpike) signals.add("Hacim artışı (kapanmış mumda en az 1,3×20-ort)");
        if (change != null && change <= -8) signals.add("24s sert düşüş (" + TrFmt.pct(change) + ")");
        if (change != null && change >= 8) signals.add("24s sert yükseliş (" + TrFmt.pct(change) + ")");
        if (recoveryTestA) {
            signals.add(0, "TEPKİ / ORTALAMA TEST: fiyat SMA9 ve SMA21 üzerinde; SMA9 henüz SMA21’i yukarı kesmedi");
        } else if (weakAnalyze) {
            signals.add(0, "İVME KAYBI / ZAYIF GÖRÜNÜM: fiyat ortalamaların altında, 24s " + TrFmt.pct(change));
        }

        BullScore bullScoreA = computeBullScore(rsi, sma9, sma21, lastPxAnalyze, macdLive, volumeSpike);
        boolean crashA = change != null && change <= CRASH_CHANGE_PCT;
        boolean confirmedSellA = (rsiLoss || divergence)
                && bearCrossEvent
                && macdLive != null
                && macdLive.line() < 0
                && macdLive.line() < macdLive.signal()
                && !recoveryTestA;

        var card = AnalysisCardBuilder.build(new AnalysisCardBuilder.CardInput(
                pair.getSymbol(),
                pair.getBaseAsset(),
                pair.getQuoteAsset(),
                interval,
                lastPxAnalyze,
                change,
                rsi,
                sma9,
                sma21,
                macd,
                macdLive != null ? macdLive.signal() : null,
                bullScoreA.score(),
                bullScoreA.volumeOk(),
                confirmedSellA,
                crashA,
                false,
                false,
                false,
                null,
                changePercentOverHours(candles, interval, 48),
                youngListing
        ));

        String trend = card.displayLabel();
        String summary = card.summary();
        List<String> cardSignals = new ArrayList<>(card.attention());
        // Keep a few concrete TA chips that aren't already covered by the card attention
        for (String s : signals) {
            if (cardSignals.size() >= 6) break;
            if (s.contains("boğa kesişimi") || s.contains("ayı kesişimi") || s.contains("uyumsuzluk")
                    || s.contains("Hacim artışı") || s.contains("çöküş")) {
                if (cardSignals.stream().noneMatch(c -> c.contains(s.substring(0, Math.min(24, s.length()))))) {
                    cardSignals.add(s);
                }
            }
        }

        return new TechnicalAnalysisDto(
                pair.getSymbol(),
                pair.getMarketSymbol(),
                interval,
                pair.getLastPrice(),
                change,
                rsi,
                sma9,
                sma21,
                ema12,
                ema26,
                macd,
                avgVol,
                lastVol,
                volumeSpike,
                trend,
                summary,
                cardSignals,
                lastN(chartCandles, 60),
                card.scoreLabel(),
                card.confirmThreshold(),
                card.cancelThreshold()
        );
    }

    public Optional<AutoScanOpportunityDto> detectOpportunity(TradingPair pair, List<CandleDto> rawCandles, String interval) {
        return detectOpportunity(pair, rawCandles, interval, false);
    }

    public Optional<AutoScanOpportunityDto> detectOpportunity(
            TradingPair pair, List<CandleDto> rawCandles, String interval, boolean youngListing
    ) {
        List<CandleDto> candles = closedCandles(rawCandles, interval);
        if (candles == null || candles.size() < 35) return Optional.empty();

        Double rsi = rsi(candles, 14);
        Double sma9 = sma(candles, 9);
        Double sma21 = sma(candles, 21);
        Double prevFast = previousSma(candles, 9);
        Double prevSlow = previousSma(candles, 21);
        Double ema12 = ema(candles, 12);
        Double ema26 = ema(candles, 26);
        MacdSnapshot macdForBull = macdSnapshot(candles, 0);
        Double macd = macdForBull != null ? macdForBull.line()
                : ((ema12 != null && ema26 != null) ? ema12 - ema26 : null);
        double avgVol = avgVolume(candles, 20);
        double lastVol = candles.get(candles.size() - 1).volume();
        boolean volumeSpike = volumeSpikeConfirmed(candles);
        Double change = pair.getPriceChangePercent();

        boolean bullishCross = bullishCrossover(prevFast, prevSlow, sma9, sma21);
        boolean bearishCross = bearishCrossover(prevFast, prevSlow, sma9, sma21);
        boolean uptrend = strongUptrend(sma9, sma21, macd);
        boolean rsiLoss = rsiCrossedBelow(candles, 14, 70);
        boolean divergence = bearishDivergence(candles, 14, 20);

        List<String> buyReasons = new ArrayList<>();
        List<String> sellReasons = new ArrayList<>();
        List<String> watchReasons = new ArrayList<>();

        boolean goldLinked = AssetHints.isGoldLinked(pair.getBaseAsset());
        boolean tryQuote = AssetHints.isTryQuote(pair.getQuoteAsset());
        boolean crash = isCrashMove(change);
        boolean rsiRecovery = rsiCrossedAbove(candles, 14, 30);
        double lastPx = candles.get(candles.size() - 1).close();
        boolean priceAboveSma9 = sma9 != null && lastPx >= sma9;
        boolean priceAboveBoth = sma9 != null && sma21 != null && lastPx >= sma9 && lastPx >= sma21;

        boolean priceBelowBoth = sma9 != null && sma21 != null && lastPx < sma9 && lastPx < sma21;
        boolean freefallStructure = priceBelowBoth && smaBearishState(sma9, sma21);
        boolean extremeRsi = rsi != null && rsi < EXTREME_RSI;
        BullScore bullScore = computeBullScore(rsi, sma9, sma21, lastPx, macdForBull, volumeSpike);

        // Crash / freefall guard: NEVER BUY — DÜŞÜŞ / YÜKSEK RİSK
        if (crash || (freefallStructure && change != null && change <= -15) || (extremeRsi && change != null && change <= -15)) {
            watchReasons.add("DÜŞÜŞ / YÜKSEK RİSK: 24s " + TrFmt.pct(change == null ? 0 : change)
                    + ". RSI düşük diye ALIM FIRSATI değildir (düşen bıçak)");
            if (extremeRsi) {
                watchReasons.add("RSI=" + TrFmt.n(rsi, 1)
                        + " olağan dışı düşük — veri/likidite/bölünme kontrolü önerilir; alım sinyali üretilmez");
            } else if (rsi != null && rsi < 30) {
                watchReasons.add("RSI=" + TrFmt.n(rsi, 1)
                        + " aşırı satımda ama panik/çöküşte günlerce düşük kalabilir; dönüş teyidi yok");
            }
            if (sma9 != null && sma21 != null) {
                watchReasons.add("Fiyat (" + TrFmt.price(lastPx) + ") SMA9 (" + TrFmt.price(sma9)
                        + ") ve SMA21 (" + TrFmt.price(sma21) + ") altında — ayı yapısı, taban teyidi yok");
            }
            if (macd != null && macd < 0) {
                watchReasons.add("MACD=" + TrFmt.n(macd, 4) + " negatif — düşüş momentumu devam ediyor olabilir");
            }
            buyReasons.clear(); // hard rail
        } else {
            // Stage 1: RSI<30 → AŞIRI SATIM (not BUY)
            if (rsi != null && rsi < 30) {
                watchReasons.add("AŞIRI SATIM UYARISI: RSI=" + TrFmt.n(rsi, 1)
                        + " — alım fırsatı değil; RSI 30↑ ve fiyat/MACD teyidi bekle");
            }

            // Stage 2–3: recovery cross → TOPARLANMA; BUY only with price+MACD (+ ideally volume)
            if (rsiRecovery && rsi != null && rsi < 55) {
                if (priceAboveSma9 && macd != null && macd > 0 && volumeSpike) {
                    buyReasons.add("RSI 30↑ (şimdi " + TrFmt.n(rsi, 1)
                            + ") + fiyat SMA9 üzerinde + MACD pozitif + hacim artışı — alım teyidi");
                } else if (priceAboveSma9 && macd != null && macd > 0) {
                    watchReasons.add("TOPARLANMA ADAYI: RSI 30↑ (" + TrFmt.n(rsi, 1)
                            + ") + fiyat/MACD olumlu — hacim teyidi yok, ALIM İZLEME");
                } else {
                    watchReasons.add("TOPARLANMA ADAYI: RSI 30↑ (" + TrFmt.n(rsi, 1)
                            + ") — fiyat SMA9 üzerinde / MACD teyidi henüz eksik");
                }
            }

            // Bullish cross: with volume → BUY; without → ALIM İZLEME
            if (bullishCross && macd != null && macd > 0 && priceAboveSma9) {
                if (volumeSpike) {
                    buyReasons.add("SMA9 (" + TrFmt.price(sma9) + ") SMA21 (" + TrFmt.price(sma21)
                            + ") boğa kesişimi OLAYI + MACD pozitif + fiyat SMA9 üzerinde + hacim — alım teyidi");
                } else {
                    watchReasons.add("ALIM İZLEME: kısa vadeli boğa kesişimi OLAYI (SMA9 "
                            + TrFmt.price(sma9) + " SMA21 " + TrFmt.price(sma21)
                            + " üzerinde) + MACD pozitif — hacim spike yok, güçlü alım değil");
                }
            } else if (bullishCross) {
                watchReasons.add("SMA9/SMA21 boğa kesişimi var ama fiyat/MACD teyidi eksik — sahte kesişim riski (gap en az %"
                        + TrFmt.n(SMA_CROSS_MIN_SEP * 100, 2) + ")");
            }

            // Weighted bull confluence: 3 → ALIM İZLEME | 4 → GÜÇLÜ ALIM TEYİDİ
            if (buyReasons.isEmpty() && !bullishCross && !rsiRecovery) {
                if (bullScore.score() >= 4) {
                    buyReasons.add(String.format(
                            "GÜÇLÜ ALIM TEYİDİ (bull skor=4/4): RSI %s · SMA+fiyat %s · MACD>sinyal %s · hacim %s",
                            bullScore.rsiOk() ? "✓" : "✗",
                            bullScore.smaOk() ? "✓" : "✗",
                            bullScore.macdOk() ? "✓" : "✗",
                            bullScore.volumeOk() ? "✓" : "✗"));
                } else if (bullScore.score() >= 3) {
                    watchReasons.add(String.format(
                            "ALIM İZLEME (bull skor=%d/4): kısa vadeli yükseliş — ALIM FIRSATI değil. RSI %s · SMA+fiyat %s · MACD>sinyal %s · hacim %s",
                            bullScore.score(),
                            bullScore.rsiOk() ? "✓" : "✗",
                            bullScore.smaOk() ? "✓" : "✗",
                            bullScore.macdOk() ? "✓" : "✗",
                            bullScore.volumeOk() ? "✓" : "✗"));
                } else if (smaDeadZone(sma9, sma21) && rsi != null && rsi > 50) {
                    watchReasons.add("SMA ölü bölge (fark yüzde " + TrFmt.n(SMA_STATE_MIN_SEP * 100, 2)
                            + " altında) — yükseliş etiketi yok; yatay/nötr");
                } else if (sma9 != null && sma21 != null && sma9 > sma21 && !priceAboveSma9
                        && rsi != null && rsi > 50 && rsi < 70) {
                    watchReasons.add("SMA9 SMA21 üzerinde ama fiyat (" + TrFmt.price(lastPx)
                            + ") SMA9 (" + TrFmt.price(sma9) + ") altında — geç kalmış yükseliş etiketi riski; ALIM yok");
                }
            }
        }

        double lastClose = lastPx;
        boolean priceBelowSma9 = sma9 != null && lastClose < sma9;
        MacdSnapshot macdSnap = macdForBull != null ? macdForBull : macdSnapshot(candles, 0);
        double macdEps = nearZeroMacdThreshold(candles);
        boolean macdNearZero = macdSnap != null && Math.abs(macdSnap.line()) < macdEps;
        boolean macdBelowZero = macdSnap != null && macdSnap.line() < -macdEps;
        boolean macdBearish = macdBearishConfirmed(candles); // clearly <0 AND below signal
        // SMA9 under SMA21 alone is not a structure break if price reclaimed both averages
        boolean structureBroken = priceBelowSma9 || bearishCross
                || (smaBearishState(sma9, sma21) && !priceAboveBoth);

        boolean weakAppearance = priceBelowSma9
                && change != null && change <= -3
                && (smaBearishState(sma9, sma21) || !smaBullishState(sma9, sma21));

        boolean recoveryAboveAverages = priceAboveBoth && smaBearishState(sma9, sma21)
                && change != null && change > 0;

        // Independent bearish scores (never sell on a single pillar)
        int bearScore = 0;
        if (rsiLoss) bearScore++;
        if (macdBearish) bearScore++;
        else if (macdSnap != null && macdNearZero) {
            watchReasons.add("MACD sıfıra yakın (" + TrFmt.n(macdSnap.line(), 4)
                    + ", sinyal " + TrFmt.n(macdSnap.signal(), 4) + ") — yatay/kararsız; satış teyidi değil");
        } else if (macdSnap != null && macdBelowZero && macdSnap.line() > macdSnap.signal()) {
            if (weakAppearance || (structureBroken && !recoveryAboveAverages)) {
                watchReasons.add(String.format(
                        "MACD negatif (%s) ve henüz sinyal (%s) üzerinde — yapı zayıfken toparlanma teyidi sayılmaz",
                        TrFmt.n(macdSnap.line(), 4), TrFmt.n(macdSnap.signal(), 4)));
            } else {
                watchReasons.add(String.format(
                        "MACD çizgisi negatif (%s) ama sinyal çizgisinin (%s) üzerinde — tek başına satış teyidi değil",
                        TrFmt.n(macdSnap.line(), 4), TrFmt.n(macdSnap.signal(), 4)));
            }
        }
        if (bearishCross) bearScore++;
        if (priceBelowSma9) bearScore++;
        if (divergence) bearScore++;

        if (rsiLoss) {
            Double prevRsi = previousRsi(candles, 14);
            watchReasons.add(String.format(
                    "SATIM UYARISI: RSI 70’i yukarıdan aşağı kesti (önceki≈%s → şimdi %s) — ilk olumsuz momentum sinyali",
                    TrFmt.n(prevRsi, 1), TrFmt.n(rsi, 1)));
        }
        if (macdBearish && macdSnap != null) {
            watchReasons.add(String.format(
                    "MACD teyidi: çizgi %s sıfırın altında ve sinyal (%s) altında",
                    TrFmt.n(macdSnap.line(), 4), TrFmt.n(macdSnap.signal(), 4)));
        }
        if (bearishCross) {
            watchReasons.add(String.format(
                    "SMA9 (%s) SMA21 (%s)’i yukarıdan aşağı kesti — kısa vadeli ayı kesişimi OLAYI (50/200 death cross değil)",
                    TrFmt.price(sma9), TrFmt.price(sma21)));
        } else if (recoveryAboveAverages) {
            watchReasons.add(String.format(
                    "Fiyat (%s) SMA9 (%s) ve SMA21 (%s) üzerine çıktı; SMA9 henüz SMA21’i yukarı kesmedi — tepki / ortalama test",
                    TrFmt.price(lastClose), TrFmt.price(sma9), TrFmt.price(sma21)));
        } else if (smaBearishState(sma9, sma21)) {
            watchReasons.add(String.format(
                    "SMA9 (%s) SMA21 (%s) altında — konum (yeni kesişim değil); kısa vadeli ortalama altta",
                    TrFmt.price(sma9), TrFmt.price(sma21)));
        } else if (smaBullishState(sma9, sma21)) {
            if (rsiLoss || macdBelowZero) {
                watchReasons.add(String.format(
                        "SMA9 (%s) SMA21 (%s) üzerinde ve fiyat ortalamaya yakın/üstte — kısa vadeli trend hâlâ pozitif; tek başına RSI/MACD ile güçlü satım yok",
                        TrFmt.price(sma9), TrFmt.price(sma21)));
            }
        }
        if (priceBelowSma9) {
            watchReasons.add(String.format(
                    "Fiyat (%s) SMA9 (%s) altında — negatif fiyat teyidi",
                    TrFmt.price(lastClose), TrFmt.price(sma9)));
        }
        if (divergence) {
            watchReasons.add(goldLinked
                    ? "Negatif uyumsuzluk: ons/kur ivmesi zayıflıyor olabilir"
                    : "Negatif uyumsuzluk: fiyat yüksek, RSI zayıf");
        }

        // Tiering: 1 → SATIM UYARISI (WATCH); 2+ with structure break → SATIM/RİSK; 3+ → GÜÇLÜ SATIM
        String side;
        List<String> reasons;
        String strengthLabel;
        boolean confirmedSell = false;

        // Absolute rail: never leave this method with BUY under crash/freefall
        if (!buyReasons.isEmpty() && (crash || freefallStructure || (extremeRsi && change != null && change <= -15))) {
            buyReasons.clear();
            if (watchReasons.isEmpty()) {
                watchReasons.add("DÜŞÜŞ / YÜKSEK RİSK — alım fırsatı iptal edildi (yapı kırık / çöküş filtresi)");
            }
        }

        if ((crash || freefallStructure || (extremeRsi && change != null && change <= -15)) && buyReasons.isEmpty()) {
            side = "WATCH";
            reasons = watchReasons;
            strengthLabel = "düşüş / yüksek risk";
        } else if (bearScore >= 3 && structureBroken && !recoveryAboveAverages && buyReasons.isEmpty()) {
            side = "SELL";
            reasons = new ArrayList<>(watchReasons);
            reasons.add(0, "GÜÇLÜ SATIM: trend + momentum + fiyat birlikte aşağıyı destekliyor (skor=" + bearScore + ")");
            strengthLabel = "güçlü satım";
            confirmedSell = true;
        } else if (bearScore >= 2 && structureBroken && !recoveryAboveAverages && buyReasons.isEmpty()) {
            side = "SELL";
            reasons = new ArrayList<>(watchReasons);
            reasons.add(0, "SATIM / RİSK: birden fazla bağımsız olumsuz teyit (skor=" + bearScore + ", yapı kırılımı var)");
            strengthLabel = "satım / risk";
            confirmedSell = true;
        } else if ((bearScore >= 1 || recoveryAboveAverages) && buyReasons.isEmpty()) {
            side = "WATCH";
            reasons = watchReasons;
            boolean strongRally = change != null && change >= 10 && priceAboveSma9 && uptrend;
            boolean buyWatch = watchReasons.stream().anyMatch(s -> s.contains("ALIM İZLEME") || s.contains("TOPARLANMA"));
            if (strongRally) {
                strengthLabel = "kâr realizasyonu / dinlenme";
                reasons.add(0, "KÂR REALİZASYONU / DİNLENME: 24s " + TrFmt.pct(change)
                        + " ralli sonrası soğuma; SMA hâlâ olumlu — sat ve çık değil");
            } else if (recoveryAboveAverages) {
                strengthLabel = "tepki / ortalama test";
                reasons.add(0, "TEPKİ / ORTALAMA TEST: 24s " + TrFmt.pct(change)
                        + " ve fiyat ortalamaların üstünde — İVME KAYBI değil; SMA9×SMA21 kesişimi izlenir");
            } else if (buyWatch) {
                strengthLabel = "alım izleme";
            } else if (weakAppearance) {
                strengthLabel = "ivme kaybı / zayıf görünüm";
                reasons.add(0, "İVME KAYBI / ZAYIF GÖRÜNÜM: 24s " + TrFmt.pct(change)
                        + " ve fiyat ortalamaların altında — MACD sinyal üstünde olsa da yapı zayıf");
            } else {
                strengthLabel = "satım uyarısı";
            }
        } else if (!buyReasons.isEmpty() && (sellReasons.isEmpty() || buyReasons.size() > sellReasons.size())) {
            side = "BUY";
            reasons = buyReasons;
            strengthLabel = buyReasons.stream().anyMatch(s -> s.contains("GÜÇLÜ ALIM TEYİDİ"))
                    ? "güçlü alım teyidi" : "alım fırsatı";
        } else if (!watchReasons.isEmpty() && buyReasons.isEmpty()) {
            side = "WATCH";
            reasons = watchReasons;
            if (recoveryAboveAverages) {
                strengthLabel = "tepki / ortalama test";
                reasons.add(0, "TEPKİ / ORTALAMA TEST: fiyat SMA9 ve SMA21 üzerinde, 24s "
                        + TrFmt.pct(change) + " — SMA kesişimi tamamlanmadan ALIM FIRSATI değil");
            } else if (watchReasons.stream().anyMatch(s -> s.contains("ALIM İZLEME") || s.contains("TOPARLANMA"))) {
                strengthLabel = "alım izleme";
            } else if (weakAppearance) {
                strengthLabel = "ivme kaybı / zayıf görünüm";
                reasons.add(0, "İVME KAYBI / ZAYIF GÖRÜNÜM: 24s " + TrFmt.pct(change)
                        + " ve fiyat ortalamaların altında");
            } else {
                strengthLabel = "izle";
            }
        } else if (!sellReasons.isEmpty()) {
            side = "SELL";
            reasons = sellReasons;
            strengthLabel = "satım / risk";
            confirmedSell = sellReasons.size() >= 2;
        } else {
            return Optional.empty();
        }

        reasons = new ArrayList<>(reasons);
        Double macdSignalVal = macdSnap != null ? macdSnap.signal() : null;

        var card = AnalysisCardBuilder.build(new AnalysisCardBuilder.CardInput(
                pair.getSymbol(),
                pair.getBaseAsset(),
                pair.getQuoteAsset(),
                interval,
                lastClose,
                change,
                rsi,
                sma9,
                sma21,
                macd,
                macdSignalVal,
                bullScore.score(),
                bullScore.volumeOk(),
                confirmedSell,
                crash || freefallStructure,
                false,
                false,
                false,
                null,
                changePercentOverHours(candles, interval, 48),
                youngListing
        ));

        // Prefer card matrix; keep hard rails from TA when they are stricter
        String outSide = card.side();
        String outLabel = card.displayLabel();
        if (crash || freefallStructure) {
            outSide = "WATCH";
            outLabel = "DÜŞÜŞ / YÜKSEK RİSK";
        } else if (confirmedSell && !(recoveryAboveAverages)) {
            outSide = "SELL";
            outLabel = card.displayLabel().contains("SATIM") ? card.displayLabel() : "SATIM / RİSK";
        } else if ("BUY".equals(side) && bullScore.score() >= 4 && bullScore.volumeOk()) {
            outSide = card.side();
            outLabel = card.displayLabel();
        }

        String reason = String.join(". ", card.attention());
        if (reason.isBlank()) reason = String.join(". ", reasons);
        if (!reason.endsWith(".")) reason = reason + ".";

        return Optional.of(new AutoScanOpportunityDto(
                pair.getSymbol(),
                pair.getMarketSymbol(),
                pair.getBaseAsset(),
                pair.getQuoteAsset(),
                outSide,
                reason,
                card.summary(),
                pair.getLastPrice(),
                change,
                rsi,
                sma9,
                sma21,
                macd,
                outLabel,
                new ArrayList<>(card.attention()),
                interval,
                card.scoreLabel(),
                card.confirmThreshold(),
                card.cancelThreshold(),
                card.suggestBuyPct(),
                card.suggestSellPct(),
                card.allocationHint()
        ));
    }
}
