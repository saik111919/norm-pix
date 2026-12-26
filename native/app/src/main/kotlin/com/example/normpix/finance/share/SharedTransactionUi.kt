package com.example.normpix.finance.share

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AttachFile
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material.icons.outlined.ExpandLess
import androidx.compose.material.icons.outlined.ExpandMore
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.MoveToInbox
import com.example.normpix.ui.components.Icon
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.example.normpix.finance.domain.MoneyFormatter
import com.example.normpix.ui.components.RevealVisibility
import com.example.normpix.ui.theme.TABULAR_FIGURES
import com.example.normpix.ui.theme.AppIconSizes
import com.example.normpix.ui.theme.AppLayout
import com.example.normpix.ui.theme.AppRadius
import com.example.normpix.ui.theme.AppSpacing
import com.example.normpix.ui.theme.StatusTone
import com.example.normpix.ui.theme.resolve
import java.time.LocalDateTime

/*
 * A share is opened as a new-transaction draft by the quick add overlay (`quickadd/QuickAddHost.kt`, through `FinanceActions.addFromShare`),
 * which asks for the app's lock and for leaving the sample data first. What is here is the form's own part of it: the notice at the top.
 */

/**
 * The top of a form filled in from a share - or from a picture attached in the form, with its own [title], [body] and
 * [icon]: where the values came from (text, or a picture read on the phone, which can be misread), that nothing is
 * saved until the user saves, and what to check. Each point has its own icon - a warning sign for what needs attention -
 * so none of it rests on colour alone.
 */
@Composable
fun SharedDraftNotice(
    notices: List<ShareNotice>,
    modifier: Modifier = Modifier,
    fromPicture: Boolean = false,
    /** The text read from the picture, which the user can open to check it or copy it. */
    readText: String? = null,
    title: String = if (fromPicture) "Filled in from a shared picture" else "Filled in from shared text",
    body: String = if (fromPicture) {
        "Read from the picture on this phone, which can get things wrong. Check each detail, then save."
    } else {
        "Check the details, then save. Nothing is saved until you do."
    },
    icon: ImageVector = Icons.Outlined.MoveToInbox,
    /** Optional quiet action at the foot of the notice (e.g. "Save as new instead"). */
    actionLabel: String? = null,
    onAction: (() -> Unit)? = null,
) {
    val scheme = MaterialTheme.colorScheme
    val text = MaterialTheme.typography
    val warning = StatusTone.Warning.resolve().color
    Surface(modifier.fillMaxWidth(), color = scheme.surfaceContainerHigh, shape = AppRadius.rXl) {
        Column(Modifier.padding(AppSpacing.lg)) {
            Row(Modifier.semantics(mergeDescendants = true) {}, verticalAlignment = Alignment.CenterVertically) {
                Icon(icon, contentDescription = null, tint = scheme.primary, modifier = Modifier.size(AppIconSizes.lg))
                Spacer(Modifier.width(AppSpacing.md))
                Column(Modifier.weight(1f)) {
                    Text(title, style = text.titleSmall, color = scheme.onSurface)
                    Text(body, style = text.bodySmall, color = scheme.onSurfaceVariant)
                }
            }
            for (notice in notices) {
                Spacer(Modifier.height(AppSpacing.sm))
                Row(Modifier.semantics(mergeDescendants = true) {}) {
                    Icon(
                        if (notice.attention) Icons.Outlined.ErrorOutline else Icons.Outlined.Info,
                        contentDescription = if (notice.attention) "Needs checking" else null,
                        tint = if (notice.attention) warning else scheme.onSurfaceVariant,
                        modifier = Modifier.size(AppIconSizes.md),
                    )
                    Spacer(Modifier.width(AppSpacing.sm))
                    Text(notice.text, style = text.bodyMedium, color = scheme.onSurface)
                }
            }
            if (!readText.isNullOrBlank()) ReadTextReveal(readText)
            if (actionLabel != null && onAction != null) {
                TextButton(
                    onClick = onAction,
                    contentPadding = PaddingValues(horizontal = 0.dp),
                    modifier = Modifier.heightIn(min = AppLayout.minTouchTarget),
                ) {
                    Text(actionLabel)
                }
            }
        }
    }
}

/**
 * Shown at the top of a shared-receipt draft when the payment matches an already-recorded transaction
 * (such as an auto-recorded recurring bill without a receipt): lets the user attach the receipt in one
 * tap when nothing financial changed, or open the existing entry in this sheet to review updates first.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ExistingEntryActionCard(
    plan: ExistingEntryPlan,
    money: MoneyFormatter,
    now: LocalDateTime,
    is24Hour: Boolean,
    saving: Boolean,
    onQuickAttach: () -> Unit,
    onAttachPictureOnly: () -> Unit,
    onReviewExisting: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val scheme = MaterialTheme.colorScheme
    val text = MaterialTheme.typography
    val title = when {
        plan.hasPicture && !plan.replacesPicture && plan.existing.recurringId != null -> "Recurring entry has no receipt"
        plan.hasPicture && !plan.replacesPicture -> "Existing entry has no receipt"
        plan.hasPicture && plan.replacesPicture -> "Existing entry already has a receipt"
        plan.existing.recurringId != null -> "Matches your recurring entry"
        else -> "Matches an existing entry"
    }
    val described = SharedTransactionImport.describe(plan.existing, money, now, is24Hour)
        .replaceFirstChar { it.uppercase() }
    val quietButtonColors = ButtonDefaults.textButtonColors(contentColor = scheme.onSecondaryContainer)

    Surface(modifier.fillMaxWidth(), color = scheme.secondaryContainer, shape = AppRadius.rXl) {
        Column(Modifier.padding(AppSpacing.lg)) {
            Row(Modifier.semantics(mergeDescendants = true) {}, verticalAlignment = Alignment.Top) {
                Icon(
                    if (plan.hasPicture) Icons.Outlined.AttachFile else Icons.Outlined.Edit,
                    contentDescription = null,
                    tint = scheme.onSecondaryContainer,
                    modifier = Modifier.padding(top = AppSpacing.xxs).size(AppIconSizes.lg),
                )
                Spacer(Modifier.width(AppSpacing.md))
                Column(Modifier.weight(1f)) {
                    Text(title, style = text.titleSmall, color = scheme.onSecondaryContainer)
                    Text(described, style = text.bodySmall, color = scheme.onSecondaryContainer)
                }
            }
            if (plan.isSplit) {
                Spacer(Modifier.height(AppSpacing.sm))
                Text(
                    if (plan.replacesPicture) {
                        "Part of a split payment. Replacing its receipt updates all parts without changing their amounts."
                    } else {
                        "Part of a split payment. Only the receipt picture will be attached."
                    },
                    style = text.bodySmall,
                    color = scheme.onSecondaryContainer,
                )
            } else if (plan.changes.isNotEmpty()) {
                Spacer(Modifier.height(AppSpacing.sm))
                for (change in plan.changes) {
                    Text("• $change", style = text.bodySmall, color = scheme.onSecondaryContainer)
                }
            }
            Spacer(Modifier.height(AppSpacing.md))
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(AppSpacing.sm),
                verticalArrangement = Arrangement.spacedBy(AppSpacing.xs),
            ) {
                when {
                    plan.canQuickAttach -> {
                        Button(
                            onClick = onQuickAttach,
                            enabled = !saving,
                            modifier = Modifier.heightIn(min = AppLayout.minTouchTarget),
                        ) {
                            Text(if (plan.isSplit) "Attach to split" else "Attach receipt")
                        }
                        if (!plan.isSplit) {
                            TextButton(
                                onClick = onReviewExisting,
                                enabled = !saving,
                                colors = quietButtonColors,
                                modifier = Modifier.heightIn(min = AppLayout.minTouchTarget),
                            ) {
                                Text("Review first")
                            }
                        }
                    }
                    plan.hasPicture && !plan.replacesPicture && plan.needsReview -> {
                        Button(
                            onClick = onReviewExisting,
                            enabled = !saving,
                            modifier = Modifier.heightIn(min = AppLayout.minTouchTarget),
                        ) {
                            Text("Update existing")
                        }
                        TextButton(
                            onClick = onAttachPictureOnly,
                            enabled = !saving,
                            colors = quietButtonColors,
                            modifier = Modifier.heightIn(min = AppLayout.minTouchTarget),
                        ) {
                            Text("Attach picture only")
                        }
                    }
                    plan.hasPicture && plan.replacesPicture -> {
                        Button(
                            onClick = onReviewExisting,
                            enabled = !saving,
                            modifier = Modifier.heightIn(min = AppLayout.minTouchTarget),
                        ) {
                            Text(if (plan.isSplit) "Replace split receipt" else "Replace receipt")
                        }
                    }
                    else -> {
                        Button(
                            onClick = onReviewExisting,
                            enabled = !saving,
                            modifier = Modifier.heightIn(min = AppLayout.minTouchTarget),
                        ) {
                            Text("Update existing")
                        }
                    }
                }
            }
        }
    }
}

/**
 * What the phone read from the picture, as it read it, behind a toggle: to see why a detail came out wrong, and to
 * select and copy it. Only shown here, on the device; it is never kept.
 */
@Composable
private fun ReadTextReveal(readText: String) {
    val scheme = MaterialTheme.colorScheme
    var open by rememberSaveable { mutableStateOf(false) }
    TextButton(onClick = { open = !open }, contentPadding = PaddingValues(horizontal = 0.dp)) {
        Icon(
            if (open) Icons.Outlined.ExpandLess else Icons.Outlined.ExpandMore,
            contentDescription = null,
            modifier = Modifier.size(AppIconSizes.md),
        )
        Spacer(Modifier.width(AppSpacing.xs))
        Text(if (open) "Hide the text it read" else "Show the text it read")
    }
    RevealVisibility(open) {
        Surface(Modifier.fillMaxWidth(), color = scheme.surfaceContainerLowest, shape = AppRadius.rMd) {
            SelectionContainer {
                Text(
                    readText.trim(),
                    modifier = Modifier.padding(AppSpacing.md),
                    // The app font, with figures of equal width - not a monospace face the user did not choose.
                    style = MaterialTheme.typography.bodySmall.copy(fontFeatureSettings = TABULAR_FIGURES),
                    color = scheme.onSurfaceVariant,
                )
            }
        }
    }
}
