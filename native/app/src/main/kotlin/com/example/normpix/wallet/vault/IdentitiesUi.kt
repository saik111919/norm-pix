package com.example.normpix.wallet.vault

import android.graphics.BitmapFactory
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AccountBalance
import androidx.compose.material.icons.outlined.Badge
import androidx.compose.material.icons.outlined.CalendarMonth
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.DirectionsCar
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.Fingerprint
import androidx.compose.material.icons.outlined.Flight
import androidx.compose.material.icons.outlined.Image
import androidx.compose.material.icons.outlined.MedicalInformation
import androidx.compose.material.icons.outlined.NotificationAdd
import androidx.compose.material.icons.outlined.Person
import androidx.compose.material.icons.outlined.PhotoCamera
import androidx.compose.material.icons.outlined.PhotoLibrary
import androidx.compose.material.icons.outlined.PictureAsPdf
import androidx.compose.material.icons.outlined.SwapHoriz
import androidx.compose.material.icons.outlined.VerifiedUser
import androidx.compose.material.icons.outlined.Visibility
import androidx.compose.material.icons.outlined.VisibilityOff
import androidx.compose.material.icons.outlined.WorkOutline
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.autofill.ContentDataType
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDataType
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.normpix.finance.ui.ChoiceDropdownField
import com.example.normpix.finance.ui.ChoiceOption
import com.example.normpix.finance.ui.DatePickerDialogFor
import com.example.normpix.finance.ui.PickerField
import com.example.normpix.finance.ui.PickerFieldRow
import com.example.normpix.finance.ui.PictureViewer
import com.example.normpix.finance.ui.TonalFieldShape
import com.example.normpix.finance.ui.paletteColor
import com.example.normpix.finance.ui.typedFieldColors
import com.example.normpix.navigation.LocalAppContainer
import com.example.normpix.settings.ui.TonalPasswordField
import com.example.normpix.ui.components.ConnectedButtonGroup
import com.example.normpix.ui.components.DiscardChangesGuard
import com.example.normpix.ui.components.EditorSheet
import com.example.normpix.ui.components.GroupButton
import com.example.normpix.ui.components.Icon
import com.example.normpix.ui.components.LeadingIcon
import com.example.normpix.ui.components.ListRow
import com.example.normpix.ui.components.ListSection
import com.example.normpix.ui.components.LocalOverlays
import com.example.normpix.ui.components.politeLiveRegion
import com.example.normpix.ui.components.rememberAppHaptics
import com.example.normpix.ui.theme.AppIconSizes
import com.example.normpix.ui.theme.AppRadius
import com.example.normpix.ui.theme.AppSpacing
import com.example.normpix.wallet.FlippableCard
import com.example.normpix.wallet.SectionAddButton
import com.example.normpix.wallet.WalletSectionHeader
import com.example.normpix.wallet.rememberCameraCapture
import java.io.File
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale
import java.util.UUID
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Test tags for identity cards and scanned documents in the Wallet. */
internal const val IDENTITIES_SECTION_TAG = "identities_section"
internal const val DOCUMENTS_SECTION_TAG = "documents_section"
internal const val IDENTITY_CARD_TAG = "identity_card"
internal const val IDENTITY_NUMBER_TAG = "identity_number"

private const val IDENTITY_COLORS = 6
private const val THUMBNAIL_MAX_SIDE = 320
private const val DEFAULT_EXPIRY_REMINDER_DAYS = 30L
private const val PDF_PASSWORD_UNSUPPORTED_MESSAGE =
    "This PDF is password-protected. Unlocking PDFs directly requires Android 15 or newer — remove the password first or attach screenshots of the pages."

private val IDENTITY_DATE_FORMAT: DateTimeFormatter =
    DateTimeFormatter.ofPattern("d MMM yyyy", Locale.ENGLISH)

internal fun formatIdentityDate(date: LocalDate): String = date.format(IDENTITY_DATE_FORMAT)

/** Icon for each [IdentityKind], mapped to Lucide in `lucide_map.txt`. */
internal val IdentityKind.icon: ImageVector
    get() = when (this) {
        IdentityKind.Pan -> Icons.Outlined.Badge
        IdentityKind.Aadhaar -> Icons.Outlined.Fingerprint
        IdentityKind.DrivingLicense -> Icons.Outlined.DirectionsCar
        IdentityKind.Passport -> Icons.Outlined.Flight
        IdentityKind.VoterId -> Icons.Outlined.VerifiedUser
        IdentityKind.EmployeeId -> Icons.Outlined.WorkOutline
        IdentityKind.HealthId -> Icons.Outlined.MedicalInformation
        IdentityKind.Document -> Icons.Outlined.Description
        IdentityKind.Custom -> Icons.Outlined.Badge
    }

/** Action chosen from [IdentitySheet]. */
enum class IdentityAction { Edit, Delete, Copy, RemindExpiry }

/**
 * The Wallet's Identity cards section: heading with Add ID button, followed by a 2-column grid of tiles
 * showing only title, kind, and masked ending (never the full ID number).
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun IdentitiesSection(
    identities: List<StoredIdentity>,
    onAdd: () -> Unit,
    onOpen: (StoredIdentity) -> Unit,
    modifier: Modifier = Modifier,
    showEmptyPrompt: Boolean = true,
) {
    Column(modifier.fillMaxWidth()) {
        WalletSectionHeader(
            title = "Identity cards",
            summary = when {
                identities.isEmpty() -> "PAN, Aadhaar, driving license, passport — encrypted on this device"
                else -> "${identities.size} saved, encrypted and kept on this device"
            },
            action = { SectionAddButton("Add ID", onAdd) },
        )
        Spacer(Modifier.height(AppSpacing.sm))
        if (identities.isEmpty()) {
            if (showEmptyPrompt) {
                ListSection {
                    item {
                        ListRow(
                            headline = "Add your first ID card",
                            supporting = "Masked until you tap Show, encrypted on this device.",
                            leading = { LeadingIcon(Icons.Outlined.Badge) },
                            onClick = onAdd,
                        )
                    }
                }
            }
        } else {
            FlowRow(
                Modifier.fillMaxWidth().testTag(IDENTITIES_SECTION_TAG),
                horizontalArrangement = Arrangement.spacedBy(AppSpacing.sm),
                verticalArrangement = Arrangement.spacedBy(AppSpacing.sm),
                maxItemsInEachRow = 2,
            ) {
                for (identity in identities) {
                    IdentityTile(
                        identity = identity,
                        onOpen = { onOpen(identity) },
                        modifier = Modifier.weight(1f),
                    )
                }
                if (identities.size % 2 == 1) Spacer(Modifier.weight(1f))
            }
        }
    }
}

/** One identity card as a compact tile: its kind icon, title, kind label, and last 4 characters only. */
@Composable
fun IdentityTile(
    identity: StoredIdentity,
    onOpen: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = paletteColor(identity.colorIndex)
    val ending = identity.ending
    Surface(
        color = colors.container,
        contentColor = colors.onContainer,
        shape = AppRadius.rLg,
        modifier = modifier
            .heightIn(min = 96.dp)
            .clip(AppRadius.rLg)
            .clickable(onClick = onOpen)
            .clearAndSetSemantics {
                contentDescription = "${identity.title}, ${identity.kind.label}" +
                    if (ending.isNotEmpty()) ", ending $ending" else ""
                role = Role.Button
                onClick(label = "Open") { onOpen(); true }
            },
    ) {
        Column(Modifier.padding(AppSpacing.md)) {
            Icon(identity.kind.icon, contentDescription = null, modifier = Modifier.size(AppIconSizes.md))
            Spacer(Modifier.height(AppSpacing.sm))
            Text(
                identity.title,
                style = MaterialTheme.typography.titleMedium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                listOfNotNull(
                    identity.kind.label,
                    ending.takeIf { it.isNotEmpty() }?.let { "•• $it" },
                ).joinToString(" · "),
                style = MaterialTheme.typography.bodySmall,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

/**
 * The Wallet's Scanned documents section: heading with Scan / PDF button, followed by list rows
 * summarizing page/photo counts and optional expiry (never displaying or speaking sensitive ID numbers).
 */
@Composable
fun DocumentsSection(
    documents: List<StoredIdentity>,
    onAdd: () -> Unit,
    onOpen: (StoredIdentity) -> Unit,
    modifier: Modifier = Modifier,
    showEmptyPrompt: Boolean = true,
) {
    Column(modifier.fillMaxWidth()) {
        WalletSectionHeader(
            title = "Scanned documents",
            summary = when {
                documents.isEmpty() -> "Store PDF pages or scans encrypted on this device"
                else -> "${documents.size} ${if (documents.size == 1) "document" else "documents"}, encrypted on this device"
            },
            action = { SectionAddButton("Scan / PDF", onAdd) },
        )
        Spacer(Modifier.height(AppSpacing.sm))
        if (documents.isEmpty()) {
            if (showEmptyPrompt) {
                ListSection {
                    item {
                        ListRow(
                            headline = "Scan or import a PDF",
                            supporting = "Keep up to ${StoredIdentity.MAX_PDF_PAGES} pages per document, encrypted on this device.",
                            leading = { LeadingIcon(Icons.Outlined.PictureAsPdf) },
                            onClick = onAdd,
                        )
                    }
                }
            }
        } else {
            ListSection(modifier = Modifier.testTag(DOCUMENTS_SECTION_TAG)) {
                for (doc in documents) {
                    item {
                        val photoCount = listOfNotNull(doc.frontMedia, doc.backMedia).size
                        val attachmentSummary = when {
                            doc.pageMedia.isNotEmpty() ->
                                "${doc.pageMedia.size} ${if (doc.pageMedia.size == 1) "PDF page" else "PDF pages"}"
                            photoCount == 2 -> "Front & back photos"
                            photoCount == 1 -> "1 photo"
                            else -> doc.kind.label
                        }
                        val details = listOfNotNull(
                            attachmentSummary,
                            doc.issuer.takeIf { it.isNotBlank() },
                            doc.expiry?.let { "Valid until ${formatIdentityDate(it)}" },
                        ).joinToString(" · ")
                        ListRow(
                            headline = doc.title,
                            supporting = details,
                            leading = {
                                LeadingIcon(if (doc.pageMedia.isNotEmpty()) Icons.Outlined.PictureAsPdf else doc.kind.icon)
                            },
                            onClick = { onOpen(doc) },
                            modifier = Modifier.clearAndSetSemantics {
                                contentDescription = "${doc.title}, $details"
                                role = Role.Button
                                onClick(label = "Open") { onOpen(doc); true }
                            },
                        )
                    }
                }
            }
        }
    }
}

/**
 * Flippable card visual for an identity card: front shows kind badge, title, masked/revealed number,
 * holder name, and expiry/issuer; back shows an attached scan thumbnail or extra details.
 */
@Composable
fun IdentityCardView(
    identity: StoredIdentity,
    media: VaultMediaStore,
    revealed: Boolean,
    flipped: Boolean,
    onFlipChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = paletteColor(identity.colorIndex)
    FlippableCard(
        modifier = modifier.testTag(IDENTITY_CARD_TAG),
        flipped = flipped,
        onFlipChange = onFlipChange,
        front = {
            Surface(
                color = colors.container,
                contentColor = colors.onContainer,
                shape = AppRadius.rLg,
                modifier = Modifier
                    .fillMaxSize()
                    .border(1.dp, colors.accent.copy(alpha = 0.28f), AppRadius.rLg),
            ) {
                Column(
                    Modifier.fillMaxSize().padding(AppSpacing.lg),
                    verticalArrangement = Arrangement.SpaceBetween,
                ) {
                    Row(
                        Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(AppSpacing.xs),
                            modifier = Modifier.weight(1f),
                        ) {
                            Icon(identity.kind.icon, contentDescription = null, modifier = Modifier.size(AppIconSizes.sm))
                            Text(
                                identity.kind.label,
                                style = MaterialTheme.typography.labelMedium,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        Icon(
                            Icons.Outlined.SwapHoriz,
                            contentDescription = null,
                            modifier = Modifier.size(AppIconSizes.sm),
                        )
                    }
                    Column(verticalArrangement = Arrangement.spacedBy(AppSpacing.xs)) {
                        Text(
                            identity.title,
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        if (identity.number.isNotBlank()) {
                            val shownNumber = if (revealed) identity.number else identity.maskedNumber
                            Text(
                                shownNumber,
                                style = MaterialTheme.typography.titleMedium.copy(fontFamily = FontFamily.Monospace),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier
                                    .testTag(IDENTITY_NUMBER_TAG)
                                    .semantics {
                                        contentDescription = if (revealed) {
                                            "Number ${identity.number.toList().joinToString(" ")}"
                                        } else if (identity.ending.isNotEmpty()) {
                                            "Number ending ${identity.ending}"
                                        } else {
                                            "Number hidden"
                                        }
                                    },
                            )
                        }
                    }
                    Row(
                        Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.Bottom,
                    ) {
                        Text(
                            identity.holderName.ifBlank { identity.issuer },
                            style = MaterialTheme.typography.bodySmall,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f),
                        )
                        val rightMeta = identity.expiry?.let { "Exp ${formatIdentityDate(it)}" }
                            ?: identity.issuer.takeIf { identity.holderName.isNotBlank() && it.isNotBlank() }
                        if (rightMeta != null) {
                            Spacer(Modifier.width(AppSpacing.sm))
                            Text(
                                rightMeta,
                                style = MaterialTheme.typography.labelSmall,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }
            }
        },
        back = {
            Surface(
                color = colors.container,
                contentColor = colors.onContainer,
                shape = AppRadius.rLg,
                modifier = Modifier
                    .fillMaxSize()
                    .border(1.dp, colors.accent.copy(alpha = 0.28f), AppRadius.rLg),
            ) {
                val previewMedia = identity.backMedia ?: identity.frontMedia ?: identity.pageMedia.firstOrNull()
                Row(
                    Modifier.fillMaxSize().padding(AppSpacing.lg),
                    horizontalArrangement = Arrangement.spacedBy(AppSpacing.md),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    if (previewMedia != null) {
                        VaultMediaThumbnail(
                            media = media,
                            mediaName = previewMedia,
                            modifier = Modifier.size(width = 72.dp, height = 96.dp),
                        )
                    }
                    Column(
                        Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(AppSpacing.xs),
                    ) {
                        Text(
                            identity.issuer.ifBlank { identity.kind.label },
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        if (identity.expiry != null) {
                            Text(
                                "Valid until ${formatIdentityDate(identity.expiry)}",
                                style = MaterialTheme.typography.bodySmall,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        if (identity.extraFields.isNotEmpty()) {
                            val firstExtra = identity.extraFields.entries.first()
                            Text(
                                "${firstExtra.key}: ${if (revealed) firstExtra.value else "••••"}",
                                style = MaterialTheme.typography.bodySmall,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        } else if (identity.note.isNotBlank()) {
                            Text(
                                identity.note,
                                style = MaterialTheme.typography.bodySmall,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                            )
                        } else {
                            Text(
                                "Tap card to show front",
                                style = MaterialTheme.typography.bodySmall,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }
            }
        },
    )
}

/**
 * Expandable detail sheet for one [StoredIdentity]: flippable card preview, masked-by-default number
 * with Show/Hide toggle, attached photos and PDF pages opening in full-screen [PictureViewer],
 * Copy details, 1-tap expiry reminder, Edit, and Delete.
 */
@Composable
fun IdentitySheet(
    identity: StoredIdentity,
    media: VaultMediaStore,
    onAction: (IdentityAction?) -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    var flipped by remember { mutableStateOf(false) }
    var revealed by remember { mutableStateOf(false) }
    var viewingMedia by remember { mutableStateOf<Pair<String, String>?>(null) }

    val hasCopyableDetails = identity.number.isNotBlank() ||
        identity.holderName.isNotBlank() ||
        identity.issuer.isNotBlank() ||
        identity.expiry != null ||
        identity.extraFields.values.any { it.isNotBlank() }

    Column(
        Modifier
            .verticalScroll(rememberScrollState())
            .padding(start = AppSpacing.xl, end = AppSpacing.xl, bottom = AppSpacing.xl),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(
            identity.title,
            style = MaterialTheme.typography.headlineSmall,
            modifier = Modifier.semantics { heading() },
        )
        Text(
            listOfNotNull(identity.kind.label, identity.issuer.takeIf { it.isNotBlank() }).joinToString(" · "),
            style = MaterialTheme.typography.bodyMedium,
            color = scheme.onSurfaceVariant,
        )
        Spacer(Modifier.height(AppSpacing.lg))
        IdentityCardView(
            identity = identity,
            media = media,
            revealed = revealed,
            flipped = flipped,
            onFlipChange = { flipped = it },
            modifier = Modifier.widthIn(max = 440.dp),
        )
        if (identity.number.isNotBlank()) {
            Spacer(Modifier.height(AppSpacing.md))
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(AppSpacing.sm),
            ) {
                if (flipped) {
                    Text(
                        if (revealed) identity.number else identity.maskedNumber,
                        style = MaterialTheme.typography.titleMedium.copy(fontFamily = FontFamily.Monospace),
                        modifier = Modifier.semantics {
                            contentDescription = if (revealed) {
                                "Number ${identity.number.toList().joinToString(" ")}"
                            } else if (identity.ending.isNotEmpty()) {
                                "Number ending ${identity.ending}"
                            } else {
                                "Number hidden"
                            }
                        },
                    )
                }
                TextButton(onClick = { revealed = !revealed }) {
                    Icon(
                        if (revealed) Icons.Outlined.VisibilityOff else Icons.Outlined.Visibility,
                        contentDescription = null,
                        modifier = Modifier.size(ButtonDefaults.IconSize),
                    )
                    Spacer(Modifier.width(AppSpacing.xs))
                    Text(if (revealed) "Hide" else "Show")
                }
                TextButton(onClick = { flipped = !flipped }) {
                    Icon(
                        Icons.Outlined.SwapHoriz,
                        contentDescription = null,
                        modifier = Modifier.size(ButtonDefaults.IconSize),
                    )
                    Spacer(Modifier.width(AppSpacing.xs))
                    Text(if (flipped) "Show front" else "Show back")
                }
            }
        }
        val hasDetails = identity.holderName.isNotBlank() ||
            identity.issuer.isNotBlank() ||
            identity.expiry != null ||
            identity.extraFields.isNotEmpty() ||
            identity.note.isNotBlank()
        if (hasDetails) {
            Spacer(Modifier.height(AppSpacing.lg))
            ListSection(title = "Details") {
                if (identity.holderName.isNotBlank()) {
                    item {
                        ListRow(
                            headline = identity.holderName,
                            supporting = "Holder name",
                            leading = { LeadingIcon(Icons.Outlined.Person) },
                        )
                    }
                }
                if (identity.issuer.isNotBlank()) {
                    item {
                        ListRow(
                            headline = identity.issuer,
                            supporting = "Issuer",
                            leading = { LeadingIcon(Icons.Outlined.AccountBalance) },
                        )
                    }
                }
                if (identity.expiry != null) {
                    item {
                        ListRow(
                            headline = formatIdentityDate(identity.expiry),
                            supporting = "Valid until",
                            leading = { LeadingIcon(Icons.Outlined.CalendarMonth) },
                        )
                    }
                }
                for ((key, value) in identity.extraFields) {
                    if (value.isBlank()) continue
                    item {
                        ListRow(
                            headline = if (revealed) value else "••••",
                            supporting = key,
                        )
                    }
                }
                if (identity.note.isNotBlank()) {
                    item {
                        ListRow(
                            headline = identity.note,
                            supporting = "Note",
                            supportingMaxLines = 3,
                        )
                    }
                }
            }
        }
        val hasMedia = identity.frontMedia != null || identity.backMedia != null || identity.pageMedia.isNotEmpty()
        if (hasMedia) {
            Spacer(Modifier.height(AppSpacing.lg))
            ListSection(title = "Photos & scans") {
                identity.frontMedia?.let { name ->
                    item {
                        ListRow(
                            headline = "Front photo",
                            supporting = "Tap to view full screen",
                            leading = { VaultMediaThumbnail(media, name) },
                            onClick = { viewingMedia = "${identity.title} · Front" to name },
                        )
                    }
                }
                identity.backMedia?.let { name ->
                    item {
                        ListRow(
                            headline = "Back photo",
                            supporting = "Tap to view full screen",
                            leading = { VaultMediaThumbnail(media, name) },
                            onClick = { viewingMedia = "${identity.title} · Back" to name },
                        )
                    }
                }
                identity.pageMedia.forEachIndexed { index, name ->
                    item {
                        ListRow(
                            headline = "Page ${index + 1}",
                            supporting = "Scanned PDF page · Tap to view",
                            leading = { VaultMediaThumbnail(media, name) },
                            onClick = { viewingMedia = "${identity.title} · Page ${index + 1}" to name },
                        )
                    }
                }
            }
        }
        if (hasCopyableDetails) {
            Spacer(Modifier.height(AppSpacing.lg))
            ListSection {
                item {
                    ListRow(
                        headline = "Copy details",
                        supporting = "Copy fields to clipboard with auto-clear",
                        leading = { LeadingIcon(Icons.Outlined.ContentCopy) },
                        onClick = { onAction(IdentityAction.Copy) },
                    )
                }
                if (identity.expiry != null) {
                    val leadDays = identity.kind.expiryReminderDays ?: DEFAULT_EXPIRY_REMINDER_DAYS
                    item {
                        ListRow(
                            headline = "Remind before expiry",
                            supporting = "Set a reminder $leadDays days before ${formatIdentityDate(identity.expiry)}",
                            leading = { LeadingIcon(Icons.Outlined.NotificationAdd) },
                            onClick = { onAction(IdentityAction.RemindExpiry) },
                        )
                    }
                }
            }
        }
        Spacer(Modifier.height(AppSpacing.lg))
        ConnectedButtonGroup(
            buttons = listOf(
                GroupButton("Edit", Icons.Outlined.Edit, scheme.surfaceContainerHighest, scheme.onSurface) {
                    onAction(IdentityAction.Edit)
                },
                GroupButton("Delete", Icons.Outlined.DeleteOutline, scheme.surfaceContainerHighest, scheme.error) {
                    onAction(IdentityAction.Delete)
                },
            ),
            modifier = Modifier.fillMaxWidth(),
        )
    }

    viewingMedia?.let { (viewerTitle, mediaName) ->
        VaultMediaViewer(
            title = viewerTitle,
            media = media,
            mediaName = mediaName,
            onDismiss = { viewingMedia = null },
        )
    }
}

/**
 * Add or edit sheet for a [StoredIdentity]: kind, title, holder name, number (autofill opted out),
 * issuer, optional expiry date, note, colour swatch, and encrypted photo/PDF attachments.
 */
@Composable
fun IdentityFormSheet(
    existing: StoredIdentity?,
    initialKind: IdentityKind = IdentityKind.Pan,
    media: VaultMediaStore,
    photoTarget: (() -> Pair<File, Uri>)?,
    onDone: (StoredIdentity?) -> Unit,
) {
    val lock = LocalAppContainer.current.lock
    val overlays = LocalOverlays.current
    val haptics = rememberAppHaptics()
    val scope = rememberCoroutineScope()
    val scheme = MaterialTheme.colorScheme

    var kind by remember { mutableStateOf(existing?.kind ?: initialKind) }
    var title by remember { mutableStateOf(existing?.title.orEmpty()) }
    var holderName by remember { mutableStateOf(existing?.holderName.orEmpty()) }
    var number by remember { mutableStateOf(existing?.number.orEmpty()) }
    var issuer by remember { mutableStateOf(existing?.issuer.orEmpty()) }
    var expiry by remember { mutableStateOf(existing?.expiry) }
    var colorIndex by remember { mutableIntStateOf(existing?.colorIndex ?: 0) }
    var note by remember { mutableStateOf(existing?.note.orEmpty()) }
    var frontMedia by remember { mutableStateOf(existing?.frontMedia) }
    var backMedia by remember { mutableStateOf(existing?.backMedia) }
    var pageMedia by remember { mutableStateOf(existing?.pageMedia.orEmpty()) }

    var pickingDate by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    var attachmentMessage by remember { mutableStateOf<String?>(null) }
    var attachmentError by remember { mutableStateOf<String?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    var viewingMedia by remember { mutableStateOf<Pair<String, String>?>(null) }
    var captureSide by rememberSaveable { mutableStateOf(SIDE_FRONT) }
    var gallerySide by rememberSaveable { mutableStateOf(SIDE_FRONT) }

    val initialSnapshot = remember {
        listOf(kind, title, holderName, number, issuer, expiry, colorIndex, note, frontMedia, backMedia, pageMedia)
            .joinToString("|")
    }
    val dirty = listOf(kind, title, holderName, number, issuer, expiry, colorIndex, note, frontMedia, backMedia, pageMedia)
        .joinToString("|") != initialSnapshot
    DiscardChangesGuard(
        dirty = dirty,
        saving = busy,
        isEditing = existing != null,
        keptMessage = "The item stays as it was.",
    )

    fun attachCapturedPhoto(file: File, side: String) {
        busy = true
        attachmentError = null
        attachmentMessage = null
        scope.launch {
            try {
                val saved = media.saveImageFile(file)
                if (saved != null) {
                    if (side == SIDE_FRONT) frontMedia = saved else backMedia = saved
                    attachmentMessage = if (side == SIDE_FRONT) "Front photo encrypted and attached." else "Back photo encrypted and attached."
                    haptics.success()
                } else {
                    attachmentError = "Couldn't read that photo. Try again."
                }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                attachmentError = "Couldn't save that photo. Try again."
            } finally {
                withContext(Dispatchers.IO) { file.delete() }
                busy = false
            }
        }
    }

    fun attachGalleryPhoto(uri: Uri, side: String) {
        busy = true
        attachmentError = null
        attachmentMessage = null
        scope.launch {
            try {
                val saved = media.saveImage(uri)
                if (saved != null) {
                    if (side == SIDE_FRONT) frontMedia = saved else backMedia = saved
                    attachmentMessage = if (side == SIDE_FRONT) "Front photo encrypted and attached." else "Back photo encrypted and attached."
                    haptics.success()
                } else {
                    attachmentError = "Couldn't open that image. Try another one."
                }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                attachmentError = "Couldn't attach that image. Try again."
            } finally {
                busy = false
            }
        }
    }

    fun importPdf(uri: Uri) {
        busy = true
        attachmentError = null
        attachmentMessage = null
        scope.launch {
            try {
                var currentPassword: String? = null
                var passwordError: String? = null
                while (true) {
                    when (val result = media.savePdfPages(uri, currentPassword)) {
                        is PdfImportResult.Pages -> {
                            pageMedia = result.mediaNames
                            attachmentMessage = if (result.totalPages > result.mediaNames.size) {
                                "Imported first ${result.mediaNames.size} of ${result.totalPages} pages"
                            } else {
                                "Imported ${result.mediaNames.size} ${if (result.mediaNames.size == 1) "page" else "pages"}"
                            }
                            haptics.success()
                            break
                        }
                        PdfImportResult.PasswordRequired -> {
                            val entered = overlays.sheet<String> { dismiss ->
                                PdfPasswordSheet(error = passwordError, onDone = dismiss)
                            } ?: break
                            currentPassword = entered
                            passwordError = "That password didn't open the PDF. Try again."
                        }
                        PdfImportResult.PasswordUnsupportedOnAndroid -> {
                            attachmentError = PDF_PASSWORD_UNSUPPORTED_MESSAGE
                            break
                        }
                        is PdfImportResult.Failed -> {
                            attachmentError = result.reason
                            break
                        }
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                attachmentError = "Couldn't import that PDF. Try again."
            } finally {
                busy = false
            }
        }
    }

    val launchCamera = photoTarget?.let { targetFactory ->
        rememberCameraCapture(
            lock = lock,
            newTarget = targetFactory,
            onCaptured = { file, _ -> attachCapturedPhoto(file, captureSide) },
            onLaunchError = { attachmentError = "Couldn't open the camera on this phone." },
        )
    }
    val galleryPicker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) attachGalleryPhoto(uri, gallerySide)
    }
    val pdfPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) importPdf(uri)
    }

    fun pickPhoto(side: String) {
        gallerySide = side
        attachmentError = null
        lock.expectExternalActivity()
        try {
            galleryPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
        } catch (_: Exception) {
            lock.cancelExternalActivity()
            attachmentError = "Couldn't open your pictures on this phone."
        }
    }

    fun pickPdf() {
        attachmentError = null
        lock.expectExternalActivity()
        try {
            pdfPicker.launch(arrayOf("application/pdf"))
        } catch (_: Exception) {
            lock.cancelExternalActivity()
            attachmentError = "Couldn't open the file picker on this phone."
        }
    }

    fun save() {
        val now = LocalDateTime.now()
        val candidate = StoredIdentity(
            id = existing?.id ?: UUID.randomUUID().toString(),
            kind = kind,
            title = title.trim(),
            holderName = holderName.trim(),
            number = number.trim(),
            issuer = issuer.trim(),
            issuedOn = existing?.issuedOn,
            expiry = expiry,
            colorIndex = colorIndex,
            frontMedia = frontMedia,
            backMedia = backMedia,
            pageMedia = pageMedia,
            extraFields = existing?.extraFields.orEmpty(),
            note = note.trim(),
            createdAt = existing?.createdAt ?: now,
            updatedAt = now,
        )
        error = candidate.fault()
        if (error != null) return
        haptics.success()
        onDone(candidate)
    }

    val isDocument = kind == IdentityKind.Document
    EditorSheet(
        title = when {
            existing != null -> "Edit ${if (isDocument) "document" else "ID"}"
            isDocument -> "New document"
            else -> "New ID card"
        },
        saveLabel = if (existing == null) "Save" else "Save changes",
        onSave = ::save,
        saving = busy,
        errorText = error,
    ) {
        ChoiceDropdownField(
            label = "Kind",
            options = IdentityKind.entries.map { ChoiceOption(it, it.label, it.icon) },
            selected = kind,
            onSelect = { kind = it },
        )
        Spacer(Modifier.height(AppSpacing.lg))
        OutlinedTextField(
            value = title,
            onValueChange = { if (it.length <= StoredIdentity.MAX_TITLE) title = it },
            modifier = Modifier.fillMaxWidth(),
            label = { Text("Title") },
            placeholder = { Text("e.g. PAN card, Passport, Health policy") },
            singleLine = true,
            keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Words),
            colors = typedFieldColors(),
            shape = TonalFieldShape,
        )
        Spacer(Modifier.height(AppSpacing.lg))
        OutlinedTextField(
            value = holderName,
            onValueChange = { if (it.length <= StoredIdentity.MAX_HOLDER) holderName = it },
            modifier = Modifier.fillMaxWidth(),
            label = { Text("Holder name") },
            placeholder = { Text("Name printed on the card") },
            singleLine = true,
            keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Words),
            colors = typedFieldColors(),
            shape = TonalFieldShape,
        )
        Spacer(Modifier.height(AppSpacing.lg))
        OutlinedTextField(
            value = number,
            onValueChange = { if (it.length <= StoredIdentity.MAX_NUMBER) number = it },
            modifier = Modifier
                .fillMaxWidth()
                .semantics { contentDataType = ContentDataType.None },
            label = { Text("Number") },
            placeholder = { Text("ID or document number") },
            singleLine = true,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Ascii, autoCorrectEnabled = false),
            colors = typedFieldColors(),
            shape = TonalFieldShape,
        )
        Spacer(Modifier.height(AppSpacing.lg))
        OutlinedTextField(
            value = issuer,
            onValueChange = { if (it.length <= StoredIdentity.MAX_ISSUER) issuer = it },
            modifier = Modifier.fillMaxWidth(),
            label = { Text("Issuer") },
            placeholder = { Text("e.g. Income Tax Dept, UIDAI, RTO") },
            singleLine = true,
            keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Words),
            colors = typedFieldColors(),
            shape = TonalFieldShape,
        )
        Spacer(Modifier.height(AppSpacing.lg))
        PickerFieldRow(
            first = PickerField(
                label = "Expiry date",
                value = expiry?.let(::formatIdentityDate) ?: "No expiry date",
                onOpen = { pickingDate = true },
            ),
        )
        if (expiry != null) {
            TextButton(onClick = { expiry = null }) {
                Icon(Icons.Outlined.Close, contentDescription = null, modifier = Modifier.size(ButtonDefaults.IconSize))
                Spacer(Modifier.width(AppSpacing.xs))
                Text("Clear expiry date")
            }
        }
        Spacer(Modifier.height(AppSpacing.lg))
        Text("Colour", style = MaterialTheme.typography.labelLarge, color = scheme.onSurfaceVariant)
        Spacer(Modifier.height(AppSpacing.sm))
        Row(Modifier.selectableGroup(), horizontalArrangement = Arrangement.spacedBy(AppSpacing.sm)) {
            for (i in 0 until IDENTITY_COLORS) {
                val swatch = paletteColor(i)
                val chosen = i == colorIndex
                Box(
                    Modifier
                        .size(40.dp)
                        .clip(CircleShape)
                        .background(swatch.container)
                        .border(if (chosen) 3.dp else 1.dp, if (chosen) swatch.accent else scheme.outlineVariant, CircleShape)
                        .selectable(selected = chosen, role = Role.RadioButton, onClick = { colorIndex = i })
                        .semantics { contentDescription = "Colour ${i + 1}" },
                    contentAlignment = Alignment.Center,
                ) {
                    if (chosen) {
                        Icon(
                            Icons.Rounded.Check,
                            contentDescription = null,
                            tint = swatch.onContainer,
                            modifier = Modifier.size(AppIconSizes.md),
                        )
                    }
                }
            }
        }
        Spacer(Modifier.height(AppSpacing.lg))
        Text("Photos & PDF scans", style = MaterialTheme.typography.labelLarge, color = scheme.onSurfaceVariant)
        Spacer(Modifier.height(AppSpacing.sm))
        AttachmentSideControl(
            label = "Front photo",
            mediaName = frontMedia,
            media = media,
            busy = busy,
            canTakePhoto = launchCamera != null,
            onTakePhoto = {
                captureSide = SIDE_FRONT
                launchCamera?.invoke()
            },
            onChoosePhoto = { pickPhoto(SIDE_FRONT) },
            onView = { frontMedia?.let { viewingMedia = "Front photo" to it } },
            onRemove = { frontMedia = null },
        )
        Spacer(Modifier.height(AppSpacing.sm))
        AttachmentSideControl(
            label = "Back photo",
            mediaName = backMedia,
            media = media,
            busy = busy,
            canTakePhoto = launchCamera != null,
            onTakePhoto = {
                captureSide = SIDE_BACK
                launchCamera?.invoke()
            },
            onChoosePhoto = { pickPhoto(SIDE_BACK) },
            onView = { backMedia?.let { viewingMedia = "Back photo" to it } },
            onRemove = { backMedia = null },
        )
        Spacer(Modifier.height(AppSpacing.sm))
        ListSection {
            item {
                ListRow(
                    headline = if (pageMedia.isEmpty()) "Attach PDF pages" else "Replace PDF pages",
                    supporting = if (pageMedia.isEmpty()) {
                        "Imports up to ${StoredIdentity.MAX_PDF_PAGES} pages encrypted on this device"
                    } else {
                        "${pageMedia.size} ${if (pageMedia.size == 1) "page" else "pages"} attached"
                    },
                    leading = { LeadingIcon(Icons.Outlined.PictureAsPdf) },
                    trailing = if (pageMedia.isNotEmpty()) {
                        {
                            IconButton(onClick = { pageMedia = emptyList() }, enabled = !busy) {
                                Icon(Icons.Outlined.DeleteOutline, contentDescription = "Remove PDF pages")
                            }
                        }
                    } else {
                        null
                    },
                    onClick = if (!busy) ::pickPdf else null,
                )
            }
            pageMedia.forEachIndexed { index, name ->
                item {
                    ListRow(
                        headline = "Page ${index + 1}",
                        supporting = "Tap to preview",
                        leading = { VaultMediaThumbnail(media, name) },
                        onClick = { viewingMedia = "Page ${index + 1}" to name },
                    )
                }
            }
        }
        attachmentMessage?.let { msg ->
            Spacer(Modifier.height(AppSpacing.xs))
            Text(
                msg,
                style = MaterialTheme.typography.bodySmall,
                color = scheme.onSurfaceVariant,
                modifier = Modifier.politeLiveRegion(),
            )
        }
        attachmentError?.let { err ->
            Spacer(Modifier.height(AppSpacing.xs))
            Text(
                err,
                style = MaterialTheme.typography.bodySmall,
                color = scheme.error,
                modifier = Modifier.politeLiveRegion(),
            )
        }
        Spacer(Modifier.height(AppSpacing.lg))
        OutlinedTextField(
            value = note,
            onValueChange = { if (it.length <= StoredIdentity.MAX_NOTE) note = it },
            modifier = Modifier.fillMaxWidth(),
            label = { Text("Note") },
            minLines = 1,
            maxLines = 3,
            keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
            colors = typedFieldColors(),
            shape = TonalFieldShape,
        )
    }

    if (pickingDate) {
        DatePickerDialogFor(
            initial = expiry ?: LocalDate.now().plusYears(5),
            earliest = LocalDate.now().minusYears(5),
            yearsAhead = 30,
            onPicked = {
                pickingDate = false
                expiry = it
            },
            onDismiss = { pickingDate = false },
        )
    }

    viewingMedia?.let { (viewerTitle, mediaName) ->
        VaultMediaViewer(
            title = viewerTitle,
            media = media,
            mediaName = mediaName,
            onDismiss = { viewingMedia = null },
        )
    }
}

private const val SIDE_FRONT = "front"
private const val SIDE_BACK = "back"

@Composable
private fun AttachmentSideControl(
    label: String,
    mediaName: String?,
    media: VaultMediaStore,
    busy: Boolean,
    canTakePhoto: Boolean,
    onTakePhoto: () -> Unit,
    onChoosePhoto: () -> Unit,
    onView: () -> Unit,
    onRemove: () -> Unit,
) {
    if (mediaName != null) {
        ListSection {
            item {
                ListRow(
                    headline = label,
                    supporting = "Encrypted · Tap to view",
                    leading = { VaultMediaThumbnail(media, mediaName) },
                    trailing = {
                        IconButton(onClick = onRemove, enabled = !busy) {
                            Icon(Icons.Outlined.DeleteOutline, contentDescription = "Remove $label")
                        }
                    },
                    onClick = onView,
                )
            }
        }
    } else {
        ListSection {
            item {
                Column(Modifier.fillMaxWidth().padding(horizontal = AppSpacing.lg, vertical = AppSpacing.sm)) {
                    Text(label, style = MaterialTheme.typography.titleSmall)
                    Row(horizontalArrangement = Arrangement.spacedBy(AppSpacing.sm)) {
                        if (canTakePhoto) {
                            TextButton(enabled = !busy, onClick = onTakePhoto) {
                                Icon(Icons.Outlined.PhotoCamera, contentDescription = null, modifier = Modifier.size(ButtonDefaults.IconSize))
                                Spacer(Modifier.width(AppSpacing.xs))
                                Text("Take photo")
                            }
                        }
                        TextButton(enabled = !busy, onClick = onChoosePhoto) {
                            Icon(Icons.Outlined.PhotoLibrary, contentDescription = null, modifier = Modifier.size(ButtonDefaults.IconSize))
                            Spacer(Modifier.width(AppSpacing.xs))
                            Text("Choose photo")
                        }
                    }
                }
            }
        }
    }
}

/** Bottom sheet asking for a PDF password when Android 15+ reports [PdfImportResult.PasswordRequired]. */
@Composable
internal fun PdfPasswordSheet(error: String?, onDone: (String?) -> Unit) {
    var password by remember { mutableStateOf("") }
    var visible by remember { mutableStateOf(false) }
    var problem by remember { mutableStateOf(error) }
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { runCatching { focus.requestFocus() } }

    fun submit() {
        if (password.isEmpty()) {
            problem = "Enter the PDF password."
        } else {
            onDone(password)
        }
    }

    EditorSheet(
        title = "Unlock PDF",
        subtitle = "Enter the password to import encrypted pages from this PDF",
        saveLabel = "Unlock",
        onSave = ::submit,
        errorText = problem,
    ) {
        TonalPasswordField(
            value = password,
            onValueChange = {
                password = it
                problem = null
            },
            modifier = Modifier.focusRequester(focus),
            label = "Password",
            visible = visible,
            onToggleVisible = { visible = !visible },
            imeAction = ImeAction.Done,
            isError = problem != null,
        )
    }
}

/** Opens an encrypted vault JPEG attachment in the full-screen zoomable [PictureViewer], decoded off the main thread. */
@Composable
private fun VaultMediaViewer(
    title: String,
    media: VaultMediaStore,
    mediaName: String,
    onDismiss: () -> Unit,
) {
    val loadBitmap: suspend () -> ImageBitmap? = remember(media, mediaName) {
        {
            withContext(Dispatchers.IO) {
                val bytes = media.readBytes(mediaName) ?: return@withContext null
                try {
                    BitmapFactory.decodeByteArray(bytes, 0, bytes.size)?.asImageBitmap()
                } finally {
                    bytes.fill(0)
                }
            }
        }
    }
    PictureViewer(
        title = title,
        loadBitmap = loadBitmap,
        onDismiss = onDismiss,
    )
}

/** Small downsampled thumbnail decoded off the main thread from an encrypted [VaultMediaStore] blob. */
@Composable
private fun VaultMediaThumbnail(
    media: VaultMediaStore,
    mediaName: String,
    modifier: Modifier = Modifier,
) {
    val scheme = MaterialTheme.colorScheme
    val bitmap by produceState<ImageBitmap?>(null, media, mediaName) {
        value = withContext(Dispatchers.IO) {
            val bytes = media.readBytes(mediaName) ?: return@withContext null
            try {
                val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
                if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return@withContext null
                var sample = 1
                while (maxOf(bounds.outWidth, bounds.outHeight) / sample > THUMBNAIL_MAX_SIDE) sample *= 2
                val opts = BitmapFactory.Options().apply { inSampleSize = sample }
                BitmapFactory.decodeByteArray(bytes, 0, bytes.size, opts)?.asImageBitmap()
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                null
            } catch (_: OutOfMemoryError) {
                null
            } finally {
                bytes.fill(0)
            }
        }
    }
    Box(
        modifier
            .size(width = 48.dp, height = 64.dp)
            .clip(AppRadius.rSm)
            .background(scheme.secondaryContainer),
        contentAlignment = Alignment.Center,
    ) {
        if (bitmap != null) {
            Image(
                bitmap!!,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
        } else {
            Icon(
                Icons.Outlined.Image,
                contentDescription = null,
                tint = scheme.onSecondaryContainer,
                modifier = Modifier.size(AppIconSizes.md),
            )
        }
    }
}
