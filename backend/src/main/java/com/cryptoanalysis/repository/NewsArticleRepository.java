package com.cryptoanalysis.repository;

import com.cryptoanalysis.entity.NewsArticle;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface NewsArticleRepository extends JpaRepository<NewsArticle, Long> {
    Optional<NewsArticle> findByExternalId(String externalId);
    List<NewsArticle> findAllByOrderByPublishedAtDesc(Pageable pageable);
    List<NewsArticle> findByDelistRelatedTrueOrderByPublishedAtDesc(Pageable pageable);
    List<NewsArticle> findByTitleContainingIgnoreCaseOrBodyContainingIgnoreCaseOrderByPublishedAtDesc(
            String title, String body, Pageable pageable);
}
