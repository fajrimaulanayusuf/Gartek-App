package com.example.gartek;

import android.content.ContentValues;
import android.content.Context;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;
import android.database.sqlite.SQLiteOpenHelper;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

public class PumpLogDbHelper extends SQLiteOpenHelper {

    private static final String DB_NAME = "gartek_logs.db";
    private static final int DB_VERSION = 2;

    private static final String TABLE_LOGS = "pump_logs";
    private static final String TABLE_SAMPLES = "soil_samples";
    private static final String TABLE_SCHEDULES = "schedules";

    public static class PumpLogEntry {
        public final long id;
        public final long timestampMs;
        public final String mode;
        public final int durationSec;
        public final int soilBefore;
        public final int soilAfter;
        public final int threshold;
        public final double temp;
        public final double hum;

        public PumpLogEntry(long id, long timestampMs, String mode, int durationSec,
                            int soilBefore, int soilAfter, int threshold, double temp, double hum) {
            this.id = id;
            this.timestampMs = timestampMs;
            this.mode = mode;
            this.durationSec = durationSec;
            this.soilBefore = soilBefore;
            this.soilAfter = soilAfter;
            this.threshold = threshold;
            this.temp = temp;
            this.hum = hum;
        }
    }

    public PumpLogDbHelper(Context context) {
        super(context.getApplicationContext(), DB_NAME, null, DB_VERSION);
    }

    @Override
    public void onCreate(SQLiteDatabase db) {
        db.execSQL("CREATE TABLE " + TABLE_LOGS + " ("
                + "id INTEGER PRIMARY KEY AUTOINCREMENT,"
                + "timestamp_ms INTEGER NOT NULL,"
                + "mode TEXT NOT NULL,"
                + "duration_sec INTEGER NOT NULL,"
                + "soil_before INTEGER NOT NULL,"
                + "soil_after INTEGER NOT NULL,"
                + "threshold INTEGER NOT NULL,"
                + "temp_c REAL NOT NULL,"
                + "hum_pct REAL NOT NULL"
                + ")");

        db.execSQL("CREATE TABLE " + TABLE_SAMPLES + " ("
                + "id INTEGER PRIMARY KEY AUTOINCREMENT,"
                + "timestamp_ms INTEGER NOT NULL,"
                + "day_key TEXT NOT NULL,"
                + "soil INTEGER NOT NULL"
                + ")");

        createSchedulesTable(db);
        seedDefaultSchedules(db);
    }

    @Override
    public void onUpgrade(SQLiteDatabase db, int oldVersion, int newVersion) {
        if (oldVersion < 2) {
            createSchedulesTable(db);
            seedDefaultSchedules(db);
        }
    }

    private void createSchedulesTable(SQLiteDatabase db) {
        db.execSQL("CREATE TABLE IF NOT EXISTS " + TABLE_SCHEDULES + " ("
                + "id INTEGER PRIMARY KEY AUTOINCREMENT,"
                + "label TEXT NOT NULL,"
                + "hour INTEGER NOT NULL,"
                + "minute INTEGER NOT NULL,"
                + "duration_sec INTEGER NOT NULL,"
                + "days_mask INTEGER NOT NULL,"
                + "enabled INTEGER NOT NULL DEFAULT 1,"
                + "last_triggered_key TEXT NOT NULL DEFAULT ''"
                + ")");
    }

    private void seedDefaultSchedules(SQLiteDatabase db) {
        try (Cursor c = db.rawQuery("SELECT COUNT(*) FROM " + TABLE_SCHEDULES, null)) {
            if (c.moveToFirst() && c.getInt(0) > 0) {
                return;
            }
        }
        insertScheduleRow(db, "Penyiraman Rutin Pagi", 6, 30, 45, 127, true);
        insertScheduleRow(db, "Penyiraman Sejuk Sore", 16, 30, 60, 127, true);
        insertScheduleRow(db, "Penyiraman Siang", 12, 0, 30, 21, false);
    }

    private long insertScheduleRow(SQLiteDatabase db, String label, int hour, int minute,
                                   int durationSec, int daysMask, boolean enabled) {
        ContentValues cv = new ContentValues();
        cv.put("label", label);
        cv.put("hour", hour);
        cv.put("minute", minute);
        cv.put("duration_sec", Math.max(5, durationSec));
        cv.put("days_mask", daysMask == 0 ? 127 : daysMask);
        cv.put("enabled", enabled ? 1 : 0);
        cv.put("last_triggered_key", "");
        return db.insert(TABLE_SCHEDULES, null, cv);
    }

    public long insertSchedule(String label, int hour, int minute, int durationSec,
                               int daysMask, boolean enabled) {
        return insertScheduleRow(getWritableDatabase(), label, hour, minute, durationSec, daysMask, enabled);
    }

    public void updateSchedule(long id, String label, int hour, int minute,
                               int durationSec, int daysMask, boolean enabled) {
        ContentValues cv = new ContentValues();
        cv.put("label", label);
        cv.put("hour", hour);
        cv.put("minute", minute);
        cv.put("duration_sec", Math.max(5, durationSec));
        cv.put("days_mask", daysMask == 0 ? 127 : daysMask);
        cv.put("enabled", enabled ? 1 : 0);
        getWritableDatabase().update(TABLE_SCHEDULES, cv, "id = ?", new String[]{String.valueOf(id)});
    }

    public void setScheduleEnabled(long id, boolean enabled) {
        ContentValues cv = new ContentValues();
        cv.put("enabled", enabled ? 1 : 0);
        getWritableDatabase().update(TABLE_SCHEDULES, cv, "id = ?", new String[]{String.valueOf(id)});
    }

    public void markScheduleTriggered(long id, String triggerKey) {
        ContentValues cv = new ContentValues();
        cv.put("last_triggered_key", triggerKey);
        getWritableDatabase().update(TABLE_SCHEDULES, cv, "id = ?", new String[]{String.valueOf(id)});
    }

    public void deleteSchedule(long id) {
        getWritableDatabase().delete(TABLE_SCHEDULES, "id = ?", new String[]{String.valueOf(id)});
    }

    public List<ScheduleItem> getAllSchedules() {
        List<ScheduleItem> list = new ArrayList<>();
        try (Cursor c = getReadableDatabase().rawQuery(
                "SELECT id, label, hour, minute, duration_sec, days_mask, enabled, last_triggered_key "
                        + "FROM " + TABLE_SCHEDULES + " ORDER BY hour ASC, minute ASC, id ASC",
                null)) {
            while (c.moveToNext()) {
                list.add(new ScheduleItem(
                        c.getLong(0),
                        c.getString(1),
                        c.getInt(2),
                        c.getInt(3),
                        c.getInt(4),
                        c.getInt(5),
                        c.getInt(6) == 1,
                        c.getString(7)
                ));
            }
        }
        return list;
    }

    public void insertLog(long timestampMs, String mode, int durationSec,
                          int soilBefore, int soilAfter, int threshold, double temp, double hum) {
        ContentValues cv = new ContentValues();
        cv.put("timestamp_ms", timestampMs);
        cv.put("mode", mode);
        cv.put("duration_sec", Math.max(1, durationSec));
        cv.put("soil_before", soilBefore);
        cv.put("soil_after", soilAfter);
        cv.put("threshold", threshold);
        cv.put("temp_c", temp);
        cv.put("hum_pct", hum);
        getWritableDatabase().insert(TABLE_LOGS, null, cv);
    }

    public void insertSoilSample(long timestampMs, int soil) {
        String dayKey = formatDayKey(timestampMs);
        ContentValues cv = new ContentValues();
        cv.put("timestamp_ms", timestampMs);
        cv.put("day_key", dayKey);
        cv.put("soil", soil);
        getWritableDatabase().insert(TABLE_SAMPLES, null, cv);
    }

    public List<PumpLogEntry> getLogsSince(long sinceMs) {
        List<PumpLogEntry> list = new ArrayList<>();
        String[] args = new String[]{String.valueOf(sinceMs)};
        try (Cursor c = getReadableDatabase().rawQuery(
                "SELECT id, timestamp_ms, mode, duration_sec, soil_before, soil_after, threshold, temp_c, hum_pct "
                        + "FROM " + TABLE_LOGS + " WHERE timestamp_ms >= ? ORDER BY timestamp_ms DESC LIMIT 50",
                args)) {
            while (c.moveToNext()) {
                list.add(new PumpLogEntry(
                        c.getLong(0),
                        c.getLong(1),
                        c.getString(2),
                        c.getInt(3),
                        c.getInt(4),
                        c.getInt(5),
                        c.getInt(6),
                        c.getDouble(7),
                        c.getDouble(8)
                ));
            }
        }
        return list;
    }

    public Map<String, Integer> getDailyAverageSoil() {
        Map<String, Integer> map = new HashMap<>();
        try (Cursor c = getReadableDatabase().rawQuery(
                "SELECT day_key, AVG(soil) FROM " + TABLE_SAMPLES + " GROUP BY day_key",
                null)) {
            while (c.moveToNext()) {
                map.put(c.getString(0), (int) Math.round(c.getDouble(1)));
            }
        }
        return map;
    }

    public static String formatDayKey(long timestampMs) {
        return new SimpleDateFormat("yyyy-MM-dd", Locale.US).format(new Date(timestampMs));
    }

    public void clearAll() {
        SQLiteDatabase db = getWritableDatabase();
        db.delete(TABLE_LOGS, null, null);
        db.delete(TABLE_SAMPLES, null, null);
    }
}
