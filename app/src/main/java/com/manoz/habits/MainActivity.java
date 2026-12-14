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
import android.view.WindowManager;
import android.webkit.WebResourceRequest;
import android.window.OnBackInvokedCallback;
import android.window.OnBackInvokedDispatcher;
import android.view.WindowInsets;
import android.view.WindowInsetsController;
import android.webkit.JavascriptInterface;
import android.webkit.WebChromeClient;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.FrameLayout;
import android.widget.Toast;

import com.manoz.habits.rec.RecService;
import com.manoz.habits.rec.Recorder;
import com.manoz.habits.widget.WidgetStore;
import com.manoz.habits.widget.Widgets;

import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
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
    private static final int REQ_MIC = 61;

    private WebView web;
    private final ExecutorService net = Executors.newFixedThreadPool(2);
    private FrameLayout root;
    /** Biggest file the app will open (a backup with decades of journal entries is far smaller). */
    private static final int MAX_OPEN_BYTES = 150 * 1024 * 1024;

    private String pendingSave;
    private String pendingOpen;
    private volatile String openedFile;
    private boolean openedFileWaiting;
    private boolean pageReady;
    private DataStore store;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        store = DataStore.get(this);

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
        // The page is a bundled asset and never navigates anywhere else. File access stays on only
        // so the audio player can open voice notes (file:// links from recUrl); the page itself can't
        // read files by script (file-URL access is off) and has no content:// access.
        s.setAllowFileAccess(true);
        s.setAllowFileAccessFromFileURLs(false);
        s.setAllowUniversalAccessFromFileURLs(false);
        s.setAllowContentAccess(false);
        s.setTextZoom(100);
        web.setOverScrollMode(View.OVER_SCROLL_NEVER);
        web.setWebViewClient(new WebViewClient() {
            @Override
            public boolean shouldOverrideUrlLoading(WebView view, WebResourceRequest req) {
                return !req.getUrl().toString().startsWith("file:///android_asset/");
            }

            @Override
            public void onPageFinished(WebView view, String url) {
                pageReady = true;
                deliverOpen();
                deliverFile();
            }
        });
        pendingOpen = getIntent() != null ? getIntent().getStringExtra("open") : null;
        web.setWebChromeClient(new WebChromeClient());
        web.addJavascriptInterface(new Bridge(), "Android");
        web.loadUrl("file:///android_asset/index.html");

    }

        // Android 16 stops calling onBackPressed for apps that target it, so back is handled
        // through the newer callback there (and on 13+), and through onBackPressed before that.
        if (Build.VERSION.SDK_INT >= 33) {
            getOnBackInvokedDispatcher().registerOnBackInvokedCallback(
                    OnBackInvokedDispatcher.PRIORITY_DEFAULT, (OnBackInvokedCallback) this::handleBack);
        }
    }

    /** Lets the page close an open sheet or go back a tab first; otherwise leaves the app. */
    private void handleBack() {
        web.evaluateJavascript("window.handleBack ? window.handleBack() : false", value -> {
            if (!"true".equals(value)) moveTaskToBack(true);
        });
    }

    @Override
    @SuppressWarnings("deprecation")
    public void onBackPressed() {
        if (Build.VERSION.SDK_INT >= 33) { handleBack(); return; }
        web.evaluateJavascript("window.handleBack ? window.handleBack() : false", value -> {
            if (!"true".equals(value)) MainActivity.super.onBackPressed();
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

    /** Hands a picked file to the page, which pulls it with takeOpenedFile(). */
    private void deliverFile() {
        if (!pageReady || !openedFileWaiting) return;
        openedFileWaiting = false;
        web.evaluateJavascript("window.onFileReady && window.onFileReady()", null);
    }

    @Override
    protected void onPause() {
        super.onPause();
        if (web != null) web.evaluateJavascript("window.onAppPause && window.onAppPause()", null);
    }

    @Override
    protected void onStop() {
        super.onStop();
        // Anything the page saved is on disk before the app can be closed.
        store.flush();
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
        if (requestCode == REQ_AUDIO) { importAudio(resultCode == RESULT_OK ? data : null); return; }
        if (resultCode != RESULT_OK || data == null || data.getData() == null) {
            if (requestCode == REQ_SAVE) { pendingSave = null; exportFile().delete(); }
            return;
        }
        Uri uri = data.getData();
        if (requestCode == REQ_SAVE) {
            // If Android closed the app while the picker was open, the file waiting to be
            // written comes back from private storage instead of memory.
            String content = pendingSave;
            File f = exportFile();
            try {
                if (content == null && f.exists()) content = new String(Files.readAllBytes(f.toPath()), StandardCharsets.UTF_8);
                if (content == null) throw new IllegalStateException("nothing to write, please try again");
                try (OutputStream out = getContentResolver().openOutputStream(uri, "wt")) {
                    out.write(content.getBytes(StandardCharsets.UTF_8));
                }
                Toast.makeText(this, "Saved", Toast.LENGTH_SHORT).show();
            } catch (Exception e) {
                Toast.makeText(this, "Could not save: " + e.getMessage(), Toast.LENGTH_LONG).show();
            }
            pendingSave = null;
            f.delete();
        } else if (requestCode == REQ_OPEN) {
            try (InputStream in = getContentResolver().openInputStream(uri)) {
                ByteArrayOutputStream buf = new ByteArrayOutputStream();
                byte[] chunk = new byte[64 * 1024];
                int n;
                while ((n = in.read(chunk)) > 0) {
                    buf.write(chunk, 0, n);
                    if (buf.size() > MAX_OPEN_BYTES) throw new IllegalStateException("the file is too big");
                }
                String text = buf.toString(StandardCharsets.UTF_8.name());
                if (text.startsWith("\uFEFF")) text = text.substring(1);
                openedFile = text;
                openedFileWaiting = true;
                deliverFile();
            } catch (Exception | OutOfMemoryError e) {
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

    @Override
    public void onRequestPermissionsResult(int requestCode, String[] permissions, int[] grantResults) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);
        if (requestCode == REQ_MIC && web != null) {
            boolean ok = grantResults.length > 0 && grantResults[0] == android.content.pm.PackageManager.PERMISSION_GRANTED;
            boolean ask = shouldShowRequestPermissionRationale(android.Manifest.permission.RECORD_AUDIO);
            web.evaluateJavascript("window.onRecPermission && window.onRecPermission(" + ok + "," + ask + ")", null);
        }
    }

    /** Where an export waits, in private storage, while the file picker is open. */
    private File exportFile() {
        return new File(getCacheDir(), "pending-export");
    }

    private class Bridge {
        @JavascriptInterface
        public void saveFile(String name, String mime, String content) {
            try (FileOutputStream out = new FileOutputStream(exportFile())) {
                out.write(content.getBytes(StandardCharsets.UTF_8));
            } catch (Exception ignored) {
            }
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

        /** All of the app's data as JSON; null before anything was saved, "!error" if it can't be read. */
        @JavascriptInterface
        public String loadData() {
            return store.read();
        }

        /** Saves all of the app's data. Written in the background; the newest call wins. */
        @JavascriptInterface
        public void saveData(String json) {
            store.write(json);
        }

        /** Waits until saved data is on disk. False if the last write failed. */
        @JavascriptInterface
        public boolean flushData() {
            return store.flush();
        }

        /** Moves data that couldn't be read aside, so starting fresh never overwrites it. */
        @JavascriptInterface
        public void setAsideData() {
            store.setAside();
        }

        /** The file picked in openFile(), once; null if there is none. */
        @JavascriptInterface
        public String takeOpenedFile() {
            String t = openedFile;
            openedFile = null;
            return t;
        }

        /** With a lock on, keeps the app's screen out of the recent-apps preview. */
        @JavascriptInterface
        public void setSecureScreen(boolean on) {
            runOnUiThread(() -> {
                if (Build.VERSION.SDK_INT >= 33) {
                    setRecentsScreenshotEnabled(!on);
                } else if (on) {
                    getWindow().addFlags(WindowManager.LayoutParams.FLAG_SECURE);
                } else {
                    getWindow().clearFlags(WindowManager.LayoutParams.FLAG_SECURE);
                }
            });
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

        @JavascriptInterface
        public void openAppSettings() {
            runOnUiThread(() -> {
                try { startActivity(new Intent(android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:" + getPackageName()))); }
                catch (Exception ignored) { }
            });
        }
    }
}
