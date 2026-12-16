package com.cryptoanalysis.entity;

import jakarta.persistence.*;
import java.time.Instant;

@Entity
@Table(name = "trade_signals", indexes = {
        @Index(name = "idx_signal_created", columnList = "createdAt"),
        @Index(name = "idx_signal_symbol", columnList = "symbol")
})
public class TradeSignal {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false, length = 32)
    private String symbol;

    @Column(nullable = false, length = 16)
    private String marketSymbol;

    @Column(nullable = false, length = 16)
    private String side;

    @Column(nullable = false, length = 64)
    private String signalType;

    @Column(nullable = false, columnDefinition = "TEXT")
    private String reason;

    @Column(columnDefinition = "TEXT")
    private String analysisDetail;

    @Column(length = 1024)
    private String relatedNewsTitle;

    @Column(length = 1024)
    private String relatedNewsUrl;

    private Instant relatedNewsPublishedAt;

    @Column(columnDefinition = "TEXT")
    private String summaryTr;

    private Double priceAtSignal;
    private Double changePercent24h;
    private Double rsi;
    private Double smaFast;
    private Double smaSlow;

    @Column(columnDefinition = "TEXT")
    private String chartSnapshotJson;

    @Column(nullable = false)
    private Instant createdAt;

    @Column(nullable = false)
    private boolean readFlag;

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }
    public String getSymbol() { return symbol; }
    public void setSymbol(String symbol) { this.symbol = symbol; }
    public String getMarketSymbol() { return marketSymbol; }
    public void setMarketSymbol(String marketSymbol) { this.marketSymbol = marketSymbol; }
    public String getSide() { return side; }
    public void setSide(String side) { this.side = side; }
    public String getSignalType() { return signalType; }
    public void setSignalType(String signalType) { this.signalType = signalType; }
    public String getReason() { return reason; }
    public void setReason(String reason) { this.reason = reason; }
    public String getAnalysisDetail() { return analysisDetail; }
    public void setAnalysisDetail(String analysisDetail) { this.analysisDetail = analysisDetail; }
    public String getRelatedNewsTitle() { return relatedNewsTitle; }
    public void setRelatedNewsTitle(String relatedNewsTitle) { this.relatedNewsTitle = relatedNewsTitle; }
    public String getRelatedNewsUrl() { return relatedNewsUrl; }
    public void setRelatedNewsUrl(String relatedNewsUrl) { this.relatedNewsUrl = relatedNewsUrl; }
    public Instant getRelatedNewsPublishedAt() { return relatedNewsPublishedAt; }
    public void setRelatedNewsPublishedAt(Instant relatedNewsPublishedAt) { this.relatedNewsPublishedAt = relatedNewsPublishedAt; }
    public String getSummaryTr() { return summaryTr; }
    public void setSummaryTr(String summaryTr) { this.summaryTr = summaryTr; }
    public Double getPriceAtSignal() { return priceAtSignal; }
    public void setPriceAtSignal(Double priceAtSignal) { this.priceAtSignal = priceAtSignal; }
    public Double getChangePercent24h() { return changePercent24h; }
    public void setChangePercent24h(Double changePercent24h) { this.changePercent24h = changePercent24h; }
    public Double getRsi() { return rsi; }
    public void setRsi(Double rsi) { this.rsi = rsi; }
    public Double getSmaFast() { return smaFast; }
    public void setSmaFast(Double smaFast) { this.smaFast = smaFast; }
    public Double getSmaSlow() { return smaSlow; }
    public void setSmaSlow(Double smaSlow) { this.smaSlow = smaSlow; }
    public String getChartSnapshotJson() { return chartSnapshotJson; }
    public void setChartSnapshotJson(String chartSnapshotJson) { this.chartSnapshotJson = chartSnapshotJson; }
    public Instant getCreatedAt() { return createdAt; }
    public void setCreatedAt(Instant createdAt) { this.createdAt = createdAt; }
    public boolean isReadFlag() { return readFlag; }
    public void setReadFlag(boolean readFlag) { this.readFlag = readFlag; }
}
