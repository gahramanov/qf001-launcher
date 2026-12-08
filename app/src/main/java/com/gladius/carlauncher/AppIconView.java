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

/**
 * An app icon as a rounded square tile, like the sidebar buttons: adaptive icons
 * fill the tile edge to edge, older icons sit on a dark tile.
 */
final class AppIconView extends View {
    private Drawable icon;
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint edge = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF rect = new RectF();
    private final Path clip = new Path();
    private Shader shine;
    private int shineH;

    AppIconView(Context c) {
        super(c);
        edge.setStyle(Paint.Style.STROKE);
        edge.setColor(0x1FFFFFFF);
    }

    void setIcon(Drawable d) {
        icon = d;
        invalidate();
    }

    @Override
    protected void onDraw(Canvas c) {
        float w = getWidth(), h = getHeight();
        if (w <= 0 || h <= 0) return;
        float rad = Math.min(w, h) * 0.27f;
        rect.set(0, 0, w, h);
        clip.reset();
        clip.addRoundRect(rect, rad, rad, Path.Direction.CW);

        int save = c.save();
        c.clipPath(clip);
        if (icon instanceof AdaptiveIconDrawable) {
            paint.setShader(null);
            paint.setColor(0xFF24272E);
            c.drawRect(rect, paint);
            SidebarButtonView.drawAppIcon(c, icon, (int) w, (int) h);
        } else {
            paint.setShader(new LinearGradient(0, 0, 0, h, 0xFF2A2E36, 0xFF1A1C22, Shader.TileMode.CLAMP));
            c.drawRect(rect, paint);
            paint.setShader(null);
            if (icon != null) {
                int in = Math.round(w * 0.16f);
                icon.setBounds(in, in, (int) w - in, (int) h - in);
                icon.draw(c);
            }
        }
        // Soft light on the top half, so the tiles look like glass
        if (shine == null || shineH != (int) h) {
            shineH = (int) h;
            shine = new LinearGradient(0, 0, 0, h * 0.55f, 0x1FFFFFFF, 0x00FFFFFF, Shader.TileMode.CLAMP);
        }
        paint.setShader(shine);
        c.drawRect(0, 0, w, h * 0.55f, paint);
        paint.setShader(null);
        c.restoreToCount(save);

        float sw = Math.max(1f, w / 64f);
        edge.setStrokeWidth(sw);
        rect.inset(sw / 2f, sw / 2f);
        c.drawRoundRect(rect, rad, rad, edge);
    }
}
