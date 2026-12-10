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
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.util.TypedValue;
import android.view.View;
import android.widget.RemoteViews;

import com.manoz.habits.MainActivity;
import com.manoz.habits.R;

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.format.TextStyle;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Builds every widget's RemoteViews and applies the per-widget style.
 *
 * The look follows Samsung Health's widgets: dark rounded cards, colourful rings and
 * small round icon chips. The signature piece is the "habit wheel": a ring split into
 * one arc per habit, each in that habit's colour. Done arcs are bright, open arcs are
 * a dim track, missed arcs are red. The same wheel, smaller, makes the week row.
 */
public final class Widgets {
    private Widgets() {}

    public static final String TYPE_LIST = "list", TYPE_PROGRESS = "progress", TYPE_PILL = "pill",
            TYPE_STREAK = "streak", TYPE_WEEK = "week", TYPE_MONTH = "month", TYPE_JOURNAL = "journal",
            TYPE_MONEY = "money", TYPE_DAY = "day", TYPE_SPEND = "spend";

    static final String ACTION_CYCLE = "com.manoz.habits.widget.CYCLE";

    /** Every provider class, so the app can refresh them all at once. */
    public static final Class<?>[] PROVIDERS = {
            Providers.TodayList.class, Providers.Progress.class, Providers.Pill.class, Providers.Streaks.class,
            Providers.Week.class, Providers.Month.class, Providers.Journal.class,
            Providers.Money.class, Providers.Day.class, Providers.Spend.class,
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
        if (cls == Providers.Pill.class) return TYPE_PILL;
        if (cls == Providers.Streaks.class) return TYPE_STREAK;
        if (cls == Providers.Week.class) return TYPE_WEEK;
        if (cls == Providers.Month.class) return TYPE_MONTH;
        if (cls == Providers.Money.class) return TYPE_MONEY;
        if (cls == Providers.Day.class) return TYPE_DAY;
        if (cls == Providers.Spend.class) return TYPE_SPEND;
        return TYPE_JOURNAL;
    }

    @SuppressWarnings("deprecation")
    public static void update(Context c, AppWidgetManager m, int id, String type) {
        try {
            m.updateAppWidget(id, build(c, m, id, type, false));
            if (TYPE_LIST.equals(type)) m.notifyAppWidgetViewDataChanged(id, R.id.list);
        } catch (Exception ignored) {
        }
    }

    // ------------------------------------------------------------ palette

    /** Card colours. Dark matches Samsung Health; the rest are One UI style options. */
    static final int CARD_DARK = 0xFF1A1C22, CARD_LIGHT = 0xFFFFFFFF, CARD_PAPER = 0xFFE9EEF3, CARD_INK = 0xFF1B2559;
    /** Text on dark cards, and on light cards. */
    static final int LIGHT = 0xFFF3F5FA, LIGHT2 = 0xFF8E96AB, INK = 0xFF1B2559, INK2 = 0xFF5E6889;
    /** Icon chips: done, streak, week. Bright on dark cards, deeper on light ones. */
    static final int GREEN = 0xFF30D158, GREEN_L = 0xFF0A9B2E;
    static final int ORANGE = 0xFFFF9F0A, ORANGE_L = 0xFFE07800;
    static final int BLUE = 0xFF0A84FF, BLUE_L = 0xFF1F6FE0;
    static final int RED = 0xFFFF5A4E, SUNDAY = 0xFFFF6B5E, HIGHLIGHT = 0xFFF6E15B;

    // ------------------------------------------------------------ style

    /** One UI style options, stored per widget. */
    public static final class Style {
        public String bg = "dark";      // auto, light, dark, paper, ink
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
                case "light": return CARD_LIGHT;
                case "dark": return CARD_DARK;
                case "paper": return CARD_PAPER;
                case "ink": return CARD_INK;
                default: return night ? CARD_DARK : CARD_LIGHT;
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

    /** Background tint, transparency and header for the root of any widget layout. */
    static void applyFrame(Context c, RemoteViews v, Style s, boolean pill) {
        if (pill) v.setImageViewResource(R.id.bg, R.drawable.w_bg_pill);
        int alpha = Math.round(255 * (100 - s.transparency) / 100f);
        v.setInt(R.id.bg, "setImageAlpha", alpha);
        if (Build.VERSION.SDK_INT >= 31 && s.bg.equals("auto")) {
            v.setColorInt(R.id.bg, "setColorFilter", Style.bgColor("auto", false), Style.bgColor("auto", true));
        } else {
            v.setInt(R.id.bg, "setColorFilter", Style.bgColor(s.bg, isNight(c)));
        }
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

    // ------------------------------------------------------------ sizes & intents

    /** Widget size in dp: width and height as laid out in portrait. */
    static int[] sizeDp(AppWidgetManager m, int id) {
        Bundle o = m.getAppWidgetOptions(id);
        int w = o.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH, 0);
        int h = o.getInt(AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT, 0);
        return new int[]{w, h};
    }

    static int[] sizeOr(AppWidgetManager m, int id, int defW, int defH) {
        int[] s = sizeDp(m, id);
        return new int[]{s[0] > 40 ? s[0] : defW, s[1] > 40 ? s[1] : defH};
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

    static Intent cycleIntent(Context c, int widgetId) {
        Intent i = new Intent(c, Providers.TodayList.class);
        i.setAction(ACTION_CYCLE);
        i.putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, widgetId);
        return i;
    }

    /** Tap template for the scrolling list. Each row fills in its habit id. */
    static PendingIntent cycleTemplate(Context c, int widgetId) {
        Intent i = cycleIntent(c, widgetId);
        i.setData(Uri.parse("habits://cycle/" + widgetId));
        int flags = PendingIntent.FLAG_UPDATE_CURRENT | (Build.VERSION.SDK_INT >= 31 ? PendingIntent.FLAG_MUTABLE : 0);
        return PendingIntent.getBroadcast(c, 30000 + widgetId, i, flags);
    }

    // ------------------------------------------------------------ build

    static RemoteViews build(Context c, AppWidgetManager m, int id, String type, boolean preview) {
        Style s = Style.load(c, id);
        WidgetStore.Snapshot snap = WidgetStore.load(c);
        switch (type) {
            case TYPE_LIST: return preview ? buildListStatic(c, m, id, s, snap) : buildList(c, m, id, s, snap);
            case TYPE_PROGRESS: return buildWheel(c, m, id, s, snap, type, 170, 170);
            case TYPE_PILL: return buildWheel(c, m, id, s, snap, type, 180, 84);
            case TYPE_WEEK: return buildWheel(c, m, id, s, snap, type, 340, 180);
            case TYPE_STREAK: return buildStreak(c, m, id, s, snap);
            case TYPE_MONTH: return buildMonth(c, m, id, s, snap);
            case TYPE_MONEY: {
                int[] size = sizeOr(m, id, 340, 180);
                return canvas(c, s, moneyCard(c, snap, size[0], size[1], s.lightText(isNight(c)), s.header), openApp(c, "money", 1800 + id), false);
            }
            case TYPE_DAY: {
                int[] size = sizeOr(m, id, 340, 110);
                return canvas(c, s, dayCard(c, snap, size[0], size[1], s.lightText(isNight(c))), openApp(c, "today", 1900 + id), false);
            }
            case TYPE_SPEND: {
                int[] size = sizeOr(m, id, 340, 96);
                RemoteViews v = canvas(c, s, spendCard(c, snap, size[0], size[1], s.lightText(isNight(c)), s.transparency), openApp(c, "money", 2000 + id), false);
                v.setInt(R.id.bg, "setImageAlpha", 0);
                return v;
            }
            default: return buildJournal(c, m, id, s, snap);
        }
    }

    /** Done and total for today. */
    static int[] todayCount(WidgetStore.Snapshot snap) {
        int done = 0, total = 0;
        if (snap == null) return new int[]{0, 0};
        String k = WidgetStore.today();
        for (WidgetStore.Habit h : snap.activeOn(k)) {
            total++;
            Integer st = h.status(k);
            if (st != null && st == 1) done++;
        }
        return new int[]{done, total};
    }

    static void listHeader(Context c, RemoteViews v, int id, Style s, WidgetStore.Snapshot snap) {
        v.setViewVisibility(R.id.header, s.header ? View.VISIBLE : View.GONE);
        v.setOnClickPendingIntent(R.id.header, openApp(c, "today", 1000 + id));
        int[] n = todayCount(snap);
        boolean dk = s.lightText(isNight(c));
        v.setTextViewText(R.id.title, "Today");
        v.setTextViewText(R.id.sub, n[1] == 0 ? "" : n[0] == n[1] ? "All done" : n[0] + " of " + n[1]);
        textColor(c, v, R.id.title, s, false);
        textColor(c, v, R.id.sub, s, true);
        int px = Math.round(dp(c, 30));
        Bitmap b = Bitmap.createBitmap(px, px, Bitmap.Config.ARGB_8888);
        List<WidgetStore.Habit> hs = snap == null ? new ArrayList<>() : snap.activeOn(WidgetStore.today());
        drawWheel(new Canvas(b), px / 2f, px / 2f, px / 2f - dp(c, 2), dp(c, 4), hs, WidgetStore.today(), dk, dk);
        v.setImageViewBitmap(R.id.wheel, b);
    }

    /** Today's habits: a header and a scrolling list served by HabitListService. */
    static RemoteViews buildList(Context c, AppWidgetManager m, int id, Style s, WidgetStore.Snapshot snap) {
        RemoteViews v = new RemoteViews(c.getPackageName(), R.layout.w_list);
        applyFrame(c, v, s, false);
        listHeader(c, v, id, s, snap);
        Intent svc = new Intent(c, HabitListService.class);
        svc.putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, id);
        svc.setData(Uri.parse(svc.toUri(Intent.URI_INTENT_SCHEME)));
        v.setRemoteAdapter(R.id.list, svc);
        v.setEmptyView(R.id.list, R.id.empty);
        String empty = snap == null || snap.habits.isEmpty() ? "Open Habits to add your first habit"
                : snap.hide ? "Hidden for privacy. Tap to open Habits." : "No habits today";
        v.setTextViewText(R.id.empty, empty);
        textColor(c, v, R.id.empty, s, true);
        v.setOnClickPendingIntent(R.id.empty, openApp(c, "today", 1100 + id));
        v.setPendingIntentTemplate(R.id.list, cycleTemplate(c, id));
        return v;
    }

    /** Builds one list row. Shared by HabitListService and the style screen preview. */
    static RemoteViews listRow(Context c, Style s, WidgetStore.Habit h, String k) {
        boolean dk = s.lightText(isNight(c));
        RemoteViews row = new RemoteViews(c.getPackageName(), R.layout.w_list_row);
        row.setTextViewText(R.id.name, h.label());
        textColor(c, row, R.id.name, s, false);
        int st = h.streak();
        if (st > 1) {
            row.setViewVisibility(R.id.meta, View.VISIBLE);
            row.setTextViewText(R.id.meta, st + " days in a row");
            textColor(c, row, R.id.meta, s, true);
        } else row.setViewVisibility(R.id.meta, View.GONE);
        int col = dk ? h.colorDark : h.color;
        row.setImageViewBitmap(R.id.dot, dotBitmap(c, col));
        row.setImageViewBitmap(R.id.mark, markBitmap(c, h.status(k), col, dk));
        return row;
    }

    /** Fixed rows, for the live preview on the style screen (collections don't render there). */
    static RemoteViews buildListStatic(Context c, AppWidgetManager m, int id, Style s, WidgetStore.Snapshot snap) {
        RemoteViews v = new RemoteViews(c.getPackageName(), R.layout.w_list_static);
        applyFrame(c, v, s, false);
        listHeader(c, v, id, s, snap);
        v.removeAllViews(R.id.rows);
        if (snap == null || snap.hide) return v;
        String k = WidgetStore.today();
        int n = 0;
        for (WidgetStore.Habit h : snap.activeOn(k)) {
            if (n++ >= 3) break;
            v.addView(R.id.rows, listRow(c, s, h, k));
            RemoteViews gap = new RemoteViews(c.getPackageName(), R.layout.w_gap);
            v.addView(R.id.rows, gap);
        }
        return v;
    }

    /** A drawn widget: card plus one bitmap. */
    static RemoteViews canvas(Context c, Style s, Bitmap b, PendingIntent tap, boolean pill) {
        RemoteViews v = new RemoteViews(c.getPackageName(), R.layout.w_canvas);
        applyFrame(c, v, s, pill);
        v.setImageViewBitmap(R.id.image, b);
        v.setViewVisibility(R.id.empty, View.GONE);
        v.setOnClickPendingIntent(R.id.root, tap);
        return v;
    }

    static RemoteViews buildWheel(Context c, AppWidgetManager m, int id, Style s, WidgetStore.Snapshot snap, String type, int defW, int defH) {
        int[] size = sizeOr(m, id, defW, defH);
        boolean dk = s.lightText(isNight(c));
        Bitmap b = wheelCard(c, snap, size[0], size[1], dk, type.equals(TYPE_WEEK));
        boolean pill = type.equals(TYPE_PILL) && size[1] < 130;
        return canvas(c, s, b, openApp(c, type.equals(TYPE_WEEK) ? "month" : "today", 1200 + id), pill);
    }

    static RemoteViews buildStreak(Context c, AppWidgetManager m, int id, Style s, WidgetStore.Snapshot snap) {
        int[] size = sizeOr(m, id, 170, 170);
        boolean dk = s.lightText(isNight(c));
        return canvas(c, s, streakCard(c, snap, size[0], size[1], dk, s.header), openApp(c, "insights", 1300 + id), false);
    }

    static RemoteViews buildMonth(Context c, AppWidgetManager m, int id, Style s, WidgetStore.Snapshot snap) {
        int[] size = sizeOr(m, id, 260, 260);
        boolean dk = s.lightText(isNight(c));
        return canvas(c, s, monthCard(c, snap, size[0], size[1], dk, s.header), openApp(c, "calendar", 1500 + id), false);
    }

    static RemoteViews buildJournal(Context c, AppWidgetManager m, int id, Style s, WidgetStore.Snapshot snap) {
        RemoteViews v = new RemoteViews(c.getPackageName(), R.layout.w_journal);
        applyFrame(c, v, s, false);
        v.setViewVisibility(R.id.header, s.header ? View.VISIBLE : View.GONE);
        v.setOnClickPendingIntent(R.id.root, openApp(c, "journal", 1600 + id));
        v.setOnClickPendingIntent(R.id.btn, openApp(c, "write", 1700 + id));
        LocalDate now = LocalDate.now();
        int days = 0;
        if (snap != null) for (String d : snap.journalDates) if (d.startsWith(now.toString().substring(0, 7))) days++;
        v.setTextViewText(R.id.title, "Journal");
        v.setTextViewText(R.id.sub, days > 0 ? days + (days == 1 ? " day" : " days") + " this month" : "");
        textColor(c, v, R.id.title, s, false);
        textColor(c, v, R.id.sub, s, true);
        String today = now.toString();
        boolean wroteToday = snap != null && snap.journalDates.contains(today);
        String last = snap != null && snap.journalLocked ? "Locked. Open the journal with its PIN."
                : snap == null || snap.lastTitle.isEmpty() || snap.hide ? "What's on your mind today?"
                : (snap.lastDate.equals(today) ? "Today: " : "Last: ") + snap.lastTitle;
        v.setTextViewText(R.id.last, last);
        textColor(c, v, R.id.last, s, false);
        v.setTextViewText(R.id.btn, wroteToday ? "Write more" : "Write");
        boolean dk = s.lightText(isNight(c));
        v.setInt(R.id.btn, "setBackgroundResource", dk ? R.drawable.w_pill_hl : R.drawable.w_pill);
        v.setTextColor(R.id.btn, dk ? INK : 0xFFFFFFFF);
        return v;
    }

    // ------------------------------------------------------------ money

    static String rupees(long v) {
        return "\u20B9" + java.text.NumberFormat.getIntegerInstance(new Locale("en", "IN")).format(Math.abs(v));
    }

    /** Short rupees for tight spots: 950, 12.4k, 1.2L. */
    static String rupeesShort(long v) {
        long a = Math.abs(v);
        if (a >= 100000) return "\u20B9" + trim(a / 100000f) + "L";
        if (a >= 1000) return "\u20B9" + (a >= 10000 ? String.valueOf(Math.round(a / 1000f)) : trim(a / 1000f)) + "k";
        return "\u20B9" + a;
    }

    static String trim(float f) {
        String s = String.format(Locale.US, "%.1f", f);
        return s.endsWith(".0") ? s.substring(0, s.length() - 2) : s;
    }

    /** A green chip with a rupee sign, the Money tab's mark on widgets. */
    static void rupeeChip(Canvas cv, float cx, float cy, float r, int color) {
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        p.setColor(color);
        cv.drawCircle(cx, cy, r, p);
        Paint t = text(r * 1.25f, 0xFFFFFFFF, true);
        t.setTextAlign(Paint.Align.CENTER);
        cv.drawText("\u20B9", cx, cy + r * .44f, t);
    }

    /**
     * Money this month: what was spent (big), a bar of money paid out against income,
     * what's left and what was spent today. Wide widgets add the top categories.
     */
    static Bitmap moneyCard(Context c, WidgetStore.Snapshot snap, int wDp, int hDp, boolean dk, boolean header) {
        Bitmap b = bitmap(c, wDp, hDp);
        Canvas cv = new Canvas(b);
        float d = density(c), W = b.getWidth(), H = b.getHeight(), pad = 14 * d;
        int fg = dk ? LIGHT : INK, fg2 = dk ? LIGHT2 : INK2, green = dk ? GREEN : GREEN_L;
        WidgetStore.Money mo = snap == null ? null : snap.money;
        boolean hide = snap != null && snap.hide;
        float y = pad;
        if (header) {
            rupeeChip(cv, pad + 11 * d, y + 11 * d, 11 * d, green);
            Paint tp = text(15 * d, fg, true);
            cv.drawText("Money", pad + 30 * d, y + 16 * d, tp);
            if (mo != null) {
                Paint sp = text(13 * d, fg2, false);
                sp.setTextAlign(Paint.Align.RIGHT);
                cv.drawText(mo.name, W - pad, y + 16 * d, sp);
            }
            y += 32 * d;
        }
        if (mo == null || !mo.any) {
            cv.drawText("Open Money to add a spend", pad, y + 18 * d, text(13 * d, fg2, false));
            return b;
        }
        boolean wide = wDp >= 250 && !mo.cats.isEmpty();
        float colW = wide ? W * .52f - pad : W - pad * 2;
        float room = H - y - pad;
        float big = Math.min(32 * d, Math.min(room * .34f, colW / 5.2f));
        Paint bp = text(big, fg, true);
        cv.drawText(fit(bp, hide ? "\u20B9 \u2022\u2022\u2022\u2022" : rupees(mo.spent), colW), pad, y + big * .9f, bp);
        y += big * .9f;
        Paint lp = text(Math.min(12.5f * d, room * .13f), fg2, false);
        y += lp.getTextSize() * 1.35f;
        cv.drawText(fit(lp, "spent" + (header ? "" : " in " + mo.name) + (mo.card > 0 && !hide ? ", " + rupeesShort(mo.card) + " on card" : ""), colW), pad, y, lp);
        // bar: paid out of income
        y += 9 * d;
        float bh = 6 * d;
        Paint bar = new Paint(Paint.ANTI_ALIAS_FLAG);
        bar.setColor(dk ? 0x1FFFFFFF : 0x141B2559);
        cv.drawRoundRect(new RectF(pad, y, pad + colW, y + bh), bh / 2, bh / 2, bar);
        if (mo.income > 0) {
            float f = Math.min(1f, (float) mo.paid / mo.income);
            bar.setColor(mo.paid > mo.income ? RED : (dk ? BLUE : BLUE_L));
            if (f > 0) cv.drawRoundRect(new RectF(pad, y, pad + Math.max(bh, colW * f), y + bh), bh / 2, bh / 2, bar);
        }
        y += bh + 6 * d;
        // left over and today
        float rest = H - pad - y;
        if (rest > 12 * d) {
            Paint vp = text(Math.min(15 * d, rest * .5f), fg, true);
            float base = y + vp.getTextSize();
            String left = mo.income <= 0 ? "Add income" : hide ? "\u2022\u2022\u2022 left" : mo.left >= 0 ? rupeesShort(mo.left) + " left" : "Over by " + rupeesShort(mo.left);
            Paint lv = new Paint(vp);
            lv.setColor(mo.income > 0 && mo.left < 0 ? RED : mo.income > 0 ? green : fg2);
            cv.drawText(left, pad, base, lv);
            Paint tp = new Paint(vp);
            tp.setTextAlign(Paint.Align.RIGHT);
            String td = hide ? "Today" : rupeesShort(mo.today) + " today";
            if (lv.measureText(left) + tp.measureText(td) + 10 * d < colW) cv.drawText(td, pad + colW, base, tp);
        }
        if (!wide) return b;
        // top categories, each with its share of the month
        float x0 = W * .52f + 8 * d, x1 = W - pad, top = header ? pad + 32 * d : pad;
        int rows = Math.min(mo.cats.size(), Math.max(1, (int) ((H - top - pad) / (26 * d))));
        float rowH = (H - top - pad) / Math.max(rows, 3);
        long max = 1;
        for (WidgetStore.Cat ct : mo.cats) max = Math.max(max, ct.value);
        Paint np = text(Math.min(13 * d, rowH * .42f), fg, false);
        Paint ap = text(Math.min(13 * d, rowH * .42f), fg, true);
        ap.setTextAlign(Paint.Align.RIGHT);
        for (int i = 0; i < rows; i++) {
            WidgetStore.Cat ct = mo.cats.get(i);
            float ry = top + rowH * i, tb = ry + rowH * .45f;
            String amt = hide ? "" : rupeesShort(ct.value);
            float aw = ap.measureText(amt);
            cv.drawText(fit(np, ct.emoji + " " + ct.name, x1 - x0 - aw - 6 * d), x0, tb, np);
            cv.drawText(amt, x1, tb, ap);
            float by = ry + rowH * .64f, h2 = 3.5f * d;
            bar.setColor(dk ? 0x1AFFFFFF : 0x121B2559);
            cv.drawRoundRect(new RectF(x0, by, x1, by + h2), h2 / 2, h2 / 2, bar);
            bar.setColor(dk ? ct.colorDark : ct.color);
            cv.drawRoundRect(new RectF(x0, by, x0 + Math.max(h2, (x1 - x0) * ct.value / max), by + h2), h2 / 2, h2 / 2, bar);
        }
        return b;
    }

    /** Today at a glance: the habit wheel with how many are done, and what was spent today. */
    static Bitmap dayCard(Context c, WidgetStore.Snapshot snap, int wDp, int hDp, boolean dk) {
        Bitmap b = bitmap(c, wDp, hDp);
        Canvas cv = new Canvas(b);
        float d = density(c), W = b.getWidth(), H = b.getHeight(), pad = 14 * d;
        int fg = dk ? LIGHT : INK, fg2 = dk ? LIGHT2 : INK2, green = dk ? GREEN : GREEN_L;
        String k = WidgetStore.today();
        List<WidgetStore.Habit> hs = snap == null ? new ArrayList<>() : snap.activeOn(k);
        int[] n = todayCount(snap);
        WidgetStore.Money mo = snap == null ? null : snap.money;
        boolean hide = snap != null && snap.hide, side = W / H >= 1.7f;
        // two halves, side by side on wide widgets and stacked on tall ones
        float hw = side ? (W - pad * 2) / 2f : W - pad * 2, hh = side ? H - pad * 2 : (H - pad * 2) / 2f;
        float dia = Math.min(hh, hw * .42f);
        float cx = pad + dia / 2, cy = pad + hh / 2;
        drawWheel(cv, cx, cy, dia / 2, dia * .15f, hs, k, dk, dk);
        float tx = cx + dia / 2 + 10 * d, tw = hw - dia - 10 * d;
        Paint lp = text(Math.min(12.5f * d, hh * .2f), fg2, false);
        Paint vp = text(Math.min(24 * d, Math.min(hh * .36f, tw / 4.2f)), fg, true);
        cv.drawText("Habits", tx, cy - vp.getTextSize() * .25f, lp);
        cv.drawText(fit(vp, n[1] == 0 ? "None today" : n[0] == n[1] ? "All done" : n[0] + " of " + n[1], tw), tx, cy + vp.getTextSize() * .85f, vp);
        float mx = side ? pad + hw + 10 * d : pad, my = side ? pad : pad + hh;
        if (side) {
            Paint div = new Paint();
            div.setColor(dk ? 0x1FFFFFFF : 0x1A1B2559);
            cv.drawRect(pad + hw - .5f * d, pad + 6 * d, pad + hw + .5f * d, H - pad - 6 * d, div);
        }
        float mcy = my + hh / 2, cr = Math.min(dia * .3f, 14 * d);
        rupeeChip(cv, mx + cr, mcy, cr, green);
        float mtx = mx + cr * 2 + 10 * d, mtw = (side ? W - pad : W - pad) - mtx;
        cv.drawText("Spent today", mtx, mcy - vp.getTextSize() * .25f, lp);
        String v = mo == null ? "\u2013" : hide ? "\u20B9 \u2022\u2022\u2022" : rupees(mo.today);
        cv.drawText(fit(vp, v, mtw), mtx, mcy + vp.getTextSize() * .85f, vp);
        if (mo != null && mo.perDay > 0 && !hide && hh > 70 * d) {
            Paint sp = text(Math.min(12 * d, hh * .17f), green, false);
            cv.drawText(fit(sp, rupeesShort(mo.perDay) + " a day left", mtw), mtx, mcy + vp.getTextSize() * .85f + sp.getTextSize() * 1.5f, sp);
        }
        return b;
    }

    /**
     * The glass pill: a ring that fills as the month's money goes out, what was spent this
     * month with what's left under it, and today's spend on the right. The glass is drawn
     * here, so the card behind it is hidden; the transparency setting thins the glass.
     */
    static Bitmap spendCard(Context c, WidgetStore.Snapshot snap, int wDp, int hDp, boolean dk, int transparency) {
        Bitmap b = bitmap(c, wDp, hDp);
        Canvas cv = new Canvas(b);
        float d = density(c), W = b.getWidth(), H = b.getHeight();
        float r = Math.min(H / 2f, 40 * d);
        RectF pill = new RectF(d, d, W - d, H - d);
        float keep = (100 - transparency) / 100f;
        Paint g = new Paint(Paint.ANTI_ALIAS_FLAG);
        g.setColor(withAlpha(dk ? 0xFF161A26 : 0xFFFFFFFF, Math.round((dk ? 0x70 : 0xC0) * keep)));
        cv.drawRoundRect(pill, r, r, g);
        g.setShader(new android.graphics.LinearGradient(0, 0, 0, H, withAlpha(0xFFFFFFFF, Math.round(0x30 * keep)), withAlpha(0xFFFFFFFF, Math.round(0x08 * keep)), android.graphics.Shader.TileMode.CLAMP));
        cv.drawRoundRect(pill, r, r, g);
        g.setShader(null);
        g.setStyle(Paint.Style.STROKE);
        g.setStrokeWidth(d);
        g.setColor(withAlpha(0xFFFFFFFF, dk ? 0x50 : 0x90));
        cv.drawRoundRect(pill, r, r, g);

        int fg = dk ? 0xFFFFFFFF : INK, fg2 = dk ? 0xCCE6EAF5 : INK2;
        WidgetStore.Money mo = snap == null ? null : snap.money;
        boolean hide = snap != null && snap.hide;
        float inset = Math.max(10 * d, (H - Math.min(H * .66f, 64 * d)) / 2f);
        float x = Math.max(inset, r * .45f);
        // ring, when there is room for it
        if (W > 210 * d) {
            float dia = H - inset * 2, cx = x + dia / 2, cy = H / 2f, sw = dia * .11f;
            Paint ring = new Paint(Paint.ANTI_ALIAS_FLAG);
            ring.setStyle(Paint.Style.STROKE);
            ring.setStrokeWidth(sw);
            ring.setColor(withAlpha(fg, 0x38));
            RectF arc = new RectF(cx - dia / 2 + sw / 2, cy - dia / 2 + sw / 2, cx + dia / 2 - sw / 2, cy + dia / 2 - sw / 2);
            cv.drawOval(arc, ring);
            if (mo != null && mo.income > 0 && mo.paid > 0) {
                float f = Math.min(1f, (float) mo.paid / mo.income);
                ring.setColor(mo.paid > mo.income ? RED : fg);
                ring.setStrokeCap(Paint.Cap.ROUND);
                cv.drawArc(arc, -90, Math.max(4, 360 * f), false, ring);
            }
            Paint in = new Paint(Paint.ANTI_ALIAS_FLAG);
            in.setColor(withAlpha(dk ? 0xFF2F3650 : 0xFFE4E9F5, 0xE6));
            cv.drawCircle(cx, cy, dia / 2 - sw * 1.6f, in);
            Paint rs = text(dia * .26f, fg, true);
            rs.setTextAlign(Paint.Align.CENTER);
            cv.drawText("₹", cx, cy + rs.getTextSize() * .36f, rs);
            x += dia + 14 * d;
        }
        float right = W - Math.max(inset, r * .6f);
        if (mo == null || !mo.any) {
            Paint ep = text(Math.min(14 * d, H * .16f), fg, false);
            cv.drawText(fit(ep, "Open Money to add a spend", right - x), x, H / 2f + 5 * d, ep);
            return b;
        }
        // today, right-aligned
        Paint tl = text(Math.min(12.5f * d, H * .14f), fg2, false);
        tl.setTextAlign(Paint.Align.RIGHT);
        Paint tv = text(Math.min(22 * d, H * .25f), fg, true);
        tv.setTextAlign(Paint.Align.RIGHT);
        String today = hide ? "₹ •••" : rupees(mo.today);
        float tw = Math.max(tl.measureText("Today"), tv.measureText(today));
        float block = tl.getTextSize() + 4 * d + tv.getTextSize();
        float ty = (H - block) / 2f;
        cv.drawText("Today", right, ty + tl.getTextSize(), tl);
        cv.drawText(today, right, ty + block, tv);
        // spent and left
        float colW = right - tw - 12 * d - x;
        Paint bp = text(Math.min(28 * d, Math.min(H * .3f, colW / 4.6f)), fg, true);
        Paint lp = text(Math.min(13 * d, H * .145f), fg2, false);
        String left = mo.income <= 0 ? "spent this month"
                : hide ? "••• left this month"
                : mo.left >= 0 ? rupees(mo.left) + " left this month" : "Over by " + rupees(mo.left);
        if (lp.measureText(left) > colW && mo.income > 0 && !hide) left = mo.left >= 0 ? rupeesShort(mo.left) + " left" : "Over by " + rupeesShort(mo.left);
        float sblock = bp.getTextSize() * .92f + 6 * d + lp.getTextSize();
        float sy = (H - sblock) / 2f;
        cv.drawText(fit(bp, hide ? "₹ ••••" : rupees(mo.spent), colW), x, sy + bp.getTextSize() * .92f, bp);
        if (mo.income > 0 && mo.left < 0) lp.setColor(RED);
        cv.drawText(fit(lp, left, colW), x, sy + sblock, lp);
        return b;
    }

    // ------------------------------------------------------------ drawing helpers

    static Paint text(float size, int color, boolean bold) {
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        p.setTextSize(size);
        p.setColor(color);
        p.setTypeface(Typeface.create("sans-serif", bold ? Typeface.BOLD : Typeface.NORMAL));
        return p;
    }

    static String fit(Paint p, String s, float maxW) {
        if (p.measureText(s) <= maxW) return s;
        while (s.length() > 1 && p.measureText(s + "…") > maxW) s = s.substring(0, s.length() - 1);
        return s + "…";
    }

    static int withAlpha(int color, int alpha) {
        return (color & 0x00FFFFFF) | (alpha << 24);
    }

    /**
     * The habit wheel: one continuous ring. Each habit done today adds its share of the
     * ring in that habit's colour, one after another from the top, so the colours run in
     * a single line. The rest of the ring is a dim track.
     */
    static void drawWheel(Canvas cv, float cx, float cy, float r, float stroke, List<WidgetStore.Habit> hs, String k, boolean dk, boolean ignored) {
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth(stroke);
        float rr = r - stroke / 2f;
        RectF box = new RectF(cx - rr, cy - rr, cx + rr, cy + rr);
        p.setColor(dk ? 0x1FFFFFFF : 0x141B2559);
        cv.drawArc(box, 0, 360, false, p);
        int n = hs.size();
        if (n == 0) return;
        List<Integer> done = new ArrayList<>();
        for (WidgetStore.Habit h : hs) {
            Integer st = h.status(k);
            if (st != null && st == 1) done.add(dk ? h.colorDark : h.color);
        }
        if (done.isEmpty()) return;
        float seg = 360f / n, start = -90;
        p.setStrokeCap(Paint.Cap.BUTT);
        for (int i = 0; i < done.size(); i++) {
            p.setColor(done.get(i));
            // a hair of overlap so neighbouring colours meet without a seam
            cv.drawArc(box, start + seg * i, seg + (i < done.size() - 1 ? .6f : 0), false, p);
        }
        if (done.size() < n) {
            // rounded ends on the coloured run, like an activity ring
            Paint cap = new Paint(Paint.ANTI_ALIAS_FLAG);
            double a0 = Math.toRadians(start), a1 = Math.toRadians(start + seg * done.size());
            cap.setColor(done.get(0));
            cv.drawCircle(cx + rr * (float) Math.cos(a0), cy + rr * (float) Math.sin(a0), stroke / 2f, cap);
            cap.setColor(done.get(done.size() - 1));
            cv.drawCircle(cx + rr * (float) Math.cos(a1), cy + rr * (float) Math.sin(a1), stroke / 2f, cap);
        }
    }

    /** A filled circle chip with a white glyph: 0 check, 1 flame, 2 bars. */
    static void chip(Canvas cv, float cx, float cy, float r, int color, int glyph) {
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        p.setColor(color);
        cv.drawCircle(cx, cy, r, p);
        p.setColor(0xFFFFFFFF);
        float s = r * 2, x = cx - r, y = cy - r;
        if (glyph == 0) {
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeWidth(s * .12f);
            p.setStrokeCap(Paint.Cap.ROUND);
            p.setStrokeJoin(Paint.Join.ROUND);
            Path t = new Path();
            t.moveTo(x + s * .3f, y + s * .52f);
            t.lineTo(x + s * .44f, y + s * .66f);
            t.lineTo(x + s * .71f, y + s * .36f);
            cv.drawPath(t, p);
        } else if (glyph == 1) {
            Path f = new Path();
            f.moveTo(x + s * .52f, y + s * .2f);
            f.cubicTo(x + s * .72f, y + s * .38f, x + s * .76f, y + s * .52f, x + s * .74f, y + s * .62f);
            f.cubicTo(x + s * .71f, y + s * .76f, x + s * .61f, y + s * .82f, x + s * .5f, y + s * .82f);
            f.cubicTo(x + s * .38f, y + s * .82f, x + s * .27f, y + s * .74f, x + s * .27f, y + s * .6f);
            f.cubicTo(x + s * .27f, y + s * .5f, x + s * .34f, y + s * .44f, x + s * .38f, y + s * .4f);
            f.cubicTo(x + s * .4f, y + s * .48f, x + s * .44f, y + s * .5f, x + s * .46f, y + s * .5f);
            f.cubicTo(x + s * .44f, y + s * .38f, x + s * .47f, y + s * .28f, x + s * .52f, y + s * .2f);
            f.close();
            cv.drawPath(f, p);
        } else {
            float bw = s * .11f;
            float[] hts = {.22f, .36f, .28f};
            for (int i = 0; i < 3; i++) {
                float bx = x + s * (.3f + i * .17f), by = y + s * .7f;
                cv.drawRoundRect(new RectF(bx, by - s * hts[i], bx + bw, by), bw / 2, bw / 2, p);
            }
        }
    }

    /** Best current streak among today's habits. */
    static int bestStreak(WidgetStore.Snapshot snap) {
        int best = 0;
        if (snap == null) return 0;
        for (WidgetStore.Habit h : snap.activeOn(WidgetStore.today())) best = Math.max(best, h.streak());
        return best;
    }

    /** Share of habit-days done over the last 7 days, or -1 when there were none. */
    static int weekPct(WidgetStore.Snapshot snap) {
        if (snap == null) return -1;
        LocalDate now = LocalDate.now();
        int n = 0, d = 0;
        for (int i = 0; i < 7; i++) {
            String k = now.minusDays(i).toString();
            for (WidgetStore.Habit h : snap.habits) {
                if (!h.active(k)) continue;
                n++;
                Integer st = h.status(k);
                if (st != null && st == 1) d++;
            }
        }
        return n == 0 ? -1 : Math.round(100f * d / n);
    }

    static float density(Context c) {
        return c.getResources().getDisplayMetrics().density;
    }

    static Bitmap bitmap(Context c, int wDp, int hDp) {
        float d = density(c);
        return Bitmap.createBitmap(Math.max(40, Math.round(wDp * d)), Math.max(40, Math.round(hDp * d)), Bitmap.Config.ARGB_8888);
    }

    /**
     * Wheel card, laid out by size like Samsung Health's daily activity widget:
     * 2x1 pill (wheel and three numbers side by side), 2x2 (wheel above numbers),
     * 4x2 (wheel, numbers with their goals, and a week row of small wheels).
     */
    static Bitmap wheelCard(Context c, WidgetStore.Snapshot snap, int wDp, int hDp, boolean dk, boolean weekRow) {
        Bitmap b = bitmap(c, wDp, hDp);
        Canvas cv = new Canvas(b);
        float d = density(c), W = b.getWidth(), H = b.getHeight();
        int fg = dk ? LIGHT : INK, fg2 = dk ? LIGHT2 : INK2;
        int green = dk ? GREEN : GREEN_L, orange = dk ? ORANGE : ORANGE_L, blue = dk ? BLUE : BLUE_L;
        String k = WidgetStore.today();
        List<WidgetStore.Habit> hs = snap == null ? new ArrayList<>() : snap.activeOn(k);
        int[] n = todayCount(snap);
        int best = bestStreak(snap), week = weekPct(snap);
        String[] vals = {n[1] == 0 ? "–" : String.valueOf(n[0]), String.valueOf(best), week < 0 ? "–" : week + "%"};
        String[] units = {n[1] == 0 ? " habits yet" : " /" + n[1] + " done", best == 1 ? " day streak" : " day streak", " this week"};
        int[] chips = {green, orange, blue};

        if (hDp < 120) {
            // 2x1 pill
            float pad = 12 * d, dia = Math.min(H - pad * 2, W * .42f);
            float cx = pad + 4 * d + dia / 2, cy = H / 2;
            drawWheel(cv, cx, cy, dia / 2, dia * .15f, hs, k, dk, dk);
            float x = cx + dia / 2 + 12 * d;
            float rowH = Math.min((H - pad * 1.6f) / 3f, 26 * d), top = cy - rowH * 1.5f;
            float cr = Math.min(rowH * .38f, 9 * d);
            Paint tp = text(Math.min(rowH * .62f, 16 * d), fg, true);
            for (int i = 0; i < 3; i++) {
                float ry = top + rowH * i + rowH / 2;
                chip(cv, x + cr, ry, cr, chips[i], i);
                String v = i == 0 && n[1] > 0 ? n[0] + "/" + n[1] : vals[i];
                cv.drawText(fit(tp, v, W - x - 2 * cr - 18 * d), x + cr * 2 + 6 * d, ry + tp.getTextSize() * .36f, tp);
            }
            return b;
        }
        if (wDp < 230) {
            // 2x2: wheel on top, numbers below
            float pad = 14 * d;
            float rowH = Math.min(26 * d, (H - pad * 2) * .16f);
            float listH = rowH * 3;
            float dia = Math.min(W - pad * 2, H - pad * 2 - listH - 8 * d);
            float cx = W / 2, cy = pad + dia / 2;
            drawWheel(cv, cx, cy, dia / 2, dia * .13f, hs, k, dk, dk);
            centerMark(cv, cx, cy, dia, n, dk, d);
            float cr = Math.min(rowH * .4f, 11 * d);
            Paint tp = text(Math.min(rowH * .66f, 18 * d), fg, true);
            float blockW = cr * 2 + 8 * d + tp.measureText("00/00");
            float x = Math.max(pad, cx - blockW / 2), top = cy + dia / 2 + 8 * d;
            for (int i = 0; i < 3; i++) {
                float ry = top + rowH * i + rowH / 2;
                chip(cv, x + cr, ry, cr, chips[i], i);
                String v = i == 0 && n[1] > 0 ? n[0] + "/" + n[1] : vals[i];
                cv.drawText(fit(tp, v, W - x - cr * 2 - 12 * d), x + cr * 2 + 8 * d, ry + tp.getTextSize() * .36f, tp);
            }
            return b;
        }
        // 4x2 and larger
        float pad = 16 * d;
        boolean showWeek = (weekRow || hDp >= 170) && hDp >= 140;
        float weekH = showWeek ? Math.min(64 * d, H * .36f) : 0;
        float topH = H - pad * 2 - weekH;
        float dia = Math.min(topH, W * .36f);
        float cx = pad + (W * .4f - pad) / 2, cy = pad + topH / 2;
        drawWheel(cv, cx, cy, dia / 2, dia * .13f, hs, k, dk, dk);
        centerMark(cv, cx, cy, dia, n, dk, d);
        float x = W * .44f;
        float rowH = Math.min(topH / 3f, 34 * d);
        float top = cy - rowH * 1.5f;
        float cr = Math.min(rowH * .36f, 12 * d);
        Paint vp = text(Math.min(rowH * .62f, 21 * d), fg, true);
        Paint up = text(Math.min(rowH * .44f, 14 * d), fg2, false);
        for (int i = 0; i < 3; i++) {
            float ry = top + rowH * i + rowH / 2;
            chip(cv, x + cr, ry, cr, chips[i], i);
            float tx = x + cr * 2 + 8 * d, base = ry + vp.getTextSize() * .36f;
            cv.drawText(vals[i], tx, base, vp);
            float ux = tx + vp.measureText(vals[i]);
            cv.drawText(fit(up, units[i], W - pad - ux), ux, base, up);
        }
        if (showWeek) drawWeekRow(c, cv, snap, pad, H - pad - weekH + 4 * d, W - pad * 2, weekH - 4 * d, dk);
        return b;
    }

    /** A tick in the middle of the wheel, bright green once everything is done. */
    static void centerMark(Canvas cv, float cx, float cy, float dia, int[] n, boolean dk, float d) {
        if (dia < 64 * d) return; // only on big wheels
        boolean all = n[1] > 0 && n[0] == n[1];
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeCap(Paint.Cap.ROUND);
        p.setStrokeJoin(Paint.Join.ROUND);
        p.setStrokeWidth(dia * .055f);
        p.setColor(all ? (dk ? GREEN : GREEN_L) : (dk ? 0x40FFFFFF : 0x331B2559));
        float s = dia * .34f, x = cx - s / 2, y = cy - s / 2;
        Path t = new Path();
        t.moveTo(x + s * .12f, y + s * .52f);
        t.quadTo(x + s * .26f, y + s * .62f, x + s * .4f, y + s * .82f);
        t.quadTo(x + s * .58f, y + s * .42f, x + s * .9f, y + s * .16f);
        cv.drawPath(t, p);
    }

    /** Week row: day letters over small wheels for the current week. Sunday in red, like Samsung's calendar. */
    static void drawWeekRow(Context c, Canvas cv, WidgetStore.Snapshot snap, float x0, float y0, float w, float h, boolean dk) {
        float d = density(c);
        LocalDate now = LocalDate.now();
        int ws = snap == null ? 1 : snap.weekStart; // 1 Monday, 0 Sunday
        int dow = now.getDayOfWeek().getValue() % 7; // Sunday 0
        LocalDate first = now.minusDays((dow - ws + 7) % 7);
        float col = w / 7f;
        float letterH = 16 * d;
        float dia = Math.min(col * .72f, h - letterH - 4 * d);
        Paint lp = text(Math.min(13 * d, letterH * .8f), dk ? LIGHT2 : INK2, false);
        lp.setTextAlign(Paint.Align.CENTER);
        for (int i = 0; i < 7; i++) {
            LocalDate day = first.plusDays(i);
            float cx = x0 + col * i + col / 2;
            boolean today = day.equals(now);
            Paint p = new Paint(lp);
            if (day.getDayOfWeek() == DayOfWeek.SUNDAY) p.setColor(SUNDAY);
            if (today) { p.setTypeface(Typeface.create("sans-serif", Typeface.BOLD)); if (day.getDayOfWeek() != DayOfWeek.SUNDAY) p.setColor(dk ? LIGHT : INK); }
            cv.drawText(day.getDayOfWeek().getDisplayName(TextStyle.NARROW, Locale.getDefault()), cx, y0 + letterH * .8f, p);
            float cy = y0 + letterH + 4 * d + dia / 2;
            String k = day.toString();
            if (day.isAfter(now) || snap == null) {
                Paint e = new Paint(Paint.ANTI_ALIAS_FLAG);
                e.setStyle(Paint.Style.STROKE);
                e.setStrokeWidth(dia * .18f);
                e.setColor(dk ? 0x14FFFFFF : 0x0F1B2559);
                cv.drawCircle(cx, cy, dia / 2 - dia * .09f, e);
            } else {
                drawWheel(cv, cx, cy, dia / 2, dia * .2f, snap.activeOn(k), k, dk, dk);
            }
            if (today) {
                Paint dot = new Paint(Paint.ANTI_ALIAS_FLAG);
                dot.setColor(dk ? LIGHT : INK);
                cv.drawCircle(cx, cy, 2.2f * d, dot);
            }
        }
    }

    /** Streaks: colour dot, name, a bar for the streak's length, and the number. */
    static Bitmap streakCard(Context c, WidgetStore.Snapshot snap, int wDp, int hDp, boolean dk, boolean header) {
        Bitmap b = bitmap(c, wDp, hDp);
        Canvas cv = new Canvas(b);
        float d = density(c), W = b.getWidth(), H = b.getHeight(), pad = 14 * d;
        int fg = dk ? LIGHT : INK, fg2 = dk ? LIGHT2 : INK2;
        float y = pad;
        if (header) {
            chip(cv, pad + 11 * d, y + 11 * d, 11 * d, dk ? ORANGE : ORANGE_L, 1);
            Paint tp = text(15 * d, fg, true);
            cv.drawText("Streaks", pad + 30 * d, y + 16 * d, tp);
            y += 32 * d;
        }
        if (snap == null || snap.habits.isEmpty()) {
            Paint ep = text(13 * d, fg2, false);
            cv.drawText("No habits yet", pad, y + 18 * d, ep);
            return b;
        }
        List<WidgetStore.Habit> hs = new ArrayList<>(snap.activeOn(WidgetStore.today()));
        hs.sort((a, bb) -> bb.streak() - a.streak());
        int max = 1;
        for (WidgetStore.Habit h : hs) max = Math.max(max, h.streak());
        float rowH = 36 * d;
        int rows = Math.max(1, Math.min(hs.size(), (int) ((H - y - pad * .6f) / rowH)));
        rowH = Math.min(44 * d, (H - y - pad * .6f) / rows);
        Paint np = text(Math.min(14 * d, rowH * .4f), fg, false);
        Paint vp = text(Math.min(16 * d, rowH * .46f), fg, true);
        vp.setTextAlign(Paint.Align.RIGHT);
        Paint bar = new Paint(Paint.ANTI_ALIAS_FLAG);
        for (int i = 0; i < rows; i++) {
            WidgetStore.Habit h = hs.get(i);
            int col = dk ? h.colorDark : h.color, st = h.streak();
            float ry = y + rowH * i;
            String v = String.valueOf(st);
            float vw = vp.measureText("000");
            bar.setColor(col);
            cv.drawCircle(pad + 5 * d, ry + rowH * .36f, 5 * d, bar);
            String name = snap.hide ? "Habit " + (i + 1) : h.label();
            cv.drawText(fit(np, name, W - pad * 2 - 20 * d - vw), pad + 16 * d, ry + rowH * .36f + np.getTextSize() * .36f, np);
            cv.drawText(v, W - pad, ry + rowH * .36f + vp.getTextSize() * .36f, vp);
            float bx = pad + 16 * d, bw = W - pad * 2 - 16 * d - vw - 6 * d, by = ry + rowH * .72f, bh = 4 * d;
            bar.setColor(dk ? 0x1AFFFFFF : 0x121B2559);
            cv.drawRoundRect(new RectF(bx, by, bx + bw, by + bh), bh / 2, bh / 2, bar);
            if (st > 0) {
                bar.setColor(col);
                cv.drawRoundRect(new RectF(bx, by, bx + Math.max(bh, bw * st / max), by + bh), bh / 2, bh / 2, bar);
            }
        }
        return b;
    }

    /** Month: a small progress ring per day, filled by how much was done. */
    static Bitmap monthCard(Context c, WidgetStore.Snapshot snap, int wDp, int hDp, boolean dk, boolean header) {
        Bitmap b = bitmap(c, wDp, hDp);
        Canvas cv = new Canvas(b);
        float d = density(c), W = b.getWidth(), H = b.getHeight(), pad = 14 * d;
        int fg = dk ? LIGHT : INK, fg2 = dk ? LIGHT2 : INK2, green = dk ? GREEN : GREEN_L;
        LocalDate now = LocalDate.now(), first = now.withDayOfMonth(1);
        float y = pad;
        if (header) {
            Paint tp = text(15 * d, fg, true);
            cv.drawText(now.getMonth().getDisplayName(TextStyle.FULL, Locale.getDefault()), pad, y + 14 * d, tp);
            if (snap != null) {
                int dd = 0, nn = 0;
                for (LocalDate x = first; !x.isAfter(now); x = x.plusDays(1)) for (WidgetStore.Habit h : snap.habits) {
                    if (!h.active(x.toString())) continue;
                    nn++;
                    Integer st = h.status(x.toString());
                    if (st != null && st == 1) dd++;
                }
                if (nn > 0) {
                    Paint sp = text(13 * d, fg2, false);
                    sp.setTextAlign(Paint.Align.RIGHT);
                    cv.drawText(Math.round(100f * dd / nn) + "% done", W - pad, y + 14 * d, sp);
                }
            }
            y += 26 * d;
        }
        int ws = snap == null ? 1 : snap.weekStart;
        int lead = ((first.getDayOfWeek().getValue() % 7) - ws + 7) % 7;
        int days = now.lengthOfMonth(), weeks = (lead + days + 6) / 7;
        float letterH = 14 * d;
        float colW = (W - pad * 2) / 7f, rowH = (H - y - pad * .7f - letterH) / weeks;
        float dia = Math.min(colW, rowH) * .86f;
        Paint lp = text(10.5f * d, fg2, false);
        lp.setTextAlign(Paint.Align.CENTER);
        for (int i = 0; i < 7; i++) {
            int di = (i + ws) % 7;
            DayOfWeek dw = DayOfWeek.of(di == 0 ? 7 : di);
            Paint p = lp;
            if (dw == DayOfWeek.SUNDAY) { p = new Paint(lp); p.setColor(SUNDAY); }
            cv.drawText(dw.getDisplayName(TextStyle.NARROW, Locale.getDefault()), pad + colW * i + colW / 2, y + 10 * d, p);
        }
        y += letterH;
        Paint ring = new Paint(Paint.ANTI_ALIAS_FLAG);
        ring.setStyle(Paint.Style.STROKE);
        float sw = Math.max(2 * d, dia * .13f);
        ring.setStrokeWidth(sw);
        ring.setStrokeCap(Paint.Cap.ROUND);
        Paint num = text(Math.min(11.5f * d, dia * .36f), fg, false);
        num.setTextAlign(Paint.Align.CENTER);
        Paint jd = new Paint(Paint.ANTI_ALIAS_FLAG);
        jd.setColor(HIGHLIGHT);
        for (int i = 0; i < days; i++) {
            int pos = lead + i;
            float cx = pad + colW * (pos % 7) + colW / 2, cy = y + rowH * (pos / 7) + rowH / 2;
            LocalDate day = first.plusDays(i);
            String k = day.toString();
            boolean future = day.isAfter(now), today = day.equals(now);
            float rr = dia / 2 - sw / 2;
            RectF box = new RectF(cx - rr, cy - rr, cx + rr, cy + rr);
            if (!future) {
                ring.setColor(dk ? 0x1AFFFFFF : 0x121B2559);
                cv.drawArc(box, 0, 360, false, ring);
                float r = snap == null ? -1 : snap.dayRate(k);
                if (r > 0) {
                    ring.setColor(green);
                    cv.drawArc(box, -90, Math.max(4, 360 * r), false, ring);
                }
            }
            Paint np = num;
            if (future) { np = new Paint(num); np.setColor(dk ? 0x59FFFFFF : 0x591B2559); }
            if (today) { np = new Paint(num); np.setTypeface(Typeface.create("sans-serif", Typeface.BOLD)); }
            if (dia > 16 * d) cv.drawText(String.valueOf(i + 1), cx, cy + np.getTextSize() * .36f, np);
            if (today) {
                Paint t = new Paint(Paint.ANTI_ALIAS_FLAG);
                t.setStyle(Paint.Style.STROKE);
                t.setStrokeWidth(1.5f * d);
                t.setColor(dk ? LIGHT : INK);
                cv.drawCircle(cx, cy, dia / 2 + 2 * d, t);
            }
            if (snap != null && snap.journalDates.contains(k)) cv.drawCircle(cx + dia * .4f, cy - dia * .4f, 2.6f * d, jd);
        }
        return b;
    }

    static Bitmap dotBitmap(Context c, int color) {
        int px = Math.round(dp(c, 10));
        Bitmap b = Bitmap.createBitmap(px, px, Bitmap.Config.ARGB_8888);
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        p.setColor(color);
        new Canvas(b).drawCircle(px / 2f, px / 2f, px / 2f, p);
        return b;
    }

    /** Round toggle: done = filled habit colour with a tick, missed = red slash, open = ring in the habit colour. */
    static Bitmap markBitmap(Context c, Integer status, int color, boolean dk) {
        int px = Math.round(dp(c, 28));
        Bitmap b = Bitmap.createBitmap(px, px, Bitmap.Config.ARGB_8888);
        Canvas cv = new Canvas(b);
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        float cx = px / 2f, r = px / 2f - dp(c, 2);
        if (status != null && status == 1) {
            p.setColor(color);
            cv.drawCircle(cx, cx, r, p);
            p.setColor(0xFFFFFFFF);
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeWidth(dp(c, 2.6f));
            p.setStrokeCap(Paint.Cap.ROUND);
            p.setStrokeJoin(Paint.Join.ROUND);
            Path t = new Path();
            t.moveTo(px * .3f, px * .52f);
            t.lineTo(px * .44f, px * .66f);
            t.lineTo(px * .71f, px * .36f);
            cv.drawPath(t, p);
        } else if (status != null) {
            p.setColor(withAlpha(RED, 0x33));
            cv.drawCircle(cx, cx, r, p);
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeWidth(dp(c, 2.6f));
            p.setStrokeCap(Paint.Cap.ROUND);
            p.setColor(RED);
            cv.drawLine(px * .36f, px * .64f, px * .64f, px * .36f, p);
        } else {
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeWidth(dp(c, 2.2f));
            p.setColor(withAlpha(color, dk ? 0xB3 : 0x99));
            cv.drawCircle(cx, cx, r - dp(c, 1), p);
        }
        return b;
    }
}
