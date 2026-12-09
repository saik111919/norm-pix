package com.example.normpix.reminders

import android.app.KeyguardManager
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.example.normpix.BuildConfig
import com.example.normpix.NormPixApplication
import com.example.normpix.ui.theme.Appearance
import com.example.normpix.ui.theme.NormPixTheme
import java.time.LocalDateTime

/**
 * A due reminder on its own screen, over a locked phone: what a notification's full-screen alert opens, where Android allows one.
 * It is only the reminder's card - the title and when it was due - with Mark as paid, Snooze, Dismiss and Open; it holds nothing of
 * the user's data, so the lock screen shows no more than the notification would. "Open app" asks Android to unlock the phone first
 * and then opens NormPix, which asks for its own lock if the user set one.
 *
 * Android raises it only when the phone is locked or its screen is off (on an unlocked phone the notification is a heads-up and,
 * if the user allowed it, the floating card appears instead). If the full-screen permission is not granted this is never started
 * and the notification is all there is.
 */
class ReminderAlertActivity : ComponentActivity() {
    /** The reminder on screen. A second alarm while this is up (`singleTask`) arrives in [onNewIntent] and takes its place. */
    private var reminderId by mutableLongStateOf(-1L)

    /** A button was pressed and its work is on its way: a second press (a double tap) must not do it again. */
    private var acted = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (BuildConfig.SECURE_WINDOW) {
            window.setFlags(WindowManager.LayoutParams.FLAG_SECURE, WindowManager.LayoutParams.FLAG_SECURE)
        }
        showOverTheLockScreen()
        enableEdgeToEdge()
        val id = intent?.getLongExtra(ReminderNotifications.EXTRA_REMINDER_ID, -1) ?: -1
        if (id < 0) {
            finish()
            return
        }
        reminderId = id
        val container = (application as NormPixApplication).container
        setContent {
            val prefs by container.preferences.state.collectAsState()
            // The alarm can start this before anything else in the app has run: the list is loaded first, then followed as it changes,
            // so a reminder dealt with from its notification or the floating card meanwhile takes this screen away.
            LaunchedEffect(Unit) { container.reminders.ensureLoaded() }
            val remindersState by container.reminders.state.collectAsState()
            val showing = reminderId
            val shown = remindersState.byId(showing)
            if (!remindersState.loading) {
                // Gone, finished, or no longer due (marked paid - a repeating one then waits for its next time - or snoozed ahead):
                // nothing to alert about, and a blank screen over the lock screen is worse than none.
                val stillDue = shown != null && shown.status != ReminderStatus.Completed &&
                    !shown.effectiveDueAt.isAfter(LocalDateTime.now().plus(ReminderActions.EARLY_FIRE_TOLERANCE))
                if (!stillDue) LaunchedEffect(showing, shown) { finish() }
            }
            NormPixTheme(Appearance(prefs.mode, prefs.colorSource, prefs.accent, wallpaperPalette = prefs.wallpaperPalette)) {
                Box(
                    Modifier.fillMaxSize().background(MaterialTheme.colorScheme.surface).safeDrawingPadding().padding(16.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    shown?.takeIf { it.status != ReminderStatus.Completed }?.let { reminder ->
                        ReminderAlertCard(
                            reminder = reminder,
                            onAction = { action -> act(showing, action) },
                            modifier = Modifier.widthIn(max = 480.dp),
                        )
                    }
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        val id = intent.getLongExtra(ReminderNotifications.EXTRA_REMINDER_ID, -1)
        if (id >= 0) {
            reminderId = id
            acted = false
        }
    }

    private fun act(id: Long, action: ReminderCardAction) {
        if (acted) return
        acted = true
        if (action == ReminderCardAction.Open) {
            // Unlock first; the app opens on the reminder once the phone is open.
            val keyguard = getSystemService(KeyguardManager::class.java)
            if (keyguard != null && keyguard.isKeyguardLocked) {
                keyguard.requestDismissKeyguard(
                    this,
                    object : KeyguardManager.KeyguardDismissCallback() {
                        override fun onDismissSucceeded() {
                            ReminderDelivery.perform(this@ReminderAlertActivity, id, action)
                            finish()
                        }

                        // The phone stayed locked: the card is still here, and its buttons work again.
                        override fun onDismissCancelled() {
                            acted = false
                        }

                        override fun onDismissError() {
                            acted = false
                        }
                    },
                )
                return
            }
        }
        ReminderDelivery.perform(this, id, action)
        finish()
    }

    /** What a button press does, as a finger on the card would press it (tests). */
    internal fun pressForTest(action: ReminderCardAction) = act(reminderId, action)

    /** The reminder this screen is about (tests). */
    internal val shownReminderId: Long get() = reminderId

    @Suppress("DEPRECATION")
    private fun showOverTheLockScreen() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1) {
            setShowWhenLocked(true)
            setTurnScreenOn(true)
        } else {
            window.addFlags(
                WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED or WindowManager.LayoutParams.FLAG_TURN_SCREEN_ON,
            )
        }
    }
}
