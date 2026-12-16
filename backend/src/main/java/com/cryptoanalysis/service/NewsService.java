package com.cryptoanalysis.service;

import com.cryptoanalysis.client.NewsApiClient;
import com.cryptoanalysis.dto.NewsDto;
import com.cryptoanalysis.entity.NewsArticle;
import com.cryptoanalysis.repository.NewsArticleRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.Instant;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.atomic.AtomicInteger;

@Service
public class NewsService {

    private static final Logger log = LoggerFactory.getLogger(NewsService.class);

    private final NewsApiClient newsApiClient;
    private final NewsArticleRepository repository;
    private final TurkishSummaryService turkishSummaryService;
    private final TransactionTemplate transactionTemplate;
    private final Object refreshLock = new Object();

    public NewsService(
            NewsApiClient newsApiClient,
            NewsArticleRepository repository,
            TurkishSummaryService turkishSummaryService,
            PlatformTransactionManager transactionManager
    ) {
        this.newsApiClient = newsApiClient;
        this.repository = repository;
        this.turkishSummaryService = turkishSummaryService;
        this.transactionTemplate = new TransactionTemplate(transactionManager);
    }

    public int refreshNews() {
        synchronized (refreshLock) {
            List<NewsApiClient.RawNews> raw = newsApiClient.fetchCryptoNews();
            AtomicInteger saved = new AtomicInteger();
            AtomicInteger updated = new AtomicInteger();
            Instant now = Instant.now();
            Set<String> seenInBatch = new HashSet<>();

            for (NewsApiClient.RawNews item : raw) {
                if (item.externalId() == null || item.title() == null || item.title().isBlank()) continue;
                if (!seenInBatch.add(item.externalId())) continue;

                try {
                    transactionTemplate.executeWithoutResult(status -> {
                        var existing = repository.findByExternalId(item.externalId());
                        if (existing.isPresent()) {
                            if (applyUpdates(existing.get(), item)) updated.incrementAndGet();
                            return;
                        }
                        NewsArticle article = new NewsArticle();
                        article.setExternalId(item.externalId());
                        article.setTitle(truncate(item.title(), 500));
                        article.setBody(item.body());
                        article.setUrl(truncate(item.url(), 1000));
                        article.setSource(truncate(item.source(), 250));
                        article.setCategories(truncate(item.categories(), 500));
                        article.setDelistRelated(item.delistRelated());
                        article.setPublishedAt(item.publishedAt() != null ? item.publishedAt() : now);
                        article.setFetchedAt(now);
                        article.setSummaryTr(turkishSummaryService.summarizeNews(
                                item.title(), item.body(), item.delistRelated()));
                        repository.save(article);
                        saved.incrementAndGet();
                    });
                } catch (DataIntegrityViolationException ex) {
                    transactionTemplate.executeWithoutResult(status ->
                            repository.findByExternalId(item.externalId())
                                    .ifPresent(article -> applyUpdates(article, item)));
                    log.debug("News insert raced for {}: {}", item.externalId(),
                            ex.getMostSpecificCause().getMessage());
                }
            }
            log.info("News refresh complete. New articles: {}, updated: {}", saved.get(), updated.get());
            return saved.get();
        }
    }

    private boolean applyUpdates(NewsArticle article, NewsApiClient.RawNews item) {
        boolean dirty = false;
        if (article.getSummaryTr() == null || article.getSummaryTr().isBlank()) {
            article.setSummaryTr(turkishSummaryService.summarizeNews(
                    article.getTitle(), article.getBody(), article.isDelistRelated()));
            dirty = true;
        }
        Instant betterDate = item.publishedAt();
        Instant current = article.getPublishedAt();
        if (betterDate != null && (current == null || Math.abs(betterDate.getEpochSecond() - current.getEpochSecond()) > 60)) {
            article.setPublishedAt(betterDate);
            dirty = true;
        }
        if (dirty) {
            repository.save(article);
        }
        return dirty;
    }

    @Transactional
    public List<NewsDto> list(boolean delistOnly, int limit) {
        List<NewsArticle> articles = delistOnly
                ? repository.findByDelistRelatedTrueOrderByPublishedAtDesc(PageRequest.of(0, Math.max(limit * 2, 50)))
                : repository.findAllByOrderByPublishedAtDesc(PageRequest.of(0, Math.max(limit * 2, 50)));

        // Ensure newest -> oldest, with id as tie-breaker
        return articles.stream()
                .sorted(Comparator
                        .comparing(NewsArticle::getPublishedAt, Comparator.nullsLast(Comparator.reverseOrder()))
                        .thenComparing(NewsArticle::getId, Comparator.nullsLast(Comparator.reverseOrder())))
                .limit(limit)
                .map(this::ensureSummaryAndDto)
                .toList();
    }

    @Transactional(readOnly = true)
    public List<NewsArticle> recentForSignals(int limit) {
        return repository.findAllByOrderByPublishedAtDesc(PageRequest.of(0, limit));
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

    private NewsDto ensureSummaryAndDto(NewsArticle a) {
        if (a.getSummaryTr() == null || a.getSummaryTr().isBlank()) {
            a.setSummaryTr(turkishSummaryService.summarizeNews(a.getTitle(), a.getBody(), a.isDelistRelated()));
            repository.save(a);
        }
        return toDto(a);
    }

    private NewsDto toDto(NewsArticle a) {
        return new NewsDto(
                a.getId(),
                a.getTitle(),
                a.getBody(),
                a.getSummaryTr(),
                a.getUrl(),
                a.getSource(),
                a.getCategories(),
                a.isDelistRelated(),
                a.getPublishedAt()
        );
    }

    private static String truncate(String s, int max) {
        if (s == null) return null;
        return s.length() <= max ? s : s.substring(0, max);
    }
}
