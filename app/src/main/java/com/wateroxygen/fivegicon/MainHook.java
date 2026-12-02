package com.wateroxygen.fivegicon;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Rect;
import android.graphics.drawable.Drawable;
import android.net.Uri;
import android.os.Bundle;
import android.telephony.TelephonyDisplayInfo;
import android.text.TextUtils;
import android.util.Log;
import android.widget.ImageView;
import android.widget.TextView;

import java.lang.reflect.Method;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import io.github.libxposed.api.XposedModule;

public final class MainHook extends XposedModule {
    private static final String TAG = "5GICON";
    private static final String SYSTEM_UI = "com.android.systemui";
    private static final Uri CONFIG_URI =
            Uri.parse("content://com.wateroxygen.fivegicon.settings");
    private static final Pattern SIGNAL_LEVEL = Pattern.compile("(?:r_)?signal_([0-4])");

    @Override
    public void onModuleLoaded(ModuleLoadedParam param) {
        log(Log.INFO, TAG, "Modern API loaded, API " + getApiVersion());
    }

    @Override
    public void onPackageReady(PackageReadyParam param) {
        if (!SYSTEM_UI.equals(param.getPackageName())) return;
        try {
            // Hook the display-state accessor in the process that actually renders the status bar.
            Method overrideType = TelephonyDisplayInfo.class.getDeclaredMethod(
                    "getOverrideNetworkType");
            hook(overrideType).intercept(chain -> {
                int original = (Integer) chain.proceed();
                Bundle config = readConfig(currentApplication());
                if (!config.getBoolean("type_icon_enabled", true)) return original;
                String label = config.getString("label", "5G");
                if ("5G".equals(label) || "NR".equals(label)) {
                    return TelephonyDisplayInfo.OVERRIDE_NETWORK_TYPE_NR_NSA;
                }
                if ("5G+".equals(label)) {
                    return android.os.Build.VERSION.SDK_INT >= 31
                            ? TelephonyDisplayInfo.OVERRIDE_NETWORK_TYPE_NR_ADVANCED
                            : TelephonyDisplayInfo.OVERRIDE_NETWORK_TYPE_NR_NSA;
                }
                if ("4G+".equals(label)) {
                    return TelephonyDisplayInfo.OVERRIDE_NETWORK_TYPE_LTE_CA;
                }
                return original;
            });

            Method setText = TextView.class.getDeclaredMethod("setText", CharSequence.class);
            hook(setText).intercept(chain -> {
                Object value = chain.getArg(0);
                if (value instanceof CharSequence
                        && "LTE".contentEquals(((CharSequence) value).toString().trim())) {
                    Bundle config = readConfig((Context) ((TextView) chain.getThisObject()).getContext());
                    if (config.getBoolean("type_icon_enabled", true)) {
                        String label = config.getString("label", "5G");
                        if (!TextUtils.isEmpty(label) && !"LTE".equals(label)) {
                            return chain.proceed(new Object[]{label});
                        }
                    }
                }
                return chain.proceed();
            });

            Method setImageResource = ImageView.class.getDeclaredMethod("setImageResource", int.class);
            hook(setImageResource).intercept(chain -> {
                ImageView view = (ImageView) chain.getThisObject();
                int resourceId = (Integer) chain.getArg(0);
                String name;
                try {
                    name = view.getResources().getResourceEntryName(resourceId);
                } catch (Throwable ignored) {
                    return chain.proceed();
                }
                Bundle config = readConfig(view.getContext());
                if (config.getBoolean("signal_enabled", true)
                        && (name.startsWith("stat_sys_signal_")
                        || name.startsWith("stat_sys_r_signal_")) && !name.contains("null")) {
                    Matcher matcher = SIGNAL_LEVEL.matcher(name);
                    if (matcher.find()) {
                        int level = Integer.parseInt(matcher.group(1));
                        view.setImageDrawable(new SignalStrengthDrawable(
                                level, config.getString("style", "android11")));
                        return null;
                    }
                }
                if (config.getBoolean("type_icon_enabled", true)
                        && name.startsWith("stat_sys_data_fully_connected_lte")) {
                    String label = config.getString("label", "5G");
                    if (!TextUtils.isEmpty(label) && !"LTE".equals(label)) {
                        view.setImageDrawable(new NetworkTypeDrawable(label));
                        return null;
                    }
                }
                return chain.proceed();
            });
            log(Log.INFO, TAG, "SystemUI hooks installed");
        } catch (Throwable t) {
            log(Log.ERROR, TAG, "Failed to install SystemUI hooks", t);
        }
    }

    private static Context currentApplication() {
        try {
            Class<?> activityThread = Class.forName("android.app.ActivityThread");
            Method method = activityThread.getDeclaredMethod("currentApplication");
            method.setAccessible(true);
            return (Context) method.invoke(null);
        } catch (Throwable ignored) {
            return null;
        }
    }

    private static Bundle readConfig(Context context) {
        Bundle defaults = new Bundle();
        defaults.putString("label", "5G");
        defaults.putString("style", "android11");
        defaults.putBoolean("signal_enabled", true);
        defaults.putBoolean("type_icon_enabled", true);
        if (context == null) return defaults;
        try {
            Bundle result = context.getContentResolver().call(CONFIG_URI, "get_config", null, null);
            return result == null ? defaults : result;
        } catch (Throwable t) {
            Log.w(TAG, "Cannot read settings", t);
            return defaults;
        }
    }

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
            float gap = style.matches("android1[2-6]") ? 1.25f : 1f;
            float radius = "android10".equals(style) ? 0f : 0.8f;
            float[] heights = {4.5f, 7.5f, 10.5f, 14f};
            float x = 1f;
            for (int i = 0; i < 4; i++) {
                float top = 17f - heights[i];
                float right = x + 3.5f;
                if (i < level) {
                    if ("android10".equals(style)) canvas.drawRect(x, top, right, 17f, paint);
                    else canvas.drawRoundRect(x, top, right, 17f, radius, radius, paint);
                } else {
                    paint.setStyle(Paint.Style.STROKE);
                    paint.setStrokeWidth(0.65f);
                    canvas.drawRoundRect(x, top, right, 17f, radius, radius, paint);
                    paint.setStyle(Paint.Style.FILL);
                }
                x += 3.5f + gap;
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