# Putting Habits & Money on Google Play

This branch (`claude/playstore-ready`) is the store version of the app. It has the same features as the test build (voice notes and recordings in the journal, the WhatsApp notes import, the Year view, the faster journal for years of entries, the data-safety fixes), and differs from it in four ways:

- **No internet.** Google Sheet sync, Google Drive backup, account sign-in and Wi-Fi mode for the laptop are left out, since they need the internet. Money keeps everything on the phone, with **Settings, Expenses file (CSV)** to export spends and import them back. Import skips spends that are already in the app. The app no longer asks for the internet permission.
- **Old sheet data is kept.** If a backup or an older install was synced with a Google Sheet, its spends and income turn into normal data on the phone the first time the app opens.
- **Targets Android 16 (API 36).** Google Play has required this for new apps and updates since 31 August 2026.
- **CI builds an `.aab`.** Google Play needs this bundle format. Every push to this branch updates the `playstore-build` pre-release on GitHub with the `.aab` and an APK to try first.

## What you need to do

### 1. Create a Play Console account
Sign up at https://play.google.com/console with a one-time US$25 fee, and complete the identity check. If it's a **personal** account, Google makes you run a closed test with at least **12 testers for 14 days** before you can publish to everyone. Friends and family with Android phones and Gmail addresses are enough.

### 2. Make an upload key, once, on your computer
You need Java installed (it comes with Android Studio). Run this and pick passwords when asked:

```
keytool -genkeypair -v -keystore upload.jks -alias upload -keyalg RSA -keysize 2048 -validity 10000
```

Keep `upload.jks` and its passwords somewhere safe, such as a password manager, and **never commit it to git**. If you lose it, Play support can reset it. Google keeps the real app-signing key itself (Play App Signing).

### 3. Give the key to GitHub Actions
In the repo go to **Settings, Secrets and variables, Actions, New repository secret** and add four secrets:

| Secret | Value |
|---|---|
| `UPLOAD_KEYSTORE_BASE64` | the output of `base64 -w0 upload.jks` (on a Mac: `base64 -i upload.jks`) |
| `UPLOAD_STORE_PASSWORD` | the keystore password |
| `UPLOAD_KEY_ALIAS` | `upload` |
| `UPLOAD_KEY_PASSWORD` | the key password (often the same) |

Then re-run the latest workflow on this branch, or push any change. The `playstore-build` release notes will say "signed with your upload key". Until then the `.aab` is signed with the debug key, and Play Console refuses it.

### 4. Host the privacy policy
Play needs a public link. `docs/privacy-policy.html` is ready, but first replace `YOUR-EMAIL-HERE` with the contact email you want to show. The repo is private, so host the page somewhere public. Two easy options are a free Google Sites page with the text pasted in, or a public GitHub Gist viewed through a gist-rendering site.

### 5. Create the app in Play Console and fill in the listing
Use the text below and the pictures in `docs/store/`.

- **App icon:** `docs/store/icon-512.png`
- **Feature graphic:** `docs/store/feature-graphic.png` (1024 x 500)
- **Phone screenshots:** `docs/store/screenshot-1-today.png` to `screenshot-6-journal.png` (1080 x 1920)

To redraw them after changing the app, run `node docs/tools/store-assets.js`.

### 6. Answer the App content forms
Suggested answers for this app:

- **Privacy policy:** your hosted link from step 4.
- **Ads:** No ads.
- **App access:** All functionality is available without special access. A fresh install has no PIN, so reviewers can open everything.
- **Content rating:** fill in the questionnaire. Category: Utility, productivity, communication or other. Answer No to everything (no violence, user-to-user content, gambling and so on).
- **Target audience:** 18 and over is the simplest choice. It is not designed for children.
- **Data safety:**
  - Does your app collect or share user data? **No.** Nothing leaves the phone and there is no internet permission.
  - Optional data deletion link: not needed.
- **Foreground service (microphone):** journal voice notes keep recording when the screen turns off, so Play Console asks you to declare the microphone foreground service. Pick "Microphone", describe it as "Records a voice note the user started in the journal, and keeps going when the screen is off. A notification shows while it records.", and add a short screen recording of starting a voice note.
- **Financial features:** the app only records your own spending. It doesn't move money, give loans or connect to banks. Pick the option for personal budgeting or expense tracking if it's listed, otherwise "My app doesn't provide any financial features".
- **Health apps:** No.
- **Government app / News app:** No.

### 7. Upload and test
1. Go to **Testing, Closed testing**, create a track and upload the `.aab` from the `playstore-build` release.
2. Add your 12+ testers' emails and send them the opt-in link. Each tester must stay opted in for 14 days.
3. Then apply for production access in the Dashboard and roll out to production.

### Moving your own data to the Play version
The Play version is signed with a different key from the test APKs, so it can't install over them. Before switching:

1. In the test app, go to **Settings, Back up** and save the file.
2. Uninstall the test app, then install from Play.
3. In the new app, go to **Settings, Restore from backup** and pick the backup file.

Spends from a connected Google Sheet come across too, because they're inside the backup.

## Store listing text

**App name** (up to 30 characters)
Habits & Money: Daily Tracker

**Short description** (up to 80 characters)
Track habits, keep a private journal and log your spending, all on your phone.

**Full description**

Habits & Money puts three daily things in one calm app: the habits you're building, a journal for your thoughts, and what you spent today.

TRACK HABITS
• Tick a habit done or missed in one tap, for today or any earlier day
• Choose compact, detailed or minimal habit tiles
• See the month as a sheet, a calendar, a timeline or a whole year
• Insights show your completion over time, your best days of the week and your longest streaks
• A habit can follow a spending category, so "No eating out" marks itself from your spends

WRITE A JOURNAL
• A clean writing page with prompts when you're stuck
• Search every entry
• Give the journal its own PIN or fingerprint lock, so people you let into the app can't read it

KNOW YOUR MONEY
• Add a spend in seconds: amount, category, bank or card
• See what you spent this month, what's left from your income, and what you spent today
• Charts show where the money went, and you can jump to any past month or year
• Export to CSV for Sheets or Excel, and import a CSV back

HOME SCREEN WIDGETS
• Today's habits, habit rings, streaks, month rings and your journal
• Money this month, a spending pill with today's spend, and today's habits next to today's spending
• One UI style options for background, transparency and text colour

PRIVATE BY DESIGN
• No account, no ads, no tracking
• The app has no internet access, so your data never leaves your phone
• App PIN and fingerprint lock, and password-protected backups

**Category:** Productivity
**Tags:** Habit tracker, Expense tracker, Journal
