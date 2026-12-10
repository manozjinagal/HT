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

import com.manoz.habits.widget.WidgetStore;
import com.manoz.habits.widget.Widgets;

import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;

/**
 * Hosts the habit tracker UI (assets/index.html) in a full-screen WebView.
 * All data lives in the WebView's localStorage on the phone. The "Android"
 * bridge adds what a web page can't do alone: saving/opening files through
 * the system file picker and matching the system bars to the app theme.
 */
public class MainActivity extends Activity {

    private static final int REQ_SAVE = 41;
    private static final int REQ_OPEN = 42;

    private WebView web;
    private FrameLayout root;
    private String pendingSave;
    private String pendingOpen;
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
            }
        });
        pendingOpen = getIntent() != null ? getIntent().getStringExtra("open") : null;
        web.setWebChromeClient(new WebChromeClient());
        web.addJavascriptInterface(new Bridge(), "Android");
        web.loadUrl("file:///android_asset/index.html");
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
    }
}
