package com.example.gartek;

import android.content.Context;
import android.content.SharedPreferences;

public final class GardenPrefs {

    public static final String PREFS_NAME = "gartek_prefs";
    public static final String KEY_DARK_MODE = "dark_mode";
    public static final String KEY_CONNECTION_MODE = "connection_mode";
    public static final String KEY_FIREBASE_URL = "firebase_url";
    public static final String KEY_ESP32_IP = "esp32_ip";
    public static final String KEY_WIFI_SSID = "wifi_ssid";
    public static final String KEY_NOTIF_PUMP = "notif_pump";
    public static final String KEY_NOTIF_DRY = "notif_dry";
    public static final String KEY_SCHED_HOLIDAY = "sched_holiday";

    public static final String MODE_FIREBASE = "firebase";
    public static final String MODE_LOCAL = "local";

    public static final String DEFAULT_FIREBASE_URL =
            "https://gartek-69d6c-default-rtdb.asia-southeast1.firebasedatabase.app";
    public static final String DEFAULT_IP = "10.228.60.47";
    public static final String DEFAULT_SSID = "sosis solo";

    private GardenPrefs() {}

    private static SharedPreferences prefs(Context ctx) {
        return ctx.getApplicationContext().getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
    }

    public static boolean isDarkMode(Context ctx) {
        return prefs(ctx).getBoolean(KEY_DARK_MODE, false);
    }

    public static void setDarkMode(Context ctx, boolean enabled) {
        prefs(ctx).edit().putBoolean(KEY_DARK_MODE, enabled).apply();
    }

    public static String getConnectionMode(Context ctx) {
        String mode = prefs(ctx).getString(KEY_CONNECTION_MODE, MODE_FIREBASE);
        return MODE_LOCAL.equals(mode) ? MODE_LOCAL : MODE_FIREBASE;
    }

    public static void setConnectionMode(Context ctx, String mode) {
        prefs(ctx).edit().putString(KEY_CONNECTION_MODE,
                MODE_LOCAL.equals(mode) ? MODE_LOCAL : MODE_FIREBASE).apply();
    }

    public static boolean isFirebaseMode(Context ctx) {
        return MODE_FIREBASE.equals(getConnectionMode(ctx));
    }

    public static String getFirebaseUrl(Context ctx) {
        String url = prefs(ctx).getString(KEY_FIREBASE_URL, DEFAULT_FIREBASE_URL);
        String normalized = Esp32ApiClient.normalizeFirebaseUrl(url);
        return normalized.isEmpty() ? DEFAULT_FIREBASE_URL : normalized;
    }

    public static void setFirebaseUrl(Context ctx, String url) {
        prefs(ctx).edit().putString(KEY_FIREBASE_URL, Esp32ApiClient.normalizeFirebaseUrl(url)).apply();
    }

    public static String getEsp32Ip(Context ctx) {
        return Esp32ApiClient.normalizeIp(prefs(ctx).getString(KEY_ESP32_IP, DEFAULT_IP));
    }

    public static void setEsp32Ip(Context ctx, String ip) {
        prefs(ctx).edit().putString(KEY_ESP32_IP, Esp32ApiClient.normalizeIp(ip)).apply();
    }

    public static String getWifiSsid(Context ctx) {
        String ssid = prefs(ctx).getString(KEY_WIFI_SSID, DEFAULT_SSID);
        return (ssid == null || ssid.trim().isEmpty()) ? DEFAULT_SSID : ssid.trim();
    }

    public static void setWifiSsid(Context ctx, String ssid) {
        prefs(ctx).edit().putString(KEY_WIFI_SSID, ssid == null ? "" : ssid.trim()).apply();
    }

    public static boolean isNotifPumpEnabled(Context ctx) {
        return prefs(ctx).getBoolean(KEY_NOTIF_PUMP, true);
    }

    public static void setNotifPumpEnabled(Context ctx, boolean enabled) {
        prefs(ctx).edit().putBoolean(KEY_NOTIF_PUMP, enabled).apply();
    }

    public static boolean isNotifDryEnabled(Context ctx) {
        return prefs(ctx).getBoolean(KEY_NOTIF_DRY, true);
    }

    public static void setNotifDryEnabled(Context ctx, boolean enabled) {
        prefs(ctx).edit().putBoolean(KEY_NOTIF_DRY, enabled).apply();
    }

    public static boolean getScheduleFlag(Context ctx, String key, boolean defaultVal) {
        return prefs(ctx).getBoolean(key, defaultVal);
    }

    public static void setScheduleFlag(Context ctx, String key, boolean value) {
        prefs(ctx).edit().putBoolean(key, value).apply();
    }
}
