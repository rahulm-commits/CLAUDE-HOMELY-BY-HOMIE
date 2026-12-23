# API DOCUMENTATION (Laptop Server + Android Repository Contracts)

Base URL (LAN): `http://<laptop-ip>:8787` (or `http://10.0.2.2:8787` from Android Emulator)
Optional Auth Header: `X-Homely-Token: <token>` (configured via `HOMELY_TOKEN` env var)

---

## 1. Existing Laptop Server Core Endpoints (`laptop_server/server.py`)
| Method | Path | Purpose |
| :--- | :--- | :--- |
| `GET` | `/` | Built-in Web Dashboard (HTML) |
| `GET` | `/api/health` | Health check + table row counts + LAN URLs + `dataDir` |
| `GET` | `/api/shops`, `POST /api/shops`, `DELETE /api/shops/{id}` | Shop CRUD |
| `GET` | `/api/orders`, `POST /api/orders`, `DELETE /api/orders/{id}` | Order CRUD |
| `GET` | `/api/routes`, `POST /api/routes` | Route & `stopOrderIds` CRUD |
| `GET` | `/api/products`, `POST /api/products` | Product catalog CRUD |
| `GET` | `/api/payments`, `POST /api/payments` | Payment transactions CRUD |
| `GET` | `/api/supplier_bills`, `POST /api/supplier_bills` | Supplier bills CRUD |
| `GET` | `/api/suppliers`, `POST /api/suppliers` | Supplier directory CRUD |
| `GET` | `/api/export.json` | Full JSON snapshot dictionary |
| `GET` | `/api/export.csv` | Shops CSV download |
| `GET`/`POST` | `/api/backup` | Legacy timestamped JSON backup in `DATA_DIR/backups/` |

---

## 2. Data Management Centre Endpoints (`laptop_server/dmc_extension.py`)
All DMC endpoints require valid `X-Homely-Token` when `API_TOKEN` is configured.

### `GET /api/dmc/overview`
Returns full DMC health, table counts, distinct driver & vehicle counts, structured folder paths (`B2B_TRANSPORT_BACKUPS/...`), auto-backup schedule status, latest backup manifest, and recovery point count.

### `GET /api/dmc/records?entity=all&search=&dateFrom=&dateTo=&sort=updated_desc&page=1&pageSize=25`
Read-only paginated, searchable, filterable record viewer across `shops`, `orders`, `routes`, `products`, `payments`, `supplierBills`, `suppliers`. Never mutates data.

### `GET /api/dmc/backups`
Lists all registered backups stored in `B2B_TRANSPORT_BACKUPS/` (`Full_Backups`, `Selective_Exports`, `Recovery_Points`, `Backup_Reports`) with sizes, checksums, and verification status.

### `POST /api/dmc/backups`
Creates a timestamped, SHA-256 verified backup on laptop storage.
- Request JSON:
  ```json
  {
    "backupType": "FULL",
    "entities": ["shops", "orders", "routes", "products", "payments", "supplierBills", "suppliers"],
    "format": "JSON",
    "createdBy": "admin@domain",
    "notes": "Manual backup"
  }
  ```
- Response JSON: `{ "ok": true, "backup": { "id", "fileName", "relativePath", "sha256Checksum", "recordCount", "fileSizeBytes", ... }, "reportFile": "..." }`

### `GET /api/dmc/backups/download?id=<backupId>`
Downloads the raw verified `.json` or `.csv` backup file with `Content-Disposition: attachment`.

### `POST /api/dmc/backups/verify`
Recomputes SHA-256 integrity of either a stored `{ "backupId": "..." }` or an uploaded `{ "payload": { ... } }` snapshot and updates verification timestamp & audit log.

### `POST /api/dmc/sync/diff`
Compares client/local snapshot payload (`{ "snapshot": { ... }, "sourceLabel": "...", "adminIdentity": "..." }`) against live Laptop Server SQLite data using IDs, SHA-256 record digests, and `updatedAtMillis`.
- Returns summary counts + per-record diff list (`MISSING_ON_SERVER`, `MISSING_LOCALLY`, `MODIFIED_NEWER_LOCAL`, `MODIFIED_NEWER_SERVER`, `CONFLICT`) + saves report in `B2B_TRANSPORT_BACKUPS/Backup_Reports/`.

### `POST /api/dmc/restore`
Executes administrator-confirmed restoration:
- Validates payload structure & SHA-256 integrity.
- Automatically creates a `PRE_RESTORE` snapshot inside `B2B_TRANSPORT_BACKUPS/Recovery_Points/` **before** touching any table.
- Enforces `allowOverwriteNewerServer` (defaults `false`) so newer server records are never overwritten by older backups silently.
- Request JSON:
  ```json
  {
    "backupId": "...",          // optional if "snapshot" provided
    "snapshot": { ... },        // optional uploaded snapshot
    "selectedIds": [],          // empty = all eligible records in selectedEntities
    "selectedEntities": ["shops", "orders", "routes", "products", "payments", "supplierBills", "suppliers"],
    "allowOverwriteNewerServer": false,
    "confirmed": true,
    "adminIdentity": "admin"
  }
  ```

### `GET /api/dmc/audit` & `POST /api/dmc/audit`
Reads append-only SHA-256-chained audit logs or appends a client-side DMC operation event (no update/delete endpoint exists).

### `GET /dmc`
Built-in standalone web interface for the Data Management Centre on laptop (`http://localhost:8787/dmc`).
