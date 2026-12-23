# BUSINESS LOGIC & WORKFLOWS

## 1. Core B2B Distribution Workflows (Preserved Untouched)
1. **Authentication & Test Mode (`AuthScreen`, `HomelyApp`):**
   - Primary authentication uses Google Sign-In via Android `CredentialManager` + Firebase Auth (`uid` scopes all Firestore reads/writes).
   - "Continue Without Login" activates `LocalTestRepository` + Room local queues so field operations and Laptop LAN Server sync work without Google login.
2. **Shop & Route Management (`ShopListScreen`, `RoutePlanScreen`, `RoutesCatalog`):**
   - Shops (`Shop`) represent B2B retail customers (`status`: `active`, `inactive`, `deleted`) assigned to `DeliveryRoute` IDs (`R01-KANNUR-BANGALORE`, `R02-KANNUR-KOZHIKODE`, `R03-BANGALORE-PUNE`, `UNALLOCATED`).
   - Route planning supports long-press drag reordering of shop stops (`DeliveryRoute.stopOrderIds`), manual save prompt on leave/icon click, map centralization at preserved zoom level, and expandable shop list sheet.
3. **Order Lifecycle & Stock (`OrderScreen`, `PlaceOrderScreen`, `PackingScreen`, `TransportScreen`):**
   - **Order statuses (bookings & deliveries):** `pending`, `confirmed` -> active bookings; `delivered` -> fulfilled; `rejected` -> cancelled/returned.
   - **Stock deduction:** Placing/updating/rejecting orders computes net stock deltas via `OrderStockDeltaHelper`.
   - **Packing:** `PackingScreen` tracks packed checkbox overrides (`ServerConfigStore`) and stock-pending flags without altering order records unless items/notes are edited.
   - **Transport:** `TransportScreen` dispatches routes, displays compact navigation banner to next stop, and captures Proof-of-Delivery notes marking orders `delivered`.
4. **Payments & Suppliers (`PaymentsScreen`, `SuppliersScreen`, `ProductsScreen`):**
   - Dual-direction payment ledger (`collect` from shops vs `pay_supplier` against `SupplierBill`).
   - Automatic invoice aging (`PaymentLedgerHelper.computeShopLedgers`, overdue detection, FIFO order credit allocation).
5. **Offline-First Dual Synchronization (`SyncCoordinatorRepository`):**
   - Every write persists first to Room (`pending_*` + `cached_*` tables), then opportunistically pushes to Firestore (when signed in & online) and Laptop Server (when enabled).
   - `syncAllPending()` reconciles queues under a `Mutex` and optionally mirrors records between Firestore and Laptop Server.

## 2. Data Management Centre (DMC) Business Logic
1. **Admin Security Gate (`DmcSecurityManager`):**
   - Default authorized admin email includes owner account (`Rahul.mathumal123@gmail.com`) plus administrator accounts registered in DataStore. Non-admin Firebase emails are blocked unless explicitly added by an unlocked administrator.
   - Admin PIN uses randomized 16-byte salt + PBKDF2-HMAC-SHA256 (`12000` iterations) stored locally in `dmc_settings` DataStore. No plaintext PIN or secret ever exists in source code.
2. **Dashboard Count Derivation:**
   - **Total Customers:** Total `Shop` records (`active` count shown in sublabel).
   - **Total Orders:** Total `OrderRecord` count.
   - **Total Bookings:** Orders in `pending` or `confirmed` status (awaiting dispatch/delivery).
   - **Total Drivers:** Distinct non-blank normalized `DeliveryRoute.driverName` values.
   - **Total Vehicles:** Distinct non-blank normalized `DeliveryRoute.vehicle` values.
   - **Total Database Records:** Sum of Shops + Orders + Routes + Stocks + Products + Payments + SupplierBills + Suppliers.
3. **Conflict-Safe Manual Sync Rules (Options A–H):**
   - Records match by deterministic `(entityType, canonicalId)` key (`id` fallback to domain code).
   - Canonical SHA-256 content hash detects field differences (`modified`) vs identical records.
   - Timestamps (`updatedAtMillis`) decide direction:
     - Present on Local only -> **Missing on Server** (`safeToUpload = true`)
     - Present on Server only -> **Missing Locally** (`safeToDownload = true`)
     - Content differs & `local.updatedAtMillis > server.updatedAtMillis` -> **Modified (Newer Local)**
     - Content differs & `server.updatedAtMillis > local.updatedAtMillis` -> **Protected Newer Server** (NEVER auto-overwritten by older local data!)
     - Content differs & equal timestamps (`== 0` or tie) -> **Conflict** (blocked unless admin explicitly confirms resolution).
4. **Safe Recovery Lifecycle:**
   - Integrity check recomputes SHA-256 over the canonical backup payload section (`checksumSha256`) and refuses corrupt/tampered files.
   - Preview lists exact counts & record IDs affected before touching live stores.
   - **Mandatory Pre-Restore Snapshot:** Before applying any restore, DMC creates a verified `PRE_RESTORE` snapshot inside `Recovery_Points/`.
   - Post-restore verification re-reads live stores and confirms restored record existence, writing a hash-chained `dmc_audit_logs` entry.
