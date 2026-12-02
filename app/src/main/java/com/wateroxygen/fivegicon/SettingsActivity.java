package com.wateroxygen.fivegicon;

import android.app.Activity;
import android.graphics.Color;
import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
import android.widget.ArrayAdapter;
import android.widget.CheckBox;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.Spinner;
import android.widget.TextView;

public final class SettingsActivity extends Activity {
    private static final String PREFS = "config";
    private static final String[] LABELS = {"5G", "NR", "5G+", "4G+", "4G", "LTE"};
    private static final String[] LABEL_NAMES = {
            "5G", "NR", "5G+", "4G+", "4G", "LTE"
    };
    private static final String[] STYLES = {
            "android10", "android11", "android12", "android13",
            "android14", "android15", "android16"
    };
    private static final String[] STYLE_NAMES = {
            "Android 10 方形", "Android 11 圆角", "Android 12 胶囊",
            "Android 13 斜切", "Android 14 紧凑", "Android 15 圆顶",
            "Android 16 弧顶"
    };

    private Spinner labelSpinner;
    private Spinner styleSpinner;
    private LinearLayout signalPreview;
    private LinearLayout typePreview;

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        int pad = dp(20);
        ScrollView scroll = new ScrollView(this);
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(pad, dp(24), pad, dp(30));
        root.setBackgroundColor(Color.rgb(247, 248, 250));
        scroll.addView(root);

        TextView title = text("5GICON", 28, Color.rgb(25, 32, 44), true);
        root.addView(title);
        TextView subtitle = text("状态栏移动网络图标自定义", 14,
                Color.rgb(95, 105, 120), false);
        subtitle.setPadding(0, dp(5), 0, dp(18));
        root.addView(subtitle);

        addSection(root, "网络类型");
        labelSpinner = addSpinner(root, LABEL_NAMES);
        labelSpinner.setSelection(indexOf(LABELS,
                prefs().getString("label", "5G")));
        labelSpinner.setOnItemSelectedListener(new SelectionListener(position -> {
            save("label", LABELS[position]);
            refreshTypePreview();
        }));

        CheckBox typeCheck = new CheckBox(this);
        typeCheck.setText("启用网络类型自定义");
        typeCheck.setTextSize(14);
        typeCheck.setTextColor(Color.rgb(45, 52, 64));
        typeCheck.setChecked(prefs().getBoolean("type_icon_enabled", true));
        root.addView(typeCheck);
        typeCheck.setOnCheckedChangeListener((button, checked) ->
                save("type_icon_enabled", checked));

        addSection(root, "信号强度图标");
        styleSpinner = addSpinner(root, STYLE_NAMES);
        styleSpinner.setSelection(indexOf(STYLES,
                prefs().getString("style", "android11")));
        styleSpinner.setOnItemSelectedListener(new SelectionListener(position -> {
            save("style", STYLES[position]);
            refreshSignalPreview();
        }));

        CheckBox signalCheck = new CheckBox(this);
        signalCheck.setText("启用信号格图标自定义");
        signalCheck.setTextSize(14);
        signalCheck.setTextColor(Color.rgb(45, 52, 64));
        signalCheck.setChecked(prefs().getBoolean("signal_enabled", true));
        root.addView(signalCheck);
        signalCheck.setOnCheckedChangeListener((button, checked) ->
                save("signal_enabled", checked));

        addSection(root, "信号样式预览");
        TextView hint = text("深色预览栏模拟状态栏图标颜色；从左到右为 0–4 格信号强度。",
                12, Color.rgb(105, 112, 125), false);
        root.addView(hint);
        signalPreview = new LinearLayout(this);
        signalPreview.setGravity(Gravity.CENTER);
        signalPreview.setOrientation(LinearLayout.HORIZONTAL);
        signalPreview.setPadding(dp(8), dp(14), dp(8), dp(10));
        signalPreview.setBackgroundColor(Color.rgb(35, 40, 48));
        LinearLayout.LayoutParams previewParams =
                new LinearLayout.LayoutParams(-1, dp(72));
        previewParams.topMargin = dp(8);
        root.addView(signalPreview, previewParams);
        refreshSignalPreview();

        addSection(root, "网络标识预览");
        typePreview = new LinearLayout(this);
        typePreview.setGravity(Gravity.CENTER);
        typePreview.setPadding(dp(8), dp(12), dp(8), dp(12));
        typePreview.setBackgroundColor(Color.rgb(35, 40, 48));
        root.addView(typePreview, new LinearLayout.LayoutParams(-1, dp(48)));
        refreshTypePreview();

        addSection(root, "说明");
        TextView note = text(
                "本模块只调整状态栏的显示标识，不会改变真实网络连接、信号强度或基带状态。"
                + "网络类型选项通过 TelephonyDisplayInfo 的显示覆盖值和 SystemUI 图标资源双路径处理。"
                + "不同 ROM 可能使用不同资源名称；若 ROM 不走标准资源加载路径，仍需针对该 ROM 适配。",
                13, Color.rgb(95, 105, 120), false);
        note.setPadding(0, dp(4), 0, dp(16));
        root.addView(note);
        setContentView(scroll);
    }

    private void refreshSignalPreview() {
        if (signalPreview == null) return;
        signalPreview.removeAllViews();
        String style = STYLES[Math.max(0,
                styleSpinner == null ? 1 : styleSpinner.getSelectedItemPosition())];
        for (int level = 0; level <= 4; level++) {
            LinearLayout item = new LinearLayout(this);
            item.setGravity(Gravity.CENTER);
            item.setOrientation(LinearLayout.VERTICAL);
            ImageView image = new ImageView(this);
            image.setImageDrawable(new MainHook.SignalStrengthDrawable(
                    level, style, Color.WHITE));
            item.addView(image, new LinearLayout.LayoutParams(dp(30), dp(25)));
            TextView number = text(String.valueOf(level), 11,
                    Color.rgb(220, 225, 232), false);
            number.setGravity(Gravity.CENTER);
            item.addView(number);
            signalPreview.addView(item, new LinearLayout.LayoutParams(0, -2, 1f));
        }
    }

    private void refreshTypePreview() {
        if (typePreview == null) return;
        typePreview.removeAllViews();
        String label = LABELS[Math.max(0,
                labelSpinner == null ? 0 : labelSpinner.getSelectedItemPosition())];
        TextView sample = text(label, 14, Color.WHITE, true);
        sample.setGravity(Gravity.CENTER);
        typePreview.addView(sample, new LinearLayout.LayoutParams(-1, -1));
    }

    private TextView text(String value, int size, int color, boolean bold) {
        TextView view = new TextView(this);
        view.setText(value);
        view.setTextSize(size);
        view.setTextColor(color);
        if (bold) view.setTypeface(null, 1);
        return view;
    }

    private void addSection(LinearLayout root, String title) {
        TextView heading = text(title, 16, Color.rgb(35, 45, 60), true);
        heading.setPadding(0, dp(17), 0, dp(8));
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

    private android.content.SharedPreferences prefs() {
        return getSharedPreferences(PREFS, MODE_PRIVATE);
    }

    private void save(String key, String value) {
        prefs().edit().putString(key, value).apply();
    }

    private void save(String key, boolean value) {
        prefs().edit().putBoolean(key, value).apply();
    }

    private int indexOf(String[] values, String value) {
        for (int i = 0; i < values.length; i++) {
            if (values[i].equals(value)) return i;
        }
        return 0;
    }

    private int dp(int value) {
        return (int) (value * getResources().getDisplayMetrics().density + 0.5f);
    }

    private interface SelectionAction { void onSelected(int position); }

    private static final class SelectionListener
            implements android.widget.AdapterView.OnItemSelectedListener {
        private final SelectionAction action;
        SelectionListener(SelectionAction action) { this.action = action; }
        @Override public void onItemSelected(android.widget.AdapterView<?> parent,
                View view, int position, long id) { action.onSelected(position); }
        @Override public void onNothingSelected(android.widget.AdapterView<?> parent) { }
    }
}
