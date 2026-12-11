package com.manoz.habits.widget;

import android.content.Context;
import android.content.SharedPreferences;

import org.json.JSONArray;
import org.json.JSONObject;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;

/**
 * The data the widgets show. The web app pushes a snapshot (habits, recent days,
 * journal dates) whenever it saves; widgets read it from SharedPreferences.
 * A tick made on a widget is written into the snapshot straight away and queued,
 * so the app applies it to its own data the next time it opens.
 */
public final class WidgetStore {
    private static final String PREFS = "widgets";
    private static final String K_SNAPSHOT = "snapshot";
    private static final String K_QUEUE = "queue";

    private WidgetStore() {}

    public static SharedPreferences prefs(Context c) {
        return c.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }

    /** Called from the app with a fresh snapshot. Re-applies ticks the app hasn't picked up yet. */
    public static synchronized void saveSnapshot(Context c, String json) {
        try {
            JSONObject snap = new JSONObject(json);
            JSONArray q = queue(c);
            for (int i = 0; i < q.length(); i++) {
                JSONObject m = q.getJSONObject(i);
                applyMark(snap, m.getString("h"), m.getString("k"), m.has("v") && !m.isNull("v") ? m.getInt("v") : null);
            }
            prefs(c).edit().putString(K_SNAPSHOT, snap.toString()).apply();
        } catch (Exception ignored) {
        }
    }

    /** Returns the queued widget ticks as JSON and clears the queue. */
    public static synchronized String takeQueue(Context c) {
        String s = prefs(c).getString(K_QUEUE, "[]");
        prefs(c).edit().putString(K_QUEUE, "[]").apply();
        return s;
    }

    private static JSONArray queue(Context c) {
        try {
            return new JSONArray(prefs(c).getString(K_QUEUE, "[]"));
        } catch (Exception e) {
            return new JSONArray();
        }
    }

    /** Cycles a habit's mark for today: blank, done, missed, blank. */
    public static synchronized void cycleToday(Context c, String habitId) {
        Snapshot s = load(c);
        if (s == null) return;
        Habit h = s.find(habitId);
        if (h == null) return;
        String k = today();
        Integer cur = h.status(k);
        Integer next = cur == null ? Integer.valueOf(1) : cur == 1 ? Integer.valueOf(0) : null;
        try {
            JSONObject snap = new JSONObject(prefs(c).getString(K_SNAPSHOT, "{}"));
            applyMark(snap, habitId, k, next);
            JSONArray q = queue(c);
            JSONObject m = new JSONObject().put("h", habitId).put("k", k);
            m.put("v", next == null ? JSONObject.NULL : next);
            q.put(m);
            prefs(c).edit().putString(K_SNAPSHOT, snap.toString()).putString(K_QUEUE, q.toString()).apply();
        } catch (Exception ignored) {
        }
    }

    private static void applyMark(JSONObject snap, String habitId, String k, Integer v) throws Exception {
        JSONArray hs = snap.optJSONArray("habits");
        if (hs == null) return;
        for (int i = 0; i < hs.length(); i++) {
            JSONObject h = hs.getJSONObject(i);
            if (!habitId.equals(h.optString("id"))) continue;
            JSONObject log = h.optJSONObject("log");
            if (log == null) { log = new JSONObject(); h.put("log", log); }
            if (v == null) log.remove(k); else log.put(k, v);
        }
    }

    public static String today() {
        return LocalDate.now().toString();
    }

    public static Snapshot load(Context c) {
        String s = prefs(c).getString(K_SNAPSHOT, null);
        if (s == null) return null;
        try {
            return new Snapshot(new JSONObject(s));
        } catch (Exception e) {
            return null;
        }
    }

    // ------------------------------------------------------------------

    public static final class Snapshot {
        public final List<Habit> habits = new ArrayList<>();
        public final boolean hide;
        public final int weekStart;
        public final List<String> journalDates = new ArrayList<>();
        public final String lastTitle, lastDate;
        public final boolean journalLocked;
        /** This month's money, from the Money tab. Null before the app has sent any. */
        public final Money money;

        Snapshot(JSONObject o) throws Exception {
            hide = o.optBoolean("hide", false);
            weekStart = o.optInt("weekStart", 1);
            JSONArray hs = o.optJSONArray("habits");
            if (hs != null) for (int i = 0; i < hs.length(); i++) habits.add(new Habit(hs.getJSONObject(i)));
            JSONObject mo = o.optJSONObject("money");
            money = mo == null ? null : new Money(mo);
            JSONObject j = o.optJSONObject("journal");
            journalLocked = j != null && j.optBoolean("locked", false);
            if (j != null) {
                JSONArray d = j.optJSONArray("dates");
                if (d != null) for (int i = 0; i < d.length(); i++) journalDates.add(d.getString(i));
                lastTitle = j.optString("lastTitle", "");
                lastDate = j.optString("lastDate", "");
            } else {
                lastTitle = "";
                lastDate = "";
            }
        }

        public Habit find(String id) {
            for (Habit h : habits) if (h.id.equals(id)) return h;
            return null;
        }

        public List<Habit> activeOn(String k) {
            List<Habit> out = new ArrayList<>();
            for (Habit h : habits) if (h.active(k)) out.add(h);
            return out;
        }

        /** Share of active habits marked done that day, or -1 when none were active. */
        public float dayRate(String k) {
            int n = 0, d = 0;
            for (Habit h : habits) {
                if (!h.active(k)) continue;
                n++;
                Integer s = h.status(k);
                if (s != null && s == 1) d++;
            }
            return n == 0 ? -1f : (float) d / n;
        }
    }

    public static final class Money {
        public final String name;
        public final long spent, paid, card, income, left, today, perDay;
        public final int todayN;
        public final boolean any;
        public final List<Cat> cats = new ArrayList<>();

        Money(JSONObject o) throws Exception {
            name = o.optString("name", "");
            spent = o.optLong("spent"); paid = o.optLong("paid"); card = o.optLong("card"); income = o.optLong("income");
            left = o.optLong("left"); today = o.optLong("today"); perDay = o.optLong("perDay");
            todayN = o.optInt("todayN"); any = o.optBoolean("any", false);
            JSONArray cs = o.optJSONArray("cats");
            if (cs != null) for (int i = 0; i < cs.length(); i++) cats.add(new Cat(cs.getJSONObject(i)));
        }
    }

    public static final class Cat {
        public final String name, emoji;
        public final long value;
        public final int color, colorDark;

        Cat(JSONObject o) {
            name = o.optString("n"); emoji = o.optString("e", "");
            value = o.optLong("v");
            color = Habit.parse(o.optString("c", "#257de0"));
            colorDark = Habit.parse(o.optString("cd", "#338ced"));
        }
    }

    public static final class Habit {
        public final String id, name, emoji, start, end;
        public final int color, colorDark;
        private final JSONObject log;

        Habit(JSONObject o) {
            id = o.optString("id");
            name = o.optString("name");
            emoji = o.optString("emoji", "");
            start = o.optString("start", "1970-01-01");
            end = o.isNull("end") ? "" : o.optString("end", "");
            color = parse(o.optString("c", "#257de0"));
            colorDark = parse(o.optString("cd", "#338ced"));
            JSONObject l = o.optJSONObject("log");
            log = l == null ? new JSONObject() : l;
        }

        static int parse(String hex) {
            try {
                return android.graphics.Color.parseColor(hex);
            } catch (Exception e) {
                return 0xFF257DE0;
            }
        }

        public boolean active(String k) {
            return k.compareTo(start) >= 0 && (end.isEmpty() || k.compareTo(end) <= 0);
        }

        /** 1 done, 0 missed, null not marked. */
        public Integer status(String k) {
            if (!log.has(k)) return null;
            int v = log.optInt(k, -1);
            return v == 1 || v == 0 ? Integer.valueOf(v) : null;
        }

        /** Days in a row marked done, ending today (or yesterday while today is still open). */
        public int streak() {
            LocalDate d = LocalDate.now();
            Integer t = status(d.toString());
            if (t == null || t != 1) d = d.minusDays(1);
            int n = 0;
            while (active(d.toString())) {
                Integer s = status(d.toString());
                if (s == null || s != 1) break;
                n++;
                d = d.minusDays(1);
            }
            return n;
        }

        public String label() {
            return emoji.isEmpty() ? name : emoji + "  " + name;
        }
    }
}
