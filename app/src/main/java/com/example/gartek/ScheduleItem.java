package com.example.gartek;

import java.util.Locale;

public class ScheduleItem {
    public final long id;
    public final String label;
    public final int hour;
    public final int minute;
    public final int durationSec;
    public final int daysMask;
    public final boolean enabled;
    public final String lastTriggeredKey;

    public ScheduleItem(long id, String label, int hour, int minute, int durationSec,
                        int daysMask, boolean enabled, String lastTriggeredKey) {
        this.id = id;
        this.label = label;
        this.hour = hour;
        this.minute = minute;
        this.durationSec = durationSec;
        this.daysMask = daysMask;
        this.enabled = enabled;
        this.lastTriggeredKey = lastTriggeredKey == null ? "" : lastTriggeredKey;
    }

    public String getFormattedTime() {
        return String.format(Locale.US, "%02d:%02d", hour, minute);
    }

    public boolean isDayActive(int dayIndex) {
        return (daysMask & (1 << dayIndex)) != 0;
    }
}
