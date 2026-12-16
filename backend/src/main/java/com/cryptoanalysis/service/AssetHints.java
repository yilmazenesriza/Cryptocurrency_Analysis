package com.cryptoanalysis.service;

import java.util.Locale;
import java.util.Set;

/** Special-case asset classes / quote contexts that need careful reading. */
public final class AssetHints {

    private static final Set<String> GOLD_LINKED = Set.of(
            "XAUT", "PAXG", "XAU", "GOLD"
    );

    /** Pegged assets: no trend to trade, always produce meaningless "signals". */
    private static final Set<String> STABLECOINS = Set.of(
            "USDT", "USDC", "FDUSD", "TUSD", "BUSD", "DAI", "USDP", "USDD", "PYUSD", "USD1", "USDE",
            "EURI", "EUR", "AEUR", "TRYB", "BIDR", "UST", "USTC", "GUSD", "LUSD", "RLUSD"
    );

    private AssetHints() {}

    public static boolean isStablecoin(String baseAsset) {
        if (baseAsset == null || baseAsset.isBlank()) return false;
        return STABLECOINS.contains(baseAsset.trim().toUpperCase(Locale.ROOT));
    }

    public static boolean isGoldLinked(String baseAsset) {
        if (baseAsset == null || baseAsset.isBlank()) return false;
        return GOLD_LINKED.contains(baseAsset.trim().toUpperCase(Locale.ROOT));
    }

    public static boolean isTryQuote(String quoteAsset) {
        return quoteAsset != null && "TRY".equalsIgnoreCase(quoteAsset.trim());
    }

    public static String goldContextTr(String symbol) {
        return symbol + " altın endeksli bir varlıktır (1 birim ≈ 1 ons altın). "
                + "TRY paritesi hem küresel ons altın (XAU/USD) hem USD/TRY kurundan etkilenir. "
                + "Klasik kripto bot sinyalleri burada daha temkinli okunmalıdır; "
                + "hareketin altından mı yoksa kurdan mı geldiğini teyit edin.";
    }

    public static String tryPairContextTr(String symbol, String baseAsset) {
        String base = (baseAsset == null || baseAsset.isBlank()) ? "varlık" : baseAsset.toUpperCase(Locale.ROOT);
        return symbol + " TRY paritesidir; küresel fiyat genelde " + base + "/USDT üzerindendir. "
                + "Kesişim veya kırılımın " + base + "/USDT grafiğinde de eşzamanlı olup olmadığını "
                + "ve USD/TRY etkisini teyit etmek yanıltıcı yerel sinyalleri azaltır.";
    }

    /** Single short TRY confirmation note (use once in attention list). */
    public static String tryPairConfirmShort(String baseAsset) {
        String base = (baseAsset == null || baseAsset.isBlank()) ? "varlık" : baseAsset.toUpperCase(Locale.ROOT);
        return base + "/USDT ve USD/TRY etkisini teyit edin; TRY paritesinde yerel sinyal yanıltıcı olabilir.";
    }
}
