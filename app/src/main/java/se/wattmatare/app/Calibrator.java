package se.wattmatare.app;

/**
 * Turns the raw battery current into milliamps: positive = into the battery, negative = out of it.
 *
 * Android specifies microamps, positive while charging, but phones differ: some report milliamps,
 * some flip the sign and some always report a positive number. This class learns which one applies.
 * It has no Android dependencies.
 */
final class Calibrator {
    static final int UNIT_AUTO = 0, UNIT_MICRO = 1, UNIT_MILLI = 2;
    static final int SIGN_UNKNOWN = 0, SIGN_SPEC = 1, SIGN_INVERTED = 2, SIGN_UNSIGNED = 3;

    /** No phone battery charges at 20 A, so a larger raw value has to be microamps. */
    private static final long MICRO_LIMIT = 20_000;
    private static final double NOISE_MA = 20;
    /** The sign must hold this long before it is trusted: the gauge lags after a plug change. */
    private static final long STEADY_MS = 8_000;
    private static final int STEADY_SAMPLES = 5;

    int unit = UNIT_AUTO;
    boolean seenMicro;
    int sign = SIGN_UNKNOWN;
    boolean positiveWhenCharging;

    private boolean lastPlugged;
    private boolean lastPositive;
    private int steadyCount;
    private long steadySince;

    /** Returns NaN when the value is missing or cannot be trusted yet. */
    double toMilliAmps(long raw, boolean plugged, boolean charging, long nowMs) {
        if (raw == Integer.MIN_VALUE || raw == Long.MIN_VALUE || raw == Integer.MAX_VALUE) return Double.NaN;
        if (Math.abs(raw) > MICRO_LIMIT) seenMicro = true;
        boolean micro = unit == UNIT_MICRO || (unit == UNIT_AUTO && seenMicro);
        double ma = micro ? raw / 1000.0 : raw;

        learnSign(ma, plugged, charging, nowMs);

        double abs = Math.abs(ma);
        if (plugged) {
            switch (sign) {
                case SIGN_SPEC: return ma;
                case SIGN_INVERTED: return -ma;
                case SIGN_UNSIGNED: return charging ? abs : -abs;
                default: return charging ? abs : ma;
            }
        }
        if (sign == SIGN_SPEC || sign == SIGN_INVERTED) {
            double net = sign == SIGN_SPEC ? ma : -ma;
            // A battery cannot charge without a charger, so this is an old value.
            return net > NOISE_MA ? Double.NaN : Math.min(net, 0);
        }
        return -abs;
    }

    private void learnSign(double ma, boolean plugged, boolean charging, long nowMs) {
        if (Math.abs(ma) < NOISE_MA) return;
        boolean positive = ma > 0;
        if (steadyCount == 0 || plugged != lastPlugged || positive != lastPositive) {
            steadyCount = 0;
            steadySince = nowMs;
            lastPlugged = plugged;
            lastPositive = positive;
        }
        steadyCount++;
        if (steadyCount < STEADY_SAMPLES || nowMs - steadySince < STEADY_MS) return;

        if (!plugged) {
            if (!positive) sign = SIGN_SPEC;
            else if (sign != SIGN_UNSIGNED) sign = positiveWhenCharging ? SIGN_UNSIGNED : SIGN_INVERTED;
        } else if (charging) {
            if (positive) {
                positiveWhenCharging = true;
                if (sign == SIGN_INVERTED) sign = SIGN_UNSIGNED;
            } else if (sign == SIGN_UNSIGNED) {
                sign = SIGN_INVERTED;
                positiveWhenCharging = false;
            }
        }
    }
}
