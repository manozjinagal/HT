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
