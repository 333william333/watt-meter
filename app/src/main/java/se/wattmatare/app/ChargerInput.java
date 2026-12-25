package se.wattmatare.app;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileReader;
import java.io.IOException;

/**
 * Reads the real input power of the charger on the phones that let apps see it.
 * Most phones block these files. Then this returns NaN, and the app falls back to an estimate.
 */
final class ChargerInput {
    private static final String[] SUPPLIES = {"usb", "main", "ac", "wireless", "dc"};
    private static final String[] CURRENTS = {"input_current_now", "current_now"};

    private final File root;
    private File volts, amps;
    private boolean searched;

    ChargerInput(File root) { this.root = root; }

    /** Look again: another charger may use another supply. */
    void reset() {
        volts = amps = null;
        searched = false;
    }

    /** @param netW power into the battery, which the input can never be below */
    double watts(double netW) {
        if (!searched) {
            searched = true;
            search(netW);
        }
        return amps == null ? Double.NaN : read(volts, amps, netW);
    }

    private void search(double netW) {
        for (String supply : SUPPLIES) {
            File v = new File(root, supply + "/voltage_now");
            for (String current : CURRENTS) {
                File a = new File(root, supply + "/" + current);
                if (!Double.isNaN(read(v, a, netW))) {
                    volts = v;
                    amps = a;
                    return;
                }
            }
        }
    }

    private static double read(File voltage, File current, double netW) {
        double v = number(voltage), a = Math.abs(number(current));
        if (Double.isNaN(v) || Double.isNaN(a)) return Double.NaN;
        v = v > 100_000 ? v / 1e6 : v / 1e3;
        if (v < 3 || v > 60) return Double.NaN;
        double w = v * a / 1e6;
        if (!plausible(w, netW)) w = v * a / 1e3; // milliamps
        return plausible(w, netW) ? w : Double.NaN;
    }

    private static boolean plausible(double w, double netW) {
        return w >= 0.2 && w <= 300 && w >= netW;
    }

    private static double number(File f) {
        try (BufferedReader r = new BufferedReader(new FileReader(f))) {
            String line = r.readLine();
            return line == null ? Double.NaN : Long.parseLong(line.trim());
        } catch (IOException | NumberFormatException | SecurityException e) {
            return Double.NaN;
        }
    }
}
