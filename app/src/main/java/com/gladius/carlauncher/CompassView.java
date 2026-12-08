package com.gladius.carlauncher;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.Typeface;
import android.view.View;

/** Small compass rose that turns with the car's heading. */
final class CompassView extends View {
    private float bearing;
    private boolean known;
    private final int accent;
    private final Paint line = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint txt = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path marker = new Path();

    CompassView(Context c, int accent) {
        super(c);
        this.accent = accent;
        line.setStrokeCap(Paint.Cap.ROUND);
        txt.setTextAlign(Paint.Align.CENTER);
        txt.setTypeface(Typeface.create("sans-serif", Typeface.BOLD));
    }

    void setBearing(float b, boolean isKnown) {
        if (b == bearing && isKnown == known) return;
        bearing = b;
        known = isKnown;
        invalidate();
    }

    @Override
    protected void onDraw(Canvas c) {
        float w = getWidth(), h = getHeight();
        float r = Math.min(w, h) / 2f * 0.84f;
        float cx = w / 2f, cy = h / 2f + Math.min(w, h) * 0.04f;
        float rot = known ? -bearing : 0f;
        int save = c.save();
        c.translate(cx, cy);
        c.rotate(rot);
        for (int d = 0; d < 360; d += 15) {
            boolean major = d % 90 == 0;
            line.setColor(major ? 0xFFFFFFFF : 0x66FFFFFF);
            line.setStrokeWidth(major ? r * 0.05f : r * 0.025f);
            double a = Math.toRadians(d);
            float sx = (float) Math.sin(a), sy = (float) -Math.cos(a);
            float r1 = r, r2 = major ? r * 0.84f : r * 0.92f;
            c.drawLine(sx * r1, sy * r1, sx * r2, sy * r2, line);
        }
        txt.setTextSize(r * 0.28f);
        String[] n = {"N", "E", "S", "W"};
        for (int i = 0; i < 4; i++) {
            double a = Math.toRadians(i * 90);
            float tr = r * 0.6f;
            float x = (float) Math.sin(a) * tr, y = (float) -Math.cos(a) * tr;
            txt.setColor(i == 0 ? accent : 0xFFE6E6EA);
            c.drawText(n[i], x, y - (txt.descent() + txt.ascent()) / 2f, txt);
        }
        c.restoreToCount(save);
        marker.reset();
        marker.moveTo(cx, cy - r * 1.14f);
        marker.lineTo(cx - r * 0.13f, cy - r * 0.94f);
        marker.lineTo(cx + r * 0.13f, cy - r * 0.94f);
        marker.close();
        fill.setColor(known ? accent : 0x66FFFFFF);
        c.drawPath(marker, fill);
    }
}
