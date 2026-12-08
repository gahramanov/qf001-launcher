package com.gladius.carlauncher;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.drawable.AdaptiveIconDrawable;
import android.graphics.drawable.Drawable;
import android.view.View;

/** One rounded sidebar button: either the app's own icon or a custom tile. */
final class SidebarButtonView extends View {
    private Drawable appIcon;
    private boolean custom = true;
    private boolean empty;
    private int bg = 0xFF3A3E47;
    private int fg = 0xFFFFFFFF;
    private final GlyphDrawable glyph = new GlyphDrawable("plus", 0xFFFFFFFF);
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF rect = new RectF();
    private final Path clip = new Path();

    SidebarButtonView(Context c) {
        super(c);
        setClickable(true);
    }

    void bindSlot(int slot) {
        Context c = getContext();
        bind(Prefs.slotPkg(c, slot), Prefs.slotCls(c, slot), Prefs.slotStyle(c, slot),
                Prefs.slotBg(c, slot), Prefs.slotFg(c, slot), Prefs.slotGlyph(c, slot));
    }

    void bind(String pkg, String cls, String style, int bgColor, int fgColor, String glyphName) {
        empty = pkg == null;
        appIcon = empty ? null : Apps.icon(getContext(), pkg, cls);
        custom = empty || Prefs.STYLE_CUSTOM.equals(style) || appIcon == null;
        if (empty) {
            bg = 0xFF1F2228;
            fg = 0xFF6E6E75;
            glyph.setName("plus");
        } else {
            bg = bgColor;
            fg = fgColor;
            glyph.setName(glyphName == null ? "apps" : glyphName);
        }
        glyph.setColor(fg);
        invalidate();
    }

    boolean isEmpty() {
        return empty;
    }

    @Override
    protected void onDraw(Canvas c) {
        float w = getWidth(), h = getHeight();
        if (w <= 0 || h <= 0) return;
        rect.set(0, 0, w, h);
        float rad = Math.min(w, h) * (17f / 64f);
        if (custom) {
            paint.setShader(new LinearGradient(0, 0, 0, h, Ui.lighten(bg, 0.12f), Ui.shade(bg, 0.78f),
                    Shader.TileMode.CLAMP));
            c.drawRoundRect(rect, rad, rad, paint);
            paint.setShader(null);
            if (empty) {
                paint.setStyle(Paint.Style.STROKE);
                paint.setStrokeWidth(Math.max(1f, w / 40f));
                paint.setColor(0x22FFFFFF);
                c.drawRoundRect(rect, rad, rad, paint);
                paint.setStyle(Paint.Style.FILL);
            }
            int gs = Math.round(Math.min(w, h) * 0.44f);
            glyph.setBounds((int) (w - gs) / 2, (int) (h - gs) / 2, (int) (w + gs) / 2, (int) (h + gs) / 2);
            glyph.draw(c);
        } else {
            clip.reset();
            clip.addRoundRect(rect, rad, rad, Path.Direction.CW);
            int save = c.save();
            c.clipPath(clip);
            paint.setColor(0xFF24272E);
            c.drawRect(rect, paint);
            drawAppIcon(c, appIcon, (int) w, (int) h);
            c.restoreToCount(save);
        }
    }

    /** Draws adaptive icons edge to edge, like CarPlay tiles; older icons slightly inset. */
    static void drawAppIcon(Canvas c, Drawable d, int w, int h) {
        if (d == null) return;
        if (d instanceof AdaptiveIconDrawable) {
            AdaptiveIconDrawable a = (AdaptiveIconDrawable) d;
            int ex = Math.round(w * 0.25f), ey = Math.round(h * 0.25f);
            Drawable back = a.getBackground();
            Drawable front = a.getForeground();
            if (back != null) {
                back.setBounds(-ex, -ey, w + ex, h + ey);
                back.draw(c);
            }
            if (front != null) {
                front.setBounds(-ex, -ey, w + ex, h + ey);
                front.draw(c);
            }
        } else {
            int in = Math.round(w * 0.08f);
            d.setBounds(in, in, w - in, h - in);
            d.draw(c);
        }
    }
}
