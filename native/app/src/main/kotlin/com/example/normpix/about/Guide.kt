package com.example.normpix.about

/**
 * Where a guide topic's button leads: the screen the topic is about. Which screen each one opens is decided where the guide is
 * drawn (`GuidePage`); the label is what the button says.
 */
enum class GuideLink(val label: String) {
    Home("Open Home"),
    Notifications("Open Notifications"),
    Activity("Open Activity"),
    Plans("Open Plans"),
    Insights("Open Insights"),
    Wallet("Open Wallet"),
    Colors("Open Colors"),
    DataBackup("Open Data & Backup"),
    Security("Open Security & Lock"),
    Availability("Open Availability & Schedules"),
    Widgets("Open Widgets"),
}

/**
 * One thing NormPix does, explained on the About page: what it is for ([summary]), how to do it ([steps], in order) and what is
 * worth knowing ([tips]). The picture above them is drawn from the topic (`GuideArt`), in the colors the app is wearing.
 *
 * [hue] is an index into the category palette, the way each settings group has a color on the Settings list, so a topic keeps
 * its color from the About page into its own.
 *
 * The name is what a route and a saved state carry, so a name is never changed (see [named]).
 */
enum class GuideTopic(
    val title: String,
    val summary: String,
    val hue: Int,
    val steps: List<String>,
    val tips: List<String>,
    val link: GuideLink? = null,
) {
    WhatsNew(
        title = "What's new",
        summary = "The newest things NormPix does, and where to find each one.",
        hue = 2,
        steps = listOf(
            "Plans & Activity > Plans has the new planning tools: Goals is a pill of its own, and Recurring has Forecast and Bills calendar under its banner.",
            "The add form has two new fields: Tags, your own labels, and Split, for one payment shared between categories.",
            "Wallet > Add account > Type > Loan follows a loan, and records its EMI on its day each month.",
            "Settings > Data & Backup has Automatic backup and Import a bank statement.",
            "Each one is told in full under its own topic below.",
        ),
        tips = listOf(
            "Adding without opening NormPix: a receipt shared with NormPix, the icon's shortcuts (press and hold the icon), the Add expense Quick Settings tile and the Add widget open the add form as a sheet over the app you are in, with that app blurred behind it as the app is behind its own sheets. Save or close it and you are back where you were.",
            "A keypad of NormPix's own for amounts, with + − × ÷: type a sum and the total is saved. Settings > Finance > Typing an amount switches back to your phone's keyboard.",
            "Frequent and Add again: a new expense or income offers what you enter most, and Add again in a transaction's details starts a copy dated now.",
            "Lent and borrowed: open a person (People, in the + menu) for Money between you - You lent, You borrowed and Settle up. The People page adds up what you are owed and what you owe.",
            "Loyalty, membership and gift cards: Wallet > Loyalty & gift cards > Add. Scan the card or pick a screenshot of it and its barcode or QR code is read on the phone; tap the card at the counter to show the code at full brightness.",
            "Automatic backup: Settings > Data & Backup > Automatic backup. Off until you turn it on; daily, weekly or monthly, into a folder you pick, locked with a password of its own. The newest 5 are kept.",
            "Repeating costs: the banner at the top of Plans > Recurring adds up what your repeating payments cost a month and a year. Payments that look like they repeat are offered under it.",
            "Forecast: Plans > Recurring > Forecast. The money you can spend day by day, to 30, 60 or 90 days, your payday or a date you pick, up to 12 months ahead.",
            "Bills calendar: Plans > Recurring > Bills calendar, or Calendar beside Next 7 days on Home. Card bills, repeating payments, EMIs and reminders, day by day.",
            "Savings goals: Plans > Goals, then Add goal at the bottom. A goal counts an account's balance, or an amount of its own.",
            "Loans and EMIs: Wallet > Add account > Type > Loan, or This is a loan on an account you have. Its page shows what is left, the months to go and the schedule. Record EMIs automatically records each EMI on its day, split into principal and interest; Record EMI is there for one you pay another way.",
            "Split payments: tap Split in the add form, or Edit split on a part's details.",
            "Tags: the Tags field in the add form. Insights > Year by tag adds them up over a financial year; Settings > Finance > Tags renames or deletes them.",
            "Bank statement import: Settings > Data & Backup > Import > Import a bank statement.",
            "Card limit warning: a card with a limit is listed in Notifications once 30% of it is used. Settings > Wallet & Cards > Card limit warning changes the level.",
            "Sending a card over NFC is now encrypted: both phones show the same six-digit code, and the card goes only once you tap Match.",
            "Updates open in your browser: Download update (on Home's banner, or in Settings > Updates & changelog) opens the new version in a browser tab. The browser downloads it; open the download and tap Update. The first time, Android asks you to let your browser install apps. Your data stays.",
        ),
        link = GuideLink.Plans,
    ),
    AddTransaction(
        title = "Add a transaction",
        summary = "Record an expense, income or a transfer in a few taps.",
        hue = 1,
        steps = listOf(
            "Tap the + button in the bar at the bottom. Its menu has Expense, Income and every other add. Tap Edit in it to put the tiles in your own order, and drag a tile's handle to make it wide or small.",
            "Type the amount on the keypad under it, then choose a category and the account the money moved through. Money you send to someone has Money sent (to friends, lent, repaid, a split bill), and money that comes from someone has Money received.",
            "Add a payee, a note, the person it was for, or a picture of the bill if you like.",
            "Switch the type to Transfer to move money between two of your accounts, or to pay a credit card's bill.",
            "Save. Home, Insights and your budgets update straight away.",
        ),
        tips = listOf(
            "The amount adds up for you: type 120 + 45 + 30, or 1500 ÷ 3, and the total shows under it and is what is saved. Prefer your own keyboard? Settings > Finance > Typing an amount > Phone keyboard.",
            "Frequent, at the top of a new expense or income, holds what you enter again and again. Tap one to fill in its category, payee and account, and its amount if you haven't typed one.",
            "Add again, in a transaction's details, starts a new one just like it, dated now.",
            "Deleted one by mistake? Undo stays on screen for a few seconds.",
            "A picture you attach can be read again to fill the form in.",
            "One bill for food and soap? Tap Split in the form to share it between two to ten categories; the parts have to add up to the total. Each part is its own row, so budgets and Insights count every category's share.",
            "Press and hold the NormPix icon on your home screen for Add expense, Add income and Transfer. For one tap from anywhere, add the Add expense tile to your Quick Settings (edit the tiles and find NormPix). The Add widget's buttons do the same.",
            "From the icon, the tile and the widget the form opens as a sheet over the app you are in, and NormPix itself does not open. It is the same form, with everything it has; save or close it and you are back where you were. A locked NormPix asks for your fingerprint, face or screen lock first.",
        ),
        link = GuideLink.Home,
    ),
    ShareReceipt(
        title = "Add from a receipt",
        summary = "Share a payment screenshot or receipt with NormPix and it fills the form in for you.",
        hue = 5,
        steps = listOf(
            "In Google Pay, PhonePe or your bank app, open the receipt or take a screenshot of it.",
            "Tap Share, then choose NormPix. The form opens as a sheet over that app: NormPix itself does not open.",
            "NormPix reads the picture on this phone and fills in the amount, the payee, the account and the category.",
            "Check what it found, change anything that is off, and save. You are back in the app you shared from.",
        ),
        tips = listOf(
            "The picture is read on the phone. Nothing is uploaded, and NormPix never reads your SMS or notifications.",
            "Shared text works the same way as a shared picture.",
            "When a receipt shows cashback or rewards used, check the amount charged to your account. The note shows what you redeemed.",
            "Already recorded by a repeating payment or by hand without a receipt? Tap Attach receipt at the top of the sheet to add the picture to that entry instead of saving a second one — or Update existing to review a cashback or account change first.",
            "It is the same form as in the app, so the category, account, date, tags, split and repeat can all be changed in the sheet. A locked NormPix asks for your fingerprint, face or screen lock first.",
        ),
    ),
    Home(
        title = "Home",
        summary = "Your month at a glance, and what needs you today.",
        hue = 3,
        steps = listOf(
            "The top card shows what came in, what went out and your total balance.",
            "Needs attention is one banner that says how many things are waiting - overdue reminders, budgets nearly used or over, cards about to expire or near their limit, a backup due - and opens Notifications. A new version keeps its own banner here, with Download update and Later.",
            "Top spending shows where most of the month went.",
            "Next 7 days lists what is coming up. Recent shows your latest transactions; See all opens the whole history.",
        ),
        tips = listOf(
            "Press and hold a stack of cards to spread it out.",
            "Choose how Top spending is laid out in Settings > Appearance > Layouts. Its cards wear the same Card design as your saved cards and accounts, and pulling the front one shows what is under it.",
            "The top card wears the month's weather: snow before anything is spent, sun while you are on track, heat as the budget runs low, rain once it is over. Settings > Appearance > Effects > Hero weather turns it off.",
        ),
        link = GuideLink.Home,
    ),
    Notifications(
        title = "Notifications",
        summary = "Everything that needs you in one place, and a bell on every screen for what is new.",
        hue = 1,
        steps = listOf(
            "The bell at the top of Home, Activity, Insights and Wallet counts what is new; tap it, or the Needs attention banner on Home, to open Notifications.",
            "Opening the page is seeing it all: the bell goes quiet until something new comes up.",
            "Notifications are grouped by what they are about: Reminders, Budgets, Cards, Backup and NormPix itself.",
            "Each is a row that says what is wrong, with its own buttons - mark a reminder done, open the budget, renew the card - and pressing the row opens what it is about.",
        ),
        tips = listOf(
            "There is no history: a notification stays while the thing it says is true, and goes once you deal with it.",
            "Opening the + menu shows the newest ones above its tiles, so what needs you is in front of you when you reach for an action.",
            "Settings > Notifications decides what NormPix may notify you about, and whether a reminder can float over another app.",
        ),
        link = GuideLink.Notifications,
    ),
    Activity(
        title = "Activity",
        summary = "Every transaction, searchable and easy to narrow down.",
        hue = 2,
        steps = listOf(
            "Open Plans & Activity and stay on Activity.",
            "Move between months, or choose All time or a range of days.",
            "Filter by type, account, category, person, tag, amount or dates, or search.",
            "Tap a row for its details. Swipe it to edit or delete; a swipe to delete asks first.",
        ),
        tips = listOf(
            "Tags are your own labels, such as Tax-deductible, Reimbursable or Goa trip: add any number to an expense or income in its Tags field. A tag on a transaction's details opens everything with that tag, and searching a tag's name finds them too. Settings > Finance > Tags renames or deletes them.",
            "Choose which swipe actions you want in Settings > Finance, and whether a swipe to delete asks first or deletes at once with Undo.",
            "A split payment has a row for each part, marked Split. Tap one to see the whole payment, edit the split or unsplit it; deleting one deletes every part, with Undo.",
            "A repeating payment is recorded by itself on its day, and shows up here like any other.",
        ),
        link = GuideLink.Activity,
    ),
    Plans(
        title = "Budgets, recurring and reminders",
        summary = "Plan the month ahead: limits to stay under, payments that repeat and things not to forget.",
        hue = 4,
        steps = listOf(
            "Open Plans & Activity, then switch to Plans.",
            "Budgets: set an overall monthly limit and one for each category; the budgets of all your categories are also added into one total with what you spent in them. A change applies from that month on; earlier months keep theirs.",
            "Recurring: add a payment that repeats, and NormPix records it on its day.",
            "Reminders: one-off or repeating, with snooze, and you can mark one paid, snooze it or open it from its notification.",
            "Goals: save for something - a trip, a gadget, a rainy day. Give it a target and, if you like, a date; a goal either counts an account's balance or keeps an amount of its own that you change with Add money and Take out. It never moves money between your accounts.",
        ),
        tips = listOf(
            "A reminder can be tied to a transaction, a repeating payment, an account or a card's bill.",
            "On Recurring, the banner at the top adds up what your repeating payments cost a month and a year. Open it to see each one, biggest first, and pause one with its switch - nothing is deleted. Transfers, such as a card bill paid from the bank, aren't counted.",
            "NormPix notices a payee you keep paying about the same amount on a regular rhythm - say, every month - and offers it as a repeating payment. Add opens the form filled in; Not this one stops it being offered again.",
            "Forecast, also on Recurring, shows the money you can spend day by day: to 30, 60 or 90 days, until your payday (your biggest repeating income) or a date you pick, up to 12 months ahead. It counts repeating payments, entries dated ahead and your cards' bills; everyday spending is an estimate from the last 90 days that you can switch off.",
            "Bills calendar, on Recurring and beside Next 7 days on Home, shows one month at a time with dots on the days that have something: your credit cards' bills, repeating payments, reminders and entries dated ahead. Touch a day to list what is on it, and a thing to open it. The banner adds up what goes out and what comes in - from today for this month, the whole month for any other.",
            "Overdue reminders put a badge on the Plans & Activity tab.",
            "Settings > Notifications checks that reminders can ring on time, and can also float a reminder card over the app you are using while your phone is unlocked. It never appears over apps you exclude, such as banking ones.",
        ),
        link = GuideLink.Plans,
    ),
    Insights(
        title = "Insights",
        summary = "Where the money went, how it built up, and what changed since last month.",
        hue = 6,
        steps = listOf(
            "Pick a month, or choose your own range of days.",
            "The top card says what went out and how that compares with the same days last month, in rupees and as a share; income and what you saved are under it.",
            "How this month built up draws the month day by day against last month's dashed line - touch or drag along it to read a day.",
            "Where your money went ranks your categories, each with what changed in it since last month (or, in Settings > Appearance > Layouts, as a carousel).",
            "See what you spend on each person, then the months around this one, and - one tap away - the month day by day.",
        ),
        tips = listOf(
            "Add a person to an expense when you record it, and Insights totals them for you.",
            "Year by tag adds up each tag - what was spent, what came in and how many transactions - over a financial year, April to March, with Tax-deductible first. Prefer January to December? Settings > Finance > Year starts in.",
            "Bought something on EMI? Switch Insights between Cash flow (each monthly EMI principal and interest as you pay it) and Purchases (the full purchase on the day you bought it).",
        ),
        link = GuideLink.Insights,
    ),
    Wallet(
        title = "Accounts and cards",
        summary = "Cash, banks, wallets and saved cards, kept private on this phone.",
        hue = 7,
        steps = listOf(
            "Open Wallet to see your accounts, your saved cards and your loyalty and gift cards.",
            "Add account for cash, a bank, a card, a wallet or savings. Add card to save a card. Settings > Banks & Categories lists every bank NormPix knows, with its logo.",
            "A card's number and CVV stay hidden until you unlock with your fingerprint, face or screen lock, or tap your own NFC tag.",
            "Tap a detail to copy it. The clipboard is cleared after the time you set.",
        ),
        tips = listOf(
            "Scan the card number with the camera. It is read on the phone.",
            "Several credit-card bills are a stack under Bills due: swipe for the next one, press and hold to lay them all out, and Stack gathers them again.",
            "Accounts and saved cards lean a little as you move your phone (Settings > Appearance > Effects > Card tilt).",
            "Add account > Type > Loan (or turn on This is a loan for an account you already have) to follow a loan: what is still to pay, the months left, the next EMI split into principal and interest, and the schedule. Each EMI is two entries made together: the principal as a transfer onto the loan and the interest as spending in Loans & EMI.",
            "A new loan records its EMI by itself on its day each month, from your default account: Record each EMI automatically, in the loan's details. On the loan's page, Record EMIs automatically changes the account or turns it off; it is also listed in Plans > Recurring, and the Forecast and the Bills calendar count it. An EMI you record yourself with Record EMI isn't recorded again, and it stops once the loan is paid off.",
            "Credit-card and bulk-purchase EMIs: choose Pay in EMIs when adding an expense, Convert to EMI from an existing expense's details, or Buy on EMI from a card or bank's menu. NormPix tracks the blocked credit limit separately from your monthly statement bill, supports No-Cost EMI and 18% GST on interest, lists active EMIs on the card's page, and lets you close an EMI early.",
            "A credit card with a limit is listed in Notifications once 30% of the limit is used, and again in red when it is over. Lenders look at how much of a limit is used, and under 30% is the usual advice. Settings > Wallet & Cards > Card limit warning changes the level or turns it off.",
            "Wallet is split into two tabs: Money (your accounts, credit-card bills and payment cards) and Passes & IDs (your loyalty and gift cards, encrypted ID cards and scanned PDF documents). Both stay behind Wallet Lock when lock is on.",
            "Loyalty & gift cards live in Wallet > Passes & IDs: tap Add to scan a card's barcode or QR code, or tap Import to bring in cards from CSV, JSON, Catima exports or Apple Wallet .pkpass files offline. Tap a pass at the counter for full brightness, or choose Pin to home for one-tap access from your home screen.",
            "Identity cards and scanned documents in Wallet > Passes & IDs keep PAN, Aadhaar, driving licenses, passports and up to 4 PDF pages per document encrypted on this phone. ID numbers stay masked until you tap Show, and expiry dates offer a one-tap renewal reminder.",
            "Don't want payment cards in NormPix? Turn off Store cards in Settings > Wallet & Cards: Money shows accounts only, while Passes & IDs stays available for loyalty cards, IDs and documents.",
        ),
        link = GuideLink.Wallet,
    ),
    CardExchange(
        title = "Send a card over NFC",
        summary = "Hand a saved card to another phone running NormPix by holding them together.",
        hue = 0,
        steps = listOf(
            "NFC card exchange is off until you turn it on: Settings > Availability & Schedules. Choose Always on, or On a schedule to allow it only at set hours.",
            "Make sure NFC is on in your phone's own settings too. With either one off, NormPix hides every NFC button.",
            "Open the card and tap Share via NFC, then hold the two phones back to back.",
            "On the other phone, open the Wallet and choose NFC Card Exchange.",
            "Both phones show the same six-digit code. If they match, tap Match on the phone sharing; the card goes to that phone alone, encrypted. Keep the phones together until it arrives.",
        ),
        tips = listOf(
            "Both phones need NormPix, and an up-to-date one: a phone with an older NormPix can't share cards.",
            "Only tap Match for a phone you can see. If the codes differ, tap Doesn't match and nothing is shared.",
            "On a schedule, the buttons appear and disappear by themselves as the hours start and end.",
        ),
        link = GuideLink.Availability,
    ),
    Widgets(
        title = "Home-screen widgets",
        summary = "Seven widgets for your home screen: five clocks, your recent transactions and a quick add.",
        hue = 2,
        steps = listOf(
            "Open Settings > Widgets, tap a pill to see that widget, then Add to home screen. Or press and hold an empty spot on your home screen, choose Widgets and find NormPix.",
            "Cookie clock: a clock in a cookie shape, in four styles - analog, analog with numbers, plain (only the hands), or digital with the date.",
            "Watch dial: the time on a face of two rings, the hour in the middle. The outer ring turns with the seconds and the inner one creeps round with the minutes.",
            "Recent transactions: your latest entries, with a button to add one.",
            "Add transaction: one tap to start an expense, an income or a transfer.",
        ),
        tips = listOf(
            "The clocks keep time on their own and open your phone's clock app when tapped.",
            "On Android 12 and later the widgets wear your wallpaper's colors, and the analog clocks have a second hand.",
            "Press and hold a clock on your home screen and choose Widget settings: make it transparent, or have the plain digital clock - for good, or when you make the widget small.",
            "While NormPix is locked, the widgets show nothing of your ledger.",
        ),
        link = GuideLink.Widgets,
    ),
    LookAndFeel(
        title = "Colors and themes",
        summary = "Make NormPix look like yours: light or dark, your wallpaper's colors, or a palette you pick.",
        hue = 3,
        steps = listOf(
            "Open Settings > Appearance and choose Light, Dark or the system's theme.",
            "In Colors, choose Wallpaper colors (Android 12 and later) or Other colors. Each palette shows the colors it gives the app: primary above, container and accent below.",
            "Choose Pure for black and white with greys between: black surfaces in dark, white in light.",
            "Fonts, icon shapes, transitions (pages, the back gesture - what it shows as you swipe back and how long its close takes -, sheets, the animation the app starts with and how the dock's pill moves between tabs) and the app icon each have a screen of their own in Appearance. Interface font has GS Flex, Nunito, your phone's font, or a font file - or the zip you download from Google Fonts, with every weight of the family. With 3D category icons the Settings list is in 3D too; Appearance > Icons > 3D icons in Settings keeps it flat. Appearance > Icons > Interface icons draws the app's icons as Material's or as the thinner Lucide set.",
        ),
        tips = listOf(
            "Every theme works in light and dark, and the pictures in this guide follow whichever you pick.",
        ),
        link = GuideLink.Colors,
    ),
    Backup(
        title = "Back up and move phones",
        summary = "Keep a copy of everything, and set NormPix up again on another phone.",
        hue = 5,
        steps = listOf(
            "Open Settings > Data & Backup.",
            "Choose Everything for a .zip with your data, pictures, settings and reminders, or Full backup, with pictures for your finance data and the bills and receipts attached to it.",
            "Lock it with a password when asked: nothing in the file can be read or restored without it. Keep the file somewhere safe; it is saved only where you choose.",
            "On the new phone, install NormPix and choose Restore from backup. It asks for the password of a locked backup, checks the file first and asks before replacing anything.",
        ),
        tips = listOf(
            "NormPix can't recover a forgotten backup password, so keep it somewhere safe.",
            "Automatic backup (in Data & Backup) makes the backup of everything by itself - daily, weekly or monthly - into a folder you pick, locked with a password of its own that you set once. It keeps the newest 5. Restore one the same way, with that password.",
            "A backup holds your categories - the ones you made or changed, and the ones your entries use. The app's own, untouched and unused, are left out and are there again after a restore.",
            "Saved cards are left out unless you choose to include them, and then they are locked with a password.",
            "Import a bank statement (in Data & Backup) reads a CSV file from your bank's website or app on this phone: pick the account it is for, check the columns NormPix guessed, then review every transaction before anything is saved. Entries already in NormPix are left unticked, so the same statement can be imported again safely, and all the ticked ones are added together, or none are.",
            "Check and recalculate works every balance out again from your entries.",
            "Sample data lets you explore NormPix without entering your own.",
        ),
        link = GuideLink.DataBackup,
    ),
    Privacy(
        title = "Lock and privacy",
        summary = "Everything stays on this phone, behind the lock you choose.",
        hue = 0,
        steps = listOf(
            "Open Settings > Security & Lock and turn on Require unlock.",
            "Choose the lock's scope: the Wallet only, or the entire app. Auto-lock decides how soon it locks again.",
            "To keep card numbers hidden even after unlocking, turn on Tap an NFC tag to reveal and register your tag.",
            "NormPix connects only to GitHub, to check for its own updates. When you tap Download update, your browser downloads the file; NormPix itself downloads and installs nothing.",
        ),
        tips = listOf(
            "Your data and card details are encrypted on this phone, backups can be locked with a password, and the app's screen " +
                "is protected from screenshots.",
            "There is no account and no analytics.",
        ),
        link = GuideLink.Security,
    ),
    ;

    companion object {
        /** The topic a route's or a saved state's [name] stands for, or null for a name that is none (a stale link). */
        fun named(name: String?): GuideTopic? = entries.firstOrNull { it.name == name }
    }
}
