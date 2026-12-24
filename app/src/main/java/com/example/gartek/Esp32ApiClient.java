package com.example.gartek;

import android.os.Handler;
import android.os.Looper;

import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.io.OutputStream;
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

    private static final int CONNECT_TIMEOUT_MS = 3500;
    private static final int READ_TIMEOUT_MS = 3500;

    private final ExecutorService pollExecutor = Executors.newSingleThreadExecutor();
    private final ExecutorService controlExecutor = Executors.newSingleThreadExecutor();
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

    public static String normalizeFirebaseUrl(String raw) {
        if (raw == null) return "";
        String cleaned = raw.trim();
        while (cleaned.endsWith("/")) {
            cleaned = cleaned.substring(0, cleaned.length() - 1);
        }
        if (!cleaned.isEmpty() && !cleaned.startsWith("https://") && !cleaned.startsWith("http://")) {
            cleaned = "https://" + cleaned;
        }
        return cleaned;
    }

    public void fetchStatus(String ip, Callback<GardenStatus> callback) {
        String host = normalizeIp(ip);
        if (host.isEmpty()) {
            postError(callback, "Alamat IP ESP32 kosong");
            return;
        }
        pollExecutor.execute(() -> {
            try {
                String body = httpRequest("http://" + host + "/status", "GET", null);
                JSONObject json = new JSONObject(body);
                postSuccess(callback, parseStatus(json));
            } catch (Exception e) {
                postError(callback, e.getMessage() != null ? e.getMessage() : "Gagal terhubung ke ESP32");
            }
        });
    }

    public void setAuto(String ip, boolean enabled, Callback<Void> callback) {
        sendLocalControl(ip, "/setAuto?state=" + (enabled ? "1" : "0"), callback);
    }

    public void setPump(String ip, boolean enabled, Callback<Void> callback) {
        sendLocalControl(ip, "/setPump?state=" + (enabled ? "1" : "0"), callback);
    }

    public void fetchFirebaseStatus(String baseUrl, Callback<GardenStatus> callback) {
        String url = normalizeFirebaseUrl(baseUrl);
        if (url.isEmpty()) {
            postError(callback, "URL Firebase kosong");
            return;
        }
        pollExecutor.execute(() -> {
            try {
                String body = httpRequest(url + "/gartek/status.json", "GET", null);
                if (body.trim().equals("null") || body.trim().isEmpty()) {
                    postError(callback, "Belum ada data dari ESP32 di Firebase");
                    return;
                }
                JSONObject json = new JSONObject(body);
                postSuccess(callback, parseStatus(json));
            } catch (Exception e) {
                postError(callback, e.getMessage() != null ? e.getMessage() : "Gagal membaca Firebase");
            }
        });
    }

    public void setFirebaseAuto(String baseUrl, boolean enabled, Callback<Void> callback) {
        sendFirebasePut(baseUrl, "/gartek/control/auto.json", Boolean.toString(enabled), callback);
    }

    public void setFirebasePump(String baseUrl, boolean enabled, Callback<Void> callback) {
        sendFirebasePut(baseUrl, "/gartek/control/pump.json", Boolean.toString(enabled), callback);
    }

    private GardenStatus parseStatus(JSONObject json) {
        return new GardenStatus(
                json.optInt("soil", 0),
                json.optInt("raw", 0),
                json.optDouble("temp", 0.0),
                json.optDouble("hum", 0.0),
                json.optInt("threshold", 35),
                json.optBoolean("auto", true),
                json.optBoolean("pump", false),
                json.optLong("uptime", 0L),
                json.optLong("lastSeen", 0L)
        );
    }

    private void sendLocalControl(String ip, String path, Callback<Void> callback) {
        String host = normalizeIp(ip);
        if (host.isEmpty()) {
            postError(callback, "Alamat IP ESP32 kosong");
            return;
        }
        controlExecutor.execute(() -> {
            try {
                httpRequest("http://" + host + path, "GET", null);
                postSuccess(callback, null);
            } catch (Exception e) {
                postError(callback, e.getMessage() != null ? e.getMessage() : "Gagal mengirim perintah");
            }
        });
    }

    private void sendFirebasePut(String baseUrl, String path, String jsonBody, Callback<Void> callback) {
        String url = normalizeFirebaseUrl(baseUrl);
        if (url.isEmpty()) {
            postError(callback, "URL Firebase kosong");
            return;
        }
        controlExecutor.execute(() -> {
            try {
                httpRequest(url + path, "PUT", jsonBody);
                postSuccess(callback, null);
            } catch (Exception e) {
                postError(callback, e.getMessage() != null ? e.getMessage() : "Gagal mengirim ke Firebase");
            }
        });
    }

    private String httpRequest(String urlString, String method, String jsonBody) throws Exception {
        HttpURLConnection conn = null;
        try {
            URL url = new URL(urlString);
            conn = (HttpURLConnection) url.openConnection();
            conn.setRequestMethod(method);
            conn.setConnectTimeout(CONNECT_TIMEOUT_MS);
            conn.setReadTimeout(READ_TIMEOUT_MS);
            conn.setUseCaches(false);
            conn.setRequestProperty("Connection", "keep-alive");

            if (jsonBody != null) {
                conn.setDoOutput(true);
                conn.setRequestProperty("Content-Type", "application/json; charset=UTF-8");
                try (OutputStream os = conn.getOutputStream()) {
                    os.write(jsonBody.getBytes(StandardCharsets.UTF_8));
                    os.flush();
                }
            }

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
