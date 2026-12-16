package com.cryptoanalysis.client;

import com.cryptoanalysis.config.AppProperties;
import com.cryptoanalysis.dto.CandleDto;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.util.UriComponentsBuilder;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

@Component
public class BinanceTrClient {

    private static final Logger log = LoggerFactory.getLogger(BinanceTrClient.class);

    private final RestClient restClient;
    private final AppProperties props;
    private final ObjectMapper objectMapper;

    public BinanceTrClient(RestClient.Builder builder, AppProperties props, ObjectMapper objectMapper) {
        this.restClient = builder.build();
        this.props = props;
        this.objectMapper = objectMapper;
    }

    public List<SymbolInfo> fetchSymbols() {
        String url = props.binanceTrBaseUrl() + "/open/v1/common/symbols";
        try {
            String body = restClient.get().uri(url).retrieve().body(String.class);
            JsonNode root = objectMapper.readTree(body);
            JsonNode list = root.path("data").path("list");
            List<SymbolInfo> result = new ArrayList<>();
            if (list.isArray()) {
                for (JsonNode node : list) {
                    String symbol = node.path("symbol").asText();
                    if (symbol == null || symbol.isBlank()) continue;
                    result.add(new SymbolInfo(
                            symbol,
                            toMarketSymbol(symbol),
                            node.path("baseAsset").asText(),
                            node.path("quoteAsset").asText(),
                            node.path("type").asInt(1),
                            true
                    ));
                }
            }
            return result;
        } catch (Exception e) {
            log.error("Failed to fetch Binance TR symbols: {}", e.getMessage());
            return List.of();
        }
    }

    public Map<String, Ticker24h> fetchAllTickers() {
        String url = props.binanceMeBaseUrl() + "/api/v3/ticker/24hr";
        Map<String, Ticker24h> map = new HashMap<>();
        try {
            String body = restClient.get().uri(url).retrieve().body(String.class);
            JsonNode arr = objectMapper.readTree(body);
            if (arr.isArray()) {
                for (JsonNode n : arr) {
                    String marketSymbol = n.path("symbol").asText();
                    map.put(marketSymbol, new Ticker24h(
                            marketSymbol,
                            parseD(n, "lastPrice"),
                            parseD(n, "priceChange"),
                            parseD(n, "priceChangePercent"),
                            parseD(n, "highPrice"),
                            parseD(n, "lowPrice"),
                            parseD(n, "volume"),
                            parseD(n, "quoteVolume")
                    ));
                }
            }
        } catch (Exception e) {
            log.error("Failed to fetch tickers: {}", e.getMessage());
        }
        return map;
    }

    public Ticker24h fetchTicker(String marketSymbol) {
        String url = UriComponentsBuilder
                .fromUriString(props.binanceMeBaseUrl() + "/api/v3/ticker/24hr")
                .queryParam("symbol", marketSymbol)
                .toUriString();
        try {
            String body = restClient.get().uri(url).retrieve().body(String.class);
            JsonNode n = objectMapper.readTree(body);
            return new Ticker24h(
                    marketSymbol,
                    parseD(n, "lastPrice"),
                    parseD(n, "priceChange"),
                    parseD(n, "priceChangePercent"),
                    parseD(n, "highPrice"),
                    parseD(n, "lowPrice"),
                    parseD(n, "volume"),
                    parseD(n, "quoteVolume")
            );
        } catch (Exception e) {
            log.warn("Ticker fetch failed for {}: {}", marketSymbol, e.getMessage());
            return null;
        }
    }

    public List<CandleDto> fetchKlines(String marketSymbol, String interval, int limit) {
        String url = UriComponentsBuilder
                .fromUriString(props.binanceMeBaseUrl() + "/api/v3/klines")
                .queryParam("symbol", marketSymbol)
                .queryParam("interval", interval)
                .queryParam("limit", limit)
                .toUriString();
        List<CandleDto> candles = new ArrayList<>();
        try {
            String body = restClient.get().uri(url).retrieve().body(String.class);
            JsonNode arr = objectMapper.readTree(body);
            // Some Binance TR endpoints wrap in {code,data}; others return raw array
            if (arr.isObject() && arr.has("data")) {
                arr = arr.get("data");
            }
            if (arr.isArray()) {
                for (JsonNode row : arr) {
                    candles.add(new CandleDto(
                            row.get(0).asLong() / 1000L,
                            row.get(1).asDouble(),
                            row.get(2).asDouble(),
                            row.get(3).asDouble(),
                            row.get(4).asDouble(),
                            row.get(5).asDouble()
                    ));
                }
            }
        } catch (Exception e) {
            log.warn("Klines failed for {} {}: {}", marketSymbol, interval, e.getMessage());
            // Fallback to v1 endpoint used in Binance TR docs
            candles = fetchKlinesV1(marketSymbol, interval, limit);
        }
        return candles;
    }

    private List<CandleDto> fetchKlinesV1(String marketSymbol, String interval, int limit) {
        String url = UriComponentsBuilder
                .fromUriString(props.binanceMeBaseUrl() + "/api/v1/klines")
                .queryParam("symbol", marketSymbol)
                .queryParam("interval", interval)
                .queryParam("limit", limit)
                .toUriString();
        List<CandleDto> candles = new ArrayList<>();
        try {
            String body = restClient.get().uri(url).retrieve().body(String.class);
            JsonNode root = objectMapper.readTree(body);
            JsonNode arr = root.has("data") ? root.get("data") : root;
            if (arr.isArray()) {
                for (JsonNode row : arr) {
                    candles.add(new CandleDto(
                            row.get(0).asLong() / 1000L,
                            row.get(1).asDouble(),
                            row.get(2).asDouble(),
                            row.get(3).asDouble(),
                            row.get(4).asDouble(),
                            row.get(5).asDouble()
                    ));
                }
            }
        } catch (Exception e) {
            log.error("Klines v1 also failed for {}: {}", marketSymbol, e.getMessage());
        }
        return candles;
    }

    public static String toMarketSymbol(String trSymbol) {
        return trSymbol == null ? "" : trSymbol.replace("_", "");
    }

    private static double parseD(JsonNode n, String field) {
        try {
            return Double.parseDouble(n.path(field).asText("0"));
        } catch (Exception e) {
            return 0d;
        }
    }

    public record SymbolInfo(
            String symbol,
            String marketSymbol,
            String baseAsset,
            String quoteAsset,
            int type,
            boolean trading
    ) {}

    public record Ticker24h(
            String marketSymbol,
            double lastPrice,
            double priceChange,
            double priceChangePercent,
            double highPrice,
            double lowPrice,
            double volume,
            double quoteVolume
    ) {}
}
