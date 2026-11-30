# Bank Archaeologist

Track item ages, deposits, withdrawals, and stack sizes in your bank.

Made by **Siss**.

## Bank tooltips

Hover over an item in your bank to see its current bank stay, latest deposit and withdrawal, and withdrawal count. Tooltips appear only inside the open bank. Item names, first tracked dates, and years are hidden by default; each can be enabled in settings.

![Item history shown while hovering over Coins in the bank](docs/images/bank-hover.png)

*Shown with item name, first tracked date, and years enabled.*

## Sidebar

Click the pink **BA** icon to browse your bank history. Search by item name, find items you haven't touched in months, or sort by longest bank stay and most withdrawals. Click an item for its dates, transfer totals, and a chart of its stack size.

The summary shows tracked items, untouched items and their estimated GP value, and the age of your oldest record.

![Bank Archaeologist sidebar](docs/images/sidebar.png)

*These screenshots use test data to demonstrate older item dates.*

## Tracking

Opening your bank records every item, including other tabs and items outside the visible area. Each new item gets that moment as its starting date. Existing dates are kept, and nothing needs to be moved to start tracking.

Tracking starts when the plugin first sees an item. It cannot recover earlier ownership dates or activity while it was disabled or the client was closed. Changes found on your next visit update stack sizes without inventing deposit or withdrawal dates. “Not recorded” means that transfer hasn't been observed.

Withdrawing the last of an item ends its bank stay. Returning it starts a new stay while preserving its first tracked date. Placeholders are excluded, noted items share their unnoted history, and deposits of worn equipment are included. Deposit boxes, group storage, and the seed vault don't record transfers.

## Settings

- **Bank item tooltips:** turn bank hover information on or off.
- **Tooltip: show years:** include the year in tooltip dates. Off by default.
- **Tooltip: first tracked:** show when an item was first tracked. Off by default.
- **Tooltip: item name:** show the item name above its history. Off by default.
- **Dust collector age:** days without an observed quantity change before an item counts as untouched. Defaults to 90 days.
- **Bank birthdays:** notifications at 30, 90, 180, and 365 days, then each year of a recorded bank stay.
- **Screenshot tools:** display older dates for a selected item using test data. **Undo preview** restores the normal display. Saved history and birthday notifications are unaffected.

**Reset history** in the sidebar clears the current account's dates and counts after confirmation. If your bank is open, tracking restarts immediately.

## Saved history

History is stored locally, separately for each RuneScape profile. Disabling the plugin stops recording and keeps your records. Nothing is uploaded by the plugin, and history does not automatically sync between computers.

Quantity charts retain up to 400 points per item, with recent changes kept individually and older observations grouped by day. First tracked dates and transfer totals are kept separately. GP values use current RuneLite prices; `~` means some items have no available price.

## License

[BSD 2-Clause](LICENSE).
