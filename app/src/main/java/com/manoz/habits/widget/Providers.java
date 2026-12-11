package com.manoz.habits.widget;

import android.appwidget.AppWidgetManager;
import android.appwidget.AppWidgetProvider;
import android.content.Context;
import android.content.Intent;
import android.os.Bundle;

/** One provider per widget in the widget picker. They all share the same logic. */
public final class Providers {
    private Providers() {}

    public abstract static class Base extends AppWidgetProvider {
        abstract String type();

        @Override
        public void onUpdate(Context c, AppWidgetManager m, int[] ids) {
            for (int id : ids) Widgets.update(c, m, id, type());
        }

        @Override
        public void onAppWidgetOptionsChanged(Context c, AppWidgetManager m, int id, Bundle o) {
            Widgets.update(c, m, id, type());
        }

        @Override
        public void onDeleted(Context c, int[] ids) {
            for (int id : ids) Widgets.Style.delete(c, id);
        }

        @Override
        public void onReceive(Context c, Intent i) {
            if (Widgets.ACTION_CYCLE.equals(i.getAction())) {
                String habit = i.getStringExtra("habit");
                if (habit != null) {
                    WidgetStore.cycleToday(c, habit);
                    Widgets.refreshAll(c);
                }
                return;
            }
            super.onReceive(c, i);
        }
    }

    public static class TodayList extends Base { @Override String type() { return Widgets.TYPE_LIST; } }
    public static class Progress extends Base { @Override String type() { return Widgets.TYPE_PROGRESS; } }
    public static class Pill extends Base { @Override String type() { return Widgets.TYPE_PILL; } }
    public static class Streaks extends Base { @Override String type() { return Widgets.TYPE_STREAK; } }
    public static class Week extends Base { @Override String type() { return Widgets.TYPE_WEEK; } }
    public static class Month extends Base { @Override String type() { return Widgets.TYPE_MONTH; } }
    public static class Journal extends Base { @Override String type() { return Widgets.TYPE_JOURNAL; } }
    public static class Money extends Base { @Override String type() { return Widgets.TYPE_MONEY; } }
    public static class Day extends Base { @Override String type() { return Widgets.TYPE_DAY; } }
    public static class Spend extends Base { @Override String type() { return Widgets.TYPE_SPEND; } }
}
