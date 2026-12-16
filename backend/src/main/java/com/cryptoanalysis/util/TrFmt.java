package com.cryptoanalysis.util;

import java.text.NumberFormat;
import java.util.Locale;

/** User-facing numbers in Turkish locale (virgül ondalık). */
public final class TrFmt {

    private static final Locale TR = Locale.forLanguageTag("tr-TR");

    private TrFmt() {}

    public static String n(double value, int maxFractionDigits) {
        NumberFormat f = NumberFormat.getNumberInstance(TR);
        f.setGroupingUsed(true);
        f.setMaximumFractionDigits(maxFractionDigits);
        f.setMinimumFractionDigits(0);
        return f.format(value);
    }

    public static String n(Double value, int maxFractionDigits) {
        return value == null ? "—" : n(value.doubleValue(), maxFractionDigits);
    }

    /** Fixed decimals by magnitude: ≥1 → 2; ≥0,01 → 4; else 6. RSI → use {@link #n}(v, 1). */
    public static String price(double value) {
        double abs = Math.abs(value);
        int digits = abs >= 1 ? 2 : abs >= 0.01 ? 4 : 6;
        NumberFormat f = NumberFormat.getNumberInstance(TR);
        f.setGroupingUsed(true);
        f.setMaximumFractionDigits(digits);
        f.setMinimumFractionDigits(abs >= 1 ? 2 : digits);
        return f.format(value);
    }

    public static String macd(double value) {
        double abs = Math.abs(value);
        int digits = abs >= 1 ? 2 : 4;
        NumberFormat f = NumberFormat.getNumberInstance(TR);
        f.setGroupingUsed(true);
        f.setMaximumFractionDigits(digits);
        f.setMinimumFractionDigits(digits);
        return f.format(value);
    }

    public static String macd(Double value) {
        return value == null ? "—" : macd(value.doubleValue());
    }

    public static String rsi(Double value) {
        if (value == null) return "—";
        NumberFormat f = NumberFormat.getNumberInstance(TR);
        f.setGroupingUsed(false);
        f.setMaximumFractionDigits(1);
        f.setMinimumFractionDigits(1);
        return f.format(value);
    }

    public static String price(Double value) {
        return value == null ? "—" : price(value.doubleValue());
    }

    /** Turkish trading style: +%2,85 / -%1,51 (percent sign after the sign). */
    public static String pct(double value) {
        NumberFormat f = NumberFormat.getNumberInstance(TR);
        f.setGroupingUsed(false);
        f.setMaximumFractionDigits(2);
        f.setMinimumFractionDigits(2);
        String body = f.format(Math.abs(value));
        if (value > 0) return "+%" + body;
        if (value < 0) return "-%" + body;
        return "%" + body;
    }

    public static String pct(Double value) {
        return value == null ? "—" : pct(value.doubleValue());
    }
}
