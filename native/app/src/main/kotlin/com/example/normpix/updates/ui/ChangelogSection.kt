package com.example.normpix.updates.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.OpenInNew
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.FirstBaseline
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import com.example.normpix.ui.components.AppLoadingIndicator
import com.example.normpix.ui.components.Icon
import com.example.normpix.ui.components.LeadingIcon
import com.example.normpix.ui.theme.AppRadius
import com.example.normpix.ui.theme.AppSpacing
import com.example.normpix.updates.ChangelogEntry
import com.example.normpix.updates.ChangelogState
import com.example.normpix.updates.InstalledApp
import com.example.normpix.updates.NoteSpan
import com.example.normpix.updates.ReleaseNotes
import com.example.normpix.updates.StyledNoteBlock

/**
 * A release's notes rendered as clean Markdown: headings at clear weights, bullet and ordered items
 * aligned on [FirstBaseline], and inline bold, italic, and monospace code spans styled from the active
 * Material 3 theme (following Komikku's `MarkdownRender`).
 */
@Composable
internal fun ReleaseNotesList(notes: String, modifier: Modifier = Modifier) {
    val scheme = MaterialTheme.colorScheme
    val blocks = remember(notes) { ReleaseNotes.parseStyled(notes) }
    val codeBackground = scheme.onSurface.copy(alpha = 0.1f)
    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(AppSpacing.sm)) {
        for (block in blocks) {
            when (block) {
                is StyledNoteBlock.Heading -> Text(
                    text = renderSpans(block.spans, scheme.onSurface, codeBackground),
                    style = if (block.level <= 2) MaterialTheme.typography.titleMedium else MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = scheme.onSurface,
                    modifier = Modifier.padding(top = AppSpacing.xs).semantics { heading() },
                )
                is StyledNoteBlock.Change -> Row(
                    modifier = Modifier.fillMaxWidth().padding(start = AppSpacing.sm),
                    horizontalArrangement = Arrangement.spacedBy(AppSpacing.sm),
                ) {
                    Text(
                        text = block.marker,
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = scheme.primary,
                        modifier = Modifier.alignBy(FirstBaseline),
                    )
                    Text(
                        text = renderSpans(block.spans, scheme.onSurface, codeBackground),
                        style = MaterialTheme.typography.bodyMedium,
                        color = scheme.onSurface,
                        modifier = Modifier.weight(1f).alignBy(FirstBaseline),
                    )
                }
                is StyledNoteBlock.Paragraph -> Text(
                    text = renderSpans(block.spans, scheme.onSurface, codeBackground),
                    style = MaterialTheme.typography.bodyMedium,
                    color = scheme.onSurfaceVariant,
                )
                StyledNoteBlock.Rule -> HorizontalDivider(
                    color = scheme.outlineVariant,
                    modifier = Modifier.padding(vertical = AppSpacing.xs),
                )
            }
        }
    }
}

private fun renderSpans(
    spans: List<NoteSpan>,
    strongColor: androidx.compose.ui.graphics.Color,
    codeBackground: androidx.compose.ui.graphics.Color,
): AnnotatedString = buildAnnotatedString {
    for (span in spans) {
        when (span) {
            is NoteSpan.Plain -> append(span.text)
            is NoteSpan.Bold -> withStyle(SpanStyle(fontWeight = FontWeight.SemiBold, color = strongColor)) { append(span.text) }
            is NoteSpan.Italic -> withStyle(SpanStyle(fontStyle = FontStyle.Italic)) { append(span.text) }
            is NoteSpan.Code -> withStyle(SpanStyle(fontFamily = FontFamily.Monospace, background = codeBackground)) { append(span.text) }
        }
    }
}

/**
 * The changelog body, in Komikku's editorial Markdown style: every published version flows open,
 * newest first, separated by crisp horizontal dividers, with an "Open in browser" link at the end.
 *
 * Saved notes are shown at once and the list refreshes under them; with no connection they stay, and say so.
 */
@Composable
fun ChangelogSection(
    state: ChangelogState,
    installed: InstalledApp,
    onRetry: () -> Unit,
    modifier: Modifier = Modifier,
    onOpenInBrowser: (() -> Unit)? = null,
) {
    val scheme = MaterialTheme.colorScheme
    val entries = state.entries
    Column(modifier.fillMaxWidth()) {
        when {
            entries.isNotEmpty() -> {
                if (state.problem != null) {
                    OfflineNotice(onRetry = onRetry, modifier = Modifier.padding(bottom = AppSpacing.lg))
                }
                entries.forEachIndexed { index, entry ->
                    if (index > 0) {
                        HorizontalDivider(
                            color = scheme.outlineVariant,
                            modifier = Modifier.padding(vertical = AppSpacing.lg),
                        )
                    }
                    ChangelogReleaseBlock(entry, installed)
                }
                if (onOpenInBrowser != null) {
                    HorizontalDivider(
                        color = scheme.outlineVariant,
                        modifier = Modifier.padding(top = AppSpacing.lg, bottom = AppSpacing.xs),
                    )
                    TextButton(
                        onClick = onOpenInBrowser,
                        contentPadding = PaddingValues(horizontal = AppSpacing.sm, vertical = AppSpacing.xs),
                    ) {
                        Text("Open in browser")
                        Spacer(Modifier.width(AppSpacing.xs))
                        Icon(
                            imageVector = Icons.AutoMirrored.Outlined.OpenInNew,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp),
                        )
                    }
                }
            }
            state.problem != null -> {
                Surface(
                    onClick = onRetry,
                    shape = AppRadius.rLg,
                    color = scheme.surfaceContainer,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Row(
                        modifier = Modifier.padding(AppSpacing.lg),
                        horizontalArrangement = Arrangement.spacedBy(AppSpacing.md),
                        verticalAlignment = Alignment.Top,
                    ) {
                        LeadingIcon(
                            Icons.Outlined.ErrorOutline,
                            background = scheme.errorContainer,
                            foreground = scheme.onErrorContainer,
                        )
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(AppSpacing.xs)) {
                            Text(
                                "Couldn't load the changelog",
                                style = MaterialTheme.typography.titleMedium,
                                color = scheme.onSurface,
                            )
                            Text(
                                state.problem.describe() + " Tap to try again.",
                                style = MaterialTheme.typography.bodyMedium,
                                color = scheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            }
            state.loading -> {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(vertical = AppSpacing.md),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(AppSpacing.md),
                ) {
                    AppLoadingIndicator(Modifier.size(24.dp))
                    Text(
                        "Loading the changelog…",
                        style = MaterialTheme.typography.bodyMedium,
                        color = scheme.onSurfaceVariant,
                    )
                }
            }
            else -> {
                Column(
                    modifier = Modifier.fillMaxWidth().padding(vertical = AppSpacing.md),
                    verticalArrangement = Arrangement.spacedBy(AppSpacing.xs),
                ) {
                    Text(
                        "No changes to show yet",
                        style = MaterialTheme.typography.titleMedium,
                        color = scheme.onSurface,
                    )
                    Text(
                        "Once a release is published, what it changed is listed here.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = scheme.onSurfaceVariant,
                    )
                }
            }
        }
    }
}

/** Subtle notice shown above cached release notes when refreshing from GitHub fails. */
@Composable
private fun OfflineNotice(onRetry: () -> Unit, modifier: Modifier = Modifier) {
    val scheme = MaterialTheme.colorScheme
    Surface(
        shape = AppRadius.rMd,
        color = scheme.surfaceContainerHigh,
        modifier = modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier.padding(start = AppSpacing.md, end = AppSpacing.xs, top = AppSpacing.sm, bottom = AppSpacing.sm),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(AppSpacing.sm),
        ) {
            Text(
                "Couldn't refresh the changelog just now, so these are the changes NormPix saved earlier.",
                style = MaterialTheme.typography.bodySmall,
                color = scheme.onSurfaceVariant,
                modifier = Modifier.weight(1f),
            )
            TextButton(onClick = onRetry) { Text("Retry") }
        }
    }
}

/** One release section in the continuous changelog document: version heading, status tag, release date, and formatted notes. */
@Composable
private fun ChangelogReleaseBlock(entry: ChangelogEntry, installed: InstalledApp) {
    val scheme = MaterialTheme.colorScheme
    val blocks = remember(entry.notes) { ReleaseNotes.parse(entry.notes) }
    val changes = ReleaseNotes.changes(blocks)
    val summary = listOfNotNull(
        entry.publishedAt?.let(::releaseDate),
        if (changes > 0) "$changes ${if (changes == 1) "change" else "changes"}" else null,
    ).joinToString(" · ")
    Column(Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(AppSpacing.sm),
        ) {
            Text(
                text = "v${entry.versionName}",
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.SemiBold,
                color = scheme.onSurface,
                modifier = Modifier.semantics { heading() },
            )
            when {
                entry.versionCode > installed.versionCode -> VersionPill("New", emphasized = true)
                entry.versionCode == installed.versionCode -> VersionPill("Installed", emphasized = false)
            }
        }
        if (summary.isNotEmpty()) {
            Text(
                text = summary,
                style = MaterialTheme.typography.labelMedium,
                color = scheme.onSurfaceVariant,
                modifier = Modifier.padding(top = AppSpacing.xxs),
            )
        }
        Spacer(Modifier.height(AppSpacing.md))
        if (blocks.isEmpty()) {
            Text(
                "No notes were written for this version.",
                style = MaterialTheme.typography.bodyMedium,
                color = scheme.onSurfaceVariant,
            )
        } else {
            ReleaseNotesList(entry.notes)
        }
    }
}

/** A small rounded tag on a version: "New" in the accent colour, "Installed" in a quiet one. */
@Composable
private fun VersionPill(label: String, emphasized: Boolean) {
    val scheme = MaterialTheme.colorScheme
    Surface(
        shape = CircleShape,
        color = if (emphasized) scheme.primary else scheme.secondaryContainer,
        contentColor = if (emphasized) scheme.onPrimary else scheme.onSecondaryContainer,
    ) {
        Text(
            label,
            style = MaterialTheme.typography.labelMedium,
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier.padding(horizontal = AppSpacing.sm, vertical = AppSpacing.xxs),
        )
    }
}
