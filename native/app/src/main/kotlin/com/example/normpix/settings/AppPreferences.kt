package com.example.normpix.settings

import androidx.core.content.edit
import android.content.SharedPreferences
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.remember
import com.example.normpix.availability.AvailabilityRule
import com.example.normpix.availability.ScheduledFeature
import com.example.normpix.availability.WeeklySchedule
import com.example.normpix.backup.AutoBackupProblem
import com.example.normpix.backup.BackupFreshness
import java.time.DayOfWeek
import java.time.LocalTime
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update

/** Everything the user can tune about how the app looks and how the wallet is protected. */
data class AppPrefsState(
    val mode: ThemeMode = ThemeMode.System,
    val colorSource: ColorSource = ColorSource.System,
    val accent: AccentColor = AccentColor.Volt,
    val wallpaperPalette: WallpaperPalette = WallpaperPalette.TonalSpot,
    val pageAnimation: PageAnimationType = PageAnimationType.LinuxWindow,
    /** How sheets and decisions open and close. Never picked, it is what the page style made it before (see [SheetAnimationType.defaultFor]). */
    val sheetAnimation: SheetAnimationType = SheetAnimationType.defaultFor(PageAnimationType.LinuxWindow),
    /** What a cold start shows after Android's launch screen. */
    val launchAnimation: LaunchAnimation = LaunchAnimation.Cookie,
    /** How the dock moves its pill from one tab to the next. */
    val dockSelection: DockSelectionStyle = DockSelectionStyle.Glide,
    /** What the back gesture shows as it is dragged, and how long its close takes (Settings > Appearance > Transitions > Back gesture). */
    val backGestureStyle: BackGestureStyle = BackGestureStyle.System,
    val backGestureSpeed: BackGestureSpeed = BackGestureSpeed.Standard,
    val walletCardActionStyle: WalletCardActionStyle = WalletCardActionStyle.Bar,
    val bankIconStyle: BankIconStyle = BankIconStyle.Full,
    val accountsLayout: AccountsLayout = AccountsLayout.Stack,
    val cardsLayout: CardsLayout = CardsLayout.Cards,
    val cardDesign: CardDesign = CardDesign.Classic,
    val nfcTagRevealEnabled: Boolean = false,
    /** Revealing a card asks for one of the tags the user registered, not just any tag or phone. */
    val nfcRevealRegisteredOnly: Boolean = false,
    val walletLockEnabled: Boolean = false,
    val appLockScope: AppLockScope = AppLockScope.WalletOnly,
    val appLockTimeout: AppLockTimeout = AppLockTimeout.Immediate,
    val dummyDataEnabled: Boolean = false,
    /** Swipe a transaction row to reveal its actions. Every action stays reachable from the row's details either way. */
    val swipeActionsEnabled: Boolean = true,
    val transactionSwipeActions: TransactionSwipeActions = TransactionSwipeActions.EditAndDelete,
    /** What comes up to type an amount: the app's own keypad (asked for as the way in, 2026-11-18) or the phone's keyboard. */
    val amountKeypad: AmountKeypad = AmountKeypad.App,
    /**
     * A swipe to delete asks first, as Delete does everywhere else (owner, 2026-11-11: "when I swipe delete it's not asking for
     * confirmation"). Off is the way it was: gone at once, with Undo for a few seconds.
     */
    val swipeDeleteAsks: Boolean = true,
    /**
     * Settings > Finance > Year starts in: the month a year of the review by tag starts in (April, India's financial year, until the
     * user picks January). About the user's money, not this phone, so a backup carries it.
     */
    val yearStart: YearStart = YearStart.April,
    val clipboardTimeout: ClipboardTimeout = ClipboardTimeout.Sec10,
    /** Cards tilt a few degrees with the phone's motion. Off, or with animations removed system-wide, they stay flat. */
    val cardTiltEnabled: Boolean = true,
    /**
     * Home's month card wears the month's weather (`HeroWeather`): sun while on track, heat as the budget runs low, rain once it is
     * over, snow before anything is spent. Off: the still card it always was.
     */
    val heroWeather: Boolean = true,
    /**
     * Settings > Wallet & Cards > Save CVV. Off, no card keeps a CVV: the field is gone from the card form, and a card from a
     * scan, an NFC tap or a cards file is kept without one. Turning it off deletes the CVVs already saved, after asking.
     */
    val cardCvvEnabled: Boolean = true,
    /**
     * Whether the card form tells the phone's autofill service (Autofill with Google, a password manager) which of its fields are
     * the card's, so the keyboard can offer a saved card or "Scan card" (owner, 2026-11-14: "like how Swiggy does"). Off by default:
     * what is picked or scanned then goes through that service, which is not this app. NormPix never asks it to save a card.
     */
    val cardKeyboardFill: Boolean = false,
    /**
     * Settings > Wallet & Cards > Card limit warning: how much of a credit card's limit may be used before it is a notification
     * (30% until the user picks another, or Off). Not about this phone, so a backup carries it.
     */
    val cardLimitWarning: CardLimitWarning = CardLimitWarning.At30,
    /**
     * Settings > Wallet & Cards > Store cards. Off, NormPix keeps no cards at all: the vault is emptied (after asking), the Wallet
     * shows accounts only, and everything about cards leaves the settings and the search. Turning it back on starts empty.
     */
    val walletCardsEnabled: Boolean = true,
    /** Blurs the background behind bottom sheets on supported devices. */
    val sheetBlurEnabled: Boolean = true,
    /**
     * Add and edit screens take their colours from the picture or card they show (Komikku's cover-based colours: one seed from the
     * artwork, a generated scheme for that sheet only). Off, every sheet wears the app's own colours, exactly as before.
     */
    val artworkColors: Boolean = true,
    /** Blurs and fades the page under the floating dock and back row (the footer), where background blur is available. */
    val footerBlurEnabled: Boolean = true,
    /**
     * How the dock's "+" menu is arranged - which tile where, at which size - as `id:s,id:w,...` (see `ActionMenuLayout`); empty
     * is the design's own arrangement. Set by the menu's Edit mode and reset in Settings > Appearance > Navigation & controls.
     */
    val actionMenuLayout: String = "",
    /**
     * The wide navigation rail of a Large window (a tablet in landscape) folded down by hand to the narrow one, with its button at
     * the top; false, the rail is as wide as the window allows. Only a window that has the wide rail one to fold.
     */
    val railCollapsed: Boolean = false,
    /** Back button style and placement on sub-pages. */
    val backButtonStyle: BackButtonStyle = BackButtonStyle.TopFloatingCircle,
    /**
     * Settings > Appearance > Navigation & controls. On a phone the controls a page has at its top - the way back, its actions, its
     * search and filters - sit at the bottom instead, within a thumb's reach, beside the dock. The pages follow the bottom dock
     * style while it is on, whichever [backButtonStyle] is picked; a wider window keeps its rail and its layout.
     */
    val bottomControls: Boolean = false,
    /**
     * Settings > Appearance > Navigation & controls. Show text labels next to the active destination in the bottom navigation bar.
     * When off, destinations are represented by icons only.
     */
    val showFooterLabels: Boolean = true,
    /** How progress bars and loaders look, wherever the app shows progress. */
    val progressStyle: ProgressStyle = ProgressStyle.Wavy,
    /** Which drawings the interface icons are, wherever the app shows one (see [IconStyle]). */
    val iconStyle: IconStyle = IconStyle.Material,
    /** Settings > Appearance > Layouts: Home's biggest categories as a stack or a carousel. */
    val topSpendingLayout: TopSpendingLayout = TopSpendingLayout.Stack,
    /** How Insights lists its categories; the ranked list unless chosen otherwise. */
    val insightsCategoriesLayout: InsightsCategoriesLayout = InsightsCategoriesLayout.List,
    /**
     * Whether the welcome tour has been seen. True unless it was marked as still to come ([AppPreferences.startOnboarding], done
     * once on a new install), so nothing is ever shown to someone who already has NormPix.
     */
    val onboardingDone: Boolean = true,
    /**
     * When the last real backup was saved (epoch millis; 0 for never) - the small file, the full zip or the app backup, not the
     * CSV and not a backup of the sample set. Only the time is kept. About this phone, so a backup file never carries it and
     * resetting settings keeps it.
     */
    val lastBackupAt: Long = 0L,
    /** Settings > Data & backup > Backup reminder: days without a backup before Home says so (0 is off). See `BackupFreshness`. */
    val backupReminderDays: Int = BackupFreshness.DEFAULT_REMINDER_DAYS,
    /** Until when "Later" on the backup banner has put it off (epoch millis; 0 for not at all). About this phone, like [lastBackupAt]. */
    val backupNudgeSnoozedUntil: Long = 0L,
    /**
     * Settings > Data & backup > Automatic backup (see `backup/AutoBackup.kt`): a locked app backup made by itself into a folder the
     * user picked. Everything about it is about this phone - the folder's access, the password sealed here - so none of it is in a
     * backup, and resetting settings keeps it (the password would otherwise be left without its switch).
     */
    val autoBackupEnabled: Boolean = false,
    /** The folder automatic backups go to: the tree URI the user picked, whose access NormPix keeps; empty when there is none. */
    val autoBackupFolder: String = "",
    /** That folder's name, as the picker showed it when it was picked. */
    val autoBackupFolderName: String = "",
    val autoBackupEvery: AutoBackupEvery = AutoBackupEvery.Weekly,
    /** Saved cards go into automatic backups too, locked with their password. Off unless the user turns it on. */
    val autoBackupCards: Boolean = false,
    /** Encrypted ID photos and PDF scans (`app/vault.locked`) go into automatic backups too. Opt-in; off by default. */
    val autoBackupVault: Boolean = false,
    /** When the last automatic backup was written (epoch millis; 0 for none), and its file's name. */
    val autoBackupLastAt: Long = 0L,
    val autoBackupLastFile: String = "",
    /** What went wrong with the last automatic backup (or, for [AutoBackupProblem.CardsLeftOut], what it left out); null when nothing. */
    val autoBackupProblem: AutoBackupProblem? = null,
    /** When [autoBackupProblem] happened (epoch millis). */
    val autoBackupProblemAt: Long = 0L,
    /** The newest crash report the user has seen or dismissed (epoch millis; 0 for none): a newer one is offered on Home. About this phone. */
    val crashLogSeenAt: Long = 0L,
    /** Which notifications (see `notifications/`) have been seen on this phone: their keys, as the Notifications page last showed them. */
    val notificationsSeen: Set<String> = emptySet(),
    /** How far the system's record of how the app's processes ended has been read (epoch millis), so an ANR is reported once. About this phone. */
    val crashExitsCheckedAt: Long = 0L,
    /** How the month a page shows is switched: one tonal track, or the earlier separate buttons. */
    val monthControlStyle: MonthControlStyle = MonthControlStyle.Track,
    /** The window each [ScheduledFeature] may be used in; a feature missing here has its default rule ([ScheduledFeature.defaultRule]). */
    val availability: Map<ScheduledFeature, AvailabilityRule> = emptyMap(),
    /** How the built-in category icons are drawn, wherever a category shows. */
    val categoryIconStyle: CategoryIconStyle = CategoryIconStyle.ThreeD,
    /**
     * Settings' own icons (the groups on the main Settings list, and the leading icons of the rows on the pages under it) follow
     * [categoryIconStyle] when it is 3D: a 3D picture on each group's tinted tile, a larger one in place of a row's own icon. Off
     * keeps them the flat Material icons there, whatever the style.
     */
    val settingsIcons3d: Boolean = true,
    /** The shape behind those icons (and the people's avatars): a circle, as they have always been, unless the user picks another. */
    /** The shape behind icons: none until the user picks one - the icon on its own, drawn larger. */
    val categoryIconShape: CategoryIconShape = CategoryIconShape.None,
    /** What the user likes to be called. Stays on this device; empty until they say. */
    val profileName: String = "",
    /** One emoji for the profile picture, or empty for the name's initials. */
    val profileEmoji: String = "",
    /** The file name of the user's own photo for the profile picture (see [ProfilePhotos]), or empty when they have none. It wins over the emoji and the initial. */
    val profilePhoto: String = "",
    /** Where the account button at the top of each tab leads. Settings, as it always has; Profile is the user's to choose. */
    val accountButtonTarget: AccountButtonTarget = AccountButtonTarget.Settings,
    /**
     * In the background and at launch, as often as [updateCheckEvery] says, ask GitHub whether a newer release is out
     * (Settings > Automatic updates). Off, NormPix only checks when asked.
     */
    val updateChecksEnabled: Boolean = true,
    /** What an earlier version did with an update found in the background. Stored and read, never acted on (see [BackgroundUpdates]). */
    val backgroundUpdates: BackgroundUpdates = BackgroundUpdates.Download,
    /** Whether an earlier version's background downloads may use mobile data. Stored and read, never acted on: nothing is downloaded now. */
    val updateOnMobileData: Boolean = false,
    /** How often the automatic check is made, in the background and at launch: once a day, as it always was, unless the user chooses. */
    val updateCheckEvery: UpdateCheckEvery = UpdateCheckEvery.OnceADay,
    /** Whether the background check runs whenever Android finds fit, or around [updateCheckMinuteOfDay]. */
    val updateCheckWhen: UpdateCheckWhen = UpdateCheckWhen.AnyTime,
    /** The time of day a check at a set time is made around, as minutes since midnight (see [updateCheckTime]). */
    val updateCheckMinuteOfDay: Int = DEFAULT_UPDATE_CHECK_MINUTE,
    /** NormPix also checks, quietly, when it is opened - at most once per [updateCheckEvery]. Off, only the background check looks. */
    val updateCheckOnOpen: Boolean = true,
    /** NormPix may post notifications: reminders that come due and card-expiry reminders. Android's own switch still applies. */
    val notificationsEnabled: Boolean = true,
    /**
     * A reminder that comes due also floats over the app in front, as a card, while the phone is unlocked (Settings >
     * Notifications > Floating reminders). Off until the user turns it on, and it needs Android's "Display over other apps".
     */
    val reminderOverlayEnabled: Boolean = false,
    /** A reminder that comes due on a locked phone (or one with its screen off) may raise a full-screen alert, where Android allows it. */
    val reminderFullScreenEnabled: Boolean = true,
    /** Every amount is shown as dots (the eye button at the top of Home and Wallet) until shown again. */
    val amountsHidden: Boolean = false,
    /** The interface's typeface: GS Flex, in its Zenith style, until the user picks another. */
    val interfaceFont: InterfaceFont = InterfaceFont.GsFlex,
    /** The GS Flex style used while [customFont] is off. */
    val fontPreset: FontPreset = FontPreset.Zenith,
    /** GS Flex is set by hand with the three values below instead of a [fontPreset]. */
    val customFont: Boolean = false,
    /** How much heavier (+) or lighter (-) than designed every text style is, in font-weight units (see [FontAxes]). */
    val fontWeightShift: Int = 0,
    /** GS Flex's width axis: 100 as designed, less is narrower. */
    val fontWidth: Int = 100,
    /** GS Flex's roundness axis: 0 sharp corners, 100 fully rounded. */
    val fontRoundness: Int = 0,
    /** The name of the font file the user picked for [InterfaceFont.Custom], as the file manager showed it; empty when there is none. */
    val customFontName: String = "",
    /** Counts the times the font file was replaced or removed, so what draws with it loads it again. Not saved. */
    val customFontRevision: Int = 0,
) {
    /** The GS Flex values in force: the custom ones while [customFont] is on, else the [fontPreset]'s. */
    val fontShape: FontShape
        get() = if (customFont) {
            FontShape(fontWeightShift, fontWidth, fontRoundness)
        } else {
            FontShape(fontPreset.weightShift, fontPreset.width, fontPreset.roundness)
        }

    fun availabilityOf(feature: ScheduledFeature): AvailabilityRule = availability[feature] ?: feature.defaultRule()

    /** The time of day a check at a set time is made around (see [updateCheckWhen]). */
    val updateCheckTime: LocalTime
        get() = updateCheckMinuteOfDay.coerceIn(0, 24 * 60 - 1).let { LocalTime.of(it / 60, it % 60) }
}

/** How GS Flex is drawn: the weight shift, width and roundness (see [FontPreset]). */
data class FontShape(val weightShift: Int = 0, val width: Int = 100, val roundness: Int = 0)

/**
 * App-wide preferences, persisted in [SharedPreferences]. Reads are
 * synchronous (the file is loaded at process start), writes are applied
 * asynchronously, and [state] always reflects the latest values.
 */
class AppPreferences(private val prefs: SharedPreferences) {
    init {
        // The floating card used to be kept away from "excluded apps", chosen from the apps on the phone; that needed Android's Usage
        // access and was taken out. The list of package names is of no use now, so it is not left on the phone.
        if (prefs.contains(OBSOLETE_OVERLAY_EXCLUDED)) prefs.edit { remove(OBSOLETE_OVERLAY_EXCLUDED) }
    }

    private val _state = MutableStateFlow(read())
    val state: StateFlow<AppPrefsState> = _state.asStateFlow()

    private fun read(): AppPrefsState {
        val defaults = AppPrefsState()
        val pages = prefs.enum(K_PAGE_ANIMATION, defaults.pageAnimation)
        return AppPrefsState(
            mode = prefs.enum(K_MODE, defaults.mode),
            colorSource = prefs.enum(K_COLOR_SOURCE, defaults.colorSource),
            accent = prefs.enum(K_ACCENT, defaults.accent),
            wallpaperPalette = prefs.enum(K_WALLPAPER_PALETTE, defaults.wallpaperPalette),
            pageAnimation = pages,
            // Sheets used to follow the page style: until one is picked they keep doing what they did.
            sheetAnimation = prefs.enum(K_SHEET_ANIMATION, SheetAnimationType.defaultFor(pages)),
            launchAnimation = prefs.enum(K_LAUNCH_ANIMATION, defaults.launchAnimation),
            dockSelection = prefs.enum(K_DOCK_SELECTION, defaults.dockSelection),
            backGestureStyle = prefs.enum(K_BACK_GESTURE_STYLE, defaults.backGestureStyle),
            backGestureSpeed = prefs.enum(K_BACK_GESTURE_SPEED, defaults.backGestureSpeed),
            walletCardActionStyle = prefs.enum(K_WALLET_ACTION_STYLE, defaults.walletCardActionStyle),
            bankIconStyle = prefs.enum(K_BANK_ICON_STYLE, defaults.bankIconStyle),
            accountsLayout = prefs.enum(K_ACCOUNTS_LAYOUT, defaults.accountsLayout),
            cardsLayout = prefs.enum(K_CARDS_LAYOUT, defaults.cardsLayout),
            cardDesign = prefs.enum(K_CARD_DESIGN, defaults.cardDesign),
            nfcTagRevealEnabled = prefs.getBoolean(K_NFC_REVEAL, defaults.nfcTagRevealEnabled),
            nfcRevealRegisteredOnly = prefs.getBoolean(K_NFC_REVEAL_REGISTERED, defaults.nfcRevealRegisteredOnly),
            walletLockEnabled = prefs.getBoolean(K_WALLET_LOCK, defaults.walletLockEnabled),
            appLockScope = prefs.enum(K_LOCK_SCOPE, defaults.appLockScope),
            appLockTimeout = prefs.enum(K_LOCK_TIMEOUT, defaults.appLockTimeout),
            dummyDataEnabled = prefs.getBoolean(K_DUMMY_DATA, defaults.dummyDataEnabled),
            swipeActionsEnabled = prefs.getBoolean(K_SWIPE_ENABLED, defaults.swipeActionsEnabled),
            transactionSwipeActions = prefs.enum(K_TRANSACTION_SWIPE, defaults.transactionSwipeActions),
            amountKeypad = prefs.enum(K_AMOUNT_KEYPAD, defaults.amountKeypad),
            swipeDeleteAsks = prefs.getBoolean(K_SWIPE_DELETE_ASKS, defaults.swipeDeleteAsks),
            yearStart = prefs.enum(K_YEAR_START, defaults.yearStart),
            clipboardTimeout = prefs.enum(K_CLIPBOARD_TIMEOUT, defaults.clipboardTimeout),
            cardTiltEnabled = prefs.getBoolean(K_CARD_TILT, defaults.cardTiltEnabled),
            heroWeather = prefs.getBoolean(K_HERO_WEATHER, defaults.heroWeather),
            cardCvvEnabled = prefs.getBoolean(K_CARD_CVV, defaults.cardCvvEnabled),
            cardKeyboardFill = prefs.getBoolean(K_CARD_KEYBOARD_FILL, defaults.cardKeyboardFill),
            cardLimitWarning = prefs.enum(K_CARD_LIMIT_WARNING, defaults.cardLimitWarning),
            walletCardsEnabled = prefs.getBoolean(K_WALLET_CARDS, defaults.walletCardsEnabled),
            sheetBlurEnabled = prefs.getBoolean(K_SHEET_BLUR, defaults.sheetBlurEnabled),
            artworkColors = prefs.getBoolean(K_ARTWORK_COLORS, defaults.artworkColors),
            footerBlurEnabled = prefs.getBoolean(K_FOOTER_BLUR, defaults.footerBlurEnabled),
            actionMenuLayout = prefs.getString(K_ACTION_MENU_LAYOUT, null) ?: defaults.actionMenuLayout,
            railCollapsed = prefs.getBoolean(K_RAIL_COLLAPSED, defaults.railCollapsed),
            backButtonStyle = prefs.enum(K_BACK_STYLE, defaults.backButtonStyle),
            bottomControls = prefs.getBoolean(K_BOTTOM_CONTROLS, defaults.bottomControls),
            showFooterLabels = prefs.getBoolean(K_FOOTER_LABELS, defaults.showFooterLabels),
            progressStyle = prefs.enum(K_PROGRESS_STYLE, defaults.progressStyle),
            iconStyle = prefs.enum(K_ICON_STYLE, defaults.iconStyle),
            topSpendingLayout = prefs.enum(K_TOP_SPENDING_LAYOUT, defaults.topSpendingLayout),
            insightsCategoriesLayout = prefs.enum(K_INSIGHTS_CATEGORIES_LAYOUT, defaults.insightsCategoriesLayout),
            onboardingDone = prefs.getBoolean(K_ONBOARDING_DONE, defaults.onboardingDone),
            lastBackupAt = prefs.getLong(K_LAST_BACKUP_AT, defaults.lastBackupAt).coerceAtLeast(0L),
            backupReminderDays = BackupFreshness.normalise(prefs.getInt(K_BACKUP_REMINDER_DAYS, defaults.backupReminderDays)),
            backupNudgeSnoozedUntil = prefs.getLong(K_BACKUP_NUDGE_SNOOZED_UNTIL, defaults.backupNudgeSnoozedUntil).coerceAtLeast(0L),
            autoBackupEnabled = prefs.getBoolean(K_AUTO_BACKUP, defaults.autoBackupEnabled),
            autoBackupFolder = prefs.getString(K_AUTO_BACKUP_FOLDER, null) ?: defaults.autoBackupFolder,
            autoBackupFolderName = prefs.getString(K_AUTO_BACKUP_FOLDER_NAME, null) ?: defaults.autoBackupFolderName,
            autoBackupEvery = prefs.enum(K_AUTO_BACKUP_EVERY, defaults.autoBackupEvery),
            autoBackupCards = prefs.getBoolean(K_AUTO_BACKUP_CARDS, defaults.autoBackupCards),
            autoBackupVault = prefs.getBoolean(K_AUTO_BACKUP_VAULT, defaults.autoBackupVault),
            autoBackupLastAt = prefs.getLong(K_AUTO_BACKUP_LAST_AT, defaults.autoBackupLastAt).coerceAtLeast(0L),
            autoBackupLastFile = prefs.getString(K_AUTO_BACKUP_LAST_FILE, null) ?: defaults.autoBackupLastFile,
            autoBackupProblem = prefs.getString(K_AUTO_BACKUP_PROBLEM, null)?.let { name -> AutoBackupProblem.entries.firstOrNull { it.name == name } },
            autoBackupProblemAt = prefs.getLong(K_AUTO_BACKUP_PROBLEM_AT, defaults.autoBackupProblemAt).coerceAtLeast(0L),
            crashLogSeenAt = prefs.getLong(K_CRASH_LOG_SEEN_AT, defaults.crashLogSeenAt).coerceAtLeast(0L),
            // One string, a key to a line: a set of strings is a value type the backup codec does not carry (and this is never backed up).
            notificationsSeen = prefs.getString(K_NOTIFICATIONS_SEEN, null).orEmpty().split('\n').filter { it.isNotEmpty() }.toSet(),
            crashExitsCheckedAt = prefs.getLong(K_CRASH_EXITS_CHECKED_AT, defaults.crashExitsCheckedAt).coerceAtLeast(0L),
            monthControlStyle = prefs.enum(K_MONTH_CONTROL, defaults.monthControlStyle),
            categoryIconStyle = prefs.enum(K_CATEGORY_ICON_STYLE, defaults.categoryIconStyle),
            settingsIcons3d = prefs.getBoolean(K_SETTINGS_ICONS_3D, defaults.settingsIcons3d),
            categoryIconShape = prefs.enum(K_CATEGORY_ICON_SHAPE, defaults.categoryIconShape),
            profileName = prefs.getString(K_PROFILE_NAME, defaults.profileName).orEmpty(),
            profileEmoji = prefs.getString(K_PROFILE_EMOJI, defaults.profileEmoji).orEmpty(),
            profilePhoto = prefs.getString(K_PROFILE_PHOTO, defaults.profilePhoto).orEmpty().takeIf(::isProfilePhotoName).orEmpty(),
            accountButtonTarget = prefs.enum(K_ACCOUNT_BUTTON, defaults.accountButtonTarget),
            updateChecksEnabled = prefs.getBoolean(K_UPDATE_CHECKS, defaults.updateChecksEnabled),
            backgroundUpdates = prefs.enum(K_BACKGROUND_UPDATES, defaults.backgroundUpdates),
            updateOnMobileData = prefs.getBoolean(K_UPDATE_MOBILE_DATA, defaults.updateOnMobileData),
            updateCheckEvery = prefs.enum(K_UPDATE_CHECK_EVERY, defaults.updateCheckEvery),
            updateCheckWhen = prefs.enum(K_UPDATE_CHECK_WHEN, defaults.updateCheckWhen),
            updateCheckMinuteOfDay = prefs.getInt(K_UPDATE_CHECK_MINUTE, defaults.updateCheckMinuteOfDay).coerceIn(0, 24 * 60 - 1),
            updateCheckOnOpen = prefs.getBoolean(K_UPDATE_CHECK_ON_OPEN, defaults.updateCheckOnOpen),
            notificationsEnabled = prefs.getBoolean(K_NOTIFICATIONS, defaults.notificationsEnabled),
            reminderOverlayEnabled = prefs.getBoolean(K_REMINDER_OVERLAY, defaults.reminderOverlayEnabled),
            reminderFullScreenEnabled = prefs.getBoolean(K_REMINDER_FULL_SCREEN, defaults.reminderFullScreenEnabled),
            amountsHidden = prefs.getBoolean(K_AMOUNTS_HIDDEN, defaults.amountsHidden),
            interfaceFont = prefs.enum(K_FONT, defaults.interfaceFont),
            fontPreset = prefs.enum(K_FONT_PRESET, defaults.fontPreset),
            customFont = prefs.getBoolean(K_FONT_CUSTOM, defaults.customFont),
            fontWeightShift = prefs.getInt(K_FONT_WEIGHT, defaults.fontWeightShift).coerceIn(FontAxes.WEIGHT_SHIFT),
            fontWidth = prefs.getInt(K_FONT_WIDTH, defaults.fontWidth).coerceIn(FontAxes.WIDTH),
            fontRoundness = prefs.getInt(K_FONT_ROUNDNESS, defaults.fontRoundness).coerceIn(FontAxes.ROUNDNESS),
            customFontName = prefs.getString(K_CUSTOM_FONT_NAME, defaults.customFontName).orEmpty(),
            // Only features the user has configured; the rest read as the feature's own default (NFC card exchange: off) through availabilityOf.
            availability = ScheduledFeature.entries.filter { prefs.contains(it.key("mode")) }.associateWith { prefs.readRule(it) },
        )
    }

    private fun SharedPreferences.readRule(feature: ScheduledFeature): AvailabilityRule {
        val defaults = feature.defaultRule()
        val days = getString(feature.key("days"), null)
            ?.split(',')?.mapNotNull { it.toIntOrNull()?.takeIf { d -> d in 1..7 }?.let(DayOfWeek::of) }?.toSet()
        return AvailabilityRule(
            mode = enum(feature.key("mode"), defaults.mode),
            schedule = WeeklySchedule(
                days = days ?: defaults.schedule.days,
                start = getInt(feature.key("start"), defaults.schedule.start.minuteOfDay()).toLocalTime(),
                end = getInt(feature.key("end"), defaults.schedule.end.minuteOfDay()).toLocalTime(),
            ),
        )
    }

    fun setMode(mode: ThemeMode) = change({ copy(mode = mode) }) { putString(K_MODE, mode.name) }

    fun setColorSource(source: ColorSource) = change({ copy(colorSource = source) }) { putString(K_COLOR_SOURCE, source.name) }

    fun setWallpaperPalette(palette: WallpaperPalette) =
        change({ copy(wallpaperPalette = palette) }) { putString(K_WALLPAPER_PALETTE, palette.name) }

    /**
     * Picking an accent implies the user wants curated colors, so this also
     * switches the color source to [ColorSource.Custom].
     */
    fun setAccent(accent: AccentColor) = change({ copy(accent = accent, colorSource = ColorSource.Custom) }) {
        putString(K_ACCENT, accent.name)
        putString(K_COLOR_SOURCE, ColorSource.Custom.name)
    }

    fun setPageAnimation(animation: PageAnimationType) {
        // Sheets used to follow the page style. One whose style was never picked is fixed to what it shows now, so changing
        // the pages leaves the sheets as they are - now, and after a restart, when a missing choice is worked out afresh.
        val sheets = state.value.sheetAnimation
        val pinSheets = !prefs.contains(K_SHEET_ANIMATION)
        change({ copy(pageAnimation = animation) }) {
            putString(K_PAGE_ANIMATION, animation.name)
            if (pinSheets) putString(K_SHEET_ANIMATION, sheets.name)
        }
    }

    fun setSheetAnimation(animation: SheetAnimationType) =
        change({ copy(sheetAnimation = animation) }) { putString(K_SHEET_ANIMATION, animation.name) }

    fun setLaunchAnimation(animation: LaunchAnimation) =
        change({ copy(launchAnimation = animation) }) { putString(K_LAUNCH_ANIMATION, animation.name) }

    fun setDockSelection(style: DockSelectionStyle) =
        change({ copy(dockSelection = style) }) { putString(K_DOCK_SELECTION, style.name) }

    fun setBackGestureStyle(style: BackGestureStyle) =
        change({ copy(backGestureStyle = style) }) { putString(K_BACK_GESTURE_STYLE, style.name) }

    fun setBackGestureSpeed(speed: BackGestureSpeed) =
        change({ copy(backGestureSpeed = speed) }) { putString(K_BACK_GESTURE_SPEED, speed.name) }

    fun setWalletCardActionStyle(style: WalletCardActionStyle) =
        change({ copy(walletCardActionStyle = style) }) { putString(K_WALLET_ACTION_STYLE, style.name) }

    fun setBankIconStyle(style: BankIconStyle) = change({ copy(bankIconStyle = style) }) { putString(K_BANK_ICON_STYLE, style.name) }

    fun setAccountsLayout(layout: AccountsLayout) = change({ copy(accountsLayout = layout) }) { putString(K_ACCOUNTS_LAYOUT, layout.name) }

    fun setCardsLayout(layout: CardsLayout) = change({ copy(cardsLayout = layout) }) { putString(K_CARDS_LAYOUT, layout.name) }

    fun setCardDesign(design: CardDesign) = change({ copy(cardDesign = design) }) { putString(K_CARD_DESIGN, design.name) }

    fun setAppLockScope(scope: AppLockScope) = change({ copy(appLockScope = scope) }) { putString(K_LOCK_SCOPE, scope.name) }

    fun setAppLockTimeout(timeout: AppLockTimeout) =
        change({ copy(appLockTimeout = timeout) }) { putString(K_LOCK_TIMEOUT, timeout.name) }

    fun setNfcTagRevealEnabled(enabled: Boolean) =
        change({ copy(nfcTagRevealEnabled = enabled) }) { putBoolean(K_NFC_REVEAL, enabled) }

    fun setNfcRevealRegisteredOnly(enabled: Boolean) =
        change({ copy(nfcRevealRegisteredOnly = enabled) }) { putBoolean(K_NFC_REVEAL_REGISTERED, enabled) }

    fun setWalletLockEnabled(enabled: Boolean) =
        change({ copy(walletLockEnabled = enabled) }) { putBoolean(K_WALLET_LOCK, enabled) }

    fun setDummyDataEnabled(enabled: Boolean) =
        change({ copy(dummyDataEnabled = enabled) }) { putBoolean(K_DUMMY_DATA, enabled) }

    fun setSwipeActionsEnabled(enabled: Boolean) =
        change({ copy(swipeActionsEnabled = enabled) }) { putBoolean(K_SWIPE_ENABLED, enabled) }

    fun setTransactionSwipeActions(actions: TransactionSwipeActions) =
        change({ copy(transactionSwipeActions = actions) }) { putString(K_TRANSACTION_SWIPE, actions.name) }

    fun setAmountKeypad(keypad: AmountKeypad) =
        change({ copy(amountKeypad = keypad) }) { putString(K_AMOUNT_KEYPAD, keypad.name) }

    fun setSwipeDeleteAsks(asks: Boolean) =
        change({ copy(swipeDeleteAsks = asks) }) { putBoolean(K_SWIPE_DELETE_ASKS, asks) }

    fun setYearStart(start: YearStart) =
        change({ copy(yearStart = start) }) { putString(K_YEAR_START, start.name) }

    fun setClipboardTimeout(timeout: ClipboardTimeout) =
        change({ copy(clipboardTimeout = timeout) }) { putString(K_CLIPBOARD_TIMEOUT, timeout.name) }

    fun setCardTiltEnabled(enabled: Boolean) =
        change({ copy(cardTiltEnabled = enabled) }) { putBoolean(K_CARD_TILT, enabled) }

    fun setHeroWeather(enabled: Boolean) = change({ copy(heroWeather = enabled) }) { putBoolean(K_HERO_WEATHER, enabled) }

    /** Only the settings flow that has dealt with the CVVs already saved should call this (see `CardsSettingsFlows`). */
    fun setCardCvvEnabled(enabled: Boolean) =
        change({ copy(cardCvvEnabled = enabled) }) { putBoolean(K_CARD_CVV, enabled) }

    fun setCardKeyboardFill(enabled: Boolean) =
        change({ copy(cardKeyboardFill = enabled) }) { putBoolean(K_CARD_KEYBOARD_FILL, enabled) }

    fun setCardLimitWarning(level: CardLimitWarning) =
        change({ copy(cardLimitWarning = level) }) { putString(K_CARD_LIMIT_WARNING, level.name) }

    /** Only the settings flow that has erased the cards already saved should call this with false (see `CardsSettingsFlows`). */
    fun setWalletCardsEnabled(enabled: Boolean) =
        change({ copy(walletCardsEnabled = enabled) }) { putBoolean(K_WALLET_CARDS, enabled) }

    fun setSheetBlurEnabled(enabled: Boolean) =
        change({ copy(sheetBlurEnabled = enabled) }) { putBoolean(K_SHEET_BLUR, enabled) }

    fun setArtworkColors(enabled: Boolean) =
        change({ copy(artworkColors = enabled) }) { putBoolean(K_ARTWORK_COLORS, enabled) }

    fun setFooterBlurEnabled(enabled: Boolean) =
        change({ copy(footerBlurEnabled = enabled) }) { putBoolean(K_FOOTER_BLUR, enabled) }

    /** [encoded] is `ActionMenuLayout.keptAs(...)`: empty (the default) removes the key, so a reset leaves nothing behind. */
    fun setActionMenuLayout(encoded: String) =
        change({ copy(actionMenuLayout = encoded) }) { if (encoded.isEmpty()) remove(K_ACTION_MENU_LAYOUT) else putString(K_ACTION_MENU_LAYOUT, encoded) }

    fun setRailCollapsed(collapsed: Boolean) =
        change({ copy(railCollapsed = collapsed) }) { putBoolean(K_RAIL_COLLAPSED, collapsed) }

    fun setBackButtonStyle(style: BackButtonStyle) =
        change({ copy(backButtonStyle = style) }) { putString(K_BACK_STYLE, style.name) }

    fun setBottomControls(enabled: Boolean) =
        change({ copy(bottomControls = enabled) }) { putBoolean(K_BOTTOM_CONTROLS, enabled) }

    fun setShowFooterLabels(enabled: Boolean) =
        change({ copy(showFooterLabels = enabled) }) { putBoolean(K_FOOTER_LABELS, enabled) }

    fun setProgressStyle(style: ProgressStyle) =
        change({ copy(progressStyle = style) }) { putString(K_PROGRESS_STYLE, style.name) }

    fun setIconStyle(style: IconStyle) =
        change({ copy(iconStyle = style) }) { putString(K_ICON_STYLE, style.name) }

    fun setTopSpendingLayout(layout: TopSpendingLayout) =
        change({ copy(topSpendingLayout = layout) }) { putString(K_TOP_SPENDING_LAYOUT, layout.name) }

    fun setInsightsCategoriesLayout(layout: InsightsCategoriesLayout) =
        change({ copy(insightsCategoriesLayout = layout) }) { putString(K_INSIGHTS_CATEGORIES_LAYOUT, layout.name) }

    /** Whether it has been settled, one way or the other, that the welcome tour is to be shown (a new install) or not. */
    fun onboardingDecided(): Boolean = prefs.contains(K_ONBOARDING_DONE)

    /** Marks the welcome tour as still to come: called once, on a new install, and from About's "Welcome tour". */
    fun startOnboarding() = change({ copy(onboardingDone = false) }) { putBoolean(K_ONBOARDING_DONE, false) }

    /** The welcome tour has been seen (finished or left): it does not come again by itself. */
    fun finishOnboarding() = change({ copy(onboardingDone = true) }) { putBoolean(K_ONBOARDING_DONE, true) }

    /** A real backup was just saved at [atMillis]: the nudge starts counting again, and a "Later" is forgotten. */
    fun recordBackup(atMillis: Long) = change({ copy(lastBackupAt = atMillis, backupNudgeSnoozedUntil = 0L) }) {
        putLong(K_LAST_BACKUP_AT, atMillis)
        remove(K_BACKUP_NUDGE_SNOOZED_UNTIL)
    }

    /**
     * A restorable backup was just saved: [recordBackup], unless the sample set is on - a backup of that is not a backup of the
     * user's own data, and must not stop Home asking for one.
     */
    fun recordBackupSaved(atMillis: Long) {
        if (!_state.value.dummyDataEnabled) recordBackup(atMillis)
    }

    /** Settings > Data & backup > Backup reminder: 0 (off) or one of [BackupFreshness.REMINDER_CHOICES]. */
    fun setBackupReminderDays(days: Int) = BackupFreshness.normalise(days).let { chosen ->
        change({ copy(backupReminderDays = chosen) }) { putInt(K_BACKUP_REMINDER_DAYS, chosen) }
    }

    /**
     * Automatic backups are on, into the folder [folder] (a tree URI) called [folderName]. Only `AutoBackupService` calls this, once it
     * has kept the folder's access and sealed the password. A problem from before is forgotten.
     */
    fun turnOnAutoBackup(folder: String, folderName: String) =
        change({ copy(autoBackupEnabled = true, autoBackupFolder = folder, autoBackupFolderName = folderName, autoBackupProblem = null, autoBackupProblemAt = 0L) }) {
            putBoolean(K_AUTO_BACKUP, true)
            putString(K_AUTO_BACKUP_FOLDER, folder)
            putString(K_AUTO_BACKUP_FOLDER_NAME, folderName)
            remove(K_AUTO_BACKUP_PROBLEM)
            remove(K_AUTO_BACKUP_PROBLEM_AT)
        }

    /**
     * Automatic backups are off: the switch, the folder, "Include saved cards" and any problem are forgotten (how often, and when the
     * last one was made, stay). Only `AutoBackupService` calls this, once the password is deleted and the folder's access given back.
     */
    fun turnOffAutoBackup() =
        change({ copy(autoBackupEnabled = false, autoBackupFolder = "", autoBackupFolderName = "", autoBackupCards = false, autoBackupVault = false, autoBackupProblem = null, autoBackupProblemAt = 0L) }) {
            remove(K_AUTO_BACKUP)
            remove(K_AUTO_BACKUP_FOLDER)
            remove(K_AUTO_BACKUP_FOLDER_NAME)
            remove(K_AUTO_BACKUP_CARDS)
            remove(K_AUTO_BACKUP_VAULT)
            remove(K_AUTO_BACKUP_PROBLEM)
            remove(K_AUTO_BACKUP_PROBLEM_AT)
        }

    /** Automatic backups go to [folder] (called [folderName]) from now on; a "folder gone" problem is over. Only `AutoBackupService` calls this. */
    fun setAutoBackupFolder(folder: String, folderName: String) {
        val clears = _state.value.autoBackupProblem == AutoBackupProblem.FolderGone
        change({ copy(autoBackupFolder = folder, autoBackupFolderName = folderName, autoBackupProblem = if (clears) null else autoBackupProblem) }) {
            putString(K_AUTO_BACKUP_FOLDER, folder)
            putString(K_AUTO_BACKUP_FOLDER_NAME, folderName)
            if (clears) {
                remove(K_AUTO_BACKUP_PROBLEM)
                remove(K_AUTO_BACKUP_PROBLEM_AT)
            }
        }
    }

    fun setAutoBackupEvery(every: AutoBackupEvery) = change({ copy(autoBackupEvery = every) }) { putString(K_AUTO_BACKUP_EVERY, every.name) }

    /** Saved cards in automatic backups. Turning it on is for the settings flow that asked (and unlocked, with Wallet lock on). */
    fun setAutoBackupCards(include: Boolean) = change({ copy(autoBackupCards = include) }) { putBoolean(K_AUTO_BACKUP_CARDS, include) }

    /** Encrypted ID photos and PDF scans in automatic backups (opt-in; default off). */
    fun setAutoBackupVault(include: Boolean) = change({ copy(autoBackupVault = include) }) { putBoolean(K_AUTO_BACKUP_VAULT, include) }

    /**
     * An automatic backup was written at [atMillis] as [fileName]: it is the last one, and a real backup for "back up your data"
     * ([recordBackup]: it is always the user's own data, whatever the screens show). [problem] is what it left out
     * ([AutoBackupProblem.CardsLeftOut]), or null for a backup with nothing to say.
     */
    fun recordAutoBackup(atMillis: Long, fileName: String, problem: AutoBackupProblem? = null) =
        change({
            copy(
                autoBackupLastAt = atMillis,
                autoBackupLastFile = fileName,
                autoBackupProblem = problem,
                autoBackupProblemAt = if (problem != null) atMillis else 0L,
                lastBackupAt = atMillis,
                backupNudgeSnoozedUntil = 0L,
            )
        }) {
            putLong(K_AUTO_BACKUP_LAST_AT, atMillis)
            putString(K_AUTO_BACKUP_LAST_FILE, fileName)
            if (problem != null) {
                putString(K_AUTO_BACKUP_PROBLEM, problem.name)
                putLong(K_AUTO_BACKUP_PROBLEM_AT, atMillis)
            } else {
                remove(K_AUTO_BACKUP_PROBLEM)
                remove(K_AUTO_BACKUP_PROBLEM_AT)
            }
            putLong(K_LAST_BACKUP_AT, atMillis)
            remove(K_BACKUP_NUDGE_SNOOZED_UNTIL)
        }

    /** An automatic backup at [atMillis] didn't happen, because of [problem]. */
    fun recordAutoBackupProblem(problem: AutoBackupProblem, atMillis: Long) =
        change({ copy(autoBackupProblem = problem, autoBackupProblemAt = atMillis) }) {
            putString(K_AUTO_BACKUP_PROBLEM, problem.name)
            putLong(K_AUTO_BACKUP_PROBLEM_AT, atMillis)
        }

    /** The last automatic backup's problem was dealt with (a new password was set). */
    fun clearAutoBackupProblem() = change({ copy(autoBackupProblem = null, autoBackupProblemAt = 0L) }) {
        remove(K_AUTO_BACKUP_PROBLEM)
        remove(K_AUTO_BACKUP_PROBLEM_AT)
    }

    /** The crash reports up to [atMillis] have been seen (or dismissed): only a newer one is offered again. Never moves back. */
    /**
     * Says these notifications were seen, and only these: a key that is no longer among them is forgotten, so a budget that is over
     * again next month, or a reminder that is overdue again, is new again. No write when nothing changes.
     */
    fun markNotificationsSeen(keys: Set<String>) {
        if (keys == _state.value.notificationsSeen) return
        change({ copy(notificationsSeen = keys) }) { putString(K_NOTIFICATIONS_SEEN, keys.sorted().joinToString("\n")) }
    }

    fun markCrashLogSeen(atMillis: Long) {
        if (atMillis <= _state.value.crashLogSeenAt) return
        change({ copy(crashLogSeenAt = atMillis) }) { putLong(K_CRASH_LOG_SEEN_AT, atMillis) }
    }

    /** The system's record of how the app's processes ended has been read up to [atMillis]. */
    fun setCrashExitsCheckedAt(atMillis: Long) =
        change({ copy(crashExitsCheckedAt = atMillis) }) { putLong(K_CRASH_EXITS_CHECKED_AT, atMillis) }

    /** "Later" on the backup banner: say nothing about backups until [untilMillis]. */
    fun snoozeBackupNudge(untilMillis: Long) =
        change({ copy(backupNudgeSnoozedUntil = untilMillis) }) { putLong(K_BACKUP_NUDGE_SNOOZED_UNTIL, untilMillis) }

    fun setMonthControlStyle(style: MonthControlStyle) =
        change({ copy(monthControlStyle = style) }) { putString(K_MONTH_CONTROL, style.name) }

    fun setCategoryIconStyle(style: CategoryIconStyle) =
        change({ copy(categoryIconStyle = style) }) { putString(K_CATEGORY_ICON_STYLE, style.name) }

    fun setSettingsIcons3d(enabled: Boolean) =
        change({ copy(settingsIcons3d = enabled) }) { putBoolean(K_SETTINGS_ICONS_3D, enabled) }

    fun setCategoryIconShape(shape: CategoryIconShape) =
        change({ copy(categoryIconShape = shape) }) { putString(K_CATEGORY_ICON_SHAPE, shape.name) }

    /** Saves the profile; [name] is trimmed and capped, [emoji] is kept only when it is exactly one emoji (see `isSingleEmoji`). */
    fun setProfile(name: String, emoji: String) {
        val cleanName = name.trim().take(MAX_PROFILE_NAME)
        val cleanEmoji = emoji.takeIf { com.example.normpix.finance.domain.isSingleEmoji(it) }.orEmpty()
        change({ copy(profileName = cleanName, profileEmoji = cleanEmoji) }) {
            putString(K_PROFILE_NAME, cleanName)
            putString(K_PROFILE_EMOJI, cleanEmoji)
        }
    }

    /** Saves the file name of the user's profile photo ([name] from [ProfilePhotos.save]); anything else - "" included - means no photo. */
    fun setProfilePhoto(name: String) {
        val clean = name.takeIf(::isProfilePhotoName).orEmpty()
        change({ copy(profilePhoto = clean) }) { putString(K_PROFILE_PHOTO, clean) }
    }

    fun setAccountButtonTarget(target: AccountButtonTarget) =
        change({ copy(accountButtonTarget = target) }) { putString(K_ACCOUNT_BUTTON, target.name) }

    fun setAvailability(feature: ScheduledFeature, rule: AvailabilityRule) = change({ copy(availability = availability + (feature to rule)) }) {
        putString(feature.key("mode"), rule.mode.name)
        putString(feature.key("days"), rule.schedule.days.joinToString(",") { it.value.toString() })
        putInt(feature.key("start"), rule.schedule.start.minuteOfDay())
        putInt(feature.key("end"), rule.schedule.end.minuteOfDay())
    }

    fun setUpdateChecksEnabled(enabled: Boolean) =
        change({ copy(updateChecksEnabled = enabled) }) { putBoolean(K_UPDATE_CHECKS, enabled) }

    fun setUpdateCheckEvery(every: UpdateCheckEvery) =
        change({ copy(updateCheckEvery = every) }) { putString(K_UPDATE_CHECK_EVERY, every.name) }

    fun setUpdateCheckWhen(whenToCheck: UpdateCheckWhen) =
        change({ copy(updateCheckWhen = whenToCheck) }) { putString(K_UPDATE_CHECK_WHEN, whenToCheck.name) }

    /** Sets the time of day a check at a set time is made around. */
    fun setUpdateCheckTime(hour: Int, minute: Int) {
        val minuteOfDay = (hour * 60 + minute).coerceIn(0, 24 * 60 - 1)
        change({ copy(updateCheckMinuteOfDay = minuteOfDay) }) { putInt(K_UPDATE_CHECK_MINUTE, minuteOfDay) }
    }

    fun setUpdateCheckOnOpen(enabled: Boolean) =
        change({ copy(updateCheckOnOpen = enabled) }) { putBoolean(K_UPDATE_CHECK_ON_OPEN, enabled) }

    fun setNotificationsEnabled(enabled: Boolean) =
        change({ copy(notificationsEnabled = enabled) }) { putBoolean(K_NOTIFICATIONS, enabled) }

    fun setReminderOverlayEnabled(enabled: Boolean) =
        change({ copy(reminderOverlayEnabled = enabled) }) { putBoolean(K_REMINDER_OVERLAY, enabled) }

    fun setReminderFullScreenEnabled(enabled: Boolean) =
        change({ copy(reminderFullScreenEnabled = enabled) }) { putBoolean(K_REMINDER_FULL_SCREEN, enabled) }

    fun setAmountsHidden(hidden: Boolean) = change({ copy(amountsHidden = hidden) }) { putBoolean(K_AMOUNTS_HIDDEN, hidden) }

    fun setInterfaceFont(font: InterfaceFont) = change({ copy(interfaceFont = font) }) { putString(K_FONT, font.name) }

    /**
     * The font file [CustomFont] just saved is now the interface's font. [name] is what the file was called (as the file
     * manager showed it), kept to show the user which font is in use. Also what a restore of the file calls.
     */
    fun useCustomFont(name: String) {
        val clean = name.trim().take(MAX_CUSTOM_FONT_NAME)
        change({ copy(interfaceFont = InterfaceFont.Custom, customFontName = clean, customFontRevision = customFontRevision + 1) }) {
            putString(K_FONT, InterfaceFont.Custom.name)
            putString(K_CUSTOM_FONT_NAME, clean)
        }
    }

    /** The font file is gone (removed by the user, or lost): its name is forgotten, and GS Flex takes over if the file was in use. */
    fun clearCustomFont() {
        val wasInUse = state.value.interfaceFont == InterfaceFont.Custom
        change({
            copy(
                interfaceFont = if (wasInUse) InterfaceFont.GsFlex else interfaceFont,
                customFontName = "",
                customFontRevision = customFontRevision + 1,
            )
        }) {
            remove(K_CUSTOM_FONT_NAME)
            if (wasInUse) putString(K_FONT, InterfaceFont.GsFlex.name)
        }
    }

    /** Picking a style also leaves the custom values: the style is what is then used. */
    fun setFontPreset(preset: FontPreset) = change({ copy(fontPreset = preset, customFont = false) }) {
        putString(K_FONT_PRESET, preset.name)
        putBoolean(K_FONT_CUSTOM, false)
    }

    /**
     * Turning the custom font on starts it from the style in use, so nothing jumps; the values are the user's to change from
     * there (see [setFontShape]).
     */
    fun setCustomFont(enabled: Boolean) {
        val from = state.value.fontPreset
        change({
            if (enabled) {
                copy(customFont = true, fontWeightShift = from.weightShift, fontWidth = from.width, fontRoundness = from.roundness)
            } else {
                copy(customFont = false)
            }
        }) {
            putBoolean(K_FONT_CUSTOM, enabled)
            if (enabled) {
                putInt(K_FONT_WEIGHT, from.weightShift)
                putInt(K_FONT_WIDTH, from.width)
                putInt(K_FONT_ROUNDNESS, from.roundness)
            }
        }
    }

    /** The custom GS Flex values, each kept inside [FontAxes]. */
    fun setFontShape(weightShift: Int, width: Int, roundness: Int) {
        val w = weightShift.coerceIn(FontAxes.WEIGHT_SHIFT)
        val wd = width.coerceIn(FontAxes.WIDTH)
        val r = roundness.coerceIn(FontAxes.ROUNDNESS)
        change({ copy(fontWeightShift = w, fontWidth = wd, fontRoundness = r) }) {
            putInt(K_FONT_WEIGHT, w)
            putInt(K_FONT_WIDTH, wd)
            putInt(K_FONT_ROUNDNESS, r)
        }
    }

    /** Whether the user was already sent to the system page for exact-alarm access (asked once, then never nagged). */
    var exactAlarmPrompted: Boolean
        get() = prefs.getBoolean(K_EXACT_ALARM_PROMPTED, false)
        set(value) = prefs.edit { putBoolean(K_EXACT_ALARM_PROMPTED, value) }

    /**
     * Restores every preference to its default. Wallet cards and reminders are separate stores and are never affected,
     * and neither is the profile: a name and a picture are who the user is, not a setting.
     */
    fun resetToDefaults() {
        // The welcome tour is not a setting either: resetting settings must not bring it back, or take it away mid-way.
        // Nor is when the last backup was made: forgetting it would say "never backed up" about data that was.
        // Nor are automatic backups: they rest on a password sealed on this phone and a folder's access kept here, which a reset
        // of the preferences alone would leave behind without their switch. They are turned off where they are, never by a reset.
        val keep = setOf(
            K_EXACT_ALARM_PROMPTED, K_PROFILE_NAME, K_PROFILE_EMOJI, K_PROFILE_PHOTO, K_ONBOARDING_DONE,
            K_LAST_BACKUP_AT, K_BACKUP_NUDGE_SNOOZED_UNTIL, K_CRASH_LOG_SEEN_AT, K_CRASH_EXITS_CHECKED_AT, K_NOTIFICATIONS_SEEN,
        ) + AUTO_BACKUP_KEYS
        _state.update {
            AppPrefsState(
                profileName = it.profileName,
                profileEmoji = it.profileEmoji,
                profilePhoto = it.profilePhoto,
                onboardingDone = it.onboardingDone,
                lastBackupAt = it.lastBackupAt,
                backupNudgeSnoozedUntil = it.backupNudgeSnoozedUntil,
                autoBackupEnabled = it.autoBackupEnabled,
                autoBackupFolder = it.autoBackupFolder,
                autoBackupFolderName = it.autoBackupFolderName,
                autoBackupEvery = it.autoBackupEvery,
                autoBackupCards = it.autoBackupCards,
                autoBackupVault = it.autoBackupVault,
                autoBackupLastAt = it.autoBackupLastAt,
                autoBackupLastFile = it.autoBackupLastFile,
                autoBackupProblem = it.autoBackupProblem,
                autoBackupProblemAt = it.autoBackupProblemAt,
                crashLogSeenAt = it.crashLogSeenAt,
                notificationsSeen = it.notificationsSeen,
                crashExitsCheckedAt = it.crashExitsCheckedAt,
            )
        }
        prefs.edit {
            // Everything except the one-time system-prompt marker and the profile.
            prefs.all.keys.filter { it !in keep }.forEach { remove(it) }
        }
    }

    /**
     * Every preference there is, with its type, for an app backup (see [PrefValue]). It is whatever the file holds, not a list
     * of the ones known today, so a preference added later is carried without anyone listing it - minus [BACKUP_EXCLUDED].
     */
    fun exportAll(): Map<String, PrefValue> {
        val out = LinkedHashMap<String, PrefValue>()
        for ((key, raw) in prefs.all) {
            if (key in BACKUP_EXCLUDED) continue
            PrefValue.of(raw)?.let { out[key] = it }
        }
        return out
    }

    /**
     * Puts a backup's preferences ([exportAll]'s) in place of the ones stored, and has [state] read them again, so the theme,
     * the font and the rest change at once. [inScope] says which keys the backup speaks for (all, unless told): of those, the
     * ones [values] has are written, and the ones it doesn't have go back to their default. Keys out of scope, and
     * [BACKUP_EXCLUDED] ones, are never touched, whatever [values] says.
     *
     * A key the backup doesn't know is written all the same - a newer NormPix may have made it, and keeping it does no harm.
     * A value of another kind than the one stored for that key, or that the app can't read its own preference from, is
     * skipped and the phone keeps what it had (reading a preference as the wrong kind would otherwise throw at every start).
     * Returns how many were skipped.
     *
     * To take an import back, import what [exportAll] gave before it, with the same [inScope].
     */
    fun importAll(values: Map<String, PrefValue>, inScope: (String) -> Boolean = { true }): Int {
        val before = prefs.all
        prefs.edit().apply {
            for (key in before.keys) if (key !in BACKUP_EXCLUDED && inScope(key) && key !in values) remove(key)
        }.apply()
        var skipped = 0
        for ((key, value) in values) {
            if (key in BACKUP_EXCLUDED || !inScope(key)) continue
            val had = PrefValue.of(before[key])
            if (had != null && had.type != value.type) {
                skipped++
                continue
            }
            prefs.edit().also { value.putInto(it, key) }.apply()
            if (!readsCleanly()) {
                prefs.edit().also { editor -> if (had == null) editor.remove(key) else had.putInto(editor, key) }.apply()
                skipped++
            }
        }
        // The font may have been replaced along with the preferences: what draws with it loads it again.
        _state.value = read().copy(customFontRevision = _state.value.customFontRevision + 1)
        return skipped
    }

    /** Whether the app can still read all its preferences (a value of the wrong kind makes [read] throw). */
    private fun readsCleanly(): Boolean = try {
        read()
        true
    } catch (_: RuntimeException) {
        false
    }

    private inline fun change(crossinline update: AppPrefsState.() -> AppPrefsState, write: SharedPreferences.Editor.() -> Unit) {
        _state.update { it.update() }
        prefs.edit().apply(write).apply()
    }

    private companion object {
        const val K_MODE = "theme_mode"
        const val K_COLOR_SOURCE = "color_source"
        const val K_ACCENT = "accent_color"
        const val K_WALLPAPER_PALETTE = "wallpaper_palette"
        const val K_PAGE_ANIMATION = "page_animation"
        const val K_SHEET_ANIMATION = "sheet_animation"
        const val K_LAUNCH_ANIMATION = "launch_animation"
        const val K_DOCK_SELECTION = "dock_selection"
        const val K_BACK_GESTURE_STYLE = "back_gesture_style"
        const val K_BACK_GESTURE_SPEED = "back_gesture_speed"
        const val K_WALLET_ACTION_STYLE = "wallet_card_action_style"
        const val K_BANK_ICON_STYLE = "bank_icon_style"
        const val K_ACCOUNTS_LAYOUT = "accounts_layout"
        const val K_CARDS_LAYOUT = "cards_layout"
        const val K_CARD_DESIGN = "card_design"
        const val K_NFC_REVEAL = "nfc_tag_reveal_enabled"
        const val K_NFC_REVEAL_REGISTERED = "nfc_reveal_registered_only"
        const val K_WALLET_LOCK = "wallet_lock_enabled"
        const val K_LOCK_SCOPE = "app_lock_scope"
        const val K_LOCK_TIMEOUT = "app_lock_timeout"
        const val K_EXACT_ALARM_PROMPTED = "exact_alarm_prompted"
        const val K_DUMMY_DATA = "dummy_data_enabled"
        const val K_SWIPE_ENABLED = "swipe_actions_enabled"
        const val K_TRANSACTION_SWIPE = "transaction_swipe_actions"
        /** What comes up to type an amount ([AmountKeypad] by name). Persisted: never rename it. */
        const val K_AMOUNT_KEYPAD = "amount_keypad"
        const val K_SWIPE_DELETE_ASKS = "swipe_delete_asks"
        /** Where a year of the review by tag starts ([YearStart] by name). Persisted: never rename it. */
        const val K_YEAR_START = "year_start"
        const val K_CLIPBOARD_TIMEOUT = "clipboard_timeout"
        const val K_CARD_TILT = "card_tilt_enabled"
        const val K_HERO_WEATHER = "hero_weather"
        const val K_CARD_CVV = "card_cvv_enabled"
        const val K_CARD_KEYBOARD_FILL = "card_keyboard_fill"
        const val K_CARD_LIMIT_WARNING = "card_limit_warning"
        const val K_WALLET_CARDS = "wallet_cards_enabled"
        const val K_SHEET_BLUR = "sheet_blur_enabled"
        const val K_ARTWORK_COLORS = "artwork_colors"
        const val K_FOOTER_BLUR = "footer_blur_enabled"
        const val K_ACTION_MENU_LAYOUT = "action_menu_layout"
        const val K_RAIL_COLLAPSED = "rail_collapsed"
        const val K_BACK_STYLE = "back_button_style"
        const val K_BOTTOM_CONTROLS = "bottom_controls"
        const val K_FOOTER_LABELS = "show_footer_labels"
        const val K_PROGRESS_STYLE = "progress_style"
        const val K_ICON_STYLE = "icon_style"
        const val K_TOP_SPENDING_LAYOUT = "top_spending_layout"
        const val K_INSIGHTS_CATEGORIES_LAYOUT = "insights_categories_layout"
        const val K_ONBOARDING_DONE = "onboarding_done"
        const val K_LAST_BACKUP_AT = "last_backup_at"
        const val K_BACKUP_REMINDER_DAYS = "backup_reminder_days"
        const val K_BACKUP_NUDGE_SNOOZED_UNTIL = "backup_nudge_snoozed_until"
        const val K_AUTO_BACKUP = "auto_backup_enabled"
        const val K_AUTO_BACKUP_FOLDER = "auto_backup_folder"
        const val K_AUTO_BACKUP_FOLDER_NAME = "auto_backup_folder_name"
        const val K_AUTO_BACKUP_EVERY = "auto_backup_every"
        const val K_AUTO_BACKUP_CARDS = "auto_backup_cards"
        const val K_AUTO_BACKUP_VAULT = "auto_backup_vault"
        const val K_AUTO_BACKUP_LAST_AT = "auto_backup_last_at"
        const val K_AUTO_BACKUP_LAST_FILE = "auto_backup_last_file"
        const val K_AUTO_BACKUP_PROBLEM = "auto_backup_problem"
        const val K_AUTO_BACKUP_PROBLEM_AT = "auto_backup_problem_at"

        /**
         * Everything about automatic backups (see [AppPrefsState.autoBackupEnabled]): about this phone - its folder's access, the
         * password sealed here - so never in a backup (a restored file must not turn them on or point them at a folder) and kept by
         * a reset of the settings.
         */
        val AUTO_BACKUP_KEYS: Set<String> = setOf(
            K_AUTO_BACKUP,
            K_AUTO_BACKUP_FOLDER,
            K_AUTO_BACKUP_FOLDER_NAME,
            K_AUTO_BACKUP_EVERY,
            K_AUTO_BACKUP_CARDS,
            K_AUTO_BACKUP_VAULT,
            K_AUTO_BACKUP_LAST_AT,
            K_AUTO_BACKUP_LAST_FILE,
            K_AUTO_BACKUP_PROBLEM,
            K_AUTO_BACKUP_PROBLEM_AT,
        )
        const val K_CRASH_LOG_SEEN_AT = "crash_log_seen_at"
        const val K_NOTIFICATIONS_SEEN = "notifications_seen"
        const val K_CRASH_EXITS_CHECKED_AT = "crash_exits_checked_at"
        const val K_MONTH_CONTROL = "month_control_style"
        const val K_CATEGORY_ICON_STYLE = "category_icon_style"
        const val K_SETTINGS_ICONS_3D = "settings_icons_3d"
        const val K_CATEGORY_ICON_SHAPE = "category_icon_shape"
        const val K_PROFILE_NAME = "profile_name"
        const val K_PROFILE_EMOJI = "profile_emoji"
        const val K_PROFILE_PHOTO = "profile_photo"
        const val K_ACCOUNT_BUTTON = "account_button_target"
        const val K_UPDATE_CHECKS = "update_checks_enabled"
        const val K_BACKGROUND_UPDATES = "background_updates"
        const val K_UPDATE_MOBILE_DATA = "update_on_mobile_data"
        const val K_UPDATE_CHECK_EVERY = "update_check_every"
        const val K_UPDATE_CHECK_WHEN = "update_check_when"
        const val K_UPDATE_CHECK_MINUTE = "update_check_minute_of_day"
        const val K_UPDATE_CHECK_ON_OPEN = "update_check_on_open"
        const val K_NOTIFICATIONS = "notifications_enabled"
        const val K_REMINDER_OVERLAY = "reminder_overlay_enabled"

        /** The key of the removed "excluded apps" list: only ever deleted (see the class's init), never read or written. */
        const val OBSOLETE_OVERLAY_EXCLUDED = "reminder_overlay_excluded"
        const val K_REMINDER_FULL_SCREEN = "reminder_full_screen_enabled"
        const val K_AMOUNTS_HIDDEN = "amounts_hidden"
        const val K_FONT = "interface_font"
        const val K_FONT_PRESET = "font_preset"
        const val K_FONT_CUSTOM = "font_custom"
        const val K_FONT_WEIGHT = "font_weight_shift"
        const val K_FONT_WIDTH = "font_width"
        const val K_FONT_ROUNDNESS = "font_roundness"

        /** The file name of the font the user picked (the file itself is kept by [CustomFont]); backed up with it. */
        const val K_CUSTOM_FONT_NAME = "custom_font_name"

        /**
         * The preferences an app backup neither carries nor changes (see [exportAll] and [importAll]): they describe this phone,
         * or guard it, and a file must not be able to set them.
         * - [K_EXACT_ALARM_PROMPTED]: whether this phone's user was sent to Android's exact-alarm page.
         * - [K_DUMMY_DATA]: sample-data mode is a way of looking at the app right now, not a setting to bring back.
         * - [K_WALLET_LOCK], [K_LOCK_SCOPE], [K_LOCK_TIMEOUT]: the biometric lock. Turning it on has to prove this phone can
         *   unlock, and turning it off or loosening it has to prove it is the owner (see Security & privacy), which a restored
         *   file would get around.
         * - [K_NFC_REVEAL], [K_NFC_REVEAL_REGISTERED]: the NFC gate for revealing a card. It needs this phone's NFC and the tags
         *   registered here (kept apart, under a key that never leaves this phone), and it is a lock like the one above.
         * - [K_CARD_CVV], [K_WALLET_CARDS]: whether this phone keeps CVVs and cards at all. Each is tied to what is stored here
         *   (turning one off deletes it, after asking), so a file must neither switch it off over saved cards nor back on.
         * - [K_CARD_KEYBOARD_FILL]: whether the card form is shown to this phone's autofill service; opening it up is this phone's call.
         * - [K_REMINDER_OVERLAY]: whether reminders float over other apps; it rests on a permission granted on this phone.
         * Update records and the card vault are in files of their own, not in these preferences.
         */
        val BACKUP_EXCLUDED: Set<String> = setOf(
            K_EXACT_ALARM_PROMPTED,
            // Whether this phone has had its welcome is about this phone, not about the data a backup carries.
            K_ONBOARDING_DONE,
            // When a backup was last made from this phone, and a "Later" on its banner, are about this phone: a file made by
            // another phone, or an old one, must not make this one think it was backed up (or hush it).
            K_LAST_BACKUP_AT,
            K_BACKUP_NUDGE_SNOOZED_UNTIL,
            // Which crash reports this phone has shown, and how far it has read the system's record: about this phone too.
            K_CRASH_LOG_SEEN_AT,
            K_CRASH_EXITS_CHECKED_AT,
            // Which notifications this phone has shown as seen: its own, as reminder ids and the like differ from phone to phone.
            K_NOTIFICATIONS_SEEN,
            K_DUMMY_DATA,
            K_WALLET_LOCK,
            K_LOCK_SCOPE,
            K_LOCK_TIMEOUT,
            K_NFC_REVEAL,
            K_NFC_REVEAL_REGISTERED,
            K_CARD_CVV,
            K_WALLET_CARDS,
            // Letting the phone's autofill service see the card form is a choice made on this phone, for its autofill service: a
            // file must not be able to switch it on.
            K_CARD_KEYBOARD_FILL,
            // Floating reminders draw over other apps on this phone, under a permission only this phone's user grants: a file
            // must not be able to switch them on. (The list of apps they keep away from is carried; it is only names.)
            K_REMINDER_OVERLAY,
            // Automatic backups write into a folder this phone was given, locked with a password sealed on this phone: a file must
            // neither turn them on, nor point them at a folder, nor say when the last one was.
        ) + AUTO_BACKUP_KEYS

        fun ScheduledFeature.key(field: String) = "availability_${name.lowercase()}_$field"
        fun LocalTime.minuteOfDay() = hour * 60 + minute
        fun Int.toLocalTime(): LocalTime = coerceIn(0, 24 * 60 - 1).let { LocalTime.of(it / 60, it % 60) }

        inline fun <reified T : Enum<T>> SharedPreferences.enum(key: String, default: T): T {
            val name = getString(key, null) ?: return default
            return enumValues<T>().firstOrNull { it.name == name } ?: default
        }
    }
}

/**
 * Collects a derived slice of [AppPrefsState], recomposing the caller only when that slice changes instead of on
 * every unrelated preference write (e.g. `notifications_seen`, `last_backup_at`). [selector] must be stateless.
 */
@Composable
fun <T> AppPreferences.collectPreference(selector: (AppPrefsState) -> T): State<T> {
    val initial = remember(this) { selector(state.value) }
    val flow = remember(this) { state.map(selector).distinctUntilChanged() }
    return flow.collectAsState(initial = initial)
}
