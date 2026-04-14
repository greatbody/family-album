package com.greatbody.familyalbum;

import android.content.Context;
import android.content.SharedPreferences;
import android.text.TextUtils;

public final class AppPreferences {

    private static final String PREFS_NAME = "family_album_prefs";
    private static final String KEY_SERVER_URL = "server_url";
    private static final String DEFAULT_SERVER_URL = BuildConfig.DEFAULT_SERVER_URL;

    private AppPreferences() {
    }

    public static String getServerUrl(Context context) {
        SharedPreferences preferences = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
        return preferences.getString(KEY_SERVER_URL, DEFAULT_SERVER_URL);
    }

    public static void setServerUrl(Context context, String serverUrl) {
        SharedPreferences preferences = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
        preferences.edit().putString(KEY_SERVER_URL, normalizeServerUrl(serverUrl)).apply();
    }

    public static boolean hasServerUrl(Context context) {
        return !TextUtils.isEmpty(getServerUrl(context));
    }

    public static String normalizeServerUrl(String value) {
        if (value == null) {
            return "";
        }
        String trimmed = value.trim();
        while (trimmed.endsWith("/")) {
            trimmed = trimmed.substring(0, trimmed.length() - 1);
        }
        return trimmed;
    }
}
