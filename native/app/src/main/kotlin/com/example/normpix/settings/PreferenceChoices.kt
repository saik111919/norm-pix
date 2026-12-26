package com.example.normpix.settings

import androidx.compose.ui.graphics.Color
import com.materialkolor.PaletteStyle

/**
 * The typeface the interface is set in: the phone's own, the bundled variable GS Flex (Google Sans Flex, SIL OFL), or a font
 * file the user picked ([Custom]; its copy and name are kept by `CustomFont` and [AppPrefsState.customFontName]). Not to be
 * mixed up with [AppPrefsState.customFont], which is GS Flex set by hand.
 */
enum class InterfaceFont(val label: String, val description: String) {
    GsFlex("GS Flex", "A variable font with adjustable weight, width and roundness"),
    Nunito("Nunito", "A friendly, rounded sans serif"),
    System("System", "Your phone's own font"),
    Custom("Your font", "A .ttf or .otf file from your phone"),
}

/**
 * GS Flex styles: how heavy, how wide and how round the letters are. [weightShift] moves every text style's weight by that
 * much (so headings stay heavier than body text), [width] is the font's width axis (100 is as designed) and [roundness] its
 * ROND axis (0 sharp, 100 fully rounded). [Standard] is the font as designed.
 */
enum class FontPreset(val label: String, val weightShift: Int, val width: Int, val roundness: Int) {
    Standard("Standard", weightShift = 0, width = 100, roundness = 0),
    Zenith("Zenith", weightShift = -50, width = 112, roundness = 0),
    Neo("Neo", weightShift = 50, width = 88, roundness = 0),
    Impact("Impact", weightShift = 250, width = 104, roundness = 0),
    Airy("Airy", weightShift = -100, width = 106, roundness = 100),
}

/** The ranges the custom GS Flex controls allow (see [AppPrefsState.fontWeightShift] and the rest). */
object FontAxes {
    val WEIGHT_SHIFT = -300..300
    val WIDTH = 75..125
    val ROUNDNESS = 0..100
}

/** Light, dark, or follow the system. */
enum class ThemeMode(val label: String) {
    System("Follow system"),
    Light("Light"),
    Dark("Dark"),
}

/** Source of the color palette: the device's wallpaper-derived colors, or a curated [AccentColor]. */
enum class ColorSource { System, Custom }

/**
 * Dynamic Monet palette style derived from the device's wallpaper (Android 12+).
 */
enum class WallpaperPalette(val label: String, val style: PaletteStyle) {
    TonalSpot("Wallpaper", PaletteStyle.TonalSpot),
    Neutral("Neutral", PaletteStyle.Neutral),
    Vibrant("Vibrant", PaletteStyle.Vibrant),
    Expressive("Expressive", PaletteStyle.Expressive),
    FruitSalad("Fruit salad", PaletteStyle.FruitSalad),
}

/**
 * How the app moves between places: pushed pages, tabs, a screen's sections, and the back gesture's preview all follow
 * the one chosen. [LinuxWindow] is the default.
 */
enum class PageAnimationType(val label: String, val description: String) {
    LinuxWindow("Linux window", "Pages open like a desktop window: a thin strip at the bottom that expands upward, then sinks back into it, quicker"),
    System("System default", "Native Android transition with predictive back preview"),
    SlideHorizontal("Slide", "New pages slide in from the side"),
    FadeThrough("Fade through", "Pages fade and scale gently into place"),
    SharedAxis("Shared axis", "Pages glide a short distance while crossfading"),
    ScaleAndFade("Scale and fade", "Pages grow into place as they fade in"),
}

/**
 * What the back gesture shows as it is dragged, everywhere it goes back - a tab, a pushed page, a sheet (owner, 2026-11-11: "not
 * consistent throughout the app ... include multiple options"). [System], the default since 2026-11-14 (owner: "the predictive back
 * follows the system back gesture for better feel"), is Android's own back preview, following the finger as it moves; a phone that
 * chose another style keeps it. [PageStyle] (the default before) closes the page the way the page style closes it; the others close
 * it one fixed way, whatever the pages use. Stored by name.
 */
enum class BackGestureStyle(val label: String, val description: String) {
    System("Android", "Follows your finger the way Android's own back does: what you leave shrinks towards your finger over what you go back to, and leaves when you let go"),
    PageStyle("Match pages", "What you leave closes under your finger the way your page style closes it"),
    Shrink("Shrink", "It shrinks a little and drifts towards your finger as it fades, like Android's own back preview"),
    Slide("Slide", "It slides off to the side with your finger"),
    Fade("Fade", "It fades away where it is"),
    ;

    /**
     * The page style whose way of closing a gesture in this style plays: the pages' own ([pages]), or the one it names. [System] draws
     * Android's own preview instead ([isAndroid]); the type it names is only what stands in for it where a page style is asked for.
     */
    fun animation(pages: PageAnimationType): PageAnimationType = when (this) {
        System -> PageAnimationType.System
        PageStyle -> pages
        Shrink -> PageAnimationType.System
        Slide -> PageAnimationType.SlideHorizontal
        Fade -> PageAnimationType.FadeThrough
    }

    /** Whether this is Android's own back preview, which follows the finger as it is (not the start of a page style's close). */
    val isAndroid: Boolean get() = this == System
}

/**
 * How long a back gesture's close takes from start to end ([ms]): the finger plays the first of it, and letting go plays the rest in
 * what is left of this time (owner, 2026-11-11: "improving the timing, it is fast" - it finished in 160 ms, or at once).
 */
enum class BackGestureSpeed(val label: String, val description: String, val ms: Int) {
    Relaxed("Relaxed", "Takes its time once you let go", 560),
    Standard("Standard", "Unhurried, without making you wait", 420),
    Brisk("Brisk", "Finishes quickly", 300),
}

/**
 * How bottom sheets and decisions (the confirm sheets) open and close - chosen apart from the [PageAnimationType], which
 * moves pages. They are the same surface, so every sheet and every decision follows the one chosen. With animations turned
 * off in system settings none of them adds any motion of its own.
 */
enum class SheetAnimationType(val label: String, val description: String) {
    Window("Window", "Grows out of the bottom edge as it rises, and shrinks back into it as it goes"),
    LinuxWindow(
        "Linux window",
        "Opens like a desktop window: a thin strip at the bottom that expands upward, then sinks back into it as it closes",
    ),
    Slide("Slide", "The standard bottom sheet: it slides up from the bottom edge"),
    Fade("Fade", "Stays where it rests and fades in, then fades out as it goes"),
    Scale("Scale", "Stays where it rests and grows from its bottom edge as it fades in, then shrinks back as it goes"),
    ;

    companion object {
        /**
         * The style sheets have when none was ever picked: what they showed before they had a setting of their own - the window
         * style with the Linux window pages, the plain sheet with any other.
         */
        fun defaultFor(pages: PageAnimationType): SheetAnimationType =
            if (pages == PageAnimationType.LinuxWindow) Window else Slide
    }
}

/**
 * What a cold start shows once Android's own launch screen has gone (after the way DropSauce's intro plays out - its timings, not its
 * code). [Cookie] is the default; the name written out is how it was before and stays as a choice. With animations turned off in
 * system settings neither plays.
 */
enum class LaunchAnimation(val label: String, val description: String) {
    Cookie("Cookie", "A cookie spins in around the app's mark, then opens like a window onto the app"),
    Name("Name", "The app's name written out letter by letter, then fading into the app"),
}

/**
 * How the dock shows which tab is open as you change tabs. [Glide] is the default; the pill that fades out of one tab as
 * another fades in is how it was before and stays as a choice. With animations turned off in system settings it changes at once.
 */
enum class DockSelectionStyle(val label: String, val description: String) {
    Glide("Glide", "One pill travels from the tab you leave to the tab you open, stretching a little as it goes"),
    Fade("Fade in place", "The pill of the tab you leave fades out as the pill of the tab you open fades in"),
}

/** Style and placement of a page's back button - and, in the floating style, of its whole header. [TopFloatingCircle] is the default. */
enum class BackButtonStyle(val label: String, val description: String) {
    BottomDock("Bottom dock", "Floating pill at the bottom of sub-pages"),
    TopFloatingCircle("Top floating circle", "Glass circles and pills float over the top of every page, in place of the app bar"),
    StandardTopBar("Standard top bar", "Inline navigation arrow in the top app bar"),
}

/** How progress is drawn: bars that fill and a loader for waits (Material 3 Expressive, or the classic straight look). */
enum class ProgressStyle(val label: String, val description: String) {
    Wavy("Wavy", "Bars that fill with a moving wave, and a loader that morphs between shapes"),
    Flat("Flat", "Straight bars, and a round spinner for waits"),
}

/**
 * Which drawings the interface icons are (Settings > Appearance > Icons): [Material], the icons the app has always had, or
 * [Lucide], the same icons drawn as Lucide's thin, even strokes (`ui/components/LucideIcons.kt`). Material is the default and the
 * choice is the user's: both stay, and neither changes a category's or a bank's own picture.
 */
enum class IconStyle(val label: String, val description: String) {
    Material("Material", "The rounded Material icons the app has always used"),
    Lucide("Lucide", "Thin, even strokes with round ends, the same icons drawn lighter"),
}

/**
 * How the month a page shows is switched (Home's history, Plans, Insights, People): [Track] is the one tonal track the tabs above
 * share, [Split] the earlier look of separate tonal buttons in the split-button family. [Track] is the default; the choice is
 * the user's, and both stay.
 */
enum class MonthControlStyle(val label: String, val description: String) {
    Track("Track", "One tonal track like the tabs above it: a step back, the month on a filled pill, a step forward"),
    Split("Split buttons", "The earlier look: the steps and the month as separate tonal buttons, their inner corners opening under a finger"),
}

/** How wallet cards expose their reveal/edit/delete controls. */
enum class WalletCardActionStyle(val label: String, val description: String) {
    Bar("Buttons under each card", "Reveal, edit, and delete sit in a row under every card"),
    Swipe("Swipe to reveal", "Swipe a card from right to left to show its actions"),
}

/** Which actions a swipe on a transaction row reveals. */
enum class TransactionSwipeActions(val label: String, val edit: Boolean, val delete: Boolean) {
    EditAndDelete("Edit and delete", edit = true, delete = true),
    EditOnly("Edit only", edit = true, delete = false),
    DeleteOnly("Delete only", edit = false, delete = true),
}

/**
 * What comes up to type an amount (Settings > Finance > Typing an amount; owner, 2026-11-18: "APP's own keyboard system instead of
 * external, user can able to change which one appears"): the app's own keypad under the amount, with the calculator's signs on it,
 * or the phone's keyboard app. Only the amount: payee and notes always use the phone's keyboard. The names are stored, so they never
 * change.
 */
enum class AmountKeypad(val label: String, val description: String) {
    App("NormPix keypad", "Digits and + − × ÷ under the amount, in the app's own style"),
    Phone("Phone keyboard", "Your keyboard app's number pad, as in other apps"),
}

/** Which artwork represents a bank on the wallet card face: the full wordmark, or a compact square symbol. */
enum class BankIconStyle(val label: String, val description: String) {
    Full("Full logo", "The bank's full wordmark on each card"),
    Compact("Compact symbol", "A smaller, icon-only bank symbol"),
}

/** Where biometric locking is enforced. */
enum class AppLockScope(val label: String, val description: String) {
    WalletOnly("Wallet only", "Require biometric unlock only when viewing Wallet"),
    EntireApp("Entire app", "Require biometric unlock to open NormPix"),
}

/** Inactivity or tab-switch timeout after which the app/wallet re-locks. */
enum class AppLockTimeout(val label: String, val description: String, val millis: Long?) {
    Immediate("Immediately on tab change", "Re-locks immediately whenever you switch tabs or leave", 0),
    Seconds30("After 30 seconds", "Stays unlocked for 30 seconds after switching away", 30_000),
    Minute1("After 1 minute", "Stays unlocked for 1 minute after switching away", 60_000),
    Minute5("After 5 minutes", "Stays unlocked for 5 minutes after switching away", 300_000),
    Session("When app is closed", "Stays unlocked until the app is closed", null),
}

/**
 * How long a copied card detail stays on the clipboard before NormPix clears it. [seconds] is 0 for [Never];
 * [spoken] finishes the sentence "Clears from the clipboard in ...".
 */
enum class ClipboardTimeout(val seconds: Int, val label: String, val description: String, val spoken: String) {
    Sec10(10, "10 seconds", "The default", "10 seconds"),
    Sec30(30, "30 seconds", "Clears after half a minute", "30 seconds"),
    Min1(60, "1 minute", "Clears after a minute", "1 minute"),
    Min5(300, "5 minutes", "Clears after five minutes", "5 minutes"),
    Never(0, "Never", "Copied details stay until you copy something else", ""),
    ;

    val clears: Boolean get() = seconds > 0
}

/**
 * Curated seed colors used when [ColorSource.Custom] is selected. The final
 * palette is generated from the seed (see `AppTheme`), so these are starting
 * hues, not literal UI colors. [Volt] is the default: what the app wears with
 * wallpaper colors off (or unavailable) until the user picks another. [Volt] and [Pure] are drawn by hand.
 */
enum class AccentColor(val seed: Color, val label: String) {
    Green(Color(0xFF16A34A), "Emerald"),
    Blue(Color(0xFF2563EB), "Ocean"),
    Purple(Color(0xFF7C3AED), "Royal"),
    Red(Color(0xFFDC2626), "Coral"),
    Orange(Color(0xFFD97706), "Amber"),

    /** Lime on near-black green. Its palette is drawn by hand (see `AppTheme.voltScheme`), not generated from the seed. */
    Volt(Color(0xFFAFE22D), "Volt"),

    /**
     * Black and white and nothing between but greys: pure white pages with black ink in light, pure black pages with white ink in
     * dark. Drawn by hand like [Volt] (see `AppTheme.pureScheme`); it follows the Theme choice (light, dark, or the system's) like
     * every other color does.
     */
    Pure(Color(0xFF000000), "Pure"),
}

/** How Home shows the month's biggest spending categories. */
enum class TopSpendingLayout(val label: String, val description: String) {
    Stack("Stacked cards", "The biggest in front, the others tucked behind it. Swipe to bring the next one forward, hold to spread them out"),
    Carousel("Carousel", "The biggest in the middle, the next ones turned away either side. Swipe across to change category; what it came to is underneath"),
}

/** How Insights shows where the month's money went, category by category. */
enum class InsightsCategoriesLayout(val label: String, val description: String) {
    List("Ranked list", "Every category as a row with its share, the biggest first. Tap one to see its transactions"),
    Carousel("Carousel", "One category in the middle, the next ones turned away either side. Swipe across to change category; its share, comparison and budget are underneath"),
}

/** How the Wallet lays out the accounts. */
enum class AccountsLayout(val label: String, val description: String) {
    Stack("Stacked cards", "One account in front as a card, the others tucked behind it. Swipe to bring the next one forward, hold to spread them out"),
    Cards("Card list", "Every account as a card, one under another"),
    Rows("Compact list", "One line for each account: bank, kind and balance"),
    Carousel("Carousel", "One account in the middle, the next ones turned away either side. Swipe across to change account; what it holds is underneath"),
}

/** How the Wallet lays out the saved cards. */
enum class CardsLayout(val label: String, val description: String) {
    Stack("Stacked cards", "Filed one behind another: each card behind shows its strip with its last digits, the front one in full. Tap a strip to bring that card forward"),
    Cards("Card list", "Every card in full, one under another, with its own actions"),
    Rows("Compact list", "One line for each card: bank, kind and expiry. Tap one to open it"),
    Carousel("Carousel", "One card in the middle, the next ones peeking in from the sides. Swipe across to change card; its details and buttons are underneath, whichever Card actions style is chosen"),
}

/** Visual design of saved cards and account cards across the app. */
enum class CardDesign(val label: String, val description: String) {
    Classic("Classic", "The printed bank card look, with brand colors, embossed numbers, and glossy highlights"),
    Banner("Banner", "Panels like the bill banners: the name and number on top, the details in two small panels under it"),
    Ledger("Ledger", "A flat, quiet surface with a thin outline and big, easy numbers"),
    Tinted("Tinted", "Subtle single-tone tint seeded from the bank's brand color, with an outlined chip"),
}

/**
 * How the app's built-in category icons are drawn: as 3D pictures, as the phone's own emoji, or as the outlined Material
 * icons. A brand is shown by its logo in the first two. A category the user gave an emoji of their own shows that emoji in
 * every style (in 3D where the app has a picture of it). Stored by name: "Emoji" and "Outline" are what earlier versions saved.
 */
enum class CategoryIconStyle(val label: String, val description: String) {
    ThreeD("3D", "Rich 3D pictures, and each brand's own logo: a pizza for Pizza, the Swiggy logo for Swiggy"),
    Emoji("Emoji", "Your phone's own colourful emoji, with brand logos"),
    Outline("Outline", "Simple single-colour icons that take the category's colour"),
}

/**
 * The shape behind a category's (or a person's) icon wherever an avatar shows. [cornerPercent] is how much of the avatar's size
 * each corner takes: 50 is a circle. [None] has no shape behind the icon, which is drawn larger instead; a brand's logo, which
 * is a full-bleed square, is still clipped (to rounded corners) so it never shows its white edges.
 */
enum class CategoryIconShape(val label: String, val description: String, val cornerPercent: Int) {
    Circle("Circle", "A round disc behind each icon", 50),
    Rounded("Rounded", "A soft rounded square, like an app icon", 30),
    Square("Square", "A square tile with just-softened corners", 12),
    None("No background", "Just the icon, drawn larger, with nothing behind it", 22),
}

/** Where the round account button at the top of every tab leads. */
enum class AccountButtonTarget(val label: String, val description: String) {
    Profile("Profile", "Your name and picture, with the way on to Settings"),
    Settings("Settings", "Straight to Settings"),
}

/**
 * What an earlier version did with an update its automatic check found on its own: say so ([Notify]), download it ([Download]) or
 * install it ([Install]). Updates now go through the user's browser (Download update), so the automatic check only ever says an
 * update is out: every value is read as [Notify]. The choice stays stored under its key (a stored key is never renamed or
 * dropped) and is read back, but no screen offers it and nothing acts on it.
 */
enum class BackgroundUpdates { Notify, Download, Install }

/**
 * How often NormPix looks for an update by itself (Settings > Automatic updates > How often): in the background, and when it
 * is opened. [intervalMs] is the wait between two checks, [short] the word the Settings summary uses.
 */
enum class UpdateCheckEvery(val label: String, val intervalMs: Long, val short: String) {
    TwiceADay("Twice a day", 12L * 60 * 60 * 1000, "Twice daily"),
    OnceADay("Once a day", 24L * 60 * 60 * 1000, "Daily"),
    EveryThreeDays("Every 3 days", 3L * 24 * 60 * 60 * 1000, "Every 3 days"),
    OnceAWeek("Once a week", 7L * 24 * 60 * 60 * 1000, "Weekly"),
}

/** When the background check runs: whenever Android finds fit, as it always has, or around a time of day the user sets. */
enum class UpdateCheckWhen(val label: String, val description: String) {
    AnyTime("Any time", "Android picks a quiet moment"),
    AtSetTime("At a set time", "Around a time you choose"),
}

/** The time of day a check at a set time is made around until the user picks another: 9:00 PM, as minutes since midnight. */
const val DEFAULT_UPDATE_CHECK_MINUTE = 21 * 60

/** How often an automatic backup is made (Settings > Data & backup > Automatic backup): weekly until the user picks another. */
enum class AutoBackupEvery(val label: String, val description: String, val intervalMs: Long) {
    Daily("Daily", "Every day", 24L * 60 * 60 * 1000),
    Weekly("Weekly", "Every week", 7L * 24 * 60 * 60 * 1000),
    Monthly("Monthly", "Every 30 days", 30L * 24 * 60 * 60 * 1000),
}

/**
 * How much of a credit card's limit may be used before NormPix says so (Settings > Wallet & Cards > Card limit warning): a card at
 * or past [percent] of its limit gets a notification, and one that is paid back under it loses the notification at once. Lenders
 * look at how much of a limit is used, and keeping a card under 30% is the usual advice, so that is where it starts (owner,
 * 2026-11-14). The names are what is stored, so they never change.
 */
enum class CardLimitWarning(val label: String, val description: String, val percent: Int) {
    Off("Off", "No warnings about how much of a card's limit is used", 0),
    At30("30%", "The usual advice: keep a card under 30% of its limit", 30),
    At50("50%", "When half of a card's limit is used", 50),
    At75("75%", "When three-quarters of a card's limit is used", 75),
    At90("90%", "Only when a card's limit is nearly all used", 90),
    ;

    /** Whether any card is warned about. */
    val on: Boolean get() = percent > 0
}

/**
 * Where the year starts for the yearly review by tag (Settings > Finance > Year starts in): April, as India's financial year does
 * (April to March), until the user picks January (the calendar year). The names are what is stored, so they never change.
 */
enum class YearStart(val label: String, val description: String, val month: java.time.Month) {
    April("April", "India's financial year, April to March", java.time.Month.APRIL),
    January("January", "The calendar year, January to December", java.time.Month.JANUARY),
}

/** The longest name the profile keeps: enough for a full name, short enough for a header. */
const val MAX_PROFILE_NAME = 40

/** The longest file name kept for the user's own font: more than any real file has, so only an odd one is cut. */
const val MAX_CUSTOM_FONT_NAME = 80
