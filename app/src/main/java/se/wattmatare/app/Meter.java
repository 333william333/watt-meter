package se.wattmatare.app;

import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.SharedPreferences;
import android.os.BatteryManager;
import android.os.SystemClock;
import java.io.File;

/** Samples the battery, averages over the refresh interval and learns what the phone uses. Main thread only. */
final class Meter {
    static final int HISTORY = 120;
    /** The refresh setting is in tenths of a second. */
    static final int REFRESH_MAX = 50, REFRESH_DEFAULT = 10;

    private static final long BATTERY_CACHE_MS = 500;
    /** Phone use counts only this long after unplugging, once the gauge has settled. */
    private static final long SETTLE_MS = 10_000;
    private static final double LEARN_MS = 30_000;
    private static final long SAVE_MS = 60_000;

    private static Meter instance;

    static Meter get(Context c) {
        if (instance == null) instance = new Meter(c.getApplicationContext());
        return instance;
    }

    private final Context context;
    private final SharedPreferences prefs;
    private final Calibrator cal = new Calibrator();
    private final ChargerInput input = new ChargerInput(new File("/sys/class/power_supply"));

    private Intent battery;
    private long batteryAt;
    private int refresh;

    private double learnedW;
    private long unpluggedAt = -1, sampledAt = -1, savedAt;
    private boolean lastPlugged;

    // Sums since the last flush
    private double sumMa, sumW, sumInput;
    private int count, inputCount;
    private Reading next = new Reading();

    final double[] history = new double[HISTORY];
    int historyCount;
    Reading last = new Reading();

    private Meter(Context c) {
        context = c;
        prefs = c.getSharedPreferences("meter", Context.MODE_PRIVATE);
        refresh = prefs.getInt("refresh", REFRESH_DEFAULT);
        cal.unit = prefs.getInt("unit", Calibrator.UNIT_AUTO);
        cal.seenMicro = prefs.getBoolean("micro", false);
        cal.sign = prefs.getInt("sign", Calibrator.SIGN_UNKNOWN);
        cal.positiveWhenCharging = prefs.getBoolean("posCharge", false);
        learnedW = prefs.getFloat("load", Float.NaN);
    }

    boolean enabled() { return prefs.getBoolean("enabled", true); }

    void setEnabled(boolean on) { prefs.edit().putBoolean("enabled", on).apply(); }

    /** Tenths of a second. 0 = live: every sample, no averaging. */
    int refresh() { return refresh; }

    void setRefresh(int tenths) {
        refresh = Math.max(0, Math.min(REFRESH_MAX, tenths));
        prefs.edit().putInt("refresh", refresh).apply();
    }

    int unit() { return cal.unit; }

    /** Changes the unit and forgets everything that was worked out with the old one. */
    void setUnit(int unit) {
        cal.unit = unit;
        cal.seenMicro = false;
        cal.sign = Calibrator.SIGN_UNKNOWN;
        cal.positiveWhenCharging = false;
        learnedW = Double.NaN;
        historyCount = 0;
        unpluggedAt = -1;
        clearSums();
        save();
    }

    /** Takes one sample. Returns true if the charger was plugged in or out since the last one. */
    boolean sample() {
        long now = SystemClock.elapsedRealtime();
        if (battery == null || now - batteryAt >= BATTERY_CACHE_MS) {
            battery = context.registerReceiver(null, new IntentFilter(Intent.ACTION_BATTERY_CHANGED));
            batteryAt = now;
        }
        BatteryManager manager = context.getSystemService(BatteryManager.class);
        if (battery == null || manager == null) return false;
        return sample(battery, manager.getIntProperty(BatteryManager.BATTERY_PROPERTY_CURRENT_NOW), input, now);
    }

    boolean sample(Intent battery, long raw, ChargerInput input, long now) {
        int plug = battery.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0);
        int status = battery.getIntExtra(BatteryManager.EXTRA_STATUS, 0);
        boolean plugged = plug != 0;
        boolean changed = sampledAt >= 0 && plugged != lastPlugged;
        if (changed) {
            clearSums();
            unpluggedAt = -1;
            input.reset();
        }
        lastPlugged = plugged;

        Reading r = next;
        r.plugged = plugged;
        r.full = status == BatteryManager.BATTERY_STATUS_FULL;
        r.source = sourceName(plug);
        r.celsius = battery.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, 0) / 10.0;
        int voltage = battery.getIntExtra(BatteryManager.EXTRA_VOLTAGE, 0);
        r.volts = voltage < 100 ? voltage : voltage / 1000.0; // a few phones report whole volts
        int level = battery.getIntExtra(BatteryManager.EXTRA_LEVEL, -1);
        int scale = battery.getIntExtra(BatteryManager.EXTRA_SCALE, 100);
        r.percent = level < 0 || scale <= 0 ? -1 : Math.round(100f * level / scale);
        r.ratedW = rated(battery, plugged);

        int sign = cal.sign;
        boolean micro = cal.seenMicro, positive = cal.positiveWhenCharging;
        double ma = cal.toMilliAmps(raw, plugged, status == BatteryManager.BATTERY_STATUS_CHARGING || r.full, now);
        if (micro != cal.seenMicro) { // everything before this used the wrong unit
            clearSums();
            historyCount = 0;
        }

        if (!Double.isNaN(ma) && r.volts > 0) {
            double w = ma * r.volts / 1000.0;
            sumMa += ma;
            sumW += w;
            count++;
            if (plugged) {
                double in = input.watts(w);
                if (!Double.isNaN(in)) {
                    sumInput += in;
                    inputCount++;
                }
            } else {
                if (unpluggedAt < 0) unpluggedAt = now;
                if (now - unpluggedAt >= SETTLE_MS) learn(-w, now - sampledAt);
            }
        }
        sampledAt = now;

        if (sign != cal.sign || micro != cal.seenMicro || positive != cal.positiveWhenCharging || now - savedAt >= SAVE_MS) {
            savedAt = now;
            save();
        }
        return changed;
    }

    /** Ends the interval: the average of all samples since the last call becomes the new reading. */
    Reading flush() {
        Reading r = next;
        if (count > 0) {
            r.milliAmps = sumMa / count;
            r.netW = sumW / count;
            split(r, inputCount > 0 ? sumInput / inputCount : Double.NaN);
            history[historyCount++ % HISTORY] = r.netW;
        }
        last = r;
        next = new Reading();
        clearSums();
        return r;
    }

    /** The phone measures only what enters or leaves the battery. This works out the other two values. */
    private void split(Reading r, double inputW) {
        if (!r.plugged) {
            r.phoneW = Math.max(0, -r.netW);
        } else if (inputW >= r.netW) {
            r.chargerW = inputW;
            r.phoneW = inputW - r.netW;
        } else if (!Double.isNaN(learnedW)) {
            r.phoneW = Math.max(learnedW, -r.netW);
            r.chargerW = r.netW + r.phoneW;
            r.estimated = true;
        } else {
            r.chargerW = Math.max(0, r.netW);
        }
    }

    /** Moving average over about half a minute. */
    private void learn(double w, long elapsedMs) {
        double share = Math.min(1000, Math.max(0, elapsedMs)) / LEARN_MS;
        learnedW = Double.isNaN(learnedW) ? w : learnedW + (w - learnedW) * share;
    }

    private void clearSums() {
        sumMa = sumW = sumInput = 0;
        count = inputCount = 0;
    }

    void save() {
        prefs.edit()
                .putInt("unit", cal.unit)
                .putBoolean("micro", cal.seenMicro)
                .putInt("sign", cal.sign)
                .putBoolean("posCharge", cal.positiveWhenCharging)
                .putFloat("load", (float) learnedW)
                .apply();
    }

    /** Android sends these two extras but does not document them, so they can be missing. */
    private static double rated(Intent battery, boolean plugged) {
        int microAmps = battery.getIntExtra("max_charging_current", -1);
        int microVolts = battery.getIntExtra("max_charging_voltage", -1);
        if (!plugged || microAmps <= 0) return Double.NaN;
        double w = microAmps / 1e6 * (microVolts > 0 ? microVolts / 1e6 : 5);
        return w >= 0.5 && w <= 300 ? w : Double.NaN;
    }

    private static String sourceName(int plug) {
        switch (plug) {
            case 0: return "On battery";
            case BatteryManager.BATTERY_PLUGGED_AC: return "Wall charger";
            case BatteryManager.BATTERY_PLUGGED_USB: return "USB";
            case BatteryManager.BATTERY_PLUGGED_WIRELESS: return "Wireless charger";
            default: return "Plugged in";
        }
    }
}
