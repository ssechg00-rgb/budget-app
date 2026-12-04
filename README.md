# Kosh — personal budget app (Android)

Tracks each month against that month's income: how much you spent, invested and saved in the bank.
Bank balances and net worth live on their own Balances screen.

## Install on your phone

1. Open this repository on GitHub → **Releases** → the newest **Kosh 0.2.x**.
2. Download the `.apk` file and open it. Android may ask you to allow installs from your browser or file manager the first time.
3. To update later, install the newer APK the same way. Your data stays, because every build is signed with the same key.

Every push to `main` builds a new APK automatically (see `.github/workflows/build.yml`).

## Notes for developers

- Kotlin, Jetpack Compose (Material 3), Room. Money is stored as whole paise.
- The signing key is in `keystore/` with its password in `app/build.gradle.kts`. Keep this repository private.
