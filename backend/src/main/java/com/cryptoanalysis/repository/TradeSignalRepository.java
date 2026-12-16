package com.cryptoanalysis.repository;

import com.cryptoanalysis.entity.TradeSignal;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

public interface TradeSignalRepository extends JpaRepository<TradeSignal, Long> {
    List<TradeSignal> findAllByOrderByCreatedAtDesc(Pageable pageable);
    List<TradeSignal> findBySideOrderByCreatedAtDesc(String side, Pageable pageable);
    Optional<TradeSignal> findFirstBySymbolAndSignalTypeAndCreatedAtAfter(
            String symbol, String signalType, Instant after);
    long countByReadFlagFalse();
}
