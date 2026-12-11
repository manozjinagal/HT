package com.manoz.habits;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;
import android.util.AtomicFile;
import android.widget.Toast;

import java.io.File;
import java.io.FileOutputStream;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;

/**
 * The app's data (habits, journal, money, settings) as one JSON file in private storage.
 *
 * It replaces the WebView's localStorage, which stops accepting writes at about 5 million
 * characters: a few years of journal entries and spends. Writes happen on a background
 * thread, newest wins, and go through AtomicFile, so a crash or a full disk mid-write
 * leaves the previous version in place instead of a half-written file.
 */
final class DataStore {
    private static DataStore instance;

    private final Context app;
    private final AtomicFile file;
    private final ExecutorService io = Executors.newSingleThreadExecutor();
    private final AtomicReference<String> pending = new AtomicReference<>();
    private volatile boolean lastOk = true;
    private long lastWarned;

    static synchronized DataStore get(Context c) {
        if (instance == null) instance = new DataStore(c.getApplicationContext());
        return instance;
    }

    private DataStore(Context app) {
        this.app = app;
        this.file = new AtomicFile(new File(app.getFilesDir(), "data.json"));
    }

    /** The saved JSON, null if nothing was saved yet, or "!error" if it exists but can't be read. */
    String read() {
        flush();
        if (!file.getBaseFile().exists() && !new File(file.getBaseFile().getPath() + ".bak").exists()) return null;
        try {
            return new String(file.readFully(), StandardCharsets.UTF_8);
        } catch (Throwable e) {
            return "!error";
        }
    }

    void write(String json) {
        pending.set(json);
        io.execute(() -> {
            String s = pending.getAndSet(null);
            if (s != null) writeNow(s);
        });
    }

    /** Waits for queued writes. Returns whether the last one worked. */
    boolean flush() {
        try {
            io.submit(() -> { }).get(20, TimeUnit.SECONDS);
        } catch (Exception ignored) {
        }
        return lastOk;
    }

    /** Renames an unreadable data file so a fresh start doesn't overwrite it. */
    void setAside() {
        flush();
        File base = file.getBaseFile();
        if (base.exists()) base.renameTo(new File(base.getParentFile(), "data-unreadable-" + System.currentTimeMillis() + ".json"));
    }

    private void writeNow(String s) {
        FileOutputStream out = null;
        try {
            out = file.startWrite();
            out.write(s.getBytes(StandardCharsets.UTF_8));
            file.finishWrite(out);
            lastOk = true;
        } catch (Throwable e) {
            if (out != null) file.failWrite(out);
            lastOk = false;
            warn();
        }
    }

    private void warn() {
        long now = System.currentTimeMillis();
        if (now - lastWarned < 60000) return;
        lastWarned = now;
        new Handler(Looper.getMainLooper()).post(() -> Toast.makeText(app,
                "Couldn't save your changes. Your phone may be out of space.", Toast.LENGTH_LONG).show());
    }
}
