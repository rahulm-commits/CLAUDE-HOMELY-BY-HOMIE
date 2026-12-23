# Homely by Homie Laptop Local Server

Run this local server on your laptop so the Homely by Homie Android app can sync **shops, orders, and routes** directly to your laptop over Wi-Fi (or phone hotspot) in addition to the Global Cloud Server (Firebase Firestore).

## 1. Save & Start in `D:\IDEAS AND PLANS\1 BANANA CHIPS\LOCAL SERVER` (Windows)

1. Copy `server.py`, `dmc_extension.py`, `start_homely_server.bat`, and `change_password.bat` from this `laptop_server` folder into:
   `D:\IDEAS AND PLANS\1 BANANA CHIPS\LOCAL SERVER`
2. Double-click **`start_homely_server.bat`** (or open Command Prompt in that folder and run `python server.py`).
3. If Windows Defender Firewall asks to allow Python on Private/Public networks, click **Allow access** so your phone can reach port `8787`.

All synced records are stored directly inside `D:\IDEAS AND PLANS\1 BANANA CHIPS\LOCAL SERVER`:
- `homely_laptop.db` (SQLite database)
- `homely_data.json` (auto-updated readable JSON of all routes, shops & orders)
- `homely_shops.csv` (auto-updated Excel-ready CSV)

### Mac / Linux
```bash
cd laptop_server
python3 server.py
```
Optional custom folder:
```bash
python3 server.py --data-dir "/path/to/LOCAL SERVER"
```

## 2. Connect Your Phone App

1. Connect your **laptop and Android phone to the same Wi-Fi** (or turn ON your phone's hotspot and connect your laptop to it).
2. In the Homely by Homie Android app, tap the top status pill on **Home** (or **Sync / Queue** on **Shops**).
3. Enter the URL printed in your laptop terminal, for example:
   `http://192.168.1.45:8787`
4. Enter the password shown in the laptop server window into the **Laptop Server Password (Access Token)** box.
5. Tap **Save & Test** — once connected, Laptop Sync activates automatically.
6. Tap **Sync Now** to push all phone/cloud records to your laptop, or **Pull From Laptop** to download edits made on your laptop!

## 3. Password

The server automatically creates a password on first start and prints it in the laptop server window (and stores it locally in `server_password.txt`). Enter that same password in the Android app's **Access Token** box (and use any user name with that password when opening the web dashboard). To view or change the password at any time, double-click **`change_password.bat`**.

> **Note about Global Cloud Server:** Cloud sync uses Firebase Firestore under your Google account. Make sure you sign in with Google (instead of "Skip Login (Test Mode)") whenever you want records synced to the Global Cloud Server as well.
