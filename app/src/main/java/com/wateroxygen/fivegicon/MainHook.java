package com.wateroxygen.fivegicon;

import android.content.Context;
import android.net.Uri;
import android.os.Bundle;
import android.text.TextUtils;
import android.widget.TextView;

import de.robv.android.xposed.IXposedHookLoadPackage;
import de.robv.android.xposed.XC_MethodHook;
import de.robv.android.xposed.XposedBridge;
import de.robv.android.xposed.callbacks.XC_LoadPackage;

public final class MainHook implements IXposedHookLoadPackage {
    private static final String SYSTEM_UI = "com.android.systemui";
    private static final Uri CONFIG_URI =
            Uri.parse("content://com.wateroxygen.fivegicon.settings");

    @Override
    public void handleLoadPackage(final XC_LoadPackage.LoadPackageParam lpparam) {
        if (!SYSTEM_UI.equals(lpparam.packageName)) return;

        XposedBridge.hookAllMethods(TextView.class, "setText", new XC_MethodHook() {
            @Override
            protected void afterHookedMethod(MethodHookParam param) {
                if (param.args == null || param.args.length == 0
                        || !(param.args[0] instanceof CharSequence)) return;

                CharSequence supplied = (CharSequence) param.args[0];
                if (!"LTE".contentEquals(supplied.toString().trim())) return;

                TextView view = (TextView) param.thisObject;
                String label = readConfiguredLabel(view.getContext());
                if (TextUtils.isEmpty(label) || "LTE".equals(label)) return;

                // The replacement is 5G/NR, so the nested setText call won't match again.
                view.setText(label);
            }
        });

        XposedBridge.log("5GICON: SystemUI hook installed for target crDroid");
    }

    private String readConfiguredLabel(Context context) {
        try {
            Bundle result = context.getContentResolver().call(
                    CONFIG_URI, "get_label", null, null);
            if (result != null) {
                String label = result.getString("label");
                if ("5G".equals(label) || "NR".equals(label)) return label;
            }
        } catch (Throwable t) {
            XposedBridge.log("5GICON: unable to read setting: " + t);
        }
        return "5G";
    }
}
