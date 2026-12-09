<!-- What the next release changed, one line for each change. The app's Changelog page (Settings > Updates & changelog) shows these lines as they are. -->
<!-- CI uses this file for a release only if it changed since the last release; otherwise the release lists commit subjects. Write for the person using the app, not for the code. -->
<!-- Headings (##) and bullets (-) show as headings and changes; keep each line short and on one line. -->
## Fixed
- Repeating reminders stay scheduled on future cycles after overdue, edited, restored, or undone ones
- Missed repeat cycles after a restart are caught up, and early or duplicate alarms no longer ring twice
- Alarms, reminders, and card expiry alerts now follow time-zone changes without needing an app restart
- Lock-screen and in-app alerts close or update when handled elsewhere and ignore accidental double taps
- Floating reminder cards only show when a notification posts, dismiss individually, and never overlap
- Repeating payment reminders stay synced on Edit schedule, date or type edits, and 31st-of-month dates
- Home's Next 7 days combines a repeating payment and its same-day reminder into one row
- Card expiry alerts now obey the in-app Allow notifications toggle, and Turn on re-enables it cleanly
- Editing a reminder updates its state and repeat schedule accurately, and Clock alarms handle final repeats
- Notification Centre banners track each repeat separately and display custom category names
