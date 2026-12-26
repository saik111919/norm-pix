package com.example.normpix.navigation

import com.example.normpix.widgets.ReceiveWidgetRequests
import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.activity.compose.LocalActivity
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.runtime.DisposableEffect
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.clearAndSetSemantics
import com.example.normpix.reminders.ReminderAlertScreen
import com.example.normpix.settings.AccentColor
import com.example.normpix.settings.AppPreferences
import com.example.normpix.settings.CategoryIconShape
import com.example.normpix.settings.ColorSource
import com.example.normpix.settings.FontShape
import com.example.normpix.settings.IconStyle
import com.example.normpix.settings.InterfaceFont
import com.example.normpix.settings.LaunchAnimation
import com.example.normpix.settings.ThemeMode
import com.example.normpix.settings.WallpaperPalette
import com.example.normpix.settings.collectPreference
import com.example.normpix.settings.ui.SettingsDetail
import com.example.normpix.settings.ui.SettingsRoute
import com.example.normpix.ui.components.LockGate
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.repeatOnLifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavHostController
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import com.example.normpix.notifications.NotificationBellExtra
import com.example.normpix.notifications.NotificationsPage
import com.example.normpix.notifications.ProvideNotifications
import com.example.normpix.ui.components.LocalTopBarExtras
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.example.normpix.AppContainer
import com.example.normpix.about.GuideTopic
import com.example.normpix.DummyData
import com.example.normpix.finance.domain.DateRange
import com.example.normpix.finance.domain.ForecastEnd
import com.example.normpix.finance.domain.MonthKey
import com.example.normpix.finance.ui.AccountHistoryPage
import com.example.normpix.finance.ui.BudgetHistoryPage
import com.example.normpix.finance.ui.CategoryHistoryPage
import com.example.normpix.finance.ui.FinanceStatus
import com.example.normpix.finance.ui.collectState
import com.example.normpix.finance.ui.BillsCalendarPage
import com.example.normpix.finance.ui.ForecastPage
import com.example.normpix.finance.ui.TagHistoryPage
import com.example.normpix.finance.ui.YearByTagPage
import com.example.normpix.finance.ui.LocalCategoryIconShape
import com.example.normpix.finance.ui.LocalCategoryIconStyle
import com.example.normpix.finance.ui.LocalFinance
import com.example.normpix.finance.ui.LocalReminderLauncher
import com.example.normpix.finance.ui.LocalWalletCards
import com.example.normpix.reminders.rememberReminderFlows
import com.example.normpix.finance.ui.PeoplePage
import com.example.normpix.finance.ui.PersonDetailPage
import com.example.normpix.finance.ui.RepeatingCostsPage
import com.example.normpix.finance.ui.FinanceState
import com.example.normpix.updates.ui.OfferAppUpdates
import com.example.normpix.settings.PageAnimationType
import com.example.normpix.settings.ui.BanksAndCategoriesPage
import com.example.normpix.settings.ui.BanksAndCategoriesTab
import com.example.normpix.settings.ui.LocalSettingsIcons3d
import com.example.normpix.settings.CategoryIconStyle
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.LocalDate
import com.example.normpix.ui.components.AppErrorState
import com.example.normpix.ui.components.AppLoadingState
import com.example.normpix.ui.components.AppOverlays
import com.example.normpix.ui.components.AppSnackbars
import com.example.normpix.ui.components.LocalAppScope
import com.example.normpix.reminders.LocalReminders
import com.example.normpix.ui.components.LocalIconStyle
import com.example.normpix.ui.components.LocalOverlays
import com.example.normpix.ui.components.LocalOverlaysOrNull
import com.example.normpix.ui.components.LocalPermissions
import com.example.normpix.ui.components.SnackbarKind
import com.example.normpix.ui.components.rememberPermissionRequester
import com.example.normpix.ui.components.LocalSnackbars
import com.example.normpix.ui.components.OverlayHost
import com.example.normpix.ui.components.SnackbarOverlay
import com.example.normpix.ui.components.rememberWindowBlurAvailable
import com.example.normpix.ui.components.rememberEasedBlur
import com.example.normpix.ui.components.blurredBy
import com.example.normpix.onboarding.OnboardingTour
import com.example.normpix.ui.theme.AppFont
import com.example.normpix.ui.theme.AppMotion
import com.example.normpix.ui.theme.Appearance
import com.example.normpix.ui.theme.LocalRailCollapsed
import com.example.normpix.ui.theme.LocalSystemReducedMotion
import com.example.normpix.ui.theme.NormPixTheme
import com.example.normpix.ui.theme.isDark
import com.example.normpix.ui.theme.rememberCustomFontFiles
import com.example.normpix.ui.theme.rememberReducedMotion
import com.example.normpix.ui.theme.rememberSystemReducedMotion

/** The value of an optional day argument that was not given. */
private const val NO_DAY = -1L

object Routes {
    const val MAIN = "main"
    const val NOTIFICATIONS = "notifications"
    const val CATEGORIES = "categories"
    const val BUDGET_HISTORY = "budget-history"
    const val REPEATING_COSTS = "repeating-costs"
    const val FORECAST = "forecast"
    const val BILLS_CALENDAR = "bills-calendar"
    const val PEOPLE = "people"
    const val PERSON = "person/{personId}"
    /** [from] and [to] (epoch days, [to] exclusive) are optional: given, the history shows those days instead of the month. */
    const val CATEGORY_HISTORY = "category/{categoryId}/{month}?from={from}&to={to}"
    const val ACCOUNT_HISTORY = "account/{accountId}"
    /** One tag's transactions; [from] and [to] (epoch days, [to] exclusive) are optional: given, those days, else all time. */
    const val TAG_HISTORY = "tag/{tagId}?from={from}&to={to}"
    /** The yearly review by tag. */
    const val YEAR_BY_TAG = "year-by-tag"
    const val SETTINGS = "settings"
    const val SETTINGS_PAGE = "settings/{page}"
    /** One screen of Settings > Appearance, named by an [AppearanceSection]. */
    const val APPEARANCE_SECTION = "appearance/{section}"
    const val PROFILE = "profile"
    const val SEARCH = "search"
    const val REMINDER_ALERT = "reminder/{reminderId}"
    const val UPDATE = "update"
    const val CHANGELOG = "changelog"
    const val ABOUT = "about"

    /** The Feature guide: the About guide's topics, as cards. */
    const val GUIDE_INDEX = "guide"

    /** One topic of the About guide, named by a [GuideTopic]. */
    const val GUIDE = "about/{topic}"

    fun categoryHistory(categoryId: Long, month: MonthKey) = "category/$categoryId/${month.toInt()}"
    fun categoryHistory(categoryId: Long, range: DateRange) =
        "category/$categoryId/${MonthKey.of(range.start).toInt()}" +
            "?from=${range.start.toLocalDate().toEpochDay()}&to=${range.end.toLocalDate().toEpochDay()}"
    fun accountHistory(accountId: Long) = "account/$accountId"
    fun tagHistory(tagId: Long, range: DateRange? = null) =
        "tag/$tagId" + (range?.let { "?from=${it.start.toLocalDate().toEpochDay()}&to=${it.end.toLocalDate().toEpochDay()}" } ?: "")
    fun person(personId: Long) = "person/$personId"
    fun settingsPage(page: SettingsPage) = "settings/${page.name}"
    fun appearanceSection(section: AppearanceSection) = "appearance/${section.name}"
    fun reminderAlert(reminderId: Long) = "reminder/$reminderId"
    fun guide(topic: GuideTopic) = "about/${topic.name}"
}

/**
 * Which top-level tab is showing, which view of Plans & Transactions, and
 * which Plans section; survives process death.
 */
class ShellState(index: Int = 0, section: Int = 0, plansTab: Int = 0, walletTab: Int = 0) {
    var selected by mutableIntStateOf(index)
    var planSection by mutableIntStateOf(section)
    var plansTab by mutableIntStateOf(plansTab)
    var walletTab by mutableIntStateOf(walletTab)

    /** Whether the transaction history shows everything (true) or one month at a time. Kept here so Home's "See all" can set it. */
    var transactionsAllTime by mutableStateOf(false)

    /**
     * How far the forecast looks, as the user last chose: for the session only (it is not saved, so a new start is 30 days again), kept
     * here so leaving the page and coming back finds the choice as it was.
     */
    var forecastEnd by mutableStateOf<ForecastEnd>(ForecastEnd.Days(30))

    /** Whether the forecast counts everyday spending, as the user last left the switch (on to begin with); also for the session only. */
    var forecastEveryday by mutableStateOf(true)

    val destination: AppDestination get() = AppDestination.entries.getOrElse(selected) { AppDestination.Home }
    val section: PlanSection get() = PlanSection.entries.getOrElse(planSection) { PlanSection.Budgets }
    val tab: PlansAndTransactionsTab
        get() = PlansAndTransactionsTab.entries.getOrElse(plansTab) { PlansAndTransactionsTab.Transactions }
    val currentWalletTab: WalletTab
        get() = WalletTab.entries.getOrElse(walletTab) { WalletTab.Money }

    val canStepBackInPlans: Boolean
        get() = destination == AppDestination.PlansAndTransactions && tab == PlansAndTransactionsTab.Plans

    val canStepBackInWallet: Boolean
        get() = destination == AppDestination.Wallet && currentWalletTab == WalletTab.PassesAndIds

    /** The step back takes inside Plans - a section up to Budgets, or Plans to the transaction history - or null where it leaves the tab. */
    val planStep: PlanStep?
        get() = when {
            !canStepBackInPlans -> null
            section != PlanSection.Budgets -> PlanStep.Section
            else -> PlanStep.View
        }

    fun stepBackInPlans(): Boolean {
        if (!canStepBackInPlans) return false
        return if (section != PlanSection.Budgets) {
            planSection = PlanSection.Budgets.ordinal
            true
        } else {
            plansTab = PlansAndTransactionsTab.Transactions.ordinal
            true
        }
    }

    fun stepBackInWallet(): Boolean {
        if (!canStepBackInWallet) return false
        walletTab = WalletTab.Money.ordinal
        return true
    }

    companion object {
        val Saver = listSaver<ShellState, Int>(
            save = { listOf(it.selected, it.planSection, it.plansTab, it.walletTab) },
            restore = { ShellState(it[0], it[1], it.getOrElse(2) { 0 }, it.getOrElse(3) { 0 }) },
        )
    }
}

@Composable
fun rememberShellState(): ShellState = rememberSaveable(saver = ShellState.Saver) { ShellState() }

/**
 * Root of the UI: theme, app-wide services, and the navigation graph. [showSplash] (a cold start) writes the app's name out
 * first ([LaunchSplash]); nothing pops up over it - an update offered, a shared draft, a reminder's alert, the lock's
 * prompt - until it has gone.
 */
/** Narrow slice of preferences that affects [NormPixRoot]; unrelated preference writes (e.g. notifications_seen) skip root recomposition. */
private data class RootPrefs(
    val mode: ThemeMode,
    val colorSource: ColorSource,
    val accent: AccentColor,
    val interfaceFont: InterfaceFont,
    val fontShape: FontShape,
    val customFontRevision: Int,
    val wallpaperPalette: WallpaperPalette,
    val dummyDataEnabled: Boolean,
    val launchAnimation: LaunchAnimation,
    val pageAnimation: PageAnimationType,
    val onboardingDone: Boolean,
)

/** Narrow slice of preferences that affects [ProvideAppEnvironment]. */
private data class EnvPrefs(
    val sheetBlurEnabled: Boolean,
    val pageAnimation: PageAnimationType,
    val categoryIconStyle: CategoryIconStyle,
    val settingsIcons3d: Boolean,
    val categoryIconShape: CategoryIconShape,
    val iconStyle: IconStyle,
    val railCollapsed: Boolean,
)

@Composable
fun NormPixRoot(
    container: AppContainer,
    showSplash: Boolean = false,
    /**
     * What Android's own launch screen (12 and later) is doing: the cookie's intro is played there, from the first moment of the
     * start, and the splash takes over from it; the name's splash starts only once it has gone (see [LaunchScreen]).
     */
    launchScreen: LaunchScreen = LaunchScreen.None,
    onDarkChanged: (Boolean) -> Unit = {},
) {
    val prefs by container.preferences.collectPreference { p ->
        RootPrefs(
            mode = p.mode,
            colorSource = p.colorSource,
            accent = p.accent,
            interfaceFont = p.interfaceFont,
            fontShape = p.fontShape,
            customFontRevision = p.customFontRevision,
            wallpaperPalette = p.wallpaperPalette,
            dummyDataEnabled = p.dummyDataEnabled,
            launchAnimation = p.launchAnimation,
            pageAnimation = p.pageAnimation,
            onboardingDone = p.onboardingDone,
        )
    }
    // Held above the data, so turning Dummy data on or off keeps you on the screen you were on.
    val nav = rememberNavController()
    val shell = rememberShellState()
    val data = rememberDataContainer(container, prefs.dummyDataEnabled)
    KeepRemindersArmed(container)
    val reducedMotion = rememberReducedMotion()
    var splashing by remember { mutableStateOf(showSplash && !reducedMotion) }
    // The app below the splash is first composed once the name is written, not while its letters move: that composition is
    // the heaviest thing a cold start does on the main thread, and a frame lost among the letters shows (see LaunchSplash).
    // The cookie's intro is not drawn here but by Android's launch screen, which nothing the app is busy with can make stutter, so
    // the app composes at once, under it, and that work overlaps the intro instead of waiting behind it.
    var splashWritten by remember {
        mutableStateOf(!splashing || (prefs.launchAnimation == LaunchAnimation.Cookie && launchScreen !is LaunchScreen.None))
    }
    // A launch screen held for the cookie, with no cookie to take over from it (animations off, another splash chosen meanwhile), is let go.
    val heldScreen = launchScreen as? LaunchScreen.Held
    LaunchedEffect(heldScreen, splashing, prefs.launchAnimation) {
        if (heldScreen != null && (!splashing || prefs.launchAnimation != LaunchAnimation.Cookie)) heldScreen.release()
    }
    val splashLeaving = remember { Animatable(0f) }
    // The user's own font file (Settings > Appearance > Interface font), made ready off the main thread; null for any other font.
    val customFont = rememberCustomFontFiles(prefs.interfaceFont, prefs.customFontRevision)
    val appearance = remember(prefs.mode, prefs.colorSource, prefs.accent, prefs.interfaceFont, prefs.fontShape, customFont, prefs.wallpaperPalette) {
        Appearance(
            prefs.mode,
            prefs.colorSource,
            prefs.accent,
            AppFont(prefs.interfaceFont, prefs.fontShape, customFont?.file, customFont?.faces.orEmpty()),
            prefs.wallpaperPalette,
        )
    }
    NormPixTheme(appearance) {
        val dark = MaterialTheme.colorScheme.isDark
        LaunchedEffect(dark) { onDarkChanged(dark) }
        Box(Modifier.fillMaxSize()) {
            Box(
                if (splashing && prefs.launchAnimation == LaunchAnimation.Name) {
                    // Under the name's splash the app waits a little way back, and comes forward as it fades: a window opening.
                    // (The cookie opens the window itself, so the app under it stays whole.)
                    Modifier.fillMaxSize().graphicsLayer {
                        val scale = SPLASH_APP_SCALE + (1f - SPLASH_APP_SCALE) * splashLeaving.value
                        scaleX = scale
                        scaleY = scale
                    }
                } else {
                    Modifier.fillMaxSize()
                },
            ) {
                ProvideAppEnvironment(data) {
                    // Rebuilt for each data set, so no screen keeps reading or writing the other one.
                    key(data) {
                        AppContent(
                            data,
                            nav,
                            shell,
                            prefs.pageAnimation,
                            sampleData = data !== container,
                            splashing = splashing,
                            holdBack = !splashWritten,
                        )
                    }
                    // A new install's welcome tour covers the app, ready beneath it, until it is finished: it fades away onto the app.
                    AnimatedVisibility(
                        visible = !prefs.onboardingDone && !splashing,
                        enter = fadeIn(tween(AppMotion.duration(AppMotion.MEDIUM_MS))),
                        exit = fadeOut(tween(AppMotion.duration(AppMotion.MEDIUM_MS))),
                    ) {
                        OnboardingTour(container.preferences, onFinished = { container.preferences.finishOnboarding() })
                    }
                }
            }
            if (splashing) {
                // Only observe loading readiness while the splash is up so ledger mutations never recompose NormPixRoot.
                val ready by data.finance.collectState { it.status != FinanceStatus.Loading }
                when (prefs.launchAnimation) {
                    LaunchAnimation.Cookie -> CookieSplash(
                        ready = ready,
                        onFinished = { splashing = false },
                        onWritten = { splashWritten = true },
                        launchScreen = launchScreen,
                    )
                    LaunchAnimation.Name -> LaunchSplash(
                        ready = ready,
                        leaving = splashLeaving,
                        onFinished = { splashing = false },
                        onWritten = { splashWritten = true },
                        systemSplashGone = launchScreen !is LaunchScreen.Pending,
                    )
                }
            }
        }
    }
}

/**
 * The data the screens use: the user's own [real] container or, while Sample
 * data is on, a fresh in-memory sample set (see [DummyData]).
 * Retains the current container while the in-memory sample set is created in the background,
 * eliminating blank loading screens when toggling.
 */
@Composable
private fun rememberDataContainer(real: AppContainer, dummy: Boolean): AppContainer {
    val context = LocalContext.current
    var activeContainer by remember { mutableStateOf(real) }
    var activeDummy by remember { mutableStateOf<DummyData?>(null) }

    LaunchedEffect(dummy, real) {
        if (!dummy) {
            val old = activeDummy
            activeDummy = null
            activeContainer = real
            old?.close()
        } else {
            val opened = DummyData.open(context, real)
            activeDummy?.close()
            activeDummy = opened
            activeContainer = opened.container
        }
    }

    DisposableEffect(Unit) {
        onDispose {
            activeDummy?.close()
        }
    }
    return activeContainer
}

/**
 * The user's reminders load at launch, and alarms the OS dropped (update,
 * force-stop) or whose exact-alarm access changed are re-registered whenever
 * the app comes to the foreground - also while Dummy data is shown.
 */
@Composable
private fun KeepRemindersArmed(container: AppContainer) {
    val scope = rememberCoroutineScope()
    // Loading waits on the database, which answers off the main thread; re-registering the alarms does not - it is a call to
    // the system for each reminder, which has no business among the frames of the splash (or of the first screen).
    LaunchedEffect(container.reminders) {
        runCatching {
            container.reminders.load()
            withContext(Dispatchers.Default) { container.reminders.rearmAll() }
        }
    }
    LifecycleEventEffect(Lifecycle.Event.ON_START) {
        scope.launch(Dispatchers.Default) { runCatching { container.reminders.rearmAll() } }
    }
}

val LocalAppContainer = staticCompositionLocalOf<AppContainer> { error("No AppContainer provided") }
val LocalAppPreferences = staticCompositionLocalOf<AppPreferences?> { null }

/** The app-wide services every screen may use. */
@Composable
fun ProvideAppEnvironment(container: AppContainer, content: @Composable () -> Unit) {
    // App-wide flows outlive any one screen. A supervisor scope, so one failed
    // flow (say, a write that hit a full disk) reports and leaves the others running.
    val snackbarsRef = remember { arrayOfNulls<AppSnackbars>(1) }
    val scope = remember {
        CoroutineScope(
            SupervisorJob() + Dispatchers.Main.immediate + CoroutineExceptionHandler { _, _ ->
                snackbarsRef[0]?.show("Something went wrong. Try again.", SnackbarKind.Error)
            },
        )
    }
    DisposableEffect(scope) { onDispose { scope.cancel() } }
    val overlays = remember { AppOverlays() }
    val snackbars = remember { AppSnackbars(SnackbarHostState(), scope, heldBack = { overlays.isOpen }).also { snackbarsRef[0] = it } }
    val permissions = rememberPermissionRequester()

    // The page under an open sheet or dialog is blurred here, by the app, so it can move in step with the sheet: each
    // sheet reports how much of it is on screen every frame (AppOverlays.backdropBlur) and the blur is that share of
    // the full radius. Only where the system blurs at all - Android 12+, and not switched off by battery saver.
    val prefs by container.preferences.collectPreference { p ->
        EnvPrefs(
            sheetBlurEnabled = p.sheetBlurEnabled,
            pageAnimation = p.pageAnimation,
            categoryIconStyle = p.categoryIconStyle,
            settingsIcons3d = p.settingsIcons3d,
            categoryIconShape = p.categoryIconShape,
            iconStyle = p.iconStyle,
            railCollapsed = p.railCollapsed,
        )
    }
    val blurOn = prefs.sheetBlurEnabled && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && rememberWindowBlurAvailable()
    val pageBlur = rememberEasedBlur { if (blurOn) overlays.backdropBlur else 0f }
    val systemReducedMotion = rememberSystemReducedMotion()

    CompositionLocalProvider(
        LocalSystemReducedMotion provides systemReducedMotion,
        // Here, above the sheets as well as the pages, so a sheet's own sections move in the chosen style too.
        LocalPageAnimation provides prefs.pageAnimation,
        LocalAppContainer provides container,
        LocalAppPreferences provides container.preferences,
        LocalPermissions provides permissions,
        LocalReminders provides container.reminders,
        LocalFinance provides container.finance,
        LocalWalletCards provides container.cards,
        LocalOverlays provides overlays,
        LocalOverlaysOrNull provides overlays,
        LocalSnackbars provides snackbars,
        LocalAppScope provides scope,
        LocalCategoryIconStyle provides prefs.categoryIconStyle,
        LocalSettingsIcons3d provides (prefs.categoryIconStyle == CategoryIconStyle.ThreeD && prefs.settingsIcons3d),
        LocalCategoryIconShape provides prefs.categoryIconShape,
        // Here, above the sheets, so every icon in the app - a sheet's too - is drawn in the chosen set.
        LocalIconStyle provides prefs.iconStyle,
        LocalRailCollapsed provides prefs.railCollapsed,
    ) {
        Box(Modifier.fillMaxSize()) {
            Box(
                Modifier
                    .fillMaxSize()
                    .blurredBy(pageBlur),
            ) {
                content()
            }
            SnackbarOverlay(snackbars)
            OverlayHost(overlays)
        }
    }
}

@Composable
private fun AppContent(
    container: AppContainer,
    nav: NavHostController,
    shell: ShellState,
    pageAnimation: PageAnimationType,
    sampleData: Boolean,
    splashing: Boolean = false,
    /** The splash is still writing its name: the data loads meanwhile, but nothing is composed until it is written. */
    holdBack: Boolean = false,
) {
    val finance = container.finance
    // Only observe Ready/Loading/Failed here so every transaction edit doesn't recompose the entire NavHost.
    val status by finance.collectState(FinanceState::status)
    val scope = rememberCoroutineScope()
    LaunchedEffect(finance) { finance.load() }
    // Catch recurring payments up whenever the app comes back to the foreground.
    LifecycleEventEffect(Lifecycle.Event.ON_START) {
        if (finance.state.value.status == FinanceStatus.Ready) {
            scope.launch { runCatching { finance.refreshRecurring() } }
        }
    }
    // Not even the loading indicator, which would animate every frame behind a splash that hides it.
    if (holdBack) {
        Spacer(Modifier.fillMaxSize())
        return
    }

    when (status) {
        FinanceStatus.Loading -> AppLoadingState(Modifier.fillMaxSize(), label = "Opening NormPix")
        FinanceStatus.Failed -> AppErrorState(
            title = "Couldn't open your data",
            message = "Your data is safe on this device. Try again.",
            onRetry = { scope.launch { finance.load() } },
            modifier = Modifier.fillMaxSize(),
        )
        FinanceStatus.Ready -> AppNavigation(container, nav, shell, pageAnimation, sampleData, splashing)
    }
}

@Composable
private fun AppNavigation(
    container: AppContainer,
    nav: NavHostController,
    shell: ShellState,
    pageAnimation: PageAnimationType,
    sampleData: Boolean,
    splashing: Boolean,
) {
    val reduced = rememberReducedMotion()
    val transitions = remember(pageAnimation, reduced) { PageTransitions(pageAnimation, reduced) }
    val navigator = remember(nav, shell) { NavControllerNavigator(nav, shell) }

    val prefs by container.preferences.state.collectAsStateWithLifecycle()
    // The back gesture: which close it plays (the pages' own, or the one the Back gesture style names) and how long it takes.
    val backAnimation = prefs.backGestureStyle.animation(pageAnimation)
    // The "Android" style: Android's own preview, following the finger as it is (see AndroidBack).
    val androidBack = prefs.backGestureStyle.isAndroid
    val backGestureMs = AndroidBack.clockMs(prefs.backGestureSpeed.ms, androidBack)
    val gesture = remember(backAnimation, androidBack, backGestureMs, reduced) {
        BackGestureTransitions(backAnimation, backGestureMs, reduced, android = androidBack)
    }
    val lockVersion by container.lock.version.collectAsStateWithLifecycle()
    val appLocked = remember(prefs, lockVersion) { container.lock.isAppLocked(prefs) }
    val walletLocked = remember(prefs, lockVersion) { container.lock.isWalletLocked(prefs) }
    val overlays = LocalOverlays.current
    // Sheets and dialogs float above everything (they're separate windows), so
    // close them when a lock engages instead of leaving a card form over the lock screen.
    LaunchedEffect(appLocked, walletLocked) {
        if (appLocked || walletLocked) overlays.dismissAll()
    }

    // A tapped reminder notification, or a reminder coming due while NormPix is open.
    val pendingAlert by container.reminderAlerts.collectAsStateWithLifecycle()
    // Anything that would come up over the app waits for it to be unlocked, and for the splash to have gone.
    val held = appLocked || splashing
    LaunchedEffect(pendingAlert, held) {
        val id = pendingAlert ?: return@LaunchedEffect
        if (held) return@LaunchedEffect // shown once the app is unlocked
        container.reminderAlerts.value = null
        navigator.openReminderAlert(id)
    }
    // Only while NormPix is in front: one coming due in the background is its notification's (and the card's) to tell - an alert
    // screen saved up for later would come up hours on, for a reminder long since dealt with. Allow notifications off means nothing
    // alerts, this screen included.
    val lifecycleOwner = LocalLifecycleOwner.current
    LaunchedEffect(container.reminders, lifecycleOwner) {
        lifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
            container.reminders.onDue.collect { reminder ->
                if (container.preferences.state.value.notificationsEnabled) reminder.id?.let { container.reminderAlerts.value = it }
            }
        }
    }

    // A tapped card-expiry notification: show Wallet, where each card says what it needs.
    val walletRequested by container.walletRequests.collectAsStateWithLifecycle()
    LaunchedEffect(walletRequested, held) {
        if (!walletRequested || held) return@LaunchedEffect // shown once the app is unlocked
        container.walletRequests.value = false
        navigator.openWallet()
    }

    // A tapped pinned pass shortcut: switch to Wallet > Passes & IDs, where WalletScreen opens the pass once unlocked.
    val passRequested by container.passRequests.collectAsStateWithLifecycle()
    LaunchedEffect(passRequested, held) {
        if (passRequested == null || held) return@LaunchedEffect // shown once the app is unlocked
        navigator.openWalletPasses()
    }

    CompositionLocalProvider(
        LocalNavigator provides navigator,
        LocalShellState provides shell,
        LocalPageAnimation provides pageAnimation,
        LocalBackAnimation provides backAnimation,
        LocalAndroidBack provides androidBack,
        LocalBackGestureMs provides backGestureMs,
    ) {
     // Reminders are one tap from what they are about (an expense's receipt, a repeating payment, an account), so those
     // screens can start one; the flows need the navigator, so they are made here, once it is provided.
     CompositionLocalProvider(LocalReminderLauncher provides rememberReminderFlows()) {
      // (A share is no longer opened here: ShareTransactionActivity hands it to QuickAddActivity, which opens the form over the
      // sharing app.)
      // A home-screen widget's tap: a new transaction, one transaction's details or Activity, once unlocked.
      ReceiveWidgetRequests(container.widgetRequests, held = held, sampleData = sampleData)
      // Once a day at launch, once unlocked: a newer release on GitHub is offered (Settings > Check for updates).
      OfferAppUpdates(
          container.updates,
          appLocked = held,
          requests = container.updateRequests,
      )
      // The app's own background behind every page: while one page leaves and another arrives (or a tab is still
      // composing for the first time) it is what shows between them, never the window's - which follows the
      // *system's* light or dark, not the app's.
      // What needs the user, gathered once for the bell on every top-level page, the Notifications page and the "+" menu; and the
      // bell itself, which the design system's pages put on their top row.
      ProvideNotifications {
      CompositionLocalProvider(LocalTopBarExtras provides NotificationBellExtra) {
      Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.surface)) {
        // The shell is drawn beneath the pages and never leaves the composition (see PersistentShell): a page opened over it
        // used to dispose it, so the back gesture had nothing to show under the page and waited for the shell to come back.
        val backStackEntry by nav.currentBackStackEntryAsState()
        val onShell = backStackEntry?.destination?.route.let { it == null || it == Routes.MAIN }
        val shellBeneath = remember { ShellBeneath() }
        PersistentShell(container, shell, covered = !onShell, beneath = shellBeneath, hidden = appLocked)
        // The pages' own motion, and the back gesture's over a pushed page in the Back gesture style, as the tabs draw theirs (see
        // AppNavHost: without the gesture's transitions the library plays its own default, whatever the page style is).
        AppNavHost(
            navController = nav,
            startDestination = Routes.MAIN,
            pages = transitions,
            gesture = gesture,
            beneath = shellBeneath,
            // A Linux window opens from a strip along the bottom edge and sinks back into it: a page that is only a strip high is
            // a strip at the bottom of the screen (the other styles' pages are always the whole screen, wherever they are put).
            contentAlignment = if (pageAnimation == PageAnimationType.LinuxWindow) Alignment.BottomCenter else Alignment.Center,
            // Nothing behind the lock screen is reachable by touch or by TalkBack.
            modifier = if (appLocked) Modifier.clearAndSetSemantics {} else Modifier,
        ) {
            shellPage(Routes.MAIN, shellBeneath)
            page(Routes.CATEGORIES) { BanksAndCategoriesPage(BanksAndCategoriesTab.Categories) }
            page(Routes.BUDGET_HISTORY) { BudgetHistoryPage() }
            page(Routes.REPEATING_COSTS) { RepeatingCostsPage() }
            page(Routes.FORECAST) { ForecastPage() }
            page(Routes.BILLS_CALENDAR) { BillsCalendarPage() }
            page(Routes.PEOPLE) { PeoplePage() }
            page(Routes.NOTIFICATIONS) { NotificationsPage() }
            page(
                Routes.PERSON,
                arguments = listOf(navArgument("personId") { type = NavType.LongType }),
            ) { entry -> PersonDetailPage(entry.arguments!!.getLong("personId")) }
            page(
                Routes.CATEGORY_HISTORY,
                arguments = listOf(
                    navArgument("categoryId") { type = NavType.LongType },
                    navArgument("month") { type = NavType.IntType },
                    navArgument("from") {
                        type = NavType.LongType
                        defaultValue = NO_DAY
                    },
                    navArgument("to") {
                        type = NavType.LongType
                        defaultValue = NO_DAY
                    },
                ),
            ) { entry ->
                val args = entry.arguments!!
                val from = args.getLong("from", NO_DAY)
                val to = args.getLong("to", NO_DAY)
                CategoryHistoryPage(
                    categoryId = args.getLong("categoryId"),
                    month = MonthKey.fromInt(args.getInt("month")),
                    range = if (from != NO_DAY && to > from) {
                        DateRange(LocalDate.ofEpochDay(from).atStartOfDay(), LocalDate.ofEpochDay(to).atStartOfDay())
                    } else {
                        null
                    },
                )
            }
            page(
                Routes.ACCOUNT_HISTORY,
                arguments = listOf(navArgument("accountId") { type = NavType.LongType }),
            ) { entry -> AccountHistoryPage(entry.arguments!!.getLong("accountId")) }
            page(
                Routes.TAG_HISTORY,
                arguments = listOf(
                    navArgument("tagId") { type = NavType.LongType },
                    navArgument("from") {
                        type = NavType.LongType
                        defaultValue = NO_DAY
                    },
                    navArgument("to") {
                        type = NavType.LongType
                        defaultValue = NO_DAY
                    },
                ),
            ) { entry ->
                val args = entry.arguments!!
                val from = args.getLong("from", NO_DAY)
                val to = args.getLong("to", NO_DAY)
                TagHistoryPage(
                    tagId = args.getLong("tagId"),
                    range = if (from != NO_DAY && to > from) {
                        DateRange(LocalDate.ofEpochDay(from).atStartOfDay(), LocalDate.ofEpochDay(to).atStartOfDay())
                    } else {
                        null
                    },
                )
            }
            page(Routes.YEAR_BY_TAG) { YearByTagPage() }
            // Settings and the pages in it: a window with room shows the list with the page beside it (see SettingsRoute).
            page(Routes.SETTINGS) { SettingsRoute() }
            page(
                Routes.SETTINGS_PAGE,
                arguments = listOf(navArgument("page") { type = NavType.StringType }),
            ) { entry ->
                // A stale link (a name that is no page any more) lands on Settings itself.
                val page = SettingsPage.entries.firstOrNull { it.name == entry.arguments?.getString("page") }
                SettingsRoute(page?.let { SettingsDetail.Page(it) })
            }
            page(
                Routes.APPEARANCE_SECTION,
                arguments = listOf(navArgument("section") { type = NavType.StringType }),
            ) { entry ->
                // A stale link (a name that is no section any more) lands on Appearance itself.
                val section = AppearanceSection.named(entry.arguments?.getString("section"))
                SettingsRoute(if (section == null) SettingsDetail.Page(SettingsPage.Appearance) else SettingsDetail.Appearance(section))
            }
            page(Routes.PROFILE) { SettingsRoute(SettingsDetail.Profile) }
            page(Routes.UPDATE) { SettingsRoute(SettingsDetail.Update) }
            page(Routes.CHANGELOG) { SettingsRoute(SettingsDetail.Changelog) }
            page(Routes.ABOUT) { SettingsRoute(SettingsDetail.About) }
            page(Routes.GUIDE_INDEX) { SettingsRoute(SettingsDetail.GuideIndex) }
            page(
                Routes.GUIDE,
                arguments = listOf(navArgument("topic") { type = NavType.StringType }),
            ) { entry ->
                // A stale link (a name that is no topic any more) lands on the About page itself.
                val topic = GuideTopic.named(entry.arguments?.getString("topic"))
                SettingsRoute(if (topic == null) SettingsDetail.About else SettingsDetail.Guide(topic))
            }
            page(Routes.SEARCH) { AppSearchPage() }
            page(
                Routes.REMINDER_ALERT,
                arguments = listOf(navArgument("reminderId") { type = NavType.LongType }),
            ) { entry -> ReminderAlertScreen(entry.arguments!!.getLong("reminderId")) }
        }
        if (appLocked) AppLockScreen(container, prompt = !splashing)
      }
      }
      }
     }
    }
}

/**
 * Full-screen lock shown over everything while the whole app is locked.
 * Prompts for biometrics once on its own; the button retries. Back leaves
 * the app instead of reaching the screens underneath.
 */
@Composable
private fun AppLockScreen(container: AppContainer, prompt: Boolean = true) {
    val activity = LocalActivity.current
    val scope = rememberCoroutineScope()
    fun unlock() {
        scope.launch { container.lock.authenticate("Unlock NormPix") }
    }
    // Once the splash has gone: the system's prompt over it would hide the app's name half written.
    LaunchedEffect(prompt) {
        if (prompt && container.lock.isDeviceSupported()) unlock()
    }
    BackHandler { activity?.moveTaskToBack(true) }
    // A Surface, so text defaults to onSurface; it also swallows touches meant for the screens underneath.
    androidx.compose.material3.Surface(
        Modifier
            .fillMaxSize()
            .pointerInput(Unit) { awaitPointerEventScope { while (true) awaitPointerEvent() } },
        color = MaterialTheme.colorScheme.surface,
    ) {
        LockGate(
            title = "NormPix is locked",
            message = "Unlock with your fingerprint, face or screen lock to open the app.",
            unlockLabel = "Unlock app",
            onUnlock = ::unlock,
        )
    }
}

/** [AppNavigator] backed by a Navigation Compose controller and the shell's tab state. */
class NavControllerNavigator(private val nav: NavHostController, private val shell: ShellState) : AppNavigator {
    override fun back() {
        // Ignore a second tap while the previous pop is still animating.
        if (nav.currentBackStackEntry?.lifecycle?.currentState == Lifecycle.State.RESUMED) nav.popBackStack()
    }

    override fun openCategories() = nav.navigate(Routes.CATEGORIES)

    override fun openBudgetHistory() = nav.navigate(Routes.BUDGET_HISTORY)

    override fun openRepeatingCosts() {
        nav.navigate(Routes.REPEATING_COSTS) { launchSingleTop = true }
    }

    override fun openForecast() {
        nav.navigate(Routes.FORECAST) { launchSingleTop = true }
    }

    override fun openBillsCalendar() {
        nav.navigate(Routes.BILLS_CALENDAR) { launchSingleTop = true }
    }

    override fun openPeople() {
        nav.navigate(Routes.PEOPLE) { launchSingleTop = true }
    }

    override fun openNotifications() {
        nav.navigate(Routes.NOTIFICATIONS) { launchSingleTop = true }
    }

    override fun openPerson(personId: Long) {
        nav.navigate(Routes.person(personId))
    }

    override fun openCategoryHistory(categoryId: Long, month: MonthKey) {
        nav.navigate(Routes.categoryHistory(categoryId, month))
    }

    override fun openCategoryHistory(categoryId: Long, range: DateRange) {
        nav.navigate(Routes.categoryHistory(categoryId, range))
    }

    override fun openAccountHistory(accountId: Long) {
        nav.navigate(Routes.accountHistory(accountId))
    }

    override fun openTagHistory(tagId: Long, range: DateRange?) {
        nav.navigate(Routes.tagHistory(tagId, range))
    }

    override fun openYearByTag() {
        nav.navigate(Routes.YEAR_BY_TAG) { launchSingleTop = true }
    }

    override fun openSettings(page: SettingsPage?) {
        if (page == null && returnTo(Routes.SETTINGS)) return
        nav.navigate(if (page == null) Routes.SETTINGS else Routes.settingsPage(page)) { launchSingleTop = true }
    }

    override fun openAppearance(section: AppearanceSection) {
        nav.navigate(Routes.appearanceSection(section)) { launchSingleTop = true }
    }

    override fun openProfile() {
        if (returnTo(Routes.PROFILE)) return
        nav.navigate(Routes.PROFILE) { launchSingleTop = true }
    }

    /**
     * Settings and Profile lead to each other. When the page asked for is already under this one, go back to it rather than
     * stacking a second copy, so a few taps between the two never need as many backs to leave.
     */
    private fun returnTo(route: String): Boolean = nav.popBackStack(route, inclusive = false)

    override fun openSearch() {
        nav.navigate(Routes.SEARCH) { launchSingleTop = true }
    }

    override fun openUpdates() {
        nav.navigate(Routes.UPDATE) { launchSingleTop = true }
    }

    override fun openChangelog() {
        nav.navigate(Routes.CHANGELOG) { launchSingleTop = true }
    }

    override fun openAbout() {
        nav.navigate(Routes.ABOUT) { launchSingleTop = true }
    }

    override fun openGuideIndex() {
        nav.navigate(Routes.GUIDE_INDEX) { launchSingleTop = true }
    }

    override fun openGuide(topic: GuideTopic) {
        nav.navigate(Routes.guide(topic))
    }

    override fun openReminderAlert(reminderId: Long) {
        nav.navigate(Routes.reminderAlert(reminderId)) {
            // A newer alert replaces one that's already showing.
            popUpTo(Routes.REMINDER_ALERT) { inclusive = true }
            launchSingleTop = true
        }
    }

    override fun go(destination: AppDestination) {
        nav.popBackStack(Routes.MAIN, inclusive = false)
        shell.selected = destination.ordinal
    }

    override fun openTransactions() {
        shell.transactionsAllTime = true
        shell.plansTab = PlansAndTransactionsTab.Transactions.ordinal
        go(AppDestination.PlansAndTransactions)
    }

    override fun openPlans(section: PlanSection?) {
        shell.plansTab = PlansAndTransactionsTab.Plans.ordinal
        if (section != null) shell.planSection = section.ordinal
        go(AppDestination.PlansAndTransactions)
    }

    override fun openWallet() {
        shell.walletTab = WalletTab.Money.ordinal
        go(AppDestination.Wallet)
    }

    override fun openWalletPasses() {
        shell.walletTab = WalletTab.PassesAndIds.ordinal
        go(AppDestination.Wallet)
    }
}

val LocalShellState = staticCompositionLocalOf<ShellState> { error("No ShellState provided") }
