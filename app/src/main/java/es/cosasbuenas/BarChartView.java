package es.cosasbuenas;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.util.AttributeSet;
import android.view.View;

/** Gráfica de barras sencilla con una línea de objetivo. */
public class BarChartView extends View {
    private final Paint bar = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint text = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint line = new Paint(Paint.ANTI_ALIAS_FLAG);

    private String[] labels = new String[0];
    private int[] minutes = new int[0]; // -1 = sin datos
    private int limit = Store.DEFAULT_LIMIT_MINUTES;

    public BarChartView(Context c) {
        this(c, null);
    }

    public BarChartView(Context c, AttributeSet a) {
        super(c, a);
        float d = getResources().getDisplayMetrics().density;
        text.setTextSize(11 * d);
        text.setColor(0xFF888888);
        text.setTextAlign(Paint.Align.CENTER);
        line.setColor(0xFF888888);
        line.setStrokeWidth(1.5f * d);
    }

    public void setData(String[] labels, int[] minutes, int limit) {
        this.labels = labels;
        this.minutes = minutes;
        this.limit = limit;
        invalidate();
    }

    @Override
    protected void onDraw(Canvas canvas) {
        int n = minutes.length;
        if (n == 0) return;
        float d = getResources().getDisplayMetrics().density;
        float top = 18 * d, bottom = getHeight() - 20 * d;
        float w = getWidth(), h = bottom - top;

        int max = limit;
        for (int m : minutes) max = Math.max(max, m);
        max = (int) (max * 1.1f);

        float slot = w / n, bw = slot * 0.55f;
        for (int i = 0; i < n; i++) {
            float cx = slot * i + slot / 2;
            if (minutes[i] >= 0) {
                float bh = h * minutes[i] / max;
                bar.setColor(minutes[i] > limit ? 0xFFE57373 : 0xFF66BB6A);
                canvas.drawRect(cx - bw / 2, bottom - bh, cx + bw / 2, bottom, bar);
                canvas.drawText(Fmt.minutes(minutes[i]), cx, bottom - bh - 4 * d, text);
            }
            canvas.drawText(labels[i], cx, getHeight() - 4 * d, text);
        }
        float ly = bottom - h * limit / max;
        canvas.drawLine(0, ly, w, ly, line);
    }
}
