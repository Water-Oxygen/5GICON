package com.wateroxygen.fivegicon;

import android.content.ContentProvider;
import android.content.ContentValues;
import android.database.Cursor;
import android.net.Uri;
import android.os.Bundle;

public final class ConfigProvider extends ContentProvider {
    @Override public boolean onCreate() { return true; }

    @Override
    public Bundle call(String method, String arg, Bundle extras) {
        if ("get_config".equals(method) && getContext() != null) {
            android.content.SharedPreferences prefs =
                    getContext().getSharedPreferences("config", 0);
            Bundle result = new Bundle();
            result.putString("label", prefs.getString("label", "5G"));
            result.putString("style", prefs.getString("style", "android11"));
            result.putBoolean("signal_enabled", prefs.getBoolean("signal_enabled", true));
            result.putBoolean("type_icon_enabled", prefs.getBoolean("type_icon_enabled", true));
            return result;
        }
        return super.call(method, arg, extras);
    }

    @Override public Cursor query(Uri uri, String[] projection, String selection,
                                  String[] selectionArgs, String sortOrder) { return null; }
    @Override public String getType(Uri uri) { return null; }
    @Override public Uri insert(Uri uri, ContentValues values) { return null; }
    @Override public int delete(Uri uri, String selection, String[] selectionArgs) { return 0; }
    @Override public int update(Uri uri, ContentValues values, String selection,
                                String[] selectionArgs) { return 0; }
}