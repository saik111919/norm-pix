package com.example.normpix.finance.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.Payments
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import com.example.normpix.finance.data.PurchaseEmiRequest
import com.example.normpix.finance.domain.AccountKind
import com.example.normpix.finance.domain.Category
import com.example.normpix.finance.domain.CategoryType
import com.example.normpix.finance.domain.FinanceTransaction
import com.example.normpix.finance.domain.INDIAN_CC_EMI_GST_BP
import com.example.normpix.finance.domain.MAX_LOAN_MONTHS
import com.example.normpix.finance.domain.MAX_LOAN_RATE_BP
import com.example.normpix.finance.domain.MAX_LOAN_TAX_BP
import com.example.normpix.finance.domain.MoneyFormatter
import com.example.normpix.finance.domain.PayoffMonths
import com.example.normpix.finance.domain.TransactionType
import com.example.normpix.finance.domain.emiInterestCategoryOrFallback
import com.example.normpix.finance.domain.loanSchedule
import com.example.normpix.finance.domain.minorToInputText
import com.example.normpix.finance.domain.monthsToPay
import com.example.normpix.finance.domain.parseMinorUnits
import com.example.normpix.finance.domain.parseRateBp
import com.example.normpix.finance.domain.quotePurchaseEmi
import com.example.normpix.finance.domain.rateText
import com.example.normpix.finance.domain.taxOnAmount
import com.example.normpix.ui.components.DiscardChangesGuard
import com.example.normpix.ui.components.EditorSheet
import com.example.normpix.ui.components.Icon
import com.example.normpix.ui.components.LocalOverlays
import com.example.normpix.ui.components.politeLiveRegion
import com.example.normpix.ui.components.rememberAppHaptics
import com.example.normpix.ui.theme.AppIconSizes
import com.example.normpix.ui.theme.AppRadius
import com.example.normpix.ui.theme.AppSpacing
import com.example.normpix.ui.theme.StatusTone
import com.example.normpix.ui.theme.resolve
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import kotlinx.coroutines.launch

/** Pre-filled fields handed from the new-expense editor when the user switches to "Pay in EMIs". */
@Immutable
data class PurchaseEmiSeed(
    val fundingAccountId: Long? = null,
    val amount: Long? = null,
    val categoryId: Long? = null,
    val payee: String? = null,
    val note: String? = null,
    val occurredAt: LocalDateTime? = null,
    val personId: Long? = null,
    val tagIds: Set<Long> = emptySet(),
    val pictureEdit: PictureEdit = PictureEdit.Unchanged,
)

private enum class EmiPlanMode { Standard, NoCost }

private val TENURE_PRESETS = listOf(3, 6, 9, 12, 18, 24)
private const val DEFAULT_TENURE_MONTHS = "6"
private const val DEFAULT_CARD_RATE = "15"

private data class LiveEmiSummary(
    val financedPrincipal: Long,
    val upfrontDiscount: Long,
    val monthlyEmi: Long,
    val firstMonthTax: Long,
    val totalInterest: Long,
    val totalTax: Long,
    val processingFeeTotal: Long,
    val processingFeeTax: Long,
    val extraCost: Long,
)

/**
 * Bottom sheet for setting up a bulk-purchase or credit-card EMI, supporting two modes:
 * 1. **New purchase on EMI** ([convertFrom] is null): records the purchase, optional down payment, optional processing fee + GST,
 *    and creates the hidden child sub-loan and optional automatic monthly EMI schedule.
 * 2. **Convert an existing expense to EMI** ([convertFrom] is set): locks the purchase amount, category, and source account,
 *    and lets the user configure the EMI plan on top of the existing transaction (or split group when [splitTotal] is provided).
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun PurchaseEmiSheet(
    convertFrom: FinanceTransaction? = null,
    splitTotal: Long? = null,
    fundingAccountId: Long? = null,
    initialAmount: Long? = null,
    initialCategoryId: Long? = null,
    initialPayee: String? = null,
    initialNote: String? = null,
    initialOccurredAt: LocalDateTime? = null,
    initialPersonId: Long? = null,
    initialTagIds: Set<Long> = emptySet(),
    onSave: (PurchaseEmiRequest) -> Unit,
) {
    val finance = rememberFinanceState()
    val overlays = LocalOverlays.current
    val haptics = rememberAppHaptics()
    val scope = rememberCoroutineScope()
    val scheme = MaterialTheme.colorScheme
    val money = finance.money
    val decimals = finance.currency.decimals

    val isConvert = convertFrom != null
    val convertAmount = if (convertFrom != null) (splitTotal ?: convertFrom.amount) else null
    val fundingAccounts = remember(finance.visibleActiveAccounts) {
        finance.visibleActiveAccounts.filter { !it.isLoan }
    }
    val expenseCategories = remember(finance.categories) {
        finance.categoriesOf(CategoryType.Expense)
    }

    val startFundingId = remember(convertFrom, fundingAccountId, fundingAccounts, finance.defaultAccountId) {
        if (convertFrom != null) {
            convertFrom.accountId
        } else {
            fundingAccountId?.takeIf { id -> fundingAccounts.any { it.id == id } }
                ?: finance.defaultAccount?.id?.takeIf { id -> fundingAccounts.any { it.id == id } }
                ?: fundingAccounts.firstOrNull()?.id
        }
    }
    val startFundingAccount = finance.account(startFundingId)
    val startIsCard = startFundingAccount?.kind == AccountKind.Card

    val startCategoryId = remember(convertFrom, initialCategoryId, expenseCategories) {
        val candidate = initialCategoryId ?: convertFrom?.categoryId
        when {
            isConvert && candidate != null -> candidate
            candidate != null && expenseCategories.any { it.id == candidate } -> candidate
            isConvert -> emiInterestCategoryOrFallback(finance.categories)?.id
            else -> null
        }
    }

    val defaultTitle = remember(convertFrom, initialPayee, startCategoryId, finance.categories) {
        convertFrom?.payee?.trim()?.takeIf { it.isNotEmpty() }
            ?: initialPayee?.trim()?.takeIf { it.isNotEmpty() }
            ?: finance.category(startCategoryId)?.name
            ?: ""
    }

    val startPurchaseDate = remember(convertFrom, initialOccurredAt) {
        convertFrom?.occurredAt?.toLocalDate()
            ?: initialOccurredAt?.toLocalDate()
            ?: LocalDate.now()
    }

    var title by remember { mutableStateOf(defaultTitle) }
    var titleTouched by remember { mutableStateOf(defaultTitle.isNotEmpty()) }
    var selectedFundingId by remember { mutableStateOf(startFundingId) }
    var categoryId by remember { mutableStateOf(startCategoryId) }
    var amountText by remember {
        mutableStateOf(
            initialAmount?.takeIf { it > 0L }?.let { minorToInputText(it, decimals) }.orEmpty(),
        )
    }
    var downPaymentText by remember { mutableStateOf("") }
    var purchaseDate by remember { mutableStateOf(startPurchaseDate) }
    var pickingPurchaseDate by remember { mutableStateOf(false) }

    var planMode by remember { mutableStateOf(EmiPlanMode.Standard) }
    var tenureText by remember { mutableStateOf(DEFAULT_TENURE_MONTHS) }
    var rateTextInput by remember { mutableStateOf(if (startIsCard) DEFAULT_CARD_RATE else "0") }
    var rateTouched by remember { mutableStateOf(false) }
    var taxRateText by remember { mutableStateOf(if (startIsCard) rateText(INDIAN_CC_EMI_GST_BP) else "0") }
    var taxRateTouched by remember { mutableStateOf(false) }
    var emiTouched by remember { mutableStateOf(false) }
    var customEmiText by remember { mutableStateOf("") }
    var processingFeeText by remember { mutableStateOf("") }
    var firstEmiDate by remember { mutableStateOf(startPurchaseDate.plusMonths(1)) }
    var firstEmiDateTouched by remember { mutableStateOf(false) }
    var pickingFirstEmiDate by remember { mutableStateOf(false) }
    var autoRecord by remember { mutableStateOf(true) }
    var recordInitialDebitOnParent by remember { mutableStateOf(startIsCard) }
    var initialDebitTouched by remember { mutableStateOf(false) }

    var payee by remember { mutableStateOf(initialPayee.orEmpty()) }
    var note by remember { mutableStateOf(initialNote.orEmpty()) }
    var showPayeeNote by remember { mutableStateOf(!initialPayee.isNullOrBlank() || !initialNote.isNullOrBlank()) }

    var titleError by remember { mutableStateOf<String?>(null) }
    var fundingError by remember { mutableStateOf<String?>(null) }
    var categoryError by remember { mutableStateOf<String?>(null) }
    var amountError by remember { mutableStateOf<String?>(null) }
    var downPaymentError by remember { mutableStateOf<String?>(null) }
    var tenureError by remember { mutableStateOf<String?>(null) }
    var rateError by remember { mutableStateOf<String?>(null) }
    var taxRateError by remember { mutableStateOf<String?>(null) }
    var emiError by remember { mutableStateOf<String?>(null) }
    var processingFeeError by remember { mutableStateOf<String?>(null) }
    var formError by remember { mutableStateOf<String?>(null) }

    val selectedFunding = finance.account(selectedFundingId)
    val isCardFunding = selectedFunding?.kind == AccountKind.Card

    fun filterDecimalRate(entered: String): String {
        var dotSeen = false
        return buildString {
            for (c in entered) {
                if (c.isDigit()) {
                    append(c)
                } else if (c == '.' && !dotSeen) {
                    dotSeen = true
                    append(c)
                }
            }
        }
    }

    val effectivePurchaseAmount: Long? = if (isConvert) {
        convertAmount
    } else {
        parseMinorUnits(amountText, decimals)?.takeIf { it > 0L }
    }
    val parsedDownPayment: Long? = if (isConvert || downPaymentText.isBlank()) {
        0L
    } else {
        parseMinorUnits(downPaymentText, decimals)
    }
    val parsedMonths: Int? = tenureText.trim().toIntOrNull()
    val parsedRateBp: Int? = if (rateTextInput.isBlank()) 0 else parseRateBp(rateTextInput)
    val parsedTaxBp: Int? = if (taxRateText.isBlank()) 0 else parseRateBp(taxRateText)
    val parsedProcessingFee: Long? = if (processingFeeText.isBlank()) 0L else parseMinorUnits(processingFeeText, decimals)
    val validTaxBp = parsedTaxBp?.takeIf { it in 0..MAX_LOAN_TAX_BP } ?: 0
    val feeTax = if (parsedProcessingFee != null && parsedProcessingFee > 0L) {
        taxOnAmount(parsedProcessingFee, validTaxBp)
    } else {
        0L
    }

    // For a new No-Cost EMI purchase, the merchant gives an upfront instant discount so the bank charges interest on P - D.
    // For an already-swiped conversion, the bank amortizes the recorded swipe amount directly (so upfrontDiscount = 0).
    val useInstantDiscount = !isConvert && planMode == EmiPlanMode.NoCost

    val autoQuote = remember(
        effectivePurchaseAmount,
        parsedDownPayment,
        parsedRateBp,
        parsedMonths,
        useInstantDiscount,
        parsedTaxBp,
        parsedProcessingFee,
        firstEmiDate,
    ) {
        val price = effectivePurchaseAmount ?: return@remember null
        val down = parsedDownPayment ?: return@remember null
        val rate = parsedRateBp ?: return@remember null
        val months = parsedMonths ?: return@remember null
        val tax = parsedTaxBp ?: return@remember null
        val fee = (parsedProcessingFee ?: 0L).coerceAtLeast(0L)
        quotePurchaseEmi(
            purchaseAmount = price,
            downPayment = down,
            rateBp = rate,
            months = months,
            noCost = useInstantDiscount,
            taxBp = tax,
            processingFee = fee,
            processingFeeTaxBp = tax,
            start = firstEmiDate,
        )
    }

    val shownEmiText = if (emiTouched) {
        customEmiText
    } else {
        autoQuote?.baseEmi?.let { minorToInputText(it, decimals) }.orEmpty()
    }
    val effectiveEmi: Long? = if (emiTouched) {
        parseMinorUnits(customEmiText, decimals)?.takeIf { it > 0L }
    } else {
        autoQuote?.baseEmi
    }

    val liveSummary = remember(
        autoQuote,
        effectiveEmi,
        parsedRateBp,
        parsedTaxBp,
        parsedProcessingFee,
        feeTax,
        firstEmiDate,
    ) {
        val quote = autoQuote ?: return@remember null
        val emi = effectiveEmi ?: return@remember null
        val rate = parsedRateBp?.takeIf { it in 0..MAX_LOAN_RATE_BP } ?: return@remember null
        val tax = parsedTaxBp?.takeIf { it in 0..MAX_LOAN_TAX_BP } ?: return@remember null
        val schedule = loanSchedule(quote.financedPrincipal, rate, emi, taxBp = tax) { firstEmiDate.plusMonths(it.toLong()) }
            ?: return@remember null
        val totalInterest = schedule.sumOf { it.interest }
        val totalTax = schedule.sumOf { it.tax }
        val fee = (parsedProcessingFee ?: 0L).coerceAtLeast(0L)
        val feeTotal = fee + feeTax
        LiveEmiSummary(
            financedPrincipal = quote.financedPrincipal,
            upfrontDiscount = quote.upfrontDiscount,
            monthlyEmi = emi,
            firstMonthTax = schedule.firstOrNull()?.tax ?: 0L,
            totalInterest = totalInterest,
            totalTax = totalTax,
            processingFeeTotal = feeTotal,
            processingFeeTax = feeTax,
            extraCost = (totalInterest - quote.upfrontDiscount).coerceAtLeast(0L) + totalTax + feeTotal,
        )
    }

    fun snapshot() = listOf(
        title,
        selectedFundingId,
        categoryId,
        amountText,
        downPaymentText,
        purchaseDate,
        planMode,
        tenureText,
        rateTextInput,
        taxRateText,
        emiTouched,
        customEmiText,
        processingFeeText,
        firstEmiDate,
        autoRecord,
        recordInitialDebitOnParent,
        payee,
        note,
    ).joinToString("|")

    val initialSnapshot = remember { snapshot() }
    DiscardChangesGuard(
        dirty = snapshot() != initialSnapshot,
        isEditing = false,
        keptMessage = "",
    )

    fun newCategory() {
        scope.launch {
            val created = overlays.sheet<Category> { dismiss ->
                CategoryFormSheet(type = CategoryType.Expense, existing = null, onDone = dismiss)
            }
            if (created != null) {
                categoryId = created.id
                categoryError = null
                if (!titleTouched && title.isBlank()) title = created.name
            }
        }
    }

    fun submit() {
        formError = null
        val cleanTitle = title.trim()
        titleError = if (cleanTitle.isEmpty()) "Give this EMI a name" else null

        val funding = selectedFunding
        fundingError = when {
            funding?.id == null -> "Choose an account to pay from"
            funding.isLoan -> "Choose a card, bank, or other account - not another loan"
            funding.archived -> "${funding.name} is archived. Restore it first."
            else -> null
        }

        val resolvedCategoryId = categoryId
        categoryError = if (resolvedCategoryId == null) "Choose an expense category" else null

        val purchaseMinor = if (isConvert) {
            convertAmount
        } else {
            parseMinorUnits(amountText, decimals)
        }
        amountError = if (!isConvert && (purchaseMinor == null || purchaseMinor <= 0L)) {
            "Enter an amount greater than zero"
        } else {
            null
        }

        val downMinor = parsedDownPayment
        downPaymentError = when {
            isConvert -> null
            downMinor == null -> "Enter a valid amount"
            downMinor < 0L -> "Down payment can't be negative"
            purchaseMinor != null && purchaseMinor > 0L && downMinor >= purchaseMinor ->
                "Down payment must be less than the purchase amount"
            else -> null
        }

        tenureError = when {
            tenureText.isBlank() -> "Enter the number of months"
            parsedMonths == null || parsedMonths !in 1..MAX_LOAN_MONTHS ->
                "Enter a number of months from 1 to $MAX_LOAN_MONTHS"
            else -> null
        }

        rateError = when {
            parsedRateBp == null -> "Enter a rate such as 15 or 0"
            parsedRateBp !in 0..MAX_LOAN_RATE_BP -> "Enter a rate from 0 to 100"
            else -> null
        }

        taxRateError = when {
            parsedTaxBp == null -> "Enter a tax rate such as 18 or 0"
            parsedTaxBp !in 0..MAX_LOAN_TAX_BP -> "Enter a tax rate from 0 to 50"
            else -> null
        }

        processingFeeError = when {
            parsedProcessingFee == null -> "Enter a valid amount"
            parsedProcessingFee < 0L -> "Processing fee can't be negative"
            else -> null
        }

        val quote = autoQuote
        val typedEmi = if (emiTouched) parseMinorUnits(customEmiText, decimals) else quote?.baseEmi
        emiError = when {
            typedEmi == null || typedEmi <= 0L -> "Enter a monthly EMI above zero"
            quote != null && parsedRateBp != null && parsedRateBp in 0..MAX_LOAN_RATE_BP -> {
                when (val payoff = monthsToPay(quote.financedPrincipal, parsedRateBp, typedEmi)) {
                    is PayoffMonths.Months -> null
                    is PayoffMonths.BelowInterest ->
                        "That EMI is less than the first month's interest (${money.format(payoff.interest)}). Enter a bigger EMI."
                    PayoffMonths.TooLong ->
                        "That EMI would take more than ${MAX_LOAN_MONTHS / 12} years to pay off. Enter a bigger EMI."
                }
            }
            else -> null
        }

        if (
            titleError != null ||
            fundingError != null ||
            categoryError != null ||
            amountError != null ||
            downPaymentError != null ||
            tenureError != null ||
            rateError != null ||
            taxRateError != null ||
            processingFeeError != null ||
            emiError != null ||
            funding?.id == null ||
            resolvedCategoryId == null ||
            purchaseMinor == null ||
            downMinor == null ||
            parsedMonths == null ||
            parsedRateBp == null ||
            parsedTaxBp == null ||
            parsedProcessingFee == null ||
            typedEmi == null ||
            quote == null
        ) {
            if (isConvert && fundingError != null) {
                formError = fundingError
            }
            return
        }

        val now = LocalDateTime.now().withSecond(0).withNano(0)
        val occurredAt = if (convertFrom != null) {
            if (now.isBefore(convertFrom.occurredAt)) convertFrom.occurredAt else now
        } else {
            val time = initialOccurredAt?.toLocalTime() ?: LocalTime.now().withSecond(0).withNano(0)
            LocalDateTime.of(purchaseDate, time)
        }

        val request = PurchaseEmiRequest(
            title = cleanTitle,
            fundingAccountId = funding.id,
            categoryId = resolvedCategoryId,
            purchaseAmount = purchaseMinor,
            downPayment = if (convertFrom != null) 0L else downMinor,
            upfrontDiscount = if (convertFrom != null) 0L else quote.upfrontDiscount,
            rateBp = parsedRateBp,
            tenureMonths = parsedMonths,
            emi = typedEmi,
            taxBp = parsedTaxBp,
            processingFee = parsedProcessingFee,
            processingFeeTax = if (parsedProcessingFee > 0L) taxOnAmount(parsedProcessingFee, parsedTaxBp) else 0L,
            occurredAt = occurredAt,
            firstEmiDate = firstEmiDate,
            payee = if (convertFrom != null) convertFrom.payee else payee.trim().ifEmpty { null },
            note = if (convertFrom != null) convertFrom.note else note.trim().ifEmpty { null },
            personId = if (convertFrom != null) convertFrom.personId else initialPersonId,
            tagIds = if (convertFrom != null) convertFrom.tagIds else initialTagIds,
            autoRecord = autoRecord,
            convertTransactionId = convertFrom?.id,
            recordInitialDebitOnParent = if (convertFrom != null) true else recordInitialDebitOnParent,
        )
        onSave(request)
    }

    val stackPairs = LocalDensity.current.fontScale > HERO_STATS_STACK_SCALE
    val role = TransactionType.Expense.role()
    val saveLabel = when {
        isConvert && liveSummary != null -> "Convert · ${money.format(liveSummary.monthlyEmi)}/mo"
        isConvert -> "Convert to EMI"
        liveSummary != null -> "Create EMI · ${money.format(liveSummary.monthlyEmi)}/mo"
        else -> "Create EMI"
    }

    EditorSheet(
        title = if (isConvert) "Convert to EMI" else "Buy on EMI",
        subtitle = if (isConvert) {
            "Spread this purchase into monthly instalments"
        } else {
            "Track monthly principal, interest, and GST"
        },
        saveLabel = saveLabel,
        onSave = ::submit,
        errorText = formError,
    ) {
        if (convertFrom != null && convertAmount != null) {
            ConvertSummaryHeader(
                transaction = convertFrom,
                totalAmount = convertAmount,
                categoryName = finance.category(categoryId)?.let { finance.categoryPath(it) } ?: "Expense",
                accountName = selectedFunding?.name ?: "Unknown account",
                isSplit = splitTotal != null,
                money = money,
            )
            Spacer(Modifier.height(AppSpacing.lg))
        }

        OutlinedTextField(
            value = title,
            onValueChange = {
                title = it
                titleTouched = true
                titleError = null
            },
            modifier = Modifier.fillMaxWidth(),
            label = { Text("Item or EMI name") },
            placeholder = { Text("e.g. Laptop, Phone") },
            isError = titleError != null,
            supportingText = titleError?.let { { Text(it) } },
            singleLine = true,
            keyboardOptions = KeyboardOptions(
                capitalization = KeyboardCapitalization.Words,
                imeAction = ImeAction.Next,
            ),
            colors = typedFieldColors(),
            shape = TonalFieldShape,
        )

        if (!isConvert) {
            Spacer(Modifier.height(AppSpacing.xl))
            HeroAmountField(
                value = amountText,
                onValueChange = {
                    amountText = it
                    amountError = null
                    emiTouched = false
                },
                currency = finance.currency,
                accent = role,
                errorText = amountError,
                label = "Purchase amount",
            )

            Spacer(Modifier.height(AppSpacing.xl))
            if (fundingAccounts.isEmpty()) {
                Text(
                    "Add a card, bank, or wallet account in Wallet first.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = scheme.error,
                )
            } else {
                AccountSelector(
                    label = "Paid from",
                    accounts = fundingAccounts,
                    selected = selectedFundingId,
                    onSelect = { nextId ->
                        selectedFundingId = nextId
                        fundingError = null
                        val nextIsCard = finance.account(nextId)?.kind == AccountKind.Card
                        if (!taxRateTouched) {
                            taxRateText = if (nextIsCard) rateText(INDIAN_CC_EMI_GST_BP) else "0"
                            taxRateError = null
                        }
                        if (!rateTouched) {
                            rateTextInput = if (nextIsCard) DEFAULT_CARD_RATE else "0"
                            rateError = null
                            emiTouched = false
                        }
                        if (!initialDebitTouched) {
                            recordInitialDebitOnParent = nextIsCard
                        }
                    },
                    errorText = fundingError,
                )
            }

            Spacer(Modifier.height(AppSpacing.lg))
            TransactionCategoryField(
                categories = expenseCategories,
                selected = categoryId,
                onSelect = { pickedId ->
                    categoryId = pickedId
                    categoryError = null
                    if (!titleTouched && title.isBlank()) {
                        finance.category(pickedId)?.name?.let { title = it }
                    }
                },
                onCreate = ::newCategory,
                errorText = categoryError,
            )

            Spacer(Modifier.height(AppSpacing.lg))
            OutlinedTextField(
                value = downPaymentText,
                onValueChange = { entered ->
                    downPaymentText = filterAmountInput(downPaymentText, entered, decimals)
                    downPaymentError = null
                    emiTouched = false
                },
                modifier = Modifier.fillMaxWidth(),
                label = { Text("Down payment (optional)") },
                prefix = { Text(finance.currency.symbol) },
                isError = downPaymentError != null,
                supportingText = { Text(downPaymentError ?: "Paid upfront today; the rest is financed") },
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal, imeAction = ImeAction.Next),
                colors = typedFieldColors(),
                shape = TonalFieldShape,
            )

            Spacer(Modifier.height(AppSpacing.lg))
            PickerFieldRow(
                PickerField("Purchase date", shortDate(purchaseDate.atStartOfDay())) { pickingPurchaseDate = true },
            )
        } else if (categoryId == null) {
            Spacer(Modifier.height(AppSpacing.lg))
            TransactionCategoryField(
                categories = expenseCategories,
                selected = categoryId,
                onSelect = {
                    categoryId = it
                    categoryError = null
                },
                onCreate = ::newCategory,
                errorText = categoryError,
            )
        }

        // ------------------------------------------------------------------ EMI Plan
        Spacer(Modifier.height(AppSpacing.xl))
        Text(
            "EMI plan",
            style = MaterialTheme.typography.titleSmall,
            color = scheme.primary,
            modifier = Modifier
                .padding(start = AppSpacing.xs, bottom = AppSpacing.sm)
                .semantics { heading() },
        )

        ConnectedChoiceRow(
            options = remember {
                listOf(
                    ChoiceOption(EmiPlanMode.Standard, "Standard EMI", Icons.Outlined.Payments),
                    ChoiceOption(EmiPlanMode.NoCost, "No-Cost EMI", Icons.Outlined.AutoAwesome),
                )
            },
            selected = planMode,
            onSelect = { nextMode ->
                planMode = nextMode
                emiTouched = false
                if (isConvert && !rateTouched) {
                    rateTextInput = if (nextMode == EmiPlanMode.NoCost) "0" else if (isCardFunding) DEFAULT_CARD_RATE else "0"
                    rateError = null
                } else if (!isConvert && nextMode == EmiPlanMode.NoCost && !rateTouched && isCardFunding) {
                    rateTextInput = DEFAULT_CARD_RATE
                    rateError = null
                }
            },
        )
        if (planMode == EmiPlanMode.NoCost) {
            Spacer(Modifier.height(AppSpacing.xs))
            Text(
                if (isConvert) {
                    "Use 0% if your bank waives interest, or enter the bank's interest rate if your swipe was already discounted."
                } else {
                    "Calculates the upfront merchant discount so your monthly principal + interest match the purchase price, while still tracking GST on interest."
                },
                style = MaterialTheme.typography.bodySmall,
                color = scheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = AppSpacing.xs),
            )
        }

        Spacer(Modifier.height(AppSpacing.md))
        FlowRow(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(AppSpacing.sm),
            verticalArrangement = Arrangement.spacedBy(AppSpacing.xs),
        ) {
            for (preset in TENURE_PRESETS) {
                FilterChip(
                    selected = parsedMonths == preset,
                    onClick = {
                        haptics.selection()
                        tenureText = preset.toString()
                        tenureError = null
                        emiTouched = false
                    },
                    label = { Text("${preset}m") },
                    modifier = Modifier.semantics { contentDescription = "$preset months" },
                )
            }
        }

        Spacer(Modifier.height(AppSpacing.sm))
        OutlinedTextField(
            value = tenureText,
            onValueChange = { entered ->
                tenureText = entered.filter { it.isDigit() }
                tenureError = null
                emiTouched = false
            },
            modifier = Modifier.fillMaxWidth(),
            label = { Text("Tenure") },
            suffix = { Text("months") },
            isError = tenureError != null,
            supportingText = tenureError?.let { { Text(it) } },
            singleLine = true,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number, imeAction = ImeAction.Next),
            colors = typedFieldColors(),
            shape = TonalFieldShape,
        )

        Spacer(Modifier.height(AppSpacing.lg))
        val rateField: @Composable (Modifier) -> Unit = { fieldModifier ->
            OutlinedTextField(
                value = rateTextInput,
                onValueChange = { entered ->
                    rateTextInput = filterDecimalRate(entered)
                    rateTouched = true
                    rateError = null
                    emiTouched = false
                },
                modifier = fieldModifier,
                label = { Text("Interest p.a.") },
                suffix = { Text("%") },
                isError = rateError != null,
                supportingText = { Text(rateError ?: "0 for 0% EMI") },
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal, imeAction = ImeAction.Next),
                colors = typedFieldColors(),
                shape = TonalFieldShape,
            )
        }
        val taxField: @Composable (Modifier) -> Unit = { fieldModifier ->
            OutlinedTextField(
                value = taxRateText,
                onValueChange = { entered ->
                    taxRateText = filterDecimalRate(entered)
                    taxRateTouched = true
                    taxRateError = null
                },
                modifier = fieldModifier,
                label = { Text("GST on interest") },
                suffix = { Text("%") },
                isError = taxRateError != null,
                supportingText = { Text(taxRateError ?: if (isCardFunding) "18% on card EMIs" else "0% if none") },
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal, imeAction = ImeAction.Next),
                colors = typedFieldColors(),
                shape = TonalFieldShape,
            )
        }
        if (stackPairs) {
            rateField(Modifier.fillMaxWidth())
            Spacer(Modifier.height(AppSpacing.lg))
            taxField(Modifier.fillMaxWidth())
        } else {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(AppSpacing.md),
            ) {
                rateField(Modifier.weight(1f))
                taxField(Modifier.weight(1f))
            }
        }

        Spacer(Modifier.height(AppSpacing.lg))
        OutlinedTextField(
            value = shownEmiText,
            onValueChange = { entered ->
                emiTouched = true
                customEmiText = filterAmountInput(shownEmiText, entered, decimals)
                emiError = null
            },
            modifier = Modifier.fillMaxWidth(),
            label = { Text("Monthly EMI (excl. GST)") },
            prefix = { Text(finance.currency.symbol) },
            isError = emiError != null,
            supportingText = {
                Text(
                    emiError ?: when {
                        emiTouched && autoQuote != null -> "Custom EMI · formula gives ${money.format(autoQuote.baseEmi)}"
                        else -> "Auto-calculated · edit to match your bank's EMI"
                    },
                )
            },
            singleLine = true,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal, imeAction = ImeAction.Next),
            colors = typedFieldColors(),
            shape = TonalFieldShape,
        )

        Spacer(Modifier.height(AppSpacing.lg))
        OutlinedTextField(
            value = processingFeeText,
            onValueChange = { entered ->
                processingFeeText = filterAmountInput(processingFeeText, entered, decimals)
                processingFeeError = null
            },
            modifier = Modifier.fillMaxWidth(),
            label = { Text("Processing fee (optional)") },
            prefix = { Text(finance.currency.symbol) },
            isError = processingFeeError != null,
            supportingText = {
                Text(
                    processingFeeError ?: if (parsedProcessingFee != null && parsedProcessingFee > 0L && feeTax > 0L) {
                        "+ ${money.format(feeTax)} GST (${rateText(validTaxBp)}%) = ${money.format(parsedProcessingFee + feeTax)} total"
                    } else {
                        "One-time fee charged by the bank, if any"
                    },
                )
            },
            singleLine = true,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal, imeAction = ImeAction.Done),
            colors = typedFieldColors(),
            shape = TonalFieldShape,
        )

        Spacer(Modifier.height(AppSpacing.lg))
        PickerFieldRow(
            PickerField("First EMI date", shortDate(firstEmiDate.atStartOfDay())) { pickingFirstEmiDate = true },
        )

        Spacer(Modifier.height(AppSpacing.md))
        SwitchRow(
            title = "Record EMIs automatically",
            checked = autoRecord,
            onChange = {
                haptics.selection()
                autoRecord = it
            },
            subtitle = if (autoRecord) {
                val acct = selectedFunding?.name ?: "this account"
                val splitWords = if (validTaxBp > 0) "principal, interest, and GST" else "principal and interest"
                "Each month from $acct starting ${shortDate(firstEmiDate.atStartOfDay())}, split into $splitWords."
            } else {
                "Record each EMI yourself from the EMI page."
            },
        )

        if (!isConvert && selectedFunding != null && !isCardFunding) {
            Spacer(Modifier.height(AppSpacing.xs))
            SwitchRow(
                title = "Debit ${selectedFunding.name} today",
                checked = recordInitialDebitOnParent,
                onChange = {
                    haptics.selection()
                    recordInitialDebitOnParent = it
                    initialDebitTouched = true
                },
                subtitle = if (recordInitialDebitOnParent) {
                    "Records the purchase on ${selectedFunding.name} and offsets it with the EMI plan."
                } else {
                    "Keeps ${selectedFunding.name}'s balance untouched until the first EMI is paid."
                },
            )
        }

        if (!isConvert) {
            Spacer(Modifier.height(AppSpacing.sm))
            if (!showPayeeNote) {
                TextButton(onClick = { showPayeeNote = true }) {
                    Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(AppIconSizes.sm))
                    Spacer(Modifier.width(AppSpacing.sm))
                    Text("Add merchant or note")
                }
            } else {
                OutlinedTextField(
                    value = payee,
                    onValueChange = { payee = it },
                    modifier = Modifier.fillMaxWidth(),
                    label = { Text("Merchant") },
                    placeholder = { Text("e.g. Amazon, Apple Store") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(
                        capitalization = KeyboardCapitalization.Words,
                        imeAction = ImeAction.Next,
                    ),
                    colors = typedFieldColors(),
                    shape = TonalFieldShape,
                )
                Spacer(Modifier.height(AppSpacing.sm))
                OutlinedTextField(
                    value = note,
                    onValueChange = { note = it },
                    modifier = Modifier.fillMaxWidth(),
                    label = { Text("Note") },
                    minLines = 1,
                    maxLines = 3,
                    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
                    colors = typedFieldColors(),
                    shape = TonalFieldShape,
                )
            }
        }

        if (liveSummary != null) {
            Spacer(Modifier.height(AppSpacing.xl))
            EmiQuoteSummaryCard(
                summary = liveSummary,
                taxBp = validTaxBp,
                money = money,
            )
        }
    }

    if (pickingPurchaseDate) {
        DatePickerDialogFor(
            initial = purchaseDate,
            onPicked = { picked ->
                pickingPurchaseDate = false
                purchaseDate = picked
                if (!firstEmiDateTouched) firstEmiDate = picked.plusMonths(1)
            },
            onDismiss = { pickingPurchaseDate = false },
        )
    }

    if (pickingFirstEmiDate) {
        DatePickerDialogFor(
            initial = firstEmiDate,
            onPicked = { picked ->
                pickingFirstEmiDate = false
                firstEmiDate = picked
                firstEmiDateTouched = true
            },
            onDismiss = { pickingFirstEmiDate = false },
        )
    }
}

@Composable
private fun ConvertSummaryHeader(
    transaction: FinanceTransaction,
    totalAmount: Long,
    categoryName: String,
    accountName: String,
    isSplit: Boolean,
    money: MoneyFormatter,
) {
    val scheme = MaterialTheme.colorScheme
    val title = transaction.payee?.takeIf { it.isNotBlank() } ?: categoryName
    val details = listOfNotNull(
        if (isSplit) "Split purchase" else categoryName,
        accountName,
        shortDate(transaction.occurredAt),
    ).joinToString(" · ")
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(AppRadius.rLg)
            .background(scheme.surfaceContainerLow)
            .padding(AppSpacing.lg)
            .semantics(mergeDescendants = true) {
                contentDescription = "Converting $title, ${money.format(totalAmount)}, $details"
            },
    ) {
        Text(
            "Purchase to convert",
            style = MaterialTheme.typography.labelMedium,
            color = scheme.primary,
        )
        Spacer(Modifier.height(AppSpacing.xs))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                title,
                style = MaterialTheme.typography.titleMedium,
                color = scheme.onSurface,
                modifier = Modifier.weight(1f),
            )
            Spacer(Modifier.width(AppSpacing.md))
            Text(
                money.format(totalAmount),
                style = MaterialTheme.typography.titleMedium.copy(
                    fontWeight = FontWeight.SemiBold,
                    fontFeatureSettings = TABULAR_FIGURES,
                ),
                color = scheme.onSurface,
            )
        }
        Spacer(Modifier.height(AppSpacing.xs))
        Text(
            details,
            style = MaterialTheme.typography.bodySmall,
            color = scheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun EmiQuoteSummaryCard(
    summary: LiveEmiSummary,
    taxBp: Int,
    money: MoneyFormatter,
) {
    val scheme = MaterialTheme.colorScheme
    val successColor = StatusTone.Success.resolve().color
    val stackRows = LocalDensity.current.fontScale > HERO_STATS_STACK_SCALE

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(AppRadius.rLg)
            .background(scheme.surfaceContainerLow)
            .padding(AppSpacing.lg)
            .politeLiveRegion(),
        verticalArrangement = Arrangement.spacedBy(AppSpacing.sm),
    ) {
        Text(
            "Cost breakdown",
            style = MaterialTheme.typography.titleSmall,
            color = scheme.primary,
            modifier = Modifier.semantics { heading() },
        )
        SummaryCardRow(
            label = "Financed principal",
            value = money.format(summary.financedPrincipal),
            stack = stackRows,
        )
        if (summary.upfrontDiscount > 0L) {
            SummaryCardRow(
                label = "Instant discount",
                value = "-${money.format(summary.upfrontDiscount)}",
                valueColor = successColor,
                stack = stackRows,
            )
        }
        SummaryCardRow(
            label = "Monthly EMI",
            value = if (summary.firstMonthTax > 0L) {
                "${money.format(summary.monthlyEmi)} + est. ${money.format(summary.firstMonthTax)} GST"
            } else {
                money.format(summary.monthlyEmi)
            },
            stack = stackRows || summary.firstMonthTax > 0L,
        )
        SummaryCardRow(
            label = "Total interest",
            value = money.format(summary.totalInterest),
            stack = stackRows,
        )
        if (summary.totalTax > 0L || taxBp > 0) {
            SummaryCardRow(
                label = "GST on interest",
                value = money.format(summary.totalTax),
                stack = stackRows,
            )
        }
        if (summary.processingFeeTotal > 0L) {
            SummaryCardRow(
                label = if (summary.processingFeeTax > 0L) "Processing fee (incl. GST)" else "Processing fee",
                value = money.format(summary.processingFeeTotal),
                stack = stackRows,
            )
        }
        HorizontalDivider(
            modifier = Modifier.padding(vertical = AppSpacing.xs),
            color = scheme.outlineVariant,
        )
        Text(
            text = "True extra cost: ${money.format(summary.extraCost)}",
            style = MaterialTheme.typography.titleMedium.copy(
                fontWeight = FontWeight.SemiBold,
                fontFeatureSettings = TABULAR_FIGURES,
            ),
            color = if (summary.extraCost == 0L) successColor else scheme.onSurface,
        )
        if (summary.upfrontDiscount > 0L && summary.extraCost > 0L) {
            Text(
                "Even with a No-Cost discount, GST on interest and processing fees still add to what you pay.",
                style = MaterialTheme.typography.bodySmall,
                color = scheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun SummaryCardRow(
    label: String,
    value: String,
    stack: Boolean,
    valueColor: androidx.compose.ui.graphics.Color = MaterialTheme.colorScheme.onSurface,
) {
    val scheme = MaterialTheme.colorScheme
    if (stack) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .semantics(mergeDescendants = true) { contentDescription = "$label, $value" },
        ) {
            Text(label, style = MaterialTheme.typography.bodySmall, color = scheme.onSurfaceVariant)
            Text(
                value,
                style = MaterialTheme.typography.bodyLarge.copy(
                    fontWeight = FontWeight.Medium,
                    fontFeatureSettings = TABULAR_FIGURES,
                ),
                color = valueColor,
            )
        }
    } else {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .semantics(mergeDescendants = true) { contentDescription = "$label, $value" },
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                label,
                style = MaterialTheme.typography.bodyMedium,
                color = scheme.onSurfaceVariant,
                modifier = Modifier.weight(1f),
            )
            Spacer(Modifier.width(AppSpacing.md))
            Text(
                value,
                style = MaterialTheme.typography.bodyLarge.copy(
                    fontWeight = FontWeight.Medium,
                    fontFeatureSettings = TABULAR_FIGURES,
                ),
                color = valueColor,
                textAlign = TextAlign.End,
            )
        }
    }
}
