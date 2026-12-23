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

## 4. Rules for future AI edits
- **Keep core identity & config intact:** Never change the package name / `applicationId` (`com.aistudio.homelybyhomie.wcgnst`), `signingConfigs`, `app/google-services.json`, or the Firestore database id (`ai-studio-android-homelyby-d32f2129-8d85-4600-95b3-a2c453c0c284` in `firebase_applet_config.xml` and `firebase.json`).
- **Never add made-up amounts to totals:** Dashboard metrics, sales, order counts, and receivable/payable balances must come strictly from real records (`0` when empty). Do not add placeholder numbers, multipliers, or fallback estimates.
- **Never hide cloud errors:** Surface failures from Firestore reads, writes, and starter-data seeding as a short plain `"Cloud error: <reason>"` message (without emails, user IDs, or raw JSON), keep offline behavior separate when offline, and clear the error on the next successful cloud read or write.
- **Version Room database changes properly:** `HomelyDatabase` is currently at version `10`. Whenever any Room table or column changes, raise the database version and add a proper `Migration`.
- **Keep each user's unsynced records separate:** Always filter pending queue reads, pushes, and remaining counts by `belongsToActiveUser(entity.userId, currentUserId)` so one account never pushes or deletes another account's offline records.
- **Update `firestore.rules` and save payloads together:** Keep every field name, type, optional key, and immutable field (`createdAt`, `userId`) synchronized between `firestore.rules` and repository payloads; never overwrite existing documents with a new `createdAt` server timestamp.
- **Never write passwords or API keys in the project:** Do not commit or hardcode secrets, tokens, or passwords in source files, docs, or configs (keep `server_password.txt` gitignored and use the Secrets panel / DataStore).
- **Run the build and tests after every change:** Build the app and run the unit test suite (excluding `HomelyRepositoryRuleTest` when the Firebase emulator is not running) after every edit.
