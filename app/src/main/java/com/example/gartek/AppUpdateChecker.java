package com.example.gartek;

import android.app.Activity;
import android.content.Intent;
import android.content.pm.PackageInfo;
import android.net.Uri;
import android.os.Build;
import android.os.Environment;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.widget.Toast;

import androidx.appcompat.app.AlertDialog;
import androidx.core.content.FileProvider;

import com.google.android.material.dialog.MaterialAlertDialogBuilder;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public final class AppUpdateChecker {

    private static final String LATEST_RELEASE_API =
            "https://api.github.com/repos/fajrimaulanayusuf/Gartek-App/releases/latest";

    private static final ExecutorService EXECUTOR = Executors.newSingleThreadExecutor();
    private static final Handler MAIN_HANDLER = new Handler(Looper.getMainLooper());

    private AppUpdateChecker() {}

    public static void checkForUpdate(Activity activity, boolean manualTrigger) {
        if (activity == null || activity.isFinishing()) return;

        EXECUTOR.execute(() -> {
            try {
                String jsonStr = fetchText(LATEST_RELEASE_API);
                JSONObject release = new JSONObject(jsonStr);
                String tagName = release.optString("tag_name", "").trim();
                String notes = release.optString("body", "").trim();

                String apkUrl = null;
                JSONArray assets = release.optJSONArray("assets");
                if (assets != null) {
                    for (int i = 0; i < assets.length(); i++) {
                        JSONObject asset = assets.optJSONObject(i);
                        if (asset == null) continue;
                        String name = asset.optString("name", "").toLowerCase();
                        if (name.endsWith(".apk")) {
                            apkUrl = asset.optString("browser_download_url", "");
                            break;
                        }
                    }
                }

                String currentVersion = getCurrentVersionName(activity);
                if (tagName.isEmpty() || apkUrl == null || apkUrl.isEmpty()) {
                    if (manualTrigger) {
                        postToast(activity, "Belum ada file APK di GitHub Releases.");
                    }
                    return;
                }

                if (isNewerVersion(tagName, currentVersion)) {
                    final String finalUrl = apkUrl;
                    final String finalNotes = notes.isEmpty()
                            ? "Versi terbaru " + tagName + " siap diunduh dan diinstal."
                            : notes;
                    MAIN_HANDLER.post(() -> {
                        if (!activity.isFinishing() && !activity.isDestroyed()) {
                            showUpdateDialog(activity, tagName, finalNotes, finalUrl);
                        }
                    });
                } else if (manualTrigger) {
                    postToast(activity, "Aplikasi sudah versi terbaru (" + currentVersion + ").");
                }
            } catch (Exception e) {
                if (manualTrigger) {
                    postToast(activity, "Gagal cek update: pastikan HP terhubung ke internet.");
                }
            }
        });
    }

    private static void showUpdateDialog(Activity activity, String versionTag, String notes, String apkUrl) {
        new MaterialAlertDialogBuilder(activity)
                .setTitle("Update Tersedia (" + versionTag + ")")
                .setMessage(notes)
                .setPositiveButton("Update Sekarang", (dialog, which) -> startDownloadAndInstall(activity, apkUrl))
                .setNegativeButton("Nanti", null)
                .show();
    }

    private static void startDownloadAndInstall(Activity activity, String apkUrl) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O
                && !activity.getPackageManager().canRequestPackageInstalls()) {
            Toast.makeText(activity,
                    "Izinkan instalasi aplikasi dari sumber ini, lalu tekan Update lagi.",
                    Toast.LENGTH_LONG).show();
            Intent permIntent = new Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                    Uri.parse("package:" + activity.getPackageName()));
            activity.startActivity(permIntent);
            return;
        }

        AlertDialog progressDialog = new MaterialAlertDialogBuilder(activity)
                .setTitle("Mengunduh Update")
                .setMessage("Sedang mengunduh APK terbaru dari GitHub...")
                .setCancelable(false)
                .show();

        EXECUTOR.execute(() -> {
            HttpURLConnection conn = null;
            try {
                File dir = activity.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS);
                if (dir == null) {
                    throw new Exception("Direktori unduhan tidak tersedia");
                }
                File outFile = new File(dir, "Gartek-update.apk");
                if (outFile.exists() && !outFile.delete()) {
                    throw new Exception("Gagal membersihkan file update lama");
                }

                conn = openFollowingRedirects(apkUrl, 5);
                try (InputStream in = conn.getInputStream();
                     FileOutputStream out = new FileOutputStream(outFile)) {
                    byte[] buf = new byte[8192];
                    int read;
                    while ((read = in.read(buf)) != -1) {
                        out.write(buf, 0, read);
                    }
                    out.flush();
                }

                MAIN_HANDLER.post(() -> {
                    if (progressDialog.isShowing()) progressDialog.dismiss();
                    installApk(activity, outFile);
                });
            } catch (Exception e) {
                MAIN_HANDLER.post(() -> {
                    if (progressDialog.isShowing()) progressDialog.dismiss();
                    Toast.makeText(activity,
                            "Gagal mengunduh update: " + e.getMessage(),
                            Toast.LENGTH_LONG).show();
                });
            } finally {
                if (conn != null) conn.disconnect();
            }
        });
    }

    private static void installApk(Activity activity, File apkFile) {
        try {
            Uri apkUri = FileProvider.getUriForFile(
                    activity,
                    activity.getPackageName() + ".fileprovider",
                    apkFile
            );
            Intent installIntent = new Intent(Intent.ACTION_VIEW);
            installIntent.setDataAndType(apkUri, "application/vnd.android.package-archive");
            installIntent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_ACTIVITY_NEW_TASK);
            activity.startActivity(installIntent);
        } catch (Exception e) {
            Toast.makeText(activity, "Gagal membuka installer APK.", Toast.LENGTH_LONG).show();
        }
    }

    private static HttpURLConnection openFollowingRedirects(String urlStr, int maxRedirects) throws Exception {
        String current = urlStr;
        for (int i = 0; i <= maxRedirects; i++) {
            HttpURLConnection conn = (HttpURLConnection) new URL(current).openConnection();
            conn.setInstanceFollowRedirects(false);
            conn.setConnectTimeout(8000);
            conn.setReadTimeout(15000);
            conn.setRequestProperty("User-Agent", "Gartek-Android");
            int code = conn.getResponseCode();
            if (code == HttpURLConnection.HTTP_MOVED_TEMP
                    || code == HttpURLConnection.HTTP_MOVED_PERM
                    || code == HttpURLConnection.HTTP_SEE_OTHER
                    || code == 307
                    || code == 308) {
                String location = conn.getHeaderField("Location");
                conn.disconnect();
                if (location == null || location.isEmpty()) {
                    throw new Exception("Redirect kosong");
                }
                current = location;
                continue;
            }
            if (code < 200 || code >= 300) {
                conn.disconnect();
                throw new Exception("HTTP " + code);
            }
            return conn;
        }
        throw new Exception("Terlalu banyak redirect");
    }

    private static String fetchText(String urlStr) throws Exception {
        HttpURLConnection conn = null;
        try {
            conn = (HttpURLConnection) new URL(urlStr).openConnection();
            conn.setRequestMethod("GET");
            conn.setConnectTimeout(5000);
            conn.setReadTimeout(5000);
            conn.setRequestProperty("Accept", "application/vnd.github+json");
            conn.setRequestProperty("User-Agent", "Gartek-Android");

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
            if (conn != null) conn.disconnect();
        }
    }

    public static String getCurrentVersionName(Activity activity) {
        try {
            PackageInfo info = activity.getPackageManager().getPackageInfo(activity.getPackageName(), 0);
            return info.versionName != null ? info.versionName : "1.0";
        } catch (Exception e) {
            return "1.0";
        }
    }

    static boolean isNewerVersion(String remoteTag, String localVersion) {
        int[] remote = parseVersionParts(remoteTag);
        int[] local = parseVersionParts(localVersion);
        int len = Math.max(remote.length, local.length);
        for (int i = 0; i < len; i++) {
            int r = i < remote.length ? remote[i] : 0;
            int l = i < local.length ? local[i] : 0;
            if (r > l) return true;
            if (r < l) return false;
        }
        return false;
    }

    private static int[] parseVersionParts(String raw) {
        if (raw == null) return new int[]{0};
        String cleaned = raw.trim();
        if (cleaned.startsWith("v") || cleaned.startsWith("V")) {
            cleaned = cleaned.substring(1);
        }
        int dash = cleaned.indexOf('-');
        if (dash >= 0) {
            cleaned = cleaned.substring(0, dash);
        }
        String[] parts = cleaned.split("\\.");
        int[] nums = new int[parts.length];
        for (int i = 0; i < parts.length; i++) {
            try {
                nums[i] = Integer.parseInt(parts[i].replaceAll("[^0-9]", ""));
            } catch (NumberFormatException e) {
                nums[i] = 0;
            }
        }
        return nums;
    }

    private static void postToast(Activity activity, String msg) {
        MAIN_HANDLER.post(() -> {
            if (!activity.isFinishing() && !activity.isDestroyed()) {
                Toast.makeText(activity, msg, Toast.LENGTH_SHORT).show();
            }
        });
    }
}
