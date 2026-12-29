<p align="center"><img src="docs/brand/bankbalance-logo-512.png" width="120" alt="BankBalance logo"></p>

# BankBalance

See every bank account you have, and its latest balance, in one Android app — read automatically from your bank SMS alerts (and, optionally, banking-app notifications). No bank logins, PINs or OTPs, and nothing leaves your phone.

## How it works
- **Accounts are discovered for you.** Each bank SMS that reports a balance is matched to an account by bank + currency + (masked) account number, e.g. `219****043`. If the account is new, it is created.
- **Always the newest balance.** The bank's stated time is used when it can be read; otherwise the time the SMS arrived. An older SMS never overwrites a newer balance.
- **Automatic scanning.** The inbox is scanned whenever the app opens (180 days the first time, then only new messages); new bank SMS are processed the moment they arrive; and a background job re-checks every 2 hours.
- **Private by default.** Optional app lock (fingerprint, face or phone PIN), hidden from the recent-apps screen and screenshots, and an eye button that masks every amount in the app, widgets and alerts.
- **Per-account detail.** Tap an account for its balance history (with a trend line), a nickname ("Salary"), a low-balance alert and manual correction. Reorder accounts in the Accounts tab.
- **Encrypted backup.** A password-protected backup file (AES-256-GCM, PBKDF2 key) moves your accounts, nicknames, alerts and corrections to a new phone; restore merges with accounts already re-found from SMS.
- **Automatic weekly backup.** Choose a folder and a password once; an encrypted backup is written there every week (plus "Back up now"), keeping the newest 4. The password is held in Keystore-protected storage so the background job can encrypt without asking.
- **You stay in control.** Adjust a balance by hand (a later SMS takes over again), hide accounts, exclude them from totals, export everything, or delete an account and its history.
- **Home-screen widgets** in three sizes: *Total balance* (2×2), *Accounts* list (4×3) and *Balance strip* (4×1), each with a refresh button.
- **Activity (secondary).** Debits and credits from the same alerts, grouped by day and categorised, with monthly spending and budgets under *Spending*.

Balances are the latest figures your bank *reported*, not live bank-API balances. Totals are kept separate per currency.

## Banks recognised
Access, Citibank, Coronation, Ecobank, FairMoney, Fidelity, FirstBank, FCMB, Globus, GTBank, Heritage, Jaiz, Keystone, Kuda, LAPO MFB, Lotus, Moniepoint, OPay, Optimus, PalmPay, Parallex, Polaris, PremiumTrust, Providus, Signature, Source MFB, Stanbic IBTC, Standard Chartered, Sterling, SunTrust, Taj, Titan Trust, UBA, Union, Unity, VFD, Wema/ALAT and Zenith (see `parser/Institutions.kt`). Message formats are recognised by pattern, not per-bank templates; if a bank's alerts aren't picked up, add a redacted sample as a test in `NigerianBankMessageParserTest` and adjust the parser.

## Privacy & security
- The database is encrypted with SQLCipher; its key is random and held only in Android Keystore–backed storage.
- Nothing is uploaded. Cloud backup and device-to-device transfer are disabled for app data, because the Keystore key cannot leave the phone (a copied database would be unreadable).
- Only bank alerts are kept; other SMS are read on-device and discarded.
- Alerts count only when they come from a bank's sender name or short code. Texts from ordinary phone numbers and chat apps are ignored, so nobody can fake a balance by texting you.
- Tests use made-up names, numbers and amounts. This repository is public: never paste a real alert into it.

## Building
- Kotlin, Jetpack Compose, Room + SQLCipher, Glance (widgets), WorkManager. `compileSdk` 36, `minSdk` 26.
- `gradle testDebugUnitTest` runs the unit tests; `gradle assembleRelease` builds a signed APK when `ANDROID_KEYSTORE_PATH`, `ANDROID_KEYSTORE_PASSWORD`, `ANDROID_KEY_ALIAS` and `ANDROID_KEY_PASSWORD` are set.
- Release builds are shrunk with R8 (`proguard-rules.pro` keeps SQLCipher, Room, Glance and WorkManager entry points).
- GitHub Actions (`.github/workflows/ci.yml`) runs the unit tests and a debug build on every push.
- Debug builds include a *Widget gallery* activity (`com.bankscope/.debug.WidgetGalleryActivity`) that hosts all three widgets for visual checks; run `adb shell appwidget grantbind --package com.bankscope` once first.
- The logo is generated from `docs/brand/bankbalance-logo.svg`'s shapes into the adaptive-icon vectors in `res/drawable`.

## Not implemented
- Gmail/email ingestion (a parsing adapter exists but there is no OAuth or retrieval).
- Cloud sync.

More background: [requirements](docs/REQUIREMENTS.md), [architecture](docs/ARCHITECTURE.md), [parser design](docs/BANK_PARSERS.md).
