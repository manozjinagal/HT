package com.manoz.habits.widget;

import android.app.PendingIntent;
import android.appwidget.AppWidgetManager;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.res.Configuration;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.os.Build;
import android.os.Bundle;
import android.util.TypedValue;
import android.view.View;
import android.widget.RemoteViews;

import com.manoz.habits.MainActivity;
import com.manoz.habits.R;

import java.time.LocalDate;
import java.time.format.TextStyle;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/** Builds every widget's RemoteViews and applies the per-widget style. */
public final class Widgets {
    private Widgets() {}

    public static final String TYPE_LIST = "list", TYPE_PROGRESS = "progress", TYPE_STREAK = "streak",
            TYPE_WEEK = "week", TYPE_MONTH = "month", TYPE_JOURNAL = "journal";

    static final String ACTION_CYCLE = "com.manoz.habits.widget.CYCLE";

    /** Every provider class, so the app can refresh them all at once. */
    public static final Class<?>[] PROVIDERS = {
            Providers.TodayList.class, Providers.Progress.class, Providers.Streaks.class,
            Providers.Week.class, Providers.Month.class, Providers.Journal.class,
    };

    public static void refreshAll(Context c) {
        AppWidgetManager m = AppWidgetManager.getInstance(c);
        for (Class<?> cls : PROVIDERS) {
            int[] ids = m.getAppWidgetIds(new ComponentName(c, cls));
            String type = typeOf(cls);
            for (int id : ids) update(c, m, id, type);
        }
    }

    static String typeOf(Class<?> cls) {
        if (cls == Providers.TodayList.class) return TYPE_LIST;
        if (cls == Providers.Progress.class) return TYPE_PROGRESS;
        if (cls == Providers.Streaks.class) return TYPE_STREAK;
        if (cls == Providers.Week.class) return TYPE_WEEK;
        if (cls == Providers.Month.class) return TYPE_MONTH;
        return TYPE_JOURNAL;
    }

    public static void update(Context c, AppWidgetManager m, int id, String type) {
        try {
            m.updateAppWidget(id, build(c, m, id, type));
        } catch (Exception ignored) {
        }
    }

    // ------------------------------------------------------------ style

    /** One UI style options, stored per widget. */
    public static final class Style {
        public String bg = "auto";      // auto, light, dark, paper, ink
        public int transparency = 0;    // 0..100
        public String text = "auto";    // auto, dark, light
        public boolean header = true;

        static String key(int id, String k) { return "w." + id + "." + k; }

        public static Style load(Context c, int id) {
            SharedPreferences p = WidgetStore.prefs(c);
            Style s = new Style();
            s.bg = p.getString(key(id, "bg"), s.bg);
            s.transparency = p.getInt(key(id, "alpha"), s.transparency);
            s.text = p.getString(key(id, "text"), s.text);
            s.header = p.getBoolean(key(id, "header"), s.header);
            return s;
        }

        public void save(Context c, int id) {
            WidgetStore.prefs(c).edit()
                    .putString(key(id, "bg"), bg).putInt(key(id, "alpha"), transparency)
                    .putString(key(id, "text"), text).putBoolean(key(id, "header"), header).apply();
        }

        public static void delete(Context c, int id) {
            WidgetStore.prefs(c).edit().remove(key(id, "bg")).remove(key(id, "alpha"))
                    .remove(key(id, "text")).remove(key(id, "header")).apply();
        }

        static int bgColor(String bg, boolean night) {
            switch (bg) {
                case "light": return 0xFFFFFFFF;
                case "dark": return 0xFF1E1F24;
                case "paper": return 0xFFE9EEF3;
                case "ink": return 0xFF1B2559;
                default: return night ? 0xFF1E1F24 : 0xFFFFFFFF;
            }
        }

        static boolean bgIsDark(String bg, boolean night) {
            return bg.equals("dark") || bg.equals("ink") || (bg.equals("auto") && night);
        }

        /** Whether text should be light for the given system mode. */
        boolean lightText(boolean night) {
            if (text.equals("light")) return true;
            if (text.equals("dark")) return false;
            // Mostly see-through: follow the system mode (wallpaper colours are unknown).
            if (transparency >= 70) return night;
            return bgIsDark(bg, night);
        }
    }

    static boolean isNight(Context c) {
        return (c.getResources().getConfiguration().uiMode & Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES;
    }

    static final int INK = 0xFF1B2559, INK2 = 0xFF586287, LIGHT = 0xFFF2F4FA, LIGHT2 = 0xFFA3ACC4;

    /** Background tint, transparency and header for the root of any widget layout. */
    static void applyFrame(Context c, RemoteViews v, Style s) {
        int alpha = Math.round(255 * (100 - s.transparency) / 100f);
        v.setInt(R.id.bg, "setImageAlpha", alpha);
        if (Build.VERSION.SDK_INT >= 31 && s.bg.equals("auto")) {
            v.setColorInt(R.id.bg, "setColorFilter", Style.bgColor("auto", false), Style.bgColor("auto", true));
        } else {
            v.setInt(R.id.bg, "setColorFilter", Style.bgColor(s.bg, isNight(c)));
        }
        v.setViewVisibility(R.id.header, s.header ? View.VISIBLE : View.GONE);
    }

    /** Sets a TextView colour that follows dark mode where the style allows it. */
    static void textColor(Context c, RemoteViews v, int id, Style s, boolean secondary) {
        int dark = secondary ? INK2 : INK, light = secondary ? LIGHT2 : LIGHT;
        if (Build.VERSION.SDK_INT >= 31 && s.text.equals("auto") && (s.bg.equals("auto") || s.transparency >= 70)) {
            v.setColorInt(id, "setTextColor", s.lightText(false) ? light : dark, s.lightText(true) ? light : dark);
        } else {
            v.setTextColor(id, s.lightText(isNight(c)) ? light : dark);
        }
    }

    static void headerText(Context c, RemoteViews v, Style s, String title, String sub) {
        v.setTextViewText(R.id.title, title);
        v.setTextViewText(R.id.sub, sub == null ? "" : sub);
        textColor(c, v, R.id.title, s, false);
        textColor(c, v, R.id.sub, s, true);
    }

    // ------------------------------------------------------------ sizes & intents

    static int[] sizeDp(AppWidgetManager m, int id) {
        Bundle o = m.getAppWidgetOptions(id);
        int w = o.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH, 250);
        int h = o.getInt(AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT, 180);
        return new int[]{Math.max(w, 60), Math.max(h, 60)};
    }

    static float dp(Context c, float v) {
        return TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v, c.getResources().getDisplayMetrics());
    }

    static PendingIntent openApp(Context c, String target, int req) {
        Intent i = new Intent(c, MainActivity.class);
        i.setAction("com.manoz.habits.OPEN." + target);
        i.putExtra("open", target);
        i.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_SINGLE_TOP);
        return PendingIntent.getActivity(c, req, i, PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
    }

    static PendingIntent cycle(Context c, int widgetId, String habitId, int req) {
        Intent i = new Intent(c, Providers.TodayList.class);
        i.setAction(ACTION_CYCLE);
        i.putExtra("habit", habitId);
        i.putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, widgetId);
        i.setData(android.net.Uri.parse("habits://cycle/" + widgetId + "/" + habitId));
        return PendingIntent.getBroadcast(c, req, i, PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
    }

    // ------------------------------------------------------------ build

    static RemoteViews build(Context c, AppWidgetManager m, int id, String type) {
        Style s = Style.load(c, id);
        WidgetStore.Snapshot snap = WidgetStore.load(c);
        switch (type) {
            case TYPE_LIST: return buildList(c, m, id, s, snap);
            case TYPE_PROGRESS: return buildProgress(c, m, id, s, snap);
            case TYPE_STREAK: return buildStreak(c, m, id, s, snap);
            case TYPE_WEEK: return buildWeek(c, m, id, s, snap);
            case TYPE_MONTH: return buildMonth(c, m, id, s, snap);
            default: return buildJournal(c, m, id, s, snap);
        }
    }

    static String dayLabel(LocalDate d) {
        return d.getDayOfWeek().getDisplayName(TextStyle.FULL, Locale.getDefault()) + ", " + d.getDayOfMonth() + " "
                + d.getMonth().getDisplayName(TextStyle.SHORT, Locale.getDefault());
    }

    static RemoteViews buildList(Context c, AppWidgetManager m, int id, Style s, WidgetStore.Snapshot snap) {
        RemoteViews v = new RemoteViews(c.getPackageName(), R.layout.w_list);
        applyFrame(c, v, s);
        v.removeAllViews(R.id.rows);
        v.setOnClickPendingIntent(R.id.header, openApp(c, "today", 1000 + id));
        String k = WidgetStore.today();
        if (snap == null || snap.habits.isEmpty()) {
            headerText(c, v, s, "Today", "");
            emptyRow(c, v, s, "Open Habits to add your first habit");
            v.setOnClickPendingIntent(R.id.root, openApp(c, "today", 1100 + id));
            return v;
        }
        List<WidgetStore.Habit> hs = snap.activeOn(k);
        int done = 0;
        for (WidgetStore.Habit h : hs) { Integer st = h.status(k); if (st != null && st == 1) done++; }
        headerText(c, v, s, "Today", done + " of " + hs.size());
        if (snap.hide) {
            emptyRow(c, v, s, "Hidden for privacy. Tap to open Habits.");
            v.setOnClickPendingIntent(R.id.root, openApp(c, "today", 1100 + id));
            return v;
        }
        int[] size = sizeDp(m, id);
        int fit = Math.max(1, (size[1] - (s.header ? 58 : 30)) / 40);
        boolean night = isNight(c);
        int shown = 0;
        for (WidgetStore.Habit h : hs) {
            if (shown >= fit) break;
            RemoteViews row = new RemoteViews(c.getPackageName(), R.layout.w_list_row);
            row.setTextViewText(R.id.name, h.label());
            textColor(c, row, R.id.name, s, false);
            int st = h.streak();
            row.setTextViewText(R.id.meta, st > 1 ? "🔥 " + st : "");
            textColor(c, row, R.id.meta, s, true);
            Integer status = h.status(k);
            row.setImageViewBitmap(R.id.mark, markBitmap(c, status, night ? h.colorDark : h.color, s.lightText(night)));
            row.setOnClickPendingIntent(R.id.row, cycle(c, id, h.id, 20000 + id * 50 + shown));
            v.addView(R.id.rows, row);
            shown++;
        }
        if (hs.size() > shown) {
            v.setViewVisibility(R.id.more, View.VISIBLE);
            v.setTextViewText(R.id.more, "+" + (hs.size() - shown) + " more. Make the widget taller to see them.");
            textColor(c, v, R.id.more, s, true);
        } else v.setViewVisibility(R.id.more, View.GONE);
        if (hs.isEmpty()) emptyRow(c, v, s, "No habits today");
        return v;
    }

    static void emptyRow(Context c, RemoteViews v, Style s, String text) {
        RemoteViews row = new RemoteViews(c.getPackageName(), R.layout.w_streak_row);
        row.setTextViewText(R.id.name, text);
        row.setTextViewText(R.id.days, "");
        textColor(c, row, R.id.name, s, true);
        v.addView(R.id.rows, row);
    }

    static RemoteViews buildProgress(Context c, AppWidgetManager m, int id, Style s, WidgetStore.Snapshot snap) {
        RemoteViews v = new RemoteViews(c.getPackageName(), R.layout.w_progress);
        applyFrame(c, v, s);
        v.setOnClickPendingIntent(R.id.root, openApp(c, "today", 1200 + id));
        String k = WidgetStore.today();
        int done = 0, total = 0, missed = 0;
        if (snap != null) for (WidgetStore.Habit h : snap.activeOn(k)) {
            total++;
            Integer st = h.status(k);
            if (st != null && st == 1) done++;
            if (st != null && st == 0) missed++;
        }
        boolean night = isNight(c);
        int[] size = sizeDp(m, id);
        int ringDp = Math.max(60, Math.min(size[0] - 24, size[1] - 70));
        v.setImageViewBitmap(R.id.ring, ringBitmap(c, ringDp, total == 0 ? 0 : (float) done / total, total == 0 ? 0 : (float) missed / total, s.lightText(night)));
        v.setTextViewText(R.id.big, total == 0 ? "–" : done + "/" + total);
        v.setTextViewText(R.id.label, total == 0 ? "No habits yet" : done == total ? "All done" : "done today");
        v.setTextViewText(R.id.date, dayLabel(LocalDate.now()));
        textColor(c, v, R.id.big, s, false);
        textColor(c, v, R.id.label, s, false);
        textColor(c, v, R.id.date, s, true);
        return v;
    }

    static RemoteViews buildStreak(Context c, AppWidgetManager m, int id, Style s, WidgetStore.Snapshot snap) {
        RemoteViews v = new RemoteViews(c.getPackageName(), R.layout.w_streak);
        applyFrame(c, v, s);
        v.removeAllViews(R.id.rows);
        v.setOnClickPendingIntent(R.id.root, openApp(c, "insights", 1300 + id));
        headerText(c, v, s, "Streaks", "days in a row");
        if (snap == null || snap.habits.isEmpty()) { emptyRow(c, v, s, "No habits yet"); return v; }
        String k = WidgetStore.today();
        List<WidgetStore.Habit> hs = new ArrayList<>(snap.activeOn(k));
        hs.sort((a, b) -> b.streak() - a.streak());
        int[] size = sizeDp(m, id);
        int fit = Math.max(1, (size[1] - (s.header ? 50 : 24)) / 30);
        int i = 0;
        for (WidgetStore.Habit h : hs) {
            if (i >= fit) break;
            RemoteViews row = new RemoteViews(c.getPackageName(), R.layout.w_streak_row);
            row.setTextViewText(R.id.name, snap.hide ? "Habit " + (i + 1) : h.label());
            int st = h.streak();
            row.setTextViewText(R.id.days, (st > 0 ? "🔥 " : "") + st);
            textColor(c, row, R.id.name, s, false);
            textColor(c, row, R.id.days, s, false);
            v.addView(R.id.rows, row);
            i++;
        }
        return v;
    }

    static RemoteViews buildWeek(Context c, AppWidgetManager m, int id, Style s, WidgetStore.Snapshot snap) {
        RemoteViews v = new RemoteViews(c.getPackageName(), R.layout.w_image);
        applyFrame(c, v, s);
        v.setOnClickPendingIntent(R.id.root, openApp(c, "month", 1400 + id));
        headerText(c, v, s, "This week", "last 7 days");
        if (snap == null || snap.habits.isEmpty()) return empty(c, v, s, "No habits yet");
        boolean night = isNight(c);
        int[] size = sizeDp(m, id);
        int wDp = size[0] - 28, hDp = size[1] - (s.header ? 56 : 30);
        v.setViewVisibility(R.id.image, View.VISIBLE);
        v.setViewVisibility(R.id.empty, View.GONE);
        v.setImageViewBitmap(R.id.image, weekBitmap(c, snap, wDp, hDp, s.lightText(night), night));
        return v;
    }

    static RemoteViews buildMonth(Context c, AppWidgetManager m, int id, Style s, WidgetStore.Snapshot snap) {
        RemoteViews v = new RemoteViews(c.getPackageName(), R.layout.w_image);
        applyFrame(c, v, s);
        v.setOnClickPendingIntent(R.id.root, openApp(c, "calendar", 1500 + id));
        LocalDate now = LocalDate.now();
        String title = now.getMonth().getDisplayName(TextStyle.FULL, Locale.getDefault());
        if (snap == null || snap.habits.isEmpty()) { headerText(c, v, s, title, ""); return empty(c, v, s, "No habits yet"); }
        int d = 0, n = 0;
        for (LocalDate x = now.withDayOfMonth(1); !x.isAfter(now); x = x.plusDays(1)) {
            for (WidgetStore.Habit h : snap.habits) {
                if (!h.active(x.toString())) continue;
                n++;
                Integer st = h.status(x.toString());
                if (st != null && st == 1) d++;
            }
        }
        headerText(c, v, s, title, n == 0 ? "" : Math.round(100f * d / n) + "% done");
        boolean night = isNight(c);
        int[] size = sizeDp(m, id);
        v.setViewVisibility(R.id.image, View.VISIBLE);
        v.setViewVisibility(R.id.empty, View.GONE);
        v.setImageViewBitmap(R.id.image, monthBitmap(c, snap, size[0] - 28, size[1] - (s.header ? 56 : 30), s.lightText(night)));
        return v;
    }

    static RemoteViews empty(Context c, RemoteViews v, Style s, String text) {
        v.setViewVisibility(R.id.image, View.GONE);
        v.setViewVisibility(R.id.empty, View.VISIBLE);
        v.setTextViewText(R.id.empty, text);
        textColor(c, v, R.id.empty, s, true);
        return v;
    }

    static RemoteViews buildJournal(Context c, AppWidgetManager m, int id, Style s, WidgetStore.Snapshot snap) {
        RemoteViews v = new RemoteViews(c.getPackageName(), R.layout.w_journal);
        applyFrame(c, v, s);
        v.setOnClickPendingIntent(R.id.root, openApp(c, "journal", 1600 + id));
        v.setOnClickPendingIntent(R.id.btn, openApp(c, "write", 1700 + id));
        LocalDate now = LocalDate.now();
        int days = 0;
        if (snap != null) for (String d : snap.journalDates) if (d.startsWith(now.toString().substring(0, 7))) days++;
        headerText(c, v, s, "Journal", days > 0 ? days + (days == 1 ? " day" : " days") + " this month" : "");
        String today = now.toString();
        boolean wroteToday = snap != null && snap.journalDates.contains(today);
        String last = snap == null || snap.lastTitle.isEmpty() || snap.hide ? "What's on your mind today?"
                : (snap.lastDate.equals(today) ? "Today: " : "Last: ") + snap.lastTitle;
        v.setTextViewText(R.id.last, last);
        textColor(c, v, R.id.last, s, false);
        v.setTextViewText(R.id.btn, wroteToday ? "Write more" : "Write");
        boolean lightUi = s.lightText(isNight(c));
        v.setInt(R.id.btn, "setBackgroundResource", lightUi ? R.drawable.w_pill_light : R.drawable.w_pill);
        v.setTextColor(R.id.btn, lightUi ? INK : 0xFFFFFFFF);
        return v;
    }

    // ------------------------------------------------------------ bitmaps

    /** Done = habit colour with a tick, missed = red slash, blank = outline. */
    static Bitmap markBitmap(Context c, Integer status, int color, boolean lightText) {
        int px = Math.round(dp(c, 30));
        Bitmap b = Bitmap.createBitmap(px, px, Bitmap.Config.ARGB_8888);
        Canvas cv = new Canvas(b);
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        float r = dp(c, 7), in = dp(c, 1.5f);
        RectF box = new RectF(in, in, px - in, px - in);
        if (status != null && status == 1) {
            p.setColor(color);
            cv.drawRoundRect(box, r, r, p);
            p.setColor(0xFFFFFFFF);
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeWidth(dp(c, 2.6f));
            p.setStrokeCap(Paint.Cap.ROUND);
            p.setStrokeJoin(Paint.Join.ROUND);
            Path t = new Path();
            t.moveTo(px * .25f, px * .53f);
            t.quadTo(px * .33f, px * .6f, px * .42f, px * .72f);
            t.quadTo(px * .55f, px * .45f, px * .77f, px * .28f);
            cv.drawPath(t, p);
        } else if (status != null) {
            p.setColor(0x26E2463D);
            cv.drawRoundRect(box, r, r, p);
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeWidth(dp(c, 1.5f));
            p.setColor(0xFFE2463D);
            cv.drawRoundRect(box, r, r, p);
            p.setStrokeWidth(dp(c, 2.6f));
            p.setStrokeCap(Paint.Cap.ROUND);
            cv.drawLine(px * .28f, px * .74f, px * .72f, px * .26f, p);
        } else {
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeWidth(dp(c, 1.5f));
            p.setColor(lightText ? 0x66FFFFFF : 0x401B2559);
            cv.drawRoundRect(box, r, r, p);
        }
        return b;
    }

    static Bitmap ringBitmap(Context c, int sizeDp, float done, float missed, boolean lightText) {
        int px = Math.round(dp(c, sizeDp));
        Bitmap b = Bitmap.createBitmap(px, px, Bitmap.Config.ARGB_8888);
        Canvas cv = new Canvas(b);
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        float sw = px * .1f;
        RectF r = new RectF(sw / 2 + 2, sw / 2 + 2, px - sw / 2 - 2, px - sw / 2 - 2);
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth(sw);
        p.setColor(lightText ? 0x33FFFFFF : 0x1F1B2559);
        cv.drawArc(r, 0, 360, false, p);
        p.setStrokeCap(Paint.Cap.ROUND);
        if (missed > 0) {
            p.setColor(0xFFE2463D);
            cv.drawArc(r, -90 + 360 * done, Math.max(1, 360 * missed - (done > 0 ? 0 : 0)), false, p);
        }
        if (done > 0) {
            p.setColor(lightText ? 0xFF4ADE80 : 0xFF0A9B2E);
            cv.drawArc(r, -90, Math.max(1, 360 * done), false, p);
        }
        return b;
    }

    static Bitmap weekBitmap(Context c, WidgetStore.Snapshot snap, int wDp, int hDp, boolean lightText, boolean night) {
        float d = c.getResources().getDisplayMetrics().density;
        int w = Math.max(100, Math.round(wDp * d)), h = Math.max(60, Math.round(hDp * d));
        Bitmap b = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
        Canvas cv = new Canvas(b);
        Paint tp = new Paint(Paint.ANTI_ALIAS_FLAG);
        tp.setColor(lightText ? LIGHT : INK);
        tp.setTextSize(13 * d);
        Paint sp = new Paint(Paint.ANTI_ALIAS_FLAG);
        sp.setColor(lightText ? LIGHT2 : INK2);
        sp.setTextSize(11 * d);
        sp.setTextAlign(Paint.Align.CENTER);
        LocalDate today = LocalDate.now();
        List<WidgetStore.Habit> hs = new ArrayList<>();
        for (WidgetStore.Habit hb : snap.habits) {
            boolean any = false;
            for (int i = 0; i < 7; i++) if (hb.active(today.minusDays(i).toString())) any = true;
            if (any) hs.add(hb);
        }
        float headH = 18 * d;
        int rows = Math.max(1, Math.min(hs.size(), (int) ((h - headH) / (22 * d))));
        float rowH = Math.min(34 * d, (h - headH) / rows);
        float cell = Math.min(rowH - 4 * d, 26 * d);
        float nameW = snap.hide ? 0 : Math.min(w * .42f, 130 * d);
        float gap = 4 * d;
        float gridW = 7 * cell + 6 * gap;
        float x0 = Math.max(nameW + 6 * d, w - gridW);
        float cellGap = (w - x0 - 7 * cell) / 6f;
        for (int i = 0; i < 7; i++) {
            LocalDate day = today.minusDays(6 - i);
            String l = day.getDayOfWeek().getDisplayName(TextStyle.NARROW, Locale.getDefault());
            if (i == 6) { sp.setColor(lightText ? 0xFFF6E15B : 0xFF2F45B5); sp.setTypeface(Typeface.DEFAULT_BOLD); }
            cv.drawText(l, x0 + i * (cell + cellGap) + cell / 2, 12 * d, sp);
        }
        Paint fp = new Paint(Paint.ANTI_ALIAS_FLAG);
        for (int r = 0; r < rows; r++) {
            WidgetStore.Habit hb = hs.get(r);
            float y = headH + r * rowH;
            if (!snap.hide) {
                String label = hb.label();
                float maxW = nameW;
                while (tp.measureText(label) > maxW && label.length() > 2) label = label.substring(0, label.length() - 2) + "…";
                cv.drawText(label, 0, y + rowH / 2 + 5 * d, tp);
            }
            for (int i = 0; i < 7; i++) {
                String k = today.minusDays(6 - i).toString();
                float x = x0 + i * (cell + cellGap), cy = y + (rowH - cell) / 2;
                RectF box = new RectF(x, cy, x + cell, cy + cell);
                float rad = 5 * d;
                if (!hb.active(k)) continue;
                Integer st = hb.status(k);
                fp.setStyle(Paint.Style.FILL);
                if (st != null && st == 1) {
                    fp.setColor(night ? hb.colorDark : hb.color);
                    cv.drawRoundRect(box, rad, rad, fp);
                } else if (st != null) {
                    fp.setColor(0x26E2463D);
                    cv.drawRoundRect(box, rad, rad, fp);
                    fp.setStyle(Paint.Style.STROKE);
                    fp.setStrokeWidth(2 * d);
                    fp.setStrokeCap(Paint.Cap.ROUND);
                    fp.setColor(0xFFE2463D);
                    cv.drawLine(x + cell * .28f, cy + cell * .72f, x + cell * .72f, cy + cell * .28f, fp);
                } else {
                    fp.setColor(lightText ? 0x29FFFFFF : 0x1A1B2559);
                    cv.drawRoundRect(box, rad, rad, fp);
                }
            }
        }
        return b;
    }

    static Bitmap monthBitmap(Context c, WidgetStore.Snapshot snap, int wDp, int hDp, boolean lightText) {
        float d = c.getResources().getDisplayMetrics().density;
        int w = Math.max(100, Math.round(wDp * d)), h = Math.max(80, Math.round(hDp * d));
        Bitmap b = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
        Canvas cv = new Canvas(b);
        LocalDate now = LocalDate.now(), first = now.withDayOfMonth(1);
        int ws = snap.weekStart; // 1 Monday, 0 Sunday
        int dow = first.getDayOfWeek().getValue() % 7; // Sunday 0
        int lead = (dow - ws + 7) % 7;
        int days = now.lengthOfMonth();
        int weeks = (lead + days + 6) / 7;
        float headH = 16 * d, gap = 3 * d;
        float cell = Math.min((w - 6 * gap) / 7f, (h - headH - (weeks - 1) * gap) / weeks);
        float gridW = 7 * cell + 6 * gap, x0 = (w - gridW) / 2;
        Paint sp = new Paint(Paint.ANTI_ALIAS_FLAG);
        sp.setColor(lightText ? LIGHT2 : INK2);
        sp.setTextSize(10 * d);
        sp.setTextAlign(Paint.Align.CENTER);
        String[] names = new String[7];
        for (int i = 0; i < 7; i++) {
            int dayIdx = (i + ws) % 7; // 0 Sunday
            java.time.DayOfWeek dw = java.time.DayOfWeek.of(dayIdx == 0 ? 7 : dayIdx);
            names[i] = dw.getDisplayName(TextStyle.NARROW, Locale.getDefault());
            cv.drawText(names[i], x0 + i * (cell + gap) + cell / 2, 11 * d, sp);
        }
        int[] seq = lightText ? new int[]{0xFF0E3D7E, 0xFF1757AC, 0xFF2370CD, 0xFF338CED, 0xFF84B9F3}
                : new int[]{0xFFCCE3FD, 0xFF9DC8F7, 0xFF519CED, 0xFF2370CD, 0xFF0F4A96};
        Paint fp = new Paint(Paint.ANTI_ALIAS_FLAG);
        Paint np = new Paint(Paint.ANTI_ALIAS_FLAG);
        np.setTextAlign(Paint.Align.CENTER);
        np.setTextSize(Math.min(12 * d, cell * .42f));
        for (int i = 0; i < days; i++) {
            int pos = lead + i;
            float x = x0 + (pos % 7) * (cell + gap), y = headH + (pos / 7) * (cell + gap);
            LocalDate day = first.plusDays(i);
            String k = day.toString();
            RectF box = new RectF(x, y, x + cell, y + cell);
            float rad = Math.min(6 * d, cell * .22f);
            boolean future = day.isAfter(now);
            float r = future ? -1 : snap.dayRate(k);
            int lvl = r < 0 || r == 0 ? 0 : r <= .25f ? 1 : r <= .5f ? 2 : r <= .75f ? 3 : r < 1 ? 4 : 5;
            fp.setStyle(Paint.Style.FILL);
            if (future) {
                fp.setStyle(Paint.Style.STROKE);
                fp.setStrokeWidth(d);
                fp.setColor(lightText ? 0x29FFFFFF : 0x1F1B2559);
            } else fp.setColor(lvl == 0 ? (lightText ? 0x29FFFFFF : 0x1A1B2559) : seq[lvl - 1]);
            cv.drawRoundRect(box, rad, rad, fp);
            if (day.equals(now)) {
                fp.setStyle(Paint.Style.STROKE);
                fp.setStrokeWidth(2.5f * d);
                fp.setColor(0xFFF6E15B);
                cv.drawRoundRect(box, rad, rad, fp);
            }
            if (cell > 20 * d) {
                boolean darkCell = lvl >= 3 && !(lightText && lvl == 5);
                np.setColor(future ? (lightText ? LIGHT2 : INK2) : darkCell ? 0xFFFFFFFF : (lightText ? LIGHT : INK));
                cv.drawText(String.valueOf(i + 1), x + cell / 2, y + cell / 2 + np.getTextSize() * .35f, np);
            }
            if (snap.journalDates.contains(k)) {
                fp.setStyle(Paint.Style.FILL);
                fp.setColor(0xFFF6E15B);
                cv.drawCircle(x + cell - 5 * d, y + 5 * d, 2.6f * d, fp);
            }
        }
        return b;
    }
}
