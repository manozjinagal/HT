# Habits

A personal habit tracker for Android, built like the Excel sheet it replaces: habits as rows, days as columns, and each day marked **done** or **missed**.

## Download

**[⬇ Download the latest APK](https://github.com/manozjinagal/HT/releases/latest/download/Habits.apk)**

Open the link on your Android phone, then tap the downloaded file to install. If Android asks, allow your browser to install apps.

Want to try changes that aren't merged yet? Get the [preview APK](https://github.com/manozjinagal/HT/releases/download/preview/Habits-preview.apk) instead. It's built from the newest open pull request.

## What it does

- **Today**: tick each habit done (✓) or missed (✕), with your streak and the last 7 days at a glance. Switch to yesterday or earlier days to fill in what you forgot.
- **Month**, three ways to look at it:
  - **Sheet**: the spreadsheet view. Tap a square to cycle done → missed → blank. Daily % along the bottom and monthly % per habit on the right.
  - **Calendar**: a heatmap of the month for all habits together, plus a small calendar per habit.
  - **Timeline**: day by day, newest first, showing what you did and missed.
- **Insights**: completion %, completion over time (line chart), completion by habit (bars), current and best streaks, best days of the week, and a 12-month heatmap (all habits or one).
- **Journal**: write entries with a heading and your thoughts, from Today or any past day. The page saves as you type and has prompts to help you start. Calendar days with an entry show a yellow dot. The Journal tab lists every entry by month, with search.
- **Year view and month picker**: see all 12 months at once, or tap the month name to jump to any month or year.
- **App lock**: set a 4 or 6-digit PIN (Habits tab, Security) and optionally unlock with your fingerprint. The PIN is never stored, only a salted PBKDF2 hash. Exporting, backing up, restoring, loading sample data and erasing all need the PIN, and erasing can't be done until a PIN is set.
- **Locked backups**: backup files (`.habits`) are encrypted with AES-GCM using a password you choose, so they can't be read or restored on another phone without it.
- **Home screen widgets** (7), styled after Samsung Health: Today's habits (scrolls, tap a row to tick), Habit wheel in 2x1, 2x2 and 4x2 (one ring that fills in your habits' colours, plus a week row of small rings), Streaks, Month rings and Journal. Long-press a widget and tap Settings for One UI style options: background (Dark, Auto, White, Paper, Ink), transparency, text colour and title on/off. A privacy option hides habit names on widgets.
- **Habits**: add, edit, reorder, set a start and end date (e.g. "just for December"), pick an icon and colour.
- Light "graph pad" and dark "blueprint" themes (follows the phone, or pick one). Type is Bricolage Grotesque (SIL OFL, bundled in `assets/fonts`).
- Export a month to CSV in the same layout as the spreadsheet (opens in Excel), back up to an encrypted file and restore.

All data stays on the phone (no account, no internet).

## Install

Every push to `main` builds an APK with GitHub Actions and publishes it under **Releases**, so the download link above always points to the newest version. New versions install over the old one and keep your data, because every build is signed with the same key (`app/debug.keystore`, a personal-use key, not a Play Store key).

Pull requests also build an APK: open the workflow run and download it from **Artifacts**.

## Project guide

Open **[docs/index.html](docs/index.html)** in a browser (download or clone the repo first, it works offline). It's a searchable map of the whole app: every tab, colour, size, icon and setting, with the file and line to change and a phone picture with numbered spots. After changing the app, run `node docs/tools/build-guide.js` to refresh its line numbers and screenshots.

## How it's built

- `app/src/main/assets/index.html`: the whole app (HTML, CSS and JavaScript, no libraries). You can open it in a desktop browser to try it.
- `app/src/main/java/com/manoz/habits/MainActivity.java`: a full-screen WebView plus a small bridge for saving and opening files and matching the status bar to the theme.
- Data is kept in the WebView's `localStorage` under `habits.v1`.
