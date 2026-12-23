"""
Organised business records for the Homely by Homie laptop server.

Keeps Excel files up to date inside DATA_DIR/Homely Records:

    1 Shops/Shops Master.xlsx                      every shop and contact, plus removed shops
    1 Shops/Daily Copies/2026-12/Shops 2026-12-23.xlsx and .json
    2 Packing Lists/2026-12/Packing List 2026-12-23.xlsx
    3 Order History/2026/Order History 2026-12.xlsx

Shops and orders removed in the app stay in these records. Uses only the Python standard library.
"""

import hashlib
import json
import os
import re
import sqlite3
import threading
import time
import zipfile
from datetime import datetime
from xml.sax.saxutils import escape

ROOT_FOLDER = "Homely Records"
SHOPS_FOLDER = "1 Shops"
PACKING_FOLDER = "2 Packing Lists"
HISTORY_FOLDER = "3 Order History"

ORDER_FIELDS = (
    "id", "orderCode", "orderDate", "shopId", "shopCode", "shopName", "routeId", "hubId",
    "status", "totalAmount", "itemCount", "itemsSummary", "note", "updatedAtMillis",
)
SHOP_FIELDS = (
    "id", "shopCode", "name", "ownerName", "phone", "secondaryPhone", "address", "pinCode",
    "routeId", "hubId", "latitude", "longitude", "status", "inquiryStatus", "confirmedPriceNotes",
    "note", "mapsLink", "photoUri", "enquiryDate", "callDate", "lastOrderDate", "lastCallDate",
    "addedBy", "updatedAtMillis",
)
DATE_RE = re.compile(r"^\d{4}-\d{2}-\d{2}$")
ITEM_RE = re.compile(r"([A-Za-z0-9_-]+)\s*[xX\u00d7]\s*(\d+)")  # same rule as the app
BAD_XML_RE = re.compile("[\x00-\x08\x0b\x0c\x0e-\x1f\ufffe\uffff]")

TAG_DELIVERED = "Delivered"
TAG_CANCELLED = "Cancelled / Undelivered"
TAG_DELETED = "Deleted in app"


def _now_ms():
    return int(time.time() * 1000)


def _when(ms):
    return datetime.fromtimestamp(int(ms) / 1000).strftime("%Y-%m-%d %H:%M") if ms else ""


def order_tag(status, deleted_at=0):
    if deleted_at:
        return TAG_DELETED
    value = str(status or "").lower()
    if value == "delivered":
        return TAG_DELIVERED
    if value in ("rejected", "undelivered"):
        return TAG_CANCELLED
    return value.capitalize() or "Confirmed"


def _rows(conn, sql, args=()):
    cur = conn.execute(sql, args)
    names = [c[0] for c in cur.description]
    return [dict(zip(names, r)) for r in cur.fetchall()]


def init_records(conn):
    conn.execute(
        "CREATE TABLE IF NOT EXISTS order_log (id TEXT PRIMARY KEY, data TEXT, status TEXT, "
        "firstSeenAt INTEGER, deliveredAt INTEGER DEFAULT 0, cancelledAt INTEGER DEFAULT 0, "
        "deletedAt INTEGER DEFAULT 0)"
    )
    conn.execute(
        "CREATE TABLE IF NOT EXISTS order_events (seq INTEGER PRIMARY KEY AUTOINCREMENT, orderId TEXT, "
        "orderCode TEXT, orderDate TEXT, shopName TEXT, atMillis INTEGER, change TEXT, note TEXT)"
    )
    conn.execute(
        "CREATE TABLE IF NOT EXISTS shop_log (id TEXT PRIMARY KEY, data TEXT, removedAt INTEGER DEFAULT 0)"
    )
    conn.execute("CREATE TABLE IF NOT EXISTS record_files (path TEXT PRIMARY KEY, hash TEXT)")


def reconcile(conn):
    """Copy every order and shop change into the permanent logs. Nothing is ever removed from them."""
    now = _now_ms()

    def pick(row, fields):
        return {f: row.get(f) for f in fields}

    def event(row, at, change, note=""):
        conn.execute(
            "INSERT INTO order_events (orderId, orderCode, orderDate, shopName, atMillis, change, note) "
            "VALUES (?, ?, ?, ?, ?, ?, ?)",
            (row["id"], row.get("orderCode"), row.get("orderDate"), row.get("shopName"), at, change, note or ""),
        )

    known = {r["id"]: r for r in _rows(conn, "SELECT * FROM order_log")}
    seen = set()
    for raw in _rows(conn, "SELECT * FROM orders"):
        row = pick(raw, ORDER_FIELDS)
        seen.add(row["id"])
        old = known.get(row["id"])
        tag = order_tag(row["status"])
        at = int(row.get("updatedAtMillis") or 0) or now
        data = json.dumps(row, ensure_ascii=False, sort_keys=True)
        if old is None:
            conn.execute(
                "INSERT INTO order_log (id, data, status, firstSeenAt, deliveredAt, cancelledAt) VALUES (?, ?, ?, ?, ?, ?)",
                (row["id"], data, tag, at, at if tag == TAG_DELIVERED else 0, at if tag == TAG_CANCELLED else 0),
            )
            event(row, at, f"Recorded as {tag}", row.get("note"))
            continue
        if old["data"] == data and not old["deletedAt"]:
            continue
        conn.execute("UPDATE order_log SET data = ?, status = ?, deletedAt = 0 WHERE id = ?", (data, tag, row["id"]))
        if old["deletedAt"]:
            event(row, now, f"Restored as {tag}")
        elif old["status"] != tag:
            event(row, at, f"{old['status']} to {tag}", row.get("note"))
        else:
            before = json.loads(old["data"])
            changed = [f for f in ("itemsSummary", "totalAmount", "routeId", "shopName", "orderDate", "note")
                       if before.get(f) != row.get(f)]
            if changed:
                event(row, at, "Edited: " + ", ".join(changed))
        if tag != old["status"]:
            if tag == TAG_DELIVERED:
                conn.execute("UPDATE order_log SET deliveredAt = ? WHERE id = ?", (at, row["id"]))
            elif tag == TAG_CANCELLED:
                conn.execute("UPDATE order_log SET cancelledAt = ? WHERE id = ?", (at, row["id"]))
    for order_id, old in known.items():
        if order_id not in seen and not old["deletedAt"]:
            conn.execute("UPDATE order_log SET deletedAt = ? WHERE id = ?", (now, order_id))
            event(json.loads(old["data"]), now, f"{old['status']} to {TAG_DELETED}")

    known_shops = {r["id"]: r for r in _rows(conn, "SELECT * FROM shop_log")}
    seen = set()
    for raw in _rows(conn, "SELECT * FROM shops"):
        row = pick(raw, SHOP_FIELDS)
        seen.add(row["id"])
        data = json.dumps(row, ensure_ascii=False, sort_keys=True)
        old = known_shops.get(row["id"])
        if old is None or old["data"] != data or old["removedAt"]:
            conn.execute(
                "INSERT INTO shop_log (id, data, removedAt) VALUES (?, ?, 0) "
                "ON CONFLICT(id) DO UPDATE SET data = excluded.data, removedAt = 0",
                (row["id"], data),
            )
    for shop_id, old in known_shops.items():
        if shop_id not in seen and not old["removedAt"]:
            conn.execute("UPDATE shop_log SET removedAt = ? WHERE id = ?", (now, shop_id))


# ---------- Minimal Excel writer ----------

def _col(i):
    name = ""
    i += 1
    while i:
        i, r = divmod(i - 1, 26)
        name = chr(65 + r) + name
    return name


def _cell(ref, value, style):
    if isinstance(value, (int, float)) and not isinstance(value, bool):
        return f'<c r="{ref}" s="{style}"><v>{value}</v></c>'
    text = escape(BAD_XML_RE.sub("", "" if value is None else str(value)))[:32000]
    return f'<c r="{ref}" s="{style}" t="inlineStr"><is><t xml:space="preserve">{text}</t></is></c>'


def build_xlsx(sheets):
    """sheets: list of (name, title, [(heading, width)], rows)."""
    import io
    out = io.BytesIO()
    with zipfile.ZipFile(out, "w", zipfile.ZIP_DEFLATED) as z:
        z.writestr("[Content_Types].xml", '<?xml version="1.0" encoding="UTF-8" standalone="yes"?><Types xmlns="http://schemas.openxmlformats.org/package/2006/content-types"><Default Extension="rels" ContentType="application/vnd.openxmlformats-package.relationships+xml"/><Default Extension="xml" ContentType="application/xml"/><Override PartName="/xl/workbook.xml" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.sheet.main+xml"/><Override PartName="/xl/styles.xml" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.styles+xml"/>' + "".join(f'<Override PartName="/xl/worksheets/sheet{i}.xml" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.worksheet+xml"/>' for i in range(1, len(sheets) + 1)) + "</Types>")
        z.writestr("_rels/.rels", '<?xml version="1.0" encoding="UTF-8" standalone="yes"?><Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships"><Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/officeDocument" Target="xl/workbook.xml"/></Relationships>')
        z.writestr("xl/workbook.xml", '<?xml version="1.0" encoding="UTF-8" standalone="yes"?><workbook xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main" xmlns:r="http://schemas.openxmlformats.org/officeDocument/2006/relationships"><sheets>' + "".join(f'<sheet name="{escape(s[0][:31])}" sheetId="{i}" r:id="rId{i}"/>' for i, s in enumerate(sheets, 1)) + "</sheets></workbook>")
        z.writestr("xl/_rels/workbook.xml.rels", '<?xml version="1.0" encoding="UTF-8" standalone="yes"?><Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">' + "".join(f'<Relationship Id="rId{i}" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/worksheet" Target="worksheets/sheet{i}.xml"/>' for i in range(1, len(sheets) + 1)) + f'<Relationship Id="rId{len(sheets) + 1}" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/styles" Target="styles.xml"/></Relationships>')
        z.writestr("xl/styles.xml", '<?xml version="1.0" encoding="UTF-8" standalone="yes"?><styleSheet xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main"><numFmts count="1"><numFmt numFmtId="164" formatCode="#,##0.00"/></numFmts><fonts count="3"><font><sz val="11"/><name val="Calibri"/></font><font><b/><sz val="11"/><color rgb="FFFFFFFF"/><name val="Calibri"/></font><font><b/><sz val="14"/><name val="Calibri"/></font></fonts><fills count="3"><fill><patternFill patternType="none"/></fill><fill><patternFill patternType="gray125"/></fill><fill><patternFill patternType="solid"><fgColor rgb="FF1F4E5F"/></patternFill></fill></fills><borders count="2"><border/><border><left style="thin"><color rgb="FFC5CCD3"/></left><right style="thin"><color rgb="FFC5CCD3"/></right><top style="thin"><color rgb="FFC5CCD3"/></top><bottom style="thin"><color rgb="FFC5CCD3"/></bottom></border></borders><cellStyleXfs count="1"><xf/></cellStyleXfs><cellXfs count="4"><xf borderId="1" applyBorder="1" applyAlignment="1"><alignment vertical="top" wrapText="1"/></xf><xf fontId="1" fillId="2" applyFont="1" applyFill="1" applyAlignment="1"><alignment vertical="center" wrapText="1"/></xf><xf fontId="2" applyFont="1"/><xf numFmtId="164" borderId="1" applyBorder="1" applyNumberFormat="1" applyAlignment="1"><alignment vertical="top"/></xf></cellXfs></styleSheet>')
        for i, (_, title, columns, rows) in enumerate(sheets, 1):
            last = _col(len(columns) - 1)
            xml = ['<?xml version="1.0" encoding="UTF-8" standalone="yes"?><worksheet xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main"><sheetPr><pageSetUpPr fitToPage="1"/></sheetPr><sheetViews><sheetView workbookViewId="0"><pane ySplit="2" topLeftCell="A3" activePane="bottomLeft" state="frozen"/></sheetView></sheetViews><cols>']
            xml += [f'<col min="{c}" max="{c}" width="{w}" customWidth="1"/>' for c, (_, w) in enumerate(columns, 1)]
            xml.append("</cols><sheetData>")
            xml.append(f'<row r="1">{_cell("A1", title, 2)}</row>')
            xml.append('<row r="2">' + "".join(_cell(f"{_col(c)}2", h, 1) for c, (h, _) in enumerate(columns)) + "</row>")
            for r, row in enumerate(rows, 3):
                xml.append(f'<row r="{r}">' + "".join(_cell(f"{_col(c)}{r}", v, 3 if isinstance(v, float) else 0) for c, v in enumerate(row)) + "</row>")
            xml.append(f'</sheetData><autoFilter ref="A2:{last}{max(2, len(rows) + 2)}"/><pageMargins left="0.4" right="0.4" top="0.5" bottom="0.5" header="0.3" footer="0.3"/><pageSetup paperSize="9" orientation="landscape" fitToWidth="1" fitToHeight="0"/></worksheet>')
            z.writestr(f"xl/worksheets/sheet{i}.xml", "".join(xml))
    return out.getvalue()


# ---------- Record files ----------

def _load(conn):
    orders = []
    for r in _rows(conn, "SELECT * FROM order_log"):
        o = json.loads(r["data"])
        o.update(tag=order_tag(o["status"], r["deletedAt"]), firstSeenAt=r["firstSeenAt"], deliveredAt=r["deliveredAt"],
                 cancelledAt=r["cancelledAt"], deletedAt=r["deletedAt"])
        day = str(o.get("orderDate") or "")[:10]
        o["day"] = day if DATE_RE.match(day) else _when(r["firstSeenAt"])[:10]
        orders.append(o)
    orders.sort(key=lambda o: (o["day"], str(o.get("orderCode"))))
    shops = [dict(json.loads(r["data"]), removedAt=r["removedAt"]) for r in _rows(conn, "SELECT * FROM shop_log")]
    shops.sort(key=lambda s: str(s.get("shopCode")))
    routes = {r["id"]: r for r in _rows(conn, "SELECT * FROM routes")}
    names = {}
    for s in _rows(conn, "SELECT productCode, productName, packSize FROM stocks"):
        names[str(s["productCode"]).upper()] = (s["productName"], s["packSize"])
    for p in _rows(conn, "SELECT productCode, name, packSize, variantsJson FROM products"):
        names[str(p["productCode"]).upper()] = (p["name"], p["packSize"])
        try:
            variants = json.loads(p["variantsJson"] or "[]")
        except ValueError:
            variants = []
        for v in variants if isinstance(variants, list) else []:
            code = v.get("sku") if isinstance(v, dict) else None
            if code:
                names[str(code).upper()] = (p["name"], v.get("packSize") or p["packSize"])
    return orders, shops, routes, names


SHOP_COLUMNS = [
    ("Shop ID", 12), ("Shop Name", 28), ("Owner", 20), ("Phone", 15), ("Second Phone", 15), ("Address", 38),
    ("PIN", 9), ("Route", 24), ("Hub", 20), ("Status", 11), ("Price Notes", 26), ("Note", 28), ("Map Link", 24),
    ("Latitude", 11), ("Longitude", 11), ("Last Order", 12), ("Added By", 16), ("Last Updated", 17),
]


def _shop_row(s, routes):
    route = routes.get(s.get("routeId"), {})
    return [s.get("shopCode"), s.get("name"), s.get("ownerName"), s.get("phone"), s.get("secondaryPhone"), s.get("address"),
            s.get("pinCode"), route.get("name") or s.get("routeId"), s.get("hubId"), s.get("status"), s.get("confirmedPriceNotes"),
            s.get("note"), s.get("mapsLink"), str(s.get("latitude") or ""), str(s.get("longitude") or ""), s.get("lastOrderDate"),
            s.get("addedBy"), _when(s.get("updatedAtMillis"))]


def plan_files(conn, today=None):
    """Return {relative path: bytes-producing function, content hash} for every record file."""
    today = today or datetime.now().strftime("%Y-%m-%d")
    orders, shops, routes, names = _load(conn)
    shop_by_id = {s["id"]: s for s in shops}
    shop_by_code = {s.get("shopCode"): s for s in shops if s.get("shopCode")}
    files = {}

    def add(path, sheets):
        digest = hashlib.sha256(json.dumps(sheets, ensure_ascii=False).encode("utf-8")).hexdigest()
        files[path] = (digest, lambda: build_xlsx(sheets))

    current = [s for s in shops if not s["removedAt"]]
    removed = [s for s in shops if s["removedAt"]]
    if shops:
        rows = [_shop_row(s, routes) for s in current]
        gone = [_shop_row(s, routes) + [_when(s["removedAt"])] for s in removed]
        sheets = [("Shops", f"All shops ({len(rows)})", SHOP_COLUMNS, rows),
                  ("Removed Shops", f"Shops removed from the app ({len(gone)})", SHOP_COLUMNS + [("Removed On", 17)], gone)]
        add(f"{SHOPS_FOLDER}/Shops Master.xlsx", sheets)
        daily = f"{SHOPS_FOLDER}/Daily Copies/{today[:7]}/Shops {today}"
        add(daily + ".xlsx", sheets)
        # The app can restore this file with "Pick Local JSON". Removed shops are included for reference only.
        body = json.dumps({"app": "Homely by Homie", "exportedAt": today,
                           "shops": [{k: v for k, v in s.items() if k != "removedAt"} for s in current],
                           "removedShops": removed}, ensure_ascii=False, indent=2).encode("utf-8")
        files[daily + ".json"] = (hashlib.sha256(body).hexdigest(), lambda: body)

    def shop_of(o):
        return shop_by_id.get(o.get("shopId")) or shop_by_code.get(o.get("shopCode")) or {}

    def route_of(o):
        rid = shop_of(o).get("routeId") or o.get("routeId")
        return rid, routes.get(rid, {})

    days, months = {}, {}
    for o in orders:
        if o["day"]:
            days.setdefault(o["day"], []).append(o)
            months.setdefault(o["day"][:7], []).append(o)

    for day, items in days.items():
        totals = {}
        for o in items:
            if o["tag"] in (TAG_CANCELLED, TAG_DELETED):
                continue
            for token in str(o.get("itemsSummary") or "").split(","):
                match = ITEM_RE.search(token)
                if match:
                    code = match.group(1).strip().upper()
                    totals[code] = totals.get(code, 0) + int(match.group(2))
                elif token.strip():
                    totals[token.strip()] = totals.get(token.strip(), 0)
        summary = [[code, *(names.get(code) or (code, "")), qty] for code, qty in sorted(totals.items())]
        by_vehicle = []
        for o in sorted(items, key=lambda x: (str(route_of(x)[1].get("name") or route_of(x)[0]), str(x.get("orderCode")))):
            shop, (rid, route) = shop_of(o), route_of(o)
            by_vehicle.append([route.get("name") or rid, route.get("vehicle"), route.get("driverName"), o.get("orderCode"),
                               o.get("shopName"), shop.get("phone"), shop.get("address"),
                               o.get("itemsSummary"), int(o.get("itemCount") or 0), o["tag"], o.get("note")])
        add(f"{PACKING_FOLDER}/{day[:7]}/Packing List {day}.xlsx", [
            ("Orders by Vehicle", f"Packing list {day}: {len(items)} order(s)",
             [("Route", 17), ("Vehicle", 17), ("Driver", 12), ("Order", 10), ("Shop", 20), ("Phone", 12),
              ("Address", 24), ("Items", 24), ("Packets", 8), ("Tag", 13), ("Note", 15)], by_vehicle),
            ("Total to Pack", f"Products to pack on {day} (cancelled and deleted orders are left out)",
             [("Code", 14), ("Product", 34), ("Pack Size", 18), ("Quantity", 11)], summary),
        ])

    events = {}
    for e in _rows(conn, "SELECT * FROM order_events ORDER BY seq"):
        events.setdefault(e["orderId"], []).append(e)
    columns = [("Order Date", 12), ("Order", 12), ("Tag", 22), ("Shop ID", 11), ("Shop", 26), ("Phone", 15), ("Route", 24),
               ("Vehicle", 26), ("Items", 38), ("Packets", 9), ("Amount", 13), ("Delivered On", 17), ("Cancelled On", 17),
               ("Deleted On", 17), ("Note / Reason", 32), ("First Recorded", 17)]
    for month, items in months.items():
        def line(o):
            shop, (rid, route) = shop_of(o), route_of(o)
            return [o["day"], o.get("orderCode"), o["tag"], o.get("shopCode"), o.get("shopName"), shop.get("phone"),
                    route.get("name") or rid, route.get("vehicle"), o.get("itemsSummary"), int(o.get("itemCount") or 0),
                    float(o.get("totalAmount") or 0), _when(o["deliveredAt"]), _when(o["cancelledAt"]), _when(o["deletedAt"]),
                    o.get("note"), _when(o["firstSeenAt"])]
        delivered = [o for o in items if o["tag"] == TAG_DELIVERED]
        cancelled = [o for o in items if o["tag"] in (TAG_CANCELLED, TAG_DELETED)]
        log = sorted((e for o in items for e in events.get(o["id"], [])), key=lambda e: e["seq"])
        add(f"{HISTORY_FOLDER}/{month[:4]}/Order History {month}.xlsx", [
            ("All Orders", f"Order history {month}: {len(items)} order(s)", columns, [line(o) for o in items]),
            ("Delivered", f"Delivered ({len(delivered)})", columns, [line(o) for o in delivered]),
            ("Cancelled", f"Cancelled, undelivered or deleted ({len(cancelled)})", columns, [line(o) for o in cancelled]),
            ("Change Log", "Every change, oldest first",
             [("Date and Time", 17), ("Order", 12), ("Shop", 28), ("Change", 42), ("Note", 40)],
             [[_when(e["atMillis"]), e["orderCode"], e["shopName"], e["change"], e["note"]] for e in log]),
        ])
    return files


def write_files(db_path, data_dir, today=None):
    """Write only the files whose contents changed. Returns (written, files open in Excel)."""
    root = os.path.join(data_dir, ROOT_FOLDER)
    written, locked = [], []
    conn = sqlite3.connect(db_path, timeout=20)
    try:
        saved = dict(conn.execute("SELECT path, hash FROM record_files").fetchall())
        files = plan_files(conn, today)
        for rel, (digest, make) in files.items():
            target = os.path.join(root, *rel.split("/"))
            if saved.get(rel) == digest and os.path.exists(target):
                continue
            os.makedirs(os.path.dirname(target), exist_ok=True)
            temp = target + ".tmp"
            try:
                if rel not in saved and os.path.exists(target):
                    # A new or reset database must not wipe out records from the old one.
                    base, ext = os.path.splitext(target)
                    os.replace(target, f"{base} (old copy {datetime.now():%Y-%m-%d %H%M%S}){ext}")
                with open(temp, "wb") as f:
                    f.write(make())
                os.replace(temp, target)
            except PermissionError:
                locked.append(rel)
                try:
                    os.remove(temp)
                except OSError:
                    pass
                continue
            conn.execute("INSERT INTO record_files (path, hash) VALUES (?, ?) ON CONFLICT(path) DO UPDATE SET hash = excluded.hash", (rel, digest))
            conn.commit()
            written.append(rel)
    finally:
        conn.close()
    return written, locked


_changed = threading.Event()


def mark_changed():
    _changed.set()


def start_writer(db_path, data_dir):
    """Update the Excel files in the background, so phones never wait for them."""
    def run():
        told = set()
        retry = False
        while True:
            _changed.wait(timeout=30 if retry else 600)
            time.sleep(2)  # collect a burst of phone updates into one write
            _changed.clear()
            try:
                _, locked = write_files(db_path, data_dir)
                for rel in set(locked) - told:
                    print(f"[Records] Close this file in Excel so it can be updated: {rel}")
                told = set(locked)
                retry = bool(locked)
            except Exception as exc:
                print(f"[Records] Could not update the Excel files, will retry: {exc}")
                retry = True

    mark_changed()
    threading.Thread(target=run, daemon=True, name="homely-records").start()
