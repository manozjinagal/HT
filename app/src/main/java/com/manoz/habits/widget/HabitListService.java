package com.manoz.habits.widget;

import android.appwidget.AppWidgetManager;
import android.content.Context;
import android.content.Intent;
import android.widget.RemoteViews;
import android.widget.RemoteViewsService;

import com.manoz.habits.R;

import java.util.ArrayList;
import java.util.List;

/** Feeds the rows of the scrolling Today's habits widget. */
public class HabitListService extends RemoteViewsService {
    @Override
    public RemoteViewsFactory onGetViewFactory(Intent intent) {
        return new Factory(getApplicationContext(),
                intent.getIntExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, AppWidgetManager.INVALID_APPWIDGET_ID));
    }

    static final class Factory implements RemoteViewsFactory {
        private final Context c;
        private final int widgetId;
        private List<WidgetStore.Habit> habits = new ArrayList<>();
        private Widgets.Style style;
        private String day;

        Factory(Context c, int widgetId) {
            this.c = c;
            this.widgetId = widgetId;
        }

        @Override public void onCreate() { load(); }
        @Override public void onDataSetChanged() { load(); }
        @Override public void onDestroy() { habits.clear(); }

        private void load() {
            style = Widgets.Style.load(c, widgetId);
            day = WidgetStore.today();
            WidgetStore.Snapshot snap = WidgetStore.load(c);
            habits = snap == null || snap.hide ? new ArrayList<>() : snap.activeOn(day);
        }

        @Override public int getCount() { return habits.size(); }

        @Override
        public RemoteViews getViewAt(int position) {
            if (position >= habits.size()) return getLoadingView();
            WidgetStore.Habit h = habits.get(position);
            RemoteViews row = Widgets.listRow(c, style, h, day);
            Intent fill = new Intent();
            fill.putExtra("habit", h.id);
            row.setOnClickFillInIntent(R.id.row, fill);
            return row;
        }

        @Override public RemoteViews getLoadingView() { return null; }
        @Override public int getViewTypeCount() { return 1; }
        @Override public long getItemId(int position) { return position < habits.size() ? habits.get(position).id.hashCode() : position; }
        @Override public boolean hasStableIds() { return true; }
    }
}
