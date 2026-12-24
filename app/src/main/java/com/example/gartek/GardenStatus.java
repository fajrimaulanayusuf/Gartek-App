package com.example.gartek;

public class GardenStatus {
    public final int soil;
    public final int raw;
    public final double temp;
    public final double hum;
    public final int threshold;
    public final boolean autoMode;
    public final boolean pumpOn;
    public final long uptimeSec;
    public final long lastSeenMs;

    public GardenStatus(int soil, int raw, double temp, double hum, int threshold,
                        boolean autoMode, boolean pumpOn, long uptimeSec) {
        this(soil, raw, temp, hum, threshold, autoMode, pumpOn, uptimeSec, 0L);
    }

    public GardenStatus(int soil, int raw, double temp, double hum, int threshold,
                        boolean autoMode, boolean pumpOn, long uptimeSec, long lastSeenMs) {
        this.soil = soil;
        this.raw = raw;
        this.temp = temp;
        this.hum = hum;
        this.threshold = threshold;
        this.autoMode = autoMode;
        this.pumpOn = pumpOn;
        this.uptimeSec = uptimeSec;
        this.lastSeenMs = lastSeenMs;
    }
}
