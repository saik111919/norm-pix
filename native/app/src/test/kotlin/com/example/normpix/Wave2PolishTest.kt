package com.example.normpix

import androidx.test.core.app.ApplicationProvider
import com.example.normpix.finance.data.FinanceDatabase
import com.example.normpix.finance.domain.TransactionType
import com.example.normpix.finance.domain.label
import com.example.normpix.finance.domain.shortDate
import com.example.normpix.finance.domain.timeLabel
import com.example.normpix.settings.CustomFont
import com.example.normpix.storage.rawQuery
import java.io.ByteArrayInputStream
import java.io.File
import java.time.LocalDateTime
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** Guards Wave 2 surgical-polish invariants: one-time onOpen brand migration, pure domain date labels, and zip header check. */
@RunWith(RobolectricTestRunner::class)
class Wave2PolishTest {
    @Test
    fun `FinanceDatabase onOpen marks brand icon migration complete and does not re-run it`() {
        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        val dbName = "wave2_brand_meta_${System.nanoTime()}.db"
        try {
            FinanceDatabase(context, name = dbName).use { first ->
                val writable = first.writableDatabase
                val flag = writable.rawQuery("SELECT value FROM meta WHERE key = 'brand_icons_migrated'", null)
                    .use { if (it.moveToFirst()) it.getString(0) else null }
                assertEquals("1", flag)
                // Manually alter a brand category's icon after the one-time migration has already run.
                writable.execSQL("UPDATE categories SET icon = 'custom_keep' WHERE LOWER(TRIM(name)) = 'netflix'")
            }
            // Re-opening must see the meta flag and skip the 66-row UPDATE loop, leaving the custom icon intact.
            FinanceDatabase(context, name = dbName).use { second ->
                val icon = second.readableDatabase.rawQuery(
                    "SELECT icon FROM categories WHERE LOWER(TRIM(name)) = 'netflix'",
                    null,
                ).use { if (it.moveToFirst()) it.getString(0) else null }
                // If Netflix was seeded, its custom icon stays untouched; either way the meta flag remains 1.
                if (icon != null) assertEquals("custom_keep", icon)
                val flag = second.readableDatabase.rawQuery("SELECT value FROM meta WHERE key = 'brand_icons_migrated'", null)
                    .use { if (it.moveToFirst()) it.getString(0) else null }
                assertEquals("1", flag)
            }
        } finally {
            context.deleteDatabase(dbName)
        }
    }

    @Test
    fun `domain DateLabels matches finance ui FinanceFormat without ui dependency`() {
        val now = LocalDateTime.of(2026, 12, 26, 14, 30)
        val sameYear = LocalDateTime.of(2026, 9, 12, 18, 30)
        val otherYear = LocalDateTime.of(2025, 9, 12, 9, 5)
        assertEquals("Expense", TransactionType.Expense.label)
        assertEquals("Income", TransactionType.Income.label)
        assertEquals("Transfer", TransactionType.Transfer.label)
        assertEquals(com.example.normpix.finance.ui.shortDate(sameYear, now), shortDate(sameYear, now))
        assertEquals(com.example.normpix.finance.ui.shortDate(otherYear, now), shortDate(otherYear, now))
        assertEquals(com.example.normpix.finance.ui.timeLabel(sameYear, is24Hour = true), timeLabel(sameYear, is24Hour = true))
        assertEquals(com.example.normpix.finance.ui.timeLabel(otherYear, is24Hour = false), timeLabel(otherYear, is24Hour = false))
    }

    @Test
    fun `CustomFont recognizes a zip header and rejects non-font payloads cleanly`() {
        val tmp = File.createTempFile("wave2_font_", ".ttf")
        try {
            assertTrue(CustomFont.hasZipHeader(byteArrayOf('P'.code.toByte(), 'K'.code.toByte(), 3, 4)))
            val result = CustomFont.install(ByteArrayInputStream(byteArrayOf(0, 1, 2, 3)), tmp) { true }
            assertEquals(com.example.normpix.settings.FontInstall.NotAFont, result)
        } finally {
            tmp.delete()
        }
    }
}
