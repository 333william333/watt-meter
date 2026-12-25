package se.wattmatare.app;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.util.AttributeSet;
import android.view.View;

/** Battery power over time, one bar for each refresh: charging above the zero line, draining below. */
public final class GraphView extends View {
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final float dp = getResources().getDisplayMetrics().density;
    private final float textSize = getResources().getDimension(R.dimen.graph_text);
    private double[] ring = new double[0];
    private int count;

    public GraphView(Context c, AttributeSet a) { super(c, a); }

    void set(double[] ring, int count) {
        this.ring = ring;
        this.count = count;
        double max = 0, min = 0;
        for (int i = 0; i < Math.min(count, ring.length); i++) {
            max = Math.max(max, ring[i]);
            min = Math.min(min, ring[i]);
        }
        setContentDescription("Battery power, highest " + Reading.signed(max) + ", lowest " + Reading.signed(min));
        invalidate();
    }

    @Override protected void onDraw(Canvas canvas) {
        int n = Math.min(count, ring.length);
        double top = 1, bottom = -1;
        for (int i = 0; i < n; i++) {
            top = Math.max(top, ring[i]);
            bottom = Math.min(bottom, ring[i]);
        }
        float high = textSize * 1.5f, low = getHeight() - textSize * 1.5f;
        float zero = high + (low - high) * (float) (top / (top - bottom));

        float step = ring.length == 0 ? 0 : (float) getWidth() / ring.length;
        for (int i = 0; i < n; i++) {
            double w = ring[(count - n + i) % ring.length];
            float x = getWidth() - (n - i) * step;
            float y = w >= 0 ? zero - (zero - high) * (float) (w / top) : zero + (low - zero) * (float) (w / bottom);
            paint.setColor(getContext().getColor(w >= 0 ? R.color.charge : R.color.drain));
            canvas.drawRect(x, Math.min(y, zero), x + Math.max(step - dp, 1), Math.max(y, zero), paint);
        }
        paint.setColor(getContext().getColor(R.color.soft));
        canvas.drawRect(0, zero - dp / 2, getWidth(), zero + dp / 2, paint);
        paint.setTextSize(textSize);
        canvas.drawText(Reading.signed(top), 0, textSize, paint);
        canvas.drawText(Reading.signed(bottom), 0, getHeight() - textSize * 0.3f, paint);
    }
}
