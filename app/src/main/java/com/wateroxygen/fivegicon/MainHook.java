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

import java.lang.reflect.Constructor;
import java.lang.reflect.Method;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import io.github.libxposed.api.XposedModule;
import io.github.libxposed.api.XposedModuleInterface.SystemServerStartingParam;

/**
 * Applies the configured display-network override at the system-server
 * TelephonyRegistry boundary, with process-local fallbacks for Phone and
 * SystemUI. The underlying modem/network registration is never changed.
 */
public final class MainHook extends XposedModule {
    private static final String TAG = "5GICON";
    private static final String SYSTEM_UI = "com.android.systemui";
    private static final String PHONE = "com.android.phone";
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
        String packageName = param.getPackageName();

        if (SYSTEM_UI.equals(packageName)) {
            installSystemUiDrawableHooks();
            installDisplayTypeHook("SystemUI");
        } else if (PHONE.equals(packageName)) {
            // Phone process fallback: ensure its own display-info reads use the
            // same branding override before the value reaches system_server.
            installDisplayTypeHook("Phone");
        }
    }

    @Override
    public void onSystemServerStarting(SystemServerStartingParam param) {
        installTelephonyRegistryHook(param.getClassLoader());
    }

    private void installSystemUiDrawableHooks() {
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
        log(Log.INFO, TAG, "Installed " + installed + " SystemUI drawable resource hooks");
    }

    /**
     * Main path: intercept the display-info notification before
     * TelephonyRegistry stores it and forwards it to listeners. This is the
     * system-wide display/branding signal, not a change to ServiceState or
     * the modem's real network type.
     */
    private void installTelephonyRegistryHook(ClassLoader systemServerLoader) {
        try {
            Class<?> registryClass = Class.forName(
                    "com.android.server.TelephonyRegistry", false, systemServerLoader);
            Method target = null;
            for (Method method : registryClass.getDeclaredMethods()) {
                Class<?>[] types = method.getParameterTypes();
                if ("notifyDisplayInfoChanged".equals(method.getName())
                        && types.length == 3
                        && "android.telephony.TelephonyDisplayInfo".equals(types[2].getName())) {
                    target = method;
                    break;
                }
            }
            if (target == null) {
                log(Log.WARN, TAG, "TelephonyRegistry.notifyDisplayInfoChanged not found");
                return;
            }

            hook(target).intercept(chain -> {
                Object originalInfo = chain.getArg(2);
                if (originalInfo == null) return chain.proceed();

                Bundle config = readConfig(currentApplication());
                if (!config.getBoolean("type_icon_enabled", true)) {
                    return chain.proceed();
                }

                String label = config.getString("label", "5G");
                int overrideType = getOverrideType(label);
                if (overrideType < 0) return chain.proceed();

                try {
                    Class<?> infoClass = originalInfo.getClass();
                    Method getNetworkType = infoClass.getDeclaredMethod("getNetworkType");
                    int networkType = (Integer) getNetworkType.invoke(originalInfo);
                    Constructor<?> constructor = infoClass.getDeclaredConstructor(
                            int.class, int.class);
                    constructor.setAccessible(true);
                    Object replacement = constructor.newInstance(networkType, overrideType);

                    Object[] args = chain.getArgs().toArray(new Object[0]);
                    args[2] = replacement;
                    return chain.proceed(args);
                } catch (Throwable t) {
                    log(Log.WARN, TAG, "Cannot create overridden TelephonyDisplayInfo", t);
                    return chain.proceed();
                }
            });
            log(Log.INFO, TAG, "Installed system_server TelephonyRegistry display-info hook");
        } catch (Throwable t) {
            log(Log.WARN, TAG, "Cannot hook system_server TelephonyRegistry", t);
        }
    }

    /** Process-local fallback for Phone and SystemUI. */
    private void installDisplayTypeHook(String processLabel) {
        try {
            Method getter = TelephonyDisplayInfo.class.getDeclaredMethod("getOverrideNetworkType");
            hook(getter).intercept(chain -> {
                int original = (Integer) chain.proceed();
                Bundle config = readConfig(currentApplication());
                if (!config.getBoolean("type_icon_enabled", true)) return original;

                int overrideType = getOverrideType(config.getString("label", "5G"));
                return overrideType < 0 ? original : overrideType;
            });
            log(Log.INFO, TAG, "Installed " + processLabel + " TelephonyDisplayInfo fallback hook");
        } catch (Throwable t) {
            log(Log.WARN, TAG, processLabel + " TelephonyDisplayInfo hook unavailable", t);
        }
    }

    /** Returns -1 when the selected label should preserve the real override. */
    private static int getOverrideType(String label) {
        if ("5G+".equals(label)) return Build.VERSION.SDK_INT >= 31 ? 5 : 3;
        if ("5G".equals(label) || "NR".equals(label)) return 3;
        if ("4G+".equals(label)) return 1;
        return -1;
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
        try {
            target.setAlpha(source.getAlpha());
        } catch (Throwable ignored) {
            // Keep the replacement drawable usable on vendor implementations.
        }
    }

    /**
     * In system_server currentApplication() is normally null. Fall back to
     * ActivityThread's system context so the exported settings provider can
     * still be queried there.
     */
    private static Context currentApplication() {
        try {
            Class<?> activityThread = Class.forName("android.app.ActivityThread");
            Method method = activityThread.getDeclaredMethod("currentApplication");
            method.setAccessible(true);
            Context app = (Context) method.invoke(null);
            if (app != null) return app;

            Method currentThread = activityThread.getDeclaredMethod("currentActivityThread");
            currentThread.setAccessible(true);
            Object thread = currentThread.invoke(null);
            if (thread != null) {
                Method getSystemContext = activityThread.getDeclaredMethod("getSystemContext");
                getSystemContext.setAccessible(true);
                return (Context) getSystemContext.invoke(thread);
            }
        } catch (Throwable ignored) {
            // Settings fallback below remains available.
        }
        return null;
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
