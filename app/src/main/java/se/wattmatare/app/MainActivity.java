package se.wattmatare.app;

import android.Manifest;
import android.app.Activity;
import android.app.AlertDialog;
import android.appwidget.AppWidgetManager;
import android.content.ComponentName;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.os.Build;
import android.os.Bundle;
import android.widget.Button;
import android.widget.SeekBar;
import android.widget.TextView;
import android.widget.Toast;
import java.util.Locale;

public final class MainActivity extends Activity {
    private static final String[] UNITS = {"Auto", "µA", "mA"};

    @Override protected void onCreate(Bundle saved) {
        super.onCreate(saved);
        setContentView(R.layout.main);
        findViewById(R.id.toggle).setOnClickListener(v -> toggle());
        findViewById(R.id.add_widget).setOnClickListener(v -> addWidget());
        findViewById(R.id.unit).setOnClickListener(v -> pickUnit());

        SeekBar bar = findViewById(R.id.refresh);
        bar.setMax(Meter.REFRESH_MAX);
        bar.setProgress(Meter.get(this).refresh());
        bar.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override public void onProgressChanged(SeekBar b, int progress, boolean fromUser) {
                if (fromUser) Meter.get(MainActivity.this).setRefresh(progress);
                showRefresh();
            }
            @Override public void onStartTrackingTouch(SeekBar b) { }
            @Override public void onStopTrackingTouch(SeekBar b) { }
        });
        showRefresh();

        if (Build.VERSION.SDK_INT >= 33 && saved == null
                && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(new String[]{Manifest.permission.POST_NOTIFICATIONS}, 1);
        }
    }

    @Override protected void onStart() {
        super.onStart();
        MeterService.onReading = this::refresh;
        if (Meter.get(this).enabled() && !MeterService.running) MeterService.start(this);
        refresh();
    }

    @Override protected void onStop() {
        MeterService.onReading = null;
        super.onStop();
    }

    /** Without a restart the notification stays hidden until the value changes. */
    @Override public void onRequestPermissionsResult(int code, String[] permissions, int[] results) {
        if (Meter.get(this).enabled()) MeterService.start(this);
    }

    private void toggle() {
        boolean on = !MeterService.running;
        Meter.get(this).setEnabled(on);
        if (on) MeterService.start(this);
        else stopService(new Intent(this, MeterService.class));
    }

    private void addWidget() {
        AppWidgetManager manager = getSystemService(AppWidgetManager.class);
        boolean asked = manager.isRequestPinAppWidgetSupported()
                && manager.requestPinAppWidget(new ComponentName(this, PowerWidget.class), null, null);
        if (!asked) Toast.makeText(this, R.string.add_by_hand, Toast.LENGTH_LONG).show();
    }

    private void pickUnit() {
        new AlertDialog.Builder(this)
                .setTitle(R.string.unit_title)
                .setSingleChoiceItems(UNITS, Meter.get(this).unit(), (dialog, which) -> {
                    Meter.get(this).setUnit(which);
                    refresh();
                    dialog.dismiss();
                })
                .setNegativeButton(android.R.string.cancel, null)
                .show();
    }

    static String refreshText(int tenths) {
        return tenths == 0 ? "Live" : String.format(Locale.US, "%.1f s average", tenths / 10.0);
    }

    private void showRefresh() {
        String s = refreshText(Meter.get(this).refresh());
        text(R.id.refresh_value, s);
        findViewById(R.id.refresh).setContentDescription(getString(R.string.refresh) + ", " + s);
    }

    void refresh() {
        Meter meter = Meter.get(this);
        Reading r = meter.last;
        boolean on = MeterService.running;
        text(R.id.source, on ? r.source : getString(R.string.stopped));
        text(R.id.charger_value, on ? r.chargerValue() : "–");
        text(R.id.charger_note, on ? r.chargerNote() : "");
        text(R.id.phone_value, on ? r.phoneValue() : "–");
        text(R.id.phone_note, on ? r.phoneNote() : "");
        text(R.id.battery, on ? Reading.signed(r.netW) : "–");
        text(R.id.details, on && r.valid() ? r.details() : "");
        text(R.id.rated, on && !Double.isNaN(r.ratedW) ? Reading.watts(r.ratedW) : "–");
        ((Button) findViewById(R.id.toggle)).setText(on ? R.string.stop : R.string.start);
        ((Button) findViewById(R.id.unit)).setText(getString(R.string.unit_button, UNITS[meter.unit()]));
        ((GraphView) findViewById(R.id.graph)).set(meter.history, meter.historyCount);
    }

    private void text(int id, String s) { ((TextView) findViewById(id)).setText(s); }
}
