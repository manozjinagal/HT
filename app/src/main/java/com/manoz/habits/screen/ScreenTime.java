package com.manoz.habits.screen;

import android.app.AppOpsManager;
import android.app.job.JobInfo;
import android.app.job.JobScheduler;
import android.app.usage.UsageEvents;
import android.app.usage.UsageStatsManager;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.drawable.Drawable;
import android.os.Build;
import android.os.Process;
import android.util.Base64;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Screen time from Android's own usage records (the "Usage access" permission).
 * Android keeps only about a week of detailed events, so each day's summary is saved here
 * (and by a job every few hours, even when the app isn't opened). The page copies those
 * summaries into its data, where they're kept for good, backed up and synced.
 *
 * One day looks like {"d":"2026-12-18","t":270,"u":86,"f":"06:42","h":[24 minutes],"a":{"pkg":[minutes,opens]}}.
 */
public final class ScreenTime {
    private ScreenTime() { }

    private static final String PREFS = "screen_days";
    private static final int JOB_ID = 7301;
    private static final long MIN = 60_000L;

    public static boolean hasAccess(Context c) {
        try {
            AppOpsManager ops = (AppOpsManager) c.getSystemService(Context.APP_OPS_SERVICE);
            int mode = Build.VERSION.SDK_INT >= 29
                    ? ops.unsafeCheckOpNoThrow(AppOpsManager.OPSTR_GET_USAGE_STATS, Process.myUid(), c.getPackageName())
                    : ops.checkOpNoThrow(AppOpsManager.OPSTR_GET_USAGE_STATS, Process.myUid(), c.getPackageName());
            return mode == AppOpsManager.MODE_ALLOWED;
        } catch (Exception e) {
            return false;
        }
    }

    /** Works out the last {@code days} days (today included) and saves them. Returns the saved days, oldest first. */
    public static synchronized JSONArray refresh(Context c, int days) {
        JSONArray out = new JSONArray();
        if (!hasAccess(c)) return out;
        SharedPreferences p = c.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
        SharedPreferences.Editor ed = p.edit();
        LocalDate today = LocalDate.now();
        Set<String> skip = skipPackages(c);
        for (int i = days - 1; i >= 0; i--) {
            LocalDate d = today.minusDays(i);
            try {
                JSONObject day = computeDay(c, d, skip);
                String k = d.toString();
                String old = p.getString(k, null);
                // Android trims old events, so an older day can come back short: keep whichever saw more.
                if (old == null || i <= 1 || day.optInt("t") >= new JSONObject(old).optInt("t")) ed.putString(k, day.toString());
            } catch (Exception ignored) { }
        }
        ed.apply();
        return stored(c, today.minusDays(days - 1).toString());
    }

    /** Every saved day from {@code from} (yyyy-mm-dd) on, oldest first. */
    public static JSONArray stored(Context c, String from) {
        SharedPreferences p = c.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
        Map<String, ?> all = p.getAll();
        java.util.TreeMap<String, Object> sorted = new java.util.TreeMap<>(all);
        JSONArray out = new JSONArray();
        for (Map.Entry<String, Object> e : sorted.entrySet()) {
            if (from != null && e.getKey().compareTo(from) < 0) continue;
            try { out.put(new JSONObject(String.valueOf(e.getValue()))); } catch (Exception ignored) { }
        }
        return out;
    }

    /** The home screen, the system bars and similar aren't apps you "use", so they aren't counted. */
    private static Set<String> skipPackages(Context c) {
        Set<String> s = new HashSet<>();
        s.add("com.android.systemui");
        s.add("android");
        try {
            Intent home = new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME);
            List<ResolveInfo> l = c.getPackageManager().queryIntentActivities(home, PackageManager.MATCH_DEFAULT_ONLY);
            for (ResolveInfo r : l) if (r.activityInfo != null) s.add(r.activityInfo.packageName);
        } catch (Exception ignored) { }
        return s;
    }

    static JSONObject computeDay(Context c, LocalDate day, Set<String> skip) throws Exception {
        ZoneId z = ZoneId.systemDefault();
        long dayStart = day.atStartOfDay(z).toInstant().toEpochMilli();
        long dayEnd = day.plusDays(1).atStartOfDay(z).toInstant().toEpochMilli();
        long now = System.currentTimeMillis();
        long end = Math.min(dayEnd, now);
        // Start a little earlier to know which app was already open at midnight.
        long from = dayStart - 3 * 3600_000L;

        UsageStatsManager usm = (UsageStatsManager) c.getSystemService(Context.USAGE_STATS_SERVICE);
        UsageEvents ev = usm.queryEvents(from, end);
        UsageEvents.Event e = new UsageEvents.Event();

        Map<String, long[]> apps = new HashMap<>();   // pkg -> {ms, opens}
        long[] hours = new long[24];
        int unlocks = 0;
        long firstUnlock = -1;
        String cur = null;
        long curStart = 0;
        String lastPkg = null;
        long lastEnd = 0;

        while (ev.hasNextEvent()) {
            ev.getNextEvent(e);
            long t = e.getTimeStamp();
            int type = e.getEventType();
            String pkg = e.getPackageName();
            if (type == UsageEvents.Event.ACTIVITY_RESUMED) {
                if (cur != null && !cur.equals(pkg)) { add(apps, hours, cur, curStart, t, dayStart, dayEnd); lastPkg = cur; lastEnd = t; cur = null; }
                if (cur == null) {
                    cur = pkg; curStart = t;
                    boolean sameApp = pkg.equals(lastPkg) && t - lastEnd < 2000;   // moving between screens of one app
                    if (!sameApp && t >= dayStart && t < dayEnd && !skip.contains(pkg)) opens(apps, pkg);
                }
            } else if (type == UsageEvents.Event.ACTIVITY_PAUSED || type == UsageEvents.Event.ACTIVITY_STOPPED) {
                if (cur != null && cur.equals(pkg)) { add(apps, hours, cur, curStart, t, dayStart, dayEnd); lastPkg = cur; lastEnd = t; cur = null; }
            } else if (type == UsageEvents.Event.SCREEN_NON_INTERACTIVE || type == UsageEvents.Event.DEVICE_SHUTDOWN) {
                if (cur != null) { add(apps, hours, cur, curStart, t, dayStart, dayEnd); lastPkg = null; cur = null; }
            } else if (type == UsageEvents.Event.KEYGUARD_HIDDEN) {
                if (t >= dayStart && t < dayEnd) { unlocks++; if (firstUnlock < 0) firstUnlock = t; }
            }
        }
        if (cur != null) add(apps, hours, cur, curStart, end, dayStart, dayEnd);

        JSONObject a = new JSONObject();
        long total = 0;
        for (Map.Entry<String, long[]> en : apps.entrySet()) {
            if (skip.contains(en.getKey())) continue;
            long ms = en.getValue()[0];
            if (ms < 30_000L) continue;
            total += ms;
            a.put(en.getKey(), new JSONArray().put(Math.max(1, Math.round(ms / (double) MIN))).put(en.getValue()[1]));
        }
        JSONArray h = new JSONArray();
        for (long v : hours) h.put(Math.round(v / (double) MIN));
        JSONObject o = new JSONObject();
        o.put("d", day.toString());
        o.put("t", Math.round(total / (double) MIN));
        o.put("u", unlocks);
        if (firstUnlock > 0) {
            java.time.LocalTime lt = java.time.Instant.ofEpochMilli(firstUnlock).atZone(z).toLocalTime();
            o.put("f", String.format(java.util.Locale.US, "%02d:%02d", lt.getHour(), lt.getMinute()));
        }
        o.put("h", h);
        o.put("a", a);
        return o;
    }

    private static void opens(Map<String, long[]> apps, String pkg) {
        long[] v = apps.get(pkg);
        if (v == null) apps.put(pkg, v = new long[2]);
        v[1]++;
    }

    /** Adds one stretch of use, clipped to the day, to the app and to each hour it covers. */
    private static void add(Map<String, long[]> apps, long[] hours, String pkg, long s, long e, long dayStart, long dayEnd) {
        s = Math.max(s, dayStart);
        e = Math.min(e, dayEnd);
        if (e <= s) return;
        long[] v = apps.get(pkg);
        if (v == null) apps.put(pkg, v = new long[2]);
        v[0] += e - s;
        if (pkg.equals("com.android.systemui")) return;
        // hours by wall clock (DST days are rare enough to ignore)
        long t = s;
        while (t < e) {
            int hr = (int) Math.min(23, (t - dayStart) / 3600_000L);
            long hrEnd = dayStart + (hr + 1) * 3600_000L;
            long stop = Math.min(e, hrEnd);
            if (hr >= 0) hours[hr] += stop - t;
            t = stop;
        }
    }

    /** Names and small icons (48 px PNG data URLs) for the given packages: {"pkg":{"n":"Instagram","i":"data:..."}}. */
    public static JSONObject appInfo(Context c, JSONArray pkgs) {
        JSONObject out = new JSONObject();
        PackageManager pm = c.getPackageManager();
        for (int i = 0; i < pkgs.length(); i++) {
            String pkg = pkgs.optString(i);
            try {
                ApplicationInfo ai = pm.getApplicationInfo(pkg, 0);
                JSONObject o = new JSONObject();
                o.put("n", String.valueOf(pm.getApplicationLabel(ai)));
                o.put("i", iconData(pm.getApplicationIcon(ai)));
                out.put(pkg, o);
            } catch (Exception e) {
                try { out.put(pkg, new JSONObject().put("n", pkg).put("gone", true)); } catch (Exception ignored) { }
            }
        }
        return out;
    }

    private static String iconData(Drawable d) {
        int px = 48;
        Bitmap b = Bitmap.createBitmap(px, px, Bitmap.Config.ARGB_8888);
        Canvas cv = new Canvas(b);
        d.setBounds(0, 0, px, px);
        d.draw(cv);
        ByteArrayOutputStream buf = new ByteArrayOutputStream();
        b.compress(Bitmap.CompressFormat.PNG, 100, buf);
        b.recycle();
        return "data:image/png;base64," + Base64.encodeToString(buf.toByteArray(), Base64.NO_WRAP);
    }

    /** Saves screen time every 6 hours, so days are kept even if the app isn't opened for a while. */
    public static void schedule(Context c) {
        try {
            JobScheduler js = (JobScheduler) c.getSystemService(Context.JOB_SCHEDULER_SERVICE);
            if (js.getPendingJob(JOB_ID) != null) return;
            js.schedule(new JobInfo.Builder(JOB_ID, new ComponentName(c, ScreenJob.class))
                    .setPeriodic(6 * 3600_000L)
                    .setPersisted(true)
                    .build());
        } catch (Exception ignored) { }
    }
}
