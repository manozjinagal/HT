# Habits

A personal habit tracker for Android, built like the Excel sheet it replaces: habits as rows, days as columns, and each day marked **done** or **missed**.

## Download

**Habits Sync (test app with Wi-Fi mode and website sync): [⬇ Download Habits-Sync.apk](https://github.com/manozjinagal/HT/releases/download/sync-preview/Habits-Sync.apk)** ([release page](https://github.com/manozjinagal/HT/releases/tag/sync-preview)). It installs next to Habits and doesn't replace it. Built from the `claude/project-thread-bcms8m` branch.

**[⬇ Download the latest APK](https://github.com/manozjinagal/HT/releases/latest/download/Habits.apk)**

Open the link on your Android phone, then tap the downloaded file to install. If Android asks, allow your browser to install apps.

Want to try changes that aren't merged yet? Get the [preview APK](https://github.com/manozjinagal/HT/releases/download/preview/Habits-preview.apk) instead. It's built from the newest open pull request.

To try Habits with the Money tab (the expense tracker from Wealfy, merged in), get the [Habits + Money test build](https://github.com/manozjinagal/HT/releases/download/money-preview/Habits-money-preview.apk). It's built from the `claude/project-thread-it59ok` branch and installs over Habits, keeping your habits and journal.

**Google Drive backup test build:** [⬇ Download Habits-preview.apk](https://github.com/manozjinagal/HT/releases/download/preview/Habits-preview.apk) ([release page](https://github.com/manozjinagal/HT/releases/tag/preview), tap the .apk under Assets). Built from the `claude/project-thread-2jpli7` branch (pull request #7). It installs over Habits + Money and keeps your data. Setup: [drive-backup/SETUP.md](drive-backup/SETUP.md).

## Website and sync (test)

The `claude/project-thread-bcms8m` branch adds sign-in with email and password, and syncs your habits, journal and money between the phone and a website.

- **Website**: https://manozjinagal.github.io/HT/ (GitHub Pages, built from this branch into `gh-pages`). It opens on a sign-in screen. Signing out removes the data from that browser.
- **Habits Sync test app**: [Habits-Sync.apk](https://github.com/manozjinagal/HT/releases/download/sync-preview/Habits-Sync.apk). It has its own app id (`com.manoz.habits.sync`) and name, so it installs next to Habits instead of over it. Sign in from Settings, Account and sync. To bring your data across, back up in Habits and restore in Habits Sync, then sign in.
- **Backend**: a free Supabase project. Run [`supabase/setup.sql`](supabase/setup.sql) once in its SQL Editor. Row-level security means each account can only read and write its own row. The project URL and publishable key in the app are meant to be public; the password and those policies protect the data. PIN locks stay on each device and are never uploaded.
- **Wi-Fi mode (no internet needed)**: in Habits Sync, Settings, Use on your laptop, tap Start Wi-Fi mode. The phone runs a small web server as a background service (with a notification and a Stop button) and shows an address like `192.168.1.5:8080` and a 6-digit code. Open the address in the laptop's browser on the same Wi-Fi and enter the code once. The laptop then reads and writes the phone's data directly, with the laptop layout. Traffic stays on your home network but isn't encrypted, so use it on Wi-Fi you trust.
- **Sync**: each change is merged three ways (last synced copy, this device, the cloud), so edits made on the phone and the website at the same time are both kept.

## What it does

- **Today**: tick each habit done (✓) or missed (✕), with your streak and the last 7 days at a glance. Switch to yesterday or earlier days to fill in what you forgot.
- **Month**, five ways to look at it (Sheet, Calendar, Timeline, Year and Insights):
  - **Sheet**: the spreadsheet view. Tap a square to cycle done → missed → blank. Daily % along the bottom and monthly % per habit on the right.
  - **Calendar**: a heatmap of the month for all habits together, plus a small calendar per habit.
  - **Timeline**: day by day, newest first, showing what you did and missed.
- **Insights** (in the Month tab): completion %, completion over time (line chart), completion by habit (bars), current and best streaks, best days of the week, and a 12-month heatmap (all habits or one).
- **Journal**: write entries with a heading and your thoughts, from Today or any past day. The page saves as you type and has prompts to help you start. Calendar days with an entry show a yellow dot. The Journal tab lists every entry by month, with search.
- **Health log** (Journal, Health): what you had, when, a short description, the medicines you took and whether each helped, the doctor you saw and when you got better. Only what happened and the date are needed. While you're ill it stays at the top with an "I'm better now" button. Search a problem, medicine or doctor to see past times and what helped. Prescription photos (camera or gallery) are kept as files on the phone and go to Google Drive backup, encrypted, like voice notes. The journal PIN covers it, and nothing shows on Today or the widgets.
- **Year view and month picker**: see all 12 months at once, or tap the month name to jump to any month or year.
- **App lock**: set a 4 or 6-digit PIN (Habits tab, Security) and optionally unlock with your fingerprint. The PIN is never stored, only a salted PBKDF2 hash. Exporting, backing up, restoring, loading sample data and erasing all need the PIN, and erasing can't be done until a PIN is set.
- **Locked backups**: backup files (`.habits`) are encrypted with AES-GCM using a password you choose, so they can't be read or restored on another phone without it.
- **Journal lock**: give the journal its own PIN (Settings, Security), different from the app PIN, with optional fingerprint. Family can open the app to see habits and money, but the journal and health log stay locked and lock again whenever you leave the app.
- **Home screen widgets** (10): **Money this month** (spent, what's left, today's spend and top categories), **Spending pill** (a glass pill with a ring that fills as the month's money goes out, spent this month, what's left and today's spend) and **Today: habits and money**, plus the habit widgets: styled after Samsung Health: Today's habits (scrolls, tap a row to tick), Habit wheel in 2x1, 2x2 and 4x2 (one ring that fills in your habits' colours, plus a week row of small rings), Streaks, Month rings and Journal. Long-press a widget and tap Settings for One UI style options: background (Dark, Auto, White, Paper, Ink), transparency, text colour and title on/off. A privacy option hides habit names on widgets.
- **Money**: the expense tracker from Wealfy. Spends for any month with the total spent, income, left over and % saved; tap the month name to jump to any month or year. **Search** (the magnifier next to Synced) finds spends by name or item across all months, like "brother" or "subscription", with the total, the split by category and year, and each spend. Charts show where the money went (tap a category to list its spends) and income vs money paid out by month. Tap a spend to see its details and receipt; Edit at the top opens the form to change or delete it. Add or edit a spend with its category and whether it was paid by bank, UPI, cash or credit card. **Receipt photos** (camera or gallery, optional, more than one if needed) are shrunk to about 350 KB or less and kept as files on the phone; spends that have one show a small photo mark, searching "receipt" lists them, and they go to Google Drive backup, encrypted, like voice notes. They stay on the phone and are not sent to the Google Sheet. Today shows what you spent today and how much a day is left this month, and journal entries show what you spent that day.
- **Habits that follow a category**: a habit like "No eating out" can mark itself from Money, done on days with no spend in that category and missed on days with one.
- **Google Drive backup** (optional): a locked copy of everything goes to your own Google Drive once a day, through a small Apps Script you deploy once (free, no Cloud Console). It's encrypted on the phone with your passphrase first, and the last 30 are kept. Restore on a new phone with the same link and passphrase. **Check my passphrase** opens the newest backup with what you type, any time, so you know it still works. Setup: [drive-backup/SETUP.md](drive-backup/SETUP.md).
- **Google Sheet sync** (optional): connect Wealfy's Apps Script web app and spends sync both ways with your expense sheet. See Wealfy's SHEET_SYNC.md for the setup.
- **Settings** (gear on Today, Journal and Money): your habits, Appearance, Money (row style, Google Sheet, which categories count), Security, Your data and More.
- **Habits**: add, edit, reorder, set a start and end date (e.g. "just for December"), pick an icon and colour.
- Light "graph pad" and dark "blueprint" themes (follows the phone, or pick one). Type is Bricolage Grotesque (SIL OFL, bundled in `assets/fonts`).
- Export a month to CSV in the same layout as the spreadsheet (opens in Excel), back up to an encrypted file and restore.

All data stays on the phone (no account). The only internet use is the optional Google Sheet sync and Google Drive backup, which talk to script.google.com and nothing else.

## Install

Every push to `main` builds an APK with GitHub Actions and publishes it under **Releases**, so the download link above always points to the newest version. New versions install over the old one and keep your data, because every build is signed with the same key (`app/debug.keystore`, a personal-use key, not a Play Store key).

Pull requests also build an APK: open the workflow run and download it from **Artifacts**.

## Project guide

Open **[docs/index.html](docs/index.html)** in a browser (download or clone the repo first, it works offline). It's a searchable map of the whole app: every tab, colour, size, icon and setting, with the file and line to change and a phone picture with numbered spots. After changing the app, run `node docs/tools/build-guide.js` to refresh its line numbers and screenshots.

## How it's built

- `app/src/main/assets/index.html`: the whole app (HTML, CSS and JavaScript, no libraries). You can open it in a desktop browser to try it.
- `app/src/main/java/com/manoz/habits/MainActivity.java`: a full-screen WebView plus a small bridge for saving and opening files and matching the status bar to the theme.
- Data is kept in the WebView's `localStorage` under `habits.v1`.
