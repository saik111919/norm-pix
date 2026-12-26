package com.example.normpix.wallet.clipboard

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CalendarMonth
import androidx.compose.material.icons.outlined.CreditCard
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.Person
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.vector.ImageVector
import com.example.normpix.settings.ClipboardTimeout
import com.example.normpix.wallet.StoredCard

/** What a row shows of a detail before it is copied: the number and CVV never appear in full. */
internal fun CardField.preview(card: StoredCard): String = when (this) {
    CardField.Number -> "•••• •••• •••• ${card.last4}"
    CardField.Holder -> card.cardholderName
    CardField.Expiry -> valueOf(card)
    CardField.Cvv -> "•".repeat(card.cvv.length.coerceAtLeast(3))
}

private val CardField.icon: ImageVector
    get() = when (this) {
        CardField.Number -> Icons.Outlined.CreditCard
        CardField.Holder -> Icons.Outlined.Person
        CardField.Expiry -> Icons.Outlined.CalendarMonth
        CardField.Cvv -> Icons.Outlined.Lock
    }

/** What the user is told after a copy, and what a screen reader announces. */
fun copiedMessage(field: CardField, timeout: ClipboardTimeout): String =
    copiedFieldMessage(field.label, timeout)

/**
 * "Copy card details": the four things a card can give (three, for a card kept without a CVV), each one tap. Copying one
 * never reveals the card on screen, and the number and CVV are masked here too. [onCopy] does the copy and says whether
 * it worked.
 */
@Composable
fun CardCopySheet(
    card: StoredCard,
    timeout: ClipboardTimeout,
    onCopy: (CardField) -> Boolean,
    onDone: () -> Unit,
) {
    val fields = remember(card) {
        CardField.entries
            .filter { it != CardField.Cvv || card.hasCvv }
            .map { field ->
                CopyFieldItem(
                    id = field.name,
                    label = field.label,
                    preview = field.preview(card),
                    value = field.valueOf(card),
                    icon = field.icon,
                    sensitive = field == CardField.Number || field == CardField.Cvv,
                )
            }
    }
    CopyFieldsSheet(
        title = "Copy card details",
        subtitle = "${card.bankName} •••• ${card.last4}",
        fields = fields,
        timeout = timeout,
        onCopy = { item -> onCopy(CardField.valueOf(item.id)) },
        onDone = onDone,
    )
}
