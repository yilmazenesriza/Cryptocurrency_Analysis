package com.cryptoanalysis.client;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;

import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Instant;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

@Component
public class NewsApiClient {

    private static final Logger log = LoggerFactory.getLogger(NewsApiClient.class);

    private static final List<RssSource> RSS_SOURCES = List.of(
            new RssSource("CoinTelegraph", "https://cointelegraph.com/rss"),
            new RssSource("CoinDesk", "https://www.coindesk.com/arc/outboundfeeds/rss/"),
            new RssSource("Bitcoin Magazine", "https://bitcoinmagazine.com/.rss/full/"),
            new RssSource("Decrypt", "https://decrypt.co/feed"),
            new RssSource("The Block", "https://www.theblock.co/rss.xml")
    );

    private static final Pattern ITEM = Pattern.compile("<item>([\\s\\S]*?)</item>", Pattern.CASE_INSENSITIVE);
    private static final Pattern TITLE = Pattern.compile("<title><!\\[CDATA\\[(.*?)]]></title>|<title>(.*?)</title>", Pattern.CASE_INSENSITIVE);
    private static final Pattern LINK = Pattern.compile("<link><!\\[CDATA\\[(.*?)]]></link>|<link>(.*?)</link>", Pattern.CASE_INSENSITIVE);
    private static final Pattern DESC = Pattern.compile("<description><!\\[CDATA\\[(.*?)]]></description>|<description>(.*?)</description>", Pattern.CASE_INSENSITIVE);
    private static final Pattern PUB = Pattern.compile("<pubDate>(.*?)</pubDate>", Pattern.CASE_INSENSITIVE);
    private static final Pattern GUID = Pattern.compile("<guid[^>]*><!\\[CDATA\\[(.*?)]]></guid>|<guid[^>]*>(.*?)</guid>", Pattern.CASE_INSENSITIVE);
    private static final Pattern TAGS = Pattern.compile("<[^>]+>");
    private static final Pattern ISO_DATE = Pattern.compile("(\\d{4}-\\d{2}-\\d{2})");

    private final RestClient restClient;
    private final ObjectMapper objectMapper;

    public NewsApiClient(RestClient.Builder builder, ObjectMapper objectMapper) {
        this.restClient = builder.build();
        this.objectMapper = objectMapper;
    }

    public List<RawNews> fetchCryptoNews() {
        Map<String, RawNews> unique = new LinkedHashMap<>();
        for (RssSource source : RSS_SOURCES) {
            for (RawNews item : fetchRss(source)) {
                unique.putIfAbsent(item.externalId(), item);
            }
        }
        for (RawNews item : fetchBinanceAnnouncements()) {
            unique.putIfAbsent(item.externalId(), item);
        }
        return new ArrayList<>(unique.values());
    }

    private List<RawNews> fetchRss(RssSource source) {
        List<RawNews> list = new ArrayList<>();
        try {
            String xml = restClient.get()
                    .uri(source.url())
                    .header("User-Agent", "CryptoPulseTR/1.0")
                    .retrieve()
                    .body(String.class);
            if (xml == null || xml.isBlank()) return list;

            Matcher items = ITEM.matcher(xml);
            while (items.find()) {
                String block = items.group(1);
                String title = first(TITLE, block);
                String link = first(LINK, block);
                String desc = stripHtml(first(DESC, block));
                String guid = first(GUID, block);
                Instant published = parsePubDate(first(PUB, block));
                if (title == null || title.isBlank()) continue;

                String externalId = "rss-" + stableId(guid != null ? guid : (link + "|" + title));
                list.add(new RawNews(
                        externalId,
                        decode(title),
                        desc,
                        link == null ? "" : link.trim(),
                        source.name(),
                        "RSS",
                        isDelistRelated(title, desc, ""),
                        published
                ));
            }
            log.info("RSS {} fetched {} items", source.name(), list.size());
        } catch (Exception e) {
            log.warn("RSS {} failed: {}", source.name(), e.getMessage());
        }
        return list;
    }

    private List<RawNews> fetchBinanceAnnouncements() {
        List<RawNews> list = new ArrayList<>();
        // Public catalog used by Binance announcement center (often includes delist notices)
        String url = "https://www.binance.com/bapi/composite/v1/public/cms/article/catalog/list/query"
                + "?catalogId=161&pageNo=1&pageSize=20";
        try {
            String body = restClient.get()
                    .uri(url)
                    .header("User-Agent", "CryptoPulseTR/1.0")
                    .retrieve()
                    .body(String.class);
            JsonNode articles = objectMapper.readTree(body).path("data").path("articles");
            if (articles.isArray()) {
                int index = 0;
                for (JsonNode n : articles) {
                    String title = n.path("title").asText("");
                    String code = n.path("code").asText(n.path("id").asText(""));
                    // Catalog list usually lacks publishDate — detail endpoint has the real one
                    Instant published = fetchBinanceArticlePublishDate(code);
                    if (published == null) {
                        long release = n.path("releaseDate").asLong(0);
                        if (release == 0) release = n.path("publishDate").asLong(0);
                        published = toInstant(release);
                    }
                    // Title dates are often event dates (delist day), not publish time — last resort only
                    if (published == null) {
                        published = parseDateFromText(title);
                    }
                    if (published == null) {
                        published = Instant.now().minusSeconds(index * 3600L);
                    }
                    String articleUrl = "https://www.binance.com/en/support/announcement/" + code;
                    list.add(new RawNews(
                            "bn-" + code,
                            title,
                            title,
                            articleUrl,
                            "Binance Announcements",
                            "Exchange",
                            isDelistRelated(title, title, "delist"),
                            published
                    ));
                    index++;
                }
            }
            log.info("Binance announcements fetched {}", list.size());
        } catch (Exception e) {
            log.warn("Binance announcements failed: {}", e.getMessage());
        }
        return list;
    }

    private Instant fetchBinanceArticlePublishDate(String code) {
        if (code == null || code.isBlank()) return null;
        String detailUrl = "https://www.binance.com/bapi/composite/v1/public/cms/article/detail/query?articleCode="
                + code;
        try {
            String body = restClient.get()
                    .uri(detailUrl)
                    .header("User-Agent", "CryptoPulseTR/1.0")
                    .retrieve()
                    .body(String.class);
            JsonNode data = objectMapper.readTree(body).path("data");
            long publishDate = data.path("publishDate").asLong(0);
            Instant instant = toInstant(publishDate);
            if (instant != null) return instant;
            return toInstant(data.path("releaseDate").asLong(0));
        } catch (Exception e) {
            log.debug("Binance article detail failed for {}: {}", code, e.getMessage());
            return null;
        }
    }

    private static Instant toInstant(long epoch) {
        if (epoch > 1_000_000_000_000L) return Instant.ofEpochMilli(epoch);
        if (epoch > 1_000_000_000L) return Instant.ofEpochSecond(epoch);
        return null;
    }

    public static boolean isDelistRelated(String title, String body, String categories) {
        String text = ((title == null ? "" : title) + " " + (body == null ? "" : body) + " " + (categories == null ? "" : categories))
                .toLowerCase(Locale.ROOT);
        return text.contains("delist")
                || text.contains("delisting")
                || text.contains("removed from")
                || text.contains("will remove")
                || text.contains("trading suspension")
                || text.contains("suspend trading")
                || text.contains("listeden çık")
                || text.contains("işlemden kaldır")
                || text.contains("deliste")
                || text.contains("removal of");
    }

    private static String stableId(String raw) {
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256")
                    .digest(raw.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(digest).substring(0, 24);
        } catch (Exception e) {
            return Integer.toHexString(raw.hashCode());
        }
    }

    private static String first(Pattern pattern, String text) {
        Matcher m = pattern.matcher(text);
        if (!m.find()) return null;
        for (int i = 1; i <= m.groupCount(); i++) {
            if (m.group(i) != null && !m.group(i).isBlank()) return m.group(i).trim();
        }
        return null;
    }

    private static String stripHtml(String s) {
        if (s == null) return "";
        return TAGS.matcher(decode(s)).replaceAll(" ").replaceAll("\\s+", " ").trim();
    }

    private static String decode(String s) {
        if (s == null) return "";
        try {
            return URLDecoder.decode(s.replace("&amp;", "&").replace("&lt;", "<").replace("&gt;", ">")
                    .replace("&quot;", "\"").replace("&#39;", "'"), StandardCharsets.UTF_8);
        } catch (Exception e) {
            return s;
        }
    }

    private static Instant parsePubDate(String raw) {
        if (raw == null || raw.isBlank()) return Instant.now();
        try {
            return ZonedDateTime.parse(raw.trim(), DateTimeFormatter.RFC_1123_DATE_TIME).toInstant();
        } catch (Exception e) {
            Instant fromText = parseDateFromText(raw);
            return fromText != null ? fromText : Instant.now();
        }
    }

    public static Instant parseDateFromText(String text) {
        if (text == null) return null;
        Matcher m = ISO_DATE.matcher(text);
        if (!m.find()) return null;
        try {
            return Instant.parse(m.group(1) + "T12:00:00Z");
        } catch (Exception e) {
            return null;
        }
    }

    private record RssSource(String name, String url) {}

    public record RawNews(
            String externalId,
            String title,
            String body,
            String url,
            String source,
            String categories,
            boolean delistRelated,
            Instant publishedAt
    ) {}
}
