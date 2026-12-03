package com.example.normpix.updates.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.NewReleases
import androidx.compose.material.icons.outlined.UpdateDisabled
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.normpix.BuildConfig
import com.example.normpix.navigation.LocalAppContainer
import com.example.normpix.navigation.LocalNavigator
import com.example.normpix.ui.components.AppEmptyState
import com.example.normpix.ui.components.AppLoadingIndicator
import com.example.normpix.ui.components.AppSubPage
import com.example.normpix.ui.components.Icon
import com.example.normpix.ui.components.rememberAppHaptics
import com.example.normpix.ui.theme.AppSpacing
import com.example.normpix.updates.AppUpdater
import com.example.normpix.updates.ChangelogEntry
import com.example.normpix.updates.DownloadLink
import com.example.normpix.updates.InstalledApp
import com.example.normpix.updates.openTrustedGitHubTab
import kotlinx.coroutines.launch

private const val PAGE_TITLE = "What's new"

/**
 * The changelog page: what changed across NormPix releases, laid out in an editorial "What's new"
 * screen (inspired by Komikku's `WhatsNewScreen` / `InfoScreen`): a bare icon, large headline, and
 * latest-vs-current version subtitle at the top, every release's Markdown notes flowing continuously
 * with horizontal dividers and an "Open in browser" link, and a pinned full-width OK button at the foot.
 *
 * Opened from the Changelog pill on the update page ([UpdatePage]). When opened, it reads what
 * each published version changed from GitHub (or what was saved earlier when offline).
 */
@Composable
fun ChangelogPage() {
    val navigator = LocalNavigator.current
    val updater = LocalAppContainer.current.updates
    if (updater == null) {
        AppSubPage(title = PAGE_TITLE, onBack = navigator::back) {
            item(key = "empty") {
                AppEmptyState(
                    icon = Icons.Outlined.UpdateDisabled,
                    title = "Updates come with release builds",
                    message = "Only the release build of NormPix updates itself from GitHub.",
                )
            }
        }
        return
    }
    ChangelogPageFor(updater, onClose = navigator::back)
}

@Composable
private fun ChangelogPageFor(updater: AppUpdater, onClose: () -> Unit) {
    val changelog by updater.changelog.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()
    val listState = rememberLazyListState()
    val context = LocalContext.current
    val container = LocalAppContainer.current
    val look = rememberDownloadTabLook()
    val releasesUrl = remember { DownloadLink.releasesPage(BuildConfig.UPDATE_REPOSITORY) }
    LaunchedEffect(updater) {
        updater.loadChangelog()
    }
    AppSubPage(
        title = PAGE_TITLE,
        onBack = onClose,
        listState = listState,
        // The editorial hero below carries the "What's new" title; the top bar fades it in only after scrolling past.
        largeTitle = false,
        bottomBar = { ChangelogBottomBar(onClose = onClose) },
    ) {
        item(key = "header") {
            ChangelogHeroHeader(
                entries = changelog.entries,
                installed = updater.installed,
                refreshing = changelog.loading && changelog.entries.isNotEmpty(),
                modifier = Modifier
                    .padding(horizontal = AppSpacing.lg)
                    .padding(top = AppSpacing.md, bottom = AppSpacing.lg),
            )
        }
        item(key = "changelog") {
            ChangelogSection(
                state = changelog,
                installed = updater.installed,
                onRetry = { scope.launch { updater.loadChangelog() } },
                onOpenInBrowser = releasesUrl?.let { url ->
                    { openTrustedGitHubTab(context, container.host, container.lock, url, look) }
                },
                modifier = Modifier.padding(horizontal = AppSpacing.lg),
            )
        }
    }
}

/** Komikku-style top hero: 48 dp tinted badge icon, headlineLarge title, and Latest / Current version subtitle. */
@Composable
private fun ChangelogHeroHeader(
    entries: List<ChangelogEntry>,
    installed: InstalledApp,
    refreshing: Boolean,
    modifier: Modifier = Modifier,
) {
    val scheme = MaterialTheme.colorScheme
    val latest = entries.firstOrNull()?.versionName
    val subtitle = if (latest != null) {
        "Latest: v$latest · Current: v${installed.versionName}"
    } else {
        "Current: v${installed.versionName}"
    }
    Column(modifier.fillMaxWidth()) {
        Icon(
            imageVector = Icons.Outlined.NewReleases,
            contentDescription = null,
            tint = scheme.primary,
            modifier = Modifier
                .padding(bottom = AppSpacing.sm)
                .size(48.dp),
        )
        Text(
            text = PAGE_TITLE,
            style = MaterialTheme.typography.headlineLarge,
            color = scheme.onSurface,
            modifier = Modifier.semantics { heading() },
        )
        Row(
            modifier = Modifier.padding(top = AppSpacing.xs),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(AppSpacing.sm),
        ) {
            Text(
                text = subtitle,
                style = MaterialTheme.typography.titleSmall,
                color = scheme.onSurfaceVariant,
            )
            if (refreshing) {
                AppLoadingIndicator(Modifier.size(16.dp))
            }
        }
    }
}

/** Pinned bottom bar with a hairline top divider and a full-width primary OK pill, matching Komikku's `InfoScreen`. */
@Composable
private fun ChangelogBottomBar(onClose: () -> Unit) {
    val haptics = rememberAppHaptics()
    Column(Modifier.fillMaxWidth()) {
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
        Button(
            onClick = {
                haptics.selection()
                onClose()
            },
            shape = CircleShape,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = AppSpacing.lg, vertical = AppSpacing.sm)
                .height(48.dp),
        ) {
            Text(
                text = "OK",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
            )
        }
    }
}
