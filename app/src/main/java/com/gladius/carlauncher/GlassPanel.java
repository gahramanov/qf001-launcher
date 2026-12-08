package com.gladius.carlauncher;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.RenderEffect;
import android.graphics.Shader;
import android.graphics.drawable.GradientDrawable;
import android.os.Build;
import android.view.View;
import android.widget.FrameLayout;

/**
 * Rounded "frosted glass" panel. On Android 12+ it shows a blurred copy of the
 * map behind it; on older versions a darker tint is used instead.
 */
final class GlassPanel extends FrameLayout {
    private final View backdrop;
    private final CarMap source;

    GlassPanel(Context c, final CarMap source, float radius) {
        super(c);
        this.source = source;
        // Panels catch taps on their empty parts, so a near-miss never opens the map's app.
        setClickable(true);
        GradientDrawable shape = Ui.round(0x33121418, radius);
        setBackground(shape);
        setClipToOutline(true);

        boolean blur = Build.VERSION.SDK_INT >= 31 && source != null;
        if (blur) {
            backdrop = new View(c) {
                private final int[] me = new int[2];
                private final int[] src = new int[2];

                @Override
                protected void onDraw(Canvas cv) {
                    GlassPanel.this.getLocationInWindow(me);
                    source.view().getLocationInWindow(src);
                    int save = cv.save();
                    cv.translate(src[0] - me[0], src[1] - me[1]);
                    source.drawForBackdrop(cv);
                    cv.restoreToCount(save);
                }
            };
            float r = Ui.px(26);
            backdrop.setRenderEffect(RenderEffect.createBlurEffect(r, r, Shader.TileMode.CLAMP));
            addView(backdrop, Ui.fill());
            source.addBackdrop(this);
        } else {
            backdrop = null;
        }

        View tint = new View(c);
        tint.setBackground(new GradientDrawable(GradientDrawable.Orientation.TL_BR, blur
                ? new int[]{0x40FFFFFF, 0x14FFFFFF, 0x0DFFFFFF}
                : new int[]{0xCC2A2D35, 0xCC181A20, 0xCC14161B}));
        addView(tint, Ui.fill());

        GradientDrawable edge = new GradientDrawable();
        edge.setCornerRadius(Ui.px(radius));
        edge.setColor(0x00000000);
        edge.setStroke(Math.max(1, Ui.px(1)), 0x2EFFFFFF);
        setForeground(edge);
    }

    /**
     * Sizes the panel from its content only, so the full-size blur and tint
     * layers don't stretch a wrap-content panel across the screen.
     */
    @Override
    protected void onMeasure(int wSpec, int hSpec) {
        if (MeasureSpec.getMode(wSpec) == MeasureSpec.EXACTLY && MeasureSpec.getMode(hSpec) == MeasureSpec.EXACTLY) {
            super.onMeasure(wSpec, hSpec);
            return;
        }
        int decor = backdrop != null ? 2 : 1;
        int w = 0, h = 0;
        for (int i = decor; i < getChildCount(); i++) {
            View c = getChildAt(i);
            if (c.getVisibility() == GONE) continue;
            measureChildWithMargins(c, wSpec, 0, hSpec, 0);
            LayoutParams lp = (LayoutParams) c.getLayoutParams();
            w = Math.max(w, c.getMeasuredWidth() + lp.leftMargin + lp.rightMargin);
            h = Math.max(h, c.getMeasuredHeight() + lp.topMargin + lp.bottomMargin);
        }
        w += getPaddingLeft() + getPaddingRight();
        h += getPaddingTop() + getPaddingBottom();
        int mw = resolveSize(w, wSpec), mh = resolveSize(h, hSpec);
        super.onMeasure(MeasureSpec.makeMeasureSpec(mw, MeasureSpec.EXACTLY),
                MeasureSpec.makeMeasureSpec(mh, MeasureSpec.EXACTLY));
    }

    /** The map has changed: redraw the blurred copy. */
    void refreshBackdrop() {
        if (backdrop != null) backdrop.invalidate();
    }

    @Override
    protected void onDetachedFromWindow() {
        super.onDetachedFromWindow();
        if (source != null) source.removeBackdrop(this);
    }
}
