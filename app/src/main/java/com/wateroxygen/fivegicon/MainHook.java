package com.wateroxygen.fivegicon;

import android.content.Context;
import android.content.res.Resources;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.Rect;
import android.graphics.drawable.Drawable;
import android.net.Uri;
import android.os.Bundle;
import android.text.TextUtils;
import android.telephony.TelephonyDisplayInfo;
import android.widget.ImageView;
import android.widget.TextView;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

import de.robv.android.xposed.IXposedHookLoadPackage;
import de.robv.android.xposed.XC_MethodHook;
import de.robv.android.xposed.XposedBridge;
import de.robv.android.xposed.callbacks.XC_LoadPackage;

public final class MainHook implements IXposedHookLoadPackage {
    private static final String SYSTEM_UI = "com.android.systemui";
    private static final Uri CONFIG_URI =
            Uri.parse("content://com.wateroxygen.fivegicon.settings");
    private static final Pattern SIGNAL_LEVEL = Pattern.compile("(?:r_)?signal_([0-4])");

    @Override
    public void handleLoadPackage(final XC_LoadPackage.LoadPackageParam lpparam) {
        if (!SYSTEM_UI.equals(lpparam.packageName)) return;

        // Let SystemUI render its own native 5G/4G+ indicator from telephony display state.
        // This changes display branding only; it does not change the modem's real network.
        try {
            XposedBridge.hookAllMethods(TelephonyDisplayInfo.class, "getOverrideNetworkType",
                    new XC_MethodHook() {
                @Override protected void afterHookedMethod(MethodHookParam param) {
                    Bundle config = readConfig(
                            de.robv.android.xposed.AndroidAppHelper.currentApplication());
                    if (!config.getBoolean("type_icon_enabled", true)) return;
                    String label = config.getString("label", "5G");
                    if ("5G".equals(label) || "NR".equals(label)) {
                        param.setResult(TelephonyDisplayInfo.OVERRIDE_NETWORK_TYPE_NR_NSA);
                    } else if ("5G+".equals(label)) {
                        param.setResult(android.os.Build.VERSION.SDK_INT >= 31
                                ? TelephonyDisplayInfo.OVERRIDE_NETWORK_TYPE_NR_ADVANCED
                                : TelephonyDisplayInfo.OVERRIDE_NETWORK_TYPE_NR_NSA);
                    } else if ("4G+".equals(label)) {
                        param.setResult(TelephonyDisplayInfo.OVERRIDE_NETWORK_TYPE_LTE_CA);
                    }
                }
            });
        } catch (Throwable t) {
            XposedBridge.log("5GICON: TelephonyDisplayInfo hook unavailable: " + t);
        }

        XposedBridge.hookAllMethods(TextView.class, "setText", new XC_MethodHook() {
            @Override protected void afterHookedMethod(MethodHookParam param) {
                if (param.args == null || param.args.length == 0
                        || !(param.args[0] instanceof CharSequence)) return;
                CharSequence supplied = (CharSequence) param.args[0];
                if (!"LTE".contentEquals(supplied.toString().trim())) return;
                TextView view = (TextView) param.thisObject;
                Bundle config = readConfig(view.getContext());
                if (!config.getBoolean("type_icon_enabled", true)) return;
                String label = config.getString("label", "5G");
                if (TextUtils.isEmpty(label) || "LTE".equals(label)) return;
                view.setText(label);
            }
        });

        XposedBridge.hookAllMethods(ImageView.class, "setImageResource", new XC_MethodHook() {
            @Override protected void beforeHookedMethod(MethodHookParam param) {
                if (param.args == null || param.args.length == 0
                        || !(param.args[0] instanceof Integer)) return;
                ImageView view = (ImageView) param.thisObject;
                int resourceId = (Integer) param.args[0];
                String name;
                try {
                    name = view.getResources().getResourceEntryName(resourceId);
                } catch (Throwable ignored) {
                    return;
                }

                Bundle config = readConfig(view.getContext());
                if (config.getBoolean("signal_enabled", true)
                        && (name.startsWith("stat_sys_signal_")
                        || name.startsWith("stat_sys_r_signal_"))
                        && !name.contains("null")) {
                    Matcher matcher = SIGNAL_LEVEL.matcher(name);
                    if (matcher.find()) {
                        int level = Integer.parseInt(matcher.group(1));
                        view.setImageDrawable(new SignalStrengthDrawable(
                                level, config.getString("style", "android11")));
                        param.setResult(null);
                        return;
                    }
                }

                if (config.getBoolean("type_icon_enabled", true)
                        && name.startsWith("stat_sys_data_fully_connected_lte")) {
                    String label = config.getString("label", "5G");
                    if (!TextUtils.isEmpty(label) && !"LTE".equals(label)) {
                        view.setImageDrawable(new NetworkTypeDrawable(label));
                        param.setResult(null);
                    }
                }
            }
        });

        XposedBridge.log("5GICON: SystemUI hooks installed");
    }

    private Bundle readConfig(Context context) {
        try {
            Bundle result = context.getContentResolver().call(
                    CONFIG_URI, "get_config", null, null);
            if (result != null) return result;
        } catch (Throwable t) {
            XposedBridge.log("5GICON: config read failed: " + t);
        }
        Bundle defaults = new Bundle();
        defaults.putString("label", "5G");
        defaults.putString("style", "android11");
        defaults.putBoolean("signal_enabled", true);
        defaults.putBoolean("type_icon_enabled", true);
        return defaults;
    }

    /** Draws a compact, tintable status-bar signal glyph. */
    public static final class SignalStrengthDrawable extends Drawable {
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final int level;
        private final String style;

        SignalStrengthDrawable(int level, String style) {
            this.level = Math.max(0, Math.min(4, level));
            this.style = style == null ? "android11" : style;
            paint.setColor(Color.WHITE);
            paint.setStyle(Paint.Style.FILL);
        }

        @Override public void draw(Canvas canvas) {
            Rect b = getBounds();
            if (b.width() <= 0 || b.height() <= 0) return;
            int save = canvas.save();
            canvas.translate(b.left, b.top);
            canvas.scale(b.width() / 24f, b.height() / 18f);

            float gap = style.equals("android12") || style.equals("android13")
                    || style.equals("android14") || style.equals("android15")
                    || style.equals("android16") ? 1.25f : 1.0f;
            float radius = style.equals("android10") ? 0f : 0.8f;
            float base = 17f;
            float[] heights = {4.5f, 7.5f, 10.5f, 14f};
            float[] widths = {3.5f, 3.5f, 3.5f, 3.5f};
            float x = 1f;
            for (int i = 0; i < 4; i++) {
                float h = heights[i];
                RectFCompat rect = new RectFCompat(x, base - h, x + widths[i], base);
                if (i < level) {
                    if (style.equals("android10")) {
                        canvas.drawRect(rect.left, rect.top, rect.right, rect.bottom, paint);
                    } else {
                        canvas.drawRoundRect(rect.left, rect.top, rect.right, rect.bottom,
                                radius, radius, paint);
                    }
                } else {
                    paint.setStyle(Paint.Style.STROKE);
                    paint.setStrokeWidth(0.65f);
                    canvas.drawRoundRect(rect.left, rect.top, rect.right, rect.bottom,
                            radius, radius, paint);
                    paint.setStyle(Paint.Style.FILL);
                }
                x += widths[i] + gap;
            }
            canvas.restoreToCount(save);
        }

        @Override public void setAlpha(int alpha) { paint.setAlpha(alpha); invalidateSelf(); }
        @Override public void setColorFilter(android.graphics.ColorFilter filter) {
            paint.setColorFilter(filter); invalidateSelf();
        }
        @Override public int getOpacity() { return android.graphics.PixelFormat.TRANSLUCENT; }
        @Override public int getIntrinsicWidth() { return 24; }
        @Override public int getIntrinsicHeight() { return 18; }
    }

    private static final class RectFCompat {
        final float left, top, right, bottom;
        RectFCompat(float l, float t, float r, float b) {
            left = l; top = t; right = r; bottom = b;
        }
    }

    /** Text-style RAT indicator used when the ROM exposes LTE as a drawable. */
    public static final class NetworkTypeDrawable extends Drawable {
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final String label;

        NetworkTypeDrawable(String label) {
            this.label = label;
            paint.setColor(Color.WHITE);
            paint.setTypeface(android.graphics.Typeface.create(
                    "sans-serif-condensed", android.graphics.Typeface.BOLD));
            paint.setTextAlign(Paint.Align.CENTER);
        }

        @Override public void draw(Canvas canvas) {
            Rect b = getBounds();
            if (b.width() <= 0 || b.height() <= 0) return;
            int save = canvas.save();
            canvas.translate(b.left, b.top);
            canvas.scale(b.width() / 24f, b.height() / 18f);
            paint.setTextSize(label.length() > 3 ? 8.5f : 10f);
            Paint.FontMetrics fm = paint.getFontMetrics();
            canvas.drawText(label, 12f, 9f - (fm.ascent + fm.descent) / 2f, paint);
            canvas.restoreToCount(save);
        }

        @Override public void setAlpha(int alpha) { paint.setAlpha(alpha); invalidateSelf(); }
        @Override public void setColorFilter(android.graphics.ColorFilter filter) {
            paint.setColorFilter(filter); invalidateSelf();
        }
        @Override public int getOpacity() { return android.graphics.PixelFormat.TRANSLUCENT; }
        @Override public int getIntrinsicWidth() { return 24; }
        @Override public int getIntrinsicHeight() { return 18; }
    }
}