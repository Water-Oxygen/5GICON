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
import android.os.Build;
import android.os.Bundle;
import android.os.SystemClock;
import android.telephony.TelephonyDisplayInfo;
import android.util.Log;

import java.lang.reflect.Constructor;
import java.lang.reflect.Method;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import io.github.libxposed.api.XposedModule;
import io.github.libxposed.api.XposedModuleInterface.SystemServerStartingParam;

/**
 * Display-only network branding and signal icon customization.
 * No ServiceState, radio, modem, or network registration values are changed.
 */
public final class MainHook extends XposedModule {
    private static final String TAG = "5GICON";
    private static final String SYSTEM_UI = "com.android.systemui";
    private static final String PHONE = "com.android.phone";
    private static final Uri CONFIG_URI =
            Uri.parse("content://com.wateroxygen.fivegicon.settings");
    private static final Pattern SIGNAL_LEVEL = Pattern.compile(
            "(?:stat_sys_r?_?signal_|ic_qs_signal_(?:full_)?)([0-4])(?:_fully)?");
    private static volatile Bundle cachedConfig;
    private static volatile long cachedConfigAt;

    @Override
    public void onModuleLoaded(ModuleLoadedParam param) {
        log(Log.INFO, "Module loaded, libxposed API " + getApiVersion());
    }

    @Override
    public void onPackageReady(PackageReadyParam param) {
        String packageName = param.getPackageName();
        if (SYSTEM_UI.equals(packageName)) {
            installSystemUiDrawableHooks();
            installDisplayTypeHook("SystemUI");
        } else if (PHONE.equals(packageName)) {
            installDisplayTypeHook("Phone");
        }
    }

    @Override
    public void onSystemServerStarting(SystemServerStartingParam param) {
        installTelephonyRegistryHook(param.getClassLoader());
    }

    /**
     * Hook every public Resources drawable overload. ROMs differ in which
     * overload they call; limiting this to the Theme overload misses common
     * Android 11 and vendor call paths.
     */
    private void installSystemUiDrawableHooks() {
        int installed = 0;
        for (Method method : Resources.class.getDeclaredMethods()) {
            String name = method.getName();
            if (!("getDrawable".equals(name) || "getDrawableForDensity".equals(name))) {
                continue;
            }
            Class<?>[] args = method.getParameterTypes();
            if (args.length == 0 || args[0] != int.class) continue;
            try {
                hook(method).intercept(chain -> {
                    Drawable original = (Drawable) chain.proceed();
                    if (original == null) return null;
                    Resources resources = (Resources) chain.getThisObject();
                    int resourceId = (Integer) chain.getArg(0);
                    String entryName;
                    try {
                        entryName = resources.getResourceEntryName(resourceId);
                    } catch (Throwable ignored) {
                        return original;
                    }
                    return replaceDrawable(entryName, original, readConfig(currentApplication()));
                });
                installed++;
            } catch (Throwable t) {
                log(Log.WARN, "Cannot hook Resources." + name + signature(args), t);
            }
        }

        // ResourcesImpl is the lower-level path used by some framework builds.
        // Hooking it is best-effort because its signature is hidden and vendor-specific.
        try {
            Class<?> impl = Class.forName("android.content.res.ResourcesImpl");
            for (Method method : impl.getDeclaredMethods()) {
                if (!"loadDrawable".equals(method.getName())) continue;
                try {
                    hook(method).intercept(chain -> {
                        Drawable original = (Drawable) chain.proceed();
                        if (original == null) return null;
                        Object[] args = chain.getArgs().toArray(new Object[0]);
                        int id = -1;
                        for (Object arg : args) {
                            if (arg != null && arg.getClass().getName().equals(
                                    "android.util.TypedValue")) {
                                try {
                                    id = arg.getClass().getField("resourceId").getInt(arg);
                                } catch (Throwable ignored) { }
                                break;
                            }
                        }
                        if (id == 0 || id == -1) return original;
                        try {
                            Resources res = (Resources) args[0];
                            String entry = res.getResourceEntryName(id);
                            return replaceDrawable(entry, original,
                                    readConfig(currentApplication()));
                        } catch (Throwable ignored) {
                            return original;
                        }
                    });
                    installed++;
                } catch (Throwable t) {
                    log(Log.DEBUG, "ResourcesImpl.loadDrawable hook unavailable", t);
                }
            }
        } catch (Throwable ignored) {
            log(Log.DEBUG, "ResourcesImpl not present; using Resources hooks");
        }
        log(Log.INFO, "Installed " + installed + " drawable hooks in SystemUI");
    }

    private static String signature(Class<?>[] types) {
        StringBuilder out = new StringBuilder("(");
        for (int i = 0; i < types.length; i++) {
            if (i > 0) out.append(',');
            out.append(types[i].getSimpleName());
        }
        return out.append(')').toString();
    }

    private void installTelephonyRegistryHook(ClassLoader loader) {
        try {
            Class<?> registry = Class.forName(
                    "com.android.server.TelephonyRegistry", false, loader);
            Method target = null;
            for (Method method : registry.getDeclaredMethods()) {
                Class<?>[] types = method.getParameterTypes();
                if ("notifyDisplayInfoChanged".equals(method.getName())
                        && types.length == 3
                        && TelephonyDisplayInfo.class.isAssignableFrom(types[2])) {
                    target = method;
                    break;
                }
            }
            if (target == null) {
                log(Log.WARN, "TelephonyRegistry.notifyDisplayInfoChanged not found");
                return;
            }
            hook(target).intercept(chain -> {
                Object original = chain.getArg(2);
                if (original == null) return chain.proceed();
                Bundle config = readConfig(currentApplication());
                if (!config.getBoolean("type_icon_enabled", true)) return chain.proceed();

                int override = getOverrideType(config.getString("label", "5G"));
                if (override < 0) return chain.proceed();
                try {
                    Method getNetworkType = original.getClass().getDeclaredMethod(
                            "getNetworkType");
                    int networkType = (Integer) getNetworkType.invoke(original);
                    Constructor<?> constructor = original.getClass().getDeclaredConstructor(
                            int.class, int.class);
                    constructor.setAccessible(true);
                    Object replacement = constructor.newInstance(networkType, override);
                    Object[] args = chain.getArgs().toArray(new Object[0]);
                    args[2] = replacement;
                    return chain.proceed(args);
                } catch (Throwable t) {
                    log(Log.WARN, "Could not create display-only TelephonyDisplayInfo", t);
                    return chain.proceed();
                }
            });
            log(Log.INFO, "Installed system_server TelephonyRegistry hook");
        } catch (Throwable t) {
            log(Log.WARN, "Could not hook system_server TelephonyRegistry", t);
        }
    }

    private void installDisplayTypeHook(String process) {
        try {
            Method getter = TelephonyDisplayInfo.class.getDeclaredMethod(
                    "getOverrideNetworkType");
            hook(getter).intercept(chain -> {
                int original = (Integer) chain.proceed();
                Bundle config = readConfig(currentApplication());
                if (!config.getBoolean("type_icon_enabled", true)) return original;
                int override = getOverrideType(config.getString("label", "5G"));
                return override < 0 ? original : override;
            });
            log(Log.INFO, "Installed " + process + " display-info fallback hook");
        } catch (Throwable t) {
            log(Log.WARN, process + " display-info hook unavailable", t);
        }
    }

    /**
     * Android 11 values: LTE_CA=1, NR_NSA=3, NR_NSA_MMWAVE=4.
     * Android 12+: NR_ADVANCED=5 is the supported 5G+ branding value.
     * 4G/LTE explicitly clear the override to NONE (0).
     */
    static int getOverrideType(String label) {
        if ("5G+".equals(label)) return Build.VERSION.SDK_INT >= 31 ? 5 : 4;
        if ("5G".equals(label) || "NR".equals(label)) return 3;
        if ("4G+".equals(label)) return 1;
        if ("4G".equals(label) || "LTE".equals(label)) return 0;
        return -1;
    }

    private static Drawable replaceDrawable(String resourceName, Drawable original,
                                             Bundle config) {
        if (resourceName == null || original == null) return original;
        if (config.getBoolean("signal_enabled", true)) {
            Matcher matcher = SIGNAL_LEVEL.matcher(resourceName);
            if (matcher.matches()) {
                int level = Integer.parseInt(matcher.group(1));
                SignalStrengthDrawable replacement = new SignalStrengthDrawable(
                        level, config.getString("style", "android11"));
                copyAppearance(original, replacement);
                return replacement;
            }
        }

        if (config.getBoolean("type_icon_enabled", true)
                && isNetworkTypeResource(resourceName)) {
            String label = config.getString("label", "5G");
            if (label != null && !label.isEmpty()) {
                NetworkTypeDrawable replacement = new NetworkTypeDrawable(label);
                copyAppearance(original, replacement);
                return replacement;
            }
        }
        return original;
    }

    private static boolean isNetworkTypeResource(String name) {
        String value = name.toLowerCase(Locale.ROOT);
        if (value.startsWith("stat_sys_data_")) {
            return containsAny(value, "_lte", "_4g", "_5g", "_nr", "_3g",
                    "_hspa", "_hspap", "_edge", "_gprs", "_iwlan");
        }
        return value.startsWith("stat_sys_5g")
                || value.startsWith("stat_sys_4g")
                || value.startsWith("ic_5g")
                || value.startsWith("ic_4g")
                || value.startsWith("ic_nr");
    }

    private static boolean containsAny(String value, String... tokens) {
        for (String token : tokens) if (value.contains(token)) return true;
        return false;
    }

    private static void copyAppearance(Drawable source, Drawable target) {
        try {
            target.setAlpha(source.getAlpha());
            target.setColorFilter(source.getColorFilter());
            target.setLevel(source.getLevel());
            target.setState(source.getState());
        } catch (Throwable ignored) {
            // Keep the custom drawable usable across vendor Drawable classes.
        }
    }

    private static Context currentApplication() {
        try {
            Class<?> threadClass = Class.forName("android.app.ActivityThread");
            Method appMethod = threadClass.getDeclaredMethod("currentApplication");
            appMethod.setAccessible(true);
            Context app = (Context) appMethod.invoke(null);
            if (app != null) return app;

            Method currentThread = threadClass.getDeclaredMethod("currentActivityThread");
            currentThread.setAccessible(true);
            Object thread = currentThread.invoke(null);
            if (thread != null) {
                Method systemContext = threadClass.getDeclaredMethod("getSystemContext");
                systemContext.setAccessible(true);
                return (Context) systemContext.invoke(thread);
            }
        } catch (Throwable ignored) { }
        return null;
    }

    /** Cache binder-backed provider reads briefly to avoid work on every icon draw. */
    private static Bundle readConfig(Context context) {
        long now = SystemClock.elapsedRealtime();
        Bundle snapshot = cachedConfig;
        if (snapshot != null && now - cachedConfigAt < 1200L) return new Bundle(snapshot);
        synchronized (MainHook.class) {
            snapshot = cachedConfig;
            if (snapshot != null && now - cachedConfigAt < 1200L) {
                return new Bundle(snapshot);
            }
            Bundle result = new Bundle();
            result.putString("label", "5G");
            result.putString("style", "android11");
            result.putBoolean("signal_enabled", true);
            result.putBoolean("type_icon_enabled", true);
            if (context != null) {
                try {
                    Bundle supplied = context.getContentResolver().call(
                            CONFIG_URI, "get_config", null, null);
                    if (supplied != null) result = new Bundle(supplied);
                } catch (Throwable t) {
                    Log.w(TAG, "Settings provider read failed; using cached/default config", t);
                    if (snapshot != null) result = new Bundle(snapshot);
                }
            } else if (snapshot != null) {
                result = new Bundle(snapshot);
            }
            cachedConfig = new Bundle(result);
            cachedConfigAt = now;
            return result;
        }
    }

    private void log(int priority, String message) {
        Log.println(priority, TAG, message);
    }

    private void log(int priority, String message, Throwable error) {
        Log.println(priority, TAG, message + ": " + Log.getStackTraceString(error));
    }

    public static final class SignalStrengthDrawable extends Drawable {
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final int level;
        private final String style;

        SignalStrengthDrawable(int level, String style) {
            this(level, style, Color.WHITE);
        }

        SignalStrengthDrawable(int level, String style, int color) {
            this.level = Math.max(0, Math.min(4, level));
            this.style = style == null ? "android11" : style;
            paint.setColor(color);
            paint.setStyle(Paint.Style.FILL);
            paint.setStrokeCap(Paint.Cap.ROUND);
            paint.setStrokeJoin(Paint.Join.ROUND);
        }

        @Override public void draw(Canvas canvas) {
            Rect b = getBounds();
            if (b.width() <= 0 || b.height() <= 0) return;
            int save = canvas.save();
            canvas.translate(b.left, b.top);
            canvas.scale(b.width() / 24f, b.height() / 18f);
            // Fill nearly the entire drawable viewport. The previous 3.4px bars
            // occupied barely 17px of a 24px canvas and looked tiny in the
            // compact status bar on small watch displays.
            float[] heights = {7.0f, 10.0f, 13.5f, 17.0f};
            float gap = "android12".equals(style) ? 0.65f : 0.45f;
            float barWidth = "android14".equals(style) ? 4.9f : 4.8f;
            float x = 0.45f;
            for (int i = 0; i < 4; i++) {
                float top = 17f - heights[i];
                float right = x + barWidth;
                boolean active = i < level;
                paint.setStyle(active ? Paint.Style.FILL : Paint.Style.STROKE);
                paint.setStrokeWidth(1.0f);
                float radius;
                if ("android10".equals(style)) {
                    radius = 0f;
                    if (active) canvas.drawRect(x, top, right, 17f, paint);
                    else canvas.drawRect(x, top, right, 17f, paint);
                } else if ("android12".equals(style)) {
                    radius = barWidth / 2f;
                    canvas.drawRoundRect(x, top, right, 17f, radius, radius, paint);
                } else if ("android13".equals(style)) {
                    Path path = new Path();
                    path.moveTo(x + 0.8f, 17f);
                    path.lineTo(x + 1.2f, top);
                    path.lineTo(right, top);
                    path.lineTo(right - 0.4f, 17f);
                    path.close();
                    if (active) canvas.drawPath(path, paint);
                    else {
                        paint.setStyle(Paint.Style.STROKE);
                        canvas.drawPath(path, paint);
                    }
                } else if ("android14".equals(style)) {
                    radius = 0.65f;
                    canvas.drawRoundRect(x, top, right, 17f, radius, radius, paint);
                    if (!active) {
                        paint.setStyle(Paint.Style.FILL);
                        canvas.drawCircle((x + right) / 2f, 17f, 0.45f, paint);
                    }
                } else if ("android15".equals(style)) {
                    radius = 1.5f;
                    canvas.drawRoundRect(x, top, right, 17f, radius, radius, paint);
                    if (active) {
                        paint.setStyle(Paint.Style.FILL);
                        canvas.drawRect(x, 15.5f, right, 17f, paint);
                    }
                } else if ("android16".equals(style)) {
                    Path path = new Path();
                    path.moveTo(x, 17f);
                    path.lineTo(x, top + 1.6f);
                    path.quadTo(x, top, x + 1.6f, top);
                    path.lineTo(right, top);
                    path.lineTo(right, 17f);
                    path.close();
                    if (active) canvas.drawPath(path, paint);
                    else {
                        paint.setStyle(Paint.Style.STROKE);
                        canvas.drawPath(path, paint);
                    }
                } else {
                    radius = 0.9f;
                    canvas.drawRoundRect(x, top, right, 17f, radius, radius, paint);
                }
                x += barWidth + gap;
            }
            canvas.restoreToCount(save);
        }

        @Override public void setAlpha(int alpha) {
            paint.setAlpha(alpha);
            invalidateSelf();
        }
        @Override public void setColorFilter(android.graphics.ColorFilter filter) {
            paint.setColorFilter(filter);
            invalidateSelf();
        }
        @Override public int getOpacity() { return android.graphics.PixelFormat.TRANSLUCENT; }
        @Override public int getIntrinsicWidth() { return 30; }
        @Override public int getIntrinsicHeight() { return 22; }
    }

    public static final class NetworkTypeDrawable extends Drawable {
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final String label;

        NetworkTypeDrawable(String label) {
            this.label = label == null ? "" : label;
            paint.setColor(Color.WHITE);
            paint.setTypeface(android.graphics.Typeface.create(
                    "sans-serif-condensed", android.graphics.Typeface.BOLD));
            paint.setTextAlign(Paint.Align.CENTER);
        }

        @Override public void draw(Canvas canvas) {
            Rect b = getBounds();
            if (b.width() <= 0 || b.height() <= 0 || label.isEmpty()) return;
            int save = canvas.save();
            canvas.translate(b.left, b.top);
            canvas.scale(b.width() / 24f, b.height() / 18f);
            float size = label.length() >= 4 ? 7.5f : label.length() == 3 ? 9f : 10f;
            paint.setTextSize(size);
            Paint.FontMetrics fm = paint.getFontMetrics();
            canvas.drawText(label, 12f, 9f - (fm.ascent + fm.descent) / 2f, paint);
            canvas.restoreToCount(save);
        }

        @Override public void setAlpha(int alpha) {
            paint.setAlpha(alpha);
            invalidateSelf();
        }
        @Override public void setColorFilter(android.graphics.ColorFilter filter) {
            paint.setColorFilter(filter);
            invalidateSelf();
        }
        @Override public int getOpacity() { return android.graphics.PixelFormat.TRANSLUCENT; }
        @Override public int getIntrinsicWidth() { return 24; }
        @Override public int getIntrinsicHeight() { return 18; }
    }
}
