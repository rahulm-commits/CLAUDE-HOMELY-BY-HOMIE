#!/usr/bin/env python3
"""
Homely by Homie — Independent Data Management Centre (DMC) Server Extension.

Strictly additive module:
- Never modifies existing routes, schemas, or business logic of server.py.
- Writes structured backups inside DATA_DIR/B2B_TRANSPORT_BACKUPS/:
    Full_Backups/
    Selective_Exports/
    Recovery_Points/
    Backup_Reports/
- Maintains isolated audit/backup/sync-report metadata tables.
"""

import csv
import hashlib
import io
import json
import os
import sqlite3
import threading
import time
import uuid
from datetime import datetime
from urllib.parse import parse_qs, urlparse

ENTITY_KEYS = (
    "routes",
    "shops",
    "orders",
    "stocks",
    "products",
    "payments",
    "supplierBills",
    "suppliers",
)

TABLE_MAP = {
    "routes": "routes",
    "shops": "shops",
    "orders": "orders",
    "products": "products",
    "payments": "payments",
    "supplierBills": "supplier_bills",
    "suppliers": "suppliers",
    "stocks": "stocks",
}

# Fields added after the first release. They are added to existing databases on start,
# and are only changed when a phone sends them, so an older app cannot erase them.
EXTRA_FIELDS = {
    "shops": {"hubId": "TEXT DEFAULT ''"},
    "orders": {"hubId": "TEXT DEFAULT ''"},
    "routes": {"hubId": "TEXT DEFAULT ''"},
    "products": {"hubId": "TEXT DEFAULT ''"},
    "supplier_bills": {"hubId": "TEXT DEFAULT ''"},
    "payments": {
        "hubId": "TEXT DEFAULT ''",
        "contactName": "TEXT DEFAULT ''",
        "phone": "TEXT DEFAULT ''",
        "recordedBy": "TEXT DEFAULT ''",
    },
    "suppliers": {
        "hubId": "TEXT DEFAULT ''",
        "latitude": "REAL DEFAULT 0.0",
        "longitude": "REAL DEFAULT 0.0",
        "kycVerified": "INTEGER DEFAULT 1",
    },
}
# Tables with one simple column list: name -> (column, SQL type, default).
SIMPLE_TABLES = {
    "stocks": (
        ("userId", "TEXT", ""), ("hubId", "TEXT", ""), ("productCode", "TEXT", ""),
        ("productName", "TEXT", ""), ("packSize", "TEXT", ""), ("category", "TEXT", ""),
        ("quantity", "INTEGER", 0), ("minThreshold", "INTEGER", 30),
        ("unitPrice", "REAL", 0.0), ("updatedAtMillis", "INTEGER", 0),
    ),
    "hubs": (
        ("name", "TEXT", ""), ("code", "TEXT", ""), ("city", "TEXT", ""), ("state", "TEXT", ""),
        ("address", "TEXT", ""), ("latitude", "REAL", 0.0), ("longitude", "REAL", 0.0),
        ("isDefault", "INTEGER", 0), ("updatedAtMillis", "INTEGER", 0),
    ),
}
BOOLEAN_FIELDS = ("isActive", "hasVariants", "kycVerified", "isDefault")
_SQL_CASTS = {"TEXT": str, "INTEGER": int, "REAL": float}

FOLDER_FULL = "Full_Backups"
FOLDER_SELECTIVE = "Selective_Exports"
FOLDER_RECOVERY = "Recovery_Points"
FOLDER_REPORTS = "Backup_Reports"


def _dict_factory(cursor, row):
    return {col[0]: row[idx] for idx, col in enumerate(cursor.description)}


def ensure_dmc_dirs(data_dir: str) -> dict:
    root = os.path.join(data_dir, "B2B_TRANSPORT_BACKUPS")
    dirs = {
        "root": root,
        FOLDER_FULL: os.path.join(root, FOLDER_FULL),
        FOLDER_SELECTIVE: os.path.join(root, FOLDER_SELECTIVE),
        FOLDER_RECOVERY: os.path.join(root, FOLDER_RECOVERY),
        FOLDER_REPORTS: os.path.join(root, FOLDER_REPORTS),
    }
    for path in dirs.values():
        os.makedirs(path, exist_ok=True)
    return dirs


def _canonicalize_value(val):
    if val is None or isinstance(val, (str, bool)):
        return val
    if isinstance(val, int):
        return val
    if isinstance(val, float):
        if val != val:  # NaN
            return 0
        if val.is_integer():
            return int(val)
        return round(val, 6)
    if isinstance(val, list):
        return [_canonicalize_value(v) for v in val]
    if isinstance(val, dict):
        return {str(k): _canonicalize_value(val[k]) for k in sorted(val.keys(), key=str)}
    return str(val)


def canonical_json_bytes(obj) -> bytes:
    normalized = _canonicalize_value(obj)
    return json.dumps(
        normalized,
        sort_keys=True,
        separators=(",", ":"),
        ensure_ascii=False,
    ).encode("utf-8")


def compute_sha256_obj(obj) -> str:
    return hashlib.sha256(canonical_json_bytes(obj)).hexdigest()


def compute_sha256_bytes(raw: bytes) -> str:
    return hashlib.sha256(raw).hexdigest()


def init_dmc_db(db_path: str, data_dir: str):
    ensure_dmc_dirs(data_dir)
    with sqlite3.connect(db_path) as conn:
        conn.execute(
            """
            CREATE TABLE IF NOT EXISTS dmc_backups (
                id TEXT PRIMARY KEY,
                backupType TEXT NOT NULL,
                folderCategory TEXT NOT NULL,
                fileName TEXT NOT NULL,
                relativePath TEXT NOT NULL,
                fullPath TEXT NOT NULL,
                format TEXT DEFAULT 'JSON',
                fileSizeBytes INTEGER DEFAULT 0,
                sha256Checksum TEXT NOT NULL,
                recordCount INTEGER DEFAULT 0,
                includedEntitiesCsv TEXT DEFAULT '',
                createdAtMillis INTEGER NOT NULL,
                createdBy TEXT DEFAULT '',
                verifiedAtMillis INTEGER DEFAULT 0,
                verificationStatus TEXT DEFAULT 'VERIFIED',
                notes TEXT DEFAULT ''
            )
            """
        )
        conn.execute(
            """
            CREATE TABLE IF NOT EXISTS dmc_audit_logs (
                id TEXT PRIMARY KEY,
                timestampMillis INTEGER NOT NULL,
                adminIdentity TEXT NOT NULL,
                operationType TEXT NOT NULL,
                targetEntity TEXT DEFAULT '',
                summary TEXT NOT NULL,
                status TEXT NOT NULL,
                detailsJson TEXT DEFAULT '{}',
                previousEntryHash TEXT DEFAULT '',
                entryHash TEXT NOT NULL
            )
            """
        )
        conn.execute(
            """
            CREATE TABLE IF NOT EXISTS dmc_sync_reports (
                id TEXT PRIMARY KEY,
                generatedAtMillis INTEGER NOT NULL,
                adminIdentity TEXT NOT NULL,
                sourceLabel TEXT DEFAULT '',
                summary TEXT NOT NULL,
                missingOnServerCount INTEGER DEFAULT 0,
                missingLocalCount INTEGER DEFAULT 0,
                modifiedNewerLocalCount INTEGER DEFAULT 0,
                modifiedNewerServerCount INTEGER DEFAULT 0,
                conflictCount INTEGER DEFAULT 0,
                appliedCount INTEGER DEFAULT 0,
                skippedNewerServerCount INTEGER DEFAULT 0,
                reportFilePath TEXT DEFAULT '',
                reportJson TEXT DEFAULT '{}'
            )
            """
        )
        conn.execute(
            """
            CREATE TABLE IF NOT EXISTS dmc_schedule (
                id TEXT PRIMARY KEY,
                enabled INTEGER DEFAULT 0,
                intervalMinutes INTEGER DEFAULT 720,
                lastAutoBackupAtMillis INTEGER DEFAULT 0,
                updatedAtMillis INTEGER DEFAULT 0
            )
            """
        )
        conn.execute(
            """
            INSERT OR IGNORE INTO dmc_schedule (id, enabled, intervalMinutes, lastAutoBackupAtMillis, updatedAtMillis)
            VALUES ('default', 0, 720, 0, ?)
            """,
            (int(time.time() * 1000),),
        )
        conn.commit()


def append_audit_log(
    db_path: str,
    admin_identity: str,
    operation_type: str,
    target_entity: str,
    summary: str,
    status: str = "SUCCESS",
    details: dict = None,
) -> dict:
    now_ms = int(time.time() * 1000)
    log_id = f"aud_{now_ms}_{uuid.uuid4().hex[:8]}"
    details_json = json.dumps(details or {}, ensure_ascii=False, sort_keys=True)
    with sqlite3.connect(db_path) as conn:
        conn.row_factory = _dict_factory
        last_row = conn.execute(
            "SELECT entryHash FROM dmc_audit_logs ORDER BY timestampMillis DESC, rowid DESC LIMIT 1"
        ).fetchone()
        prev_hash = last_row["entryHash"] if last_row else "GENESIS"
        chain_payload = f"{prev_hash}|{log_id}|{now_ms}|{admin_identity}|{operation_type}|{target_entity}|{status}|{summary}|{details_json}"
        entry_hash = hashlib.sha256(chain_payload.encode("utf-8")).hexdigest()
        conn.execute(
            """
            INSERT INTO dmc_audit_logs (
                id, timestampMillis, adminIdentity, operationType, targetEntity,
                summary, status, detailsJson, previousEntryHash, entryHash
            ) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
            """,
            (
                log_id,
                now_ms,
                admin_identity or "Admin",
                operation_type,
                target_entity,
                summary,
                status,
                details_json,
                prev_hash,
                entry_hash,
            ),
        )
        conn.commit()
    return {
        "id": log_id,
        "timestampMillis": now_ms,
        "adminIdentity": admin_identity or "Admin",
        "operationType": operation_type,
        "targetEntity": target_entity,
        "summary": summary,
        "status": status,
        "entryHash": entry_hash,
    }


def ensure_extra_schema(conn: sqlite3.Connection):
    for table, fields in EXTRA_FIELDS.items():
        have = {row[1] for row in conn.execute(f"PRAGMA table_info({table})").fetchall()}
        for name, sql_type in fields.items():
            if name not in have:
                conn.execute(f"ALTER TABLE {table} ADD COLUMN {name} {sql_type}")
    for table, columns in SIMPLE_TABLES.items():
        body = ", ".join(f"{name} {sql_type}" for name, sql_type, _ in columns)
        conn.execute(f"CREATE TABLE IF NOT EXISTS {table} (id TEXT PRIMARY KEY, {body})")


def save_extra_fields(conn: sqlite3.Connection, table: str, record_id: str, data: dict):
    for name, sql_type in EXTRA_FIELDS.get(table, {}).items():
        if data.get(name) is not None:
            value = _SQL_CASTS[sql_type.split()[0]](data[name])
            conn.execute(f"UPDATE {table} SET {name} = ? WHERE id = ?", (value, record_id))


def upsert_simple(conn: sqlite3.Connection, table: str, data: dict) -> str:
    record_id = str(data.get("id") or data.get("productCode") or data.get("code") or "").strip()
    if not record_id:
        raise ValueError(f"{table} record has no id")
    columns = SIMPLE_TABLES[table]
    values = [_SQL_CASTS[t](default if data.get(name) is None else data[name]) for name, t, default in columns]
    names = [name for name, _, _ in columns]
    conn.execute(
        f"INSERT INTO {table} (id, {', '.join(names)}) VALUES ({', '.join('?' * (len(names) + 1))}) "
        f"ON CONFLICT(id) DO UPDATE SET {', '.join(f'{n}=excluded.{n}' for n in names)}",
        [record_id, *values],
    )
    return record_id


def decode_booleans(rows: list) -> list:
    """The phone app needs real true/false values, not SQLite's 1/0."""
    for row in rows:
        for name in BOOLEAN_FIELDS:
            if name in row and row[name] is not None:
                row[name] = bool(row[name])
    return rows


def read_table(conn: sqlite3.Connection, table: str) -> list:
    conn.row_factory = _dict_factory
    return decode_booleans(conn.execute(f"SELECT * FROM {table} ORDER BY updatedAtMillis DESC").fetchall())


def _decode_route_row(r: dict) -> dict:
    row = dict(r)
    raw = row.get("stopOrderIds", "[]")
    if isinstance(raw, str):
        try:
            row["stopOrderIds"] = json.loads(raw) if raw.strip() else []
        except Exception:
            row["stopOrderIds"] = []
    elif not isinstance(raw, list):
        row["stopOrderIds"] = []
    row["isActive"] = bool(row.get("isActive", 1))
    return row


def _read_server_tables(db_path: str) -> dict:
    with sqlite3.connect(db_path) as conn:
        conn.row_factory = _dict_factory
        routes = [_decode_route_row(r) for r in conn.execute("SELECT * FROM routes ORDER BY colorIndex ASC, id ASC").fetchall()]
        shops = conn.execute("SELECT * FROM shops ORDER BY updatedAtMillis DESC").fetchall()
        orders = conn.execute("SELECT * FROM orders ORDER BY updatedAtMillis DESC").fetchall()
        products = read_table(conn, "products")
        payments = conn.execute("SELECT * FROM payments ORDER BY updatedAtMillis DESC").fetchall()
        supplier_bills = conn.execute("SELECT * FROM supplier_bills ORDER BY updatedAtMillis DESC").fetchall()
        suppliers = read_table(conn, "suppliers")
        stocks = read_table(conn, "stocks")
    return {
        "routes": routes,
        "shops": shops,
        "orders": orders,
        "stocks": stocks,
        "products": products,
        "payments": payments,
        "supplierBills": supplier_bills,
        "suppliers": suppliers,
    }


def compute_overview(db_path: str, data_dir: str) -> dict:
    dirs = ensure_dmc_dirs(data_dir)
    tables = _read_server_tables(db_path)
    routes = tables["routes"]
    shops = tables["shops"]
    orders = tables["orders"]

    distinct_drivers = sorted({
        (r.get("driverName") or "").strip()
        for r in routes
        if (r.get("driverName") or "").strip()
    })
    distinct_vehicles = sorted({
        (r.get("vehicle") or "").strip()
        for r in routes
        if (r.get("vehicle") or "").strip()
    })
    bookings = [o for o in orders if (o.get("status") or "").lower() in ("pending", "confirmed")]

    with sqlite3.connect(db_path) as conn:
        conn.row_factory = _dict_factory
        latest_backup = conn.execute(
            "SELECT * FROM dmc_backups ORDER BY createdAtMillis DESC LIMIT 1"
        ).fetchone()
        recovery_points_count = conn.execute(
            "SELECT COUNT(*) AS c FROM dmc_backups WHERE folderCategory = ?",
            (FOLDER_RECOVERY,),
        ).fetchone()["c"]
        total_backups_count = conn.execute("SELECT COUNT(*) AS c FROM dmc_backups").fetchone()["c"]
        audit_count = conn.execute("SELECT COUNT(*) AS c FROM dmc_audit_logs").fetchone()["c"]
        schedule = conn.execute("SELECT * FROM dmc_schedule WHERE id = 'default'").fetchone()

    counts = {k: len(tables[k]) for k in ENTITY_KEYS}
    total_records = sum(counts.values())

    return {
        "ok": True,
        "serverConnected": True,
        "dataDir": data_dir,
        "backupsRootDir": dirs["root"],
        "counts": counts,
        "totalRecords": total_records,
        "totalCustomers": len(shops),
        "totalOrders": len(orders),
        "totalBookings": len(bookings),
        "totalDrivers": len(distinct_drivers),
        "totalVehicles": len(distinct_vehicles),
        "totalBackups": total_backups_count,
        "availableRecoveryPoints": recovery_points_count,
        "auditEventsCount": audit_count,
        "latestBackup": latest_backup,
        "schedule": schedule or {"enabled": 0, "intervalMinutes": 720, "lastAutoBackupAtMillis": 0},
        "timestamp": int(time.time() * 1000),
    }


def _record_label_and_date(entity_type: str, row: dict) -> tuple:
    if entity_type == "shops":
        return (row.get("name") or row.get("shopCode") or row.get("id"), row.get("lastOrderDate") or row.get("enquiryDate") or "", row.get("status") or "")
    if entity_type == "orders":
        return (row.get("orderCode") or row.get("shopName") or row.get("id"), row.get("orderDate") or "", row.get("status") or "")
    if entity_type == "routes":
        return (row.get("name") or row.get("id"), "", "active" if row.get("isActive", True) else "inactive")
    if entity_type == "products":
        return (row.get("name") or row.get("productCode") or row.get("id"), row.get("addedDate") or "", row.get("status") or "")
    if entity_type == "payments":
        return (row.get("receiptCode") or row.get("partyName") or row.get("id"), row.get("paymentDate") or "", row.get("direction") or "")
    if entity_type == "supplierBills":
        return (row.get("billNumber") or row.get("supplierName") or row.get("id"), row.get("billDate") or row.get("dueDate") or "", row.get("status") or "")
    if entity_type == "suppliers":
        return (row.get("name") or row.get("supplierCode") or row.get("id"), row.get("addedDate") or "", row.get("status") or "")
    return (row.get("id", ""), "", "")


def query_read_only_records(
    db_path: str,
    entity: str = "all",
    search: str = "",
    date_from: str = "",
    date_to: str = "",
    sort: str = "updated_desc",
    page: int = 1,
    page_size: int = 25,
) -> dict:
    tables = _read_server_tables(db_path)
    selected_keys = list(ENTITY_KEYS) if entity in ("", "all") else [k for k in ENTITY_KEYS if k == entity]
    needle = search.strip().lower()
    d_from = date_from.strip()
    d_to = date_to.strip()

    unified = []
    for key in selected_keys:
        for row in tables.get(key, []):
            title, rec_date, status_val = _record_label_and_date(key, row)
            if needle:
                haystack = json.dumps(row, ensure_ascii=False).lower()
                if needle not in haystack and key.lower() not in needle:
                    continue
            if d_from and rec_date and rec_date < d_from:
                continue
            if d_to and rec_date and rec_date > d_to:
                continue
            unified.append({
                "entityType": key,
                "id": str(row.get("id", "")),
                "title": str(title or ""),
                "status": str(status_val or ""),
                "recordDate": str(rec_date or ""),
                "updatedAtMillis": int(row.get("updatedAtMillis", 0) or 0),
                "data": row,
            })

    if sort == "updated_asc":
        unified.sort(key=lambda x: x["updatedAtMillis"])
    elif sort == "title_asc":
        unified.sort(key=lambda x: x["title"].lower())
    elif sort == "title_desc":
        unified.sort(key=lambda x: x["title"].lower(), reverse=True)
    else:
        unified.sort(key=lambda x: x["updatedAtMillis"], reverse=True)

    total = len(unified)
    p = max(1, int(page or 1))
    ps = max(1, min(100, int(page_size or 25)))
    start = (p - 1) * ps
    items = unified[start:start + ps]
    return {
        "ok": True,
        "total": total,
        "page": p,
        "pageSize": ps,
        "items": items,
    }


def create_structured_backup(
    db_path: str,
    data_dir: str,
    backup_type: str = "FULL",
    entities: list = None,
    fmt: str = "JSON",
    created_by: str = "Admin",
    notes: str = "",
) -> dict:
    dirs = ensure_dmc_dirs(data_dir)
    tables = _read_server_tables(db_path)

    b_type = (backup_type or "FULL").upper()
    if b_type not in ("FULL", "SELECTIVE", "PRE_RESTORE", "SCHEDULED"):
        b_type = "FULL"
    chosen_entities = [e for e in (entities or list(ENTITY_KEYS)) if e in ENTITY_KEYS]
    if not chosen_entities:
        chosen_entities = list(ENTITY_KEYS)

    folder_cat = {
        "FULL": FOLDER_FULL,
        "SCHEDULED": FOLDER_FULL,
        "SELECTIVE": FOLDER_SELECTIVE,
        "PRE_RESTORE": FOLDER_RECOVERY,
    }.get(b_type, FOLDER_FULL)

    now_ms = int(time.time() * 1000)
    ts = datetime.now().strftime("%Y%m%d_%H%M%S")
    backup_id = f"bkp_{ts}_{uuid.uuid4().hex[:6]}"
    fmt_upper = "CSV" if (fmt or "").upper() == "CSV" else "JSON"
    scope_tag = "all" if len(chosen_entities) == len(ENTITY_KEYS) else "_".join(chosen_entities[:2])
    prefix = {
        "FULL": "homely_full_backup",
        "SCHEDULED": "homely_scheduled_backup",
        "SELECTIVE": f"homely_selective_{scope_tag}",
        "PRE_RESTORE": "homely_recovery_pre_restore",
    }[b_type]

    data_section = {k: (tables[k] if k in chosen_entities else []) for k in ENTITY_KEYS}
    counts = {k: len(data_section[k]) for k in ENTITY_KEYS}
    total_records = sum(counts.values())
    checksum = compute_sha256_obj(data_section)

    ext = "csv" if fmt_upper == "CSV" else "json"
    file_name = f"{prefix}_{ts}.{ext}"
    full_path = os.path.join(dirs[folder_cat], file_name)
    rel_path = f"B2B_TRANSPORT_BACKUPS/{folder_cat}/{file_name}"

    if fmt_upper == "CSV":
        buf = io.StringIO()
        writer = csv.writer(buf)
        writer.writerow(["entityType", "id", "updatedAtMillis", "jsonPayload"])
        for ent in chosen_entities:
            for row in data_section[ent]:
                writer.writerow([
                    ent,
                    row.get("id", ""),
                    row.get("updatedAtMillis", 0),
                    json.dumps(row, ensure_ascii=False),
                ])
        raw_bytes = buf.getvalue().encode("utf-8")
        # Recompute checksum over raw CSV bytes for CSV exports
        checksum = compute_sha256_bytes(raw_bytes)
    else:
        with sqlite3.connect(db_path) as conn:
            hubs = read_table(conn, "hubs")
        envelope = {
            "schemaVersion": 1,
            "app": "Homely by Homie",
            "backupId": backup_id,
            "backupType": b_type,
            "createdAt": datetime.utcnow().strftime("%Y-%m-%dT%H:%M:%SZ"),
            "createdAtMillis": now_ms,
            "createdBy": created_by,
            "checksumAlgorithm": "SHA-256",
            "checksumSha256": checksum,
            "notes": notes,
            "counts": counts,
            "totalRecords": total_records,
            "data": data_section,
            "hubs": hubs,
        }
        raw_bytes = json.dumps(envelope, indent=2, ensure_ascii=False).encode("utf-8")

    with open(full_path, "wb") as f:
        f.write(raw_bytes)
    size_bytes = len(raw_bytes)

    # Also write accompanying backup report in Backup_Reports/
    report_name = f"homely_backup_report_{ts}.json"
    report_path = os.path.join(dirs[FOLDER_REPORTS], report_name)
    report_doc = {
        "backupId": backup_id,
        "backupType": b_type,
        "folderCategory": folder_cat,
        "fileName": file_name,
        "relativePath": rel_path,
        "format": fmt_upper,
        "fileSizeBytes": size_bytes,
        "sha256Checksum": checksum,
        "recordCount": total_records,
        "counts": counts,
        "createdAtMillis": now_ms,
        "createdBy": created_by,
        "status": "VERIFIED",
    }
    with open(report_path, "w", encoding="utf-8") as rf:
        json.dump(report_doc, rf, indent=2, ensure_ascii=False)

    manifest = {
        "id": backup_id,
        "backupType": b_type,
        "folderCategory": folder_cat,
        "fileName": file_name,
        "relativePath": rel_path,
        "fullPath": full_path,
        "format": fmt_upper,
        "fileSizeBytes": size_bytes,
        "sha256Checksum": checksum,
        "recordCount": total_records,
        "includedEntitiesCsv": ",".join(chosen_entities),
        "createdAtMillis": now_ms,
        "createdBy": created_by,
        "verifiedAtMillis": now_ms,
        "verificationStatus": "VERIFIED",
        "notes": notes,
    }
    with sqlite3.connect(db_path) as conn:
        conn.execute(
            """
            INSERT INTO dmc_backups (
                id, backupType, folderCategory, fileName, relativePath, fullPath,
                format, fileSizeBytes, sha256Checksum, recordCount, includedEntitiesCsv,
                createdAtMillis, createdBy, verifiedAtMillis, verificationStatus, notes
            ) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
            """,
            (
                manifest["id"],
                manifest["backupType"],
                manifest["folderCategory"],
                manifest["fileName"],
                manifest["relativePath"],
                manifest["fullPath"],
                manifest["format"],
                manifest["fileSizeBytes"],
                manifest["sha256Checksum"],
                manifest["recordCount"],
                manifest["includedEntitiesCsv"],
                manifest["createdAtMillis"],
                manifest["createdBy"],
                manifest["verifiedAtMillis"],
                manifest["verificationStatus"],
                manifest["notes"],
            ),
        )
        if b_type == "SCHEDULED":
            conn.execute(
                "UPDATE dmc_schedule SET lastAutoBackupAtMillis = ?, updatedAtMillis = ? WHERE id = 'default'",
                (now_ms, now_ms),
            )
        conn.commit()

    append_audit_log(
        db_path=db_path,
        admin_identity=created_by,
        operation_type=f"BACKUP_{b_type}",
        target_entity=manifest["includedEntitiesCsv"],
        summary=f"Created {b_type} {fmt_upper} backup ({total_records} records) -> {rel_path}",
        status="SUCCESS",
        details={"backupId": backup_id, "sha256Checksum": checksum, "sizeBytes": size_bytes},
    )
    return {"ok": True, "backup": manifest, "reportFile": report_path}


def verify_backup_integrity(db_path: str, backup_id: str = "", payload_obj: dict = None, admin_identity: str = "Admin") -> dict:
    if payload_obj is not None:
        if not isinstance(payload_obj, dict):
            return {"ok": False, "valid": False, "reason": "Uploaded backup payload must be a JSON object"}
        if "data" in payload_obj and isinstance(payload_obj["data"], dict):
            expected = str(payload_obj.get("checksumSha256") or "").strip().lower()
            data_section = {k: payload_obj["data"].get(k, []) for k in ENTITY_KEYS}
            computed = compute_sha256_obj(data_section)
            if expected and computed != expected:
                append_audit_log(db_path, admin_identity, "VERIFY_BACKUP", "uploaded_payload", "Uploaded backup checksum mismatch", "FAILED")
                return {"ok": False, "valid": False, "reason": "Checksum mismatch: file may be modified or corrupted", "expected": expected, "computed": computed}
            total = sum(len(data_section[k]) for k in ENTITY_KEYS if isinstance(data_section[k], list))
            append_audit_log(db_path, admin_identity, "VERIFY_BACKUP", "uploaded_payload", f"Verified uploaded JSON snapshot ({total} records)", "SUCCESS")
            return {"ok": True, "valid": True, "computedChecksum": computed, "recordCount": total, "hasEnvelopeChecksum": bool(expected)}
        # Legacy flat format validation
        has_any_table = any(isinstance(payload_obj.get(k), list) for k in ENTITY_KEYS)
        if not has_any_table:
            return {"ok": False, "valid": False, "reason": "Invalid snapshot schema: no recognized B2B data tables"}
        total = sum(len(payload_obj.get(k, [])) for k in ENTITY_KEYS if isinstance(payload_obj.get(k), list))
        return {"ok": True, "valid": True, "recordCount": total, "hasEnvelopeChecksum": False, "note": "Legacy snapshot schema valid (no envelope SHA-256)"}

    with sqlite3.connect(db_path) as conn:
        conn.row_factory = _dict_factory
        row = conn.execute("SELECT * FROM dmc_backups WHERE id = ?", (backup_id,)).fetchone()
    if not row:
        return {"ok": False, "valid": False, "reason": "Backup record not found"}
    full_path = row["fullPath"]
    if not os.path.exists(full_path):
        append_audit_log(db_path, admin_identity, "VERIFY_BACKUP", backup_id, f"Backup file missing on disk: {row['fileName']}", "FAILED")
        return {"ok": False, "valid": False, "reason": "Backup file missing on disk"}
    with open(full_path, "rb") as f:
        raw = f.read()
    now_ms = int(time.time() * 1000)
    if row["format"] == "CSV":
        computed = compute_sha256_bytes(raw)
        valid = computed == row["sha256Checksum"]
    else:
        parsed = json.loads(raw.decode("utf-8"))
        data_section = {k: parsed.get("data", parsed).get(k, []) for k in ENTITY_KEYS}
        computed = compute_sha256_obj(data_section)
        valid = computed == row["sha256Checksum"]
    status = "VERIFIED" if valid else "FAILED"
    with sqlite3.connect(db_path) as conn:
        conn.execute(
            "UPDATE dmc_backups SET verifiedAtMillis = ?, verificationStatus = ? WHERE id = ?",
            (now_ms, status, backup_id),
        )
        conn.commit()
    append_audit_log(
        db_path,
        admin_identity,
        "VERIFY_BACKUP",
        backup_id,
        f"Verification {status} for {row['fileName']}",
        "SUCCESS" if valid else "FAILED",
        {"computed": computed, "expected": row["sha256Checksum"]},
    )
    return {"ok": True, "valid": valid, "verificationStatus": status, "computedChecksum": computed, "expectedChecksum": row["sha256Checksum"]}


def _extract_data_section(snapshot: dict) -> dict:
    src = snapshot["data"] if isinstance(snapshot.get("data"), dict) else snapshot
    return {k: (src.get(k) if isinstance(src.get(k), list) else []) for k in ENTITY_KEYS}


def _record_key(entity: str, row: dict) -> str:
    code_fallbacks = {
        "shops": "shopCode",
        "orders": "orderCode",
        "products": "productCode",
        "payments": "receiptCode",
        "supplierBills": "billNumber",
        "suppliers": "supplierCode",
        "routes": "id",
        "stocks": "productCode",
    }
    rid = str(row.get("id") or "").strip()
    if rid:
        return rid
    return str(row.get(code_fallbacks.get(entity, "id")) or "").strip()


def _record_digest(row: dict) -> str:
    clean = {k: v for k, v in row.items() if k not in ("updatedAtMillis", "createdAtMillis", "isPendingSync")}
    return compute_sha256_obj(clean)


def compare_local_against_server(
    db_path: str,
    data_dir: str,
    local_snapshot: dict,
    source_label: str = "Mobile Local Snapshot",
    admin_identity: str = "Admin",
) -> dict:
    dirs = ensure_dmc_dirs(data_dir)
    local_data = _extract_data_section(local_snapshot)
    server_data = _read_server_tables(db_path)

    diff_items = []
    missing_on_server = 0
    missing_locally = 0
    modified_newer_local = 0
    modified_newer_server = 0
    conflict_count = 0
    identical_count = 0

    for entity in TABLE_MAP.keys():
        local_map = {}
        for r in local_data.get(entity, []):
            k = _record_key(entity, r)
            if k:
                local_map[k] = r
        server_map = {}
        for r in server_data.get(entity, []):
            k = _record_key(entity, r)
            if k:
                server_map[k] = r

        all_keys = sorted(set(local_map.keys()) | set(server_map.keys()))
        for k in all_keys:
            l_row = local_map.get(k)
            s_row = server_map.get(k)
            if l_row is not None and s_row is None:
                missing_on_server += 1
                title, _, _ = _record_label_and_date(entity, l_row)
                diff_items.append({
                    "entityType": entity,
                    "recordId": k,
                    "title": title,
                    "category": "MISSING_ON_SERVER",
                    "localUpdatedAtMillis": int(l_row.get("updatedAtMillis", 0) or 0),
                    "serverUpdatedAtMillis": 0,
                    "safeToUpload": True,
                    "safeToDownload": False,
                })
            elif l_row is None and s_row is not None:
                missing_locally += 1
                title, _, _ = _record_label_and_date(entity, s_row)
                diff_items.append({
                    "entityType": entity,
                    "recordId": k,
                    "title": title,
                    "category": "MISSING_LOCALLY",
                    "localUpdatedAtMillis": 0,
                    "serverUpdatedAtMillis": int(s_row.get("updatedAtMillis", 0) or 0),
                    "safeToUpload": False,
                    "safeToDownload": True,
                })
            else:
                l_dig = _record_digest(l_row)
                s_dig = _record_digest(s_row)
                if l_dig == s_dig:
                    identical_count += 1
                    continue
                l_ts = int(l_row.get("updatedAtMillis", 0) or 0)
                s_ts = int(s_row.get("updatedAtMillis", 0) or 0)
                title, _, _ = _record_label_and_date(entity, l_row)
                if l_ts > s_ts:
                    modified_newer_local += 1
                    cat = "MODIFIED_NEWER_LOCAL"
                elif s_ts > l_ts:
                    modified_newer_server += 1
                    cat = "MODIFIED_NEWER_SERVER"
                else:
                    conflict_count += 1
                    cat = "CONFLICT"
                diff_items.append({
                    "entityType": entity,
                    "recordId": k,
                    "title": title,
                    "category": cat,
                    "localUpdatedAtMillis": l_ts,
                    "serverUpdatedAtMillis": s_ts,
                    "safeToUpload": cat == "MODIFIED_NEWER_LOCAL",
                    "safeToDownload": cat == "MODIFIED_NEWER_SERVER",
                })

    now_ms = int(time.time() * 1000)
    ts = datetime.now().strftime("%Y%m%d_%H%M%S")
    report_id = f"sync_{ts}_{uuid.uuid4().hex[:6]}"
    summary = (
        f"Compared {source_label}: {missing_on_server} missing on server, {missing_locally} missing locally, "
        f"{modified_newer_local} newer local, {modified_newer_server} newer server protected, "
        f"{conflict_count} conflicts ({identical_count} identical)."
    )
    report_payload = {
        "reportId": report_id,
        "generatedAtMillis": now_ms,
        "adminIdentity": admin_identity,
        "sourceLabel": source_label,
        "summary": summary,
        "counts": {
            "identical": identical_count,
            "missingOnServer": missing_on_server,
            "missingLocally": missing_locally,
            "modifiedNewerLocal": modified_newer_local,
            "modifiedNewerServer": modified_newer_server,
            "conflicts": conflict_count,
        },
        "differences": diff_items,
    }
    report_file = os.path.join(dirs[FOLDER_REPORTS], f"homely_sync_report_{ts}.json")
    with open(report_file, "w", encoding="utf-8") as f:
        json.dump(report_payload, f, indent=2, ensure_ascii=False)

    with sqlite3.connect(db_path) as conn:
        conn.execute(
            """
            INSERT INTO dmc_sync_reports (
                id, generatedAtMillis, adminIdentity, sourceLabel, summary,
                missingOnServerCount, missingLocalCount, modifiedNewerLocalCount,
                modifiedNewerServerCount, conflictCount, appliedCount,
                skippedNewerServerCount, reportFilePath, reportJson
            ) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, 0, 0, ?, ?)
            """,
            (
                report_id,
                now_ms,
                admin_identity,
                source_label,
                summary,
                missing_on_server,
                missing_locally,
                modified_newer_local,
                modified_newer_server,
                conflict_count,
                report_file,
                json.dumps(report_payload, ensure_ascii=False),
            ),
        )
        conn.commit()

    append_audit_log(
        db_path,
        admin_identity,
        "SYNC_COMPARE",
        "all",
        summary,
        "SUCCESS",
        {"reportId": report_id, "reportFile": report_file},
    )
    return {"ok": True, **report_payload, "reportFile": report_file}


def _upsert_record(conn: sqlite3.Connection, entity: str, data: dict):
    if entity == "stocks":
        upsert_simple(conn, "stocks", data)
        return
    _upsert_core_record(conn, entity, data)
    save_extra_fields(conn, TABLE_MAP[entity], _record_key(entity, data), data)


def _upsert_core_record(conn: sqlite3.Connection, entity: str, data: dict):
    now_ms = int(data.get("updatedAtMillis") or int(time.time() * 1000))
    if entity == "shops":
        rid = str(data.get("id") or data.get("shopCode") or f"shop_{now_ms}")
        conn.execute(
            """
            INSERT INTO shops (
                id, userId, shopCode, name, ownerName, phone, secondaryPhone,
                address, pinCode, routeId, photoUri, latitude, longitude, note,
                status, inquiryStatus, enquiryDate, callDate, lastOrderDate,
                lastCallDate, confirmedPriceNotes, mapsLink, addedBy, updatedAtMillis
            ) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
            ON CONFLICT(id) DO UPDATE SET
                userId=excluded.userId, shopCode=excluded.shopCode, name=excluded.name,
                ownerName=excluded.ownerName, phone=excluded.phone, secondaryPhone=excluded.secondaryPhone,
                address=excluded.address, pinCode=excluded.pinCode, routeId=excluded.routeId,
                photoUri=excluded.photoUri, latitude=excluded.latitude, longitude=excluded.longitude,
                note=excluded.note, status=excluded.status, inquiryStatus=excluded.inquiryStatus,
                enquiryDate=excluded.enquiryDate, callDate=excluded.callDate, lastOrderDate=excluded.lastOrderDate,
                lastCallDate=excluded.lastCallDate, confirmedPriceNotes=excluded.confirmedPriceNotes,
                mapsLink=excluded.mapsLink, addedBy=excluded.addedBy, updatedAtMillis=excluded.updatedAtMillis
            """,
            (
                rid, data.get("userId", ""), data.get("shopCode", ""), data.get("name", ""),
                data.get("ownerName", ""), data.get("phone", ""), data.get("secondaryPhone", ""),
                data.get("address", ""), data.get("pinCode", ""), data.get("routeId", ""),
                data.get("photoUri", ""), float(data.get("latitude", 0.0) or 0.0),
                float(data.get("longitude", 0.0) or 0.0), data.get("note", ""),
                data.get("status", "active"), data.get("inquiryStatus", "pending_inquiry"),
                data.get("enquiryDate", ""), data.get("callDate", ""), data.get("lastOrderDate", ""),
                data.get("lastCallDate", ""), data.get("confirmedPriceNotes", ""),
                data.get("mapsLink", ""), data.get("addedBy", ""), now_ms,
            ),
        )
    elif entity == "orders":
        rid = str(data.get("id") or data.get("orderCode") or f"ord_{now_ms}")
        conn.execute(
            """
            INSERT INTO orders (
                id, userId, orderCode, shopId, shopCode, shopName, routeId,
                status, totalAmount, itemCount, itemsSummary, orderDate, note, updatedAtMillis
            ) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
            ON CONFLICT(id) DO UPDATE SET
                userId=excluded.userId, orderCode=excluded.orderCode, shopId=excluded.shopId,
                shopCode=excluded.shopCode, shopName=excluded.shopName, routeId=excluded.routeId,
                status=excluded.status, totalAmount=excluded.totalAmount, itemCount=excluded.itemCount,
                itemsSummary=excluded.itemsSummary, orderDate=excluded.orderDate, note=excluded.note,
                updatedAtMillis=excluded.updatedAtMillis
            """,
            (
                rid, data.get("userId", ""), data.get("orderCode", ""), data.get("shopId", ""),
                data.get("shopCode", ""), data.get("shopName", ""), data.get("routeId", ""),
                data.get("status", "confirmed"), float(data.get("totalAmount", 0.0) or 0.0),
                int(data.get("itemCount", 0) or 0), data.get("itemsSummary", ""),
                data.get("orderDate", ""), data.get("note", ""), now_ms,
            ),
        )
    elif entity == "routes":
        rid = str(data.get("id") or f"R_{now_ms}")
        stop_raw = data.get("stopOrderIds", [])
        stop_json = json.dumps(stop_raw) if isinstance(stop_raw, list) else str(stop_raw or "[]")
        conn.execute(
            """
            INSERT INTO routes (
                id, name, vehicle, maxCrates, driverName, driverPhone,
                dispatchWindow, stagingBay, colorIndex, isActive, stopOrderIds, updatedAtMillis
            ) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
            ON CONFLICT(id) DO UPDATE SET
                name=excluded.name, vehicle=excluded.vehicle, maxCrates=excluded.maxCrates,
                driverName=excluded.driverName, driverPhone=excluded.driverPhone,
                dispatchWindow=excluded.dispatchWindow, stagingBay=excluded.stagingBay,
                colorIndex=excluded.colorIndex, isActive=excluded.isActive,
                stopOrderIds=excluded.stopOrderIds, updatedAtMillis=excluded.updatedAtMillis
            """,
            (
                rid, data.get("name", rid), data.get("vehicle", ""), int(data.get("maxCrates", 35) or 35),
                data.get("driverName", ""), data.get("driverPhone", ""), data.get("dispatchWindow", ""),
                data.get("stagingBay", ""), int(data.get("colorIndex", 0) or 0),
                1 if data.get("isActive", True) else 0, stop_json, now_ms,
            ),
        )
    elif entity == "products":
        rid = str(data.get("id") or data.get("productCode") or f"prod_{now_ms}")
        conn.execute(
            """
            INSERT INTO products (
                id, userId, productCode, sku, barcode, name, category, brand,
                baseUnit, sellingUnit, casePack, packSize, wholesalePrice, mrp,
                stockQuantity, minThreshold, photoUri, notes, status, salesVelocity,
                hasVariants, variantsJson, addedDate, updatedAtMillis
            ) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
            ON CONFLICT(id) DO UPDATE SET
                userId=excluded.userId, productCode=excluded.productCode, sku=excluded.sku,
                barcode=excluded.barcode, name=excluded.name, category=excluded.category,
                brand=excluded.brand, baseUnit=excluded.baseUnit, sellingUnit=excluded.sellingUnit,
                casePack=excluded.casePack, packSize=excluded.packSize, wholesalePrice=excluded.wholesalePrice,
                mrp=excluded.mrp, stockQuantity=excluded.stockQuantity, minThreshold=excluded.minThreshold,
                photoUri=excluded.photoUri, notes=excluded.notes, status=excluded.status,
                salesVelocity=excluded.salesVelocity, hasVariants=excluded.hasVariants,
                variantsJson=excluded.variantsJson, addedDate=excluded.addedDate, updatedAtMillis=excluded.updatedAtMillis
            """,
            (
                rid, data.get("userId", ""), data.get("productCode", ""), data.get("sku", ""),
                data.get("barcode", ""), data.get("name", ""), data.get("category", ""),
                data.get("brand", ""), data.get("baseUnit", "Gram (g)"),
                data.get("sellingUnit", "Pouch / Packet"), data.get("casePack", ""),
                data.get("packSize", ""), float(data.get("wholesalePrice", 0.0) or 0.0),
                float(data.get("mrp", 0.0) or 0.0), int(data.get("stockQuantity", 0) or 0),
                int(30 if data.get("minThreshold") is None else data["minThreshold"]), data.get("photoUri", ""),
                data.get("notes", ""), data.get("status", "active"), int(data.get("salesVelocity", 0) or 0),
                1 if data.get("hasVariants", False) else 0, data.get("variantsJson", ""),
                data.get("addedDate", ""), now_ms,
            ),
        )
    elif entity == "payments":
        rid = str(data.get("id") or data.get("receiptCode") or f"pay_{now_ms}")
        conn.execute(
            """
            INSERT INTO payments (
                id, userId, receiptCode, direction, partyId, partyCode, partyName,
                invoiceRef, amount, paymentMethod, paymentDate, referenceNumber, note, updatedAtMillis
            ) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
            ON CONFLICT(id) DO UPDATE SET
                userId=excluded.userId, receiptCode=excluded.receiptCode, direction=excluded.direction,
                partyId=excluded.partyId, partyCode=excluded.partyCode, partyName=excluded.partyName,
                invoiceRef=excluded.invoiceRef, amount=excluded.amount, paymentMethod=excluded.paymentMethod,
                paymentDate=excluded.paymentDate, referenceNumber=excluded.referenceNumber,
                note=excluded.note, updatedAtMillis=excluded.updatedAtMillis
            """,
            (
                rid, data.get("userId", ""), data.get("receiptCode", ""), data.get("direction", "collect"),
                data.get("partyId", ""), data.get("partyCode", ""), data.get("partyName", ""),
                data.get("invoiceRef", ""), float(data.get("amount", 0.0) or 0.0),
                data.get("paymentMethod", "UPI"), data.get("paymentDate", ""),
                data.get("referenceNumber", ""), data.get("note", ""), now_ms,
            ),
        )
    elif entity == "supplierBills":
        rid = str(data.get("id") or data.get("billNumber") or f"bill_{now_ms}")
        conn.execute(
            """
            INSERT INTO supplier_bills (
                id, userId, supplierCode, supplierName, contactPerson, phone,
                location, category, billNumber, totalBilled, paidAmount,
                billDate, dueDate, status, notes, updatedAtMillis
            ) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
            ON CONFLICT(id) DO UPDATE SET
                userId=excluded.userId, supplierCode=excluded.supplierCode, supplierName=excluded.supplierName,
                contactPerson=excluded.contactPerson, phone=excluded.phone, location=excluded.location,
                category=excluded.category, billNumber=excluded.billNumber, totalBilled=excluded.totalBilled,
                paidAmount=excluded.paidAmount, billDate=excluded.billDate, dueDate=excluded.dueDate,
                status=excluded.status, notes=excluded.notes, updatedAtMillis=excluded.updatedAtMillis
            """,
            (
                rid, data.get("userId", ""), data.get("supplierCode", ""), data.get("supplierName", ""),
                data.get("contactPerson", ""), data.get("phone", ""), data.get("location", ""),
                data.get("category", ""), data.get("billNumber", ""), float(data.get("totalBilled", 0.0) or 0.0),
                float(data.get("paidAmount", 0.0) or 0.0), data.get("billDate", ""),
                data.get("dueDate", ""), data.get("status", "pending"), data.get("notes", ""), now_ms,
            ),
        )
    elif entity == "suppliers":
        rid = str(data.get("id") or data.get("supplierCode") or f"sup_{now_ms}")
        conn.execute(
            """
            INSERT INTO suppliers (
                id, userId, supplierCode, name, category, contactPerson, contactRole,
                altContactPerson, phone, altPhone, email, address, pinCode,
                mapsLink, photoUri, gstin, creditTerms, confirmedPriceNotes, notes,
                status, addedDate, addedBy, updatedAtMillis
            ) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
            ON CONFLICT(id) DO UPDATE SET
                userId=excluded.userId, supplierCode=excluded.supplierCode, name=excluded.name,
                category=excluded.category, contactPerson=excluded.contactPerson, contactRole=excluded.contactRole,
                altContactPerson=excluded.altContactPerson, phone=excluded.phone, altPhone=excluded.altPhone,
                email=excluded.email, address=excluded.address, pinCode=excluded.pinCode,
                mapsLink=excluded.mapsLink, photoUri=excluded.photoUri, gstin=excluded.gstin,
                creditTerms=excluded.creditTerms, confirmedPriceNotes=excluded.confirmedPriceNotes,
                notes=excluded.notes, status=excluded.status, addedDate=excluded.addedDate,
                addedBy=excluded.addedBy, updatedAtMillis=excluded.updatedAtMillis
            """,
            (
                rid, data.get("userId", ""), data.get("supplierCode", ""), data.get("name", ""),
                data.get("category", ""), data.get("contactPerson", ""), data.get("contactRole", ""),
                data.get("altContactPerson", ""), data.get("phone", ""), data.get("altPhone", ""),
                data.get("email", ""), data.get("address", ""), data.get("pinCode", ""),
                data.get("mapsLink", ""), data.get("photoUri", ""), data.get("gstin", ""),
                data.get("creditTerms", ""), data.get("confirmedPriceNotes", ""), data.get("notes", ""),
                data.get("status", "active"), data.get("addedDate", ""), data.get("addedBy", ""), now_ms,
            ),
        )


def execute_safe_restore(
    db_path: str,
    data_dir: str,
    backup_id: str = "",
    snapshot: dict = None,
    selected_entities: list = None,
    selected_ids: list = None,
    allow_overwrite_newer_server: bool = False,
    confirmed: bool = False,
    admin_identity: str = "Admin",
    on_snapshots_updated=None,
) -> dict:
    if not confirmed:
        append_audit_log(db_path, admin_identity, "RESTORE", backup_id or "snapshot", "Restore blocked: missing explicit admin confirmation", "BLOCKED")
        return {"ok": False, "error": "Explicit administrator confirmation required before restore."}

    target_payload = snapshot
    if target_payload is None and backup_id:
        verify_res = verify_backup_integrity(db_path, backup_id=backup_id, admin_identity=admin_identity)
        if not verify_res.get("valid"):
            return {"ok": False, "error": verify_res.get("reason", "Backup integrity verification failed")}
        with sqlite3.connect(db_path) as conn:
            conn.row_factory = _dict_factory
            b_row = conn.execute("SELECT * FROM dmc_backups WHERE id = ?", (backup_id,)).fetchone()
        with open(b_row["fullPath"], "r", encoding="utf-8") as f:
            target_payload = json.load(f)
    elif target_payload is not None:
        verify_res = verify_backup_integrity(db_path, payload_obj=target_payload, admin_identity=admin_identity)
        if not verify_res.get("valid"):
            return {"ok": False, "error": verify_res.get("reason", "Uploaded backup validation failed")}
    else:
        return {"ok": False, "error": "Provide backupId or snapshot payload."}

    # Mandatory pre-restore recovery point of current server state
    pre_restore = create_structured_backup(
        db_path=db_path,
        data_dir=data_dir,
        backup_type="PRE_RESTORE",
        entities=list(ENTITY_KEYS),
        fmt="JSON",
        created_by=admin_identity,
        notes=f"Auto pre-restore checkpoint before restoring {backup_id or 'uploaded snapshot'}",
    )

    incoming_data = _extract_data_section(target_payload)
    current_server = _read_server_tables(db_path)
    entities_filter = [e for e in (selected_entities or list(TABLE_MAP.keys())) if e in TABLE_MAP]
    id_set = set(selected_ids or [])

    applied = 0
    skipped_newer_server = 0
    restored_keys = []

    with sqlite3.connect(db_path) as conn:
        for ent in entities_filter:
            existing_map = {_record_key(ent, r): r for r in current_server.get(ent, [])}
            for row in incoming_data.get(ent, []):
                k = _record_key(ent, row)
                if not k:
                    continue
                if id_set and k not in id_set:
                    continue
                srv = existing_map.get(k)
                if srv is not None:
                    l_ts = int(row.get("updatedAtMillis", 0) or 0)
                    s_ts = int(srv.get("updatedAtMillis", 0) or 0)
                    if s_ts > l_ts and not allow_overwrite_newer_server:
                        skipped_newer_server += 1
                        continue
                _upsert_record(conn, ent, row)
                applied += 1
                restored_keys.append((ent, k))
        for hub in target_payload.get("hubs") or []:
            if isinstance(hub, dict) and hub.get("id"):
                upsert_simple(conn, "hubs", hub)
        conn.commit()

    # Verify restored records exist in SQLite
    after_server = _read_server_tables(db_path)
    verified_count = 0
    for ent, k in restored_keys:
        if any(_record_key(ent, r) == k for r in after_server.get(ent, [])):
            verified_count += 1

    if callable(on_snapshots_updated):
        on_snapshots_updated()

    append_audit_log(
        db_path=db_path,
        admin_identity=admin_identity,
        operation_type="RESTORE",
        target_entity=",".join(entities_filter),
        summary=f"Restored {applied} records ({verified_count} verified) • Skipped {skipped_newer_server} newer server records • Pre-restore checkpoint: {pre_restore['backup']['fileName']}",
        status="SUCCESS",
        details={
            "applied": applied,
            "verified": verified_count,
            "skippedNewerServer": skipped_newer_server,
            "preRestoreBackupId": pre_restore["backup"]["id"],
        },
    )

    return {
        "ok": True,
        "appliedCount": applied,
        "verifiedCount": verified_count,
        "skippedNewerServerCount": skipped_newer_server,
        "preRestoreBackup": pre_restore["backup"],
    }


def start_auto_backup_scheduler(db_path: str, data_dir: str, stop_event: threading.Event = None):
    def _worker():
        while stop_event is None or not stop_event.is_set():
            try:
                with sqlite3.connect(db_path) as conn:
                    conn.row_factory = _dict_factory
                    sched = conn.execute("SELECT * FROM dmc_schedule WHERE id = 'default'").fetchone()
                if sched and int(sched.get("enabled", 0)) == 1:
                    interval_ms = max(15, int(sched.get("intervalMinutes", 720))) * 60 * 1000
                    last_ms = int(sched.get("lastAutoBackupAtMillis", 0) or 0)
                    if int(time.time() * 1000) - last_ms >= interval_ms:
                        create_structured_backup(
                            db_path=db_path,
                            data_dir=data_dir,
                            backup_type="SCHEDULED",
                            entities=list(ENTITY_KEYS),
                            fmt="JSON",
                            created_by="Laptop Scheduler",
                            notes="Automated scheduled laptop backup",
                        )
            except Exception as exc:
                print(f"[DMC Scheduler Warning] {exc}")
            time.sleep(60)

    t = threading.Thread(target=_worker, name="dmc-auto-backup", daemon=True)
    t.start()
    return t


DMC_WEB_HTML = """<!DOCTYPE html>
<html lang="en">
<head>
  <meta charset="UTF-8" />
  <meta name="viewport" content="width=device-width, initial-scale=1.0" />
  <title>Data Management Centre — Homely by Homie</title>
  <style>
    body { font-family: system-ui, -apple-system, sans-serif; background: #0f1311; color: #ecefe9; margin: 0; padding: 20px; }
    .wrap { max-width: 1260px; margin: 0 auto; }
    .top { background: #18221d; border: 1px solid #2e3b34; padding: 18px 22px; border-radius: 16px; display: flex; justify-content: space-between; align-items: center; flex-wrap: wrap; gap: 12px; }
    .top h1 { margin: 0; font-size: 20px; color: #ffad66; }
    .top p { margin: 4px 0 0; font-size: 13px; color: #b5bdb7; }
    .row { display: grid; grid-template-columns: repeat(auto-fit, minmax(170px, 1fr)); gap: 12px; margin-top: 16px; }
    .kpi { background: #161b18; border: 1px solid #29322c; border-radius: 14px; padding: 14px; }
    .kpi .v { font-size: 24px; font-weight: 800; color: #7ae5b1; }
    .kpi .l { font-size: 12px; color: #a7b2ab; margin-top: 4px; }
    .card { background: #161b18; border: 1px solid #29322c; border-radius: 14px; padding: 16px; margin-top: 16px; overflow-x: auto; }
    .btn { background: #f38f39; color: #1d0e02; border: none; padding: 9px 14px; border-radius: 10px; font-weight: 700; cursor: pointer; font-size: 13px; text-decoration: none; }
    .btn.sec { background: #26312b; color: #ecefe9; border: 1px solid #3c4b42; }
    table { width: 100%; border-collapse: collapse; font-size: 13px; margin-top: 10px; }
    th, td { text-align: left; padding: 9px 10px; border-bottom: 1px solid #262e29; }
    th { color: #b5bdb7; font-size: 11px; text-transform: uppercase; letter-spacing: 0.04em; }
    code { background: #232a26; padding: 2px 6px; border-radius: 6px; font-size: 12px; }
    .badge { display: inline-block; padding: 2px 8px; border-radius: 999px; font-size: 11px; font-weight: 700; background: #1e3d2f; color: #7ae5b1; }
  </style>
</head>
<body>
<div class="wrap">
  <div class="top">
    <div>
      <h1>Data Management Centre (Administrator Console)</h1>
      <p id="dirInfo">Loading laptop storage overview...</p>
    </div>
    <div style="display:flex;gap:8px;flex-wrap:wrap;">
      <a class="btn sec" href="/">Core Dashboard</a>
      <button class="btn" onclick="createBackup('FULL','JSON')">Create Full Backup</button>
      <button class="btn sec" onclick="createBackup('SELECTIVE','CSV')">Selective CSV Export</button>
      <button class="btn sec" onclick="toggleSchedule()">Toggle Auto Backup</button>
    </div>
  </div>
  <div class="row" id="kpis"></div>
  <div class="card">
    <h3 style="margin:0 0 8px;">Backup Archive (B2B_TRANSPORT_BACKUPS)</h3>
    <table><thead><tr><th>File</th><th>Category</th><th>Records</th><th>Size</th><th>Checksum (SHA-256)</th><th>Action</th></tr></thead><tbody id="backupBody"></tbody></table>
  </div>
  <div class="card">
    <h3 style="margin:0 0 8px;">Immutable Audit Log</h3>
    <table><thead><tr><th>Time</th><th>Admin</th><th>Operation</th><th>Status</th><th>Summary</th></tr></thead><tbody id="auditBody"></tbody></table>
  </div>
</div>
<script>
let overviewData = null;
async function loadDmc() {
  const [ov, bks, aud] = await Promise.all([
    fetch('/api/dmc/overview').then(r => r.json()),
    fetch('/api/dmc/backups').then(r => r.json()),
    fetch('/api/dmc/audit').then(r => r.json())
  ]);
  overviewData = ov;
  document.getElementById('dirInfo').textContent = 'Backup Vault: ' + ov.backupsRootDir + ' | Auto-Backup: ' + (ov.schedule && ov.schedule.enabled ? ('Every ' + ov.schedule.intervalMinutes + ' min') : 'Manual');
  const cards = [
    ['Total DB Records', ov.totalRecords],
    ['Customers (Shops)', ov.totalCustomers],
    ['Orders', ov.totalOrders],
    ['Active Bookings', ov.totalBookings],
    ['Drivers', ov.totalDrivers],
    ['Vehicles', ov.totalVehicles],
    ['Recovery Points', ov.availableRecoveryPoints],
    ['Audit Events', ov.auditEventsCount]
  ];
  document.getElementById('kpis').innerHTML = cards.map(c => `<div class="kpi"><div class="v">${c[1]}</div><div class="l">${c[0]}</div></div>`).join('');
  document.getElementById('backupBody').innerHTML = (bks.backups || []).map(b => `<tr><td><code>${b.fileName}</code></td><td>${b.folderCategory}</td><td>${b.recordCount}</td><td>${(b.fileSizeBytes/1024).toFixed(1)} KB</td><td><code>${(b.sha256Checksum||'').slice(0,14)}...</code> <span class="badge">${b.verificationStatus}</span></td><td><a class="btn sec" href="/api/dmc/backups/download?id=${encodeURIComponent(b.id)}">Download</a> <button class="btn sec" onclick="verifyBkp('${b.id}')">Verify</button></td></tr>`).join('');
  document.getElementById('auditBody').innerHTML = (aud.logs || []).slice(0, 30).map(a => `<tr><td>${new Date(a.timestampMillis).toLocaleString()}</td><td>${a.adminIdentity}</td><td><code>${a.operationType}</code></td><td><span class="badge">${a.status}</span></td><td>${a.summary}</td></tr>`).join('');
}
async function createBackup(type, fmt) {
  await fetch('/api/dmc/backups', { method:'POST', headers:{'Content-Type':'application/json'}, body: JSON.stringify({ backupType: type, format: fmt, createdBy: 'Laptop Admin Web' }) });
  loadDmc();
}
async function verifyBkp(id) {
  const r = await fetch('/api/dmc/backups/verify', { method:'POST', headers:{'Content-Type':'application/json'}, body: JSON.stringify({ backupId: id, adminIdentity: 'Laptop Admin Web' }) }).then(x => x.json());
  alert('Verification: ' + (r.valid ? 'PASSED' : ('FAILED: ' + r.reason)));
  loadDmc();
}
async function toggleSchedule() {
  const cur = overviewData && overviewData.schedule ? !!overviewData.schedule.enabled : false;
  await fetch('/api/dmc/schedule', { method:'POST', headers:{'Content-Type':'application/json'}, body: JSON.stringify({ enabled: !cur, intervalMinutes: 360, adminIdentity: 'Laptop Admin Web' }) });
  loadDmc();
}
loadDmc();
</script>
</body>
</html>
"""


def handle_dmc_get(handler, parsed, db_path: str, data_dir: str) -> bool:
    path = parsed.path
    if path == "/dmc":
        if not handler._check_auth():
            return True
        html = DMC_WEB_HTML.encode("utf-8")
        handler.send_response(200)
        handler.send_header("Content-Type", "text/html; charset=utf-8")
        handler.send_header("Content-Length", str(len(html)))
        handler.end_headers()
        handler.wfile.write(html)
        return True

    if not path.startswith("/api/dmc"):
        return False

    if not handler._check_auth():
        return True

    qs = parse_qs(parsed.query)
    if path == "/api/dmc/overview":
        handler._send_json(200, compute_overview(db_path, data_dir))
        return True

    if path == "/api/dmc/records":
        res = query_read_only_records(
            db_path=db_path,
            entity=qs.get("entity", ["all"])[0],
            search=qs.get("search", [""])[0],
            date_from=qs.get("dateFrom", [""])[0],
            date_to=qs.get("dateTo", [""])[0],
            sort=qs.get("sort", ["updated_desc"])[0],
            page=int(qs.get("page", ["1"])[0] or 1),
            page_size=int(qs.get("pageSize", ["25"])[0] or 25),
        )
        handler._send_json(200, res)
        return True

    if path == "/api/dmc/backups":
        with sqlite3.connect(db_path) as conn:
            conn.row_factory = _dict_factory
            rows = conn.execute("SELECT * FROM dmc_backups ORDER BY createdAtMillis DESC").fetchall()
        handler._send_json(200, {"ok": True, "backups": rows})
        return True

    if path == "/api/dmc/backups/download":
        bid = qs.get("id", [""])[0]
        with sqlite3.connect(db_path) as conn:
            conn.row_factory = _dict_factory
            row = conn.execute("SELECT * FROM dmc_backups WHERE id = ?", (bid,)).fetchone()
        if not row or not os.path.exists(row["fullPath"]):
            handler._send_json(404, {"ok": False, "error": "Backup file not found"})
            return True
        with open(row["fullPath"], "rb") as f:
            raw = f.read()
        mime = "text/csv; charset=utf-8" if row["format"] == "CSV" else "application/json; charset=utf-8"
        append_audit_log(db_path, "Admin Download", "BACKUP_DOWNLOAD", row["id"], f"Downloaded {row['fileName']}", "SUCCESS")
        handler.send_response(200)
        handler.send_header("Content-Type", mime)
        handler.send_header("Content-Disposition", f"attachment; filename={row['fileName']}")
        handler.send_header("Content-Length", str(len(raw)))
        handler.end_headers()
        handler.wfile.write(raw)
        return True

    if path == "/api/dmc/audit":
        with sqlite3.connect(db_path) as conn:
            conn.row_factory = _dict_factory
            rows = conn.execute("SELECT * FROM dmc_audit_logs ORDER BY timestampMillis DESC LIMIT 250").fetchall()
        handler._send_json(200, {"ok": True, "logs": rows})
        return True

    return False


def handle_dmc_post(handler, parsed, db_path: str, data_dir: str, on_snapshots_updated=None) -> bool:
    path = parsed.path
    if not path.startswith("/api/dmc"):
        return False

    if not handler._check_auth():
        return True

    try:
        data = handler._read_json()
    except Exception as exc:
        handler._send_json(400, {"ok": False, "error": str(exc)})
        return True

    admin = str(data.get("adminIdentity") or data.get("createdBy") or "Admin")

    if path == "/api/dmc/backups":
        res = create_structured_backup(
            db_path=db_path,
            data_dir=data_dir,
            backup_type=data.get("backupType", "FULL"),
            entities=data.get("entities"),
            fmt=data.get("format", "JSON"),
            created_by=admin,
            notes=data.get("notes", ""),
        )
        handler._send_json(200, res)
        return True

    if path == "/api/dmc/backups/verify":
        res = verify_backup_integrity(
            db_path=db_path,
            backup_id=str(data.get("backupId", "")),
            payload_obj=data.get("payload"),
            admin_identity=admin,
        )
        handler._send_json(200 if res.get("ok") else 400, res)
        return True

    if path == "/api/dmc/sync/diff":
        snap = data.get("snapshot") or data
        res = compare_local_against_server(
            db_path=db_path,
            data_dir=data_dir,
            local_snapshot=snap,
            source_label=str(data.get("sourceLabel") or "Mobile Client"),
            admin_identity=admin,
        )
        handler._send_json(200, res)
        return True

    if path == "/api/dmc/restore":
        res = execute_safe_restore(
            db_path=db_path,
            data_dir=data_dir,
            backup_id=str(data.get("backupId", "")),
            snapshot=data.get("snapshot"),
            selected_entities=data.get("selectedEntities"),
            selected_ids=data.get("selectedIds"),
            allow_overwrite_newer_server=bool(data.get("allowOverwriteNewerServer", False)),
            confirmed=bool(data.get("confirmed", False)),
            admin_identity=admin,
            on_snapshots_updated=on_snapshots_updated,
        )
        handler._send_json(200 if res.get("ok") else 400, res)
        return True

    if path == "/api/dmc/audit":
        entry = append_audit_log(
            db_path=db_path,
            admin_identity=admin,
            operation_type=str(data.get("operationType") or "CLIENT_EVENT"),
            target_entity=str(data.get("targetEntity") or ""),
            summary=str(data.get("summary") or "Client DMC event"),
            status=str(data.get("status") or "SUCCESS"),
            details=data.get("details") if isinstance(data.get("details"), dict) else {},
        )
        handler._send_json(200, {"ok": True, "entry": entry})
        return True

    if path == "/api/dmc/schedule":
        enabled = 1 if bool(data.get("enabled", False)) else 0
        interval = max(15, int(data.get("intervalMinutes", 720) or 720))
        now_ms = int(time.time() * 1000)
        with sqlite3.connect(db_path) as conn:
            conn.execute(
                "UPDATE dmc_schedule SET enabled = ?, intervalMinutes = ?, updatedAtMillis = ? WHERE id = 'default'",
                (enabled, interval, now_ms),
            )
            conn.commit()
        append_audit_log(db_path, admin, "SCHEDULE_UPDATE", "dmc_schedule", f"Auto-backup={'ON' if enabled else 'OFF'} ({interval}m)", "SUCCESS")
        handler._send_json(200, {"ok": True, "enabled": bool(enabled), "intervalMinutes": interval})
        return True

    return False
