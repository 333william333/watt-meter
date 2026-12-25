package se.wattmatare.app;

import android.app.PendingIntent;
import android.appwidget.AppWidgetManager;
import android.appwidget.AppWidgetProvider;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.widget.RemoteViews;

/** The Home screen widget. MeterService redraws it while it measures. */
public final class PowerWidget extends AppWidgetProvider {

    @Override public void onUpdate(Context c, AppWidgetManager manager, int[] ids) {
        boolean live = MeterService.running || (Meter.get(c).enabled() && MeterService.start(c));
        manager.updateAppWidget(ids, views(c, live ? Meter.get(c).last : null));
    }

    /** null = stopped. */
    static void show(Context c, Reading r) {
        AppWidgetManager manager = AppWidgetManager.getInstance(c);
        if (manager == null) return;
        ComponentName me = new ComponentName(c, PowerWidget.class);
        if (manager.getAppWidgetIds(me).length > 0) manager.updateAppWidget(me, views(c, r));
    }

    static RemoteViews views(Context c, Reading r) {
        RemoteViews v = new RemoteViews(c.getPackageName(), R.layout.widget);
        v.setTextViewText(R.id.charger_value, r == null ? "–" : r.chargerValue());
        v.setTextViewText(R.id.charger_note, r == null ? "stopped" : r.chargerNote());
        v.setTextViewText(R.id.phone_value, r == null ? "–" : r.phoneValue());
        v.setTextViewText(R.id.phone_note, r == null ? "tap to open" : r.phoneNote());
        v.setOnClickPendingIntent(R.id.widget_root,
                PendingIntent.getActivity(c, 0, new Intent(c, MainActivity.class), PendingIntent.FLAG_IMMUTABLE));
        return v;
    }
}
