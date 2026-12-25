package com.manoz.habits;

import android.app.Activity;
import android.content.Intent;
import android.graphics.Color;
import android.hardware.biometrics.BiometricManager;
import android.hardware.biometrics.BiometricPrompt;
import android.os.CancellationSignal;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.view.View;
import android.view.Window;
import android.view.WindowInsets;
import android.view.WindowInsetsController;
import android.webkit.JavascriptInterface;
import android.webkit.WebChromeClient;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.FrameLayout;
import android.widget.Toast;

import com.manoz.habits.lan.LanService;
import com.manoz.habits.lan.LanStore;
import com.manoz.habits.photo.Photos;
import com.manoz.habits.photo.ShotProvider;
import com.manoz.habits.rec.RecService;
import com.manoz.habits.rec.Recorder;
import com.manoz.habits.screen.ScreenTime;
import com.manoz.habits.widget.WidgetStore;
import com.manoz.habits.widget.Widgets;

import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Hosts the habit tracker UI (assets/index.html) in a full-screen WebView.
 * All data lives in the WebView's localStorage on the phone. The "Android"
 * bridge adds what a web page can't do alone: saving/opening files through
 * the system file picker and matching the system bars to the app theme.
 */
public class MainActivity extends Activity {

    private static final int REQ_SAVE = 41;
    private static final int REQ_OPEN = 42;
    private static final int REQ_AUDIO = 43;
    private static final int REQ_PHOTOS = 44;
    private static final int REQ_RECEIPT_PICK = 48;
    private static final int REQ_RECEIPT_CAMERA = 49;
    private static final int REQ_CAMERA = 45;
    private static final int REQ_MIC = 61;

    private WebView web;
    private final ExecutorService net = Executors.newFixedThreadPool(2);
    private FrameLayout root;
    private String pendingSave;
    private String pendingOpen;
    private String pendingPhotos;
    private boolean pageReady;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        Window w = getWindow();
        w.setStatusBarColor(Color.TRANSPARENT);
        w.setNavigationBarColor(Color.TRANSPARENT);
        if (Build.VERSION.SDK_INT >= 29) {
            w.setNavigationBarContrastEnforced(false);
        }
        if (Build.VERSION.SDK_INT >= 30) {
            w.setDecorFitsSystemWindows(false);
        } else {
            w.getDecorView().setSystemUiVisibility(
                    View.SYSTEM_UI_FLAG_LAYOUT_STABLE
                            | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN
                            | View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION);
        }

        root = new FrameLayout(this);
        web = new WebView(this);
        web.setBackgroundColor(Color.TRANSPARENT);
        root.addView(web, new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));
        setContentView(root);

        // Keep the page clear of the status bar, navigation bar and keyboard.
        root.setOnApplyWindowInsetsListener((v, insets) -> {
            int top, bottom, left, right;
            if (Build.VERSION.SDK_INT >= 30) {
                android.graphics.Insets b = insets.getInsets(
                        WindowInsets.Type.systemBars() | WindowInsets.Type.displayCutout());
                android.graphics.Insets ime = insets.getInsets(WindowInsets.Type.ime());
                top = b.top;
                left = b.left;
                right = b.right;
                bottom = Math.max(b.bottom, ime.bottom);
            } else {
                top = insets.getSystemWindowInsetTop();
                left = insets.getSystemWindowInsetLeft();
                right = insets.getSystemWindowInsetRight();
                bottom = insets.getSystemWindowInsetBottom();
            }
            v.setPadding(left, top, right, bottom);
            return insets;
        });

        WebSettings s = web.getSettings();
        s.setJavaScriptEnabled(true);
        s.setDomStorageEnabled(true);
        s.setDatabaseEnabled(true);
        s.setAllowFileAccess(true);
        s.setTextZoom(100);
        web.setOverScrollMode(View.OVER_SCROLL_NEVER);
        web.setWebViewClient(new WebViewClient() {
            @Override
            public void onPageFinished(WebView view, String url) {
                pageReady = true;
                deliverOpen();
                deliverPhotos(null);
            }
        });
        pendingOpen = getIntent() != null ? getIntent().getStringExtra("open") : null;
        web.setWebChromeClient(new WebChromeClient());
        web.addJavascriptInterface(new Bridge(), "Android");
        web.loadUrl("file:///android_asset/index.html");
        if (ScreenTime.hasAccess(this)) ScreenTime.schedule(this);

        // Wi-Fi mode: tell the page when the laptop saved something or the server started/stopped.
        LanStore.setOnChange(() -> runOnUiThread(() -> { if (web != null) web.evaluateJavascript("window.onLanChanged && window.onLanChanged()", null); }));
        LanService.setOnStatus(() -> runOnUiThread(() -> { if (web != null) web.evaluateJavascript("window.onLanStatus && window.onLanStatus()", null); }));
    }

    @Override
    protected void onDestroy() {
        LanStore.setOnChange(null);
        LanService.setOnStatus(null);
        super.onDestroy();
    }

    @Override
    @SuppressWarnings("deprecation")
    public void onBackPressed() {
        // Let the page close an open sheet or go back a tab first.
        web.evaluateJavascript("window.handleBack ? window.handleBack() : false", value -> {
            if (!"true".equals(value)) {
                MainActivity.super.onBackPressed();
            }
        });
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        setIntent(intent);
        String open = intent.getStringExtra("open");
        if (open != null) { pendingOpen = open; deliverOpen(); }
    }

    /** Tells the page which screen a widget asked for (today, journal, write, month...). */
    private void deliverOpen() {
        if (!pageReady || pendingOpen == null) return;
        String js = "window.openFromWidget && window.openFromWidget(" + JSONObject.quote(pendingOpen) + ")";
        pendingOpen = null;
        web.evaluateJavascript(js, null);
    }

    @Override
    protected void onPause() {
        super.onPause();
        if (web != null) web.evaluateJavascript("window.onAppPause && window.onAppPause()", null);
    }

    @Override
    protected void onResume() {
        super.onResume();
        // Picks up a new day if the app was left open overnight.
        if (web != null) web.evaluateJavascript("window.onAppResume && window.onAppResume()", null);
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode == REQ_PHOTOS || requestCode == REQ_CAMERA) { importPhotos(requestCode == REQ_CAMERA, false, resultCode == RESULT_OK, data); return; }
        // Receipts have their own codes, so they still get the smaller size if Android closed the app meanwhile.
        if (requestCode == REQ_RECEIPT_PICK || requestCode == REQ_RECEIPT_CAMERA) { importPhotos(requestCode == REQ_RECEIPT_CAMERA, true, resultCode == RESULT_OK, data); return; }
        if (requestCode == REQ_AUDIO) { importAudio(resultCode == RESULT_OK ? data : null); return; }
        if (resultCode != RESULT_OK || data == null || data.getData() == null) {
            pendingSave = null;
            return;
        }
        Uri uri = data.getData();
        if (requestCode == REQ_SAVE && pendingSave != null) {
            try (OutputStream out = getContentResolver().openOutputStream(uri, "wt")) {
                out.write(pendingSave.getBytes(StandardCharsets.UTF_8));
                Toast.makeText(this, "Saved", Toast.LENGTH_SHORT).show();
            } catch (Exception e) {
                Toast.makeText(this, "Could not save: " + e.getMessage(), Toast.LENGTH_LONG).show();
            }
            pendingSave = null;
        } else if (requestCode == REQ_OPEN) {
            try (InputStream in = getContentResolver().openInputStream(uri);
                 BufferedReader r = new BufferedReader(new InputStreamReader(in, StandardCharsets.UTF_8))) {
                StringBuilder sb = new StringBuilder();
                String line;
                while ((line = r.readLine()) != null) sb.append(line).append('\n');
                String js = "window.onFileOpened && window.onFileOpened(" + JSONObject.quote(sb.toString()) + ")";
                web.evaluateJavascript(js, null);
            } catch (Exception e) {
                Toast.makeText(this, "Could not open file: " + e.getMessage(), Toast.LENGTH_LONG).show();
            }
        }
    }

    /**
     * Copies audio files the person picked (e.g. from the phone's recorder app) into the journal's
     * recordings folder, then tells the page their ids, names, sizes and file times so it can show a
     * preview and date them. Nothing is attached to the journal until the page says so; it deletes the
     * copies of files that aren't kept. Copying runs off the main thread, since recordings can be large.
     */
    private void importAudio(Intent data) {
        final java.util.List<Uri> uris = new java.util.ArrayList<>();
        if (data != null) {
            android.content.ClipData clip = data.getClipData();
            if (clip != null) for (int i = 0; i < clip.getItemCount(); i++) uris.add(clip.getItemAt(i).getUri());
            else if (data.getData() != null) uris.add(data.getData());
        }
        if (uris.isEmpty()) { web.evaluateJavascript("window.onAudioPicked && window.onAudioPicked([])", null); return; }
        web.evaluateJavascript("window.onAudioCopying && window.onAudioCopying(" + uris.size() + ")", null);
        net.execute(() -> {
            org.json.JSONArray out = new org.json.JSONArray();
            String base = Long.toString(System.currentTimeMillis(), 36);
            for (int i = 0; i < uris.size(); i++) {
                Uri u = uris.get(i);
                String name = "Recording " + (i + 1);
                long size = -1, modified = 0;
                try (android.database.Cursor c = getContentResolver().query(u, null, null, null, null)) {
                    if (c != null && c.moveToFirst()) {
                        int n = c.getColumnIndex(android.provider.OpenableColumns.DISPLAY_NAME);
                        int z = c.getColumnIndex(android.provider.OpenableColumns.SIZE);
                        int m = c.getColumnIndex(android.provider.DocumentsContract.Document.COLUMN_LAST_MODIFIED);
                        if (n >= 0 && !c.isNull(n)) name = c.getString(n);
                        if (z >= 0 && !c.isNull(z)) size = c.getLong(z);
                        if (m >= 0 && !c.isNull(m)) modified = c.getLong(m);
                    }
                } catch (Exception ignored) { }
                String id = "imp" + base + Integer.toString(i, 36);
                JSONObject o = new JSONObject();
                try {
                    o.put("id", id).put("name", name).put("size", size).put("modified", modified);
                    java.io.File part = new java.io.File(Recorder.dir(this), id + ".m4a.part");
                    long bytes = 0;
                    try (InputStream in = getContentResolver().openInputStream(u);
                         OutputStream o2 = new java.io.FileOutputStream(part)) {
                        byte[] buf = new byte[64 * 1024];
                        int r;
                        while ((r = in.read(buf)) > 0) { o2.write(buf, 0, r); bytes += r; }
                    }
                    boolean ok = bytes > 0 && Recorder.finishPart(this, id, true);
                    if (!ok) Recorder.finishPart(this, id, false);
                    o.put("ok", ok).put("bytes", bytes);
                } catch (Exception e) {
                    Recorder.finishPart(this, id, false);
                    try { o.put("ok", false).put("err", String.valueOf(e.getMessage())); } catch (Exception ignored) { }
                }
                out.put(o);
            }
            final String js = "window.onAudioPicked && window.onAudioPicked(" + out + ")";
            runOnUiThread(() -> web.evaluateJavascript(js, null));
        });
    }

    /** Shrinks and saves the picked or just-taken prescription or receipt photos off the main thread, then tells the page. */
    private void importPhotos(boolean camera, boolean receipt, boolean ok, Intent data) {
        final java.util.List<Uri> uris = new java.util.ArrayList<>();
        if (ok && camera) uris.add(Uri.fromFile(Photos.shot(this)));
        else if (ok && data != null) {
            android.content.ClipData clip = data.getClipData();
            if (clip != null) for (int i = 0; i < clip.getItemCount(); i++) uris.add(clip.getItemAt(i).getUri());
            else if (data.getData() != null) uris.add(data.getData());
        }
        net.execute(() -> {
            org.json.JSONArray out = new org.json.JSONArray();
            String base = "ph_" + Long.toString(System.currentTimeMillis(), 36);
            for (int i = 0; i < uris.size(); i++) {
                JSONObject o = Photos.add(this, uris.get(i), base + Integer.toString(i, 36), receipt);
                out.put(o == null ? new JSONObject() : o); // an empty object is one that couldn't be read
            }
            //noinspection ResultOfMethodCallIgnored
            if (camera) Photos.shot(this).delete();
            runOnUiThread(() -> deliverPhotos(out.toString()));
        });
    }

    /** Android can close the app while the camera is open; the photos then wait until the page has loaded again. */
    private void deliverPhotos(String json) {
        if (json != null) pendingPhotos = json;
        if (!pageReady || pendingPhotos == null || web == null) return;
        String js = "window.onPhotosPicked && window.onPhotosPicked(" + pendingPhotos + ")";
        pendingPhotos = null;
        web.evaluateJavascript(js, null);
    }

    @Override
    public void onRequestPermissionsResult(int requestCode, String[] permissions, int[] grantResults) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);
        if (requestCode == REQ_MIC && web != null) {
            boolean ok = grantResults.length > 0 && grantResults[0] == android.content.pm.PackageManager.PERMISSION_GRANTED;
            boolean ask = shouldShowRequestPermissionRationale(android.Manifest.permission.RECORD_AUDIO);
            web.evaluateJavascript("window.onRecPermission && window.onRecPermission(" + ok + "," + ask + ")", null);
        }
    }

    private class Bridge {
        @JavascriptInterface
        public void saveFile(String name, String mime, String content) {
            runOnUiThread(() -> {
                pendingSave = content;
                Intent i = new Intent(Intent.ACTION_CREATE_DOCUMENT);
                i.addCategory(Intent.CATEGORY_OPENABLE);
                i.setType(mime);
                i.putExtra(Intent.EXTRA_TITLE, name);
                startActivityForResult(i, REQ_SAVE);
            });
        }

        @JavascriptInterface
        public void openFile() {
            runOnUiThread(() -> {
                Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT);
                i.addCategory(Intent.CATEGORY_OPENABLE);
                i.setType("*/*");
                startActivityForResult(i, REQ_OPEN);
            });
        }

        /** Lets the person pick one or more audio files to add to the journal (see importAudio). */
        @JavascriptInterface
        public void pickAudio() {
            runOnUiThread(() -> {
                Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT);
                i.addCategory(Intent.CATEGORY_OPENABLE);
                i.setType("audio/*");
                i.putExtra(Intent.EXTRA_MIME_TYPES, new String[] { "audio/*", "application/ogg" });
                i.putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true);
                startActivityForResult(i, REQ_AUDIO);
            });
        }

        @JavascriptInterface
        public void setTheme(boolean dark, String bgHex) {
            runOnUiThread(() -> {
                try {
                    root.setBackgroundColor(Color.parseColor(bgHex));
                } catch (Exception ignored) {
                }
                if (Build.VERSION.SDK_INT >= 30) {
                    WindowInsetsController c = getWindow().getInsetsController();
                    if (c != null) {
                        int mask = WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS
                                | WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS;
                        c.setSystemBarsAppearance(dark ? 0 : mask, mask);
                    }
                } else {
                    View d = getWindow().getDecorView();
                    int f = d.getSystemUiVisibility();
                    int light = View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR | View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR;
                    d.setSystemUiVisibility(dark ? (f & ~light) : (f | light));
                }
            });
        }

        /** True when the phone has a fingerprint or face unlock enrolled that apps may use. */
        @JavascriptInterface
        public boolean canUseBiometric() {
            if (Build.VERSION.SDK_INT >= 30) {
                BiometricManager bm = getSystemService(BiometricManager.class);
                return bm != null && bm.canAuthenticate(BiometricManager.Authenticators.BIOMETRIC_WEAK)
                        == BiometricManager.BIOMETRIC_SUCCESS;
            } else if (Build.VERSION.SDK_INT == 29) {
                BiometricManager bm = getSystemService(BiometricManager.class);
                //noinspection deprecation
                return bm != null && bm.canAuthenticate() == BiometricManager.BIOMETRIC_SUCCESS;
            }
            return false; // Android 9 and older: PIN only
        }

        /** Shows the system fingerprint/face prompt; answers through window.onBiometric(true|false). */
        @JavascriptInterface
        public void authenticate(String title) {
            if (Build.VERSION.SDK_INT < 29) { reply(false); return; }
            runOnUiThread(() -> {
                try {
                    BiometricPrompt.Builder b = new BiometricPrompt.Builder(MainActivity.this)
                            .setTitle(title)
                            .setNegativeButton("Use PIN", getMainExecutor(), (d, w) -> reply(false));
                    if (Build.VERSION.SDK_INT >= 30) {
                        b.setAllowedAuthenticators(BiometricManager.Authenticators.BIOMETRIC_WEAK);
                    }
                    b.build().authenticate(new CancellationSignal(), getMainExecutor(),
                            new BiometricPrompt.AuthenticationCallback() {
                                @Override
                                public void onAuthenticationSucceeded(BiometricPrompt.AuthenticationResult r) { reply(true); }

                                @Override
                                public void onAuthenticationError(int code, CharSequence msg) { reply(false); }
                            });
                } catch (Exception e) {
                    reply(false);
                }
            });
        }

        private void reply(boolean ok) {
            runOnUiThread(() -> web.evaluateJavascript("window.onBiometric && window.onBiometric(" + ok + ")", null));
        }

        /** The page sends a fresh data snapshot for the home screen widgets. */
        @JavascriptInterface
        public void updateWidgets(String json) {
            WidgetStore.saveSnapshot(MainActivity.this, json);
            Widgets.refreshAll(MainActivity.this);
        }

        /** Ticks made on a widget since the page last asked, as JSON [{h, k, v}]. */
        @JavascriptInterface
        public String takeWidgetMarks() {
            return WidgetStore.takeQueue(MainActivity.this);
        }

        @JavascriptInterface
        public void toast(String msg) {
            runOnUiThread(() -> Toast.makeText(MainActivity.this, msg, Toast.LENGTH_SHORT).show());
        }

        /** Money's Google Sheet sync (from Wealfy): POST to the Apps Script web app off the UI thread,
         *  answering through window.__httpDone(id, status, text). Only script.google.com is allowed. */
        @JavascriptInterface
        public void http(final int id, final String url, final String body) {
            net.execute(() -> {
                String status, text;
                try {
                    if (url == null || !url.startsWith("https://script.google.com/")) throw new Exception("Not a Google Apps Script link");
                    String[] r = postFollowingRedirects(url, body == null ? "" : body);
                    status = r[0];
                    text = r[1];
                } catch (Exception e) {
                    status = "0";
                    text = e.getClass().getSimpleName().contains("UnknownHost") ? "No internet connection" : String.valueOf(e.getMessage());
                }
                final String js = "window.__httpDone && window.__httpDone(" + id + "," + status + "," + JSONObject.quote(text) + ")";
                runOnUiThread(() -> web.evaluateJavascript(js, null));
            });
        }

        // ---- Wi-Fi mode (laptop on the same Wi-Fi) ----

        @JavascriptInterface
        public String lanGet() { return LanStore.get(MainActivity.this); }

        /** Saves the page's data for the laptop when rev is current; returns the new revision or -1. */
        @JavascriptInterface
        public int lanPut(String json, int rev) { return LanStore.put(MainActivity.this, json, rev, false); }

        @JavascriptInterface
        public void lanStart() {
            runOnUiThread(() -> {
                if (Build.VERSION.SDK_INT >= 33 && checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS)
                        != android.content.pm.PackageManager.PERMISSION_GRANTED) {
                    requestPermissions(new String[]{android.Manifest.permission.POST_NOTIFICATIONS}, 51);
                }
                try {
                    startForegroundService(new Intent(MainActivity.this, LanService.class).setAction(LanService.ACTION_START));
                } catch (Exception e) {
                    Toast.makeText(MainActivity.this, "Couldn't start Wi-Fi mode: " + e.getMessage(), Toast.LENGTH_LONG).show();
                }
            });
        }

        @JavascriptInterface
        public void lanStop() {
            runOnUiThread(() -> stopService(new Intent(MainActivity.this, LanService.class)));
        }

        @JavascriptInterface
        public String lanStatus() { return LanService.status(MainActivity.this); }

        @JavascriptInterface
        public void lanForget() { LanService.forgetLaptops(MainActivity.this); }

        /** Opens the list where the person can let Habits run without battery limits. */
        @JavascriptInterface
        public void openBatterySettings() {
            runOnUiThread(() -> {
                try { startActivity(new Intent(android.provider.Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)); }
                catch (Exception e) {
                    try { startActivity(new Intent(android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:" + getPackageName()))); }
                    catch (Exception ignored) { }
                }
            });
        }

        @JavascriptInterface
        public boolean batteryUnrestricted() {
            android.os.PowerManager pm = getSystemService(android.os.PowerManager.class);
            return pm != null && pm.isIgnoringBatteryOptimizations(getPackageName());
        }

        // ---- voice notes (see rec/Recorder) ----

        /** "ok", "perm" (the microphone prompt is showing; the page hears back via onRecPermission) or "err:..." */
        @JavascriptInterface
        public String recStart(String id) {
            if (checkSelfPermission(android.Manifest.permission.RECORD_AUDIO) != android.content.pm.PackageManager.PERMISSION_GRANTED) {
                runOnUiThread(() -> requestPermissions(new String[]{android.Manifest.permission.RECORD_AUDIO}, REQ_MIC));
                return "perm";
            }
            String r = Recorder.start(MainActivity.this, id);
            if ("ok".equals(r)) RecService.start(MainActivity.this);
            return r;
        }

        @JavascriptInterface
        public boolean recPause() { boolean ok = Recorder.pause(); RecService.refresh(MainActivity.this); return ok; }

        @JavascriptInterface
        public boolean recResume() { boolean ok = Recorder.resume(); RecService.refresh(MainActivity.this); return ok; }

        @JavascriptInterface
        public int recLevel() { return Recorder.level(); }

        @JavascriptInterface
        public String recState() { return Recorder.state(); }

        @JavascriptInterface
        public String recStop() { String r = Recorder.stop(); RecService.stop(MainActivity.this); return r; }

        @JavascriptInterface
        public void recCancel() { Recorder.cancel(); RecService.stop(MainActivity.this); }

        /** A file:// link the page's audio player can open, or "" when the file isn't on this phone. */
        @JavascriptInterface
        public String recUrl(String id) {
            java.io.File f = Recorder.file(MainActivity.this, id);
            return f != null && f.isFile() ? Uri.fromFile(f).toString() : "";
        }

        @JavascriptInterface
        public double recSize(String id) { return Recorder.size(MainActivity.this, id); }

        @JavascriptInterface
        public boolean recDelete(String id) { return Recorder.delete(MainActivity.this, id); }

        @JavascriptInterface
        public String recList() { return Recorder.list(MainActivity.this); }

        @JavascriptInterface
        public String recRead(String id, double offset, int len) { return Recorder.read(MainActivity.this, id, (long) offset, len); }

        @JavascriptInterface
        public boolean recWrite(String id, String b64, boolean first) { return Recorder.writePart(MainActivity.this, id, b64, first); }

        @JavascriptInterface
        public boolean recFinish(String id, boolean keep) { return Recorder.finishPart(MainActivity.this, id, keep); }

        // ---- prescription and receipt photos (see photo/Photos) ----

        /** Lets the person pick pictures; the page hears back through window.onPhotosPicked([{id, w, h, b}]). */
        @JavascriptInterface
        public void photoPick() { pickPhotos(REQ_PHOTOS); }

        /** The same for receipts, which are kept smaller. */
        @JavascriptInterface
        public void receiptPick() { pickPhotos(REQ_RECEIPT_PICK); }

        private void pickPhotos(int req) {
            runOnUiThread(() -> {
                Intent i = new Intent(Intent.ACTION_GET_CONTENT);
                i.addCategory(Intent.CATEGORY_OPENABLE);
                i.setType("image/*");
                i.putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true);
                try { startActivityForResult(i, req); } catch (Exception e) { noPhotoApp("No app found to pick a photo"); }
            });
        }

        /** Opens the phone's camera app, which writes the picture into this app's private cache. */
        @JavascriptInterface
        public void photoTake() { takePhoto(REQ_CAMERA); }

        @JavascriptInterface
        public void receiptTake() { takePhoto(REQ_RECEIPT_CAMERA); }

        private void takePhoto(int req) {
            runOnUiThread(() -> {
                Uri u = ShotProvider.uri(MainActivity.this);
                Intent i = new Intent(android.provider.MediaStore.ACTION_IMAGE_CAPTURE);
                i.putExtra(android.provider.MediaStore.EXTRA_OUTPUT, u);
                i.setClipData(android.content.ClipData.newRawUri("", u));
                i.addFlags(Intent.FLAG_GRANT_WRITE_URI_PERMISSION | Intent.FLAG_GRANT_READ_URI_PERMISSION);
                try { startActivityForResult(i, req); } catch (Exception e) { noPhotoApp("No camera app found"); }
            });
        }

        private void noPhotoApp(String msg) {
            Toast.makeText(MainActivity.this, msg, Toast.LENGTH_LONG).show();
            deliverPhotos("[]");
        }

        /** A file:// link the page can show, or "" when the photo isn't on this phone. */
        @JavascriptInterface
        public String photoUrl(String id) {
            java.io.File f = Photos.file(MainActivity.this, id);
            return f != null && f.isFile() ? Uri.fromFile(f).toString() : "";
        }

        @JavascriptInterface
        public double photoSize(String id) { return Photos.size(MainActivity.this, id); }

        @JavascriptInterface
        public boolean photoDelete(String id) { return Photos.delete(MainActivity.this, id); }

        @JavascriptInterface
        public String photoRead(String id, double offset, int len) { return Photos.read(MainActivity.this, id, (long) offset, len); }

        @JavascriptInterface
        public boolean photoWrite(String id, String b64, boolean first) { return Photos.writePart(MainActivity.this, id, b64, first); }

        @JavascriptInterface
        public boolean photoFinish(String id, boolean keep) { return Photos.finishPart(MainActivity.this, id, keep); }

        // ---- Screen time (Usage access) ----

        @JavascriptInterface
        public boolean screenAccess() { return ScreenTime.hasAccess(MainActivity.this); }

        @JavascriptInterface
        public void screenOpenAccess() {
            runOnUiThread(() -> {
                Intent i = new Intent(android.provider.Settings.ACTION_USAGE_ACCESS_SETTINGS);
                try { startActivity(new Intent(i).setData(Uri.parse("package:" + getPackageName()))); }
                catch (Exception e) { try { startActivity(i); } catch (Exception ignored) { } }
            });
        }

        /** Works out the last few days in the background, then calls window.onScreenDays(days). */
        @JavascriptInterface
        public void screenRefresh(final int days, final String from) {
            net.execute(() -> {
                String json;
                try {
                    if (ScreenTime.hasAccess(MainActivity.this)) ScreenTime.schedule(MainActivity.this);
                    ScreenTime.refresh(MainActivity.this, Math.max(1, Math.min(days, 14)));
                    json = ScreenTime.stored(MainActivity.this, from == null || from.isEmpty() ? null : from).toString();
                } catch (Exception e) { json = "[]"; }
                final String js = "window.onScreenDays && window.onScreenDays(" + json + ")";
                runOnUiThread(() -> { if (web != null) web.evaluateJavascript(js, null); });
            });
        }

        /** Names and icons for packages, answered through window.onScreenApps(info). */
        @JavascriptInterface
        public void screenApps(final String pkgsJson) {
            net.execute(() -> {
                String json;
                try { json = ScreenTime.appInfo(MainActivity.this, new org.json.JSONArray(pkgsJson)).toString(); }
                catch (Exception e) { json = "{}"; }
                final String js = "window.onScreenApps && window.onScreenApps(" + json + ")";
                runOnUiThread(() -> { if (web != null) web.evaluateJavascript(js, null); });
            });
        }

        @JavascriptInterface
        public void openAppSettings() {
            runOnUiThread(() -> {
                try { startActivity(new Intent(android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:" + getPackageName()))); }
                catch (Exception ignored) { }
            });
        }

        @JavascriptInterface
        public void openUrl(final String url) {
            runOnUiThread(() -> {
                try { startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(url))); } catch (Exception ignored) { }
            });
        }
    }

    /** Apps Script answers a POST with a 302 to googleusercontent.com, which must be fetched with GET. */
    private static String[] postFollowingRedirects(String url, String body) throws Exception {
        String method = "POST";
        for (int hop = 0; hop < 6; hop++) {
            HttpURLConnection c = (HttpURLConnection) new URL(url).openConnection();
            c.setInstanceFollowRedirects(false);
            c.setConnectTimeout(20000);
            c.setReadTimeout(60000);
            c.setRequestMethod(method);
            if ("POST".equals(method)) {
                byte[] bytes = body.getBytes(StandardCharsets.UTF_8);
                c.setDoOutput(true);
                c.setRequestProperty("Content-Type", "text/plain;charset=utf-8");
                c.setFixedLengthStreamingMode(bytes.length);
                try (OutputStream os = c.getOutputStream()) { os.write(bytes); }
            }
            int code = c.getResponseCode();
            if (code >= 300 && code < 400) {
                String loc = c.getHeaderField("Location");
                c.disconnect();
                if (loc == null) throw new Exception("Redirect without location");
                url = new URL(new URL(url), loc).toString();
                method = "GET";
                continue;
            }
            InputStream in = code >= 400 ? c.getErrorStream() : c.getInputStream();
            ByteArrayOutputStream buf = new ByteArrayOutputStream();
            if (in != null) {
                byte[] b = new byte[8192];
                int n;
                while ((n = in.read(b)) > 0) buf.write(b, 0, n);
                in.close();
            }
            c.disconnect();
            return new String[]{String.valueOf(code), buf.toString("UTF-8")};
        }
        throw new Exception("Too many redirects");
    }
}
