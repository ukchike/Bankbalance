# Design audit — 29 Dec 2026 (v0.6.0 → v0.7.0)

Judged against the app's one job: **show every account's latest balance, and when the bank reported it, at a glance.**
Every main screen was photographed on an emulator (Android 8.1) in light, dark and 150% text, before and after.

| Area | v0.6.0 | v0.7.0 |
|---|---|---|
| Glanceability | 5/10 | 9/10 |
| Hierarchy and layout | 6/10 | 8.5/10 |
| Wording | 5/10 | 8.5/10 |
| Consistency | 6/10 | 8.5/10 |
| Accessibility | 6.5/10 | 8/10 |

## Balances
| Problem | Fix |
|---|---|
| Only one account fitted on the first screen | One compact row per account; the test phone shows four plus the total without scrolling |
| App name, page title and "Updated" line used a fifth of the screen | One page title; the SMS check time moved into the total card |
| "Updated" looked like the age of the balances | Now "SMS checked today, 11:57 AM"; each account keeps its own "as at" time |
| Optional tip sat above the accounts and never went away | Moved below them and can be dismissed |
| Large totals wrapped; status labels could run off the edge | Totals shrink to fit; labels wrap |
| A balance from last December looked like this December's | The year is shown when it isn't the current one (widgets too) |

## Accounts
- Each account took most of a screen. Now one row each; tapping shows totals, visibility, order and delete.
- "Hidden" and "not in total" are visible without opening anything.
- The delete dialog says what will happen and points to hiding as the safer choice.

## Activity (was Transactions)
- The list started two screens down, below budgets. It now comes first, grouped by day; Spending is its own section.
- System wording removed (`AIRTIME_DATA`, `MATCHED`, "92% confidence", "2026-12", "NGN 5,075.25").
- Tapping a transaction opens its details, category and account choice in one place.
- CSV export now says whether it worked; before, a failure was silent.

## Account details
- Shows when the balance was reported, which was missing.
- History comes before settings. Save is active only when something changed, then reads "Saved".

## Everywhere
- Heavy shadows removed; one set of corner sizes; bank-coloured badge used on every list.
- Status and navigation bar icons follow the theme chosen in the app, including behind sheets.
- Off switches and field borders were about 1.4:1 against white; now at least 3:1.
- Whole rows respond to taps, not only the small switch or word at the end.
- Light bank colours use dark initials. Contrast rules are covered by tests.
- At large text sizes, amounts move to their own line and the tab names fit.
- Content stops at a readable width on tablets and in landscape.
- Adding an account suggests known bank names. Passwords can be shown while typing.
- Widgets: readable accent and warning colours in light mode; larger refresh button. The Accounts widget
  cut off the fifth account on a standard size; it now shows the rows that fit and "+2 more" for the rest.

## Not verified
Android 12 or newer, a real tablet, and a full TalkBack pass.
