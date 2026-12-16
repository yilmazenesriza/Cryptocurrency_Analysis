# CryptoPulse TR

Cryptocurrency market analysis dashboard for Binance TR: live market data, rule-based technical analysis, crypto news aggregation, and BUY / WATCH / SELL signal notifications.

![Java 21](https://img.shields.io/badge/Java-21-007396?logo=openjdk&logoColor=white)
![Spring Boot 3.4.1](https://img.shields.io/badge/Spring_Boot-3.4.1-6DB33F?logo=springboot&logoColor=white)
![React 18](https://img.shields.io/badge/React-18-61DAFB?logo=react&logoColor=black)
![Vite 6](https://img.shields.io/badge/Vite-6-646CFF?logo=vite&logoColor=white)
![PostgreSQL 16](https://img.shields.io/badge/PostgreSQL-16-4169E1?logo=postgresql&logoColor=white)
![Docker Compose](https://img.shields.io/badge/Docker-Compose-2496ED?logo=docker&logoColor=white)

> **Disclaimer:** This project is for educational and informational purposes only. It does not provide financial or investment advice. Signals are produced by simple rule-based heuristics and must not be used as the sole basis for trading decisions.

## Table of Contents

1. [Project Overview](#1-project-overview)
2. [Technologies & Tools](#2-technologies--tools)
3. [Features](#3-features)
4. [Architecture](#4-architecture)
5. [Project Structure](#5-project-structure)
6. [Installation & Setup](#6-installation--setup)
7. [Configuration](#7-configuration)
8. [Running the Application](#8-running-the-application)
9. [API Documentation](#9-api-documentation)
10. [Screenshots / Demo](#10-screenshots--demo)
11. [Future Improvements](#11-future-improvements)
12. [License](#12-license)

## 1. Project Overview

CryptoPulse TR is a full-stack web application that helps users follow the **Binance TR** market (primarily `TRY` and `USDT` quoted pairs). It consolidates three information sources into one interface:

- **Market data**: trading pairs, 24-hour statistics, and candlestick charts.
- **Technical analysis**: RSI, SMA, EMA, MACD, and volume-based indicators evaluated on candle data.
- **News**: crypto headlines from RSS feeds and Binance announcements, including detection of delisting-related notices.

### Problem it solves

Following many pairs manually across charts, indicators, and news feeds is time-consuming. CryptoPulse TR scans the market on a schedule (and on demand), applies a fixed set of indicator rules, correlates results with recent news, and surfaces actionable notifications (BUY / WATCH / SELL) with a short explanation, a mini chart snapshot, and a conservative position-size hint.

### Key characteristics

- Spring Boot REST backend with scheduled data ingestion and PostgreSQL persistence.
- React single-page application with candlestick charts (TradingView Lightweight Charts).
- Fully containerized with Docker Compose (database, backend, frontend served by Nginx).
- The user interface and generated analysis text are in **Turkish**. This README and the source code are in English.

## 2. Technologies & Tools

| Category | Technology | Notes |
|---|---|---|
| Backend language | Java 21 | Set via `java.version` in `backend/pom.xml` |
| Backend framework | Spring Boot 3.4.1 | `spring-boot-starter-web`, `-data-jpa`, `-validation` |
| Persistence | Spring Data JPA / Hibernate | Schema managed with `ddl-auto: update` |
| Database | PostgreSQL 16 | `postgres:16-alpine` image; JDBC driver `org.postgresql` |
| HTTP client | Spring `RestClient` | Calls to Binance TR / Binance / RSS / translation endpoints |
| Build tool (backend) | Apache Maven 3.9 | Maven wrapper is not included |
| Frontend framework | React 18.3 | Functional components and hooks |
| Frontend routing | React Router 6 | Client-side routing |
| Charts | Lightweight Charts 4.2 | Candlestick and volume series |
| Frontend tooling | Vite 6, `@vitejs/plugin-react` | Dev server on port 5173 with `/api` proxy |
| Web server | Nginx 1.27 (Alpine) | Serves the SPA and reverse-proxies `/api/` to the backend |
| Containerization | Docker, Docker Compose | Multi-stage builds for backend and frontend |
| Other | Lombok (declared, optional) | Declared in `pom.xml`; no Lombok annotations are used in the current sources |

## 3. Features

### Markets

- Lists Binance TR trading pairs with price, 24h change, high/low, and volume.
- Filter by quote asset (default `TRY`), text search, and "favorites only".
- Sorting: change, volume, price, name, absolute change, gainers/losers.
- Candlestick chart with volume histogram; intervals `1m`, `5m`, `15m`, `1h`, `4h`, `1d`; auto-refresh while a pair is selected.
- On-demand technical analysis card per pair (RSI, SMA9/21, EMA12/26, MACD, volume spike, trend label, textual summary).
- Favorites persisted in the browser (`localStorage`).

### Auto Analysis (`/oto-analiz`)

- Scans multiple pairs in parallel and returns ranked opportunities.
- Scan modes: `all`, `favorites`, and `buy` (buy-focused with ticker and candle pre-filters).
- Interval selection (default `4h`, optional `1h`); the UI marks short intervals as noisy.
- Results include a score label, confirmation / cancellation thresholds, and suggested buy/sell percentages.
- Last result is cached in the browser.

### News (`/haberler`)

- Aggregates RSS feeds from CoinTelegraph, CoinDesk, Bitcoin Magazine, Decrypt, and The Block, plus Binance announcements.
- Keyword-based detection of delisting / removal / trading-suspension news.
- Turkish summaries (keyword-based classification plus a snippet translation via the public MyMemory API; falls back to a heuristic title summary).
- De-duplication by stable external ID; manual refresh and deletion (single or all).

### Notifications (`/bildirimler`)

- Server-side signal scan over the top 40 `TRY` / `USDT` pairs by quote volume (4h candles) plus news-driven signals.
- Signal sides: `BUY`, `WATCH`, `SELL`. Signal types include `BULLISH_CROSSOVER`, `OVERSOLD_REVERSAL`, `OVERSOLD_WATCH`, `BUY_WATCH`, `STRONG_SELL`, `RSI_MOMENTUM_LOSS`, `BEARISH_DIVERGENCE`, `BEARISH_CROSS_WATCH`, `OVERBOUGHT_WARNING`, `CRASH_RISK`, and `NEWS_DELIST` (news-based `WATCH` types are also generated).
- Guards against false signals: SMA crossover minimum separation (0.25%), SMA dead zone (0.3%), volume spike threshold (1.5x the 20-bar average), and a crash guard (24h change of -20% or worse never yields `BUY`).
- Special context notes for TRY pairs and gold-linked assets (`XAUT`, `PAXG`).
- Each signal stores a 48-candle chart snapshot, related news (when found), and allocation hints.
- Read / unread tracking, filtering by side, deletion (single or all), and an unread badge in the navigation bar.
- Duplicate suppression for recently created signals of the same pair and type.

### Tasks (`/task`)

Browser-side scheduler that runs while the application tab is open:

- Periodic news refresh, notification scan, and auto analysis (interval 1-180 minutes, auto analysis on favorites or all pairs).
- Optional sound alert (Web Audio API) and browser notifications (Notifications API).
- Local alert log (last 80 entries) and persisted task settings.

### Backend data pipeline

- Initial bootstrap on startup (markets, news, delayed signal scan).
- Scheduled refresh: markets every 60 s, news every 15 min, signals every 10 min (configurable).

## 4. Architecture

The system follows a layered Spring Boot architecture behind an Nginx reverse proxy. All data persists in PostgreSQL; live candles are fetched from the exchange on demand and are not stored.

```mermaid
flowchart LR
    User([Browser]) --> Nginx

    subgraph Frontend["Frontend container (Nginx)"]
        Nginx["Nginx<br/>static SPA + /api proxy"]
        SPA["React SPA<br/>(Vite build)"]
        Nginx --- SPA
    end

    Nginx -->|"/api/*"| Controllers

    subgraph Backend["Backend container (Spring Boot)"]
        Controllers["Controllers<br/>Market / News / Notifications / Health"]
        Services["Services<br/>Market, News, Signal,<br/>TechnicalAnalysis, AnalysisCardBuilder,<br/>TurkishSummary"]
        Scheduler["DataScheduler<br/>@Scheduled jobs"]
        Clients["Clients<br/>BinanceTrClient, NewsApiClient"]
        Repos["Spring Data JPA<br/>Repositories"]
        Controllers --> Services
        Scheduler --> Services
        Services --> Clients
        Services --> Repos
    end

    Repos --> DB[("PostgreSQL 16")]
    Clients --> Binance["Binance TR / Binance APIs"]
    Clients --> RSS["RSS feeds +<br/>Binance announcements"]
    Services --> MyMemory["MyMemory translation API"]
```

### Layers

| Layer | Package / location | Responsibility |
|---|---|---|
| Controller | `controller` | REST endpoints under `/api` |
| Service | `service` | Business logic: market sync, indicators, signal generation, news ingestion, text summaries |
| Client | `client` | Outbound HTTP integrations (Binance TR, Binance, RSS feeds) |
| Repository | `repository` | Spring Data JPA repositories |
| Entity | `entity` | JPA entities: `TradingPair`, `NewsArticle`, `TradeSignal` |
| DTO | `dto` | Java records used as API payloads |
| Scheduler | `scheduler` | Startup bootstrap and periodic refresh jobs |
| Config | `config` | Typed properties (`app.*`), `RestClient` bean, CORS |

### Data flow

1. `DataScheduler` triggers market, news, and signal refresh jobs.
2. `BinanceTrClient` loads the symbol list from Binance TR and 24h tickers/klines from the Binance market data host; `NewsApiClient` loads RSS items and Binance announcements.
3. `TechnicalAnalysisService` computes indicators; `SignalService` and `AnalysisCardBuilder` turn them into signals and cards.
4. Results are stored in PostgreSQL and served to the React SPA through the REST API.

## 5. Project Structure

```text
Cryptocurrency_Analysis/
├── backend/
│   ├── Dockerfile                      # Multi-stage build (Maven -> JRE 21 Alpine)
│   ├── pom.xml
│   └── src/main/
│       ├── java/com/cryptoanalysis/
│       │   ├── CryptoAnalysisApplication.java
│       │   ├── client/                 # BinanceTrClient, NewsApiClient
│       │   ├── config/                 # AppProperties, WebConfig (RestClient, CORS)
│       │   ├── controller/             # Health, Market, News, Signal (notifications)
│       │   ├── dto/                    # API record types
│       │   ├── entity/                 # TradingPair, NewsArticle, TradeSignal
│       │   ├── repository/             # JPA repositories
│       │   ├── scheduler/              # DataScheduler
│       │   ├── service/                # MarketService, NewsService, SignalService,
│       │   │                           # TechnicalAnalysisService, AnalysisCardBuilder,
│       │   │                           # TurkishSummaryService, AssetHints
│       │   └── util/                   # TrFmt (Turkish number formatting)
│       └── resources/application.yml
├── frontend/
│   ├── Dockerfile                      # Nginx image using a pre-built ./dist
│   ├── Dockerfile.build                # Multi-stage build (Node 22 -> Nginx); used by Compose
│   ├── nginx.conf                      # SPA fallback + /api reverse proxy
│   ├── index.html
│   ├── vite.config.js                  # Dev server (5173) with /api proxy to :8080
│   ├── package.json
│   ├── public/
│   └── src/
│       ├── App.jsx, main.jsx           # Routing and layout
│       ├── components/                 # CandleChart, AllocationPanel, Pagination
│       ├── pages/                      # Markets, AutoAnalysis, News, Notifications, Tasks
│       ├── hooks/                      # useFavorites, useTaskScheduler
│       ├── services/                   # api client, alerts, task settings, cache
│       ├── constants/, utils/, styles/
├── docker-compose.yml                  # db + backend + frontend
├── start.ps1 / start.sh                # Optional helper: build frontend locally, then Compose
├── .dockerignore
├── .gitignore
└── README.md
```

> Build artifacts (`backend/target/`, `frontend/dist/`, `frontend/node_modules/`) are generated locally and excluded via `.gitignore`.

## 6. Installation & Setup

### Prerequisites

| Requirement | Version | Needed for |
|---|---|---|
| Docker + Docker Compose v2 | Recent | Docker-based setup (recommended) |
| JDK | 21 or newer | Local backend development |
| Apache Maven | 3.9+ | Local backend development |
| Node.js | 22 recommended (the frontend Docker build uses `node:22-alpine`) | Local frontend development |
| PostgreSQL | 16 | Local backend development without Docker |

Outbound internet access is required (Binance endpoints, RSS feeds, and the translation API). Binance TR / Binance endpoints may be restricted in some regions; this has not been verified here.

### Clone

```bash
git clone <your-repository-url>
cd Cryptocurrency_Analysis
```

### Option A: Docker Compose (recommended)

No local Java or Node installation is required. Dependencies are installed during the image build.

```bash
docker compose up --build
```

### Option B: Local development

1. Start a PostgreSQL 16 instance matching the defaults in [Configuration](#7-configuration). For example, using Docker:

   ```bash
   docker run -d --name cryptopulse-db -p 5432:5432 \
     -e POSTGRES_DB=cryptoanalysis -e POSTGRES_USER=crypto -e POSTGRES_PASSWORD=crypto \
     postgres:16-alpine
   ```

2. Install frontend dependencies:

   ```bash
   cd frontend
   npm ci
   ```

## 7. Configuration

Configuration is read from `backend/src/main/resources/application.yml`, with the following environment variables as overrides. There are no API keys or secrets required by the application. The project does not ship a `.env` file and Docker Compose does not read one; the values below are set in `docker-compose.yml`.

| Variable | Default | Description |
|---|---|---|
| `SPRING_DATASOURCE_URL` | `jdbc:postgresql://localhost:5432/cryptoanalysis` | JDBC URL (Compose sets `jdbc:postgresql://db:5432/cryptoanalysis`) |
| `SPRING_DATASOURCE_USERNAME` | `crypto` | Database user |
| `SPRING_DATASOURCE_PASSWORD` | `crypto` | Database password |
| `BINANCE_TR_BASE_URL` | `https://www.binance.tr` | Binance TR base URL (symbol list) |
| `BINANCE_ME_BASE_URL` | `https://api.binance.me` | Market data base URL (tickers, klines) |

Refresh intervals are defined under `app.*` in `application.yml` (milliseconds):

| Property | Default | Description |
|---|---|---|
| `app.market-refresh-ms` | `60000` | Market refresh interval |
| `app.news-refresh-ms` | `900000` | News refresh interval |
| `app.signal-refresh-ms` | `600000` | Signal scan interval |

They can be overridden with standard Spring Boot mechanisms, e.g. `APP_MARKET_REFRESH_MS=30000`.

Example for running the backend locally (placeholders only; adjust to your environment):

```bash
# Linux / macOS
export SPRING_DATASOURCE_URL=jdbc:postgresql://localhost:5432/cryptoanalysis
export SPRING_DATASOURCE_USERNAME=crypto
export SPRING_DATASOURCE_PASSWORD=change-me
```

```powershell
# Windows PowerShell
$env:SPRING_DATASOURCE_URL = "jdbc:postgresql://localhost:5432/cryptoanalysis"
$env:SPRING_DATASOURCE_USERNAME = "crypto"
$env:SPRING_DATASOURCE_PASSWORD = "change-me"
```

> The Compose file uses the development credentials `crypto` / `crypto`. Change them before exposing the stack outside a local machine. The PostgreSQL port is not published by Compose.

## 8. Running the Application

### Docker Compose

```bash
docker compose up --build
```

| Service | URL |
|---|---|
| Web UI | http://localhost:3000 |
| Backend API | http://localhost:8080/api |
| Health check | http://localhost:8080/api/health |

Stop the stack (add `-v` to also remove the database volume):

```bash
docker compose down
```

The helper scripts `start.ps1` (Windows) and `start.sh` (Linux/macOS) additionally build the frontend locally with npm before starting Compose. They are optional because Compose already builds the frontend from source via `frontend/Dockerfile.build`.

### Local development

Backend (requires PostgreSQL from [Installation & Setup](#6-installation--setup)):

```bash
cd backend
mvn spring-boot:run
```

Frontend (in a second terminal; Vite proxies `/api` to `http://localhost:8080`):

```bash
cd frontend
npm run dev
```

Open http://localhost:5173.

### Build only

```bash
# Backend JAR -> backend/target/crypto-analysis-1.0.0.jar
cd backend && mvn -B -DskipTests package

# Frontend static bundle -> frontend/dist
cd frontend && npm run build
```

> On first start the backend loads markets and news, and runs the first signal scan after a short delay, so the UI may be empty for the first minute.

## 9. API Documentation

Base path: `/api`. All endpoints return JSON. Through Docker Compose the API is reachable both directly (`http://localhost:8080/api`) and via the web UI proxy (`http://localhost:3000/api`). There is no authentication. CORS allows all origins for `/api/**`.

### Health

| Method | Endpoint | Description |
|---|---|---|
| GET | `/api/health` | Liveness check |

```json
{ "status": "UP" }
```

### Markets

| Method | Endpoint | Description |
|---|---|---|
| GET | `/api/markets` | List active pairs |
| GET | `/api/markets/{symbol}` | Get one pair (`404` if not found) |
| GET | `/api/markets/{symbol}/candles` | Candlestick data |
| GET | `/api/markets/{symbol}/analysis` | Technical analysis for a pair |
| POST | `/api/markets/auto-scan` | Scan pairs for opportunities |
| POST | `/api/markets/refresh` | Force a market refresh |

**Query parameters**

| Endpoint | Parameter | Default | Description |
|---|---|---|---|
| `GET /api/markets` | `quote` | all | Quote asset filter, e.g. `TRY`, `USDT` |
| | `sort` | `change` | `change`, `change_asc`, `volume`, `price`, `price_asc`, `name`, `name_desc`, `abs_change`, `gainers`, `losers` |
| `GET .../candles` | `interval` | `15m` | Binance kline interval (e.g. `1m`, `5m`, `15m`, `1h`, `4h`, `1d`) |
| | `limit` | `200` | Capped at `1000` |
| `GET .../analysis` | `interval` | `4h` | Candle interval used for analysis (120 candles) |

`{symbol}` accepts the Binance TR symbol (e.g. `BTC_TRY`) or the market symbol (e.g. `BTCTRY`).

**Request: `POST /api/markets/auto-scan`** (body is optional; defaults to `all` / `TRY` / `4h` / `25`)

| Field | Type | Description |
|---|---|---|
| `mode` | string | `all`, `favorites`, or `buy` |
| `symbols` | string[] | Symbols to scan when `mode` is `favorites` |
| `quote` | string | Quote asset, default `TRY` |
| `interval` | string | Candle interval, default `4h` |
| `limit` | integer | Clamped to 5-30 (up to 80 for `favorites`) |

```bash
curl -X POST http://localhost:8080/api/markets/auto-scan \
  -H "Content-Type: application/json" \
  -d '{"mode":"all","quote":"TRY","interval":"4h","limit":10}'
```

**Response: `GET /api/markets/BTC_TRY`** (illustrative values)

```json
{
  "symbol": "BTC_TRY",
  "marketSymbol": "BTCTRY",
  "baseAsset": "BTC",
  "quoteAsset": "TRY",
  "lastPrice": 3000000.0,
  "priceChange": 15000.0,
  "priceChangePercent": 0.5,
  "highPrice": 3050000.0,
  "lowPrice": 2950000.0,
  "volume": 120.5,
  "quoteVolume": 360000000.0,
  "updatedAt": "2026-01-01T12:00:00Z"
}
```

**Response: `GET /api/markets/{symbol}/candles`** (`time` is Unix seconds)

```json
[
  { "time": 1767268800, "open": 2990000.0, "high": 3010000.0, "low": 2985000.0, "close": 3000000.0, "volume": 4.2 }
]
```

**Response: `GET /api/markets/{symbol}/analysis`** (fields)

`symbol`, `marketSymbol`, `interval`, `lastPrice`, `changePercent24h`, `rsi`, `sma9`, `sma21`, `ema12`, `ema26`, `macd`, `avgVolume20`, `lastVolume`, `volumeSpike`, `trend`, `summaryTr`, `signals[]`, `recentCandles[]`, `scoreLabel`, `confirmThreshold`, `cancelThreshold`.

**Response: `POST /api/markets/auto-scan`** (fields per item)

`symbol`, `marketSymbol`, `baseAsset`, `quoteAsset`, `side` (`BUY` / `WATCH` / `SELL`), `reason`, `summaryTr`, `lastPrice`, `changePercent24h`, `rsi`, `sma9`, `sma21`, `macd`, `trend`, `signals[]`, `interval`, `scoreLabel`, `confirmThreshold`, `cancelThreshold`, `suggestBuyPct`, `suggestSellPct`, `allocationHint`.

**Response: `POST /api/markets/refresh`**

```json
{ "pairs": 250 }
```

### News

| Method | Endpoint | Description |
|---|---|---|
| GET | `/api/news` | List news, newest first |
| POST | `/api/news/refresh` | Fetch feeds now; returns count of newly saved articles |
| DELETE | `/api/news/{id}` | Delete one article |
| DELETE | `/api/news` | Delete all articles |

| Parameter | Default | Description |
|---|---|---|
| `delistOnly` | `false` | Only delisting-related articles |
| `limit` | `50` | Capped at `200` |

```json
[
  {
    "id": 1,
    "title": "Example headline",
    "body": "Example description",
    "summaryTr": "...",
    "url": "https://example.com/article",
    "source": "CoinDesk",
    "categories": "RSS",
    "delistRelated": false,
    "publishedAt": "2026-01-01T12:00:00Z"
  }
]
```

Mutation responses: `{ "saved": 3 }` (refresh) and `{ "ok": true, "deleted": 1 }` (delete).

### Notifications (signals)

| Method | Endpoint | Description |
|---|---|---|
| GET | `/api/notifications` | List signals, newest first |
| GET | `/api/notifications/unread-count` | Number of unread signals |
| POST | `/api/notifications/{id}/read` | Mark a signal as read |
| POST | `/api/notifications/scan` | Run a signal scan now |
| DELETE | `/api/notifications/{id}` | Delete one signal |
| DELETE | `/api/notifications` | Delete all signals |

| Parameter | Default | Description |
|---|---|---|
| `side` | none | `BUY`, `WATCH`, or `SELL` |
| `limit` | `50` | Capped at `200` |

Signal fields: `id`, `symbol`, `marketSymbol`, `side`, `signalType`, `reason`, `summaryTr`, `analysisDetail`, `relatedNewsTitle`, `relatedNewsUrl`, `relatedNewsPublishedAt`, `priceAtSignal`, `changePercent24h`, `rsi`, `smaFast`, `smaSlow`, `chartSnapshot[]`, `createdAt`, `read`, `suggestBuyPct`, `suggestSellPct`, `allocationHint`.

Other responses: `{ "count": 2 }` (unread count), `{ "ok": true }` (mark read), `{ "created": 4 }` (scan).

## 10. Screenshots / Demo

Screenshots were captured from the running Docker Compose stack with live Binance TR data (the UI is in Turkish).

### Markets

![Markets page with candlestick chart](docs/screenshots/markets.png)

### Technical analysis card

![Technical analysis for a selected pair](docs/screenshots/markets-analysis.png)

### Auto Analysis

![Auto analysis scan results](docs/screenshots/auto-analysis.png)

### News

![Aggregated crypto news](docs/screenshots/news.png)

### Notifications

![BUY / WATCH / SELL notifications](docs/screenshots/notifications.png)

### Tasks

![Task scheduler settings](docs/screenshots/tasks.png)

## 11. Future Improvements

These items are based on gaps observed in the current codebase and are **not** implemented:

- **Automated tests**: the repository contains no unit or integration tests (the backend Docker build runs with `-DskipTests`).
- **Database migrations**: replace Hibernate `ddl-auto: update` with Flyway or Liquibase.
- **Security**: add authentication, restrict CORS origins, and move database credentials to a secrets manager; protect mutating endpoints (`refresh`, `scan`, `DELETE`).
- **API documentation**: publish an OpenAPI/Swagger specification.
- **Observability**: add Spring Boot Actuator, structured logging, and metrics.
- **Resilience**: add caching, rate limiting, and retry/back-off for upstream HTTP calls; consider a more robust RSS parser instead of regular expressions.
- **Persistence of user settings**: favorites and task settings currently live only in the browser's `localStorage`.
- **Internationalization**: the UI and generated analysis text are Turkish only.
- **Strategy validation**: add backtesting for the signal rules and make thresholds configurable.
- **CI/CD**: add a pipeline for build, test, and image publishing.

## 12. License

No license file is present in this repository, so all rights are reserved by default. If you intend to open-source the project, add a `LICENSE` file. A permissive license such as MIT or Apache-2.0 is a common choice for projects of this kind; the final decision is up to the project owner.
