# PROJECT OVERVIEW — Homely by Homie B2B Transportation Management Application

## 1. Executive Summary
**Homely by Homie** is an Android (Kotlin + Jetpack Compose Material 3) B2B wholesale snack distribution, order fulfillment, fleet route planning, payment ledger, and transportation management platform paired with:
1. **Google Cloud Firestore** for multi-device user-scoped cloud persistence (`HomelyRepository`).
2. **Offline-First Android SQLite / Room Cache & Queue** (`HomelyDatabase`, v9, 17 tables) coordinated by `SyncCoordinatorRepository`.
3. **Zero-Dependency Python 3 + SQLite Laptop Local Server** (`laptop_server/server.py`) for local LAN/Wi-Fi storage, browser inspection, CSV/JSON snapshots, and structured backups.
4. **Independent Data Management Centre (DMC)** (`com.example.datamanagement.*` + `laptop_server/dmc_extension.py`) — an isolated administrator-only module providing read-only record browsing, backup/restore lifecycle, structured laptop/phone backup storage (`B2B_TRANSPORT_BACKUPS/`), conflict-safe manual synchronization, recovery snapshots, and an immutable hash-chained audit trail.

## 2. Technology Stack
| Layer | Technology | Purpose |
| :--- | :--- | :--- |
| Mobile UI | Jetpack Compose BOM 2024.09.00 (Material 3) | Dark-mode-default M3 adaptive UI (`HomelyTheme`) |
| Language & Concurrency | Kotlin 2.2.10, Coroutines & Flow | Reactive UI state via `ViewModel` + `StateFlow` |
| Navigation | Navigation Compose 2.8.9 | `NavHost` with string routes + bottom navigation tabs |
| Local DB (Core) | Room 2.7.0 (`homely_local.db`, v9) | Offline caches + pending sync queues + delivery routes |
| Local DB (DMC) | Room 2.7.0 (`dmc_module.db`, v1) | Isolated backup manifests, sync reports, immutable audit log |
| Preferences | Jetpack DataStore (`server_settings`, `dmc_settings`) | Server endpoints, packed overrides, DMC admin security & schedule |
| Cloud Backend | Firebase Auth (Google Credential Manager) + Cloud Firestore | Real-time user-scoped B2B sync |
| Networking | OkHttp 4.10.0 (`LaptopServerClient`, `DmcLaptopApiClient`) | LAN REST client to Laptop Server |
| Laptop Server | Python 3 Standard Library (`ThreadingHTTPServer` + `sqlite3`) | Local SQLite DB, live snapshots, DMC REST/Web endpoints |
| Android SDK Integration | Storage Access Framework (`DocumentsContract`) & `FileProvider` | Zero-permission local/external backup saving & sharing |

## 3. High-Level Directory Map
```
app/src/main/java/com/example/
├── data/
│   ├── local/            # HomelyDatabase (v9), HomelyDao, PendingSyncEntities, ServerConfigStore
│   ├── model/            # DomainModels (Shop, OrderRecord, DeliveryRoute, Product, etc.)
│   ├── remote/           # LaptopServerClient
│   ├── repository/       # HomelyDataSource, HomelyRepository, LocalTestRepository, SyncCoordinatorRepository
│   └── datamanagement/   # [INDEPENDENT] DmcDatabase, DmcModels, DmcSecurityManager, DmcBackupEngine, DmcSyncAndRecoveryEngine, DmcRepository
├── ui/
│   ├── auth/             # Google Credential Manager AuthScreen
│   ├── components/       # Bottom navigation & shared Compose widgets
│   ├── screens/          # Home, Shops, Orders, Routes, Packing, Transport, Products, Payments, Suppliers, SyncServer
│   ├── datamanagement/   # [INDEPENDENT] DmcMainScreen, DmcDashboardAndViewerTabs, DmcBackupAndSyncTabs, DmcRecoveryAuditAndGate, DmcViewModel
│   ├── theme/            # Color, Theme, Typography
│   └── viewmodel/        # HomelyViewModel
└── MainActivity.kt
laptop_server/
├── server.py             # Core Python HTTP server + SQLite + Dashboard
├── dmc_extension.py      # [INDEPENDENT] DMC API, structured B2B_TRANSPORT_BACKUPS writer, audit/diff/restore engine
└── start_homely_server.bat
ai_docs/                  # Technical reference documentation for AI-assisted maintenance
```

## 4. Non-Interference Architecture Guarantee
The Data Management Centre is decoupled behind a separate Room database (`dmc_module.db`), separate DataStore (`dmc_settings`), separate Kotlin packages (`data.datamanagement` & `ui.datamanagement`), and a separate Python extension (`dmc_extension.py`). Existing domain workflows (Shops, Orders, Routes, Packing, Transport, Products, Payments, Suppliers) have zero runtime dependencies on DMC.
