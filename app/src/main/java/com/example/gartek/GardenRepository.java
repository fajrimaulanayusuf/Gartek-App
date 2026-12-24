package com.example.gartek;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;

import java.text.SimpleDateFormat;
import java.util.Calendar;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.CopyOnWriteArrayList;

public class GardenRepository {

    public interface Listener {
        void onStateChanged(GardenStatus status, boolean connected, String errorMessage);
        void onQuickWaterTick(int secondsRemaining);
        void onAlert(String message);
    }

    private static final long POLL_INTERVAL_MS = 2000L;
    private static final long SAMPLE_SAVE_INTERVAL_MS = 60_000L;
    private static final long FIREBASE_STALE_MS = 25_000L;

    private static GardenRepository instance;

    private final Context appContext;
    private final Esp32ApiClient apiClient = new Esp32ApiClient();
    private final PumpLogDbHelper dbHelper;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final List<Listener> listeners = new CopyOnWriteArrayList<>();

    private boolean isPolling = false;
    private boolean isConnected = false;
    private GardenStatus lastStatus = null;
    private String lastError = null;
    private boolean requestInFlight = false;

    private boolean hasPreviousPumpState = false;
    private boolean previousPumpOn = false;
    private long pumpStartMs = 0L;
    private int pumpStartSoil = 0;
    private String pumpStartMode = "AUTO";
    private long lastSampleSavedMs = 0L;
    private boolean dryAlertSent = false;

    private int quickWaterRemaining = 0;

    private final Runnable pollRunnable = new Runnable() {
        @Override
        public void run() {
            if (!isPolling) return;
            pollNow();
            handler.postDelayed(this, POLL_INTERVAL_MS);
        }
    };

    private final Runnable quickWaterRunnable = new Runnable() {
        @Override
        public void run() {
            if (quickWaterRemaining <= 0) return;
            quickWaterRemaining--;
            notifyQuickWater(quickWaterRemaining);
            if (quickWaterRemaining <= 0) {
                stopQuickWaterInternal(true);
            } else {
                handler.postDelayed(this, 1000L);
            }
        }
    };

    private GardenRepository(Context context) {
        this.appContext = context.getApplicationContext();
        this.dbHelper = new PumpLogDbHelper(appContext);
    }

    public static synchronized GardenRepository getInstance(Context context) {
        if (instance == null) {
            instance = new GardenRepository(context);
        }
        return instance;
    }

    public PumpLogDbHelper getDbHelper() {
        return dbHelper;
    }

    public GardenStatus getLastStatus() {
        return lastStatus;
    }

    public boolean isConnected() {
        return isConnected;
    }

    public String getLastError() {
        return lastError;
    }

    public int getQuickWaterRemaining() {
        return quickWaterRemaining;
    }

    public void addListener(Listener listener) {
        if (!listeners.contains(listener)) {
            listeners.add(listener);
        }
        listener.onStateChanged(lastStatus, isConnected, lastError);
        listener.onQuickWaterTick(quickWaterRemaining);
    }

    public void removeListener(Listener listener) {
        listeners.remove(listener);
    }

    public void startPolling() {
        if (isPolling) return;
        isPolling = true;
        handler.removeCallbacks(pollRunnable);
        handler.post(pollRunnable);
    }

    public void stopPolling() {
        isPolling = false;
        handler.removeCallbacks(pollRunnable);
    }

    public void pollNow() {
        if (requestInFlight) return;
        requestInFlight = true;
        boolean firebaseMode = GardenPrefs.isFirebaseMode(appContext);

        Esp32ApiClient.Callback<GardenStatus> cb = new Esp32ApiClient.Callback<GardenStatus>() {
            @Override
            public void onSuccess(GardenStatus result) {
                requestInFlight = false;
                if (firebaseMode && result.lastSeenMs > 0L) {
                    long ageMs = System.currentTimeMillis() - result.lastSeenMs;
                    if (ageMs > FIREBASE_STALE_MS) {
                        isConnected = false;
                        lastStatus = result;
                        lastError = "ESP32 offline (tidak ada update " + (ageMs / 1000L) + " dtk)";
                        notifyState();
                        return;
                    }
                }
                isConnected = true;
                lastError = null;
                handleNewStatus(result);
                lastStatus = result;
                notifyState();
            }

            @Override
            public void onError(String message) {
                requestInFlight = false;
                isConnected = false;
                lastError = message;
                notifyState();
            }
        };

        if (firebaseMode) {
            apiClient.fetchFirebaseStatus(GardenPrefs.getFirebaseUrl(appContext), cb);
        } else {
            apiClient.fetchStatus(GardenPrefs.getEsp32Ip(appContext), cb);
        }
    }

    public void testConnection(boolean firebaseMode, String target, Esp32ApiClient.Callback<GardenStatus> callback) {
        Esp32ApiClient.Callback<GardenStatus> cb = new Esp32ApiClient.Callback<GardenStatus>() {
            @Override
            public void onSuccess(GardenStatus result) {
                if (firebaseMode == GardenPrefs.isFirebaseMode(appContext)) {
                    isConnected = true;
                    lastError = null;
                    lastStatus = result;
                    notifyState();
                }
                callback.onSuccess(result);
            }

            @Override
            public void onError(String message) {
                callback.onError(message);
            }
        };

        if (firebaseMode) {
            apiClient.fetchFirebaseStatus(target, cb);
        } else {
            apiClient.fetchStatus(target, cb);
        }
    }

    public void setAutoMode(boolean enabled, Esp32ApiClient.Callback<Void> callback) {
        if (enabled && quickWaterRemaining > 0) {
            cancelQuickWater();
        }
        Esp32ApiClient.Callback<Void> cb = new Esp32ApiClient.Callback<Void>() {
            @Override
            public void onSuccess(Void result) {
                pollNow();
                if (callback != null) callback.onSuccess(result);
            }

            @Override
            public void onError(String message) {
                if (callback != null) callback.onError(message);
            }
        };

        if (GardenPrefs.isFirebaseMode(appContext)) {
            apiClient.setFirebaseAuto(GardenPrefs.getFirebaseUrl(appContext), enabled, cb);
        } else {
            apiClient.setAuto(GardenPrefs.getEsp32Ip(appContext), enabled, cb);
        }
    }

    public void setManualPump(boolean enabled, Esp32ApiClient.Callback<Void> callback) {
        if (!enabled && quickWaterRemaining > 0) {
            cancelQuickWater();
        }
        Esp32ApiClient.Callback<Void> cb = new Esp32ApiClient.Callback<Void>() {
            @Override
            public void onSuccess(Void result) {
                pollNow();
                if (callback != null) callback.onSuccess(result);
            }

            @Override
            public void onError(String message) {
                if (callback != null) callback.onError(message);
            }
        };

        if (GardenPrefs.isFirebaseMode(appContext)) {
            apiClient.setFirebasePump(GardenPrefs.getFirebaseUrl(appContext), enabled, cb);
        } else {
            apiClient.setPump(GardenPrefs.getEsp32Ip(appContext), enabled, cb);
        }
    }

    public void startQuickWater(int seconds, Esp32ApiClient.Callback<Void> callback) {
        startTimedWater(seconds, "CEPAT", callback);
    }

    private void startTimedWater(int seconds, String modeLabel, Esp32ApiClient.Callback<Void> callback) {
        boolean firebaseMode = GardenPrefs.isFirebaseMode(appContext);
        String target = firebaseMode
                ? GardenPrefs.getFirebaseUrl(appContext)
                : GardenPrefs.getEsp32Ip(appContext);

        Esp32ApiClient.Callback<Void> afterAutoOff = new Esp32ApiClient.Callback<Void>() {
            @Override
            public void onSuccess(Void unused) {
                Esp32ApiClient.Callback<Void> afterPumpOn = new Esp32ApiClient.Callback<Void>() {
                    @Override
                    public void onSuccess(Void unused2) {
                        pumpStartMode = modeLabel;
                        quickWaterRemaining = seconds;
                        notifyQuickWater(quickWaterRemaining);
                        handler.removeCallbacks(quickWaterRunnable);
                        handler.postDelayed(quickWaterRunnable, 1000L);
                        pollNow();
                        if (callback != null) callback.onSuccess(null);
                    }

                    @Override
                    public void onError(String message) {
                        if (callback != null) callback.onError(message);
                    }
                };
                if (firebaseMode) {
                    apiClient.setFirebasePump(target, true, afterPumpOn);
                } else {
                    apiClient.setPump(target, true, afterPumpOn);
                }
            }

            @Override
            public void onError(String message) {
                if (callback != null) callback.onError(message);
            }
        };

        if (firebaseMode) {
            apiClient.setFirebaseAuto(target, false, afterAutoOff);
        } else {
            apiClient.setAuto(target, false, afterAutoOff);
        }
    }

    public void cancelQuickWater() {
        handler.removeCallbacks(quickWaterRunnable);
        if (quickWaterRemaining > 0) {
            quickWaterRemaining = 0;
            notifyQuickWater(0);
            stopQuickWaterInternal(false);
        }
    }

    private void stopQuickWaterInternal(boolean finishedNaturally) {
        Esp32ApiClient.Callback<Void> cb = new Esp32ApiClient.Callback<Void>() {
            @Override
            public void onSuccess(Void result) {
                if (finishedNaturally) {
                    notifyAlert("Penyiraman terjadwal/cepat selesai. Pompa dimatikan.");
                }
                pollNow();
            }

            @Override
            public void onError(String message) {
                notifyAlert("Gagal menghentikan pompa! Cek koneksi internet/WiFi ke ESP32.");
            }
        };

        if (GardenPrefs.isFirebaseMode(appContext)) {
            apiClient.setFirebasePump(GardenPrefs.getFirebaseUrl(appContext), false, cb);
        } else {
            apiClient.setPump(GardenPrefs.getEsp32Ip(appContext), false, cb);
        }
    }

    private void handleNewStatus(GardenStatus status) {
        long now = System.currentTimeMillis();

        if (now - lastSampleSavedMs >= SAMPLE_SAVE_INTERVAL_MS) {
            lastSampleSavedMs = now;
            dbHelper.insertSoilSample(now, status.soil);
        }

        if (status.soil < status.threshold) {
            if (!dryAlertSent && GardenPrefs.isNotifDryEnabled(appContext)) {
                dryAlertSent = true;
                notifyAlert("Tanah kering (" + status.soil + "% < batas " + status.threshold + "%).");
            }
        } else if (status.soil >= 50) {
            dryAlertSent = false;
        }

        if (hasPreviousPumpState) {
            if (!previousPumpOn && status.pumpOn) {
                pumpStartMs = now;
                pumpStartSoil = status.soil;
                if (quickWaterRemaining == 0) {
                    pumpStartMode = status.autoMode ? "AUTO" : "MANUAL";
                }
                if (GardenPrefs.isNotifPumpEnabled(appContext)) {
                    notifyAlert("Pompa MENYALA (" + pumpStartMode + ") • Tanah: " + status.soil + "%");
                }
            } else if (previousPumpOn && !status.pumpOn) {
                int durationSec = pumpStartMs > 0
                        ? (int) Math.max(1, (now - pumpStartMs) / 1000L)
                        : 1;
                dbHelper.insertLog(now, pumpStartMode, durationSec,
                        pumpStartSoil, status.soil, status.threshold, status.temp, status.hum);
                pumpStartMs = 0L;
                if (GardenPrefs.isNotifPumpEnabled(appContext)) {
                    notifyAlert("Pompa BERHENTI • Durasi " + durationSec + " dtk • Tanah: " + status.soil + "%");
                }
            }
        } else {
            hasPreviousPumpState = true;
            if (status.pumpOn) {
                pumpStartMs = now;
                pumpStartSoil = status.soil;
                pumpStartMode = status.autoMode ? "AUTO" : "MANUAL";
            }
        }

        previousPumpOn = status.pumpOn;
        checkSchedules(now, status);
    }

    private void checkSchedules(long nowMs, GardenStatus status) {
        if (quickWaterRemaining > 0) return;

        Calendar cal = Calendar.getInstance();
        cal.setTimeInMillis(nowMs);
        int hour = cal.get(Calendar.HOUR_OF_DAY);
        int minute = cal.get(Calendar.MINUTE);
        int dayOfWeek = cal.get(Calendar.DAY_OF_WEEK);
        int dayIndex = (dayOfWeek == Calendar.SUNDAY) ? 6 : (dayOfWeek - Calendar.MONDAY);
        String triggerKey = new SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.US).format(new Date(nowMs));
        boolean holidayMode = GardenPrefs.getScheduleFlag(appContext, GardenPrefs.KEY_SCHED_HOLIDAY, false);

        List<ScheduleItem> schedules = dbHelper.getAllSchedules();
        for (ScheduleItem item : schedules) {
            if (!item.enabled) continue;
            if (!item.isDayActive(dayIndex)) continue;
            if (item.hour != hour || item.minute != minute) continue;
            if (triggerKey.equals(item.lastTriggeredKey)) continue;

            dbHelper.markScheduleTriggered(item.id, triggerKey);
            if (holidayMode && status.soil >= 50) {
                notifyAlert("Jadwal \"" + item.label + "\" ditunda (tanah sudah lembap ≥ 50%).");
            } else {
                startTimedWater(item.durationSec, "JADWAL", null);
                notifyAlert("Jadwal \"" + item.label + "\" aktif selama " + item.durationSec + " detik.");
            }
            break;
        }
    }

    private void notifyState() {
        for (Listener listener : listeners) {
            listener.onStateChanged(lastStatus, isConnected, lastError);
        }
    }

    private void notifyQuickWater(int seconds) {
        for (Listener listener : listeners) {
            listener.onQuickWaterTick(seconds);
        }
    }

    private void notifyAlert(String message) {
        for (Listener listener : listeners) {
            listener.onAlert(message);
        }
    }
}
