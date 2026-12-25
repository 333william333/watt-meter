package se.wattmatare.app;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Typeface;
import android.graphics.drawable.Icon;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.os.PowerManager;
import android.os.SystemClock;
import android.util.Log;

/** Measures while the screen is on, and rests while it is off. */
public final class MeterService extends Service {
    private static final String TAG = "WattMeter";
    private static final String CHANNEL = "live";
    private static final int NOTIFICATION_ID = 1;

    private static final long LIVE_MS = 200;
    /** Android drops updates that come faster than this. */
    private static final long WIDGET_MIN_MS = 250, NOTIFICATION_MIN_MS = 1000;

    static boolean running;
    /** The app's screen, while it is visible. */
    static Runnable onReading;

    private final Handler handler = new Handler(Looper.getMainLooper());
    private final Runnable tick = this::tick;
    private long flushedAt, widgetAt, notifiedAt;
    private String onWidget = "", onNotification = "";

    private final BroadcastReceiver screen = new BroadcastReceiver() {
        @Override public void onReceive(Context c, Intent i) {
            handler.removeCallbacks(tick);
            if (Intent.ACTION_SCREEN_OFF.equals(i.getAction())) Meter.get(c).save();
            else handler.post(tick);
        }
    };

    /** Returns false if Android does not allow a start right now. */
    static boolean start(Context c) {
        try {
            c.startForegroundService(new Intent(c, MeterService.class));
            return true;
        } catch (RuntimeException e) {
            Log.w(TAG, "Could not start", e);
            return false;
        }
    }

    @Override public void onCreate() {
        super.onCreate();
        NotificationChannel channel = new NotificationChannel(CHANNEL, getString(R.string.channel_name), NotificationManager.IMPORTANCE_LOW);
        channel.setShowBadge(false);
        getSystemService(NotificationManager.class).createNotificationChannel(channel);

        IntentFilter filter = new IntentFilter(Intent.ACTION_SCREEN_ON);
        filter.addAction(Intent.ACTION_SCREEN_OFF);
        registerReceiver(screen, filter);
        running = true;
    }

    @Override public int onStartCommand(Intent intent, int flags, int startId) {
        try {
            startForeground(NOTIFICATION_ID, notification(Meter.get(this).last));
        } catch (RuntimeException e) {
            Log.w(TAG, "Could not go to the foreground", e);
            stopSelf();
            return START_NOT_STICKY;
        }
        onWidget = onNotification = "";
        flushedAt = widgetAt = notifiedAt = 0;
        handler.removeCallbacks(tick);
        if (getSystemService(PowerManager.class).isInteractive()) handler.post(tick);
        return START_STICKY;
    }

    /** Several samples for each refresh, so that a refresh is a true average. */
    static long samplePeriod(long refreshMs) {
        return refreshMs == 0 ? LIVE_MS : Math.max(100, Math.min(500, refreshMs / 5));
    }

    private void tick() {
        Meter meter = Meter.get(this);
        long refreshMs = meter.refresh() * 100L, period = samplePeriod(refreshMs);
        handler.postDelayed(tick, period);

        boolean plugChanged = meter.sample();
        long now = SystemClock.elapsedRealtime();
        if (!plugChanged && now - flushedAt < refreshMs - period / 2) return;
        flushedAt = now;
        Reading r = meter.flush();
        if (onReading != null) onReading.run();

        if (plugChanged || now - widgetAt >= WIDGET_MIN_MS) {
            String text = r.chargerValue() + r.chargerNote() + r.phoneValue() + r.phoneNote();
            if (!text.equals(onWidget)) {
                onWidget = text;
                widgetAt = now;
                PowerWidget.show(this, r);
            }
        }
        if (plugChanged || now - notifiedAt >= NOTIFICATION_MIN_MS) {
            String text = r.headline() + r.details();
            if (!text.equals(onNotification)) {
                onNotification = text;
                notifiedAt = now;
                getSystemService(NotificationManager.class).notify(NOTIFICATION_ID, notification(r));
            }
        }
    }

    private Notification notification(Reading r) {
        PendingIntent open = PendingIntent.getActivity(this, 0, new Intent(this, MainActivity.class), PendingIntent.FLAG_IMMUTABLE);
        double w = r.mainW();
        return new Notification.Builder(this, CHANNEL)
                .setSmallIcon(Double.isNaN(w) ? Icon.createWithResource(this, R.drawable.ic_bolt) : numberIcon(w))
                .setContentTitle(r.headline())
                .setContentText(r.valid() ? r.details() : null)
                .setContentIntent(open)
                .setOngoing(true)
                .setOnlyAlertOnce(true)
                .setShowWhen(false)
                .setCategory(Notification.CATEGORY_STATUS)
                .setVisibility(Notification.VISIBILITY_PUBLIC)
                .build();
    }

    /** The watts as a status bar icon. */
    private static Icon numberIcon(double watts) {
        int size = 96;
        Bitmap bitmap = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888);
        Canvas canvas = new Canvas(bitmap);
        Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        paint.setColor(Color.WHITE);
        paint.setTextAlign(Paint.Align.CENTER);
        paint.setTypeface(Typeface.create("sans-serif-condensed", Typeface.BOLD));
        String number = watts < 9.95 ? Reading.watts(watts).replace(" W", "") : String.valueOf(Math.round(watts));
        paint.setTextSize(62);
        float width = paint.measureText(number);
        if (width > size) paint.setTextSize(62 * size / width);
        canvas.drawText(number, size / 2f, 52, paint);
        paint.setTextSize(42);
        canvas.drawText("W", size / 2f, 92, paint);
        return Icon.createWithBitmap(bitmap);
    }

    @Override public void onDestroy() {
        handler.removeCallbacks(tick);
        unregisterReceiver(screen);
        running = false;
        Meter.get(this).save();
        PowerWidget.show(this, null);
        if (onReading != null) onReading.run();
        super.onDestroy();
    }

    @Override public IBinder onBind(Intent intent) { return null; }
}
