# Google Drive backup: one-time setup

Habits can keep a locked copy of your habits, journal, health log and money in your Google Drive, every day, so you can get it all back if you lose your phone.

- **Locked on the phone first.** Before anything leaves the phone it's encrypted (AES-GCM) with a passphrase only you know. Google stores scrambled data. The script never sees your passphrase.
- **Free.** It runs as a small Google Apps Script in your own Google account and saves to your own Drive. No Google Cloud Console, no billing, no card. A backup is a few hundred KB at most, and only the last 30 are kept.
- **Doesn't touch the money sheet.** It's a separate script with its own link and its own Drive folder. Money sheet sync and Wi-Fi mode work exactly as before.

It takes about 5 minutes, easiest on a laptop.

**Already set up, and want your journal voice notes backed up too?** Skip to [Update the script for voice notes](#update-the-script-for-voice-notes). It takes 2 minutes and keeps your link and passphrase.

## 1. Make the script

1. Go to **[script.google.com](https://script.google.com)** and sign in with the Google account whose Drive you want to use.
2. Click **New project**. Click "Untitled project" at the top and name it **Habits backup**.
3. Delete everything in the editor, then paste in the whole script below (or from [`Code.gs`](Code.gs)). GitHub has a copy button at the top right of the box.
4. Press **Ctrl+S** (or the disk icon) to save.

## 2. Publish it as a web app

1. Click **Deploy** (top right) > **New deployment**.
2. Click the gear next to "Select type" and choose **Web app**.
3. Set **Execute as: Me** and **Who has access: Anyone**. ("Anyone" is needed so the app can reach it without a Google sign-in. Strangers can't use it: it only answers to your passphrase, and everything it holds is encrypted.)
4. Click **Deploy**, then **Authorize access** and pick your account.
5. Google will say **"Google hasn't verified this app"**. That's normal for your own script. Click **Advanced** > **Go to Habits backup (unsafe)** > **Allow**. (It asks for Drive access so it can save the backups in a folder.)
6. Copy the **Web app URL**. It looks like `https://script.google.com/macros/s/AKfy…/exec`.

You can check it works by opening that link in a browser: it should say *"Habits backup is ready."*

## 3. Connect the app

1. In Habits, open **Settings > Google Drive backup**.
2. Paste the link and tap **Set up**.
3. Choose a passphrase. Tap **Suggest one** for 5 random words, like `maple otter lantern cobalt plum`.
   - **Don't use dates** like your birthday or joining date. They feel private but they're among the first things anyone guesses, and the backup sits in the cloud where it can be guessed at forever.
   - **Write it down** on paper or in a password manager, not only on this phone. **If you lose the passphrase, nobody can open the backups, not even you.**
4. The first backup runs straight away. A folder called **Habits backups** appears in your Drive.

From then on it backs up by itself once a day (when you open or leave the app, if anything changed). **Back up now** does one straight away.

## Check your passphrase now and then

Open **Settings > Google Drive backup > Check my passphrase** and type it. The app downloads your newest backup and tries to open it with only what you typed, like a new phone would, then tells you what's inside. Nothing on the phone changes. The row shows the last time it worked. If it's wrong, see [Forgot the passphrase](#forgot-the-passphrase) while the phone still has your data.

## New phone? Getting it back

1. Install Habits and open **Settings > Google Drive backup**.
2. Paste the **same link** (it's in your Apps Script project under Deploy > Manage deployments), tap **Set up** and type the **same passphrase**.
3. It finds your backups and offers **Restore the newest**. Or tap **Restore** any time to pick an older one.

You can also download a `.habits` file from the Drive folder and open it with **Settings > Your data > Restore from backup**, using the same passphrase.

## Update the script for voice notes

Voice notes you record in the journal are backed up to the same Drive, locked with the same passphrase, each one once, into a **Voice notes** folder inside **Habits backups**. Scripts made before voice notes don't know how to store them yet, and the app tells you so in **Settings > Google Drive backup**. To update:

1. Open **[script.google.com](https://script.google.com)** and click your **Habits backup** project.
2. Click in the editor, press **Ctrl+A** to select everything, and paste the whole new script from [the bottom of this page](#the-script) (or [`Code.gs`](Code.gs)). Press **Ctrl+S**.
3. Click **Deploy > Manage deployments**, click the pencil (edit) on your deployment, set **Version: New version**, and click **Deploy**.

Use **Manage deployments**, not **New deployment**: that keeps the same link, so there's nothing to change in the app. Your passphrase stays the same. The next time the app backs up (or when you tap **Back up now**) it uploads the voice notes that aren't in Drive yet.

On a new phone, restoring a backup also brings back its voice notes from Drive.

**Prescription photos** from the health log and **receipt photos** from Money are backed up the same way, into the same **Voice notes** folder. If your script already handles voice notes, it handles photos too, with nothing to update.

## Forgot the passphrase

Also for changing to a new one. Do this while your phone still has your data: old backups can only be opened with the old passphrase.

1. In the app, open **Settings > Google Drive backup** and tap **Turn off** twice. Your data stays on the phone.
2. Open **[script.google.com](https://script.google.com)** and click your **Habits backup** project. Copy the link from **Deploy > Manage deployments**, you'll need it in step 4.
3. Pick `resetPassphrase` in the toolbar and press **Run**.
4. Back in the app, paste the link, tap **Set up** and choose the new passphrase. If it says backups were found, tap **Keep this phone's data**.
5. Tap **Check my passphrase** to make sure the new one opens the new backup.

## Good to know

- **Keep more or fewer copies:** change `KEEP = 30` at the top of the script, save, then Deploy > Manage deployments > edit (pencil) > Version: New version > Deploy. The link stays the same.
- **Free limits:** Apps Script and Drive's free 15 GB are far more than this needs.
- Your app PIN and journal PIN aren't in the backup. Set them again on a new phone.
- **Voice notes and space:** about 15 MB for an hour of talking. Ten minutes a day comes to about 1 GB a year, well within Drive's free 15 GB. Deleting a voice note in the app leaves its Drive copy, because older daily backups still point to it.
- **"Back up" to a file** (Settings > Your data) holds your writing but not the sound of voice notes, prescription photos or receipt photos. Drive backup covers those.

## The script

```javascript
/**
 * Habits: Google Drive backup.
 *
 * A tiny web app that keeps the Habits app's backups in a folder in your Google Drive.
 * The app locks (encrypts) every backup on the phone with your passphrase before sending it,
 * so this script and Google only ever see scrambled data. This script never sees the passphrase.
 *
 * Deploy: Deploy > New deployment > Web app, Execute as "Me", Who has access "Anyone".
 * Paste the Web app link (ends in /exec) into Habits > Settings > Google Drive backup.
 *
 * It is separate from the money sheet's script: it has its own link and touches only its own folder.
 *
 * Journal voice notes are backed up here too, each one once, locked on the phone the same way.
 * They go into a "Voice notes" folder inside the backups folder, in pieces of about 1.5 MB
 * (Apps Script handles big requests badly). Updating from an older version of this script keeps
 * the same link and passphrase: see "Update the script" in SETUP.md.
 */
var VERSION = 2;

var FOLDER_NAME = 'Habits backups';   // the folder in your Drive
var KEEP = 30;                        // how many backups to keep; older ones go to Drive's bin

function doPost(e) {
  var req;
  try { req = JSON.parse(e.postData.contents); } catch (err) { return out_({ ok: false, error: 'Bad request' }); }
  var lock = LockService.getScriptLock();
  lock.waitLock(20000);
  try {
    var auth = checkAuth_(req);
    if (auth) return out_(auth);
    var folder = folder_();
    switch (req.action) {
      case 'hello':
        var files = list_(folder);
        return out_({ ok: true, app: 'habits-backup', version: VERSION, fresh: !!req.fresh, count: files.length, latest: files[0] || null, keep: KEEP });
      case 'save':
        if (typeof req.file !== 'string' || req.file.indexOf('"habits-backup"') < 0) return out_({ ok: false, error: 'That is not a Habits backup' });
        var name = 'habits-backup-' + Utilities.formatDate(new Date(), Session.getScriptTimeZone(), 'yyyy-MM-dd-HHmmss') + '.habits';
        var f = folder.createFile(name, req.file, MimeType.PLAIN_TEXT);
        f.setDescription('Encrypted Habits backup' + (req.device ? ' from ' + String(req.device).slice(0, 40) : ''));
        var all = list_(folder);
        for (var i = KEEP; i < all.length; i++) DriveApp.getFileById(all[i].id).setTrashed(true);
        return out_({ ok: true, name: name, id: f.getId(), count: Math.min(all.length, KEEP) });
      case 'list':
        return out_({ ok: true, backups: list_(folder) });
      case 'get':
        var g = DriveApp.getFileById(String(req.id));
        if (!inFolder_(g, folder)) return out_({ ok: false, error: 'Backup not found' });
        return out_({ ok: true, name: g.getName(), file: g.getBlob().getDataAsString() });
      // ---- voice notes: <id>.<part>of<parts>.hrec, each piece already encrypted by the app ----
      case 'recPut':
        var id = recId_(req.id), part = Number(req.part), parts = Number(req.parts);
        if (!id || !(parts >= 1 && parts <= 2000) || !(part >= 0 && part < parts)) return out_({ ok: false, error: 'Bad voice note piece' });
        if (typeof req.data !== 'string' || req.data.length > 12 * 1024 * 1024) return out_({ ok: false, error: 'Bad voice note piece' });
        var rf = recFolder_(folder), pname = id + '.' + part + 'of' + parts + '.hrec';
        var old = rf.getFilesByName(pname);
        while (old.hasNext()) old.next().setTrashed(true);
        rf.createFile(pname, req.data, MimeType.PLAIN_TEXT);
        return out_({ ok: true, version: VERSION });
      case 'recList':
        return out_({ ok: true, version: VERSION, recordings: recList_(recFolder_(folder)) });
      case 'recGet':
        var gid = recId_(req.id), gpart = Number(req.part), gparts = Number(req.parts);
        if (!gid) return out_({ ok: false, error: 'Bad voice note' });
        var gf = recFolder_(folder).getFilesByName(gid + '.' + gpart + 'of' + gparts + '.hrec');
        if (!gf.hasNext()) return out_({ ok: false, error: 'Voice note not in Drive' });
        return out_({ ok: true, data: gf.next().getBlob().getDataAsString() });
      default:
        return out_({ ok: false, error: 'Unknown action' });
    }
  } catch (err) {
    return out_({ ok: false, error: String(err && err.message || err) });
  } finally {
    lock.releaseLock();
  }
}

// Opening the link in a browser shows this, so you can check the deployment works.
function doGet() {
  return out_({ ok: true, app: 'habits-backup', message: 'Habits backup is ready. Paste this link into the app.' });
}

/* The app sends a code made from your passphrase (not the passphrase itself, and not the key that
   locks the backups). The first phone to connect sets it; after that only the same passphrase works,
   so nobody else who finds the link can read the list, download or add backups. */
function checkAuth_(req) {
  if (!req.auth || String(req.auth).length < 32) return { ok: false, error: 'Missing passphrase code' };
  var props = PropertiesService.getScriptProperties();
  var have = props.getProperty('AUTH_HASH');
  var hash = sha256_(String(req.auth));
  if (!have) {
    if (req.action !== 'hello') return { ok: false, error: 'Set up from the app first' };
    props.setProperty('AUTH_HASH', hash);
    req.fresh = true;
    return null;
  }
  return have === hash ? null : { ok: false, error: 'wrong-passphrase' };
}

/* Forgot the passphrase, or want to start again with a new one? Run this once from the editor
   (pick resetPassphrase in the toolbar and press Run). Old backups stay in the folder but can only be
   opened with the old passphrase. */
function resetPassphrase() {
  PropertiesService.getScriptProperties().deleteProperty('AUTH_HASH');
  Logger.log('Passphrase cleared. Set up backup again from the app.');
}

function folder_() {
  var props = PropertiesService.getScriptProperties();
  var id = props.getProperty('FOLDER_ID');
  if (id) {
    try { var f = DriveApp.getFolderById(id); if (!f.isTrashed()) return f; } catch (e) { }
  }
  var it = DriveApp.getFoldersByName(FOLDER_NAME);
  var folder = it.hasNext() ? it.next() : DriveApp.createFolder(FOLDER_NAME);
  props.setProperty('FOLDER_ID', folder.getId());
  return folder;
}

function recId_(id) {
  id = String(id || '');
  return /^[A-Za-z0-9_-]{4,48}$/.test(id) ? id : '';
}

function recFolder_(folder) {
  var props = PropertiesService.getScriptProperties();
  var id = props.getProperty('REC_FOLDER_ID');
  if (id) {
    try { var f = DriveApp.getFolderById(id); if (!f.isTrashed()) return f; } catch (e) { }
  }
  var it = folder.getFoldersByName('Voice notes');
  var rf = it.hasNext() ? it.next() : folder.createFolder('Voice notes');
  props.setProperty('REC_FOLDER_ID', rf.getId());
  return rf;
}

/* Voice notes whose pieces are all there: [{id, parts, size}] */
function recList_(rf) {
  var seen = {}, it = rf.getFiles();
  while (it.hasNext()) {
    var f = it.next(), m = /^([A-Za-z0-9_-]+)\.(\d+)of(\d+)\.hrec$/.exec(f.getName());
    if (!m || f.isTrashed()) continue;
    var r = seen[m[1]] || (seen[m[1]] = { id: m[1], parts: Number(m[3]), got: {}, size: 0 });
    if (Number(m[3]) !== r.parts) continue;
    r.got[m[2]] = 1; r.size += f.getSize();
  }
  var out = [];
  for (var k in seen) {
    var r2 = seen[k];
    if (Object.keys(r2.got).length === r2.parts) out.push({ id: r2.id, parts: r2.parts, size: r2.size });
  }
  return out;
}

function list_(folder) {
  var out = [], it = folder.getFiles();
  while (it.hasNext()) {
    var f = it.next();
    if (f.isTrashed() || !/\.habits$/.test(f.getName())) continue;
    out.push({ id: f.getId(), name: f.getName(), created: f.getDateCreated().getTime(), size: f.getSize() });
  }
  out.sort(function (a, b) { return b.created - a.created; });
  return out;
}

function inFolder_(file, folder) {
  var ps = file.getParents();
  while (ps.hasNext()) if (ps.next().getId() === folder.getId()) return true;
  return false;
}

function sha256_(s) {
  var b = Utilities.computeDigest(Utilities.DigestAlgorithm.SHA_256, s, Utilities.Charset.UTF_8);
  return b.map(function (x) { return ('0' + (x & 255).toString(16)).slice(-2); }).join('');
}

function out_(o) {
  return ContentService.createTextOutput(JSON.stringify(o)).setMimeType(ContentService.MimeType.JSON);
}
```
