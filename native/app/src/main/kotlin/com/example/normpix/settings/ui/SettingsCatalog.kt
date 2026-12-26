package com.example.normpix.settings.ui

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AccountBalance
import androidx.compose.material.icons.outlined.AccountCircle
import androidx.compose.material.icons.outlined.ColorLens
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Groups
import androidx.compose.material.icons.outlined.Celebration
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.Notifications
import androidx.compose.material.icons.outlined.Palette
import androidx.compose.material.icons.outlined.Payments
import androidx.compose.material.icons.outlined.Schedule
import androidx.compose.material.icons.outlined.Security
import androidx.compose.material.icons.outlined.Storage
import androidx.compose.material.icons.outlined.SystemUpdate
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material.icons.outlined.Update
import androidx.compose.material.icons.outlined.Widgets
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import com.example.normpix.finance.ui.YEAR_START_TITLE
import com.example.normpix.navigation.AppearanceSection
import com.example.normpix.navigation.LocalAppContainer
import com.example.normpix.navigation.LocalNavigator
import com.example.normpix.navigation.SettingsPage
import com.example.normpix.ui.components.LocalAppScope
import com.example.normpix.ui.components.LocalOverlays
import com.example.normpix.ui.components.LocalSnackbars
import com.example.normpix.settings.CustomFont
import com.example.normpix.ui.theme.AppIcons
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * A searchable setting item in the settings catalog.
 */
@Immutable
data class SettingsEntry(
    val title: String,
    val page: SettingsPage?,
    val keywords: List<String>,
    val special: SettingsSpecial? = null,
    /** For an Appearance entry: the screen of Appearance it is on (null: Appearance itself, where the theme is). */
    val appearance: AppearanceSection? = null,
    /** About saved cards alone: not offered while NormPix isn't storing cards (Settings > Wallet & Cards > Store cards). */
    val cardsOnly: Boolean = false,
) {
    val group: SettingsPage? get() = page
    val location: String
        get() = when {
            appearance != null -> "${page?.name} > ${appearance.title}"
            // The page's own name, not the route name it has kept since it was the Banks page alone.
            page == SettingsPage.Banks -> BANKS_AND_CATEGORIES_TITLE
            special == SettingsSpecial.Categories -> BANKS_AND_CATEGORIES_TITLE
            else -> page?.name ?: "Settings"
        }
    val icon: ImageVector get() = if (special != null) SettingsCatalog.iconFor(special) else SettingsCatalog.iconFor(page)
}

enum class SettingsSpecial { Profile, Categories, People, Reset, Updates, About, WelcomeTour }

object SettingsCatalog {
    val entries: List<SettingsEntry> = listOf(
        // Profile
        SettingsEntry("Profile", null, listOf("profile", "name", "picture", "photo", "image", "gallery", "avatar", "emoji", "initial", "about me"), special = SettingsSpecial.Profile),
        SettingsEntry("Account button", null, listOf("account button", "account", "circle", "header", "profile"), special = SettingsSpecial.Profile),

        // Appearance
        SettingsEntry("Theme", SettingsPage.Appearance, listOf("dark", "light", "system", "theme", "mode")),
        SettingsEntry("Color source & palette", SettingsPage.Appearance, listOf("color", "dynamic", "material", "wallpaper", "monochrome"), appearance = AppearanceSection.Colors),
        SettingsEntry("Accent color", SettingsPage.Appearance, listOf("accent", "emerald", "ocean", "amber", "rose", "violet", "tint", "volt", "other colors", "preview", "palette"), appearance = AppearanceSection.Colors),
        SettingsEntry("Pure black and white", SettingsPage.Appearance, listOf("pure", "black", "white", "amoled", "oled", "true black", "monochrome", "greyscale", "grayscale", "high contrast"), appearance = AppearanceSection.Colors),
        SettingsEntry("Artwork colors", SettingsPage.Appearance, listOf("artwork", "cover", "picture", "photo", "card", "dynamic", "themed", "tint", "sheet", "add", "edit", "colors", "colours"), appearance = AppearanceSection.Colors),
        SettingsEntry("App icon", SettingsPage.Appearance, listOf("app icon", "launcher", "home screen", "logo", "glossy", "comic", "minimal", "flat", "glass", "clay", "pixel", "paper", "neon"), appearance = AppearanceSection.AppIcon),
        SettingsEntry("Progress indicators", SettingsPage.Appearance, listOf("progress", "loading", "wavy", "flat", "bar", "spinner", "loader", "indicator", "expressive"), appearance = AppearanceSection.ProgressIndicators),
        SettingsEntry("Background blur", SettingsPage.Appearance, listOf("sheet", "dialog", "blur", "frosted", "glass", "background", "overlay", "dock", "footer"), appearance = AppearanceSection.Effects),
        SettingsEntry("Interface icons", SettingsPage.Appearance, listOf("interface icons", "icon set", "icon style", "lucide", "material", "stroke", "thin", "outline", "line icons", "icons", "buttons"), appearance = AppearanceSection.CategoryIcons),
        SettingsEntry("Category icons", SettingsPage.Appearance, listOf("category", "icons", "emoji", "outline", "outlined", "glyph", "avatar", "style"), appearance = AppearanceSection.CategoryIcons),
        SettingsEntry("3D icons in Settings", SettingsPage.Appearance, listOf("3d", "three d", "settings icons", "icons", "pictures", "emoji", "flat", "settings list"), appearance = AppearanceSection.CategoryIcons),
        SettingsEntry("Icon gallery", SettingsPage.Appearance, listOf("icon gallery", "all icons", "every icon", "icon list", "icon library", "brands", "logos", "launcher icons", "interface icons", "find an icon"), appearance = AppearanceSection.CategoryIcons),
        SettingsEntry("Icon background", SettingsPage.Appearance, listOf("icon background", "shape", "radius", "circle", "rounded", "square", "avatar", "corners", "disc", "tile", "category", "logo", "round", "bank", "account"), appearance = AppearanceSection.CategoryIcons),
        SettingsEntry("Interface font", SettingsPage.Appearance, listOf("font", "typeface", "text", "gs flex", "google sans", "nunito", "rounded", "weight", "width", "roundness", "zenith", "neo", "impact", "airy"), appearance = AppearanceSection.InterfaceFont),
        SettingsEntry("Your font", SettingsPage.Appearance, listOf("custom font", "upload font", "ttf", "otf", "zip", "google fonts", "font file", "import font", "own font", "my font", "typeface", "text"), appearance = AppearanceSection.InterfaceFont),
        SettingsEntry("Back button style", SettingsPage.Appearance, listOf("back", "button", "floating", "circle", "header", "dock", "top bar"), appearance = AppearanceSection.Controls),
        SettingsEntry("Bottom controls", SettingsPage.Appearance, listOf("bottom", "thumb", "reach", "one hand", "search bar", "filter", "filters", "back", "actions", "footer", "controls", "layout"), appearance = AppearanceSection.Controls),
        SettingsEntry("Footer labels", SettingsPage.Appearance, listOf("footer", "labels", "dock", "bottom bar", "navigation", "tabs", "icons", "show labels", "hide labels"), appearance = AppearanceSection.Controls),
        SettingsEntry("Reset action menu", SettingsPage.Appearance, listOf("action menu", "plus menu", "+ menu", "plus", "+", "menu", "add menu", "edit", "reorder", "rearrange", "arrange", "order", "resize", "tiles", "reset", "dock"), appearance = AppearanceSection.Controls),
        SettingsEntry("Launch animation", SettingsPage.Appearance, listOf("splash", "startup", "start", "intro", "cookie", "name", "opening", "animation", "motion"), appearance = AppearanceSection.Transitions),
        SettingsEntry("Dock animation", SettingsPage.Appearance, listOf("dock", "footer", "navigation", "tab", "pill", "glide", "fade", "indicator", "animation", "motion"), appearance = AppearanceSection.Transitions),
        SettingsEntry("Page transitions", SettingsPage.Appearance, listOf("animation", "motion", "shared axis", "slide", "fade"), appearance = AppearanceSection.Transitions),
        SettingsEntry("Back gesture", SettingsPage.Appearance, listOf("back", "gesture", "predictive", "swipe back", "preview", "shrink", "slide", "fade", "animation", "motion"), appearance = AppearanceSection.Transitions),
        SettingsEntry("Back gesture speed", SettingsPage.Appearance, listOf("back", "gesture", "predictive", "speed", "timing", "fast", "slow", "relaxed", "brisk", "animation", "motion"), appearance = AppearanceSection.Transitions),
        SettingsEntry("Sheet & dialog transitions", SettingsPage.Appearance, listOf("sheet", "dialog", "bottom sheet", "decision", "popup", "overlay", "animation", "motion", "transition", "window", "linux", "desktop", "gnome", "slide", "fade", "scale"), appearance = AppearanceSection.Transitions),
        SettingsEntry("Top spending", SettingsPage.Appearance, listOf("top spending", "categories", "carousel", "stack", "home", "biggest", "spending cards", "layout"), appearance = AppearanceSection.Layouts),
        SettingsEntry("Month control", SettingsPage.Appearance, listOf("month", "switcher", "picker", "steps", "track", "split", "buttons", "classic", "earlier", "previous", "old", "date", "dates", "all time", "by month", "style"), appearance = AppearanceSection.Controls),
        SettingsEntry("Categories in Insights", SettingsPage.Appearance, listOf("insights", "categories", "carousel", "list", "ranked", "where your money went", "spending", "layout"), appearance = AppearanceSection.Layouts),
        SettingsEntry("Accounts layout", SettingsPage.Appearance, listOf("accounts", "stack", "stacked", "cards", "list", "rows", "compact", "carousel", "swipe", "layout", "wallet"), appearance = AppearanceSection.Layouts),
        SettingsEntry("Cards layout", SettingsPage.Appearance, listOf("cards", "stack", "stacked", "list", "rows", "compact", "carousel", "swipe", "layout", "wallet"), appearance = AppearanceSection.Layouts, cardsOnly = true),
        SettingsEntry("Card design", SettingsPage.Appearance, listOf("card design", "card face", "banner", "ledger", "tinted", "classic", "cards", "accounts", "style", "layout", "wallet"), appearance = AppearanceSection.Layouts),
        SettingsEntry("Bank logo style", SettingsPage.Appearance, listOf("logo", "brand", "icon", "compact", "full", "bank", "wallet"), appearance = AppearanceSection.CategoryIcons),
        SettingsEntry("Hero weather", SettingsPage.Appearance, listOf("weather", "hero", "animation", "rain", "snow", "sun", "heat", "home", "month card", "overcast", "motion", "effects"), appearance = AppearanceSection.Effects),
        SettingsEntry("Card tilt", SettingsPage.Appearance, listOf("tilt", "motion", "gyroscope", "sensor", "parallax", "animation", "accounts", "cards"), appearance = AppearanceSection.Effects),
        SettingsEntry("Footer blur", SettingsPage.Appearance, listOf("footer", "blur", "dock", "bottom bar", "fade", "frosted", "glass", "navigation", "progressive"), appearance = AppearanceSection.Effects),

        // Widgets
        SettingsEntry("Home-screen widgets", SettingsPage.Widgets, listOf("widget", "widgets", "home screen", "launcher", "preview", "pill", "pills", "clock", "recent", "quick add")),
        SettingsEntry("Add a widget to the home screen", SettingsPage.Widgets, listOf("add widget", "add to home screen", "put on home screen", "install widget")),
        SettingsEntry("Cookie clock widgets", SettingsPage.Widgets, listOf("cookie", "clock", "analog", "analogue", "digital", "numerals", "watch dial")),

        // Banks & categories
        SettingsEntry("Banks and their logos", SettingsPage.Banks, listOf("bank", "banks", "categories", "category", "labels", "tags", "logo", "logos", "icons", "directory", "list of banks", "find a bank", "sbi", "hdfc", "icici", "axis", "kotak", "gramin", "co-operative", "cooperative", "small finance", "payments bank", "foreign bank", "ifsc")),
        SettingsEntry("Add a bank", SettingsPage.Banks, listOf("add bank", "new bank", "missing bank", "my bank", "custom bank")),

        // Finance
        SettingsEntry("Categories", null, listOf("categories", "labels", "tags"), special = SettingsSpecial.Categories),
        SettingsEntry("People", null, listOf("people", "person", "split", "spending by person", "family", "friends", "who"), special = SettingsSpecial.People),
        SettingsEntry("Currency", SettingsPage.Finance, listOf("currency", "rupee", "inr", "indian", "money", "symbol", "dollar", "euro")),
        SettingsEntry("Default account", SettingsPage.Finance, listOf("default account", "preferred account")),
        SettingsEntry(AMOUNT_KEYPAD_TITLE, SettingsPage.Finance, listOf("keypad", "keyboard", "number pad", "amount", "calculator", "sum", "add up", "plus", "minus", "multiply", "divide", "typing")),
        SettingsEntry("Swipe actions", SettingsPage.Finance, listOf("swipe", "edit", "delete", "gesture", "list")),
        SettingsEntry("Ask before a swipe deletes", SettingsPage.Finance, listOf("swipe", "delete", "confirm", "confirmation", "ask", "undo", "remove")),
        SettingsEntry(
            YEAR_START_TITLE,
            SettingsPage.Finance,
            listOf("financial year", "fiscal", "fiscal year", "fy", "april", "january", "calendar year", "tax year", "year start", "year by tag", "yearly review"),
        ),
        SettingsEntry(
            TAGS_TITLE,
            SettingsPage.Finance,
            listOf("tags", "tag", "label", "labels", "tax", "tax-deductible", "tax deductible", "reimbursable", "rename tag", "delete tag", "year by tag"),
        ),

        // Data & backup
        SettingsEntry("Sample data", SettingsPage.Data, listOf("sample data", "dummy data", "test", "mock", "demo")),
        SettingsEntry("Export backup", SettingsPage.Data, listOf("backup", "export", "json", "save")),
        SettingsEntry("Import backup", SettingsPage.Data, listOf("restore", "import", "load", "recover")),
        SettingsEntry("Backup of everything", SettingsPage.Data, listOf("app backup", "everything", "full app backup", "zip", "new phone", "move to a new phone", "backup settings", "export settings", "backup profile", "backup font")),
        SettingsEntry("Restore settings", SettingsPage.Data, listOf("restore settings", "import settings", "restore app backup", "restore everything", "restore profile", "restore font")),
        SettingsEntry("Import a bank statement", SettingsPage.Data, listOf("import", "csv", "bank statement", "statement", "excel", "spreadsheet", "upload transactions", "import transactions", "passbook", "bank file", "transactions file")),
        SettingsEntry("Reminders backup", SettingsPage.Data, listOf("reminders backup", "backup reminders", "export reminders", "restore reminders", "import reminders")),
        SettingsEntry("Automatic backup", SettingsPage.Data, listOf("automatic backup", "auto backup", "autobackup", "back up automatically", "scheduled backup", "schedule", "daily", "weekly", "monthly", "backup folder", "folder", "drive", "google drive", "cloud", "backup password", "locked backup")),
        SettingsEntry("Include ID photos & scans", SettingsPage.Data, listOf("id photos", "id scans", "identity vault", "vault backup", "pdf scans", "documents", "auto backup vault", "automatic backup", "encrypted id")),

        // Wallet
        SettingsEntry("Store cards", SettingsPage.Wallet, listOf("store cards", "don't store cards", "dont store cards", "do not store cards", "delete cards", "delete all cards", "remove cards", "erase cards", "no cards", "save cards", "card vault", "wallet cards", "accounts only")),
        SettingsEntry("Save CVV", SettingsPage.Wallet, listOf("cvv", "save cvv", "cvc", "security code", "don't save cvv", "dont save cvv", "do not store cvv", "delete cvv", "remove cvv", "card security code", "optional cvv"), cardsOnly = true),
        SettingsEntry(KEYBOARD_CARD_FILL_TITLE, SettingsPage.Wallet, listOf("scan card", "keyboard scan", "autofill", "auto fill", "autofill with google", "keyboard", "fill card", "saved card", "google pay card", "card scanner"), cardsOnly = true),
        // About a credit card account's own balance and limit, so no `cardsOnly`: it is there with Store cards off too.
        SettingsEntry(CARD_LIMIT_WARNING_TITLE, SettingsPage.Wallet, listOf("card limit", "credit limit", "limit warning", "limit used", "over limit", "over the limit", "utilisation", "utilization", "credit utilisation", "credit utilization", "30%", "30 percent", "credit score", "cibil", "credit card", "warn", "alert", "notify", "notification")),
        SettingsEntry("Card number on account", SettingsPage.Wallet, listOf("card number on account", "account card number", "card number", "first 6 digits", "last 4 digits", "bin", "paid from", "receipts", "match receipts", "recognise card", "recognize card")),
        SettingsEntry("Export and import cards", SettingsPage.Wallet, listOf("export cards", "import cards", "card backup", "backup cards", "move cards", "transfer cards", "password"), cardsOnly = true),
        SettingsEntry("Card actions style", SettingsPage.Wallet, listOf("buttons", "menu", "context menu", "actions"), cardsOnly = true),
        SettingsEntry("NFC tag reveal gate", SettingsPage.Security, listOf("nfc", "tap to reveal", "card number", "security", "registered tag", "only my tag", "my tag", "register tag"), cardsOnly = true),
        SettingsEntry("Clear copied card details after", SettingsPage.Wallet, listOf("clipboard", "copy", "clear", "timeout", "seconds", "security", "cvv"), cardsOnly = true),

        // Notifications
        SettingsEntry("Notifications", SettingsPage.Notifications, listOf("notifications", "notify", "alerts", "alert", "mute", "silence", "reminder alerts", "card expiry")),
        SettingsEntry("Floating reminders", SettingsPage.Notifications, listOf("floating", "overlay", "over other apps", "display over other apps", "draw over", "popup", "pop-up", "card", "samsung reminder", "samsung", "reminder card")),
        SettingsEntry("Full-screen reminder alerts", SettingsPage.Notifications, listOf("full screen", "full-screen", "lock screen", "locked", "alarm", "wake", "screen off", "full screen intent")),
        SettingsEntry("Reminders on time", SettingsPage.Notifications, listOf("exact alarm", "exact alarms", "alarms and reminders", "late", "on time", "battery", "battery optimisation", "battery optimization", "restricted", "background", "doze", "not arriving", "missing reminders")),

        // Availability
        SettingsEntry("NFC card exchange schedule", SettingsPage.Availability, listOf("nfc", "schedule", "hours", "time window", "availability", "when")),

        // Security
        SettingsEntry("Biometric lock", SettingsPage.Security, listOf("fingerprint", "face", "biometric", "pin", "gate")),
        SettingsEntry("Lock scope", SettingsPage.Security, listOf("wallet only", "entire app", "scope")),
        SettingsEntry("Auto-lock timeout", SettingsPage.Security, listOf("immediate", "timeout", "delay", "grace period")),

        // System
        SettingsEntry("Reset all settings", null, listOf("defaults", "reset", "clear preferences"), special = SettingsSpecial.Reset),
        SettingsEntry("Check for updates", null, listOf("update", "upgrade", "new version", "latest", "download", "install", "apk", "release", "github", "automatic"), special = SettingsSpecial.Updates),
        SettingsEntry("What's new & changelog", null, listOf("what's new", "whats new", "changelog", "change log", "release notes", "version history", "latest changes", "new features", "version"), special = SettingsSpecial.Updates),
        SettingsEntry("Automatic updates", SettingsPage.Updates, listOf("automatic updates", "auto update", "automatic checks", "background", "check automatically")),
        SettingsEntry("How often to check for updates", SettingsPage.Updates, listOf("how often", "frequency", "interval", "update schedule", "daily", "weekly", "twice a day", "once a day", "every 3 days", "once a week")),
        SettingsEntry("Update check time", SettingsPage.Updates, listOf("check time", "set time", "at a set time", "time of day", "when to check", "any time", "update time")),
        SettingsEntry("Check when NormPix opens", SettingsPage.Updates, listOf("check when opened", "check on open", "check at launch", "when i open", "open the app", "launch", "startup")),
        SettingsEntry("Delete downloaded APK files", SettingsPage.Updates, listOf("apk", "delete apk", "leftover", "installer file", "downloads", "browser", "clean up", "storage", "update file")),
        SettingsEntry(
            "Welcome tour",
            null,
            listOf("welcome", "tour", "onboarding", "intro", "introduction", "retake", "replay", "again", "walkthrough", "get started", "first run", "setup"),
            special = SettingsSpecial.WelcomeTour,
        ),
        SettingsEntry(
            "About NormPix",
            null,
            listOf("about", "guide", "help", "how to", "how it works", "tips", "tutorial", "features", "licenses", "licences", "credits", "version", "privacy", "github", "source code", "repository", "releases"),
            special = SettingsSpecial.About,
        ),
    )

    /** The settings matching [query]; with [cardsEnabled] false (Store cards off) the ones about saved cards are left out. */
    fun search(query: String, cardsEnabled: Boolean = true): List<SettingsEntry> {
        val q = query.trim().lowercase()
        if (q.isEmpty()) return emptyList()
        return entries.filter { entry ->
            (cardsEnabled || !entry.cardsOnly) && (
                entry.title.lowercase().contains(q) ||
                    entry.keywords.any { it.contains(q) } ||
                    (entry.page?.name?.lowercase()?.contains(q) == true) ||
                    (entry.appearance?.title?.lowercase()?.contains(q) == true)
                )
        }
    }

    fun iconFor(page: SettingsPage?): ImageVector = when (page) {
        SettingsPage.Appearance -> Icons.Outlined.Palette
        SettingsPage.Widgets -> Icons.Outlined.Widgets
        SettingsPage.Finance -> Icons.Outlined.Payments
        SettingsPage.Banks -> Icons.Outlined.AccountBalance
        SettingsPage.Data -> Icons.Outlined.Storage
        SettingsPage.Wallet -> AppIcons.Wallet
        SettingsPage.Availability -> Icons.Outlined.Schedule
        SettingsPage.Notifications -> Icons.Outlined.Notifications
        SettingsPage.Updates -> Icons.Outlined.Update
        SettingsPage.Security -> Icons.Outlined.Security
        null -> Icons.Outlined.Tune
    }

    fun iconFor(special: SettingsSpecial?): ImageVector = when (special) {
        SettingsSpecial.Profile -> Icons.Outlined.AccountCircle
        SettingsSpecial.Categories -> Icons.Outlined.Payments
        SettingsSpecial.People -> Icons.Outlined.Groups
        SettingsSpecial.Reset -> Icons.Outlined.DeleteOutline
        SettingsSpecial.Updates -> Icons.Outlined.SystemUpdate
        SettingsSpecial.About -> Icons.Outlined.Info
        SettingsSpecial.WelcomeTour -> Icons.Outlined.Celebration
        null -> Icons.Outlined.Tune
    }
}

class SettingsActivator(val activate: (SettingsEntry) -> Unit)

/**
 * Activates a selected settings catalog entry.
 */
@Composable
fun rememberSettingsActivator(): SettingsActivator {
    val navigator = LocalNavigator.current
    val system = rememberSettingsSystemActions()
    val preferences = LocalAppContainer.current.preferences

    return remember(navigator, system, preferences) {
        SettingsActivator { entry ->
            when {
                entry.appearance != null -> navigator.openAppearance(entry.appearance)
                entry.page != null -> navigator.openSettings(entry.page)
                entry.special == SettingsSpecial.Profile -> navigator.openProfile()
                entry.special == SettingsSpecial.Categories -> navigator.openCategories()
                entry.special == SettingsSpecial.People -> navigator.openPeople()
                entry.special == SettingsSpecial.Reset -> system.resetSettings()
                entry.special == SettingsSpecial.Updates -> system.checkForUpdates()
                entry.special == SettingsSpecial.About -> navigator.openAbout()
                entry.special == SettingsSpecial.WelcomeTour -> preferences.startOnboarding()
                else -> navigator.openSettings()
            }
        }
    }
}

/** \"Reset settings\" and \"Check for updates\", shared by the Settings page and search. */
class SettingsSystemActions(
    val resetSettings: () -> Unit,
    val checkForUpdates: () -> Unit,
)

@Composable
fun rememberSettingsSystemActions(): SettingsSystemActions {
    val container = LocalAppContainer.current
    val navigator = LocalNavigator.current
    val overlays = LocalOverlays.current
    val snackbars = LocalSnackbars.current
    val scope = LocalAppScope.current
    val appContext = LocalContext.current.applicationContext

    fun resetSettings() {
        scope.launch {
            val confirmed = overlays.confirm(
                title = "Reset all settings?",
                message = "Your preferences will return to defaults. Your finance data, cards and reminders are not touched.",
                confirmLabel = "Reset",
            )
            if (!confirmed) return@launch
            container.preferences.resetToDefaults()
            // The font file the user picked goes with the setting that named it.
            withContext(Dispatchers.IO) { CustomFont.delete(appContext) }
            snackbars.show("Settings reset to defaults")
        }
    }

    /**
     * The update page: it asks GitHub (unless an update is already found) and shows where updating stands - an update to
     * download in the browser, or up to date - with the changelog under it.
     */
    fun checkForUpdates() {
        if (container.updates == null) return
        navigator.openUpdates()
    }

    return remember(container, navigator, overlays, snackbars, scope, appContext) {
        SettingsSystemActions(::resetSettings, ::checkForUpdates)
    }
}
