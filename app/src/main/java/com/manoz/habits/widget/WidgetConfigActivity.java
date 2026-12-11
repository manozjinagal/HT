package com.manoz.habits.widget;

import android.app.Activity;
import android.appwidget.AppWidgetManager;
import android.appwidget.AppWidgetProviderInfo;
import android.content.Intent;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.LinearLayout;
import android.widget.RadioButton;
import android.widget.RadioGroup;
import android.widget.RemoteViews;
import android.widget.ScrollView;
import android.widget.SeekBar;
import android.widget.Switch;
import android.widget.TextView;

/**
 * Widget settings, shown from the widget's long-press "Settings" (One UI) or when adding it
 * on older Android versions. Live preview on a wallpaper-like background.
 */
public class WidgetConfigActivity extends Activity {
    private int widgetId = AppWidgetManager.INVALID_APPWIDGET_ID;
    private String type = Widgets.TYPE_LIST;
    private Widgets.Style style;
    private FrameLayout preview;
    private TextView alphaLabel;

    private static final String[][] BGS = {{"dark", "Dark"}, {"auto", "Auto"}, {"light", "White"}, {"paper", "Paper"}, {"ink", "Ink"}};
    private static final String[][] TEXTS = {{"auto", "Auto"}, {"dark", "Dark"}, {"light", "Light"}};

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        setResult(RESULT_CANCELED);
        Bundle extras = getIntent().getExtras();
        if (extras != null) widgetId = extras.getInt(AppWidgetManager.EXTRA_APPWIDGET_ID, AppWidgetManager.INVALID_APPWIDGET_ID);
        if (widgetId == AppWidgetManager.INVALID_APPWIDGET_ID) { finish(); return; }
        // Only for this app's own widgets: other apps can start this screen too, and it shows
        // a live preview of your habits and money.
        AppWidgetProviderInfo info = AppWidgetManager.getInstance(this).getAppWidgetInfo(widgetId);
        if (info == null || info.provider == null || !getPackageName().equals(info.provider.getPackageName())) { finish(); return; }
        try {
            type = Widgets.typeOf(Class.forName(info.provider.getClassName()));
        } catch (Exception ignored) {
        }
        style = Widgets.Style.load(this, widgetId);
        setContentView(buildUi());
        refresh();
    }

    private int dp(float v) {
        return Math.round(TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v, getResources().getDisplayMetrics()));
    }

    private TextView label(String t, float size, boolean bold) {
        TextView tv = new TextView(this);
        tv.setText(t);
        tv.setTextSize(size);
        if (bold) tv.setTypeface(Typeface.DEFAULT_BOLD);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.topMargin = dp(20);
        tv.setLayoutParams(lp);
        return tv;
    }

    private View choices(String[][] opts, String current, java.util.function.Consumer<String> onPick) {
        HorizontalScrollView hs = new HorizontalScrollView(this);
        hs.setHorizontalScrollBarEnabled(false);
        RadioGroup g = new RadioGroup(this);
        g.setOrientation(RadioGroup.HORIZONTAL);
        for (int i = 0; i < opts.length; i++) {
            RadioButton r = new RadioButton(this);
            r.setId(View.generateViewId());
            r.setText(opts[i][1]);
            r.setTag(opts[i][0]);
            r.setPadding(dp(4), dp(8), dp(14), dp(8));
            g.addView(r);
            if (opts[i][0].equals(current)) r.setChecked(true);
        }
        g.setOnCheckedChangeListener((group, checkedId) -> {
            View v = group.findViewById(checkedId);
            if (v != null) onPick.accept((String) v.getTag());
        });
        hs.addView(g);
        return hs;
    }

    private View buildUi() {
        ScrollView sv = new ScrollView(this);
        sv.setFitsSystemWindows(true);
        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setPadding(dp(20), dp(20), dp(20), dp(28));
        sv.addView(col);

        TextView title = label("Widget style", 26, true);
        ((LinearLayout.LayoutParams) title.getLayoutParams()).topMargin = dp(8);
        col.addView(title);
        TextView sub = new TextView(this);
        sub.setText("Changes show in the preview below. Tap Save to apply.");
        sub.setTextSize(14);
        sub.setAlpha(.7f);
        col.addView(sub);

        // wallpaper-like backdrop so transparency is visible
        preview = new FrameLayout(this);
        GradientDrawable wall = new GradientDrawable(GradientDrawable.Orientation.TL_BR, new int[]{0xFF7F9CF5, 0xFFF5A3C7, 0xFFFFD58A});
        wall.setCornerRadius(dp(24));
        preview.setBackground(wall);
        preview.setPadding(dp(18), dp(18), dp(18), dp(18));
        LinearLayout.LayoutParams plp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(previewHeight() + 36));
        plp.topMargin = dp(16);
        col.addView(preview, plp);

        col.addView(label("Background", 16, true));
        col.addView(choices(BGS, style.bg, v -> { style.bg = v; refresh(); }));

        col.addView(label("Transparency", 16, true));
        LinearLayout row = new LinearLayout(this);
        row.setGravity(Gravity.CENTER_VERTICAL);
        SeekBar sb = new SeekBar(this);
        sb.setMax(100);
        sb.setProgress(style.transparency);
        row.addView(sb, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        alphaLabel = new TextView(this);
        alphaLabel.setMinWidth(dp(48));
        alphaLabel.setGravity(Gravity.END);
        alphaLabel.setTextSize(15);
        row.addView(alphaLabel);
        col.addView(row);
        sb.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override public void onProgressChanged(SeekBar s, int p, boolean user) { style.transparency = p; refresh(); }
            @Override public void onStartTrackingTouch(SeekBar s) {}
            @Override public void onStopTrackingTouch(SeekBar s) {}
        });

        col.addView(label("Text colour", 16, true));
        col.addView(choices(TEXTS, style.text, v -> { style.text = v; refresh(); }));

        Switch header = new Switch(this);
        header.setText("Show title");
        header.setTextSize(16);
        header.setChecked(style.header);
        LinearLayout.LayoutParams hlp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        hlp.topMargin = dp(20);
        header.setLayoutParams(hlp);
        header.setOnCheckedChangeListener((v, on) -> { style.header = on; refresh(); });
        col.addView(header);

        TextView hint = new TextView(this);
        hint.setText("Dark matches Samsung Health's widgets. Auto follows your phone's dark mode. With high transparency, Auto text follows dark mode too, so pick Dark or Light text if it's hard to read on your wallpaper.");
        hint.setTextSize(13);
        hint.setAlpha(.7f);
        LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        tlp.topMargin = dp(16);
        col.addView(hint, tlp);

        Button save = new Button(this);
        save.setText("Save");
        LinearLayout.LayoutParams blp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(52));
        blp.topMargin = dp(24);
        col.addView(save, blp);
        save.setOnClickListener(v -> {
            style.save(this, widgetId);
            Widgets.update(this, AppWidgetManager.getInstance(this), widgetId, type);
            Intent r = new Intent();
            r.putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, widgetId);
            setResult(RESULT_OK, r);
            finish();
        });
        return sv;
    }

    private int previewHeight() {
        switch (type) {
            case Widgets.TYPE_LIST: return 200;
            case Widgets.TYPE_WEEK: return 180;
            case Widgets.TYPE_JOURNAL: return 130;
            case Widgets.TYPE_MONEY: return 180;
            case Widgets.TYPE_DAY: return 120;
            case Widgets.TYPE_SPEND: return 96;
            case Widgets.TYPE_PILL: return 84;
            default: return 170;
        }
    }

    private void refresh() {
        if (preview == null) return;
        alphaLabel.setText(style.transparency + "%");
        // Build the real widget with the unsaved style, then restore the saved one.
        Widgets.Style saved = Widgets.Style.load(this, widgetId);
        style.save(this, widgetId);
        try {
            RemoteViews rv = Widgets.build(this, AppWidgetManager.getInstance(this), widgetId, type, true);
            View v = rv.apply(this, preview);
            preview.removeAllViews();
            boolean small = type.equals(Widgets.TYPE_PROGRESS) || type.equals(Widgets.TYPE_STREAK) || type.equals(Widgets.TYPE_PILL);
            FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(small ? dp(180) : ViewGroup.LayoutParams.MATCH_PARENT, dp(previewHeight()));
            lp.gravity = Gravity.CENTER;
            preview.addView(v, lp);
        } catch (Exception ignored) {
        } finally {
            saved.save(this, widgetId);
        }
    }
}
