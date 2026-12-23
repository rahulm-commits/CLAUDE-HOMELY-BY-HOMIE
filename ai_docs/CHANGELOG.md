# CHANGELOG — Homely by Homie

## [Additive Update] Data Management Centre Module
### Added (Zero Breaking Changes)
- **Documentation (`/ai_docs/`):**
  - Added `PROJECT_OVERVIEW.md`, `DATABASE_SCHEMA.md`, `BUSINESS_LOGIC.md`, `API_DOCUMENTATION.md`, `BACKUP_AND_RECOVERY.md`, `CHANGELOG.md`, `AI_PROJECT_CONTEXT.md`.
- **Android Isolated Data & Security Layer (`com.example.data.datamanagement`):**
  - `DmcModels.kt`: Metrics, backup manifests, read-only unified records, sync comparison models, recovery preview, schedule config.
  - `DmcDatabase.kt`: Separate Room database (`dmc_module.db`, v1) leaving `homely_local.db` (v9) untouched; append-only `dmc_audit_logs`.
  - `DmcSecurityManager.kt`: DataStore (`dmc_settings`) with PBKDF2-HMAC-SHA256 admin PIN hashing, admin email authorization, SAF tree persistence, scheduled backup config.
  - `DmcBackupEngine.kt`: Canonical JSON & CSV generator/parser, SHA-256 checksum signer/verifier, structured `B2B_TRANSPORT_BACKUPS/` internal & Android SAF writers.
  - `DmcSyncAndRecoveryEngine.kt`: Bidirectional diff engine (A–H), newer-server protection rule, mandatory pre-restore recovery point creation, post-restore record verification.
  - `DmcLaptopApiClient.kt` & `DmcRepository.kt`: HTTP client to Laptop DMC endpoints, live dashboard/viewer aggregator, automatic scheduled backup evaluator, immutable audit logger.
- **Android UI Layer (`com.example.ui.datamanagement`):**
  - `DmcViewModel.kt`, `DmcMainScreen.kt`, `DmcDashboardAndViewerTabs.kt`, `DmcBackupAndSyncTabs.kt`, `DmcRecoveryAuditAndGate.kt`.
- **Laptop Server Extension (`laptop_server/dmc_extension.py`):**
  - Structured `B2B_TRANSPORT_BACKUPS/` laptop folder writer, `/api/dmc/*` endpoints, `/dmc` Admin Web Console, optional background scheduled backup worker.
- **Tests:**
  - `app/src/test/java/com/example/DataManagementCentreTest.kt`.

### Minimal Existing File Integrations
- `app/src/main/res/xml/file_paths.xml`: Registered `B2B_TRANSPORT_BACKUPS/` for `FileProvider` sharing.
- `app/src/main/java/com/example/data/repository/SyncCoordinatorRepository.kt`: Added isolated `restoreOrderFromBackup(order)` additive helper (no change to existing `placeOrder` or sync queues).
- `app/src/main/java/com/example/ui/screens/SyncServerScreen.kt`: Added optional `onOpenDataManagementCentre` callback & card button to open DMC.
- `app/src/main/java/com/example/ui/HomelyApp.kt`: Added `ROUTE_DATA_MANAGEMENT_CENTRE` destination inside existing `NavHost`.
- `laptop_server/server.py`: Added optional non-breaking delegation hooks to `dmc_extension.py`.
