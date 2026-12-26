---
name: normpix
description: "Everything about the NormPix project - a private, offline-first Android personal-finance and card-wallet app (Kotlin, Jetpack Compose, Material 3 Expressive) in native/ - so an agent does not have to re-read the code: architecture and code map, feature rules, design system, build/test/CI/release/git workflow, the owner's working style, and when to delegate research to Haiku 5.5 xhigh plus Gemini 3.8 Flash High. Use this skill FIRST for any NormPix task: adding or changing a feature, UI or design work, bugs, failing builds or tests, receipt sharing, wallet/cards/NFC, backups, updates, settings, tablet layouts, widgets, PRs and releases, 'continue where we left', 'what is left in TODO', or any question about how the app works."
---

# NormPix project skill

Stamp: verified against commit `ebea69d8` plus uncommitted v1.7.0 work (cashback/attach-receipt, performance pass, bulk-purchase EMIs, 2-segment Wallet & encrypted vault, Wave 2 polish; `versionName` 1.7.0 in the tree) on 2026-12-26. If `git log` shows newer commits on source paths, or
`bash .claude/skills/normpix/scripts/verify.sh` reports drift, trust the code and fix the skill (`references/maintenance.md`).

## 1. The 60-second picture

NormPix is a **native Android app** (Kotlin 2.4, Jetpack Compose, Material 3 Expressive; minSdk 26, targetSdk 35) for personal
money and cards: record spending by hand or by **sharing a payment app's receipt** into it (read on-device by ML Kit), keep
budgets, repeating payments and reminders, see where the money went, and hold cards in an **encrypted vault** unlocked by
biometrics or the user's own NFC tag. It is **offline-first and private**: no account, no server, no analytics; the one
connection is to GitHub to check for its own updates. The owner is one person; releases come out of `main` through CI and the
app tells them a release is out: **Download update** opens it in a browser tab (the app downloads and installs nothing itself and has no
"install apps" permission, which Play Protect blocked it for), and Android's installer updates it.

- Code lives in `native/` (single Gradle module `:app`, package `com.example.normpix`, ~270 main and ~240 test Kotlin files,
  ~2,200 tests). No DI framework, no Room: plain `AppContainer`, raw SQLite, SharedPreferences. All UI text is hard-coded
  English in Kotlin (no string resources). Currency: INR only (amounts are integer paise).
- The rest of the repo: `.github/workflows/` (CI), `docs/` (README pictures),
  `native/TASKS.md` (dated work log + Backlog), `README.md` (user-facing description, install, release process).
- Version: `versionName` in `native/app/build.gradle.kts` (1.7.0 on 2026-12-26). A push to `main` publishes a release.

## 2. Read order: open the file for your task, not the code

| Your task | Open |
|---|---|
| Structure, stores, DI, navigation, "how do I add a setting / route / service", tests infrastructure | `references/architecture.md` |
| What a feature does, its rules and why (money, receipts, wallet, reminders, backups, updates, widgets, About, Settings) | `references/features.md` |
| Any visual change: sheets, messages, blur, motion, accessibility, tablets, themes | `references/design-system.md` |
| Run/fix tests, lint, CI, releases, signing, branches, PRs, device QA, Windows quirks | `references/build-test-release.md` |
| How the owner asks, what their phrases mean, how to reply, handoffs, the TASKS log, model tiers | `references/owner-working-style.md` |
| You need a fact about an API, library or design spec that you don't have | `references/research-protocol.md`, then `references/verified-facts.md` |
| Updating this skill | `references/maintenance.md` |

Then read code **only** to change it or to confirm a detail the skill doesn't state; open the specific file named in the
reference rather than exploring. For the history or reasoning behind a feature, `Grep` `native/TASKS.md` for its name (it is a
680-line phase log; don't read it whole).

## 3. Hard rules (each one cost the owner something when broken)

1. **Privacy.** Only GitHub is ever contacted (`network_security_config.xml` refuses every other host; ML Kit telemetry is stripped
   at build time). No SMS, notification-listener, **Usage access** (which app is open) or analytics. **Never log or store** card numbers, CVVs, clipboard contents,
   account numbers, UPI ids or references. Release builds set `FLAG_SECURE`.
2. **The owner's data is sacred.** Database migrations are additive (`ALTER TABLE`/new tables behind `if (oldVersion < N)`), never
   drop or recreate. Backup/cards/update formats are versioned and additive; old files must still restore; validate before writing.
   Never rename a persisted preference key or an `AppearanceSection` name (they are keys/routes). Sample data is in-memory only.
3. **Money.** Integer minor units; INR is the only selectable currency; every figure is "as of today" (future-dated entries are
   *upcoming*); a credit-card bill payment is a transfer, not spending; amounts can be hidden.
4. **UI.** The phone design is the reference: tablet/wide work branches on window size and never restyles the phone. Decisions,
   forms and pickers are **bottom sheets**; never snackbar from inside a sheet (say it in the sheet; slow work goes in
   `overlays.loading`); reuse existing components (`EditorSheet`, tonal fields, `ConnectedChoiceRow`) before inventing. 48 dp
   targets, TalkBack descriptions, never colour alone, holds at 1.6x text, honours reduced motion. Work in Light, Dark, Pure and
   wallpaper colours.
5. **Options, not replacements.** When the owner says "keep the old design", add a Settings choice. A new default must not change
   what an existing user already picked.
6. **Things only the owner can supply.** Per-bank card designs (blocked on their designs), real receipts (build fixtures from real
   recognizer output with personal details swapped; never commit real names/numbers), the release keystore (never regenerate,
   replace or commit it).
7. **Devices.** Test with the `qa` build only; never install over, open or touch the owner's real NormPix or its data; clean up
   dumps and copies afterwards.
8. **Tooling on this Windows PC.** Sources are mostly CRLF: use the Edit tool for multi-line edits, grep after scripted edits.
   "BUILD FAILED" with no failing test means the tests didn't run (rerun with `--no-build-cache`); run `lintDebug` alone; check
   that no other agent is running Gradle in the tree; `kotlin.incremental` is off on purpose.
9. **Git.** Commit, push, open or merge PRs **only when asked** (and "raise PR and merge it if everything is good" means verify
   first, merge only on green). Check `git branch --show-current` and `git status` first; the owner uses the same checkout and
   may switch branches. Features go to `features`, bugs to `bugs`, nothing to `main` without the owner's go. A push to `main` ships.
10. **Prove it.** Run the affected tests and read the result files; render UI changes and look at the image; say plainly what you did
    not verify (especially on a phone). Never report a skipped or flaky run as a pass.
11. **Registries to keep in step.** New `AppContainer` service -> also `DummyData`. New `AppNavigator` method -> also
    `RecordingNavigator`. New setting -> key + setter + row + `SettingsCatalog` entry + test. User-visible feature -> its About guide
    topic. New top-level package -> the map below. Significant work -> a dated entry in `native/TASKS.md`.
12. **Don't re-derive, don't guess.** If this skill answers it, use it. If you lack a fact about an API/library/spec, follow
    `references/research-protocol.md` (below). If a statement here turns out wrong, fix it.

## 4. Code map (`native/app/src/main/kotlin/com/example/normpix/`)

| Package | What lives there |
|---|---|
| (root) | `MainActivity` (intents, lock lifecycle, FLAG_SECURE), `NormPixApplication` + `AppContainer` (all services), `DummyData` (sample-data container) |
| `finance/` | The money core, in four layers - |
| `finance/data/` | `FinanceDatabase` (SQLite v19, gated one-time brand-icon migration), `FinanceRepository` (all queries/commands, `TransactionQuery`, `checkAndRepair`), `LoanQueries` (bulk-purchase EMI, foreclosure, Cash-Basis SQL helpers), `BrandKeys`, backup codec/archive (v9), `TransactionPictures`, `CategorySuggestions`, `PlanningData` (what the forecast, the suggestions and the Bills calendar read from the ledger) |
| `finance/domain/` | Pure rules: `Debts` (money lent and borrowed with people: `DebtKind`, `DebtEntry`, balances, settle up, the category it is filed under), `AmountExpression` (the amount field's calculator: a sum kept, worked out, handed to the form; `applyAmountKey` = each keypad key), `FrequentEntries` (the "Frequent" picks of a new expense or income), `Entities`, `Ledger` (balances, `effectiveCardBalance`, `SpendingMode`, budgets), `DateLabels` (pure date/time/type labels), `Period` (months, "as of today"), `Insights`, `LedgerCheck`, `BillingCycle`, `CardBills`, `CardStatement` (what is due on a card: the unpaid part of its last statement), `Recurrence` (+ `occurrencesUntil`: a rule's dates up to a day), `RepeatEnd`, `RepeatingCosts` (what repeating expenses cost a month / a year), `RepeatSuggestions` (payees that look like a repeating payment), `ScheduledCashflow`, `Forecast` (the money that can be spent, day by day; its end dates and payday), `BillsCalendar` (what is due on each day of one month: card bills, repeating payments, reminders, entries dated ahead; the month's summary), `Loans` (a loan's terms, EMI, schedule, 18% GST, No-Cost EMI quote, what is left, the entries of an EMI; EMIs recorded each month: `emiSplit`, `emiRule`, `emiCovered`, `firstAutoEmiIndex`), `Money`/`CurrencySpec`, `CategoryTree`, `Tags` (a tag's name rules, the review rows), `FinancialYear` (April-March or January-December), `Splits` (a split payment: the rule for a group that holds together, `splitFault`, `brokenSplitGroups`, `SplitPart`; the rest of the feature is in features.md "Split payments"), `Goals` (a savings goal, what it has saved - a linked account's balance or its own amount -, left, progress, the month needed, the summary) |
| `finance/share/` | Receipts shared in (pure of `finance/ui` via `ImportContext`): `ShareTransactionActivity` (hands a share on to the overlay), `SharedIntent` (`sharedTextOf`, `sharedPictureOf`), `SharedPictureReader` (ML Kit), one reader per payment app + `ReceiptVocabulary`, `SharedTransactionParser` fallback, `AccountMatching`, `SelfTransfers`, `ExistingEntryMatch`, `ReceiptFunding`, `SharedTransactionImport` |
| `finance/statement/` | Importing a bank statement (pure, no I/O): `StatementCsv` (bytes to text to cells), `StatementLayout` (the table, the column guesses, `StatementMapping`), `StatementDates`, `StatementAmounts`, `StatementReader` (rows from the mapping), `StatementNarration` (payee, reference, note), `StatementImport` (categories, the entries already in the ledger, the transactions to save); the flow and sheets are `settings/ui/StatementImportUi.kt`; rules in features section 6 |
| `finance/ui/` | `FinanceController`/`FinanceState`, `FinanceActions`, `TransactionsScreen`, `InsightsScreen`, `DebtsUi` (a person's "Money between you" card, the lent / borrowed / settle-up form, the People page's banner), `HeroAmountField` (every form's big amount: the app's keypad `AmountKeypad` or the phone's keyboard, sums; `AmountInput` draws it), `FrequentEntriesUi`, `TransactionEditor`, `RecurringEditor`, forms/pickers/selectors, categories/people pages, month/day/date-range controls, charts, the category card (`CategoryStack`; `CategoryCardDesigns` = it in the four Card designs), `RepeatingCostsUi` (Recurring's banner, suggestion cards and the Repeating costs page), `ForecastPage`, `BillsCalendarPage` (a month grid with day markers; `MonthCalendar` is in `DateTimeSheets`), `LoanForm` (the account form's Loan details), `LoanPage` (a loan's page panel and `RecordEmiSheet`), `TagsUi` (the editor's Tags field, the tag picker and manager), `YearByTagPage`, `SplitEditor` (the form's Split field, the split editor sheet and the Unsplit sheet), `GoalsUi` (Plans > Goals: the banner, the rows, a goal's sheet, the form, Add money / Take out) |
| `wallet/` | Cards and accounts as cards: `CardVault` (AES-GCM via `SealedFile`), `CardsController`, `CardsPolicy`, `AppLock`, bank directory/designs/logos, `FlippableCard`, `CardStack`/`CardCarousel`/`AccountCarousel`, `CardScan`, `CardsTransfer` (v3), `ExpiryReminders`, `WalletOverview` |
| `wallet/nfc/` | `NfcTagReader` (add by tap), `NfcCardExchange` + HCE `NfcCardOutletService`, the encrypted phone-to-phone exchange (`NfcPairing` the cryptography, `NfcShareResponder` the sharing phone, `NfcShareInitiator` the reader), tag registration, tap guide/sheets |
| `wallet/clipboard/` | `SecureClipboard` (per-copy token, timed clear), `CopyFieldsSheet` & `CardCopySheet` |
| `wallet/expiry/` | Card expiry tracker, alarms, notices |
| `wallet/motion/` | `CardTilt` (every card on screen leans) |
| `wallet/passes/` | Loyalty, membership and gift cards: `StoredPass` (model, JSON, `mergePasses`), `PassVault` (`pass_vault.bin`, AES-GCM, Keystore), `PassesController`, `PassCodes` (ZXing drawing, `likelyFormatOf`), `PassScan` (`MlKitPassCodeReader`, ML Kit barcode-scanning), `ExternalImporters` (CSV/JSON, Catima CSV/ZIP, Apple `.pkpass`/`.pkpasses`, offline-only with zip-bomb/path-traversal guards), `PassShortcuts` (pinned home-screen shortcuts opening through `AppLock`), `PassesUi` (section, tiles, `PassSheet` at full brightness, `PassFormSheet`, `PassImportReviewSheet`), `PassFlows` |
| `wallet/vault/` | Encrypted identity cards and scanned documents (Wallet > `Passes & IDs`): `StoredIdentity` (Indian & universal presets, PAN regex, Aadhaar Verhoeff + bounded 64 KiB Secure QR, `mergeIdentities`), `IdentityVault` (`vault_docs.bin` via `SealedFile` v1 `"vault_docs"` + `FileVaultMediaStore` sealing front/back photos and rasterized PDF pages in `noBackupFilesDir/vault_media/`), `IdentitiesController`, `IdentitiesUi`, `IdentityFlows` |
| `reminders/` | Model, `RemindersDatabase` (v2), alarms, notifications, alert screen, links; delivery (`ReminderDelivery`, `ReminderOverlay` floating card, `ReminderOverlayPolicy`, `ReminderAccess`, `ReminderAlertActivity`); `RecurringReminders` (a repeating payment and its reminder kept in step); `ClockAlarms` (a reminder as the Clock app's alarm, on request) |
| `screens/` | The tabs' screens: `HomeScreen`, `HomeBanners`, `HomeBills` (the credit-card bills as two-panel banners, on Home and the Wallet), `HeroCollapse` (Home's number shrinking into the header on scroll), `PlansAndTransactionsScreen`, `WalletScreen` |
| `navigation/` | `NormPixRoot` (`Routes`, `ShellState`, locals), `AppShell`, `AppNavigator`, `BackGesture` (the back gesture: `BackLook`, `AndroidBack` = the default "Android" style) + `StepBack` (a step back inside a screen as a gesture), `FloatingNavBar` (+ `DockGlide`: the pill that flies between tabs), `ActionMenu` (the "+" bento panel), `PageTransitions`, `LinuxWindowMotion`, `AppSearch`, `AppearanceSection`, splash (`CookieSplash`, `LaunchSplash`, `LaunchScreen`: what Android's own launch screen - which plays the cookie's intro - is doing) |
| `settings/` | `AppPreferences` (`AppPrefsState`) + `PreferenceChoices` (all choice enums), app icons, notifications, custom font (`CustomFont`, `FontFile`: zip and variable fonts), profile photos (GIFs, avatar presets) |
| `onboarding/` | `OnboardingTour`: the welcome tour of a new install (four steps in a pager); `TourArt`: each step's 3D-sticker picture and its motion |
| `settings/ui/` | Settings pages, `SettingsCatalog` (search), `SettingsTwoPane`, Appearance sections, backup UI, ledger-check UI, the bank statement import's flow and sheets (`StatementImportUi`) |
| `ui/` | The design system, nothing app-specific - |
| `ui/components/` | Design-system components: `Overlays` (sheets/confirm/loading/snackbars), `Sheets`, `OptionSheet` (unified option chooser for all single/multi-choice fields), `ArtworkTheme` (`ProvideArtworkSeed`: a form says its artwork's colour, the host dresses the sheet in it), `FloatingActionBar` + `fadingBottomEdge` (the Save pill under an editor or filter sheet's form, which fades out above it), `Pages`, `Lists`, `DeckCarousel`, `SwipeReveal`, `SwipeActionRow`, `Progress`, `SplitButton`, `SplitStatBanner` (the two-panel summary banner), `AppIcon` (the `Icon` every file imports: Material's, or Lucide's drawing of it) + `LucideIcons` (the Lucide set from `res/raw/lucide_*.txt`), `BottomControls`, glass/blur (`FrostedBackdrop`, `FooterBlur`) |
| `ui/theme/` | `Theme` (palettes), `Tokens`, `Typography`, `StatusColors`, `AppIcons`, `ArtworkColors` (seed from pixels, the scheme from a seed; pure) |
| `updates/` | `AppUpdater` (checks GitHub; **downloads and installs nothing**), `ReleaseMetadata`, `UpdateDownload` (`DownloadLink` = the one link that may open, `BrowserDownloadOpener` = Download update opens it in a Chrome Custom Tab), `UpdateBackground` (the daily check job, the "update available" notification), `Changelog`, `ApkFiles` (`isNormPixApkName`, `ApkFileStore`: the leftover-APK cleanup's files, see features section 7) |
| `updates/ui/` | Update sheet/page (Download update, the steps under it, errors said in place), changelog page, Home update banner |
| `banks/` | `BankCatalog` (built-in + custom banks, shared by accounts and cards; the directory with categories is `wallet/BankDirectory`) |
| `banks/ui/` | `BankSelector`, `BankBadge` (Settings > Banks & Categories is `settings/ui/BanksAndCategoriesPage`: `AppPrimaryTabs` over `BanksContent` / `CategoriesContent`) |
| `availability/` | `ScheduledFeature` + weekly schedule rules (NFC exchange), settings widgets |
| `backup/` | App backup zip: archive, manifest, reader, restorer, settings codec; `LockedFile` (any backup locked with a password); `BackupFreshness` (when Home says "back up your data"); automatic locked backups: `AutoBackup` (`AutoBackupService`, `AutoBackupNames`, `AutoBackupProblem`, `ContainerBackupData`), `AutoBackupFolder` (the picked SAF folder), `AutoBackupJob` (schedule + `AutoBackupJobService`), `SealedSecret` (its password, Keystore-sealed); UI in `settings/ui/AutoBackupUi.kt` |
| `diagnostics/` | The crash log: `CrashReport` (the text, with messages scrubbed), `CrashLog` (the files) and `CrashReporting` (the handler, the system's exit records); its screens are in `about/ui/CrashLogUi.kt` |
| `storage/` | How encrypted files and databases are opened: `SealedFile` (versioned `NPX1` + AAD / legacy v0 atomic Keystore-backed AES-GCM), `PasswordKdf` (PBKDF2-HMAC-SHA256 310k), `DatabaseEngine` (`Plain` = framework SQLite for tests/sample data/fallback), `EncryptedDatabases` (SQLCipher + the one-time move from a plain file), `SqlCipherEngine` (the only SQLCipher calls), `DatabaseKey` (Keystore-sealed key), `DatabaseDigest`, `Sql.kt` (`rawQuery`/`insertOrThrow`/... on `SupportSQLiteDatabase`) |
| `quickadd/` | The overlay (2026-11-16): `QuickAddActivity` (a see-through `FragmentActivity` that opens the new-transaction sheet over the app the user is in - for a share, the icon's shortcuts, the Quick Settings tile and the Add widget), `QuickAddHost` (theme, lock gate, environment, the flow), `QuickAddRequests` (what it was asked, queued), `QuickAddNavigator` |
| `widgets/` | Watch-dial and cookie clocks (`ClockWidgets`, `ClockOptions` + Widget settings activity, `SimpleClock`), Recent, Add widgets, `HomeWidget` (the Settings > Widgets list, previews, pinning), `WidgetIntents`/`WidgetRequest`, `QuickAdd` (the app icon's Add expense / income / Transfer shortcuts and the Add-expense Quick Settings tile) |
| `about/` | About page, its Feature guide pill and page (`GuideIndexPage`) and the topics (`GuideTopic`, `GuideArt`: real screenshots `GuideShots`, drawings as fallback) |
| `notifications/` | The notification centre (`Notifications`: the banners Home's Needs attention is made of, as one list; `NotificationSources`: pure banner builders decoupled from `screens/`; `NotificationsPage`; the bell `NotificationBell`), provided above the NavHost (`ProvideNotifications` / `LocalNotifications`) |

Outside it: tests mirror these packages in `native/app/src/test/kotlin/...` (`testing/TestEnvironment.kt` is the harness);
`native/app/src/qa/` is the qa build's manifest label; `native/design/` generates icons and widget art (`clock-widget/` Python, `cookie-clock/` Java: `java CookieFace.java`), the Lucide icon data (`lucide/LucideBuild.java`: `lucide_map.txt` + the release's SVGs -> `lucide_icons.txt`) and the launch screen's animated cookie (`launch-splash/LaunchSplashAvd.py`, stdlib Python: `avd_splash.xml` + `splash_icon.xml`, re-run it when `CookieMotion` changes); `.github/workflows/`
(`android.yml` verify/build/release, `screenshots.yml`).

## 5. Working with the owner (full detail: `references/owner-working-style.md`)

- Messages are short, informal and context-assuming ("continue where we left", "this is not looking good", "also ..."). Rebuild
  context yourself, never ask them to restate, split multi-part messages into a checklist and report each item, and ask only for
  decisions that are truly theirs.
- Screenshots are the spec; reference apps are inspiration to be rebuilt in this design system; "follow the design pattern" means
  reuse what exists; "keep the previous design" means add an option.
- They expect end-to-end results (reproduce, fix, test, verify, and ship when they say so) and an honest account of what was and
  wasn't verified. Lead with the result in plain words.
- Models for work: Haiku 5.5 for low, Sonnet 5.5 for medium to high, Opus 5.5 for complex (not Haiku for medium/hard).

## 6. When you need facts you don't have (full detail: `references/research-protocol.md`)

| Situation | Route |
|---|---|
| Unfamiliar API, library or design specification | Research with **Haiku 5.5 at xhigh** and **Gemini 3.8 Flash (High)** in parallel; tell both not to hallucinate; fact-check; then continue with the change |
| Complex or version-sensitive technical decision | Use **xhigh** effort when its additional reasoning is justified |
| Already in this skill or the repo | Don't research; read it or `grep` |

In T3 Code: two `delegate_task` calls in one message (`claudeAgent` / `claude-haiku-5-5` with `options.effort = "xhigh"`;
`antigravity` / `gemini-3.8-flash-high`), `role: "research"`, `mode: "wait"`, read-only brief with the anti-hallucination rules in
the reference. Fact-check disagreements and uncited claims against the repo, the pinned library sources (Gradle cache sources
jar), official docs, or a compile before relying on them; record verified facts in `references/verified-facts.md`.

## 7. Keeping this skill true (full detail: `references/maintenance.md`)

This skill is part of the code. When a change alters something it states, update the matching reference **in the same commit**
(`references/maintenance.md` has the code-area -> section table), run `bash .claude/skills/normpix/scripts/verify.sh`, and bump
`verified_commit` / `verified_date`. If a change needed no skill edit, bump the stamp anyway. A `Stop` hook
(`.claude/hooks/skill-sync.sh`) reminds you once per turn when source files are newer than the skill. Record the owner's
corrections in `references/owner-working-style.md`.
