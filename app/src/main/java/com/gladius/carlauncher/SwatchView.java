package com.gladius.carlauncher;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.view.View;

/** Round colour swatch with a ring when selected. */
final class SwatchView extends View {
    private final int color;
    private boolean selected;
    private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);

    SwatchView(Context c, int color) {
        super(c);
        this.color = color;
        setClickable(true);
    }

    int color() {
        return color;
    }

    void setChosen(boolean s) {
        selected = s;
        invalidate();
    }

    @Override
    protected void onDraw(Canvas c) {
        float w = getWidth(), h = getHeight();
        float cx = w / 2f, cy = h / 2f;
        float r = Math.min(w, h) / 2f;
        float ring = Math.max(2f, r * 0.12f);
        float inner = selected ? r - ring * 2.2f : r - ring;
        p.setStyle(Paint.Style.FILL);
        p.setColor(color);
        c.drawCircle(cx, cy, inner, p);
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth(Math.max(1f, ring * 0.45f));
        p.setColor(0x33FFFFFF);
        c.drawCircle(cx, cy, inner, p);
        if (selected) {
            p.setStrokeWidth(ring);
            p.setColor(0xFFFFFFFF);
            c.drawCircle(cx, cy, r - ring / 2f, p);
        }
    }
}
