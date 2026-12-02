package com.wateroxygen.fivegicon;

import android.content.Context;
import android.content.res.Resources;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Rect;
import android.graphics.drawable.Drawable;
import android.net.Uri;
import android.os.Bundle;
import android.os.Build;
import android.telephony.TelephonyDisplayInfo;
import android.util.Log;

import java.lang.reflect.Method;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import io.github.libxposed.api.XposedModule;

/**
 * Replaces SystemUI's loaded mobile signal/network-type drawables.
 *
 * This deliberately changes only presentation resources in SystemUI. It does not
 * alter TelephonyDisplayInfo, ServiceState, modem state, or carrier connectivity.
 */
public final class MainHook extends XposedModule {
    private static final String TAG = "5GICON";
    private static final String SYSTEM_UI = "com.android.systemui";
    private static final Uri CONFIG_URI =
            Uri.parse("content://com.wateroxygen.fivegicon.settings");
    private static final Pattern SIGNAL_LEVEL =
            Pattern.compile("(?:stat_sys_r?_?signal_|ic_qs_signal_(?:full_)?)([0-4])(?:_fully)?");

    @Override
    public void onModuleLoaded(ModuleLoadedParam param) {
        log(Log.INFO, TAG, "Modern API loaded, API " + getApiVersion());
    }

    @Override
    public void onPackageReady(PackageReadyParam param) {
        if (!SYSTEM_UI.equals(param.getPackageName())) return;

        int installed = 0;
        try {
            Method getDrawable = Resources.class.getDeclaredMethod(
                    "getDrawable", int.class, Resources.Theme.class);
            hookDrawableMethod(getDrawable);
            installed++;
        } catch (Throwable t) {
            log(Log.WARN, TAG, "Cannot hook Resources.getDrawable(id, theme)", t);
        }

        try {
            Method getDrawableForDensity = Resources.class.getDeclaredMethod(
                    "getDrawableForDensity", int.class, int.class, Resources.Theme.class);
            hookDrawableMethod(getDrawableForDensity);
            installed++;
        } catch (Throwable t) {
            log(Log.WARN, TAG, "Cannot hook Resources.getDrawableForDensity", t);
        }

        installDisplayTypeHook();
        log(Log.INFO, TAG, "Installed " + installed + " SystemUI drawable resource hooks");
    }

    /**
     * Compatibility fallback: make SystemUI's own TelephonyDisplayInfo report
     * a display override. This is presentation-only because the hook is scoped
     * to SystemUI; phone services and system_server keep the real network state.
     */
    private void installDisplayTypeHook() {
        try {
            Method getter = TelephonyDisplayInfo.class.getDeclaredMethod("getOverrideNetworkType");
            hook(getter).intercept(chain -> {
                int original = (Integer) chain.proceed();
                Bundle config = readConfig(currentApplication());
                if (!config.getBoolean("type_icon_enabled", true)) return original;

                String label = config.getString("label", "5G");
                if ("5G+".equals(label)) return Build.VERSION.SDK_INT >= 31 ? 5 : 3;
                if ("5G".equals(label) || "NR".equals(label)) return 3;
                if ("4G+".equals(label)) return 1;
                return original;
            });
            log(Log.INFO, TAG, "Installed SystemUI TelephonyDisplayInfo compatibility hook");
        } catch (Throwable t) {
            log(Log.WARN, TAG, "TelephonyDisplayInfo hook unavailable; drawable replacement remains active", t);
        }
    }

    private void hookDrawableMethod(Method method) {
        hook(method).intercept(chain -> {
            Drawable original = (Drawable) chain.proceed();
            if (original == null) return null;

            Resources resources = (Resources) chain.getThisObject();
            int resourceId = (Integer) chain.getArg(0);
            String name;
            try {
                name = resources.getResourceEntryName(resourceId);
            } catch (Throwable ignored) {
                return original;
            }

            Bundle config = readConfig(currentApplication());
            Drawable replacement = replaceDrawable(name, original, config);
            return replacement == null ? original : replacement;
        });
    }

    private static Drawable replaceDrawable(String name, Drawable original, Bundle config) {
        if (config.getBoolean("signal_enabled", true)) {
            Matcher matcher = SIGNAL_LEVEL.matcher(name);
            if (matcher.matches()) {
                int level = Integer.parseInt(matcher.group(1));
                SignalStrengthDrawable replacement = new SignalStrengthDrawable(
                        level, config.getString("style", "android11"));
                copyDrawableTint(original, replacement);
                return replacement;
            }
        }

        if (config.getBoolean("type_icon_enabled", true)
                && (name.startsWith("stat_sys_data_fully_connected_lte")
                || name.startsWith("stat_sys_data_connected_lte"))) {
            String label = config.getString("label", "5G");
            if (label != null && !label.isEmpty() && !"LTE".equals(label)) {
                NetworkTypeDrawable replacement = new NetworkTypeDrawable(label);
                copyDrawableTint(original, replacement);
                return replacement;
            }
        }
        return null;
    }

    private static void copyDrawableTint(Drawable source, Drawable target) {
        // SystemUI normally applies its tint to the returned Drawable after resource loading.
        // Copy alpha here; avoid Drawable tint getters which are absent from some compile stubs.
        try {
            target.setAlpha(source.getAlpha());
        } catch (Throwable ignored) {
            // Keep the replacement drawable usable on vendor implementations.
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
                    if ("android10".equals(style)) {
                        canvas.drawRect(x, top, right, 17f, paint);
                    } else {
                        canvas.drawRoundRect(x, top, right, 17f, radius, radius, paint);
                    }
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
