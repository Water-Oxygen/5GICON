package com.wateroxygen.fivegicon;

import android.app.Activity;
import android.graphics.Color;
import android.graphics.drawable.Drawable;
import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
import android.widget.ArrayAdapter;
import android.widget.CheckBox;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.Spinner;
import android.widget.TextView;
import android.widget.Toast;

public final class SettingsActivity extends Activity {
    private static final String PREFS = "config";
    private static final String[] LABELS = {"5G", "NR", "5G+", "4G+", "4G", "LTE"};
    private static final String[] LABEL_NAMES = {
            "5G", "NR", "5G+", "4G+", "4G", "LTE（原样）"
    };
    private static final String[] STYLES = {
            "android10", "android11", "android12", "android13",
            "android14", "android15", "android16"
    };
    private static final String[] STYLE_NAMES = {
            "Android 10 风格", "Android 11 风格", "Android 12 风格",
            "Android 13 风格", "Android 14 风格", "Android 15 风格",
            "Android 16 风格"
    };

    private Spinner labelSpinner;
    private Spinner styleSpinner;
    private CheckBox signalCheck;
    private CheckBox typeCheck;
    private LinearLayout preview;

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);

        int pad = dp(20);
        ScrollView scroll = new ScrollView(this);
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(pad, dp(26), pad, dp(28));
        root.setBackgroundColor(Color.rgb(247, 248, 250));
        scroll.addView(root);

        TextView title = new TextView(this);
        title.setText("5GICON");
        title.setTextSize(28);
        title.setTextColor(Color.rgb(25, 32, 44));
        title.setTypeface(null, 1);
        root.addView(title);

        TextView subtitle = new TextView(this);
        subtitle.setText("状态栏移动网络图标自定义");
        subtitle.setTextSize(14);
        subtitle.setTextColor(Color.rgb(95, 105, 120));
        subtitle.setPadding(0, dp(5), 0, dp(22));
        root.addView(subtitle);

        addSection(root, "网络类型");
        labelSpinner = addSpinner(root, LABEL_NAMES);
        labelSpinner.setSelection(indexOf(LABELS,
                getSharedPreferences(PREFS, MODE_PRIVATE).getString("label", "5G")));
        labelSpinner.setOnItemSelectedListener(new SimpleSelectionListener(position -> {
            save("label", LABELS[position]);
            refreshPreview();
        }));

        typeCheck = new CheckBox(this);
        typeCheck.setText("启用网络类型自定义");
        typeCheck.setTextSize(14);
        typeCheck.setChecked(getSharedPreferences(PREFS, MODE_PRIVATE)
                .getBoolean("type_icon_enabled", true));
        root.addView(typeCheck);
        typeCheck.setOnCheckedChangeListener((button, checked) ->
                save("type_icon_enabled", checked));

        addSection(root, "信号强度图标");
        styleSpinner = addSpinner(root, STYLE_NAMES);
        styleSpinner.setSelection(indexOf(STYLES,
                getSharedPreferences(PREFS, MODE_PRIVATE).getString("style", "android11")));
        styleSpinner.setOnItemSelectedListener(new SimpleSelectionListener(position -> {
            save("style", STYLES[position]);
            refreshPreview();
        }));

        signalCheck = new CheckBox(this);
        signalCheck.setText("启用信号格图标自定义");
        signalCheck.setTextSize(14);
        signalCheck.setChecked(getSharedPreferences(PREFS, MODE_PRIVATE)
                .getBoolean("signal_enabled", true));
        root.addView(signalCheck);
        signalCheck.setOnCheckedChangeListener((button, checked) ->
                save("signal_enabled", checked));

        addSection(root, "图标预览");
        TextView previewHint = new TextView(this);
        previewHint.setText("以下为 0–4 级信号强度预览；状态栏实际显示仍由系统信号值决定。");
        previewHint.setTextSize(12);
        previewHint.setTextColor(Color.rgb(105, 112, 125));
        root.addView(previewHint);

        preview = new LinearLayout(this);
        preview.setGravity(Gravity.CENTER);
        preview.setOrientation(LinearLayout.HORIZONTAL);
        preview.setPadding(0, dp(18), 0, dp(20));
        root.addView(preview);
        refreshPreview();

        addSection(root, "应用说明");
        TextView note = new TextView(this);
        note.setText("网络类型设置会动态读取，无需重启手机或 SystemUI；状态栏会在系统下一次网络状态刷新时更新。此功能只改变状态栏显示，不会改变手机实际连接的网络制式。\n\n"
                + "Android 10–16 选项是本模块提供的外观预设；实际系统内部资源名称和布局会因 ROM 而异。本模块目前以 Android 11 crDroid 为目标，其他版本需逐一适配验证。");
        note.setTextSize(13);
        note.setTextColor(Color.rgb(95, 105, 120));
        note.setPadding(0, dp(4), 0, dp(18));
        root.addView(note);

        setContentView(scroll);
    }

    private void refreshPreview() {
        if (preview == null) return;
        preview.removeAllViews();
        String style = STYLES[Math.max(0, styleSpinner == null ? 1
                : styleSpinner.getSelectedItemPosition())];
        for (int i = 0; i <= 4; i++) {
            LinearLayout item = new LinearLayout(this);
            item.setGravity(Gravity.CENTER);
            item.setOrientation(LinearLayout.VERTICAL);
            ImageViewCompat image = new ImageViewCompat(this);
            image.setImageDrawable(new MainHook.SignalStrengthDrawable(i, style));
            item.addView(image, new LinearLayout.LayoutParams(dp(28), dp(22)));
            TextView level = new TextView(this);
            level.setText(String.valueOf(i));
            level.setTextSize(11);
            level.setTextColor(Color.DKGRAY);
            level.setGravity(Gravity.CENTER);
            item.addView(level);
            preview.addView(item, new LinearLayout.LayoutParams(0, -2, 1f));
        }
    }

    private void addSection(LinearLayout root, String text) {
        TextView heading = new TextView(this);
        heading.setText(text);
        heading.setTextSize(16);
        heading.setTextColor(Color.rgb(35, 45, 60));
        heading.setTypeface(null, 1);
        heading.setPadding(0, dp(16), 0, dp(8));
        root.addView(heading);
    }

    private Spinner addSpinner(LinearLayout root, String[] values) {
        Spinner spinner = new Spinner(this);
        ArrayAdapter<String> adapter = new ArrayAdapter<>(this,
                android.R.layout.simple_spinner_item, values);
        adapter.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);
        spinner.setAdapter(adapter);
        root.addView(spinner, new LinearLayout.LayoutParams(-1, dp(48)));
        return spinner;
    }

    private void save(String key, String value) {
        getSharedPreferences(PREFS, MODE_PRIVATE).edit().putString(key, value).apply();
    }
    private void save(String key, boolean value) {
        getSharedPreferences(PREFS, MODE_PRIVATE).edit().putBoolean(key, value).apply();
    }
    private int indexOf(String[] values, String value) {
        for (int i = 0; i < values.length; i++) if (values[i].equals(value)) return i;
        return 0;
    }
    private int dp(int value) {
        return (int) (value * getResources().getDisplayMetrics().density + 0.5f);
    }

    private interface SelectionAction { void onSelected(int position); }
    private static final class SimpleSelectionListener
            implements android.widget.AdapterView.OnItemSelectedListener {
        private final SelectionAction action;
        SimpleSelectionListener(SelectionAction action) { this.action = action; }
        @Override public void onItemSelected(android.widget.AdapterView<?> parent,
                View view, int position, long id) { action.onSelected(position); }
        @Override public void onNothingSelected(android.widget.AdapterView<?> parent) { }
    }

    private static final class ImageViewCompat extends android.widget.ImageView {
        ImageViewCompat(Activity activity) { super(activity); }
    }
}