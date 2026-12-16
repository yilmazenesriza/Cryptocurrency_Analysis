package com.cryptoanalysis.entity;

import jakarta.persistence.*;
import java.time.Instant;

@Entity
@Table(name = "news_articles", indexes = {
        @Index(name = "idx_news_published", columnList = "publishedAt"),
        @Index(name = "idx_news_external_id", columnList = "externalId", unique = true)
})
public class NewsArticle {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false, unique = true, length = 512)
    private String externalId;

    @Column(nullable = false, length = 512)
    private String title;

    @Column(columnDefinition = "TEXT")
    private String body;

    @Column(columnDefinition = "TEXT")
    private String summaryTr;

    @Column(length = 1024)
    private String url;

    @Column(length = 256)
    private String source;

    @Column(length = 512)
    private String categories;

    @Column(nullable = false)
    private boolean delistRelated;

    @Column(nullable = false)
    private Instant publishedAt;

    @Column(nullable = false)
    private Instant fetchedAt;

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }
    public String getExternalId() { return externalId; }
    public void setExternalId(String externalId) { this.externalId = externalId; }
    public String getTitle() { return title; }
    public void setTitle(String title) { this.title = title; }
    public String getBody() { return body; }
    public void setBody(String body) { this.body = body; }
    public String getSummaryTr() { return summaryTr; }
    public void setSummaryTr(String summaryTr) { this.summaryTr = summaryTr; }
    public String getUrl() { return url; }
    public void setUrl(String url) { this.url = url; }
    public String getSource() { return source; }
    public void setSource(String source) { this.source = source; }
    public String getCategories() { return categories; }
    public void setCategories(String categories) { this.categories = categories; }
    public boolean isDelistRelated() { return delistRelated; }
    public void setDelistRelated(boolean delistRelated) { this.delistRelated = delistRelated; }
    public Instant getPublishedAt() { return publishedAt; }
    public void setPublishedAt(Instant publishedAt) { this.publishedAt = publishedAt; }
    public Instant getFetchedAt() { return fetchedAt; }
    public void setFetchedAt(Instant fetchedAt) { this.fetchedAt = fetchedAt; }
}
