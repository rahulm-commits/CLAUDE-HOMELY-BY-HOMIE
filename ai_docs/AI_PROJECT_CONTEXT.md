# AI PROJECT CONTEXT — Developer Rules & Prompting Guide

Read this file first before making any future edits to the **Homely by Homie** codebase.

## 1. Critical Rules for Future AI Modifications
1. **Never break existing schemas:** `HomelyDatabase` is at version `9` in `homely_local.db`. Any new auxiliary features should use a separate Room DB or additive migration tested with Robolectric.
2. **Respect `firestore.rules`:** All Firestore reads/writes must stay scoped under `/users/{userId}/...` with exact whitelisted field names and server timestamps. Never introduce client writes to top-level root collections unless rules are updated and tested.
3. **Never touch `HomelyBottomBar` unnecessarily:** Core operations already use `HOME`, `SHOPS`, `ORDERS`, `ROUTES`, `PACKING`, `TRANSPORT`, and expandable `MORE` (`PRODUCTS`, `PAYMENTS`, `SUPPLIERS`). Secondary admin tools live in `SyncServerScreen` -> `DataManagementCentre`.
4. **Keep Google Play compliance strict:** Never add `READ_EXTERNAL_STORAGE`, `WRITE_EXTERNAL_STORAGE`, `MANAGE_EXTERNAL_STORAGE`, `READ_MEDIA_IMAGES`, or `READ_MEDIA_VIDEO`. Always use Photo Picker (`PickVisualMedia`), SAF (`OpenDocumentTree` / `OpenDocument` / `CreateDocument`), and `FileProvider`.
5. **No hardcoded secrets/passwords:** Admin credentials, PIN hashes, and optional API tokens live in `DmcSecurityManager` / `ServerConfigStore` (DataStore) or Android AI Studio Secrets (`BuildConfig`).
6. **Build & Test Environment Rules (Important):**
   - Use `gradle` CLI (`gradle :app:testDebugUnitTest`), NEVER `./gradlew`.
   - Do not modify `debug.keystore`, `signingConfigs`, or `applicationId` (`com.aistudio.homelybyhomie.wcgnst`).
   - Do not modify `AppCompat`/XML unless needed; UI is 100% Jetpack Compose Material 3 (`HomelyTheme`, `darkTheme = true` default, semantic colors in `MaterialTheme.semanticColors`).

## 2. Key Entry Points Reference
- **App Navigation Shell:** `app/src/main/java/com/example/ui/HomelyApp.kt`
- **State Coordinator:** `app/src/main/java/com/example/ui/viewmodel/HomelyViewModel.kt`
- **Offline Sync & Dual Server:** `app/src/main/java/com/example/data/repository/SyncCoordinatorRepository.kt`
- **Data Management Centre Root:** `app/src/main/java/com/example/ui/datamanagement/DmcMainScreen.kt`
- **Laptop LAN Server:** `laptop_server/server.py` + `laptop_server/dmc_extension.py`

## 3. Verification Checklist After Any Change
1. Run `compile_applet` (only after closing any manual `gradle` task).
2. Run unit & Robolectric tests (`DataManagementCentreTest`, `OfflineQueueAndLaptopSyncTest`, `RoomOfflineFirestoreCacheTest`, `TransportNavigationTest`, `RoutePlanningTest`, `OrderPickCallEditDeleteAndDeliveryTest`).
3. If editing Python server code, verify syntax via `python3 -m py_compile laptop_server/server.py laptop_server/dmc_extension.py`.
