package com.cryptoanalysis.entity;

import jakarta.persistence.*;
import java.time.Instant;

@Entity
@Table(name = "trading_pairs")
public class TradingPair {

    @Id
    @Column(length = 32)
    private String symbol;

    @Column(nullable = false, length = 32)
    private String marketSymbol;

    @Column(nullable = false, length = 16)
    private String baseAsset;

    @Column(nullable = false, length = 16)
    private String quoteAsset;

    private Integer symbolType;
    private Boolean tradingEnabled;

    private Double lastPrice;
    private Double priceChange;
    private Double priceChangePercent;
    private Double highPrice;
    private Double lowPrice;
    private Double volume;
    private Double quoteVolume;

    private Instant updatedAt;

    public String getSymbol() { return symbol; }
    public void setSymbol(String symbol) { this.symbol = symbol; }
    public String getMarketSymbol() { return marketSymbol; }
    public void setMarketSymbol(String marketSymbol) { this.marketSymbol = marketSymbol; }
    public String getBaseAsset() { return baseAsset; }
    public void setBaseAsset(String baseAsset) { this.baseAsset = baseAsset; }
    public String getQuoteAsset() { return quoteAsset; }
    public void setQuoteAsset(String quoteAsset) { this.quoteAsset = quoteAsset; }
    public Integer getSymbolType() { return symbolType; }
    public void setSymbolType(Integer symbolType) { this.symbolType = symbolType; }
    public Boolean getTradingEnabled() { return tradingEnabled; }
    public void setTradingEnabled(Boolean tradingEnabled) { this.tradingEnabled = tradingEnabled; }
    public Double getLastPrice() { return lastPrice; }
    public void setLastPrice(Double lastPrice) { this.lastPrice = lastPrice; }
    public Double getPriceChange() { return priceChange; }
    public void setPriceChange(Double priceChange) { this.priceChange = priceChange; }
    public Double getPriceChangePercent() { return priceChangePercent; }
    public void setPriceChangePercent(Double priceChangePercent) { this.priceChangePercent = priceChangePercent; }
    public Double getHighPrice() { return highPrice; }
    public void setHighPrice(Double highPrice) { this.highPrice = highPrice; }
    public Double getLowPrice() { return lowPrice; }
    public void setLowPrice(Double lowPrice) { this.lowPrice = lowPrice; }
    public Double getVolume() { return volume; }
    public void setVolume(Double volume) { this.volume = volume; }
    public Double getQuoteVolume() { return quoteVolume; }
    public void setQuoteVolume(Double quoteVolume) { this.quoteVolume = quoteVolume; }
    public Instant getUpdatedAt() { return updatedAt; }
    public void setUpdatedAt(Instant updatedAt) { this.updatedAt = updatedAt; }
}
