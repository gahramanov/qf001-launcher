package com.gladius.carlauncher;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.view.View;

/** Thin track with an accent fill and a white knob. */
final class ProgressBarView extends View {
    private float fraction;
    private boolean knob = true;
    private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF r = new RectF();
    private final int accent;
    private final boolean knobAllowed;

    ProgressBarView(Context c, int accent) {
        this(c, accent, true);
    }

    ProgressBarView(Context c, int accent, boolean knobAllowed) {
        super(c);
        this.accent = accent;
        this.knobAllowed = knobAllowed;
    }

    void setFraction(float f, boolean showKnob) {
        f = Math.max(0f, Math.min(1f, f));
        if (f == fraction && showKnob == knob) return;
        fraction = f;
        knob = showKnob;
        invalidate();
    }

    @Override
    protected void onDraw(Canvas c) {
        float w = getWidth(), h = getHeight();
        float th = Math.max(3f, h * 0.36f);
        float knobR = h / 2f;
        float left = knobR * 0.5f, right = w - knobR * 0.5f;
        float top = (h - th) / 2f;
        r.set(left, top, right, top + th);
        p.setColor(0xFF2A2D34);
        c.drawRoundRect(r, th / 2, th / 2, p);
        float x = left + (right - left) * fraction;
        if (fraction > 0) {
            r.set(left, top, x, top + th);
            p.setColor(accent);
            c.drawRoundRect(r, th / 2, th / 2, p);
        }
        if (knob && knobAllowed) {
            p.setColor(0xFFFFFFFF);
            c.drawCircle(x, h / 2f, knobR * 0.92f, p);
        }
    }
}
