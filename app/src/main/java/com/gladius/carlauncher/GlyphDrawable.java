package com.gladius.carlauncher;

import android.graphics.Canvas;
import android.graphics.ColorFilter;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.graphics.drawable.Drawable;

import java.util.HashMap;

/**
 * Line icons drawn from SVG path data on a 24 x 24 grid.
 * Most shapes follow the Feather icon set (MIT licence, feathericons.com).
 */
final class GlyphDrawable extends Drawable {

    /** Icons a user can pick for a custom sidebar button. */
    static final String[] PICKABLE = {
            "nav", "music", "radio", "phone", "link", "apps", "settings",
            "bt", "car", "home", "video", "camera", "globe", "star"
    };

    private static final HashMap<String, String[]> DEF = new HashMap<>();
    private static final HashMap<String, Path[]> CACHE = new HashMap<>();

    static {
        def("nav", "M3 11L22 2L13 21L11 13Z", null);
        def("music", "M9 18V5l12-2v13 M3 18a3 3 0 1 0 6 0a3 3 0 1 0 -6 0 M15 16a3 3 0 1 0 6 0a3 3 0 1 0 -6 0", null);
        def("radio", "M10 12a2 2 0 1 0 4 0a2 2 0 1 0 -4 0 M16.24 7.76a6 6 0 0 1 0 8.49 m-8.48 -0.01a6 6 0 0 1 0 -8.49 "
                + "m11.31 -2.82a10 10 0 0 1 0 14.14 m-14.14 0a10 10 0 0 1 0 -14.14", null);
        def("phone", "M22 16.92v3a2 2 0 0 1 -2.18 2 19.79 19.79 0 0 1 -8.63 -3.07 19.5 19.5 0 0 1 -6 -6 "
                + "19.79 19.79 0 0 1 -3.07 -8.67A2 2 0 0 1 4.11 2h3a2 2 0 0 1 2 1.72 12.84 12.84 0 0 0 0.7 2.81 "
                + "2 2 0 0 1 -0.45 2.11L8.09 9.91a16 16 0 0 0 6 6l1.27 -1.27a2 2 0 0 1 2.11 -0.45 "
                + "12.84 12.84 0 0 0 2.81 0.7A2 2 0 0 1 22 16.92z", null);
        def("link", "M2 16.1A5 5 0 0 1 5.9 20 M2 12.05A9 9 0 0 1 9.95 20 "
                + "M2 8V6a2 2 0 0 1 2 -2h16a2 2 0 0 1 2 2v12a2 2 0 0 1 -2 2h-6 M2 20h0.01", null);
        def("apps", null, dots());
        def("settings", "M9 12a3 3 0 1 0 6 0a3 3 0 1 0 -6 0 "
                + "M19.4 15a1.65 1.65 0 0 0 0.33 1.82l0.06 0.06a2 2 0 0 1 0 2.83 2 2 0 0 1 -2.83 0l-0.06 -0.06"
                + "a1.65 1.65 0 0 0 -1.82 -0.33 1.65 1.65 0 0 0 -1 1.51V21a2 2 0 0 1 -2 2 2 2 0 0 1 -2 -2v-0.09"
                + "A1.65 1.65 0 0 0 9 19.4a1.65 1.65 0 0 0 -1.82 0.33l-0.06 0.06a2 2 0 0 1 -2.83 0 2 2 0 0 1 0 -2.83"
                + "l0.06 -0.06a1.65 1.65 0 0 0 0.33 -1.82 1.65 1.65 0 0 0 -1.51 -1H3a2 2 0 0 1 -2 -2 2 2 0 0 1 2 -2"
                + "h0.09A1.65 1.65 0 0 0 4.6 9a1.65 1.65 0 0 0 -0.33 -1.82l-0.06 -0.06a2 2 0 0 1 0 -2.83 2 2 0 0 1 2.83 0"
                + "l0.06 0.06a1.65 1.65 0 0 0 1.82 0.33H9a1.65 1.65 0 0 0 1 -1.51V3a2 2 0 0 1 2 -2 2 2 0 0 1 2 2v0.09"
                + "a1.65 1.65 0 0 0 1 1.51 1.65 1.65 0 0 0 1.82 -0.33l0.06 -0.06a2 2 0 0 1 2.83 0 2 2 0 0 1 0 2.83"
                + "l-0.06 0.06a1.65 1.65 0 0 0 -0.33 1.82V9a1.65 1.65 0 0 0 1.51 1H21a2 2 0 0 1 2 2 2 2 0 0 1 -2 2"
                + "h-0.09a1.65 1.65 0 0 0 -1.51 1z", null);
        def("bt", "M6.5 6.5L17.5 17.5L12 23L12 1L17.5 6.5L6.5 17.5", null);
        def("car", "M5 11l1.5 -4.5A2 2 0 0 1 8.4 5h7.2a2 2 0 0 1 1.9 1.5L19 11 M3 11h18v6H3z M6 17v2 M18 17v2 "
                + "M6.5 14h1 M16.5 14h1", null);
        def("home", "M3 10.5L12 3l9 7.5V21H3z M9 21v-7h6v7", null);
        def("video", "M2 6h14v12H2z M22 8l-6 4l6 4z", null);
        def("camera", "M23 19a2 2 0 0 1 -2 2H3a2 2 0 0 1 -2 -2V8a2 2 0 0 1 2 -2h4l2 -3h6l2 3h4a2 2 0 0 1 2 2z "
                + "M8 13a4 4 0 1 0 8 0a4 4 0 1 0 -8 0", null);
        def("globe", "M2 12a10 10 0 1 0 20 0a10 10 0 1 0 -20 0 M2 12h20 "
                + "M12 2a15.3 15.3 0 0 1 4 10a15.3 15.3 0 0 1 -4 10a15.3 15.3 0 0 1 -4 -10a15.3 15.3 0 0 1 4 -10z", null);
        def("star", "M12 2l3.09 6.26L22 9.27l-5 4.87l1.18 6.88L12 17.77l-6.18 3.25L7 14.14L2 9.27l6.91 -1.01z", null);
        def("prev", "M5 19V5", "M19 20L9 12L19 4Z");
        def("next", "M19 5V19", "M5 4L15 12L5 20Z");
        def("play", null, "M7 4L20 12L7 20Z");
        def("pause", null, "M6 4h4v16h-4z M14 4h4v16h-4z");
        def("turn", "M6 21v-8a5 5 0 0 1 5 -5h9 M15 3L20 8L15 13", null);
        def("gps", "M9 12a3 3 0 1 0 6 0a3 3 0 1 0 -6 0 M12 2v3 M12 19v3 M2 12h3 M19 12h3 "
                + "M5 12a7 7 0 1 0 14 0a7 7 0 1 0 -14 0", null);
        def("back", "M15 18L9 12L15 6", null);
        def("chev", "M9 18L15 12L9 6", null);
        def("check", "M20 6L9 17L4 12", null);
        def("plus", "M12 5v14 M5 12h14", null);
        def("x", "M18 6L6 18 M6 6L18 18", null);
        def("wifi", "M5 12.55a11 11 0 0 1 14.08 0 M1.42 9a16 16 0 0 1 21.16 0 M8.53 16.11a6 6 0 0 1 6.95 0 M12 20h0.01", null);
        def("monitor", "M4 3h16a2 2 0 0 1 2 2v10a2 2 0 0 1 -2 2H4a2 2 0 0 1 -2 -2V5a2 2 0 0 1 2 -2z M8 21h8 M12 17v4", null);
        def("volume", "M11 5L6 9H2v6h4l5 4z M19.07 4.93a10 10 0 0 1 0 14.14 M15.54 8.46a5 5 0 0 1 0 7.07", null);
        def("rotate", "M23 4v6h-6 M20.49 15a9 9 0 1 1 -2.12 -9.36L23 10", null);
        def("image", "M5 3h14a2 2 0 0 1 2 2v14a2 2 0 0 1 -2 2H5a2 2 0 0 1 -2 -2V5a2 2 0 0 1 2 -2z "
                + "M7 8.5a1.5 1.5 0 1 0 3 0a1.5 1.5 0 1 0 -3 0 M21 15l-5 -5L5 21", null);
        def("sun", "M7 12a5 5 0 1 0 10 0a5 5 0 1 0 -10 0 M12 1v2 M12 21v2 M4.22 4.22l1.42 1.42 "
                + "M18.36 18.36l1.42 1.42 M1 12h2 M21 12h2 M4.22 19.78l1.42 -1.42 M18.36 5.64l1.42 -1.42", null);
        def("moon", "M21 12.79A9 9 0 1 1 11.21 3A7 7 0 0 0 21 12.79z", null);
        def("cloud", "M18 10h-1.26A8 8 0 1 0 9 20h9a5 5 0 0 0 0 -10z", null);
        def("rain", "M16 13v8 M8 13v8 M12 15v8 M20 16.58A5 5 0 0 0 18 7h-1.26A8 8 0 1 0 4 15.25", null);
        def("drizzle", "M8 19v2 M8 13v2 M16 19v2 M16 13v2 M12 21v2 M12 15v2 "
                + "M20 16.58A5 5 0 0 0 18 7h-1.26A8 8 0 1 0 4 15.25", null);
        def("snow", "M20 17.58A5 5 0 0 0 18 8h-1.26A8 8 0 1 0 4 16.25 M8 16h0.01 M8 20h0.01 "
                + "M12 18h0.01 M12 22h0.01 M16 16h0.01 M16 20h0.01", null);
        def("storm", "M19 16.9A5 5 0 0 0 18 7h-1.26A8 8 0 1 0 5.12 16 M13 11l-4 6h6l-4 6", null);
        def("fog", "M3 8h18 M5 12h14 M3 16h18 M7 20h10", null);
    }

    private static void def(String name, String stroke, String fill) {
        DEF.put(name, new String[]{stroke, fill});
    }

    private static String dots() {
        StringBuilder b = new StringBuilder();
        int[] c = {6, 12, 18};
        for (int y : c) {
            for (int x : c) {
                b.append("M").append(x - 1.7f).append(' ').append(y)
                        .append("a1.7 1.7 0 1 0 3.4 0a1.7 1.7 0 1 0 -3.4 0 ");
            }
        }
        return b.toString();
    }

    static Path[] paths(String name) {
        synchronized (CACHE) {
            Path[] p = CACHE.get(name);
            if (p != null) return p;
            String[] d = DEF.get(name);
            if (d == null) d = DEF.get("apps");
            p = new Path[]{d[0] == null ? null : SvgPath.parse(d[0]), d[1] == null ? null : SvgPath.parse(d[1])};
            CACHE.put(name, p);
            return p;
        }
    }

    private Path[] paths;
    private final Paint stroke = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
    private String name;

    GlyphDrawable(String name, int color) {
        stroke.setStyle(Paint.Style.STROKE);
        stroke.setStrokeCap(Paint.Cap.ROUND);
        stroke.setStrokeJoin(Paint.Join.ROUND);
        stroke.setStrokeWidth(2f);
        fill.setStyle(Paint.Style.FILL);
        setName(name);
        setColor(color);
    }

    void setName(String n) {
        name = n;
        paths = paths(n);
        invalidateSelf();
    }

    String getName() {
        return name;
    }

    void setColor(int c) {
        stroke.setColor(c);
        fill.setColor(c);
        invalidateSelf();
    }

    void setStrokeWidth(float w) {
        stroke.setStrokeWidth(w);
        invalidateSelf();
    }

    @Override
    public void draw(Canvas c) {
        Rect b = getBounds();
        float size = Math.min(b.width(), b.height());
        if (size <= 0) return;
        float sc = size / 24f;
        int save = c.save();
        c.translate(b.exactCenterX() - 12 * sc, b.exactCenterY() - 12 * sc);
        c.scale(sc, sc);
        if (paths[0] != null) c.drawPath(paths[0], stroke);
        if (paths[1] != null) c.drawPath(paths[1], fill);
        c.restoreToCount(save);
    }

    @Override
    public void setAlpha(int alpha) {
        stroke.setAlpha(alpha);
        fill.setAlpha(alpha);
    }

    @Override
    public void setColorFilter(ColorFilter cf) {
        stroke.setColorFilter(cf);
        fill.setColorFilter(cf);
    }

    @Override
    @SuppressWarnings("deprecation")
    public int getOpacity() {
        return PixelFormat.TRANSLUCENT;
    }
}
