package com.cryptoanalysis.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.web.client.RestClient;
import org.springframework.web.util.UriComponentsBuilder;

import com.cryptoanalysis.util.TrFmt;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

@Service
public class TurkishSummaryService {

    private static final Logger log = LoggerFactory.getLogger(TurkishSummaryService.class);
    private static final Pattern DATE = Pattern.compile("(\\d{4}-\\d{2}-\\d{2})");

    private final RestClient restClient;
    private final ObjectMapper objectMapper;

    public TurkishSummaryService(RestClient.Builder builder, ObjectMapper objectMapper) {
        this.restClient = builder.build();
        this.objectMapper = objectMapper;
    }

    public String summarizeNews(String title, String body, boolean delistRelated) {
        String source = ((title == null ? "" : title) + ". " + (body == null ? "" : body)).trim();
        if (source.isBlank()) return "Özet üretilemedi.";

        List<String> parts = new ArrayList<>();
        String lower = source.toLowerCase(Locale.ROOT);

        if (delistRelated || containsAny(lower, "delist", "delisting", "removal of", "will remove", "suspend trading")) {
            parts.add("Bu haber bir delist / işlemden kaldırma duyurusu içeriyor.");
        } else if (containsAny(lower, "listing", "will list", "lists ")) {
            parts.add("Bu haber yeni bir listeleme (listing) duyurusu içeriyor.");
        } else if (containsAny(lower, "etf", "approval", "approved")) {
            parts.add("Bu haber ETF / onay süreciyle ilgili görünüyor.");
        } else if (containsAny(lower, "hack", "exploit", "breach", "stolen")) {
            parts.add("Bu haber güvenlik ihlali / hack riski taşıyor olabilir.");
        } else if (containsAny(lower, "partnership", "integrat", "collaborat")) {
            parts.add("Bu haber ortaklık veya entegrasyon gelişmesi içeriyor.");
        } else if (containsAny(lower, "upgrade", "mainnet", "hard fork")) {
            parts.add("Bu haber teknik yükseltme / ağ güncellemesi içeriyor.");
        }

        Matcher m = DATE.matcher(source);
        if (m.find()) {
            parts.add("İlgili tarih: " + m.group(1) + ".");
        }

        String translated = translateSnippet(shorten(title == null ? source : title, 180));
        if (translated != null && !translated.isBlank()) {
            parts.add("Türkçe özet: " + translated);
        } else {
            parts.add("Başlık özeti: " + heuristicTrTitle(title == null ? source : title));
        }

        return String.join(" ", parts);
    }

    public String summarizeSignal(
            String side,
            String signalType,
            String symbol,
            String reason,
            String relatedNewsTitle,
            Double rsi,
            Double changePercent
    ) {
        List<String> parts = new ArrayList<>();
        boolean newsWatch = signalType != null && signalType.startsWith("NEWS_") && !"NEWS_DELIST".equals(signalType);

        if ("BUY".equalsIgnoreCase(side)) {
            parts.add(symbol + " için alım yönlü bir bildirim oluştu.");
        } else if (newsWatch || "NEWS_WATCH".equals(signalType) || "NEWS_BULLISH_WATCH".equals(signalType)
                || "NEWS_BULLISH".equals(signalType)) {
            parts.add(symbol + " için HABER / İZLEME uyarısı (doğrudan ALIM FIRSATI değil).");
        } else if ("WATCH".equalsIgnoreCase(side)) {
            parts.add(symbol + " için izle / temkin uyarısı oluştu (sat emri değil).");
        } else {
            parts.add(symbol + " için satım / risk yönlü bir bildirim oluştu.");
        }

        if (signalType != null) {
            parts.add(switch (signalType) {
                case "OVERSOLD_REVERSAL" -> "Aşırı satımdan dönüş teyidi (RSI 30↑ veya fiyat/MACD iyileşmesi) ile tepki alımı ihtimali değerlendiriliyor.";
                case "CRASH_RISK" -> "Düşüş / yüksek risk. RSI düşük diye alım fırsatı değildir; düşen bıçak tuzağına dikkat.";
                case "OVERSOLD_WATCH" -> "Aşırı satım uyarısı — alım değil. RSI 30↑ ve fiyat/MACD teyidi beklenmeli.";
                case "OVERBOUGHT_WARNING" -> "RSI aşırı alım + zayıf trend / ek teyit; kâr alma veya risk azaltma ihtimali var. Güçlü boğa trendinde erken satış tuzağına dikkat.";
                case "RSI_MOMENTUM_LOSS" -> "RSI 70’i aşağı kesti ve ek teyit (MACD negatif veya fiyat SMA9 altı) var — satım zamanlaması güçlendi.";
                case "RSI_MOMENTUM_WATCH" -> "RSI 70’i aşağı kesti — ivme kaybı / kârı koru uyarısı; SMA/MACD hâlâ olumluysa tek başına sat emri değildir.";
                case "PROFIT_TAKE_WATCH" -> "Güçlü ralli sonrası RSI soğuması — kâr realizasyonu / dinlenme uyarısı; trend bitmedi, ek teyit olmadan satım sinyali değildir.";
                case "BEARISH_DIVERGENCE" -> "Negatif uyumsuzluk uyarısı: yükseliş ivmesi zayıflıyor olabilir; tek başına sat emri değildir.";
                case "MOMENTUM_WATCH" -> "Trend hâlâ ayakta görünebilir; ivme yavaşlaması için temkin / kısmi kâr uyarısı.";
                case "BULLISH_CROSSOVER", "GOLDEN_CROSS" ->
                        "SMA9, SMA21 üstüne çıktı — kısa vadeli boğa kesişimi (50/200 golden cross değil).";
                case "BEARISH_CROSSOVER", "DEATH_CROSS" ->
                        "SMA9, SMA21’i yukarıdan aşağı kesti (kesişim olayı). 50/200 death cross değil; konum ≠ kesişim.";
                case "BEARISH_CROSS_WATCH" ->
                        "Kısa vadeli ayı kesişimi olayı var ama RSI/MACD teyidi zayıf — güçlü satım değil, izle.";
                case "SELL_WARNING" ->
                        "Satım uyarısı: ilk olumsuz teknik sinyal(ler); SMA yapısı hâlâ destekliyorsa güçlü satım değildir.";
                case "STRONG_SELL" ->
                        "Güçlü satım: trend, momentum ve fiyat birlikte aşağıyı destekliyor.";
                case "BUY_WATCH" ->
                        "Alım izleme: kısa vadeli yükseliş eğilimi var; hacim/ek teyit olmadan ALIM FIRSATI değildir.";
                case "NEWS_DELIST" -> "Delist / kaldırma haberi nedeniyle satış riski öne çıkıyor.";
                case "NEWS_WATCH", "NEWS_BULLISH_WATCH", "NEWS_BULLISH" ->
                        "Haber bağlamı izlenmeli; çift yönlü veya teyitsiz haberlerde ALIM FIRSATI üretilmez. "
                                + baseAssetHint(symbol) + "/USDT ve USD/TRY teyidi önerilir.";
                default -> "Sinyal tipi: " + signalType + ".";
            });
        }

        // Commentary metrics once; avoid re-pasting the English headline (shown in related-news UI)
        if (changePercent != null && changePercent <= 0 && newsWatch) {
            parts.add("24s değişim negatif veya yatay; haber sonrası net alım tepkisi henüz yok.");
        } else if (changePercent != null && changePercent > 0 && newsWatch) {
            parts.add("24s pozitif olsa da haber tek başına alım teyidi değildir.");
        }
        if (rsi != null) {
            if (rsi < 30) parts.add("RSI aşırı satım bölgesinde.");
            else if (rsi > 70) parts.add("RSI aşırı alım bölgesinde.");
        }
        // Reason'ı kısaltıp yapıştırmıyoruz — yarım kelime ("kırılı…") ve okunaksız özet üretirdi.
        // Kart motoru (AnalysisCardBuilder) tam özet yazar; burası yalnızca yedek yol.

        parts.add("Bu özet yatırım tavsiyesi değildir.");
        return String.join(" ", parts);
    }

    public String summarizeTechnicalAnalysis(
            String symbol,
            Double rsi,
            Double smaFast,
            Double smaSlow,
            Double changePercent,
            boolean volumeSpike,
            String trend
    ) {
        return summarizeTechnicalAnalysis(symbol, rsi, smaFast, smaSlow, changePercent, volumeSpike, trend, null);
    }

    public String summarizeTechnicalAnalysis(
            String symbol,
            Double rsi,
            Double smaFast,
            Double smaSlow,
            Double changePercent,
            boolean volumeSpike,
            String trend,
            String interval
    ) {
        String tf = intervalPhraseTr(interval);
        String head = symbol + (tf.isEmpty() ? "" : " (" + tf + ")");
        StringBuilder sb = new StringBuilder();
        sb.append(head).append(" teknik görünümü: ");

        if (trend != null && !trend.isBlank()) {
            sb.append(Character.toUpperCase(trend.charAt(0))).append(trend.substring(1));
            if (!trend.endsWith(".")) sb.append('.');
        } else {
            if (rsi != null && rsi < 30) sb.append("Aşırı satım bölgesinde; dönüş teyidi aranır.");
            else if (rsi != null && rsi > 70) sb.append("Aşırı alım bölgesinde; tek başına satış değildir.");
            else if (smaFast != null && smaSlow != null) {
                sb.append(smaFast > smaSlow
                        ? "Kısa vadeli ortalamalar yukarı konumda."
                        : "Kısa vadeli ortalamalar aşağı konumda.");
            } else {
                sb.append("Göstergeler sınırlı.");
            }
        }
        if (volumeSpike) sb.append(" Hacimde artış görülüyor.");
        if (AssetHints.isGoldLinked(symbolContainsBase(symbol))) {
            sb.append(' ').append(AssetHints.goldContextTr(symbol));
        }
        sb.append(" Yatırım tavsiyesi değildir.");
        return sb.toString().replaceAll("\\s+", " ").trim();
    }

    /**
     * Coherent opportunity text — avoids mixing bullish boilerplate with a hard SELL headline.
     */
    public String summarizeOpportunity(
            String symbol,
            String side,
            String reason,
            Double rsi,
            Double smaFast,
            Double smaSlow,
            Double changePercent,
            boolean goldLinked
    ) {
        return summarizeOpportunity(symbol, side, reason, rsi, smaFast, smaSlow, changePercent, goldLinked, false, null);
    }

    public String summarizeOpportunity(
            String symbol,
            String side,
            String reason,
            Double rsi,
            Double smaFast,
            Double smaSlow,
            Double changePercent,
            boolean goldLinked,
            boolean confirmedSell
    ) {
        return summarizeOpportunity(symbol, side, reason, rsi, smaFast, smaSlow, changePercent, goldLinked, confirmedSell, null);
    }

    /**
     * Fluent one-paragraph summary — does not paste the raw reason/signals again.
     */
    public String summarizeOpportunity(
            String symbol,
            String side,
            String reason,
            Double rsi,
            Double smaFast,
            Double smaSlow,
            Double changePercent,
            boolean goldLinked,
            boolean confirmedSell,
            String interval
    ) {
        return buildNarrative(
                symbol, side, null, reason, null, changePercent, rsi, smaFast, smaSlow,
                null, null, interval, false, goldLinked, null, confirmedSell
        ).summary();
    }

    /**
     * Template-aligned narrative: commentary-only summary + short attention bullets (no number dump).
     */
    public Narrative buildNarrative(
            String symbol,
            String side,
            String strengthLabel,
            String reasonHint,
            Double lastPrice,
            Double changePercent,
            Double rsi,
            Double smaFast,
            Double smaSlow,
            Double macdLine,
            Double macdSignal,
            String interval,
            boolean tryQuote,
            boolean goldLinked,
            String baseAsset,
            boolean confirmedSell
    ) {
        String r = reasonHint == null ? "" : reasonHint.toUpperCase(Locale.ROOT);
        String label = sanitizeLabel(side, strengthLabel, reasonHint, lastPrice, changePercent, smaFast, smaSlow, confirmedSell);
        String period = intervalShortTr(interval);
        boolean noisy = isNoisyInterval(interval);

        boolean priceAboveSma9 = lastPrice != null && smaFast != null && lastPrice >= smaFast;
        boolean priceAboveBoth = priceAboveSma9 && smaSlow != null && lastPrice >= smaSlow;
        boolean priceBelowSma9 = lastPrice != null && smaFast != null && lastPrice < smaFast;
        boolean sma9Below21 = smaFast != null && smaSlow != null && smaFast < smaSlow;
        boolean changeUp = changePercent != null && changePercent > 0;
        boolean changeDown = changePercent != null && changePercent < 0;

        StringBuilder comment = new StringBuilder();
        if (noisy) {
            comment.append("Kısa vadeli / yüksek gürültülü periyot; ana okuma için 4S daha dengelidir. ");
        }

        if ("BUY".equalsIgnoreCase(side)) {
            if (r.contains("GÜÇLÜ ALIM") || r.contains("BULL SKOR=4")) {
                comment.append("Göstergeler alım yönünde hizalanmış; kısa vadede güçlü teyit okunuyor.");
            } else {
                comment.append("Teknik görünüm alım yönünde; yine de ek teyit izlenmesi gerekir.");
            }
        } else if ("SELL".equalsIgnoreCase(side)) {
            comment.append(confirmedSell
                    ? "Birden fazla olumsuz teyit satım yönünü destekliyor."
                    : "Satım / risk tarafı ağır basıyor; teyit sınırlı olabilir.");
        } else if (r.contains("ÇÖKÜŞ") || r.contains("YÜKSEK RİSK")) {
            comment.append("Sert düşüş / yüksek risk bandında; düşük RSI tek başına alım fırsatı değildir.");
        } else if (label.toLowerCase(Locale.ROOT).contains("tepki") || label.toLowerCase(Locale.ROOT).contains("ortalama")) {
            comment.append("Fiyat kısa vadeli ortalamaların üzerine çıkmış; tepki veya direnç testi aşaması. ");
            if (sma9Below21) {
                comment.append("SMA9 henüz SMA21’i yukarı kesmediği için yükseliş teyidi tamamlanmamış sayılır. ");
            }
            comment.append("Bu tablo İVME KAYBI ile örtüşmez.");
        } else if (label.toLowerCase(Locale.ROOT).contains("ivme") || label.toLowerCase(Locale.ROOT).contains("zayıf")) {
            comment.append("Fiyat ortalamaların altında ve günlük baskı olumsuz; yapı zayıf görünüyor. ");
            comment.append("MACD toparlanma ima etse bile fiyat konumu önceliklidir.");
        } else if (r.contains("ALIM İZLEME") || r.contains("TOPARLANMA") || r.contains("BULL SKOR")) {
            comment.append("Kısa vadeli yükseliş eğilimi var ancak tam teyit eksik; doğrudan alım fırsatı değil.");
        } else if (r.contains("KÂR") || r.contains("DİNLENME")) {
            comment.append("Ralli sonrası soğuma / kâr realizasyonu izleniyor; sat-ve-çık emri değil.");
        } else if (r.contains("AŞIRI SATIM") || r.contains("OVERSOLD")) {
            comment.append("Aşırı satıma yakın bölge; dönüş teyidi olmadan alım üretilmez.");
        } else {
            comment.append("Temkinli izleme uygun; tek göstergeyle sert alım veya satım yok.");
        }

        if (priceAboveBoth && changeUp && label.toLowerCase(Locale.ROOT).contains("ivme")) {
            // should be sanitized already; belt-and-suspenders
            comment.append(" Fiyat ve 24s olumlu iken ivme kaybı etiketi kullanılmamalıdır.");
        }

        List<String> attention = new ArrayList<>();
        if (priceAboveBoth && sma9Below21) {
            attention.add("Fiyat SMA9 ve SMA21 üzerinde; SMA9 henüz SMA21’i yukarı kesmedi.");
        } else if (priceBelowSma9 && changeDown) {
            attention.add("Fiyat SMA9 altında ve 24s negatif; düşüş baskısı sürme ihtimali yüksek.");
        } else if (priceAboveSma9 && !priceAboveBoth && sma9Below21) {
            attention.add("Fiyat SMA9 üzerinde ama SMA21 altında; ortalama test / kararsız bölge.");
        } else if (changeUp && priceBelowSma9) {
            attention.add("24s pozitif olsa da fiyat SMA9 altında; yükseliş henüz yapısal teyit almamış.");
        } else if (changeDown && priceAboveBoth) {
            attention.add("Fiyat ortalamaların üzerinde olsa da 24s negatif; tepki kırılgan olabilir.");
        }

        if (rsi != null && rsi < 30) {
            attention.add("RSI aşırı satım bölgesinde; panik ortamında uzun sürebilir.");
        } else if (rsi != null && rsi < 40) {
            attention.add("RSI zayıf / nötr-alt bölgede; aşırı satım eşiğine yakın ama henüz değil.");
        } else if (rsi != null && rsi > 70) {
            attention.add("RSI aşırı alımda; tek başına satış emri değildir.");
        }

        if (macdLine != null && macdSignal != null && isMacdAnomaly(macdLine, macdSignal)) {
            attention.add("MACD ile sinyal çizgisi arasında olağandışı fark var; veri/hesaplama tutarlılığı kontrol edilmeli.");
        } else if (macdLine != null && Math.abs(macdLine) < 1e-4) {
            attention.add("MACD sıfıra yakın; momentum yatay / kararsız.");
        }

        if (noisy) {
            attention.add("Seçilen periyot gürültülü; sonuçları 4S ile çapraz kontrol edin.");
        }

        if (goldLinked) {
            attention.add("Altın endeksli varlık: ons ve USD/TRY etkisini birlikte okuyun.");
        } else if (tryQuote) {
            attention.add(AssetHints.tryPairConfirmShort(baseAsset));
        }

        // Cap bullets; one observation each
        if (attention.size() > 4) {
            attention = new ArrayList<>(attention.subList(0, 4));
        }

        String summary = comment.toString().replaceAll("\\s+", " ").trim();
        if (!summary.endsWith(".")) summary = summary + ".";

        String displayLabel = toDisplayLabel(label);
        String head = symbol + (period.isEmpty() ? "" : " (" + period + ")") + " — " + displayLabel;

        return new Narrative(head, displayLabel, period, summary, List.copyOf(attention));
    }

    public record Narrative(
            String headline,
            String displayLabel,
            String periodShort,
            String summary,
            List<String> attention
    ) {}

    /** Align labels with price location and 24h sign. */
    public static String sanitizeLabel(
            String side,
            String strengthLabel,
            String reasonHint,
            Double lastPrice,
            Double changePercent,
            Double smaFast,
            Double smaSlow,
            boolean confirmedSell
    ) {
        String label = strengthLabel == null || strengthLabel.isBlank() ? "izle" : strengthLabel.trim();
        String r = reasonHint == null ? "" : reasonHint.toUpperCase(Locale.ROOT);

        boolean priceAboveBoth = lastPrice != null && smaFast != null && smaSlow != null
                && lastPrice >= smaFast && lastPrice >= smaSlow;
        boolean priceBelowSma9 = lastPrice != null && smaFast != null && lastPrice < smaFast;
        boolean changeUp = changePercent != null && changePercent > 0;
        boolean changeDown = changePercent != null && changePercent <= -3;

        if ("BUY".equalsIgnoreCase(side)) {
            return r.contains("GÜÇLÜ") || label.contains("güçlü") ? "güçlü alım teyidi" : "alım fırsatı";
        }
        if ("SELL".equalsIgnoreCase(side)) {
            return confirmedSell && (label.contains("güçlü") || r.contains("GÜÇLÜ"))
                    ? "güçlü satım" : "satım / risk";
        }

        // Never call momentum-loss when price is above averages and 24h is up
        if ((label.contains("ivme") || label.contains("zayıf")) && (priceAboveBoth || (changeUp && !priceBelowSma9))) {
            if (priceAboveBoth && smaFast != null && smaSlow != null && smaFast < smaSlow) {
                return "tepki / ortalama test";
            }
            return changeUp ? "tepki / izleme" : "izle";
        }

        if (priceAboveBoth && changeUp && smaFast != null && smaSlow != null && smaFast < smaSlow) {
            return "tepki / ortalama test";
        }
        if (priceBelowSma9 && changeDown) {
            return "ivme kaybı / zayıf görünüm";
        }
        if (r.contains("ALIM İZLEME") || r.contains("TOPARLANMA") || label.contains("alım izleme")) {
            return "alım izleme";
        }
        if (r.contains("ÇÖKÜŞ") || r.contains("YÜKSEK RİSK")) {
            return "düşüş / yüksek risk";
        }
        return label;
    }

    public static String toDisplayLabel(String label) {
        if (label == null || label.isBlank()) return "İZLE";
        String l = label.toLowerCase(Locale.ROOT);
        if (l.contains("güçlü alım")) return "GÜÇLÜ ALIM TEYİDİ";
        if (l.contains("alım fırsat")) return "ALIM FIRSATI";
        if (l.contains("güçlü satım")) return "GÜÇLÜ SATIM";
        if (l.contains("satım")) return "SATIM / RİSK";
        if (l.contains("tepki") && l.contains("ortalama")) return "TEPKİ / ORTALAMA TEST";
        if (l.contains("tepki")) return "TEPKİ / İZLEME";
        if (l.contains("ivme") || l.contains("zayıf görünüm")) return "İVME KAYBI / ZAYIF GÖRÜNÜM";
        if (l.contains("alım izleme")) return "ALIM İZLEME";
        if (l.contains("düşüş") || l.contains("yüksek risk")) return "DÜŞÜŞ / YÜKSEK RİSK";
        if (l.contains("kâr") || l.contains("dinlenme")) return "KÂR / DİNLENME";
        if (l.contains("satım uyarısı")) return "SATIM UYARISI";
        return label.toUpperCase(Locale.ROOT);
    }

    public static boolean isMacdAnomaly(double line, double signal) {
        double gap = Math.abs(signal - line);
        double scale = Math.max(Math.abs(line), Math.abs(signal));
        if (scale < 1e-6) return gap > 0.01;
        // Signal far from line vs typical EMA9 lag, or opposite sign with large gap
        boolean hugeGap = gap > Math.max(0.05, scale * 5);
        boolean oddSigns = line * signal < 0 && gap > Math.max(0.02, Math.abs(line) * 3);
        return hugeGap || oddSigns;
    }

    /** e.g. 4h → 4S (başlık için). */
    public static String intervalShortTr(String interval) {
        if (interval == null || interval.isBlank()) return "";
        return switch (interval.trim().toLowerCase(Locale.ROOT)) {
            case "1m" -> "1D";
            case "3m" -> "3D";
            case "5m" -> "5D";
            case "15m" -> "15D";
            case "30m" -> "30D";
            case "1h" -> "1S";
            case "2h" -> "2S";
            case "4h" -> "4S";
            case "6h" -> "6S";
            case "12h" -> "12S";
            case "1d" -> "1G";
            case "1w" -> "1H";
            default -> interval.toUpperCase(Locale.ROOT);
        };
    }

    /** e.g. 1h → "1 saatlik mumlar", 15m → "15 dakikalık mumlar" */
    public static String intervalPhraseTr(String interval) {
        if (interval == null || interval.isBlank()) return "";
        return switch (interval.trim().toLowerCase(Locale.ROOT)) {
            case "1m" -> "1 dakikalık mumlar";
            case "3m" -> "3 dakikalık mumlar";
            case "5m" -> "5 dakikalık mumlar";
            case "15m" -> "15 dakikalık mumlar";
            case "30m" -> "30 dakikalık mumlar";
            case "1h" -> "1 saatlik mumlar";
            case "2h" -> "2 saatlik mumlar";
            case "4h" -> "4 saatlik mumlar";
            case "6h" -> "6 saatlik mumlar";
            case "12h" -> "12 saatlik mumlar";
            case "1d" -> "günlük mumlar";
            case "1w" -> "haftalık mumlar";
            default -> interval + " mumlar";
        };
    }

    public static boolean isNoisyInterval(String interval) {
        if (interval == null || interval.isBlank()) return false;
        return switch (interval.trim().toLowerCase(Locale.ROOT)) {
            case "1m", "3m", "5m", "15m", "30m", "1h" -> true;
            default -> false;
        };
    }

    private static String symbolContainsBase(String symbol) {
        if (symbol == null) return "";
        int us = symbol.indexOf('_');
        if (us > 0) return symbol.substring(0, us);
        if (symbol.toUpperCase(Locale.ROOT).endsWith("TRY")) {
            return symbol.substring(0, symbol.length() - 3);
        }
        return symbol;
    }

    private static String baseAssetHint(String symbol) {
        String b = symbolContainsBase(symbol);
        return b.isBlank() ? "varlık" : b;
    }

    private String translateSnippet(String text) {
        if (text == null || text.isBlank()) return null;
        if (looksTurkish(text)) return text;
        try {
            String url = UriComponentsBuilder
                    .fromUriString("https://api.mymemory.translated.net/get")
                    .queryParam("q", shorten(text, 450))
                    .queryParam("langpair", "en|tr")
                    .build()
                    .toUriString();
            String body = restClient.get().uri(url).retrieve().body(String.class);
            JsonNode root = objectMapper.readTree(body);
            String translated = root.path("responseData").path("translatedText").asText(null);
            if (translated == null || translated.isBlank()) return null;
            if (translated.toLowerCase(Locale.ROOT).contains("my memory")
                    || translated.toLowerCase(Locale.ROOT).contains("invalid")) {
                return null;
            }
            return translated.trim();
        } catch (Exception e) {
            log.debug("Translation unavailable: {}", e.getMessage());
            return null;
        }
    }

    private static String heuristicTrTitle(String title) {
        if (title == null) return "";
        String t = title;
        t = t.replaceAll("(?i)will delist", "delist edecek");
        t = t.replaceAll("(?i)delist(ing)?", "delist");
        t = t.replaceAll("(?i)notice of removal", "kaldırma duyurusu");
        t = t.replaceAll("(?i)spot trading pairs?", "spot işlem çiftleri");
        t = t.replaceAll("(?i)margin trading pairs?", "marjin işlem çiftleri");
        t = t.replaceAll("(?i)will list", "listeleyecek");
        t = t.replaceAll("(?i)announces?", "duyurdu");
        return shorten(t, 220);
    }

    private static boolean looksTurkish(String text) {
        return text.chars().anyMatch(c -> "çğıöşüÇĞİÖŞÜ".indexOf(c) >= 0);
    }

    private static boolean containsAny(String haystack, String... needles) {
        for (String n : needles) {
            if (haystack.contains(n)) return true;
        }
        return false;
    }

    private static String shorten(String s, int max) {
        if (s == null) return "";
        String cleaned = s.replaceAll("\\s+", " ").trim();
        return cleaned.length() <= max ? cleaned : cleaned.substring(0, max - 1) + "…";
    }
}
