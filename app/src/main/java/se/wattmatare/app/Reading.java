package se.wattmatare.app;

import java.util.Locale;

/** One averaged reading, and the texts that the widget, the notification and the app show for it. */
final class Reading {
    /** Watts: positive = into the battery, negative = out of it. NaN = no value yet. */
    double netW = Double.NaN;
    double milliAmps = Double.NaN;
    double volts;
    double celsius;
    int percent = -1;
    boolean plugged;
    boolean full;
    /** What the charger delivers. */
    double chargerW = Double.NaN;
    /** What the phone uses. NaN while plugged in = not learned yet. */
    double phoneW = Double.NaN;
    /** Plugged in, and the split between charger and phone is worked out, not measured. */
    boolean estimated;
    /** The most that the charger says it can give. NaN = the phone does not tell. */
    double ratedW = Double.NaN;
    String source = "";

    boolean valid() { return !Double.isNaN(netW); }

    static String watts(double w) {
        if (Double.isNaN(w)) return "…";
        return String.format(Locale.US, "%.1f W", Math.abs(w) < 0.05 ? 0.0 : w); // never "-0.0"
    }

    static String signed(double w) {
        if (Double.isNaN(w)) return "…";
        return (w >= 0.05 ? "+" : w <= -0.05 ? "−" : "") + watts(Math.abs(w));
    }

    String chargerValue() {
        if (!plugged) return "–";
        return (estimated ? "~" : "") + watts(chargerW);
    }

    String chargerNote() {
        if (!plugged) return "not connected";
        if (!valid()) return "measuring";
        if (Double.isNaN(phoneW)) return "to battery";
        return full ? "battery full" : signed(netW) + " battery";
    }

    String phoneValue() {
        if (!valid()) return "…";
        if (Double.isNaN(phoneW)) return "–";
        return (estimated ? "~" : "") + watts(phoneW);
    }

    String phoneNote() {
        if (!valid()) return "measuring";
        if (!plugged) return "from battery";
        if (Double.isNaN(phoneW)) return "unplug to learn";
        return estimated ? "estimated" : "live";
    }

    String headline() {
        if (!valid()) return "Measuring…";
        String phone = Double.isNaN(phoneW) ? "" : "Phone " + phoneValue();
        if (!plugged) return phone;
        return "Charger " + chargerValue() + (phone.isEmpty() ? "" : " · " + phone);
    }

    String details() {
        StringBuilder s = new StringBuilder();
        if (!Double.isNaN(milliAmps)) s.append(String.format(Locale.US, "%.0f mA · ", Math.abs(milliAmps)));
        s.append(String.format(Locale.US, "%.2f V · %.1f °C", volts, celsius));
        if (percent >= 0) s.append(" · ").append(percent).append("%");
        return s.toString();
    }

    /** The number for the status bar. */
    double mainW() { return plugged ? chargerW : phoneW; }
}
