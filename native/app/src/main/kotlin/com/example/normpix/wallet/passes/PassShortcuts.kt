package com.example.normpix.wallet.passes

import android.content.Context
import android.content.Intent
import androidx.core.content.pm.ShortcutInfoCompat
import androidx.core.content.pm.ShortcutManagerCompat
import androidx.core.graphics.drawable.IconCompat
import com.example.normpix.MainActivity
import com.example.normpix.R

/** Intent extra carrying the pass id to open when launched from a pinned home-screen shortcut. */
const val EXTRA_OPEN_PASS_ID = "com.example.normpix.extra.OPEN_PASS_ID"

/** Action set on intents created for pinned pass shortcuts. */
const val ACTION_OPEN_PASS = "com.example.normpix.action.OPEN_PASS"

/** Whether the current home-screen launcher accepts pinned shortcuts. */
fun canPinPassShortcut(context: Context): Boolean =
    ShortcutManagerCompat.isRequestPinShortcutSupported(context)

/**
 * Requests the launcher to pin a home-screen shortcut that opens [pass] directly.
 * Only the pass's opaque id and display name are included — never its card number or PIN.
 */
fun pinPassShortcut(context: Context, pass: StoredPass): Boolean {
    if (!canPinPassShortcut(context)) return false
    val label = pass.name.trim().ifEmpty { pass.kind.label }
    val intent = Intent(context, MainActivity::class.java)
        .setAction(ACTION_OPEN_PASS)
        .putExtra(EXTRA_OPEN_PASS_ID, pass.id)
        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
    val info = ShortcutInfoCompat.Builder(context, "pass-${pass.id}")
        .setShortLabel(label.take(25))
        .setLongLabel(label.take(40))
        .setIcon(IconCompat.createWithResource(context, R.mipmap.ic_launcher))
        .setIntent(intent)
        .build()
    return runCatching { ShortcutManagerCompat.requestPinShortcut(context, info, null) }.getOrDefault(false)
}
