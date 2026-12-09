# Habits

A personal habit tracker for Android, built like the Excel sheet it replaces: habits as rows, days as columns, and each day marked **done** or **missed**.

## What it does

- **Today**: tick each habit done (✓) or missed (✕), with your streak and the last 7 days at a glance. Switch to yesterday or earlier days to fill in what you forgot.
- **Month**, three ways to look at it:
  - **Sheet**: the spreadsheet view. Tap a square to cycle done → missed → blank. Daily % along the bottom and monthly % per habit on the right.
  - **Calendar**: a heatmap of the month for all habits together, plus a small calendar per habit.
  - **Timeline**: day by day, newest first, showing what you did and missed.
- **Insights**: completion %, completion over time (line chart), completion by habit (bars), current and best streaks, best days of the week, and a 12-month heatmap (all habits or one).
- **Habits**: add, edit, reorder, set a start and end date (e.g. "just for December"), pick an icon and colour.
- Light "graph pad" and dark "blueprint" themes (follows the phone, or pick one). Type is Bricolage Grotesque (SIL OFL, bundled in `assets/fonts`).
- Export a month to CSV in the same layout as the spreadsheet (opens in Excel), back up to a file and restore.

All data stays on the phone (no account, no internet).

## Install

Every push to `main` builds an APK with GitHub Actions and publishes it under **Releases**. On your phone, open the latest release, tap the `.apk`, and allow installing from your browser if Android asks. New versions install over the old one and keep your data, because every build is signed with the same key (`app/debug.keystore`, a personal-use key, not a Play Store key).

Pull requests also build an APK: open the workflow run and download it from **Artifacts**.

## How it's built

- `app/src/main/assets/index.html`: the whole app (HTML, CSS and JavaScript, no libraries). You can open it in a desktop browser to try it.
- `app/src/main/java/com/manoz/habits/MainActivity.java`: a full-screen WebView plus a small bridge for saving and opening files and matching the status bar to the theme.
- Data is kept in the WebView's `localStorage` under `habits.v1`.
