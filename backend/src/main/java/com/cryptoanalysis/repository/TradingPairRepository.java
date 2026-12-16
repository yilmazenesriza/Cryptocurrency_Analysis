package com.cryptoanalysis.repository;

import com.cryptoanalysis.entity.TradingPair;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

import java.util.List;

public interface TradingPairRepository extends JpaRepository<TradingPair, String> {

    @Query("SELECT t FROM TradingPair t WHERE t.tradingEnabled = true ORDER BY ABS(COALESCE(t.priceChangePercent, 0)) DESC")
    List<TradingPair> findAllActiveOrderedByAbsChange();

    List<TradingPair> findByTradingEnabledTrueOrderByQuoteVolumeDesc();
}
