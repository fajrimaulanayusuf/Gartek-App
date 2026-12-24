package com.example.gartek;

import android.os.Handler;
import android.os.Looper;

import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public class Esp32ApiClient {

    public interface Callback<T> {
        void onSuccess(T result);
        void onError(String message);
    }

    private static final int CONNECT_TIMEOUT_MS = 2500;
    private static final int READ_TIMEOUT_MS = 2500;

    private final ExecutorService executor = Executors.newSingleThreadExecutor();
    private final Handler mainHandler = new Handler(Looper.getMainLooper());

    public static String normalizeIp(String raw) {
        if (raw == null) return "";
        String cleaned = raw.trim();
        if (cleaned.startsWith("http://")) {
            cleaned = cleaned.substring(7);
        } else if (cleaned.startsWith("https://")) {
            cleaned = cleaned.substring(8);
        }
        int slash = cleaned.indexOf('/');
        if (slash >= 0) {
            cleaned = cleaned.substring(0, slash);
        }
        return cleaned.trim();
    }

    public void fetchStatus(String ip, Callback<GardenStatus> callback) {
        String host = normalizeIp(ip);
        if (host.isEmpty()) {
            postError(callback, "Alamat IP ESP32 kosong");
            return;
        }
        executor.execute(() -> {
            try {
                String body = httpGet("http://" + host + "/status");
                JSONObject json = new JSONObject(body);
                GardenStatus status = new GardenStatus(
                        json.optInt("soil", 0),
                        json.optInt("raw", 0),
                        json.optDouble("temp", 0.0),
                        json.optDouble("hum", 0.0),
                        json.optInt("threshold", 35),
                        json.optBoolean("auto", true),
                        json.optBoolean("pump", false),
                        json.optLong("uptime", 0L)
                );
                postSuccess(callback, status);
            } catch (Exception e) {
                postError(callback, e.getMessage() != null ? e.getMessage() : "Gagal terhubung ke ESP32");
            }
        });
    }

    public void setAuto(String ip, boolean enabled, Callback<Void> callback) {
        sendControl(ip, "/setAuto?state=" + (enabled ? "1" : "0"), callback);
    }

    public void setPump(String ip, boolean enabled, Callback<Void> callback) {
        sendControl(ip, "/setPump?state=" + (enabled ? "1" : "0"), callback);
    }

    private void sendControl(String ip, String path, Callback<Void> callback) {
        String host = normalizeIp(ip);
        if (host.isEmpty()) {
            postError(callback, "Alamat IP ESP32 kosong");
            return;
        }
        executor.execute(() -> {
            try {
                httpGet("http://" + host + path);
                postSuccess(callback, null);
            } catch (Exception e) {
                postError(callback, e.getMessage() != null ? e.getMessage() : "Gagal mengirim perintah");
            }
        });
    }

    private String httpGet(String urlString) throws Exception {
        HttpURLConnection conn = null;
        try {
            URL url = new URL(urlString);
            conn = (HttpURLConnection) url.openConnection();
            conn.setRequestMethod("GET");
            conn.setConnectTimeout(CONNECT_TIMEOUT_MS);
            conn.setReadTimeout(READ_TIMEOUT_MS);
            conn.setUseCaches(false);

            int code = conn.getResponseCode();
            if (code < 200 || code >= 300) {
                throw new Exception("HTTP " + code);
            }

            try (BufferedReader reader = new BufferedReader(
                    new InputStreamReader(conn.getInputStream(), StandardCharsets.UTF_8))) {
                StringBuilder sb = new StringBuilder();
                String line;
                while ((line = reader.readLine()) != null) {
                    sb.append(line);
                }
                return sb.toString();
            }
        } finally {
            if (conn != null) {
                conn.disconnect();
            }
        }
    }

    private <T> void postSuccess(Callback<T> callback, T result) {
        if (callback != null) {
            mainHandler.post(() -> callback.onSuccess(result));
        }
    }

    private <T> void postError(Callback<T> callback, String message) {
        if (callback != null) {
            mainHandler.post(() -> callback.onError(message));
        }
    }
}
