package com.wateroxygen.fivegicon;

import android.app.Activity;
import android.os.Bundle;
import android.view.Gravity;
import android.widget.LinearLayout;
import android.widget.RadioButton;
import android.widget.RadioGroup;
import android.widget.TextView;
import android.widget.Toast;

public final class SettingsActivity extends Activity {
    private static final String PREFS = "config";

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        int pad = (int) (20 * getResources().getDisplayMetrics().density);
        root.setPadding(pad, pad, pad, pad);

        TextView title = new TextView(this);
        title.setText("5GICON");
        title.setTextSize(26);
        title.setGravity(Gravity.CENTER_VERTICAL);
        root.addView(title);

        TextView summary = new TextView(this);
        summary.setText("仅修改状态栏独立显示的 LTE 文字，不改信号格、信号图标或真实网络状态。");
        summary.setTextSize(14);
        summary.setPadding(0, pad / 2, 0, pad);
        root.addView(summary);

        RadioGroup group = new RadioGroup(this);
        group.setOrientation(RadioGroup.VERTICAL);

        RadioButton fiveG = new RadioButton(this);
        fiveG.setText("显示为 5G");
        fiveG.setId(1);
        RadioButton nr = new RadioButton(this);
        nr.setText("显示为 NR");
        nr.setId(2);
        group.addView(fiveG);
        group.addView(nr);
        root.addView(group);

        String saved = getSharedPreferences(PREFS, MODE_PRIVATE)
                .getString("label", "5G");
        group.check("NR".equals(saved) ? 2 : 1);

        group.setOnCheckedChangeListener((g, checkedId) -> {
            String label = checkedId == 2 ? "NR" : "5G";
            getSharedPreferences(PREFS, MODE_PRIVATE)
                    .edit().putString("label", label).apply();
            Toast.makeText(this, "已设置为 " + label
                    + "；状态栏文字将在下次刷新时更新。",
                    Toast.LENGTH_LONG).show();
        });

        TextView note = new TextView(this);
        note.setText("\n使用方法：安装 APK → 在 LSPosed 中启用 5GICON → 作用域选择 SystemUI → 重启 SystemUI。"
                + "\n\n本模块仅针对指定的 Android 11 crDroid 环境。当前版本只匹配文本严格为 LTE 的 TextView；若设备实际控件不是这种形式，需要依据本机 SystemUI 结构继续适配。");
        note.setTextSize(13);
        note.setPadding(0, pad, 0, 0);
        root.addView(note);

        setContentView(root);
    }
}
