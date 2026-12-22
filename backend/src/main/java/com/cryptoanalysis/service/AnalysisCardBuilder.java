package com.cryptoanalysis.service;

import com.cryptoanalysis.util.TrFmt;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * High-accuracy, cautious Turkish analysis card engine.
 * Enforces: no number dump in summary, TR decimals, label matrix, single TRY note.
 * ALIM FIRSATI requires full confluence: score 4/4, volume ✓, price above averages,
 * RSI in healthy band (50–68), supportive MACD, mild 24h move —
 * never news alone / dual-sided / general market / late-entry heat.
 */
public final class AnalysisCardBuilder {

    /** Prefer this RSI band for ALIM FIRSATI (nötr-üst / sağlıklı alım). */
    public static final double RSI_BUY_MIN = 50.0;
    public static final double RSI_BUY_MAX = 68.0;
    /** Hard overbought — never ALIM FIRSATI. */
    public static final double RSI_OVERBOUGHT = 70.0;
    /** 24h change above this → late-entry / partially priced. */
    public static final double CHANGE_HOT_PCT = 6.0;
    public static final double CHANGE_MILD_MIN = 0.0;
    /** 48h rise above this is a multi-day extension even if the last 24h looks mild. */
    public static final double CHANGE_48H_HOT_PCT = 10.0;
    /** Price more than this fraction above SMA21 is stretched for a fresh 4S entry. */
    public static final double SMA21_MAX_EXTENSION = 0.08;
    /** Closed daily bars required before a pair may be labeled ALIM FIRSATI. */
    public static final int MIN_LISTING_DAYS = 21;

    private AnalysisCardBuilder() {}

    /**
     * Code-side prefilter for buy-opportunity scans (eleme önce, yorum sonra).
     * Requires: price on/above both SMAs, RSI not overbought, volume OK, mild positive 24h.
     * Passing here does NOT guarantee ALIM FIRSATI — card may still emit ALIM İZLEME.
     */
    public static boolean passesBuyOpportunityPrefilter(
            Double price, Double sma9, Double sma21, Double rsi, Double change24h, boolean volumeOk
    ) {
        if (!volumeOk) return false;
        if (price == null || sma9 == null || sma21 == null) return false;
        if (price < sma9 || price < sma21) return false;
        if (rsi != null && rsi >= RSI_OVERBOUGHT) return false;
        if (change24h == null || change24h < CHANGE_MILD_MIN || change24h > CHANGE_HOT_PCT) return false;
        return true;
    }

    /**
     * Cheap ticker gate for the buy-opportunity scan. ALIM FIRSATI requires a mild
     * non-negative 24h move (0–6%); anything hotter is late entry and is dropped here.
     */
    public static boolean passesTickerBuyPrefilter(Double change24h) {
        return change24h != null && change24h >= CHANGE_MILD_MIN && change24h <= CHANGE_HOT_PCT;
    }

    public static boolean extendedAboveSma21(Double price, Double sma21) {
        if (price == null || sma21 == null || sma21 <= 0) return false;
        return price > sma21 * (1.0 + SMA21_MAX_EXTENSION);
    }

    public static boolean extendedOver48h(Double change48h) {
        return change48h != null && change48h > CHANGE_48H_HOT_PCT;
    }

    public record CardInput(
            String symbol,
            String baseAsset,
            String quoteAsset,
            String interval,
            Double price,
            Double change24h,
            Double rsi,
            Double sma9,
            Double sma21,
            Double macdLine,
            Double macdSignal,
            Integer bullScore,
            Boolean volumeOk,
            boolean confirmedSell,
            boolean crashRisk,
            boolean newsMode,
            boolean newsDualSided,
            boolean newsMentionsAsset,
            String newsTitle,
            Double change48h,
            Boolean youngListing
    ) {}

    public record AnalysisCard(
            String displayLabel,
            String periodOrMode,
            String headline,
            String metricsLine1,
            String metricsLine2,
            String scoreLabel,
            String summary,
            /** Sistemin belirlediği pozitif teyit eşiği — Dikkat listesinde değil. */
            String confirmThreshold,
            /** Sistemin belirlediği negatif iptal eşiği — Dikkat listesinde değil. */
            String cancelThreshold,
            List<String> attention,
            String relatedNews,
            String side,
            String fullText,
            /** Örn. 3 — portföyden önerilen alım oranı (%); 0 = yeni alım yok. */
            Integer suggestBuyPct,
            /** Örn. 50 — mevcut pozisyondan önerilen azaltma (%); 0 = satma / tut. */
            Integer suggestSellPct,
            /** Kısa TR metin: "Alım ~%3 · Satış yok" */
            String allocationHint
    ) {}

    public static AnalysisCard build(CardInput in) {
        boolean tryQuote = AssetHints.isTryQuote(in.quoteAsset());
        boolean gold = AssetHints.isGoldLinked(in.baseAsset());

        boolean priceAboveSma9 = in.price() != null && in.sma9() != null && in.price() >= in.sma9();
        boolean priceAboveSma21 = in.price() != null && in.sma21() != null && in.price() >= in.sma21();
        boolean priceAboveBoth = priceAboveSma9 && priceAboveSma21;
        boolean priceBelowBoth = in.price() != null && in.sma9() != null && in.sma21() != null
                && in.price() < in.sma9() && in.price() < in.sma21();
        // Fiyat SMA9 ile SMA21 arasında (ör. tepki boşluğu) — TEPKİ / İZLEME + eşik notları
        boolean priceInSmaGap = priceAboveSma9 && !priceAboveSma21;
        boolean sma9Below21 = in.sma9() != null && in.sma21() != null && in.sma9() < in.sma21();
        boolean sma9Above21 = in.sma9() != null && in.sma21() != null && in.sma9() > in.sma21();

        boolean changeUp = in.change24h() != null && in.change24h() > 0;
        boolean changeDown = in.change24h() != null && in.change24h() < 0;
        boolean changeFlatOrDown = in.change24h() == null || in.change24h() <= CHANGE_MILD_MIN;
        boolean changeHot = in.change24h() != null && in.change24h() > CHANGE_HOT_PCT;
        boolean changeMildUp = in.change24h() != null
                && in.change24h() >= CHANGE_MILD_MIN && in.change24h() <= CHANGE_HOT_PCT;

        boolean macdAboveSignal = in.macdLine() != null && in.macdSignal() != null
                && in.macdLine() > in.macdSignal();
        boolean macdBelowSignal = in.macdLine() != null && in.macdSignal() != null
                && in.macdLine() < in.macdSignal();
        boolean macdAnomaly = in.macdLine() != null && in.macdSignal() != null
                && TurkishSummaryService.isMacdAnomaly(in.macdLine(), in.macdSignal());
        // MACD line below signal = downward momentum deterioration (blocks ALIM FIRSATI)
        boolean macdDeteriorating = macdBelowSignal;

        int score = in.bullScore() != null ? in.bullScore() : -1;
        boolean volumeOk = Boolean.TRUE.equals(in.volumeOk());
        boolean rsiHealthyBuy = in.rsi() != null && in.rsi() >= RSI_BUY_MIN && in.rsi() <= RSI_BUY_MAX;
        boolean rsiNotOverbought = in.rsi() == null || in.rsi() < RSI_OVERBOUGHT;

        String label = pickLabel(in, priceAboveBoth, priceBelowBoth, priceInSmaGap, sma9Below21, sma9Above21,
                changeUp, changeDown, changeFlatOrDown, changeMildUp, changeHot,
                macdAboveSignal, macdDeteriorating, score, volumeOk, rsiHealthyBuy, rsiNotOverbought);

        String side = sideForLabel(label);

        String periodOrMode;
        if (in.newsMode() && (in.interval() == null || in.interval().isBlank())) {
            periodOrMode = "Haber / Piyasa Takibi";
        } else if (in.newsMode() && score < 0) {
            periodOrMode = "Haber / Piyasa Takibi";
        } else {
            String p = TurkishSummaryService.intervalShortTr(in.interval());
            periodOrMode = p.isEmpty() ? "4S" : p;
        }

        String headline = in.symbol() + " (" + periodOrMode + ") — " + label;

        String scoreText = formatScore(score, in.volumeOk());
        String metrics1 = "Fiyat: " + dash(TrFmt.price(in.price()))
                + " (" + dash(TrFmt.pct(in.change24h())) + ")"
                + " | RSI: " + dash(TrFmt.rsi(in.rsi()))
                + " | MACD: " + dash(TrFmt.macd(in.macdLine()));
        String metrics2 = "SMA9: " + dash(TrFmt.price(in.sma9()))
                + " | SMA21: " + dash(TrFmt.price(in.sma21()))
                + " | Skor: " + scoreText;

        String summary = buildSummary(label, periodOrMode, priceAboveBoth, priceBelowBoth,
                sma9Below21, sma9Above21, changeDown, changeHot, volumeOk, score, in);

        // Eşikler: sistem hesaplar, ayrı alanda gösterilir — Dikkat listesine konmaz
        String confirmThreshold = null;
        String cancelThreshold = null;
        boolean tepkiGap = "TEPKİ / İZLEME".equals(label) && in.sma9() != null && in.sma21() != null;
        boolean dususRisk = "DÜŞÜŞ / YÜKSEK RİSK".equals(label)
                || ("İZLE / İVME KAYBI".equals(label) && priceBelowBoth);
        if (tepkiGap) {
            confirmThreshold = "Fiyat " + TrFmt.price(in.sma21())
                    + " (SMA21) üzerinde kapanış + RSI 50 üzeri → yükseliş eğilimi";
            cancelThreshold = "Fiyat " + TrFmt.price(in.sma9())
                    + " (SMA9) altına sarkma → tepki başarısız, düşüş devam";
        } else if (dususRisk && in.sma9() != null) {
            confirmThreshold = "Fiyat " + TrFmt.price(in.sma9())
                    + " (SMA9) üzerine kapanış"
                    + (in.rsi() != null && in.rsi() <= 30 ? " + RSI 30 üzeri" : "")
                    + " → kısa vadeli toparlanma teyidi";
            if (in.sma21() != null) {
                cancelThreshold = "SMA9 (" + TrFmt.price(in.sma9()) + ") / SMA21 ("
                        + TrFmt.price(in.sma21()) + ") altında kalmaya devam → düşüş yapısı korunur";
            }
        }

        List<String> attention = new ArrayList<>();
        if (dususRisk) {
            // Eşikler ayrı; burada yalnızca risk/yorum maddeleri
            if (in.rsi() != null && in.rsi() <= 30) {
                attention.add("RSI aşırı satımda olsa da tek başına alım gerekçesi değildir; düşen bıçak riski sürer.");
            }
            if (macdBelowSignal) {
                attention.add("MACD sinyal altında; momentum toparlanması henüz teyitsiz.");
            }
            if (in.sma9() != null && in.sma21() != null) {
                attention.add("Ortalamalar olası direnç; kırılım kalıcılığı izlenmeli.");
            }
        } else if (!tepkiGap) {
            addTechAttention(attention, label, priceAboveBoth, priceBelowBoth, priceAboveSma9, priceAboveSma21,
                    sma9Below21, sma9Above21, changeUp, changeDown, macdAnomaly, volumeOk, score, in);
            addNewsAttention(attention, label, in, changeDown, changeHot, score, volumeOk);
        } else {
            // TEPKİ: eşikler ayrı alanda; dikkatte kısa bağlam
            attention.add("Ortalama boşluğunda tepki / test aşaması; yön eşiklere göre netleşir.");
        }
        if (gold) {
            attention.add("Altın endeksli varlık: ons ve USD/TRY etkisini birlikte okuyun.");
        } else if (tryQuote) {
            attention.add(tryNote(in.baseAsset()));
        }
        while (attention.size() > 3) {
            attention.remove(attention.size() - 1);
        }

        String related = (in.newsTitle() != null && !in.newsTitle().isBlank())
                ? in.newsTitle().trim() : null;

        int[] alloc = allocationPercents(label, score, volumeOk, changeHot);
        int buyPct = alloc[0];
        int sellPct = alloc[1];
        String allocationHint = formatAllocationHint(buyPct, sellPct, label);

        String full = formatFull(headline, metrics1, metrics2, summary,
                confirmThreshold, cancelThreshold, allocationHint, attention, related);

        return new AnalysisCard(label, periodOrMode, headline, metrics1, metrics2, scoreText,
                summary, confirmThreshold, cancelThreshold, List.copyOf(attention), related, side, full,
                buyPct, sellPct, allocationHint);
    }

    /**
     * Temkinli boyutlandırma (portföy / pozisyon yüzdesi). Yatırım tavsiyesi değil.
     * @return int[]{buyPctOfPortfolio, sellPctOfPosition}
     */
    static int[] allocationPercents(String label, int score, boolean volumeOk, boolean changeHot) {
        return switch (label) {
            case "ALIM FIRSATI" -> changeHot ? new int[]{1, 0} : new int[]{3, 0};
            case "ALIM İZLEME" -> volumeOk && score >= 3 ? new int[]{1, 0} : new int[]{0, 0};
            case "TEPKİ / İZLEME" -> new int[]{0, 0};
            case "İZLE / İVME KAYBI" -> new int[]{0, 20};
            case "SATIM / RİSK" -> new int[]{0, 50};
            case "DÜŞÜŞ / YÜKSEK RİSK" -> new int[]{0, 70};
            case "HABER / HAREKET İZLEME" -> new int[]{0, 0};
            default -> new int[]{0, 0};
        };
    }

    static String formatAllocationHint(int buyPct, int sellPct, String label) {
        if (buyPct > 0 && sellPct <= 0) {
            return "Alım boyutu: portföyün yaklaşık %" + buyPct
                    + "'i kadar (kademeli). Yeni pozisyon bu oranı aşmasın.";
        }
        if (sellPct > 0 && buyPct <= 0) {
            if ("DÜŞÜŞ / YÜKSEK RİSK".equals(label)) {
                return "Yeni alım: %0. Mevcut pozisyon varsa yaklaşık %" + sellPct
                        + "'ini azaltmayı / riski düşürmeyi düşünün (panik satışı değil, risk yönetimi).";
            }
            return "Satış / küçültme: mevcut pozisyonun yaklaşık %" + sellPct
                    + "'i. Yeni alım: %0.";
        }
        if ("ALIM İZLEME".equals(label) || "TEPKİ / İZLEME".equals(label)) {
            return "Alım: %0 (veya en fazla deneme boyutu). Satış zorunlu değil — teyit eşiklerini bekleyin.";
        }
        return "Alım: %0 · Satış zorunlu değil — izle / temkin.";
    }

    private static String pickLabel(
            CardInput in,
            boolean priceAboveBoth, boolean priceBelowBoth, boolean priceInSmaGap,
            boolean sma9Below21, boolean sma9Above21,
            boolean changeUp, boolean changeDown, boolean changeFlatOrDown,
            boolean changeMildUp, boolean changeHot,
            boolean macdAboveSignal, boolean macdDeteriorating,
            int score, boolean volumeOk, boolean rsiHealthyBuy, boolean rsiNotOverbought
    ) {
        if (in.crashRisk()) return "DÜŞÜŞ / YÜKSEK RİSK";

        if (in.newsMode() && score < 0) {
            return "HABER / HAREKET İZLEME";
        }

        boolean rsiOverbought = !rsiNotOverbought;
        if (in.confirmedSell() || (rsiOverbought && macdDeteriorating)
                || (priceBelowBoth && volumeOk && changeDown)) {
            if (!(priceAboveBoth && changeUp)) {
                return "SATIM / RİSK";
            }
        }

        // News: general / dual-sided / negative 24h → never ALIM FIRSATI
        boolean newsBlocksBuyOpportunity = hasNews(in)
                && (in.newsDualSided() || !in.newsMentionsAsset() || changeDown);

        boolean macdSupports = !macdDeteriorating
                && (in.macdLine() == null || in.macdSignal() == null || macdAboveSignal);
        boolean stackBullish = priceAboveBoth && sma9Above21;
        boolean extended48 = extendedOver48h(in.change48h());
        boolean extendedSma = extendedAboveSma21(in.price(), in.sma21());
        boolean young = Boolean.TRUE.equals(in.youngListing());
        boolean lateEntry = changeHot || rsiOverbought || extended48 || extendedSma || young;

        // ALIM FIRSATI: all gates — demote freely if any miss (no forced BUY)
        if (score >= 4
                && volumeOk
                && changeMildUp
                && !lateEntry
                && stackBullish
                && macdSupports
                && rsiHealthyBuy
                && !newsBlocksBuyOpportunity
                && !priceBelowBoth) {
            return "ALIM FIRSATI";
        }

        // Late entry / overbought / dual news / volume miss with otherwise strong tape
        if ((score >= 3 || volumeOk) && priceAboveBoth && (lateEntry || newsBlocksBuyOpportunity
                || (score >= 4 && !volumeOk) || (score >= 4 && !rsiHealthyBuy && rsiNotOverbought))) {
            if (lateEntry && hasNews(in) && !in.newsMentionsAsset()) {
                return "HABER / HAREKET İZLEME";
            }
            return "ALIM İZLEME";
        }

        if (score >= 4 && volumeOk && priceAboveBoth && changeMildUp && newsBlocksBuyOpportunity) {
            return "ALIM İZLEME";
        }

        if (score >= 3 && !changeFlatOrDown && (priceAboveBoth || sma9Above21)) {
            return "ALIM İZLEME";
        }
        if (score >= 3 && priceAboveBoth) {
            return "ALIM İZLEME";
        }

        // Ortalama boşluğunda tepki (SMA9 üzerinde, SMA21 altında) veya ortalamalar üstü ama SMA ayı dizilimi
        if (priceInSmaGap || (priceAboveBoth && sma9Below21)) {
            return "TEPKİ / İZLEME";
        }
        if (changeUp && (priceAboveBoth || !priceBelowBoth)) {
            if (sma9Below21 || (score >= 0 && score < 3)) {
                return "TEPKİ / İZLEME";
            }
        }

        if ((priceBelowBoth || !priceAboveBoth) && (changeDown || changeFlatOrDown)) {
            return "İZLE / İVME KAYBI";
        }
        if (rsiOverbought && macdDeteriorating && !changeUp) {
            return "İZLE / İVME KAYBI";
        }

        if (in.newsMode() || hasNews(in)) return "HABER / HAREKET İZLEME";
        return "İZLE / TEMKİN";
    }

    private static boolean hasNews(CardInput in) {
        return in.newsTitle() != null && !in.newsTitle().isBlank();
    }

    private static String sideForLabel(String label) {
        return switch (label) {
            case "ALIM FIRSATI" -> "BUY";
            case "SATIM / RİSK" -> "SELL";
            case "DÜŞÜŞ / YÜKSEK RİSK" -> "WATCH"; // düşen bıçak: İZLE, panik alım/satım değil
            default -> "WATCH";
        };
    }

    private static String buildSummary(
            String label,
            String periodOrMode,
            boolean priceAboveBoth,
            boolean priceBelowBoth,
            boolean sma9Below21,
            boolean sma9Above21,
            boolean changeDown,
            boolean changeHot,
            boolean volumeOk,
            int score,
            CardInput in
    ) {
        StringBuilder sb = new StringBuilder();
        boolean newsOnly = in.newsMode() && score < 0;

        if (newsOnly) {
            sb.append("Haber / piyasa takibi modunda teknik skor üretilmedi; onay için 4S veya 1S grafiğe bakılmalıdır. ");
            if (in.newsDualSided()) {
                sb.append("Haber çift yönlü okunabilir; altyapı iyileştirmesi ile kısa vadeli arz baskısı aynı anda tartışılabilir. ");
            }
            if (changeDown) {
                sb.append("Piyasa haberi henüz yukarı yönlü fiyatlamamış görünüyor.");
            } else if (changeHot) {
                sb.append("Hızlı yükseliş sonrası haber fiyatlanmış olabilir; geç giriş riskine dikkat.");
            } else {
                sb.append("Doğrudan alım yerine haber sonrası fiyat tepkisi izlenmelidir.");
            }
        } else if ("ALIM FIRSATI".equals(label)) {
            if (hasNews(in) && in.newsMentionsAsset() && !in.newsDualSided()) {
                sb.append("Doğrudan ilgili ağa veya varlığa ilişkin olumlu gelişme; ortalamalar üzerindeki fiyat yapısı, ")
                        .append("destekleyici momentum ve hacim artışıyla birleşerek yukarı yönlü görünümü güçlendiriyor. ")
                        .append("Günlük yükselişin aşırı uçlara gitmemesi kurulumu daha dengeli kılıyor.");
            } else {
                sb.append("Fiyat kısa ve orta vadeli hareketli ortalamaların üzerinde yükseliş dizilimini korurken, ")
                        .append("momentumun aşırı alım eşiğine ulaşmadan sağlıklı bölgede ilerlemesi ve hacim desteği ")
                        .append("alım iştahının teyit edildiğini gösteriyor. ")
                        .append("Günlük değişimin makul aralıkta kalması geç giriş riskini nispeten sınırlı tutuyor.");
            }
        } else if ("TEPKİ / İZLEME".equals(label)) {
            boolean inGap = in.price() != null && in.sma9() != null && in.sma21() != null
                    && in.price() >= in.sma9() && in.price() < in.sma21();
            sb.append(periodOrMode).append(" görünümünde ");
            if (inGap) {
                sb.append("fiyat kısa ve orta vadeli ortalamalar arasında geniş bir boşlukta hareket ediyor; ")
                        .append("bu tablo ivme kaybı değil, tepki / ortalama test aşaması olarak okunmalıdır. ");
            } else {
                sb.append("tepki veya ortalama test aşaması sürüyor; bu tablo ivme kaybı olarak okunmamalıdır. ");
            }
            sb.append("Yön, aşağıdaki teyit eşiklerine göre netleşir.");
        } else if ("DÜŞÜŞ / YÜKSEK RİSK".equals(label)) {
            sb.append(buildDususSummary(periodOrMode, in, priceBelowBoth));
        } else {
            sb.append(periodOrMode).append(" görünümünde ");
            if (priceAboveBoth && sma9Above21) {
                sb.append("fiyat kısa ve orta vadeli ortalamaların üzerinde, yükseliş dizilimi korunuyor. ");
            } else if (priceAboveBoth && sma9Below21) {
                sb.append("fiyat ortalamaların üzerine çıktı ancak kısa vadeli ortalama henüz orta vadeli ortalamayı yukarı kesmedi. ");
            } else if (priceBelowBoth) {
                sb.append("fiyat ortalamaların altında, aşağı yönlü baskı sürüyor. ");
            } else {
                sb.append("ortalama yapısı karışık; yön için ek teyit gerekir. ");
            }

            if ("ALIM İZLEME".equals(label)) {
                if (!volumeOk) {
                    sb.append("Hacim onayı eksik olduğu için doğrudan giriş yerine hacimli kırılım beklenmelidir.");
                } else if (Boolean.TRUE.equals(in.youngListing())) {
                    sb.append("Paritenin işlem geçmişi kısa; yeni listelemelerde ALIM FIRSATI üretilmez, izleme uygun.");
                } else if (extendedOver48h(in.change48h()) || extendedAboveSma21(in.price(), in.sma21())) {
                    sb.append("Fiyat son iki günde veya SMA21'e göre fazla uzamış; 24s değişim ılımlı görünse de geç giriş riski var.");
                } else if (changeHot || (in.rsi() != null && in.rsi() >= RSI_OVERBOUGHT)) {
                    sb.append("Hareket kısmen fiyatlanmış veya aşırı alım/geç giriş riski taşıyor; ALIM FIRSATI yerine temkinli izleme uygun.");
                } else if (hasNews(in) && (in.newsDualSided() || !in.newsMentionsAsset() || changeDown)) {
                    sb.append("Teknik tablo güçlü olsa da haber çift yönlü, genel piyasa veya fiyat tepkisi olumsuz; ALIM FIRSATI için ek teyit beklenir.");
                } else {
                    sb.append("Teknik görünüm olumlu ancak tüm ALIM FIRSATI koşulları henüz hizalanmadığı için izleme uygun.");
                }
            } else if ("İZLE / İVME KAYBI".equals(label)) {
                if (priceBelowBoth && in.rsi() != null && in.rsi() <= 30) {
                    sb.setLength(0);
                    sb.append(buildDususSummary(periodOrMode, in, true));
                } else {
                    sb.append("Zayıf yapı ve olumsuz/yatay günlük baskı nedeniyle temkinli izleme gerekir.");
                }
            } else if ("SATIM / RİSK".equals(label)) {
                sb.append("Olumsuz teyitler satım / risk tarafını destekliyor.");
            } else {
                sb.append("Tek göstergeye dayalı sert alım veya satım uygun değil.");
            }
        }

        return sb.toString().replaceAll("\\s+", " ").trim();
    }

    /**
     * DÜŞÜŞ / aşırı satım: sayı tekrarı yapmadan profesyonel teknik yorum.
     */
    private static String buildDususSummary(String periodOrMode, CardInput in, boolean priceBelowBoth) {
        StringBuilder sb = new StringBuilder();
        sb.append(periodOrMode).append(" grafikte aşağı yönlü trend ve negatif momentum etkili. ");
        if (priceBelowBoth) {
            sb.append("Fiyatın kısa ve orta vadeli ortalamaların altında işlem görmesi satış baskısının devam ettiğini gösteriyor. ");
        }
        if (in.rsi() != null && in.rsi() <= 30) {
            sb.append("RSI aşırı satım bölgesinde; bu durum kısa vadeli tepki yükselişi ihtimalini artırabilir ")
                    .append("ancak tek başına trend dönüşü sinyali değildir. ");
        } else if (in.rsi() != null && in.rsi() < 45) {
            sb.append("RSI zayıf / nötr-alt bölgede; alım iştahı henüz toparlanmış sayılmaz. ");
        }
        if (in.macdLine() != null) {
            boolean belowSignal = in.macdSignal() != null && in.macdLine() < in.macdSignal();
            boolean aboveSignal = in.macdSignal() != null && in.macdLine() > in.macdSignal();
            if (in.macdLine() < 0 && belowSignal) {
                sb.append("MACD negatif bölgede ve sinyal çizgisinin altında; zayıf görünümü teyit ediyor. ");
            } else if (in.macdLine() < 0 && aboveSignal) {
                sb.append("MACD negatif bölgede olsa da sinyal çizgisinin üzerinde; toparlanma teyidi sayılmaz, yalnızca erken ivme notu. ");
            } else if (in.macdLine() < 0) {
                sb.append("MACD negatif bölgede; mevcut zayıf görünümü destekliyor. ");
            }
        }
        sb.append("Teknik görünüm negatif; yeni pozisyon açmadan önce toparlanma sinyallerinin doğrulanması beklenmeli.");
        return sb.toString().replaceAll("\\s+", " ").trim();
    }

    private static void addTechAttention(
            List<String> attention,
            String label,
            boolean priceAboveBoth, boolean priceBelowBoth,
            boolean priceAboveSma9, boolean priceAboveSma21,
            boolean sma9Below21, boolean sma9Above21,
            boolean changeUp, boolean changeDown,
            boolean macdAnomaly, boolean volumeOk, int score, CardInput in
    ) {
        if (macdAnomaly) {
            attention.add("MACD ve sinyal çizgisi arasındaki fark yüksek; veri/hesaplama tutarlılığı kontrol edilmeli.");
            return;
        }
        if ("ALIM FIRSATI".equals(label)) {
            if (hasNews(in) && in.newsMentionsAsset()) {
                // News attention owns the first bullet for direct-news ALIM FIRSATI
                return;
            }
            attention.add("Dört kriter de onaylı; ancak kâr realizasyonu ihtimaline karşı direnç bölgeleri ve risk yönetimi seviyeleri takip edilmelidir.");
            return;
        }
        if (score >= 4 && volumeOk) {
            attention.add("Hacim onayı mevcut; yine de ani geri çekilmelere karşı stop-loss veya kademeli işlem planı göz önünde bulundurulmalıdır.");
        } else if (score >= 3 && !volumeOk) {
            attention.add("Dört kriterden üçü olumlu olsa da hacim onayı eksik; hacimsiz yükselişlerde geri çekilme riski yüksektir.");
        } else if (priceAboveBoth && sma9Below21) {
            attention.add("Fiyat ortalamaların üzerinde; kısa vadeli ortalama henüz orta vadeli ortalamayı yukarı kesmedi.");
        } else if (priceBelowBoth && changeDown) {
            attention.add("Fiyat her iki ortalamanın altında; aşağı yönlü baskı sürüyor.");
        } else if (priceAboveSma9 && !priceAboveSma21) {
            attention.add("Fiyat kısa vadeli ortalamanın üzerinde ama orta vadeli ortalamanın altında.");
        } else if (changeUp && !priceAboveSma9) {
            attention.add("Günlük değişim olumlu olsa da fiyat kısa vadeli ortalamanın altında.");
        } else if (in.rsi() != null && in.rsi() >= 70) {
            attention.add("RSI aşırı alım bölgesinde; kâr realizasyonu veya soğuma riski artabilir.");
        } else if (in.rsi() != null && in.rsi() <= 30) {
            attention.add("RSI aşırı satım bölgesinde; tepki alımı ihtimali var ancak dönüş teyidi şart.");
        } else if (sma9Above21 && priceAboveBoth && volumeOk) {
            attention.add("Yükseliş dizilimi ve hacim teyidi uyumlu; yine de kırılım sonrası takip gerekir.");
        }
    }

    private static void addNewsAttention(
            List<String> attention,
            String label,
            CardInput in,
            boolean changeDown,
            boolean changeHot,
            int score,
            boolean volumeOk
    ) {
        if (!hasNews(in)) return;

        if (in.newsMentionsAsset()) {
            if (in.newsDualSided()) {
                attention.add("Doğrudan parite haberi çift yönlü etki taşıyabilir; altyapı iyileştirmesi ile kısa vadeli arz/çekim baskısı aynı anda tartışılabilir.");
            } else if ("ALIM FIRSATI".equals(label) || (score >= 4 && volumeOk)) {
                attention.add("Haber doğrudan ilgili varlıkla bağlantılı olsa da ani haber tepkilerinde oynaklık artabileceğinden kırılım kalıcılığı izlenmelidir.");
            } else {
                attention.add("Doğrudan parite haberi; teknik onay olmadan tek başına alım gerekçesi değildir.");
            }
        } else {
            attention.add("Genel piyasa gelişmesi; ilgili pariteyle doğrudan bağı sınırlı olabilir, alakayı doğrulayın.");
        }
        if (changeDown) {
            attention.add("Habere rağmen günlük değişim olumsuz; piyasa henüz yukarı fiyatlamamış olabilir.");
        } else if (changeHot) {
            attention.add("Güçlü yükseliş sonrası haber fiyatlanmış olabilir; geç giriş riskine dikkat.");
        }
    }

    private static String tryNote(String baseAsset) {
        String base = (baseAsset == null || baseAsset.isBlank()) ? "varlık" : baseAsset.toUpperCase(Locale.ROOT);
        return "Bu parite TRY bazlıdır; hareketin küresel " + base
                + "/USDT paritesinde eşzamanlı olup olmadığını ve USD/TRY kur etkisini teyit edin.";
    }

    private static String formatScore(int score, Boolean volumeOk) {
        if (score < 0) return "—";
        if (volumeOk == null) return score + "/4";
        return score + "/4 (Hacim " + (volumeOk ? "✓" : "✗") + ")";
    }

    private static String dash(String s) {
        return (s == null || s.isBlank() || "—".equals(s)) ? "—" : s;
    }

    private static String formatFull(
            String headline,
            String m1,
            String m2,
            String summary,
            String confirmThreshold,
            String cancelThreshold,
            String allocationHint,
            List<String> attention,
            String relatedNews
    ) {
        StringBuilder sb = new StringBuilder();
        sb.append(headline).append('\n');
        sb.append(m1).append('\n');
        sb.append(m2).append("\n\n");
        sb.append("Türkçe özet:\n").append(summary).append("\n\n");
        if (allocationHint != null && !allocationHint.isBlank()) {
            sb.append("Boyut önerisi:\n").append(allocationHint).append("\n\n");
        }
        if (confirmThreshold != null || cancelThreshold != null) {
            sb.append("Teyit eşikleri:\n");
            if (confirmThreshold != null) {
                sb.append("- Pozitif teyit: ").append(confirmThreshold).append('\n');
            }
            if (cancelThreshold != null) {
                sb.append("- Negatif iptal: ").append(cancelThreshold).append('\n');
            }
            sb.append('\n');
        }
        if (attention != null && !attention.isEmpty()) {
            sb.append("Dikkat edilmesi gerekenler:\n");
            for (String a : attention) {
                sb.append("- ").append(a).append('\n');
            }
        }
        if (relatedNews != null) {
            sb.append("\nİlgili haber: ").append(relatedNews).append('\n');
        }
        sb.append("\nNot: Yatırım tavsiyesi değildir; kendi analizinizi yapın.");
        return sb.toString().trim();
    }
}
