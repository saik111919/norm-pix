<!-- What the next release changed, one line for each change. The app's Changelog page (Settings > Updates & changelog) shows these lines as they are. -->
<!-- CI uses this file for a release only if it changed since the last release; otherwise the release lists commit subjects. Write for the person using the app, not for the code. -->
<!-- Headings (##) and bullets (-) show as headings and changes; keep each line short and on one line. -->
## Added
- Bulk-purchase and credit-card EMIs with No-Cost EMI discounts, 18% GST, and early foreclosure
- Convert any existing expense into an EMI while keeping its receipt, tags, and credit limit hold
- Insights toggle to compare monthly Cash flow against upfront Purchases when you have EMIs
- Wallet split into Money and Passes & IDs with an encrypted vault for PAN, Aadhaar, and PDF scans
- Offline pass import from CSV, JSON, Catima, and Apple .pkpass files, plus home-screen pass shortcuts
- One-tap expiry reminders for IDs and gift cards, and secure clipboard copy for ID details and PINs
- Attach a shared payment receipt directly to a matching existing or recurring transaction
- Encrypted vault media backup option inside full app backups and automatic backups
## Improved
- Cashback and rewards on UPI and PhonePe receipts now record the actual bank debit and note rewards
- Smoother scrolling, faster blur and SVG rendering, WAL database batching, and faster cold starts
- Card and barcode scanning now runs off the main thread and survives camera round-trips reliably
## Fixed
- Passes stay accessible, exportable, and restorable even when Store cards is turned off
- Wallet card due dates match Bills due, and card-funded EMIs now appear accurately in Forecast
- Card limit alerts and over-limit checks include active credit-card EMI holds without double-counting
- Loan editor, recurring EMI schedules, card-back contrast, and statement duplicate checks refined
