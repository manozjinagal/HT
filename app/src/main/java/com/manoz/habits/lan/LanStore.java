package com.manoz.habits.lan;

import android.content.Context;

import java.io.File;
import java.io.FileOutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;

/**
 * The copy of the app's data that the phone shares with a laptop over Wi-Fi.
 * One JSON document plus a revision number. A write only succeeds when the writer
 * names the current revision, so the phone and the laptop never overwrite each
 * other's changes; the loser re-reads and merges (the page does the merging).
 * Kept in a file so the server works while the app's screen is closed.
 */
public final class LanStore {
    private static String data;      // raw JSON, or null when nothing has been shared yet
    private static int rev;
    private static boolean loaded;
    private static volatile Runnable onChange;

    private LanStore() {}

    private static File file(Context c) { return new File(c.getFilesDir(), "lan-data.json"); }
    private static File revFile(Context c) { return new File(c.getFilesDir(), "lan-rev.txt"); }

    private static void load(Context c) {
        if (loaded) return;
        loaded = true;
        try {
            File f = file(c), r = revFile(c);
            if (f.exists() && r.exists()) {
                data = new String(Files.readAllBytes(f.toPath()), StandardCharsets.UTF_8);
                rev = Integer.parseInt(new String(Files.readAllBytes(r.toPath()), StandardCharsets.UTF_8).trim());
            }
        } catch (Exception e) { data = null; rev = 0; }
    }

    /** {"rev":N,"data":{...}} or {"rev":0} when empty. */
    public static synchronized String get(Context c) {
        load(c);
        return data == null ? "{\"rev\":0}" : "{\"rev\":" + rev + ",\"data\":" + data + "}";
    }

    public static synchronized int rev(Context c) { load(c); return data == null ? 0 : rev; }

    /** Saves when expectRev is the current revision (0 = nothing stored yet). Returns the new revision, or -1. */
    public static int put(Context c, String json, int expectRev, boolean fromLaptop) {
        int out;
        synchronized (LanStore.class) {
            load(c);
            int cur = data == null ? 0 : rev;
            if (expectRev != cur || json == null || !json.trim().startsWith("{")) return -1;
            try {
                write(file(c), json);
                write(revFile(c), String.valueOf(cur + 1));
            } catch (Exception e) { return -1; }
            data = json;
            rev = out = cur + 1;
        }
        Runnable r = onChange;
        if (fromLaptop && r != null) r.run();
        return out;
    }

    private static void write(File f, String s) throws Exception {
        File tmp = new File(f.getPath() + ".tmp");
        try (FileOutputStream o = new FileOutputStream(tmp)) { o.write(s.getBytes(StandardCharsets.UTF_8)); o.getFD().sync(); }
        if (!tmp.renameTo(f)) throw new Exception("rename failed");
    }

    /** Called when the laptop saved something, so an open app can pick it up straight away. */
    public static void setOnChange(Runnable r) { onChange = r; }
}
