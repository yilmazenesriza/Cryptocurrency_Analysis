package com.cryptoanalysis.scheduler;

import com.cryptoanalysis.service.MarketService;
import com.cryptoanalysis.service.NewsService;
import com.cryptoanalysis.service.SignalService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

@Component
public class DataScheduler {

    private static final Logger log = LoggerFactory.getLogger(DataScheduler.class);

    private final MarketService marketService;
    private final NewsService newsService;
    private final SignalService signalService;

    public DataScheduler(MarketService marketService, NewsService newsService, SignalService signalService) {
        this.marketService = marketService;
        this.newsService = newsService;
        this.signalService = signalService;
    }

    @EventListener(ApplicationReadyEvent.class)
    public void onReady() {
        log.info("Initial data bootstrap starting...");
        try {
            marketService.refreshMarkets();
        } catch (Exception e) {
            log.error("Initial market refresh failed: {}", e.getMessage());
        }
        try {
            newsService.refreshNews();
        } catch (Exception e) {
            log.error("Initial news refresh failed: {}", e.getMessage());
        }
        // Signal scan runs on schedule; avoid blocking startup with dozens of kline calls
        new Thread(() -> {
            try {
                Thread.sleep(15_000);
                signalService.scanOpportunities();
            } catch (Exception e) {
                log.error("Initial signal scan failed: {}", e.getMessage());
            }
        }, "initial-signal-scan").start();
    }

    @Scheduled(initialDelay = 45_000, fixedDelayString = "${app.market-refresh-ms:60000}")
    public void refreshMarkets() {
        try {
            marketService.refreshMarkets();
        } catch (Exception e) {
            log.warn("Scheduled market refresh failed: {}", e.getMessage());
        }
    }

    @Scheduled(initialDelay = 20_000, fixedDelayString = "${app.news-refresh-ms:900000}")
    public void refreshNews() {
        try {
            newsService.refreshNews();
        } catch (Exception e) {
            log.warn("Scheduled news refresh failed: {}", e.getMessage());
        }
    }

    @Scheduled(initialDelay = 90_000, fixedDelayString = "${app.signal-refresh-ms:600000}")
    public void scanSignals() {
        try {
            signalService.scanOpportunities();
        } catch (Exception e) {
            log.warn("Scheduled signal scan failed: {}", e.getMessage());
        }
    }
}
