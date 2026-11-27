# Kosh — personal budget app (Android)

Tracks each month against that month's income: how much you spent, invested and saved in the bank.
Bank balances and net worth live on their own Balances screen.

## Install on your phone

1. Open this repository on GitHub → **Releases** → the newest **Kosh 0.1.x**.
2. Download the `.apk` file and open it. Android may ask you to allow installs from your browser or file manager the first time.
3. To update later, install the newer APK the same way. Your data stays, because every build is signed with the same key.

Every push to `main` builds a new APK automatically (see `.github/workflows/build.yml`).

## What version 0.1 does

- **Home:** income received this month, split into spent / invested / saved in bank, against your savings goal; daily spending; budget by group.
- **Entries:** add expenses, income and transfers on any date. Income sources include Salary, Borrowed, Dividend, Profit from demat, Rental income and more; add your own in Settings.
- **Salary at month end** counts for the next month (can be turned off, and changed on each entry).
- **Balances:** bank balance with a daily trend, cash and wallets, credit card dues, investments, net worth.
- **Budget:** plan a limit per category; copy last month or use the 3-month average.
- **Insights:** share of income kept over 6 months; spending by group; income by source.
- **Settings:** themes (System, Light, Dark, Pure black), 5 accent colours, Indian or international number format, savings goal, backup file (save to phone or Google Drive), restore, CSV export.

## Coming next

1. Import bank, UPI and credit card statements; fill in missed expenses and sort them into categories automatically.
2. Read bank SMS for instant entries (small helper app, installed once from a PC).
3. Website sync for banks, cards and demat (you log in; the app never stores passwords).
4. Investments detail (PPF, FD, RD, NPS, bonds), dividends and cashback, reminders.
5. Fingerprint lock, automatic Google Drive backup, PDF reports.

## Notes for developers

- Kotlin, Jetpack Compose (Material 3), Room. Money is stored as whole paise.
- The signing key is in `keystore/` with its password in `app/build.gradle.kts`. Keep this repository private.
