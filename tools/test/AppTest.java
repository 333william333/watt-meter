package se.wattmatare.app;

import static org.junit.Assert.*;

import android.app.Notification;
import android.app.NotificationManager;
import android.content.Context;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.os.BatteryManager;
import android.view.View;
import android.widget.FrameLayout;
import java.io.File;
import java.io.FileOutputStream;
import java.nio.file.Files;
import java.util.concurrent.TimeUnit;
import org.junit.*;
import org.junit.rules.TemporaryFolder;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.Shadows;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.android.controller.ServiceController;
import org.robolectric.annotation.*;
import org.robolectric.shadows.ShadowLooper;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34, qualifiers = "en-w384dp-h832dp-xxhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class AppTest {
    static final int CHARGING = BatteryManager.BATTERY_STATUS_CHARGING, OUT = BatteryManager.BATTERY_STATUS_DISCHARGING;
    @Rule public TemporaryFolder tmp = new TemporaryFolder();
    Context c;
    ChargerInput input;
    long now;

    @Before public void reset() throws Exception {
        c = RuntimeEnvironment.getApplication();
        c.getSharedPreferences("meter", 0).edit().clear().commit();
        forget();
        MeterService.running = false;
        MeterService.onReading = null;
        input = new ChargerInput(new File("/nowhere"));
        now = 1000;
    }

    static void forget() throws Exception {
        java.lang.reflect.Field f = Meter.class.getDeclaredField("instance");
        f.setAccessible(true);
        f.set(null, null);
    }

    static Intent battery(int plug, int status, int mv) {
        return new Intent(Intent.ACTION_BATTERY_CHANGED).putExtra(BatteryManager.EXTRA_PLUGGED, plug)
                .putExtra(BatteryManager.EXTRA_STATUS, status).putExtra(BatteryManager.EXTRA_VOLTAGE, mv)
                .putExtra(BatteryManager.EXTRA_TEMPERATURE, 314).putExtra(BatteryManager.EXTRA_LEVEL, 57).putExtra(BatteryManager.EXTRA_SCALE, 100)
                .putExtra("max_charging_current", 3000000).putExtra("max_charging_voltage", 9000000);
    }

    /** One sample and one reading a second. */
    Reading feed(int seconds, int plug, int status, int mv, long raw) {
        for (int i = 0; i < seconds; i++) {
            Meter.get(c).sample(battery(plug, status, mv), raw, input, now += 1000);
            Meter.get(c).flush();
        }
        return Meter.get(c).last;
    }

    static void near(double want, double got) { assertEquals(want, got, 0.02); }

    @Test public void chargingShowsChargerAndPhone() {
        Reading r = feed(40, 0, OUT, 4000, -500_000);
        near(2.0, r.phoneW); assertEquals("2.0 W", r.phoneValue()); assertEquals("–", r.chargerValue()); assertFalse(r.estimated);
        r = feed(5, 1, CHARGING, 4200, 4_000_000);
        near(16.8, r.netW); near(2.0, r.phoneW); near(18.8, r.chargerW); near(27, r.ratedW);
        assertEquals("~18.8 W", r.chargerValue()); assertEquals("+16.8 W battery", r.chargerNote());
        assertEquals("~2.0 W", r.phoneValue()); assertEquals("Charger ~18.8 W · Phone ~2.0 W", r.headline());
    }
    @Test public void neverUnplugged() {
        Reading r = feed(5, 1, CHARGING, 4200, 4_000_000);
        assertEquals("16.8 W", r.chargerValue()); assertEquals("to battery", r.chargerNote());
        assertEquals("–", r.phoneValue()); assertEquals("unplug to learn", r.phoneNote()); assertEquals("Charger 16.8 W", r.headline());
    }
    void supply(File root, String name, String volts, String file, String amps) throws Exception {
        File d = new File(root, name); d.mkdirs();
        Files.write(new File(d, "voltage_now").toPath(), (volts + "\n").getBytes());
        Files.write(new File(d, file).toPath(), (amps + "\n").getBytes());
    }
    @Test public void measuredInputIsLive() throws Exception {
        supply(tmp.getRoot(), "usb", "9000000", "input_current_now", "2200000");
        input = new ChargerInput(tmp.getRoot());
        Reading r = feed(3, 1, CHARGING, 4200, 4_000_000);
        near(19.8, r.chargerW); near(3.0, r.phoneW); assertEquals("19.8 W", r.chargerValue()); assertEquals("live", r.phoneNote());
        supply(tmp.getRoot(), "usb", "9000000", "input_current_now", "2400000");
        near(4.8, feed(1, 1, CHARGING, 4200, 4_000_000).phoneW);
    }
    @Test public void inputUnitsAndNonsense() throws Exception {
        supply(tmp.getRoot(), "ac", "9000", "current_now", "2200");
        near(19.8, new ChargerInput(tmp.getRoot()).watts(16.8));
        supply(tmp.getRoot(), "ac", "0", "current_now", "0");
        assertTrue(Double.isNaN(new ChargerInput(tmp.getRoot()).watts(16.8)));
        supply(tmp.getRoot(), "ac", "5000000", "current_now", "1000000"); // less than the battery gets
        assertTrue(Double.isNaN(new ChargerInput(tmp.getRoot()).watts(16.8)));
    }
    @Test public void weakCharger() {
        feed(40, 0, OUT, 4000, -900_000);
        Reading r = feed(20, 2, CHARGING, 4000, -300_000);
        near(-1.2, r.netW); near(3.6, r.phoneW); near(2.4, r.chargerW); assertEquals("−1.2 W battery", r.chargerNote());
    }
    @Test public void averagesOverTheInterval() {
        Meter m = Meter.get(c);
        for (int raw : new int[]{-400_000, -500_000, -900_000}) m.sample(battery(0, OUT, 4000), raw, input, now += 200);
        near(2.4, m.flush().phoneW);
        m.sample(battery(0, OUT, 4000), -250_000, input, now += 200);
        near(1.0, m.flush().phoneW);
        assertEquals(2, m.historyCount);
        assertFalse(m.flush().valid());
    }
    @Test public void refreshSetting() throws Exception {
        Meter.get(c).setRefresh(99); assertEquals(50, Meter.get(c).refresh());
        Meter.get(c).setRefresh(25); forget(); assertEquals(25, Meter.get(c).refresh());
        assertEquals("Live", MainActivity.refreshText(0)); assertEquals("2.5 s average", MainActivity.refreshText(25));
        assertEquals(200, MeterService.samplePeriod(0)); assertEquals(100, MeterService.samplePeriod(100));
        assertEquals(200, MeterService.samplePeriod(1000)); assertEquals(500, MeterService.samplePeriod(5000));
    }
    @Test public void invertedSign() {
        near(-2.0, feed(40, 0, OUT, 4000, 500_000).netW);
        near(16.8, feed(20, 1, CHARGING, 4200, -4_000_000).netW);
        near(-2.0, feed(20, 0, OUT, 4000, 500_000).netW);
    }
    @Test public void alwaysPositive() {
        feed(20, 0, OUT, 4000, 500_000);
        near(16.8, feed(20, 1, CHARGING, 4200, 4_000_000).netW);
        near(-2.0, feed(20, 0, OUT, 4000, 500_000).netW);
        near(16.8, feed(20, 1, CHARGING, 4200, 4_000_000).netW);
    }
    @Test public void milliamps() {
        near(-1.6, feed(20, 0, OUT, 4000, -400).netW);
        near(16.8, feed(20, 1, CHARGING, 4200, 4000).netW);
    }
    @Test public void oldValueAfterUnplugging() {
        feed(20, 0, OUT, 4000, -500_000);
        feed(20, 1, CHARGING, 4200, 4_000_000);
        Reading r = feed(3, 0, OUT, 4000, 4_000_000);
        assertFalse(r.valid()); assertEquals("…", r.phoneValue()); assertEquals("Measuring…", r.headline());
        near(-2.0, feed(5, 0, OUT, 4000, -500_000).netW);
    }
    @Test public void noCurrentSensor() {
        Reading r = feed(3, 1, CHARGING, 4200, Integer.MIN_VALUE);
        assertFalse(r.valid()); assertEquals("Measuring…", r.headline()); assertEquals("…", r.chargerValue());
    }
    @Test public void remembersAfterRestart() throws Exception {
        feed(80, 0, OUT, 4000, 500_000);
        Meter.get(c).save(); forget();
        Reading r = feed(1, 1, CHARGING, 4200, -4_000_000);
        near(2.0, r.phoneW); near(18.8, r.chargerW);
    }

    @SuppressWarnings("deprecation")
    void raw(int microAmps) { Shadows.shadowOf(c.getSystemService(BatteryManager.class)).setIntProperty(BatteryManager.BATTERY_PROPERTY_CURRENT_NOW, microAmps); }
    static void run(int ms) { ShadowLooper.idleMainLooper(ms, TimeUnit.MILLISECONDS); }
    String title() {
        Notification n = Shadows.shadowOf(c.getSystemService(NotificationManager.class)).getAllNotifications().get(0);
        return n.extras.getString(Notification.EXTRA_TITLE);
    }

    @SuppressWarnings("deprecation")
    @Test public void serviceFollowsTheRefreshSetting() {
        c.sendStickyBroadcast(battery(1, CHARGING, 4200));
        raw(4_000_000);
        ServiceController<MeterService> s = Robolectric.buildService(MeterService.class).create().startCommand(0, 1);
        run(3000);
        assertEquals("Charger 16.8 W", title());
        int[][] want = {{0, 200}, {1, 100}, {10, 1000}, {25, 2500}, {50, 5000}};
        for (int[] w : want) {
            Meter.get(c).setRefresh(w[0]); run(6000);
            int before = Meter.get(c).historyCount; run(20_000);
            assertEquals("refresh " + w[0], 20_000.0 / w[1], Meter.get(c).historyCount - before, 20_000.0 / w[1] * 0.05 + 1);
        }
        int before = Meter.get(c).historyCount;
        c.sendBroadcast(new Intent(Intent.ACTION_SCREEN_OFF)); run(30_000);
        assertTrue("rests with the screen off", Meter.get(c).historyCount - before <= 1);
        c.sendBroadcast(new Intent(Intent.ACTION_SCREEN_ON)); run(300);
        assertTrue(Meter.get(c).historyCount > before);
        // Unplugging shows at once, also with the slowest refresh
        raw(-500_000); c.sendStickyBroadcast(battery(0, OUT, 4000)); run(1100);
        assertEquals("Phone 2.0 W", title());
        s.destroy();
        assertFalse(MeterService.running);
    }

    // ---- Pictures ----
    static void png(View v, int w, int h, String name) throws Exception {
        for (int i = 0; i < 2; i++) {
            v.measure(View.MeasureSpec.makeMeasureSpec(w, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(h, View.MeasureSpec.EXACTLY));
            v.layout(0, 0, w, h);
            ShadowLooper.idleMainLooper();
        }
        Bitmap b = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
        v.draw(new Canvas(b));
        new File("out/png").mkdirs();
        try (FileOutputStream f = new FileOutputStream("out/png/" + name + ".png")) { b.compress(Bitmap.CompressFormat.PNG, 100, f); }
    }
    void widgets(String mode) throws Exception {
        for (int k = 0; k < 5; k++) {
            Reading r = k == 0 ? null : k == 1 ? feed(5, 1, CHARGING, 4200, 6_600_000) : k == 2 ? feed(40, 0, OUT, 3900, -820_000)
                    : k == 3 ? feed(12, 1, CHARGING, 4200, 6_600_000) : feed(20, 2, CHARGING, 4000, -300_000);
            for (int[] z : new int[][]{{180, 66}, {203, 84}, {330, 84}}) {
                FrameLayout host = new FrameLayout(c);
                host.addView(PowerWidget.views(c, r).apply(c, host));
                png(host, z[0] * 3, z[1] * 3, "w_" + mode + "_" + z[0] + "_" + k);
            }
        }
    }
    void screen(String mode, boolean charging) throws Exception {
        java.util.Random noise = new java.util.Random(7);
        Meter.get(c).historyCount = 0;
        feed(charging ? 45 : 30, charging ? 0 : 1, charging ? OUT : CHARGING, charging ? 3900 : 4200, charging ? -620_000 : 3_600_000);
        Meter.get(c).historyCount = 0;
        for (int i = 0; i < 130; i++) {
            boolean plug = charging ? i >= 50 : i < 40;
            double ramp = charging ? Math.min(1, (i - 49) / 12.0) : 1;
            long raw = plug ? (long) (3_900_000 * ramp + 180_000 * noise.nextGaussian())
                    : (long) (-600_000 - 260_000 * Math.pow(Math.sin(i / 9.0), 4) + 45_000 * noise.nextGaussian());
            feed(1, plug ? 1 : 0, plug ? CHARGING : OUT, plug ? 4200 : 3900, raw);
        }
        MeterService.running = true;
        ActivityController<MainActivity> a = Robolectric.buildActivity(MainActivity.class).setup();
        png(a.get().findViewById(android.R.id.content), 1152, 2496, "app_" + mode + (charging ? "_charging" : "_battery"));
        a.get().findViewById(R.id.unit).performClick();
        a.get().findViewById(R.id.add_widget).performClick();
        a.get().findViewById(R.id.toggle).performClick();
        assertFalse(Meter.get(c).enabled());
        a.pause().stop().destroy();
    }
    @Test public void picturesLight() throws Exception { widgets("light"); screen("light", true); reset(); screen("light", false); }
    @Test @Config(qualifiers = "en-w384dp-h832dp-night-xxhdpi") public void picturesDark() throws Exception { widgets("dark"); screen("dark", true); reset(); screen("dark", false); }
    @Test public void picturesLargeText() throws Exception { RuntimeEnvironment.setFontScale(1.5f); widgets("large"); screen("large", true); }
}
