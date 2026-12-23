#!/usr/bin/env python3
r"""
Homely by Homie Laptop Local Server (Zero-Dependency Python 3 + SQLite)

Windows target folder:
    D:\IDEAS AND PLANS\1 BANANA CHIPS\LOCAL SERVER

Run on Windows:
    Double-click start_homely_server.bat
    or run: python server.py

Features:
- Stores SQLite database + live JSON & CSV snapshots inside DATA_DIR
  (defaults on Windows to D:\IDEAS AND PLANS\1 BANANA CHIPS\LOCAL SERVER when D:\ is present)
- REST API compatible with Homely by Homie Android App:
    GET    /api/health
    GET    /api/shops
    POST   /api/shops
    DELETE /api/shops/<id>
    GET    /api/orders
    POST   /api/orders
    GET    /api/routes
    POST   /api/routes
    GET    /api/export.csv
    GET    /api/export.json
- Built-in Web Dashboard at http://localhost:8787/
- Password protected: the password is kept in server_password.txt inside DATA_DIR
  (created automatically on first start). Change it with change_password.bat.
"""

import argparse
import base64
import csv
import hmac
import io
import json
import os
import secrets
import socket
import sqlite3
import sys
import time
from datetime import datetime
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer
from urllib.parse import urlparse

try:
    import dmc_extension
except ImportError:
    dmc_extension = None

try:
    import records_extension
except ImportError:
    records_extension = None

DEFAULT_WINDOWS_DIR = r"D:\IDEAS AND PLANS\1 BANANA CHIPS\LOCAL SERVER"
PORT = int(os.environ.get("HOMELY_PORT") or os.environ.get("SNACKROUTE_PORT", "8787"))
API_TOKEN = (os.environ.get("HOMELY_TOKEN") or os.environ.get("SNACKROUTE_TOKEN", "")).strip()


def resolve_data_dir(cli_dir: str = "") -> str:
    if cli_dir.strip():
        target = os.path.abspath(cli_dir.strip())
    elif os.environ.get("HOMELY_DATA_DIR", "").strip():
        target = os.path.abspath(os.environ["HOMELY_DATA_DIR"].strip())
    elif os.environ.get("SNACKROUTE_DATA_DIR", "").strip():
        target = os.path.abspath(os.environ["SNACKROUTE_DATA_DIR"].strip())
    elif os.name == "nt" and os.path.exists("D:\\"):
        target = DEFAULT_WINDOWS_DIR
    else:
        target = os.path.dirname(os.path.abspath(__file__))
    os.makedirs(target, exist_ok=True)
    return target


DATA_DIR = resolve_data_dir()
DB_PATH = os.path.join(DATA_DIR, "homely_laptop.db")
JSON_SNAPSHOT_PATH = os.path.join(DATA_DIR, "homely_data.json")
CSV_SNAPSHOT_PATH = os.path.join(DATA_DIR, "homely_shops.csv")
PASSWORD_FILE_NAME = "server_password.txt"
MIN_PASSWORD_LENGTH = 8


def password_file_path():
    return os.path.join(DATA_DIR, PASSWORD_FILE_NAME)


def password_problem(value):
    """Return why a password cannot be used, or '' when it is fine."""
    if len(value) < MIN_PASSWORD_LENGTH:
        return f"Password must be at least {MIN_PASSWORD_LENGTH} characters."
    if not all(33 <= ord(ch) <= 126 for ch in value):
        return "Use only English letters, numbers and symbols, with no spaces."
    return ""


def save_password(value):
    problem = password_problem(value)
    if problem:
        raise ValueError(problem)
    path = password_file_path()
    temp_path = path + ".tmp"
    with open(temp_path, "w", encoding="utf-8") as f:
        f.write(value + "\n")
    os.replace(temp_path, path)


def load_password():
    """Read on every request, so a changed password works without a restart."""
    if API_TOKEN:
        return API_TOKEN
    try:
        with open(password_file_path(), "r", encoding="utf-8-sig") as f:
            return f.read().strip()
    except (OSError, UnicodeDecodeError):
        return ""


def ensure_password():
    current = load_password()
    if current and (API_TOKEN or not password_problem(current)):
        return current
    alphabet = "abcdefghjkmnpqrstuvwxyz23456789"
    save_password("-".join("".join(secrets.choice(alphabet) for _ in range(4)) for _ in range(3)))
    return load_password()


def change_password_interactive():
    if API_TOKEN:
        print("The password is set by the HOMELY_TOKEN environment variable. Change it there.")
        return 1
    print(f"Current password: {ensure_password()}")
    new_value = input("Type the new password (or press Enter to keep it): ").strip()
    if not new_value:
        print("Password not changed.")
        return 0
    try:
        save_password(new_value)
    except ValueError as exc:
        print(f"Password not changed. {exc}")
        return 1
    print(f"New password saved: {new_value}")
    print("Now enter the same password in the phone app's Access Token box.")
    return 0


def dict_factory(cursor, row):
    return {col[0]: row[idx] for idx, col in enumerate(cursor.description)}


def init_db():
    with sqlite3.connect(DB_PATH) as conn:
        conn.execute(
            """
            CREATE TABLE IF NOT EXISTS shops (
                id TEXT PRIMARY KEY,
                userId TEXT DEFAULT '',
                shopCode TEXT NOT NULL,
                name TEXT NOT NULL,
                ownerName TEXT NOT NULL,
                phone TEXT NOT NULL,
                secondaryPhone TEXT DEFAULT '',
                address TEXT NOT NULL,
                pinCode TEXT DEFAULT '',
                routeId TEXT DEFAULT '',
                photoUri TEXT DEFAULT '',
                latitude REAL DEFAULT 0.0,
                longitude REAL DEFAULT 0.0,
                note TEXT DEFAULT '',
                status TEXT DEFAULT 'active',
                inquiryStatus TEXT DEFAULT 'pending_inquiry',
                enquiryDate TEXT DEFAULT '',
                callDate TEXT DEFAULT '',
                lastOrderDate TEXT DEFAULT '',
                lastCallDate TEXT DEFAULT '',
                confirmedPriceNotes TEXT DEFAULT '',
                mapsLink TEXT DEFAULT '',
                addedBy TEXT DEFAULT '',
                updatedAtMillis INTEGER DEFAULT 0
            )
            """
        )
        conn.execute(
            """
            CREATE TABLE IF NOT EXISTS orders (
                id TEXT PRIMARY KEY,
                userId TEXT DEFAULT '',
                orderCode TEXT NOT NULL,
                shopId TEXT DEFAULT '',
                shopCode TEXT DEFAULT '',
                shopName TEXT DEFAULT '',
                routeId TEXT DEFAULT '',
                status TEXT DEFAULT 'confirmed',
                totalAmount REAL DEFAULT 0.0,
                itemCount INTEGER DEFAULT 0,
                itemsSummary TEXT DEFAULT '',
                orderDate TEXT DEFAULT '',
                note TEXT DEFAULT '',
                updatedAtMillis INTEGER DEFAULT 0
            )
            """
        )
        conn.execute(
            """
            CREATE TABLE IF NOT EXISTS routes (
                id TEXT PRIMARY KEY,
                name TEXT NOT NULL,
                vehicle TEXT DEFAULT '',
                maxCrates INTEGER DEFAULT 35,
                driverName TEXT DEFAULT '',
                driverPhone TEXT DEFAULT '',
                dispatchWindow TEXT DEFAULT '',
                stagingBay TEXT DEFAULT '',
                colorIndex INTEGER DEFAULT 0,
                isActive INTEGER DEFAULT 1,
                stopOrderIds TEXT DEFAULT '[]',
                updatedAtMillis INTEGER DEFAULT 0
            )
            """
        )
        try:
            conn.execute("ALTER TABLE routes ADD COLUMN stopOrderIds TEXT DEFAULT '[]'")
        except sqlite3.OperationalError:
            pass
        conn.execute(
            """
            CREATE TABLE IF NOT EXISTS products (
                id TEXT PRIMARY KEY,
                userId TEXT DEFAULT '',
                productCode TEXT NOT NULL,
                sku TEXT DEFAULT '',
                barcode TEXT DEFAULT '',
                name TEXT NOT NULL,
                category TEXT DEFAULT '',
                brand TEXT DEFAULT '',
                baseUnit TEXT DEFAULT 'Gram (g)',
                sellingUnit TEXT DEFAULT 'Pouch / Packet',
                casePack TEXT DEFAULT '',
                packSize TEXT DEFAULT '',
                wholesalePrice REAL DEFAULT 0.0,
                mrp REAL DEFAULT 0.0,
                stockQuantity INTEGER DEFAULT 0,
                minThreshold INTEGER DEFAULT 30,
                photoUri TEXT DEFAULT '',
                notes TEXT DEFAULT '',
                status TEXT DEFAULT 'active',
                salesVelocity INTEGER DEFAULT 0,
                hasVariants INTEGER DEFAULT 0,
                variantsJson TEXT DEFAULT '',
                addedDate TEXT DEFAULT '',
                updatedAtMillis INTEGER DEFAULT 0
            )
            """
        )
        conn.execute(
            """
            CREATE TABLE IF NOT EXISTS payments (
                id TEXT PRIMARY KEY,
                userId TEXT DEFAULT '',
                receiptCode TEXT NOT NULL,
                direction TEXT DEFAULT 'collect',
                partyId TEXT DEFAULT '',
                partyCode TEXT DEFAULT '',
                partyName TEXT DEFAULT '',
                invoiceRef TEXT DEFAULT '',
                amount REAL DEFAULT 0.0,
                paymentMethod TEXT DEFAULT 'UPI',
                paymentDate TEXT DEFAULT '',
                referenceNumber TEXT DEFAULT '',
                note TEXT DEFAULT '',
                updatedAtMillis INTEGER DEFAULT 0
            )
            """
        )
        conn.execute(
            """
            CREATE TABLE IF NOT EXISTS supplier_bills (
                id TEXT PRIMARY KEY,
                userId TEXT DEFAULT '',
                supplierCode TEXT DEFAULT '',
                supplierName TEXT DEFAULT '',
                contactPerson TEXT DEFAULT '',
                phone TEXT DEFAULT '',
                location TEXT DEFAULT '',
                category TEXT DEFAULT '',
                billNumber TEXT DEFAULT '',
                totalBilled REAL DEFAULT 0.0,
                paidAmount REAL DEFAULT 0.0,
                billDate TEXT DEFAULT '',
                dueDate TEXT DEFAULT '',
                status TEXT DEFAULT 'pending',
                notes TEXT DEFAULT '',
                updatedAtMillis INTEGER DEFAULT 0
            )
            """
        )
        conn.execute(
            """
            CREATE TABLE IF NOT EXISTS suppliers (
                id TEXT PRIMARY KEY,
                userId TEXT DEFAULT '',
                supplierCode TEXT DEFAULT '',
                name TEXT NOT NULL,
                category TEXT DEFAULT '',
                contactPerson TEXT DEFAULT '',
                contactRole TEXT DEFAULT '',
                altContactPerson TEXT DEFAULT '',
                phone TEXT DEFAULT '',
                altPhone TEXT DEFAULT '',
                email TEXT DEFAULT '',
                address TEXT DEFAULT '',
                pinCode TEXT DEFAULT '',
                mapsLink TEXT DEFAULT '',
                photoUri TEXT DEFAULT '',
                gstin TEXT DEFAULT '',
                creditTerms TEXT DEFAULT '',
                confirmedPriceNotes TEXT DEFAULT '',
                notes TEXT DEFAULT '',
                status TEXT DEFAULT 'active',
                addedDate TEXT DEFAULT '',
                addedBy TEXT DEFAULT '',
                updatedAtMillis INTEGER DEFAULT 0
            )
            """
        )
        if dmc_extension is not None:
            dmc_extension.ensure_extra_schema(conn)
        conn.commit()
    if dmc_extension is not None:
        dmc_extension.init_dmc_db(DB_PATH, DATA_DIR)
        if records_extension is not None:
            with sqlite3.connect(DB_PATH) as conn:
                records_extension.init_records(conn)
    write_snapshots()


def decode_route_row(r):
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


def decode_booleans(rows):
    return dmc_extension.decode_booleans(rows) if dmc_extension is not None else rows


def collect_all_data_dict():
    with sqlite3.connect(DB_PATH) as conn:
        conn.row_factory = dict_factory
        shops = conn.execute("SELECT * FROM shops ORDER BY updatedAtMillis DESC").fetchall()
        orders = conn.execute("SELECT * FROM orders ORDER BY updatedAtMillis DESC").fetchall()
        routes = [decode_route_row(r) for r in conn.execute("SELECT * FROM routes ORDER BY colorIndex ASC, id ASC").fetchall()]
        products = conn.execute("SELECT * FROM products ORDER BY updatedAtMillis DESC").fetchall()
        payments = conn.execute("SELECT * FROM payments ORDER BY updatedAtMillis DESC").fetchall()
        supplier_bills = conn.execute("SELECT * FROM supplier_bills ORDER BY updatedAtMillis DESC").fetchall()
        suppliers = decode_booleans(conn.execute("SELECT * FROM suppliers ORDER BY updatedAtMillis DESC").fetchall())
        decode_booleans(products)
        stocks = dmc_extension.read_table(conn, "stocks") if dmc_extension is not None else []
        hubs = dmc_extension.read_table(conn, "hubs") if dmc_extension is not None else []
    return {
        "updatedAtMillis": int(time.time() * 1000),
        "exportedAt": datetime.utcnow().strftime("%Y-%m-%dT%H:%M:%SZ"),
        "dataDir": DATA_DIR,
        "routes": routes,
        "shops": shops,
        "orders": orders,
        "products": products,
        "payments": payments,
        "supplierBills": supplier_bills,
        "suppliers": suppliers,
        "stocks": stocks,
        "hubs": hubs,
    }


def update_records():
    """Log shop and order changes, then refresh the Excel files in the background."""
    if records_extension is None or dmc_extension is None:
        return
    try:
        with sqlite3.connect(DB_PATH, timeout=20) as conn:
            conn.execute("BEGIN IMMEDIATE")
            records_extension.reconcile(conn)
        records_extension.mark_changed()
    except Exception as exc:
        print(f"[Records] Could not log this change, will retry on the next one: {exc}")


def write_snapshots():
    """Keep human-readable JSON & CSV backups synced inside DATA_DIR on every update."""
    update_records()
    try:
        snapshot = collect_all_data_dict()
        shops = snapshot["shops"]

        with open(JSON_SNAPSHOT_PATH, "w", encoding="utf-8") as f:
            json.dump(snapshot, f, indent=2, ensure_ascii=False)

        cols = [
            "id", "shopCode", "name", "ownerName", "phone", "secondaryPhone",
            "address", "pinCode", "routeId", "latitude", "longitude",
            "status", "inquiryStatus", "confirmedPriceNotes", "note", "mapsLink", "addedBy",
        ]
        with open(CSV_SNAPSHOT_PATH, "w", encoding="utf-8", newline="") as f:
            writer = csv.writer(f)
            writer.writerow(cols)
            for s in shops:
                writer.writerow([s.get(c, "") for c in cols])
    except Exception as exc:
        print(f"[Warn] Could not write snapshot files: {exc}")


def create_timestamped_backup():
    snapshot = collect_all_data_dict()
    backups_dir = os.path.join(DATA_DIR, "backups")
    os.makedirs(backups_dir, exist_ok=True)
    ts = datetime.now().strftime("%Y%m%d_%H%M%S")
    backup_path = os.path.join(backups_dir, f"homely_backup_{ts}.json")
    with open(backup_path, "w", encoding="utf-8") as f:
        json.dump(snapshot, f, indent=2, ensure_ascii=False)
    counts = {
        "routes": len(snapshot["routes"]),
        "shops": len(snapshot["shops"]),
        "orders": len(snapshot["orders"]),
        "products": len(snapshot["products"]),
        "payments": len(snapshot["payments"]),
        "supplierBills": len(snapshot["supplierBills"]),
        "suppliers": len(snapshot["suppliers"]),
        "stocks": len(snapshot["stocks"]),
    }
    return {"ok": True, "backupFile": backup_path, "counts": counts}


def get_lan_ips():
    ips = set()
    try:
        hostname = socket.gethostname()
        for info in socket.getaddrinfo(hostname, None):
            ip = info[4][0]
            if ":" not in ip and not ip.startswith("127."):
                ips.add(ip)
    except Exception:
        pass
    try:
        s = socket.socket(socket.AF_INET, socket.SOCK_DGRAM)
        s.connect(("8.8.8.8", 80))
        ips.add(s.getsockname()[0])
        s.close()
    except Exception:
        pass
    return sorted(ips)


DASHBOARD_HTML = """<!DOCTYPE html>
<html lang="en">
<head>
  <meta charset="UTF-8" />
  <meta name="viewport" content="width=device-width, initial-scale=1.0" />
  <title>Homely by Homie Laptop Local Server</title>
  <style>
    body { font-family: system-ui, -apple-system, sans-serif; background: #FAF7F2; color: #1A1F1C; margin: 0; padding: 20px; }
    .wrap { max-width: 1220px; margin: 0 auto; }
    .header { background: #1F4E43; color: #fff; padding: 18px 22px; border-radius: 16px; display: flex; justify-content: space-between; align-items: center; flex-wrap: wrap; gap: 12px; }
    .header h1 { margin: 0; font-size: 20px; }
    .header p { margin: 4px 0 0; opacity: 0.9; font-size: 13px; }
    .actions { display: flex; gap: 8px; flex-wrap: wrap; }
    .btn { background: #D95300; color: #fff; border: none; padding: 9px 14px; border-radius: 10px; font-weight: 600; cursor: pointer; text-decoration: none; font-size: 13px; }
    .btn.secondary { background: #fff; color: #1F4E43; }
    .btn.small { padding: 5px 10px; font-size: 11px; border-radius: 7px; }
    .grid { display: grid; grid-template-columns: 340px 1fr; gap: 16px; margin-top: 16px; align-items: start; }
    @media (max-width: 900px) { .grid { grid-template-columns: 1fr; } }
    .card { background: #fff; border-radius: 14px; padding: 16px; box-shadow: 0 2px 8px rgba(0,0,0,0.06); overflow-x: auto; }
    label { display: block; font-size: 12px; font-weight: 600; margin-top: 10px; color: #5D6560; }
    input, select, textarea { width: 100%; box-sizing: border-box; padding: 8px 10px; border: 1px solid #DCD3C6; border-radius: 8px; margin-top: 4px; font-size: 13px; }
    table { width: 100%; border-collapse: collapse; margin-top: 10px; font-size: 13px; }
    th, td { text-align: left; padding: 8px; border-bottom: 1px solid #F0EAE0; vertical-align: top; }
    th { color: #5D6560; font-size: 12px; }
    .pill { display: inline-block; padding: 2px 8px; border-radius: 999px; background: #CDEEE5; color: #1F4E43; font-size: 11px; font-weight: 700; }
    .meta-bar { background: #EFECE6; padding: 10px 14px; border-radius: 10px; margin-top: 12px; font-size: 12px; color: #3D4540; }
    .status-toast { display:none; margin-top:10px; padding:10px 14px; border-radius:10px; background:#CDEEE5; color:#1F4E43; font-size:12px; font-weight:600; }
    .tabs { display: flex; gap: 6px; flex-wrap: wrap; margin-bottom: 12px; }
    .tab-btn { border: 1px solid #DCD3C6; background: #FAF7F2; color: #3D4540; padding: 7px 12px; border-radius: 999px; font-size: 12px; font-weight: 600; cursor: pointer; }
    .tab-btn.active { background: #1F4E43; color: #fff; border-color: #1F4E43; }
    .tab-panel { display: none; }
    .tab-panel.active { display: block; }
    pre.json-view { background: #F5F1EA; padding: 12px; border-radius: 10px; font-size: 12px; max-height: 520px; overflow: auto; white-space: pre-wrap; word-break: break-word; }
  </style>
</head>
<body>
<div class="wrap">
  <div class="header">
    <div>
      <h1>Homely by Homie Laptop Local Server</h1>
      <p>Live SQLite + JSON + CSV Storage • Safe Backup & Bidirectional Sync</p>
    </div>
    <div class="actions">
      <button class="btn" onclick="createBackup()">Save Snapshot Backup</button>
      <button class="btn secondary" onclick="copyAllJson()">Copy All JSON</button>
      <a class="btn secondary" href="/api/export.csv">Download CSV</a>
      <a class="btn secondary" href="/api/export.json">Download JSON</a>
      <button class="btn secondary" onclick="loadAll()">Refresh</button>
    </div>
  </div>

  <div class="meta-bar" id="serverMeta">Loading server folder & LAN address...</div>
  <div class="status-toast" id="statusToast"></div>

  <div class="grid">
    <div class="card">
      <div style="display:flex;justify-content:space-between;align-items:center;">
        <h3 style="margin:0;" id="formTitle">Add / Update Shop</h3>
        <button class="btn small secondary" type="button" onclick="resetShopForm()">New</button>
      </div>
      <form id="shopForm" onsubmit="saveShop(event)">
        <input type="hidden" id="editingShopId" value="" />
        <label>Shop Code</label>
        <input id="shopCode" placeholder="SHOP-000201" required />
        <label>Shop Name</label>
        <input id="name" placeholder="Kaveri Bakery" required />
        <label>Owner Name</label>
        <input id="ownerName" placeholder="Rajesh" required />
        <label>Phone</label>
        <input id="phone" placeholder="9845012345" required />
        <label>Address</label>
        <textarea id="address" rows="2" placeholder="Main Road, Kannur" required></textarea>
        <label>PIN Code</label>
        <input id="pinCode" placeholder="670001" required />
        <label>Route</label>
        <select id="routeId">
          <option value="R01-KANNUR-BANGALORE">R01-KANNUR-BANGALORE</option>
          <option value="R02-KANNUR-KOZHIKODE">R02-KANNUR-KOZHIKODE</option>
          <option value="R03-BANGALORE-PUNE">R03-BANGALORE-PUNE</option>
          <option value="UNALLOCATED">UNALLOCATED</option>
        </select>
        <label>Notes</label>
        <input id="note" placeholder="Optional delivery note" />
        <button class="btn" style="width:100%;margin-top:14px;" type="submit">Save to Laptop Server</button>
      </form>
    </div>

    <div class="card">
      <div class="tabs">
        <button class="tab-btn active" onclick="switchTab('shops', this)">Shops (<span id="shopCount">0</span>)</button>
        <button class="tab-btn" onclick="switchTab('orders', this)">Orders (<span id="orderCount">0</span>)</button>
        <button class="tab-btn" onclick="switchTab('products', this)">Products (<span id="productCount">0</span>)</button>
        <button class="tab-btn" onclick="switchTab('routes', this)">Routes (<span id="routeCount">0</span>)</button>
        <button class="tab-btn" onclick="switchTab('payments', this)">Payments (<span id="paymentCount">0</span>)</button>
        <button class="tab-btn" onclick="switchTab('bills', this)">Supplier Bills (<span id="billCount">0</span>)</button>
        <button class="tab-btn" onclick="switchTab('suppliers', this)">Suppliers (<span id="supplierCount">0</span>)</button>
        <button class="tab-btn" onclick="switchTab('json', this)">Raw JSON</button>
      </div>

      <div id="tab-shops" class="tab-panel active">
        <div style="display:flex;justify-content:space-between;align-items:center;gap:8px;flex-wrap:wrap;">
          <small style="color:#5D6560;">Click Edit on any row to safely update that record without duplicating its ID.</small>
          <input id="searchBox" placeholder="Filter shops..." oninput="renderShops()" style="width:220px;margin:0;" />
        </div>
        <table>
          <thead>
            <tr><th>Code</th><th>Shop & Owner</th><th>Phone</th><th>Route</th><th>Status</th><th>Action</th></tr>
          </thead>
          <tbody id="shopsTable"></tbody>
        </table>
      </div>

      <div id="tab-orders" class="tab-panel">
        <table>
          <thead><tr><th>Order</th><th>Shop</th><th>Items</th><th>Amount</th><th>Status</th><th>Date</th></tr></thead>
          <tbody id="ordersTable"></tbody>
        </table>
      </div>

      <div id="tab-products" class="tab-panel">
        <table>
          <thead><tr><th>Code</th><th>Name</th><th>Category</th><th>Wholesale</th><th>Stock</th><th>Status</th></tr></thead>
          <tbody id="productsTable"></tbody>
        </table>
      </div>

      <div id="tab-routes" class="tab-panel">
        <table>
          <thead><tr><th>Route ID</th><th>Name</th><th>Driver</th><th>Vehicle</th><th>Stops</th></tr></thead>
          <tbody id="routesTable"></tbody>
        </table>
      </div>

      <div id="tab-payments" class="tab-panel">
        <table>
          <thead><tr><th>Receipt</th><th>Direction</th><th>Party</th><th>Amount</th><th>Method</th><th>Date</th></tr></thead>
          <tbody id="paymentsTable"></tbody>
        </table>
      </div>

      <div id="tab-bills" class="tab-panel">
        <table>
          <thead><tr><th>Bill #</th><th>Supplier</th><th>Total</th><th>Paid</th><th>Due Date</th><th>Status</th></tr></thead>
          <tbody id="billsTable"></tbody>
        </table>
      </div>

      <div id="tab-suppliers" class="tab-panel">
        <table>
          <thead><tr><th>Code</th><th>Supplier</th><th>Contact</th><th>Phone</th><th>Status</th></tr></thead>
          <tbody id="suppliersTable"></tbody>
        </table>
      </div>

      <div id="tab-json" class="tab-panel">
        <div style="display:flex;justify-content:space-between;align-items:center;margin-bottom:8px;">
          <small style="color:#5D6560;">Read-only full server snapshot JSON (same data saved in homely_data.json)</small>
          <button class="btn small" type="button" onclick="copyAllJson()">Copy Raw JSON</button>
        </div>
        <pre class="json-view" id="rawJsonView">Loading...</pre>
      </div>
    </div>
  </div>
</div>

<script>
let allShops = [];
let fullSnapshot = {};

function esc(v) {
  return String(v ?? '').replace(/[&<>"']/g, c => ({'&':'&amp;','<':'&lt;','>':'&gt;','"':'&quot;',"'":'&#39;'}[c]));
}

function showToast(msg) {
  const el = document.getElementById('statusToast');
  el.textContent = msg;
  el.style.display = 'block';
  setTimeout(() => { el.style.display = 'none'; }, 5500);
}

function switchTab(name, btn) {
  document.querySelectorAll('.tab-panel').forEach(p => p.classList.remove('active'));
  document.querySelectorAll('.tab-btn').forEach(b => b.classList.remove('active'));
  document.getElementById('tab-' + name).classList.add('active');
  if (btn) btn.classList.add('active');
}

async function loadAll() {
  const [hRes, expRes] = await Promise.all([
    fetch('/api/health'),
    fetch('/api/export.json')
  ]);
  const health = await hRes.json();
  fullSnapshot = await expRes.json();

  allShops = fullSnapshot.shops || [];
  const orders = fullSnapshot.orders || [];
  const routes = fullSnapshot.routes || [];
  const products = fullSnapshot.products || [];
  const payments = fullSnapshot.payments || [];
  const bills = fullSnapshot.supplierBills || [];
  const suppliers = fullSnapshot.suppliers || [];

  document.getElementById('serverMeta').innerHTML =
    `<b>Storage Folder:</b> ${esc(health.dataDir || '')} &nbsp;|&nbsp; ` +
    `<b>Backups Folder:</b> ${esc(health.backupDir || '')} &nbsp;|&nbsp; ` +
    `<b>Phone App URL(s):</b> ${(health.urls || []).map(esc).join(' , ')}`;

  if (routes.length > 0) {
    const sel = document.getElementById('routeId');
    const existing = new Set([...sel.options].map(o => o.value));
    routes.forEach(r => {
      if (r.id && !existing.has(r.id)) {
        const opt = document.createElement('option');
        opt.value = r.id;
        opt.textContent = r.id;
        sel.appendChild(opt);
      }
    });
  }

  document.getElementById('shopCount').textContent = allShops.length;
  document.getElementById('orderCount').textContent = orders.length;
  document.getElementById('productCount').textContent = products.length;
  document.getElementById('routeCount').textContent = routes.length;
  document.getElementById('paymentCount').textContent = payments.length;
  document.getElementById('billCount').textContent = bills.length;
  document.getElementById('supplierCount').textContent = suppliers.length;

  renderShops();
  document.getElementById('ordersTable').innerHTML = orders.map(o =>
    `<tr><td><span class="pill">${esc(o.orderCode)}</span></td><td>${esc(o.shopName)}</td><td>${esc(o.itemsSummary)}</td><td>₹${esc(o.totalAmount)}</td><td>${esc(o.status)}</td><td>${esc(o.orderDate)}</td></tr>`
  ).join('') || '<tr><td colspan="6">No orders synced yet.</td></tr>';
  document.getElementById('productsTable').innerHTML = products.map(p =>
    `<tr><td><span class="pill">${esc(p.productCode)}</span></td><td><b>${esc(p.name)}</b><br><small>${esc(p.packSize)}</small></td><td>${esc(p.category)}</td><td>₹${esc(p.wholesalePrice)}</td><td>${esc(p.stockQuantity)}</td><td>${esc(p.status)}</td></tr>`
  ).join('') || '<tr><td colspan="6">No products synced yet.</td></tr>';
  document.getElementById('routesTable').innerHTML = routes.map(r =>
    `<tr><td><span class="pill">${esc(r.id)}</span></td><td>${esc(r.name)}</td><td>${esc(r.driverName)}</td><td>${esc(r.vehicle)}</td><td>${(r.stopOrderIds || []).length}</td></tr>`
  ).join('') || '<tr><td colspan="5">No routes synced yet.</td></tr>';
  document.getElementById('paymentsTable').innerHTML = payments.map(p =>
    `<tr><td><span class="pill">${esc(p.receiptCode)}</span></td><td>${esc(p.direction)}</td><td>${esc(p.partyName)}</td><td>₹${esc(p.amount)}</td><td>${esc(p.paymentMethod)}</td><td>${esc(p.paymentDate)}</td></tr>`
  ).join('') || '<tr><td colspan="6">No payments synced yet.</td></tr>';
  document.getElementById('billsTable').innerHTML = bills.map(b =>
    `<tr><td><span class="pill">${esc(b.billNumber)}</span></td><td>${esc(b.supplierName)}</td><td>₹${esc(b.totalBilled)}</td><td>₹${esc(b.paidAmount)}</td><td>${esc(b.dueDate)}</td><td>${esc(b.status)}</td></tr>`
  ).join('') || '<tr><td colspan="6">No supplier bills synced yet.</td></tr>';
  document.getElementById('suppliersTable').innerHTML = suppliers.map(s =>
    `<tr><td><span class="pill">${esc(s.supplierCode)}</span></td><td><b>${esc(s.name)}</b><br><small>${esc(s.category)}</small></td><td>${esc(s.contactPerson)}</td><td>${esc(s.phone)}</td><td>${esc(s.status)}</td></tr>`
  ).join('') || '<tr><td colspan="5">No suppliers synced yet.</td></tr>';
  document.getElementById('rawJsonView').textContent = JSON.stringify(fullSnapshot, null, 2);
}

function renderShops() {
  const q = document.getElementById('searchBox').value.trim().toLowerCase();
  const list = allShops.filter(s => !q || (s.name + s.shopCode + s.ownerName + s.phone + s.routeId).toLowerCase().includes(q));
  document.getElementById('shopsTable').innerHTML = list.map(s =>
    `<tr><td><span class="pill">${esc(s.shopCode)}</span></td><td><b>${esc(s.name)}</b><br><small>${esc(s.ownerName)} • ${esc(s.address)} (${esc(s.pinCode)})</small></td><td>${esc(s.phone)}</td><td>${esc(s.routeId)}</td><td>${esc(s.status)} / ${esc(s.inquiryStatus)}</td><td><button class="btn small secondary" type="button" onclick="editShop('${esc(s.id)}')">Edit</button></td></tr>`
  ).join('') || '<tr><td colspan="6">No shops stored on laptop server yet.</td></tr>';
}

function editShop(id) {
  const s = allShops.find(item => item.id === id);
  if (!s) return;
  document.getElementById('editingShopId').value = s.id || '';
  document.getElementById('shopCode').value = s.shopCode || '';
  document.getElementById('name').value = s.name || '';
  document.getElementById('ownerName').value = s.ownerName || '';
  document.getElementById('phone').value = s.phone || '';
  document.getElementById('address').value = s.address || '';
  document.getElementById('pinCode').value = s.pinCode || '';
  document.getElementById('routeId').value = s.routeId || 'UNALLOCATED';
  document.getElementById('note').value = s.note || '';
  document.getElementById('formTitle').textContent = 'Editing ' + (s.shopCode || s.name);
  window.scrollTo({ top: 0, behavior: 'smooth' });
}

function resetShopForm() {
  document.getElementById('shopForm').reset();
  document.getElementById('editingShopId').value = '';
  document.getElementById('formTitle').textContent = 'Add / Update Shop';
}

async function createBackup() {
  const res = await fetch('/api/backup', { method: 'POST' });
  const data = await res.json();
  if (data.ok) {
    showToast('Saved snapshot backup: ' + data.backupFile);
  } else {
    showToast('Backup error: ' + (data.error || 'Unknown error'));
  }
}

async function copyAllJson() {
  const txt = JSON.stringify(fullSnapshot, null, 2);
  try {
    await navigator.clipboard.writeText(txt);
    showToast('Copied full server JSON (' + txt.length + ' chars) to clipboard.');
  } catch (e) {
    showToast('Switch to Raw JSON tab or click Download JSON to copy manually.');
  }
}

async function saveShop(e) {
  e.preventDefault();
  const existingId = document.getElementById('editingShopId').value.trim();
  const prev = existingId ? allShops.find(item => item.id === existingId) : null;
  const payload = Object.assign({}, prev || {}, {
    id: existingId || ('laptop_' + Date.now()),
    shopCode: document.getElementById('shopCode').value,
    name: document.getElementById('name').value,
    ownerName: document.getElementById('ownerName').value,
    phone: document.getElementById('phone').value,
    address: document.getElementById('address').value,
    pinCode: document.getElementById('pinCode').value,
    routeId: document.getElementById('routeId').value,
    note: document.getElementById('note').value,
    status: (prev && prev.status) || 'active',
    inquiryStatus: (prev && prev.inquiryStatus) || 'pending_inquiry',
    updatedAtMillis: Date.now()
  });
  await fetch('/api/shops', {
    method: 'POST',
    headers: {'Content-Type': 'application/json'},
    body: JSON.stringify(payload)
  });
  resetShopForm();
  showToast('Saved shop changes to Laptop Server.');
  loadAll();
}
loadAll();
</script>
</body>
</html>
"""


class HomelyHandler(BaseHTTPRequestHandler):
    def _is_cross_site(self):
        """True when a browser page from another website is making this request."""
        if (self.headers.get("Sec-Fetch-Site") or "").lower() in ("cross-site", "same-site"):
            return True
        origin = self.headers.get("Origin")
        return bool(origin) and urlparse(origin).netloc.lower() != (self.headers.get("Host") or "").lower()

    def _check_auth(self):
        expected = load_password().encode("utf-8")
        # The phone app sends the password in a header.
        provided = (
            self.headers.get("X-Homely-Token")
            or self.headers.get("X-SnackRoute-Token")
            or ""
        ).strip()
        # The web dashboard uses the browser's own sign-in box (any user name).
        # Browsers attach that sign-in automatically, so other websites may not use it.
        auth = self.headers.get("Authorization") or ""
        if not provided and auth.lower().startswith("basic ") and not self._is_cross_site():
            try:
                provided = base64.b64decode(auth[6:].strip()).decode("utf-8").partition(":")[2].strip()
            except ValueError:
                provided = ""
        # An empty or missing password file locks the server instead of opening it.
        if expected and hmac.compare_digest(provided.encode("utf-8"), expected):
            return True
        if provided:
            time.sleep(0.5)  # slows down password guessing
        self._drain_body()
        body = json.dumps({"ok": False, "error": "Wrong or missing laptop server password"}).encode("utf-8")
        self.send_response(401)
        self.send_header("WWW-Authenticate", 'Basic realm="Homely Laptop Server", charset="UTF-8"')
        self.send_header("Content-Type", "application/json; charset=utf-8")
        self.send_header("Content-Length", str(len(body)))
        self.send_header("Access-Control-Allow-Origin", "*")
        self.end_headers()
        self.wfile.write(body)
        return False

    def _drain_body(self):
        """Read the unread upload so the phone receives the 401 instead of a dropped connection."""
        try:
            left = min(int(self.headers.get("Content-Length", "0")), 16 * 1024 * 1024)
        except ValueError:
            left = 0
        while left > 0:
            chunk = self.rfile.read(min(left, 65536))
            if not chunk:
                break
            left -= len(chunk)

    def _send_json(self, code, data):
        body = json.dumps(data).encode("utf-8")
        self.send_response(code)
        self.send_header("Content-Type", "application/json; charset=utf-8")
        self.send_header("Content-Length", str(len(body)))
        self.send_header("Access-Control-Allow-Origin", "*")
        self.end_headers()
        self.wfile.write(body)

    def _read_json(self):
        length = int(self.headers.get("Content-Length", "0"))
        raw = self.rfile.read(length) if length > 0 else b"{}"
        return json.loads(raw.decode("utf-8"))

    def do_OPTIONS(self):
        self.send_response(204)
        self.send_header("Access-Control-Allow-Origin", "*")
        self.send_header("Access-Control-Allow-Methods", "GET, POST, DELETE, OPTIONS")
        self.send_header("Access-Control-Allow-Headers", "Content-Type, X-Homely-Token, X-SnackRoute-Token")
        self.end_headers()

    def do_GET(self):
        parsed = urlparse(self.path)
        path = parsed.path

        if path == "/":
            if not self._check_auth():
                return
            html = DASHBOARD_HTML.encode("utf-8")
            self.send_response(200)
            self.send_header("Content-Type", "text/html; charset=utf-8")
            self.send_header("Content-Length", str(len(html)))
            self.end_headers()
            self.wfile.write(html)
            return

        if dmc_extension is not None and dmc_extension.handle_dmc_get(self, parsed, DB_PATH, DATA_DIR):
            return

        if not self._check_auth():
            return

        with sqlite3.connect(DB_PATH) as conn:
            conn.row_factory = dict_factory
            if path == "/api/health":
                shop_count = conn.execute("SELECT COUNT(*) AS c FROM shops").fetchone()["c"]
                order_count = conn.execute("SELECT COUNT(*) AS c FROM orders").fetchone()["c"]
                route_count = conn.execute("SELECT COUNT(*) AS c FROM routes").fetchone()["c"]
                product_count = conn.execute("SELECT COUNT(*) AS c FROM products").fetchone()["c"]
                payment_count = conn.execute("SELECT COUNT(*) AS c FROM payments").fetchone()["c"]
                bill_count = conn.execute("SELECT COUNT(*) AS c FROM supplier_bills").fetchone()["c"]
                supplier_count = conn.execute("SELECT COUNT(*) AS c FROM suppliers").fetchone()["c"]
                urls = [f"http://{ip}:{PORT}" for ip in get_lan_ips()]
                self._send_json(200, {
                    "ok": True,
                    "server": "Homely by Homie Laptop Server",
                    "dataDir": DATA_DIR,
                    "backupDir": os.path.join(DATA_DIR, "backups"),
                    "urls": urls,
                    "shopCount": shop_count,
                    "orderCount": order_count,
                    "routeCount": route_count,
                    "productCount": product_count,
                    "paymentCount": payment_count,
                    "billCount": bill_count,
                    "supplierCount": supplier_count,
                    "timestamp": int(time.time() * 1000),
                })
            elif path == "/api/backup":
                self._send_json(200, create_timestamped_backup())
            elif path == "/api/shops":
                rows = conn.execute("SELECT * FROM shops ORDER BY updatedAtMillis DESC").fetchall()
                self._send_json(200, rows)
            elif path == "/api/orders":
                rows = conn.execute("SELECT * FROM orders ORDER BY updatedAtMillis DESC").fetchall()
                self._send_json(200, rows)
            elif path == "/api/routes":
                rows = [decode_route_row(r) for r in conn.execute("SELECT * FROM routes ORDER BY colorIndex ASC, id ASC").fetchall()]
                self._send_json(200, rows)
            elif path == "/api/products":
                rows = conn.execute("SELECT * FROM products ORDER BY updatedAtMillis DESC").fetchall()
                self._send_json(200, decode_booleans(rows))
            elif path == "/api/payments":
                rows = conn.execute("SELECT * FROM payments ORDER BY updatedAtMillis DESC").fetchall()
                self._send_json(200, rows)
            elif path == "/api/supplier_bills":
                rows = conn.execute("SELECT * FROM supplier_bills ORDER BY updatedAtMillis DESC").fetchall()
                self._send_json(200, rows)
            elif path == "/api/suppliers":
                rows = conn.execute("SELECT * FROM suppliers ORDER BY updatedAtMillis DESC").fetchall()
                self._send_json(200, decode_booleans(rows))
            elif path in ("/api/stocks", "/api/hubs") and dmc_extension is not None:
                self._send_json(200, dmc_extension.read_table(conn, path.rsplit("/", 1)[1]))
            elif path == "/api/export.json":
                self._send_json(200, collect_all_data_dict())
            elif path == "/api/export.csv":
                shops = conn.execute("SELECT * FROM shops ORDER BY updatedAtMillis DESC").fetchall()
                out = io.StringIO()
                writer = csv.writer(out)
                cols = ["id", "shopCode", "name", "ownerName", "phone", "secondaryPhone", "address", "pinCode", "routeId", "latitude", "longitude", "status", "inquiryStatus", "confirmedPriceNotes", "note", "mapsLink", "addedBy"]
                writer.writerow(cols)
                for s in shops:
                    writer.writerow([s.get(c, "") for c in cols])
                data = out.getvalue().encode("utf-8")
                self.send_response(200)
                self.send_header("Content-Type", "text/csv; charset=utf-8")
                self.send_header("Content-Disposition", "attachment; filename=homely_shops.csv")
                self.send_header("Content-Length", str(len(data)))
                self.end_headers()
                self.wfile.write(data)
            else:
                self._send_json(404, {"ok": False, "error": "Not found"})

    def do_POST(self):
        if not self._check_auth():
            return
        parsed = urlparse(self.path)
        path = parsed.path
        if dmc_extension is not None and dmc_extension.handle_dmc_post(
            self, parsed, DB_PATH, DATA_DIR, on_snapshots_updated=write_snapshots
        ):
            return
        if path == "/api/backup":
            self._send_json(200, create_timestamped_backup())
            return
        try:
            data = self._read_json()
        except Exception as exc:
            self._send_json(400, {"ok": False, "error": str(exc)})
            return

        with sqlite3.connect(DB_PATH) as conn:
            if path == "/api/shops":
                shop_id = str(data.get("id") or data.get("shopCode") or f"shop_{int(time.time() * 1000)}")
                conn.execute(
                    """
                    INSERT INTO shops (
                        id, userId, shopCode, name, ownerName, phone, secondaryPhone,
                        address, pinCode, routeId, photoUri, latitude, longitude, note,
                        status, inquiryStatus, enquiryDate, callDate, lastOrderDate,
                        lastCallDate, confirmedPriceNotes, mapsLink, addedBy, updatedAtMillis
                    ) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                    ON CONFLICT(id) DO UPDATE SET
                        userId=excluded.userId,
                        shopCode=excluded.shopCode,
                        name=excluded.name,
                        ownerName=excluded.ownerName,
                        phone=excluded.phone,
                        secondaryPhone=excluded.secondaryPhone,
                        address=excluded.address,
                        pinCode=excluded.pinCode,
                        routeId=excluded.routeId,
                        photoUri=excluded.photoUri,
                        latitude=excluded.latitude,
                        longitude=excluded.longitude,
                        note=excluded.note,
                        status=excluded.status,
                        inquiryStatus=excluded.inquiryStatus,
                        enquiryDate=excluded.enquiryDate,
                        callDate=excluded.callDate,
                        lastOrderDate=excluded.lastOrderDate,
                        lastCallDate=excluded.lastCallDate,
                        confirmedPriceNotes=excluded.confirmedPriceNotes,
                        mapsLink=excluded.mapsLink,
                        addedBy=excluded.addedBy,
                        updatedAtMillis=excluded.updatedAtMillis
                    """,
                    (
                        shop_id,
                        data.get("userId", ""),
                        data.get("shopCode", ""),
                        data.get("name", ""),
                        data.get("ownerName", ""),
                        data.get("phone", ""),
                        data.get("secondaryPhone", ""),
                        data.get("address", ""),
                        data.get("pinCode", ""),
                        data.get("routeId", ""),
                        data.get("photoUri", ""),
                        float(data.get("latitude", 0.0) or 0.0),
                        float(data.get("longitude", 0.0) or 0.0),
                        data.get("note", ""),
                        data.get("status", "active"),
                        data.get("inquiryStatus", "pending_inquiry"),
                        data.get("enquiryDate", ""),
                        data.get("callDate", ""),
                        data.get("lastOrderDate", ""),
                        data.get("lastCallDate", ""),
                        data.get("confirmedPriceNotes", ""),
                        data.get("mapsLink", ""),
                        data.get("addedBy", ""),
                        int(data.get("updatedAtMillis", int(time.time() * 1000)) or 0),
                    ),
                )
                if dmc_extension is not None:
                    dmc_extension.save_extra_fields(conn, "shops", shop_id, data)
                conn.commit()
                write_snapshots()
                self._send_json(200, {"ok": True, "id": shop_id})
            elif path == "/api/orders":
                order_id = str(data.get("id") or data.get("orderCode") or f"ord_{int(time.time() * 1000)}")
                conn.execute(
                    """
                    INSERT INTO orders (
                        id, userId, orderCode, shopId, shopCode, shopName, routeId,
                        status, totalAmount, itemCount, itemsSummary, orderDate, note, updatedAtMillis
                    ) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                    ON CONFLICT(id) DO UPDATE SET
                        orderCode=excluded.orderCode,
                        shopId=excluded.shopId,
                        shopCode=excluded.shopCode,
                        shopName=excluded.shopName,
                        routeId=excluded.routeId,
                        status=excluded.status,
                        totalAmount=excluded.totalAmount,
                        itemCount=excluded.itemCount,
                        itemsSummary=excluded.itemsSummary,
                        orderDate=excluded.orderDate,
                        note=excluded.note,
                        updatedAtMillis=excluded.updatedAtMillis
                    """,
                    (
                        order_id,
                        data.get("userId", ""),
                        data.get("orderCode", ""),
                        data.get("shopId", ""),
                        data.get("shopCode", ""),
                        data.get("shopName", ""),
                        data.get("routeId", ""),
                        data.get("status", "confirmed"),
                        float(data.get("totalAmount", 0.0) or 0.0),
                        int(data.get("itemCount", 0) or 0),
                        data.get("itemsSummary", ""),
                        data.get("orderDate", ""),
                        data.get("note", ""),
                        int(data.get("updatedAtMillis", int(time.time() * 1000)) or 0),
                    ),
                )
                if dmc_extension is not None:
                    dmc_extension.save_extra_fields(conn, "orders", order_id, data)
                conn.commit()
                write_snapshots()
                self._send_json(200, {"ok": True, "id": order_id})
            elif path == "/api/routes":
                route_id = str(data.get("id") or f"R_{int(time.time() * 1000)}")
                stop_order_raw = data.get("stopOrderIds", [])
                stop_order_json = json.dumps(stop_order_raw) if isinstance(stop_order_raw, list) else str(stop_order_raw or "[]")
                conn.execute(
                    """
                    INSERT INTO routes (
                        id, name, vehicle, maxCrates, driverName, driverPhone,
                        dispatchWindow, stagingBay, colorIndex, isActive, stopOrderIds, updatedAtMillis
                    ) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                    ON CONFLICT(id) DO UPDATE SET
                        name=excluded.name,
                        vehicle=excluded.vehicle,
                        maxCrates=excluded.maxCrates,
                        driverName=excluded.driverName,
                        driverPhone=excluded.driverPhone,
                        dispatchWindow=excluded.dispatchWindow,
                        stagingBay=excluded.stagingBay,
                        colorIndex=excluded.colorIndex,
                        isActive=excluded.isActive,
                        stopOrderIds=excluded.stopOrderIds,
                        updatedAtMillis=excluded.updatedAtMillis
                    """,
                    (
                        route_id,
                        data.get("name", route_id),
                        data.get("vehicle", ""),
                        int(data.get("maxCrates", 35) or 35),
                        data.get("driverName", ""),
                        data.get("driverPhone", ""),
                        data.get("dispatchWindow", ""),
                        data.get("stagingBay", ""),
                        int(data.get("colorIndex", 0) or 0),
                        1 if data.get("isActive", True) else 0,
                        stop_order_json,
                        int(data.get("updatedAtMillis", int(time.time() * 1000)) or 0),
                    ),
                )
                if dmc_extension is not None:
                    dmc_extension.save_extra_fields(conn, "routes", route_id, data)
                conn.commit()
                write_snapshots()
                self._send_json(200, {"ok": True, "id": route_id})
            elif path == "/api/products":
                prod_id = str(data.get("id") or data.get("productCode") or f"prod_{int(time.time() * 1000)}")
                conn.execute(
                    """
                    INSERT INTO products (
                        id, userId, productCode, sku, barcode, name, category, brand,
                        baseUnit, sellingUnit, casePack, packSize, wholesalePrice, mrp,
                        stockQuantity, minThreshold, photoUri, notes, status, salesVelocity,
                        hasVariants, variantsJson, addedDate, updatedAtMillis
                    ) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                    ON CONFLICT(id) DO UPDATE SET
                        userId=excluded.userId,
                        productCode=excluded.productCode,
                        sku=excluded.sku,
                        barcode=excluded.barcode,
                        name=excluded.name,
                        category=excluded.category,
                        brand=excluded.brand,
                        baseUnit=excluded.baseUnit,
                        sellingUnit=excluded.sellingUnit,
                        casePack=excluded.casePack,
                        packSize=excluded.packSize,
                        wholesalePrice=excluded.wholesalePrice,
                        mrp=excluded.mrp,
                        stockQuantity=excluded.stockQuantity,
                        minThreshold=excluded.minThreshold,
                        photoUri=excluded.photoUri,
                        notes=excluded.notes,
                        status=excluded.status,
                        salesVelocity=excluded.salesVelocity,
                        hasVariants=excluded.hasVariants,
                        variantsJson=excluded.variantsJson,
                        addedDate=excluded.addedDate,
                        updatedAtMillis=excluded.updatedAtMillis
                    """,
                    (
                        prod_id,
                        data.get("userId", ""),
                        data.get("productCode", ""),
                        data.get("sku", ""),
                        data.get("barcode", ""),
                        data.get("name", ""),
                        data.get("category", ""),
                        data.get("brand", ""),
                        data.get("baseUnit", "Gram (g)"),
                        data.get("sellingUnit", "Pouch / Packet"),
                        data.get("casePack", ""),
                        data.get("packSize", ""),
                        float(data.get("wholesalePrice", 0.0) or 0.0),
                        float(data.get("mrp", 0.0) or 0.0),
                        int(data.get("stockQuantity", 0) or 0),
                        int(30 if data.get("minThreshold") is None else data["minThreshold"]),
                        data.get("photoUri", ""),
                        data.get("notes", ""),
                        data.get("status", "active"),
                        int(data.get("salesVelocity", 0) or 0),
                        1 if data.get("hasVariants", False) else 0,
                        data.get("variantsJson", ""),
                        data.get("addedDate", ""),
                        int(data.get("updatedAtMillis", int(time.time() * 1000)) or 0),
                    ),
                )
                if dmc_extension is not None:
                    dmc_extension.save_extra_fields(conn, "products", prod_id, data)
                conn.commit()
                write_snapshots()
                self._send_json(200, {"ok": True, "id": prod_id})
            elif path == "/api/payments":
                pay_id = str(data.get("id") or data.get("receiptCode") or f"pay_{int(time.time() * 1000)}")
                conn.execute(
                    """
                    INSERT INTO payments (
                        id, userId, receiptCode, direction, partyId, partyCode, partyName,
                        invoiceRef, amount, paymentMethod, paymentDate, referenceNumber, note, updatedAtMillis
                    ) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                    ON CONFLICT(id) DO UPDATE SET
                        userId=excluded.userId,
                        receiptCode=excluded.receiptCode,
                        direction=excluded.direction,
                        partyId=excluded.partyId,
                        partyCode=excluded.partyCode,
                        partyName=excluded.partyName,
                        invoiceRef=excluded.invoiceRef,
                        amount=excluded.amount,
                        paymentMethod=excluded.paymentMethod,
                        paymentDate=excluded.paymentDate,
                        referenceNumber=excluded.referenceNumber,
                        note=excluded.note,
                        updatedAtMillis=excluded.updatedAtMillis
                    """,
                    (
                        pay_id,
                        data.get("userId", ""),
                        data.get("receiptCode", ""),
                        data.get("direction", "collect"),
                        data.get("partyId", ""),
                        data.get("partyCode", ""),
                        data.get("partyName", ""),
                        data.get("invoiceRef", ""),
                        float(data.get("amount", 0.0) or 0.0),
                        data.get("paymentMethod", "UPI"),
                        data.get("paymentDate", ""),
                        data.get("referenceNumber", ""),
                        data.get("note", ""),
                        int(data.get("updatedAtMillis", int(time.time() * 1000)) or 0),
                    ),
                )
                if dmc_extension is not None:
                    dmc_extension.save_extra_fields(conn, "payments", pay_id, data)
                conn.commit()
                write_snapshots()
                self._send_json(200, {"ok": True, "id": pay_id})
            elif path == "/api/supplier_bills":
                bill_id = str(data.get("id") or data.get("billNumber") or f"bill_{int(time.time() * 1000)}")
                conn.execute(
                    """
                    INSERT INTO supplier_bills (
                        id, userId, supplierCode, supplierName, contactPerson, phone,
                        location, category, billNumber, totalBilled, paidAmount,
                        billDate, dueDate, status, notes, updatedAtMillis
                    ) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                    ON CONFLICT(id) DO UPDATE SET
                        userId=excluded.userId,
                        supplierCode=excluded.supplierCode,
                        supplierName=excluded.supplierName,
                        contactPerson=excluded.contactPerson,
                        phone=excluded.phone,
                        location=excluded.location,
                        category=excluded.category,
                        billNumber=excluded.billNumber,
                        totalBilled=excluded.totalBilled,
                        paidAmount=excluded.paidAmount,
                        billDate=excluded.billDate,
                        dueDate=excluded.dueDate,
                        status=excluded.status,
                        notes=excluded.notes,
                        updatedAtMillis=excluded.updatedAtMillis
                    """,
                    (
                        bill_id,
                        data.get("userId", ""),
                        data.get("supplierCode", ""),
                        data.get("supplierName", ""),
                        data.get("contactPerson", ""),
                        data.get("phone", ""),
                        data.get("location", ""),
                        data.get("category", ""),
                        data.get("billNumber", ""),
                        float(data.get("totalBilled", 0.0) or 0.0),
                        float(data.get("paidAmount", 0.0) or 0.0),
                        data.get("billDate", ""),
                        data.get("dueDate", ""),
                        data.get("status", "pending"),
                        data.get("notes", ""),
                        int(data.get("updatedAtMillis", int(time.time() * 1000)) or 0),
                    ),
                )
                if dmc_extension is not None:
                    dmc_extension.save_extra_fields(conn, "supplier_bills", bill_id, data)
                conn.commit()
                write_snapshots()
                self._send_json(200, {"ok": True, "id": bill_id})
            elif path == "/api/suppliers":
                sup_id = str(data.get("id") or data.get("supplierCode") or f"sup_{int(time.time() * 1000)}")
                conn.execute(
                    """
                    INSERT INTO suppliers (
                        id, userId, supplierCode, name, category, contactPerson, contactRole,
                        altContactPerson, phone, altPhone, email, address, pinCode,
                        mapsLink, photoUri, gstin, creditTerms, confirmedPriceNotes, notes,
                        status, addedDate, addedBy, updatedAtMillis
                    ) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                    ON CONFLICT(id) DO UPDATE SET
                        userId=excluded.userId,
                        supplierCode=excluded.supplierCode,
                        name=excluded.name,
                        category=excluded.category,
                        contactPerson=excluded.contactPerson,
                        contactRole=excluded.contactRole,
                        altContactPerson=excluded.altContactPerson,
                        phone=excluded.phone,
                        altPhone=excluded.altPhone,
                        email=excluded.email,
                        address=excluded.address,
                        pinCode=excluded.pinCode,
                        mapsLink=excluded.mapsLink,
                        photoUri=excluded.photoUri,
                        gstin=excluded.gstin,
                        creditTerms=excluded.creditTerms,
                        confirmedPriceNotes=excluded.confirmedPriceNotes,
                        notes=excluded.notes,
                        status=excluded.status,
                        addedDate=excluded.addedDate,
                        addedBy=excluded.addedBy,
                        updatedAtMillis=excluded.updatedAtMillis
                    """,
                    (
                        sup_id,
                        data.get("userId", ""),
                        data.get("supplierCode", ""),
                        data.get("name", ""),
                        data.get("category", ""),
                        data.get("contactPerson", ""),
                        data.get("contactRole", ""),
                        data.get("altContactPerson", ""),
                        data.get("phone", ""),
                        data.get("altPhone", ""),
                        data.get("email", ""),
                        data.get("address", ""),
                        data.get("pinCode", ""),
                        data.get("mapsLink", ""),
                        data.get("photoUri", ""),
                        data.get("gstin", ""),
                        data.get("creditTerms", ""),
                        data.get("confirmedPriceNotes", ""),
                        data.get("notes", ""),
                        data.get("status", "active"),
                        data.get("addedDate", ""),
                        data.get("addedBy", ""),
                        int(data.get("updatedAtMillis", int(time.time() * 1000)) or 0),
                    ),
                )
                if dmc_extension is not None:
                    dmc_extension.save_extra_fields(conn, "suppliers", sup_id, data)
                conn.commit()
                write_snapshots()
                self._send_json(200, {"ok": True, "id": sup_id})
            elif path in ("/api/stocks", "/api/hubs") and dmc_extension is not None:
                try:
                    record_id = dmc_extension.upsert_simple(conn, path.rsplit("/", 1)[1], data)
                except (TypeError, ValueError) as exc:
                    self._send_json(400, {"ok": False, "error": str(exc)})
                    return
                conn.commit()
                write_snapshots()
                self._send_json(200, {"ok": True, "id": record_id})
            else:
                self._send_json(404, {"ok": False, "error": "Not found"})

    def do_DELETE(self):
        if not self._check_auth():
            return
        parsed = urlparse(self.path)
        if parsed.path.startswith("/api/shops/"):
            shop_id = parsed.path.split("/api/shops/", 1)[1]
            with sqlite3.connect(DB_PATH) as conn:
                conn.execute("DELETE FROM shops WHERE id = ?", (shop_id,))
                conn.commit()
            write_snapshots()
            self._send_json(200, {"ok": True, "deleted": shop_id})
        elif parsed.path.startswith("/api/orders/"):
            order_id = parsed.path.split("/api/orders/", 1)[1]
            with sqlite3.connect(DB_PATH) as conn:
                conn.execute("DELETE FROM orders WHERE id = ? OR orderCode = ?", (order_id, order_id))
                conn.commit()
            write_snapshots()
            self._send_json(200, {"ok": True, "deleted": order_id})
        else:
            self._send_json(404, {"ok": False, "error": "Not found"})


def main():
    global DATA_DIR, DB_PATH, JSON_SNAPSHOT_PATH, CSV_SNAPSHOT_PATH, PORT
    parser = argparse.ArgumentParser(description="Homely by Homie Laptop Local Server")
    parser.add_argument("--data-dir", default="", help="Folder to store SQLite DB and JSON/CSV snapshots")
    parser.add_argument("--port", type=int, default=PORT, help="HTTP port (default 8787)")
    parser.add_argument("--change-password", action="store_true", help="Show and change the server password, then exit")
    args = parser.parse_args()

    PORT = args.port
    DATA_DIR = resolve_data_dir(args.data_dir)
    DB_PATH = os.path.join(DATA_DIR, "homely_laptop.db")
    JSON_SNAPSHOT_PATH = os.path.join(DATA_DIR, "homely_data.json")
    CSV_SNAPSHOT_PATH = os.path.join(DATA_DIR, "homely_shops.csv")

    if args.change_password:
        sys.exit(change_password_interactive())

    password = ensure_password()
    init_db()
    if dmc_extension is not None:
        dmc_extension.start_auto_backup_scheduler(DB_PATH, DATA_DIR)
        if records_extension is not None:
            records_extension.start_writer(DB_PATH, DATA_DIR)
    server = ThreadingHTTPServer(("0.0.0.0", PORT), HomelyHandler)
    ips = get_lan_ips()
    print("=" * 64)
    print("  Homely by Homie Laptop Local Server is RUNNING")
    print(f"  Storage Folder : {DATA_DIR}")
    print(f"  SQLite Database: {DB_PATH}")
    print(f"  JSON Snapshot  : {JSON_SNAPSHOT_PATH}")
    if records_extension is not None:
        print(f"  Excel Records  : {os.path.join(DATA_DIR, records_extension.ROOT_FOLDER)}")
    print(f"  Web Dashboard  : http://localhost:{PORT}")
    print(f"  Data Mgmt Ctr  : http://localhost:{PORT}/dmc")
    for ip in ips:
        print(f"  Use in Phone App: http://{ip}:{PORT}")
    print("-" * 64)
    print(f"  PASSWORD       : {password}")
    print("  Phone app      : enter it in the Access Token box")
    print("  Web dashboard  : any user name, and this password")
    print("  To change it   : double-click change_password.bat")
    print("=" * 64)
    try:
        server.serve_forever()
    except KeyboardInterrupt:
        print("\nShutting down Homely by Homie Laptop Local Server.")
        server.server_close()


if __name__ == "__main__":
    main()
