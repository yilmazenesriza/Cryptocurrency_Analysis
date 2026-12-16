package com.cryptoanalysis.controller;

import com.cryptoanalysis.dto.NewsDto;
import com.cryptoanalysis.service.NewsService;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/news")
public class NewsController {

    private final NewsService newsService;

    public NewsController(NewsService newsService) {
        this.newsService = newsService;
    }

    @GetMapping
    public List<NewsDto> list(
            @RequestParam(defaultValue = "false") boolean delistOnly,
            @RequestParam(defaultValue = "50") int limit
    ) {
        return newsService.list(delistOnly, Math.min(limit, 200));
    }

    @PostMapping("/refresh")
    public Map<String, Object> refresh() {
        int saved = newsService.refreshNews();
        return Map.of("saved", saved);
    }

    @DeleteMapping("/{id}")
    public Map<String, Object> deleteOne(@PathVariable Long id) {
        boolean removed = newsService.deleteById(id);
        return Map.of("ok", removed, "deleted", removed ? 1 : 0);
    }

    @DeleteMapping
    public Map<String, Object> deleteAll() {
        return Map.of("ok", true, "deleted", newsService.deleteAll());
    }
}
