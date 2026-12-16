package com.cryptoanalysis.controller;

import com.cryptoanalysis.dto.SignalDto;
import com.cryptoanalysis.service.SignalService;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/notifications")
public class SignalController {

    private final SignalService signalService;

    public SignalController(SignalService signalService) {
        this.signalService = signalService;
    }

    @GetMapping
    public List<SignalDto> list(
            @RequestParam(required = false) String side,
            @RequestParam(defaultValue = "50") int limit
    ) {
        return signalService.list(side, Math.min(limit, 200));
    }

    @GetMapping("/unread-count")
    public Map<String, Long> unreadCount() {
        return Map.of("count", signalService.unreadCount());
    }

    @PostMapping("/{id}/read")
    public Map<String, Boolean> markRead(@PathVariable Long id) {
        signalService.markRead(id);
        return Map.of("ok", true);
    }

    @DeleteMapping("/{id}")
    public Map<String, Object> deleteOne(@PathVariable Long id) {
        boolean removed = signalService.deleteById(id);
        return Map.of("ok", removed, "deleted", removed ? 1 : 0);
    }

    @DeleteMapping
    public Map<String, Object> deleteAll() {
        return Map.of("ok", true, "deleted", signalService.deleteAll());
    }

    @PostMapping("/scan")
    public Map<String, Object> scan() {
        return Map.of("created", signalService.scanOpportunities());
    }
}
