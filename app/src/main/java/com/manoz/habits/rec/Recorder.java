package com.manoz.habits.rec;

import android.content.Context;
import android.media.MediaRecorder;
import android.os.Build;
import android.os.SystemClock;
import android.util.Base64;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.File;
import java.io.FileOutputStream;
import java.io.RandomAccessFile;
import java.util.regex.Pattern;

/**
 * Voice notes for the journal. Records compressed voice (AAC in .m4a, mono, about 32 kbps,
 * roughly 15 MB an hour) into the app's private storage: files/recordings/<id>.m4a.
 * Recordings never go into the JSON data; entries only keep {id, ms, peaks}. One recording
 * at a time; RecService keeps a notification up so it carries on with the screen off.
 */
public final class Recorder {
    private Recorder() { }

    private static final Pattern ID = Pattern.compile("[A-Za-z0-9_-]{4,48}");

    private static MediaRecorder mr;
    private static String curId;
    private static File curFile;
    private static boolean paused;
    private static long startedAt;      // elapsedRealtime when the current run started
    private static long banked;         // ms recorded before the last pause

    public static boolean validId(String id) { return id != null && ID.matcher(id).matches(); }

    public static File dir(Context c) {
        File d = new File(c.getFilesDir(), "recordings");
        if (!d.exists()) //noinspection ResultOfMethodCallIgnored
            d.mkdirs();
        return d;
    }

    public static File file(Context c, String id) {
        if (!validId(id)) return null;
        return new File(dir(c), id + ".m4a");
    }

    public static synchronized boolean active() { return mr != null; }
    public static synchronized boolean isPaused() { return mr != null && paused; }
    public static synchronized long startedAtWall() { return System.currentTimeMillis() - elapsed(); }

    /** Starts recording into <id>.m4a. Returns "ok" or "err:<reason>". */
    public static synchronized String start(Context c, String id) {
        if (mr != null) return "err:Already recording";
        File f = file(c, id);
        if (f == null) return "err:Bad id";
        Exception last = null;
        // First try small voice settings; some phones only take the standard 44.1 kHz rate.
        int[][] tries = {{24000, 32000}, {44100, 48000}};
        for (int[] t : tries) {
            MediaRecorder r = Build.VERSION.SDK_INT >= 31 ? new MediaRecorder(c) : newLegacy();
            try {
                r.setAudioSource(MediaRecorder.AudioSource.MIC);
                r.setOutputFormat(MediaRecorder.OutputFormat.MPEG_4);
                r.setAudioEncoder(MediaRecorder.AudioEncoder.AAC);
                r.setAudioChannels(1);
                r.setAudioSamplingRate(t[0]);
                r.setAudioEncodingBitRate(t[1]);
                r.setOutputFile(f.getAbsolutePath());
                r.prepare();
                r.start();
                mr = r;
                curId = id;
                curFile = f;
                paused = false;
                banked = 0;
                startedAt = SystemClock.elapsedRealtime();
                r.getMaxAmplitude(); // the first call always answers 0
                return "ok";
            } catch (Exception e) {
                last = e;
                try { r.release(); } catch (Exception ignored) { }
                //noinspection ResultOfMethodCallIgnored
                f.delete();
            }
        }
        return "err:" + (last == null ? "Microphone not available" : last.getMessage() == null ? last.getClass().getSimpleName() : last.getMessage());
    }

    @SuppressWarnings("deprecation")
    private static MediaRecorder newLegacy() { return new MediaRecorder(); }

    public static synchronized boolean pause() {
        if (mr == null || paused) return false;
        try { mr.pause(); } catch (Exception e) { return false; }
        banked += SystemClock.elapsedRealtime() - startedAt;
        paused = true;
        return true;
    }

    public static synchronized boolean resume() {
        if (mr == null || !paused) return false;
        try { mr.resume(); } catch (Exception e) { return false; }
        startedAt = SystemClock.elapsedRealtime();
        paused = false;
        return true;
    }

    /** Loudness since the last call, 0..32767. */
    public static synchronized int level() {
        if (mr == null || paused) return 0;
        try { return mr.getMaxAmplitude(); } catch (Exception e) { return 0; }
    }

    public static synchronized long elapsed() {
        if (mr == null) return 0;
        return banked + (paused ? 0 : SystemClock.elapsedRealtime() - startedAt);
    }

    public static synchronized String state() {
        try {
            JSONObject o = new JSONObject();
            o.put("state", mr == null ? "idle" : paused ? "paused" : "recording");
            o.put("id", curId == null ? "" : curId);
            o.put("ms", elapsed());
            return o.toString();
        } catch (Exception e) { return "{}"; }
    }

    /** Stops and keeps the file. Returns {id, ms, bytes} or {error}. */
    public static synchronized String stop() {
        if (mr == null) return "{\"error\":\"Not recording\"}";
        long ms = elapsed();
        String id = curId;
        File f = curFile;
        boolean ok = true;
        try { if (paused) mr.resume(); } catch (Exception ignored) { }
        try { mr.stop(); } catch (Exception e) { ok = false; }
        try { mr.release(); } catch (Exception ignored) { }
        mr = null; curId = null; curFile = null; paused = false;
        try {
            JSONObject o = new JSONObject();
            if (!ok || f == null || f.length() == 0) {
                if (f != null) //noinspection ResultOfMethodCallIgnored
                    f.delete();
                o.put("error", "Too short to keep");
            } else {
                o.put("id", id);
                o.put("ms", ms);
                o.put("bytes", f.length());
            }
            return o.toString();
        } catch (Exception e) { return "{\"error\":\"stop\"}"; }
    }

    public static synchronized void cancel() {
        if (mr == null) return;
        File f = curFile;
        try { mr.stop(); } catch (Exception ignored) { }
        try { mr.release(); } catch (Exception ignored) { }
        mr = null; curId = null; curFile = null; paused = false;
        if (f != null) //noinspection ResultOfMethodCallIgnored
            f.delete();
    }

    // ---- files: size, delete, list, and chunked read/write for the encrypted Drive copy ----

    public static long size(Context c, String id) {
        File f = file(c, id);
        return f != null && f.isFile() ? f.length() : -1;
    }

    public static boolean delete(Context c, String id) {
        if (id != null && id.equals(curId)) return false;
        File f = file(c, id);
        return f != null && f.delete();
    }

    public static String list(Context c) {
        JSONArray a = new JSONArray();
        File[] fs = dir(c).listFiles();
        if (fs != null) for (File f : fs) {
            String n = f.getName();
            if (!n.endsWith(".m4a")) continue;
            try { a.put(new JSONObject().put("id", n.substring(0, n.length() - 4)).put("bytes", f.length())); } catch (Exception ignored) { }
        }
        return a.toString();
    }

    public static String read(Context c, String id, long offset, int len) {
        File f = file(c, id);
        if (f == null || !f.isFile() || offset < 0 || len <= 0 || len > 8 * 1024 * 1024) return "";
        try (RandomAccessFile r = new RandomAccessFile(f, "r")) {
            long left = r.length() - offset;
            if (left <= 0) return "";
            byte[] b = new byte[(int) Math.min(len, left)];
            r.seek(offset);
            r.readFully(b);
            return Base64.encodeToString(b, Base64.NO_WRAP);
        } catch (Exception e) { return ""; }
    }

    /** Appends a base64 piece to <id>.m4a.part (first=true starts it fresh). */
    public static boolean writePart(Context c, String id, String b64, boolean first) {
        if (!validId(id)) return false;
        File p = new File(dir(c), id + ".m4a.part");
        try (FileOutputStream o = new FileOutputStream(p, !first)) {
            o.write(Base64.decode(b64, Base64.DEFAULT));
            return true;
        } catch (Exception e) { return false; }
    }

    /** Moves a finished download into place, or throws the partial file away. */
    public static boolean finishPart(Context c, String id, boolean keep) {
        if (!validId(id)) return false;
        File p = new File(dir(c), id + ".m4a.part");
        if (!keep) { //noinspection ResultOfMethodCallIgnored
            p.delete(); return true; }
        File f = file(c, id);
        return p.isFile() && f != null && (!f.exists() || f.delete()) && p.renameTo(f);
    }
}
