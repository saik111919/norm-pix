# NormPix architecture

Verified 2026-10-27 against commit `763cc08f` (v1.5.0 in the working tree). Volatile numbers (versions, DB versions) are re-checked by
`scripts/verify.sh`; trust the code over this file if they ever disagree, then fix this file.

Contents: 1 Stack and build · 2 Process wiring · 3 Data and storage · 4 Money model · 5 UI wiring and navigation ·
6 Preferences (and how to add a setting) · 7 Settings UI · 8 Test infrastructure

## 1. Stack and build

- One Gradle module `:app` (`native/settings.gradle.kts`, root project name `NormPix`). The Android project is `native/`;
  the repo root also holds `README.md`, `docs/` (README pictures; `docs/screenshots` is generated), `.github/workflows/`
  and `.claude/` (this skill).
- Kotlin 2.4.0, AGP 9.1.0, Gradle wrapper 9.3.1. The Gradle daemon asks for **JDK 25**
  (`native/gradle/gradle-daemon-jvm.properties`, auto-provisioned); source/target compatibility is Java 17.
- Compose BOM 2026.09.00, which pins **material3 1.4.0** (see `verified-facts.md`: it lacks the Expressive composables).
  Also: navigation-compose 2.10.2, lifecycle 2.10.0, activity-compose 1.13.0, biometric 1.1.0, core-ktx 1.19.1,
  exifinterface, `material-kolor` 5.0.1 (palettes from a seed colour), `androidx.graphics:graphics-shapes` 1.1.0 (the
  loader's shape morph), ML Kit text-recognition 16.0.1 (on-device OCR for card scan and receipts), ML Kit barcode-scanning
  17.3.0 (bundled model, no Play Services download: reads a loyalty card's code from a photo or screenshot), ZXing core 3.5.4
  (draws those codes; pure Java, Apache-2.0, `assets/licenses/zxing.txt`, About > Credits), AndroidSVG 1.4 (bank
  logos), coroutines 1.10.2, kotlinx-serialization-json 1.10.0. Versions live in `native/gradle/libs.versions.toml`.
- Tests: JUnit 4.13.2, kotlin-test, Robolectric 4.17, androidx test core/ext-junit, compose `ui-test-junit4`,
  coroutines-test.
- **No DI framework, no Room, no Hilt.** Plain constructor injection through `AppContainer`; raw `SQLiteOpenHelper`
  databases; `SharedPreferences`; JSON by kotlinx-serialization.
- `applicationId` `com.example.normpix`, minSdk 26, targetSdk 35, compileSdk 37 (`android.suppressUnsupportedCompileSdk`
  in `native/gradle.properties`).
- `versionName` is in `native/app/build.gradle.kts` `defaultConfig`; `versionCodeOf` turns `X.Y.Z` into `X*10000+Y*100+Z`
  (minor and patch must stay below 100). CI overrides it through `NORMPIX_VERSION_NAME` / `normpixVersionName`.
- Build types: `debug` (signed with the committed `native/app/debug.keystore`); `qa` (initWith debug, application id
  suffix `.qa`, label "NormPix QA" from `app/src/qa/AndroidManifest.xml`, installs beside the real app, FLAG_SECURE off so
  screenshots work); `release` (R8 minify + resource shrink, `BuildConfig.SECURE_WINDOW` true, `UPDATES_ENABLED` true,
  phone ABIs only, native libs stored compressed).
- `BuildConfig` fields: `SECURE_WINDOW`, `UPDATES_ENABLED`, `UPDATE_REPOSITORY` (default `saik111919/norm-pix`; override
  `NORMPIX_UPDATE_REPOSITORY` / `normpixUpdateRepository`). Only a release updates itself: debug and qa carry another key.
- ABIs: release carries `arm64-v8a` + `armeabi-v7a` (`-PemulatorAbi` adds `x86_64`); `-PsplitAbis` (what CI uses) builds one
  APK per CPU plus a universal one (CI publishes only the universal one). AGP does not treat the ABI filter as an input of the package step, so after switching
  between these, rebuild with `:app:stripReleaseDebugSymbols :app:packageRelease --rerun` and check the APK's `.so` files.
- `DropTelemetryBackend` (task in `app/build.gradle.kts`) removes ML Kit's `CctBackendFactory` meta-data from every
  variant's merged manifest, so ML Kit's telemetry has no backend to upload to.
- Locale: `localeFilters += "en"`. **All UI text is hard-coded English in Kotlin**; there is no `stringResource` use
  anywhere and `res/values/strings.xml` is a few lines (app/widget labels). Don't introduce string resources piecemeal.
- `proguard-rules.pro` keeps the no-argument constructors ML Kit builds its components with by reflection (R8 removed
  them once and text recognition never started).
- `native/gradle.properties`: build cache and parallel on; `kotlin.incremental=false` because the project (D:) and Gradle's
  caches (C:) are on different Windows drives ("different roots" error otherwise).
- Assets (~6 MB in `app/src/main/assets`): `banks/`, `brandlogos/`, `brands/`, `fluent3d/` (Microsoft Fluent Emoji 3D,
  MIT), `licenses/`, `wallet.svg`. The default font is bundled: `res/font/gs_flex.ttf` (Google Sans Flex, SIL OFL).
  `native/design/` holds the generators for launcher icons (`app-icon/`), the watch-dial widget's rings (`clock-widget/`,
  Python) and the cookie clocks' faces and hands (`cookie-clock/CookieFace.java`, plain Java: `java CookieFace.java`).
- Lint: `ChromeOsAbiSupport` is disabled on purpose. Expect 0 errors and a handful of advisory warnings.
- Test options: Android resources included; test JVM heap 2 GB and `--enable-native-access=ALL-UNNAMED`;
  `-Pscreenshots=<dir>` sets `normpix.screenshots` for `ReadmeScreenshots`.

## 2. Process wiring

- `NormPixApplication` builds the `AppContainer` (`buildContainer`), creates notification channels (reminders, card
  expiry), points `NfcCardOutletService.isAllowed` at the availability schedule and NormPix being in front, and starts observers that must work
  without any screen open: `followCardsForExpiry` (card expiry tracker syncs only from a successfully loaded list),
  `followCardsForBanks` (`CardBankLinker` links cards to banks once finance is loaded), `updates.start()`,
  `followUpdateSettings` (background update job follows Settings), `followAutoBackupSettings` (the automatic backup's job follows
  `autoBackupPlan()`; first `AutoBackupService.tidy()` deletes a sealed password left behind with the feature off),
  `followLedgerForWidgets` (redraws the Recent widget 500 ms after the ledger or how it is shown changes).
- `AppContainer` (`NormPixApplication.kt`) holds: `preferences` (AppPreferences), `finance` (FinanceController),
  `reminders` (RemindersController), `vault` + `cards` (CardVault, CardsController), `lock` (AppLockService), `host`
  (ActivityHost), `nfc`, `registeredTags`, `scanner` (null in tests), `alarms`, `clipboard` (SecureClipboard), `expiry`
  (CardExpiryTracker), `receipts` (ReceiptSharer), `sharedPictures`
  (SharedPictureReader), `passes` (PassesController; an in-memory vault by default, `pass_vault.bin` in the app), `passScanner`
  (PassCodeReader?, ML Kit barcode-scanning in the app, null in tests; the sample container shares the real one), `updates` (AppUpdater?, null in tests), `widgetRequests`, `autoBackup` (AutoBackupService?, null in
  tests; `buildContainer` binds its data to the container being built through a `lateinit` local, so it always reads the real
  data), `isSampleData` (true only for `DummyData`'s container), plus the request flows
  `reminderAlerts`, `walletRequests`, `updateRequests`. Every service has an inert default so a
  test builds a container cheaply.
- **Sample data** is a second container: `DummyData.open(context, real, now)` (`DummyData.kt`) with in-memory
  databases, an in-memory vault and cache-dir pictures, sharing the real container's non-data services. **A service added
  to `AppContainer` must be passed through in `DummyData` too** (`receipts = real.receipts`, ...) or the sample mode
  silently gets the inert default; `DummyDataTest` asserts it. The sample container passes `autoBackup = real.autoBackup` and
  `isSampleData = true` (`AutoBackupServiceTest` asserts both, and that a backup made from it holds the real data only).
- `MainActivity` is a `FragmentActivity` (BiometricPrompt needs one). Release sets FLAG_SECURE (no screenshots, blank
  recents thumbnail). It goes edge-to-edge, wires `host.activity` and `lock.authenticator`, and turns launch/new intents
  into container flows: a reminder id (alert screen), card-expiry (open Wallet), update notification (open update page), a
  widget's request. Lifecycle: `onStart` re-arms expiry alarms and tells the lock the app resumed; `onWindowFocusChanged`
  reconciles the clipboard; `onStop` tells the lock. (The updater is told nothing of the lifecycle any more: it installs nothing.)
- Entry points in `AndroidManifest.xml`: `MainActivity` (**not exported** since 2026-11-13: the exported aliases are how the
  launcher reaches it, and notifications and the widgets' rows start it as NormPix itself; from `adb` start
  an alias, `am start -n <id>/com.example.normpix.IconDefault`, not `MainActivity`); ten launcher `activity-alias`es (`.IconDefault`, `.IconGlossy`,
  `.IconComic`, `.IconMinimal`, `.IconFlat`, `.IconGlass`, `.IconClay`, `.IconPixel`, `.IconPaper`, `.IconNeon`; only the
  default is enabled, `AppIcons.use` swaps); `ShareTransactionActivity` (NoDisplay share target for text/plain and
  image/*; it only hands the share on); `quickadd.QuickAddActivity` (2026-11-16: the see-through overlay a share, the icon's
  shortcuts, the Quick Settings tile and the Add widget open; **not exported**, `singleTask`, `taskAffinity`
  `${applicationId}.quickadd` (its own: the empty affinity is the reminder alert's and the widget settings'), `excludeFromRecents`,
  `Theme.NormPix.Overlay`; second `FragmentActivity` besides MainActivity, so **`host.activity` and `lock.authenticator` have two
  owners**: it takes both in `onCreate` and gives the main screen's back in `onDestroy` - only while they are still its own and the
  main screen is alive. **It never sets `host.visible`**: that flag means the MAIN screen is in front, and the NFC card outlet hands a
  card readied in the main screen's sheet only while it is (2026-11-16 review); see features section 8); three widget receivers; `NfcCardOutletService` (host card emulation); reminder, card-expiry, clipboard-clear
  receivers/services and the update one (`UpdateJobService`, the daily JobScheduler check, job id 7_601 - the update
  download/install service and receivers are gone, see features section 7); `backup.AutoBackupJobService` (the automatic backup, JobScheduler job 7_602, not exported,
  `BIND_JOB_SERVICE`; no network).
- Permissions: NFC, POST_NOTIFICATIONS, USE_EXACT_ALARM (auto-granted on 13+, the user cannot revoke it) + SCHEDULE_EXACT_ALARM
  (`maxSdkVersion` 32), RECEIVE_BOOT_COMPLETED, VIBRATE, INTERNET +
  ACCESS_NETWORK_STATE (updates only), and for the optional reminder delivery USE_FULL_SCREEN_INTENT and SYSTEM_ALERT_WINDOW ("Display over
  other apps", granted by the user in Android's own settings). **No `REQUEST_INSTALL_PACKAGES`, `UPDATE_PACKAGES_WITHOUT_USER_ACTION` or
  `FOREGROUND_SERVICE*`** since 2026-11-16 (updates open in the browser; Play Protect blocked the app with the first; `UpdateManifestTest`
  guards them). No SMS, no notification-listener, no contacts, **no Usage access
  (`PACKAGE_USAGE_STATS`) and no query for every app on the phone** (removed 2026-11-05; `NoUsageAccessTest` guards both). `allowBackup=false` and
  `data_extraction_rules.xml` excludes everything from cloud backup and device transfer.
- Network: `network_security_config.xml` trusts nothing by default and allows only `api.github.com`, `github.com`,
  `objects.githubusercontent.com`, `release-assets.githubusercontent.com` (no cleartext). `updates/UpdateNetwork.kt` keeps
  the same host list; change both together.

## 3. Data and storage

| Store | Where | Notes |
|---|---|---|
| Finance DB | `normpix_finance.encrypted.db` (SQLCipher; was `normpix_finance.db`), `finance/data/FinanceDatabase.kt` | `VERSION` 19 (v19: bulk-purchase & credit-card EMIs as hidden child sub-loans — 3 nullable columns on `accounts`: `loan_parent_account_id REFERENCES accounts(id) ON DELETE SET NULL`, `loan_tax_bp INTEGER`, `loan_category_id REFERENCES categories(id) ON DELETE SET NULL`, plus 1 nullable column on `transactions`: `financed_by_account_id REFERENCES accounts(id) ON DELETE SET NULL` and `idx_tx_financed`; `addEmiLinks` + `ACCOUNT_EXTRA_COLUMNS` safety net; features.md "Bulk-purchase and credit-card EMIs". v18: table `debts` - id, person_id `REFERENCES people ON DELETE CASCADE`, kind (`lent` / `borrowed` / `repaid_to_me` / `repaid_by_me`, a CHECK), amount above zero, occurred_at, note, transaction_id `REFERENCES transactions ON DELETE SET NULL`, created_at, updated_at, indexes on person_id and transaction_id; `addDebts`, `CREATE ... IF NOT EXISTS`, also from `createSchema` and as an `onOpen` safety net; features.md "Lent and borrowed". v17: one empty column on transactions, `split_group TEXT` - the random UUID the parts of one split payment share, null for every other row - and `idx_tx_split` on it; `addSplitGroup`, adds the column only where it is missing and the index `IF NOT EXISTS`, also from `createSchema` and as an `onOpen` safety net; features.md "Split payments". v16: table `goals` - id, name, target above zero, target_date INTEGER ms of the wall-clock day or null, emoji, account_id `REFERENCES accounts ON DELETE SET NULL`, saved never below zero, sort_order, created_at, updated_at; `addGoals`, `CREATE ... IF NOT EXISTS`, also from `createSchema` and as an `onOpen` safety net; features.md "Savings goals". v15: tables `tags` - id, name unique ignoring case, created_at - and `transaction_tags` - transaction_id + tag_id, both foreign keys ON DELETE CASCADE, an index on tag_id; `addTags`, `CREATE ... IF NOT EXISTS`, also from `createSchema` and as an `onOpen` safety net; features.md "Tags and the year by tag". v14: five empty loan columns on accounts: `loan_principal`, `loan_rate_bp`, `loan_tenure_months`, `loan_emi` in minor units / basis points / months, and `loan_start` as every date is kept, INTEGER ms of the wall-clock day; an account is a loan when `loan_principal` is not null; features.md section 2). Tables: accounts, people, banks, categories, transactions, budgets, recurring_rules, tags, transaction_tags, goals, debts, meta (key/value: `currency`, `default_account_id`, and `dismissed_repeat_payees` - the payees the user said "not this one" to; kept across a restore, not in a backup). FKs on; on-disk DBs enable WAL with `PRAGMA synchronous = NORMAL` and `PRAGMA temp_store = MEMORY`. CHECK constraints and triggers enforce positive amounts, transfer shape, "only an expense names a person". Screen loads (`referenceData`, `loadHomeSnapshot`, `loadInsightsSnapshot`, `loadHistoryPage`) batch queries into one `io {}` hop. |
| Reminders DB | `normpix_reminders.encrypted.db` (was `normpix_reminders.db`), `RemindersDatabase.kt` | `VERSION` 2 (reminders can link to a card/account/transaction/recurring rule); on-disk DBs enable WAL + `synchronous = NORMAL` + `temp_store = MEMORY`. |
| Database key | `noBackupFilesDir/database.key` | 32 random bytes sealed by Keystore alias `normpix_database_key_v1` (AES-256-GCM, not auth-bound). Shared by both DBs. Losing it (or the Keystore key) means the encrypted DBs can't open - they are then left untouched and the ledger shows `FinanceStatus.Failed`. |
| Automatic backup password | `noBackupFilesDir/auto_backup.key`, `backup/SealedSecret.kt` | The password the user set for automatic backups (UTF-8), sealed by Keystore alias `normpix_auto_backup_key_v1` (AES-256-GCM, **not** auth-bound so the job can open it), `[12-byte IV][ct+tag]`, temp file + rename, read back after writing. Only while automatic backups are on: turning them off deletes it; never in preferences or a backup. Losing it (or the Keystore key) = `AutoBackupProblem.PasswordMissing`, put right by Change password. |
| Preferences | SharedPreferences `normpix_preferences` | One `AppPrefsState` flow; see section 6. Other files: `normpix_nfc_tags` (registered NFC tags, AES-GCM entries), `normpix_card_expiry`. |
| Card vault | `filesDir/card_vault.bin` | AES-256-GCM, key in Android Keystore, written atomically (`FileCardVault`). Cards are never in the finance DB and never in a normal backup. |
| Pass vault | `filesDir/pass_vault.bin`, `wallet/passes/PassVault.kt` | Loyalty, membership and gift cards (`StoredPass` JSON list), sealed via `SealedFile` v1 (`"pass_vault"`, backward-compatible with legacy v0). A vault that can't be read is never written over (`PassesState.Failed`). Travels only inside the password-locked cards file (v2/v3), like cards. |
| Identity vault & media | `filesDir/vault_docs.bin`, `noBackupFilesDir/vault_media/vm-*.bin`, `wallet/vault/IdentityVault.kt` | Encrypted identity cards and scanned document metadata (`StoredIdentity`, `SealedFile` v1 `"vault_docs"`) plus encrypted front/back photos and rasterized PDF pages (`SealedFile` v1 `"vault_media"`). Metadata travels inside `CardsTransfer` v3; encrypted photos/scans stream inside `app/vault.locked` (`AppBackupManifest` v2, opt-in via `auto_backup_vault` for automatic backups). |
| Pictures | `TransactionPictures` (kept + drafts folders) | A transaction's attached picture; backed up in the full (.zip) backup. |
| Profile photo / custom font | `settings/ProfilePhotos.kt`, `settings/CustomFont.kt` | Files in app storage: `profile/photo-<stamp>.jpg` (framed) or `.gif` (kept as it came); the font file (`CustomFont.FILE_NAME`) in the `fonts` folder plus one more file per extra weight (`CustomFont.extraName`) for a family. Both in the app backup. |

- **Encryption at rest (since 2026-11-03, stage 2).** Both DBs are opened through a `storage/DatabaseEngine`; the app passes
  `EncryptedDatabases.forApp(app)`, tests and the sample data use `DatabaseEngine.Plain` (the default; SQLCipher's native library
  can't load on the JVM). Code is written against androidx `SupportSQLiteDatabase` (SQLCipher's `SQLiteDatabase` implements it);
  `storage/Sql.kt` keeps the platform call names (`rawQuery`, `insertOrThrow`, `insert` = -1 on failure, `replaceOrThrow`,
  `update(table, values, where, args)`, the `query(table, ...)` builder, `transaction {}`) - import them from `com.example.normpix.storage`.
  On first open `EncryptedDatabases` decides the file: encrypted file if present (never falls back to plain; a plain file beside it
  is deleted only if `DatabaseDigest` says it holds the same); else a new encrypted file on a new install; else **moves** the plain
  one: `sqlcipher_export` into `<name>.encrypted.db.partial`, checks `integrity_check` + `cipher_integrity_check` + digest equality,
  renames, then deletes the plain file and its sidecars. Any failure (library won't load, key unavailable, export/verify fails) keeps
  the plain file as it was and retries next start. A **new database** must be opened the same way (pass the engine) and added to the
  move. `EncryptedDatabases.exists(context, name)` is what "has this phone a ledger" checks now.
- **Migrations are additive.** `FinanceDatabase.onUpgrade` is a chain of `if (oldVersion < N) { ... }` steps (v2 banks,
  v3 sub-categories, v4 credit limits, v5 people, v6 rule people, v7 brand icons, v8 transaction pictures, v9 billing days,
  v10 account numbers/card link, v11 later default categories, v12 account number start, v13 the money-sent / money-received
  families: `addDefaultFamilies`, v14 the loan columns: `addLoanColumns`, which adds only the columns that are missing, v15 the tag tables: `addTags`, v16 the goals table: `addGoals`, v17 the split group: `addSplitGroup`, v18 the debts table: `addDebts`, v19 the EMI sub-loan & financed links: `addEmiLinks`). `ALTER TABLE` / new tables only;
  never drop or recreate; existing rows stay exactly as they were. A new migration needs a test that opens a database
  hand-built at the previous version (see `BankMigrationTest`, `PeopleMigrationTest`, `PictureMigrationTest`). `onOpen` also runs
  `ensureAccountColumns` (adds any account column - `ACCOUNT_EXTRA_COLUMNS`, the loan ones included - a database of the current version lacks, empty; `AccountColumnsGuardTest`; it would hide a missing migration step, so `LoanMigrationTest` also runs the step alone): a
  safety net so a mis-numbered database never refuses every account write.
- Backup formats are versioned and **additive**; old files must still restore:
  full finance backup `FinanceBackupCodec.FORMAT_VERSION = 9` (`.json`, or `.zip` with pictures; 3 = may leave out unused default
  categories and names the removed ones, see features.md section 6; 4 = an account may carry a `loan` object and be of the kind `loan`, see
  features.md section 2; 5 = a top-level `tags` list and a transaction's `tags` (ids), see features.md "Tags"; 6 = a top-level `goals` list, the account by id, see features.md "Savings goals"; 7 = a transaction may carry `"splitGroup": "<id>"`, see features.md "Split payments"; 8 = a top-level `debts` list, money lent and borrowed, see features.md "Lent and borrowed"; 9 = optional `parentAccountId`/`taxBp`/`categoryId` on `accounts[].loan` and `financedByAccountId` on `transactions[]` for bulk-purchase & credit-card EMIs; 1 to 8 still restore exactly); app backup
  `AppBackupManifest.VERSION = 2` (zip: finance json, pictures, `app/manifest.json`, `app/settings.json`,
  `app/reminders.json`, `app/profile/`, `app/fonts/`, `app/cards.json`, and optionally streaming encrypted `app/vault.locked` via `VaultMediaArchive` + `LockedFile.Locker`; emits `LEGACY_VERSION = 1` whenever `app/vault.locked` is absent so older backups stay v1); cards file `CardsTransfer.VERSION = 3`
  (AES-256-GCM, PBKDF2 password, min 8 chars; 2 = `passes` array beside `cards`; 3 = additive `identities` array beside `cards` & `passes`. Files with no IDs/passes still emit v1, and passes-only emit v2; the header bound as AAD carries the file's own version so downgrade relabelling fails as a wrong password); locked backup `LockedFile.VERSION = 1` (`backup/LockedFile.kt`: any of the
  restorable backups wrapped whole - line `normpix-locked`, a JSON header line, then 64 KB blocks each sealed with AES-256-GCM
  under a PBKDF2-HMAC-SHA256 key (310,000 rounds, per-file salt), nonce = block number + last-block flag, both lines bound as AAD;
  a `Locker` locks one file only); CSV export. Reading validates first, nothing is written until a snapshot
  validated cleanly, entry names must be plain relative paths, sizes are capped. Restore asks before replacing.
  `update.json` (published by CI) has `schema: 1`.
- Threads: finance and reminders DB work run on dedicated single threads (`normpix-finance-db`, `normpix-reminders-db`);
  repositories take a `dispatcher` parameter so tests run them in place (`Dispatchers.Unconfined`).

## 4. Money model

- Amounts are integer **minor units** (paise); `CurrencySpec` (`finance/domain/Money.kt`). Only **INR is selectable**
  (`CurrencySpec.active`); the other currencies stay in the catalogue for display/restore. `MAX_MAJOR_DIGITS = 12`.
  Indian digit grouping (1,00,000). `MoneyFormatter` honours "amounts hidden".
- `TransactionType` expense | income | transfer. A transfer has a `to_account_id` different from `account_id` and no
  category; expense/income have a category and no `to_account_id`. Only an expense may name a person.
- `AccountKind`: cash, bank, card, wallet, savings, loan, other (stored by key; the keys never change). A fresh install seeds one **Cash** account and a ready-made
  category set (29 top-level families plus sub-categories, `FinanceDatabase.defaultCategories`,
  `CategorySuggestions`). Balance = opening + income - expense + transfers in - out (`finance/domain/Ledger.kt`);
  a credit card's negative balance is what is owed.
- Categories: two levels, same type, a child takes its parent's colour, archive cascades, delete is refused while children
  exist; filtering by a parent includes its children; budgets fold children into the parent (`BudgetOverview.nested`).
- Budgets are per category per `effective_month` (and an overall one), with history. Recurring rules
  (`RecurrenceFrequency` daily/weekly/monthly/yearly, interval, `RepeatEnd` Never/OnDate/After) record themselves on their
  day and advance `next_date`.
- **"As of today"** (`settledCutoff`, `settledBy` in `Period.kt`, `FinanceState.asOf`): an entry dated after today is
  *upcoming*; it is not in balances, "spent this month", budgets, Top spending, Insights or People until its own day, and
  Activity folds such entries into an "Upcoming" row. Past months are untouched. Repository calls take `asOf`. A month's range ends
  at the next month's first moment, which on the month's last day **equals** the cutoff: compare with `==`/`isBefore`, not `!isAfter`.
- Banks: accounts and cards share one `BankCatalog` (built-in `BankDirectory` entries + the user's own, `banks` table;
  stable keys: directory id or `custom-<uuid>`). The bank is the relationship; an account may optionally name its Wallet
  card (`card_id`, one card per account), and may carry `number_ending` (last 4) and `number_start` (first 6) so a receipt's
  digits can be matched.
- "Check and recalculate" (`LedgerCheck.kt`, `FinanceRepository.checkAndRepair`) repairs a fixed list of inconsistencies in
  one SQL transaction with Undo and only *shows* the ambiguous ones (see `features.md`).

## 5. UI wiring and navigation

- `NormPixRoot` (navigation/) sets up theme, lock gate, `OverlayHost`, snackbars, the page blur, the splash and the
  `NavHost`. `AppShell` is the tab host: **Home, Plans & Activity, Insights, Wallet** (`AppDestination`), a floating dock
  (`FloatingNavBar`) on phones and a rail on wide windows, hiding on scroll (`ScrollAwareBar`). `ShellState` (hoisted:
  tab index, section, plans tab) survives navigation. Settings is not a tab.
  **The shell is not a NavHost page** (since 2026-11-08): `PersistentShell` (`AppShell.kt`) composes it *beneath* the NavHost and keeps it
  composed under every pushed page; the `main` route is `shellPage` (`PageTransitions.kt`), an empty entry whose navigation transition
  - which the back gesture seeks - becomes `ShellBeneath.progress`, so the shell is drawn as the page beneath (`BackPreview.revealed`).
  Under a page (`covered`) it takes no touch (a page's empty corners must not reach it), no screen reading and no back
  (`PredictiveBackHandler` / the menu's `BackHandler` stand down, the More menu closes), and its tabs' sensors stop
  (`LocalShellCovered` into `LocalTabVisible`). Why: a page used to dispose it, so the back gesture had nothing under the page but
  the background until let go, and then waited for the whole shell to be composed again (a 450-550 ms frame backing out of Settings,
  measured on the phone and the emulator). A new thing that must not run under a page checks `LocalShellCovered`/`LocalTabVisible`.
- Routes (`Routes` object in `NormPixRoot.kt`): `main`, `notifications`, `categories`, `budget-history`, `repeating-costs`, `forecast`, `bills-calendar`, `people`, `person/{id}`,
  `category/{id}/{month}?from&to`, `account/{id}`, `settings`, `settings/{page}`, `appearance/{section}`, `profile`,
  `search`, `reminder/{id}`, `update`, `changelog`, `about`, `about/{topic}`.
- **Notifications** (`notifications/`, 2026-11-08): one gathering of what needs the user, provided once above the NavHost
  (`ProvideNotifications` / `LocalNotifications`, in `rememberNotifications()`): the banners made by `notifications/NotificationSources.kt`
  (`internal`: `reminderBanners`, `budgetBanners`, `cardExpiryBanners`, `cardLimitBanners`, `crashBanners`, `backupBanners`, `updateBanners`), gathered
  once by `notificationItems(budgets)` as `AppNotification(kind, banner)` in `Notifications`. Home's `NeedsAttention` reads the same
  `notificationItems`: everything but `NotificationKind.Update` folds into the one `attentionBanner(items, open)` (count, `attentionSummary`,
  worst tone; opens `openNotifications`), the update stays its own `BannerStack` (a deck of one). `Banner.detailLine()` is the page's
  second line. The bell on every top-level page is
  `LocalTopBarExtras` (design system `Pages.kt`, which does not know what it is) provided as `NotificationBellExtra`; the
  Notifications page is `Routes.NOTIFICATIONS`, and the strip above the "+" menu's panel is `navigation/NotificationStrip.kt`.
  **Seen is not history**: `Notifications.seen` is `notifications_seen` in preferences (a `\n`-joined string, never backed up,
  kept by "reset to defaults"); opening the page writes what is listed now, so a gone key is new again if it comes back.
- Screens depend on the `AppNavigator` interface (`navigation/AppNavigator.kt`), not on the navigation library;
  `NavControllerNavigator` implements it. Newer methods have a default body (`= Unit` or a fallback) so test doubles keep
  compiling; **a new abstract method must also be added to `RecordingNavigator`** (in `testing/TestEnvironment.kt`).
- Composition locals: `LocalAppContainer`, `LocalAppPreferences`, `LocalNavigator`, `LocalShellState`, `LocalOverlays`,
  `LocalAppScope`, `LocalSnackbars`, `LocalWalletCards`; `rememberFinanceState()` for `FinanceState`;
  `rememberFinanceActions()` for `FinanceActions` (addTransaction, editTransaction, deleteTransaction, showDetails,
  addAccount, manageAccount, addCategory/addSubCategory, addPerson/managePerson, addRecurring/editRecurring,
  addFromShare, payBill). Flows are imperative: they open sheets through `LocalOverlays` and read like straight-line code.
- Controllers: `FinanceController` (`finance/ui/`) holds the small always-needed reference data as `FinanceState`
  (accounts, categories, balances, banks, people, currency, `revision` that increments on every change, `asOf`,
  `upcomingCount`); everything else (history, totals, budgets, charts) is queried from the repository by the screen that
  shows it. `RemindersController`, `CardsController` (state `Loading/Ready/...`).
- Page transitions (`PageTransitions`, `LinuxWindowMotion`) follow `PageAnimationType`; sheets follow
  `SheetAnimationType`; reduced motion removes the app's own motion. Details in `design-system.md`.
- Wide windows branch on window size only (`WindowSize`, `RailStyle`, `isListDetail`, `LocalDetailPane`,
  `LocalDockHosted`, `LocalRailCollapsed`); the phone path is the default and must not change.

## 6. Preferences, and how to add a setting

`settings/AppPreferences.kt`: `AppPrefsState` is an immutable data class exposed as `state: StateFlow` (UI chrome and screens read narrow slices via `collectPreference` so unrelated writes like `notifications_seen` never trigger whole-tree recompositions); setters call
`change({ copy(...) }) { putX(KEY, v) }`. Choice types are enums carrying `label` and `description`
(`PageAnimationType`, `SheetAnimationType`, `BackButtonStyle`, `ProgressStyle`, `MonthControlStyle`, `TopSpendingLayout`,
`AccountsLayout`, `CardsLayout`, `AppLockScope`, `AppLockTimeout`, `ClipboardTimeout`, `AccentColor`, `InterfaceFont`,
`FontPreset`, `ThemeMode`, ...). Defaults (as of 2026-10-26): theme follows the system; accent **Volt** (when wallpaper
colours are off/unavailable); page animation **Linux window**; back button **Top floating circle**; bottom controls off;
month control **Track**; progress **Wavy**; accounts layout **Stack**, cards layout **Stack** (was Cards until 2026-11-02), Top spending **Stack**;
category icons **3D** with shape **None**; font **GS Flex, Zenith preset**; sheet blur on; swipe actions on (edit + delete);
amounts typed on the **NormPix keypad** (`AmountKeypad.App`, Settings > Finance > Typing an amount; since 2026-11-18);
NFC card exchange **Off** (`ScheduledFeature.defaultMode`); wallet lock off (scope Wallet only, timeout immediate);
Save CVV and Store cards on; card limit warning **30%** (`CardLimitWarning`: Off / 30 / 50 / 75 / 90, stored by name, in backups); clipboard clears after **10 s**; amounts shown; notifications on; update checks on (daily,
also at launch), background updates **download then ask**, Wi-Fi only. Read `AppPrefsState` for the full list.

To add a setting, touch these places (the `bottomControls` setting is the worked example):

1. A field with its default on `AppPrefsState`.
2. Read it in the loader (`prefs.getX(K_..., defaults.x)`).
3. A setter using `change({ copy(...) }) { putX(K_..., v) }`.
4. `const val K_... = "snake_case_key"` in the companion. **Keys are persisted: never rename one.**
5. The UI row: Appearance rows live in `settings/ui/AppearanceSectionPages.kt` (a screen per `AppearanceSection`) with a
   summary line in `AppearanceSettingsPage.kt`; other pages are `FinanceSettingsPage`, `DataSettingsPage`,
   `WalletSettingsPage`, `NotificationsSettingsPage`, `AvailabilitySettingsPage`, `SecuritySettingsPage`,
   `UpdatesSettingsPage`, built from `SettingsRows.kt`.
6. A `SettingsEntry(title, page, keywords, appearance = ...)` in `settings/ui/SettingsCatalog.kt` so Settings search finds it.
7. Backup is automatic: `exportAll()` returns every stored key except `BACKUP_EXCLUDED`, so a new key travels with an
   app backup without anyone listing it. Add to the exclusion list only device-specific or secret keys. The automatic backup's
   nine `auto_backup_*` keys (`AUTO_BACKUP_KEYS`: switch, folder URI + name, `AutoBackupEvery`, cards, last time + file, problem +
   time) are excluded **and** kept by `resetToDefaults` (a reset must not leave the sealed password without its switch).
8. Tests: a round trip including `exportAll()["key"]` and a UI test (`BottomControlsSettingTest`).

A new default must not change what an existing user already chose: only explicit picks are stored, and a default is
resolved at read time (`SheetAnimationType.defaultFor`, `ScheduledFeature.defaultRule`).

## 7. Settings UI

- `SettingsPage` = Appearance, Widgets, Finance, Banks, Data, Wallet, Notifications, Availability, Security, Updates. A new page
  needs its title and summary (`SettingsScreen.kt`), hue (`SettingsRows.kt`), icon and search entries (`SettingsCatalog.kt`)
  and its page in `SettingsPageContent` (`SettingsTwoPane.kt`); the build says what is missing. Settings has a search
  field over `SettingsCatalog.entries`. On a wide window Settings is a list beside its page (`SettingsTwoPane`,
  `SettingsListPane`, `SettingsDetail`), including About and its topics.
- `AppearanceSection` = Colors, AppIcon, InterfaceFont, CategoryIcons ("Icons"), ProgressIndicators, Transitions, Effects,
  Controls ("Navigation & controls"), Layouts. **The enum name is a route key: never rename it**; a screen folded into
  another keeps its old name as an alias in `AppearanceSection.named`. A new entry must be given its group, icon, summary
  and screen in `AppearanceSectionPages.kt` (the build says what is missing). The Colors row is the only inline switch row
  (`ColorsSwitchRowTest` pins that).

## 8. Test infrastructure

- ~2,200 `@Test`s across ~240 files in `app/src/test/kotlin/...` mirroring the main packages: pure JVM tests for domain
  and parsers, Robolectric + Compose tests for screens. There is no `androidTest/`; instrumented tests do not exist.
- `testing/TestEnvironment.kt`: an `AppContainer` on **in-memory databases** with `Dispatchers.Unconfined`, a throwaway
  prefs file, `InMemoryVault`, `RecordingClipboard`, `RecordingReceiptSharer`, `FakeNfcTagReveal`, `RecordingNavigator`,
  `ShellState`, and `Content { }` which wraps a screen in `NormPixTheme` + `ProvideAppEnvironment`. A fresh environment
  already has the default **Cash** account. Its last parameter `autoBackup` (a factory `(preferences, () -> container) ->
  AutoBackupService`) gives the container an automatic backup service; `backup/FakeBackupFolders.kt` (test) is an in-memory folder
  with failures to order, and a plain `KeyGenerator` AES key in a `VaultKeyProvider` stands in for the Keystore. `preload = false`
  leaves the ledger `Loading`, as in a process where the main screen never ran. `testing/OverlayHarness.kt` runs the quick add
  overlay's `QuickAddHost` on an environment (`share(...)`, `add(type)`, `finished`; a Compose rule takes one `setContent`, so it
  rebuilds the host inside it when asked again after the overlay ended) and has `RecordingAuthenticator`, a prompt that answers as told.
- `robolectric.properties` sets `conscryptMode=OFF` (Conscrypt can't verify the JDK's JCE certificate on newer JDKs and
  breaks Cipher use after a Robolectric test).
- `ReadmeScreenshots.kt` renders the README pictures from the real screens with sample data (skipped unless
  `-Pscreenshots=` is passed; CI's `screenshots.yml` runs it).
- Test-writing traps and the local run loop are in `build-test-release.md`.
