# LuTrex Android app

A small Android app that opens LuTrex (https://lj-77-thecreator.github.io/LuTrex/) full screen,
with an icon in the app drawer. The app always shows the newest web version, works offline after
the first start, saves backups/templates to Downloads, sends `.ics` reminders straight to the
Calendar app, and shows LuTrex alerts as Android notifications.

**Download:** https://github.com/LJ-77-thecreator/LuTrex/releases/latest/download/LuTrex.apk

It is built automatically by GitHub Actions (`.github/workflows/android.yml`) whenever something in
`android/` changes. Every build gets a higher version number so it installs over the old one.
`lutrex.keystore` is the signing key (password protected; the password is only in the GitHub
secret `LUTREX_KEY_PASSWORD`). Keep it unchanged, or updates will not install over the existing app.

First signed build: 2026-12-07.
