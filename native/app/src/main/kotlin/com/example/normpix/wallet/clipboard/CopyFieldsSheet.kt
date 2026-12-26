package com.example.normpix.wallet.clipboard

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import com.example.normpix.settings.ClipboardTimeout
import com.example.normpix.ui.components.Icon
import com.example.normpix.ui.components.LeadingIcon
import com.example.normpix.ui.components.ListRow
import com.example.normpix.ui.components.ListSection
import com.example.normpix.ui.components.SheetHeader
import com.example.normpix.ui.theme.AppSpacing

/**
 * One detail row inside [CopyFieldsSheet]. [preview] is shown on screen (masked for sensitive values);
 * [value] is what goes on the clipboard. [toString] omits [value] so logs never carry sensitive data.
 */
@Immutable
data class CopyFieldItem(
    val id: String,
    val label: String,
    val preview: String,
    val value: String,
    val icon: ImageVector,
    val sensitive: Boolean = true,
) {
    override fun toString(): String = "CopyFieldItem(id=$id, label=$label, sensitive=$sensitive)"
}

/** What the user is told after copying [label], and what a screen reader announces. */
fun copiedFieldMessage(label: String, timeout: ClipboardTimeout): String =
    if (timeout.clears) "$label copied. It clears from the clipboard in ${timeout.spoken}." else "$label copied."

/**
 * Generic bottom sheet for copying one or more sensitive fields (cards, passes, vault documents) without
 * revealing masked values on screen. [onCopy] performs the clipboard write and reports whether it succeeded.
 */
@Composable
fun CopyFieldsSheet(
    title: String,
    subtitle: String,
    fields: List<CopyFieldItem>,
    timeout: ClipboardTimeout,
    onCopy: (CopyFieldItem) -> Boolean,
    onDone: () -> Unit,
) {
    var copied by remember { mutableStateOf<CopyFieldItem?>(null) }
    var failed by remember { mutableStateOf(false) }
    Column(Modifier.padding(AppSpacing.page).padding(bottom = AppSpacing.lg)) {
        SheetHeader(title = title, subtitle = subtitle)
        Spacer(Modifier.height(AppSpacing.md))
        ListSection {
            for (field in fields) {
                item {
                    val isCopied = copied?.id == field.id
                    ListRow(
                        headline = field.label,
                        supporting = field.preview,
                        leading = { LeadingIcon(field.icon) },
                        trailing = {
                            Icon(
                                if (isCopied) Icons.Rounded.Check else Icons.Outlined.ContentCopy,
                                contentDescription = if (isCopied) "Copied" else "Copy ${field.label.lowercase()}",
                            )
                        },
                        onClick = {
                            failed = !onCopy(field)
                            copied = if (failed) null else field
                        },
                    )
                }
            }
        }
        Spacer(Modifier.height(AppSpacing.md))
        Text(
            when {
                failed -> "Couldn't copy to the clipboard."
                copied != null -> copiedFieldMessage(copied!!.label, timeout)
                timeout.clears -> "Copied details clear from the clipboard after ${timeout.spoken}."
                else -> "Copied details stay on the clipboard until you copy something else."
            },
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = AppSpacing.lg).semantics { liveRegion = LiveRegionMode.Polite },
        )
        Spacer(Modifier.height(AppSpacing.lg))
        FilledTonalButton(onClick = onDone, modifier = Modifier.fillMaxWidth()) { Text("Done") }
    }
}
