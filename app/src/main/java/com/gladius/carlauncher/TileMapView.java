package com.gladius.carlauncher;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.ColorMatrix;
import android.graphics.ColorMatrixColorFilter;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.Rect;
import android.os.SystemClock;
import android.util.LruCache;
import android.view.View;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLEncoder;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * North-up street map with the car position.
 * Styles: OpenStreetMap darkened in the app (default, no key), OpenStreetMap light,
 * or CARTO Dark Matter (needs a free CARTO key). Map data (c) OpenStreetMap contributors.
 * Tiles are cached on disk, so areas you have driven work without internet.
 */
final class TileMapView extends View implements CarMap {
    static final String STYLE_VECTOR = "vector";
    static final String STYLE_OSM_DARK = "osm_dark";
    static final String STYLE_OSM = "osm";
    static final String STYLE_CARTO = "carto";

    private static final String UA =
            "CarLauncher/1.1 (personal head unit launcher; github.com/gahramanov/qf001-launcher)";
    private static final ExecutorService POOL = Executors.newFixedThreadPool(2);
    private static final LruCache<String, Bitmap> MEM = new LruCache<String, Bitmap>(
            (int) Math.min(Runtime.getRuntime().maxMemory() / 8, 48L * 1024 * 1024)) {
        @Override
        protected int sizeOf(String key, Bitmap b) {
            return b.getByteCount();
        }
    };
    private static final Set<String> PENDING = Collections.synchronizedSet(new HashSet<String>());
    private static final Map<String, Long> FAILED = Collections.synchronizedMap(new HashMap<String, Long>());
    private static boolean cleaned;

    private final File dir;
    private final float scale;
    private final String style;
    private final String key;
    private double lat = 52.2297, lon = 21.0122;
    private float bearing;
    private boolean fix;
    private boolean hasBearing;
    private int zoom = 16;
    private int accent = Prefs.DEFAULT_ACCENT;

    private float anchorX = 0.5f, anchorY = 0.6f;

    // What is drawn right now: glides towards each GPS fix so the map moves smoothly.
    private double dLat = lat, dLon = lon;
    private float dBearing;
    private double fromLat, fromLon;
    private long animStart, animDur, lastFixAt, lastFrameAt, lastBackdropAt;
    private final List<GlassPanel> backdrops = new ArrayList<>();
    private boolean forBackdrop;
    private final Runnable refreshBackdrops = new Runnable() {
        @Override
        public void run() {
            for (GlassPanel g : backdrops) g.refreshBackdrop();
        }
    };

    private final Paint bmp = new Paint(Paint.FILTER_BITMAP_FLAG);
    private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint txt = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Rect dst = new Rect();
    private final Path arrow = new Path();

    TileMapView(Context c) {
        super(c);
        scale = Ui.s;
        String k = Prefs.cartoKey(c);
        String s = Prefs.mapStyle(c);
        if (STYLE_CARTO.equals(s) && k.length() == 0) s = STYLE_OSM_DARK;
        if (!STYLE_CARTO.equals(s) && !STYLE_OSM.equals(s)) s = STYLE_OSM_DARK;
        style = s;
        key = k;
        if (STYLE_OSM_DARK.equals(style)) bmp.setColorFilter(darkFilter());
        dir = new File(c.getCacheDir(), "tiles");
        if (!dir.exists()) dir.mkdirs();
        txt.setColor(0x99FFFFFF);
        txt.setTextAlign(Paint.Align.CENTER);
        if (!cleaned) {
            cleaned = true;
            POOL.execute(new Runnable() {
                @Override
                public void run() {
                    trimDisk();
                }
            });
        }
    }

    /** Inverts lightness but keeps the colours' hue, like a browser "dark mode" for maps. */
    private static ColorMatrixColorFilter darkFilter() {
        ColorMatrix m = new ColorMatrix(new float[]{
                -1, 0, 0, 0, 255,
                0, -1, 0, 0, 255,
                0, 0, -1, 0, 255,
                0, 0, 0, 1, 0});
        ColorMatrix hue180 = new ColorMatrix(new float[]{
                -0.574f, 1.430f, 0.144f, 0, 0,
                0.426f, 0.430f, 0.144f, 0, 0,
                0.426f, 1.430f, -0.856f, 0, 0,
                0, 0, 0, 1, 0});
        ColorMatrix tint = new ColorMatrix();
        tint.setScale(0.9f, 0.92f, 1.0f, 1f);
        m.postConcat(hue180);
        m.postConcat(tint);
        return new ColorMatrixColorFilter(m);
    }

    @Override
    public void setAccent(int a) {
        accent = a;
        invalidate();
    }

    @Override
    public void setLocation(double lat, double lon, float bearing, boolean hasBearing) {
        long now = SystemClock.uptimeMillis();
        boolean jump = !fix || metres(dLat, dLon, lat, lon) > 300;
        this.lat = lat;
        this.lon = lon;
        this.bearing = norm(bearing);
        this.hasBearing = hasBearing;
        this.fix = true;
        if (jump) {
            dLat = lat;
            dLon = lon;
            dBearing = this.bearing;
            animDur = 0;
        } else {
            long gap = lastFixAt == 0 ? 1000 : now - lastFixAt;
            fromLat = dLat;
            fromLon = dLon;
            animStart = now;
            // Slightly longer than the gap between fixes, so the motion never stops between them.
            animDur = Math.max(200, Math.min(2000, Math.round(gap * 1.1)));
        }
        lastFixAt = now;
        invalidate();
    }

    /** Moves the drawn position and heading one frame towards the latest fix. True while still moving. */
    private boolean step() {
        long now = SystemClock.uptimeMillis();
        float dt = lastFrameAt == 0 ? 0.016f : Math.min(0.1f, (now - lastFrameAt) / 1000f);
        lastFrameAt = now;
        float t = animDur <= 0 ? 1f : Math.min(1f, (now - animStart) / (float) animDur);
        if (t >= 1f) {
            dLat = lat;
            dLon = lon;
        } else {
            dLat = fromLat + (lat - fromLat) * t;
            dLon = fromLon + (lon - fromLon) * t;
        }
        float diff = ((norm(bearing) - norm(dBearing) + 540f) % 360f) - 180f;
        dBearing = Math.abs(diff) < 0.15f ? bearing : norm(dBearing + diff * (1f - (float) Math.exp(-dt / 0.45f)));
        boolean moving = t < 1f || dBearing != bearing;
        if (!moving) lastFrameAt = 0;
        return moving;
    }

    private static float norm(float b) {
        return ((b % 360f) + 360f) % 360f;
    }

    private static double metres(double lat1, double lon1, double lat2, double lon2) {
        double k = Math.cos(Math.toRadians((lat1 + lat2) / 2));
        double dy = (lat2 - lat1) * 111320.0, dx = (lon2 - lon1) * 111320.0 * k;
        return Math.sqrt(dx * dx + dy * dy);
    }

    /** Where the car sits on the map, as a fraction of the width and height. */
    @Override
    public void setAnchor(float fx, float fy) {
        anchorX = fx;
        anchorY = fy;
        invalidate();
    }

    @Override
    public void addBackdrop(GlassPanel g) {
        if (!backdrops.contains(g)) backdrops.add(g);
    }

    @Override
    public void removeBackdrop(GlassPanel g) {
        backdrops.remove(g);
    }

    /** Draws the map into a glass panel's blurred copy. */
    @Override
    public void drawForBackdrop(Canvas c) {
        forBackdrop = true;
        try {
            onDraw(c);
        } finally {
            forBackdrop = false;
        }
    }

    @Override
    public View view() {
        return this;
    }

    @Override
    public void setOnMapClick(final Runnable r) {
        setOnClickListener(r == null ? null : new OnClickListener() {
            @Override
            public void onClick(View v) {
                r.run();
            }
        });
    }

    @Override
    public void onStart() {
    }

    @Override
    public void onResume() {
    }

    @Override
    public void onPause() {
    }

    @Override
    public void onStop() {
    }

    @Override
    public void onDestroy() {
    }

    @Override
    public void onLowMemory() {
    }

    void setZoom(int z) {
        zoom = Math.max(3, Math.min(18, z));
        invalidate();
    }

    private int tileSize() {
        return Math.max(128, Math.round(256 * scale));
    }

    private boolean retina() {
        return STYLE_CARTO.equals(style) && tileSize() > 320;
    }

    @Override
    protected void onDraw(Canvas c) {
        int w = getWidth(), h = getHeight();
        boolean moving = !forBackdrop && step();
        c.drawColor(0xFF14171C);
        int ts = tileSize();
        double n = Math.pow(2, zoom);
        double wx = (dLon + 180.0) / 360.0 * n * ts;
        double latR = Math.toRadians(dLat);
        double wy = (1.0 - Math.log(Math.tan(latR) + 1.0 / Math.cos(latR)) / Math.PI) / 2.0 * n * ts;
        float cx = w * anchorX, cy = h * anchorY;
        double left = wx - cx, top = wy - cy;
        // Heading-up: the map turns around the car, so the arrow always points forward.
        float rot = norm(dBearing);
        int tx0, ty0, tx1, ty1;
        if (rot < 0.5f || rot > 359.5f) {
            rot = 0f;
            tx0 = (int) Math.floor(left / ts);
            ty0 = (int) Math.floor(top / ts);
            tx1 = (int) Math.floor((left + w) / ts);
            ty1 = (int) Math.floor((top + h) / ts);
        } else {
            // A turned map needs tiles out to the furthest screen corner.
            double r = Math.max(Math.max(Math.hypot(cx, cy), Math.hypot(w - cx, cy)),
                    Math.max(Math.hypot(cx, h - cy), Math.hypot(w - cx, h - cy)));
            tx0 = (int) Math.floor((wx - r) / ts);
            ty0 = (int) Math.floor((wy - r) / ts);
            tx1 = (int) Math.floor((wx + r) / ts);
            ty1 = (int) Math.floor((wy + r) / ts);
        }
        int save = c.save();
        if (rot != 0f) c.rotate(-rot, cx, cy);
        int max = (int) n;
        boolean r2x = retina();
        for (int ty = ty0; ty <= ty1; ty++) {
            if (ty < 0 || ty >= max) continue;
            for (int tx = tx0; tx <= tx1; tx++) {
                int x = ((tx % max) + max) % max;
                String k = style + "/" + zoom + "/" + x + "/" + ty + (r2x ? "@2x" : "");
                Bitmap b = MEM.get(k);
                int dl = (int) Math.round(tx * (double) ts - left);
                int dt = (int) Math.round(ty * (double) ts - top);
                if (b != null) {
                    // One pixel of overlap hides hairline seams when the map is turned.
                    int o = rot != 0f ? 1 : 0;
                    dst.set(dl, dt, dl + ts + o, dt + ts + o);
                    c.drawBitmap(b, null, dst, bmp);
                } else {
                    request(zoom, x, ty, k, r2x);
                }
            }
        }
        c.restoreToCount(save);
        drawMarker(c, cx, cy);
        txt.setTextSize(Math.max(8f, 9f * scale));
        String credit = STYLE_CARTO.equals(style)
                ? "© OpenStreetMap contributors © CARTO" : "© OpenStreetMap contributors";
        c.drawText(credit, w / 2f, h - 4f * scale, txt);
        if (!forBackdrop && !backdrops.isEmpty()) {
            // While gliding, refresh the blurred glass a few times a second, not every frame.
            long now = SystemClock.uptimeMillis();
            if (!moving || now - lastBackdropAt > 150) {
                lastBackdropAt = now;
                removeCallbacks(refreshBackdrops);
                post(refreshBackdrops);
            }
        }
        if (moving) postInvalidateOnAnimation();
    }

    private void drawMarker(Canvas c, float cx, float cy) {
        float s = scale;
        p.setStyle(Paint.Style.FILL);
        p.setColor(Ui.alpha(accent, 0x2A));
        c.drawCircle(cx, cy, 34 * s, p);
        p.setColor(0xFFFFFFFF);
        c.drawCircle(cx, cy, 16 * s, p);
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth(2 * s);
        p.setColor(0x55000000);
        c.drawCircle(cx, cy, 16 * s, p);
        p.setStyle(Paint.Style.FILL);
        // Always points straight up: the map turns, not the arrow.
        arrow.reset();
        arrow.moveTo(cx, cy - 11 * s);
        arrow.lineTo(cx + 9 * s, cy + 10 * s);
        arrow.lineTo(cx, cy + 5 * s);
        arrow.lineTo(cx - 9 * s, cy + 10 * s);
        arrow.close();
        p.setColor(fix ? accent : 0xFF8E8E93);
        c.drawPath(arrow, p);
    }

    private String url(int z, int x, int y, boolean r2x) {
        if (STYLE_CARTO.equals(style)) {
            String k;
            try {
                k = URLEncoder.encode(key, "UTF-8");
            } catch (Exception e) {
                k = key;
            }
            return "https://basemaps.cartocdn.com/rastertiles/dark_all/" + z + "/" + x + "/" + y
                    + (r2x ? "@2x" : "") + ".png?key=" + k;
        }
        return "https://tile.openstreetmap.org/" + z + "/" + x + "/" + y + ".png";
    }

    private void request(final int z, final int x, final int y, final String memKey, final boolean r2x) {
        if (PENDING.contains(memKey)) return;
        Long f = FAILED.get(memKey);
        if (f != null && SystemClock.elapsedRealtime() - f < 15000) return;
        PENDING.add(memKey);
        // Both OSM styles share the same downloaded tiles; only the drawing differs.
        final String fileStyle = STYLE_CARTO.equals(style) ? "carto" : "osm";
        POOL.execute(new Runnable() {
            @Override
            public void run() {
                Bitmap b = null;
                File file = new File(dir, fileStyle + "_" + z + "_" + x + "_" + y + (r2x ? "@2x" : "") + ".png");
                try {
                    if (file.exists()) b = BitmapFactory.decodeFile(file.getAbsolutePath());
                    if (b == null) {
                        byte[] data = download(url(z, x, y, r2x));
                        if (data != null) {
                            b = BitmapFactory.decodeByteArray(data, 0, data.length);
                            if (b != null) write(file, data);
                        }
                    }
                } catch (Throwable t) {
                    b = null;
                }
                if (b != null) {
                    MEM.put(memKey, b);
                    FAILED.remove(memKey);
                } else {
                    FAILED.put(memKey, SystemClock.elapsedRealtime());
                }
                PENDING.remove(memKey);
                postInvalidate();
            }
        });
    }

    private static byte[] download(String u) {
        HttpURLConnection con = null;
        try {
            con = (HttpURLConnection) new URL(u).openConnection();
            con.setConnectTimeout(8000);
            con.setReadTimeout(10000);
            con.setRequestProperty("User-Agent", UA);
            if (con.getResponseCode() != 200) return null;
            InputStream in = con.getInputStream();
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            byte[] buf = new byte[16384];
            int r;
            while ((r = in.read(buf)) > 0) out.write(buf, 0, r);
            in.close();
            return out.toByteArray();
        } catch (Exception e) {
            return null;
        } finally {
            if (con != null) con.disconnect();
        }
    }

    private static void write(File f, byte[] data) {
        try {
            FileOutputStream o = new FileOutputStream(f);
            o.write(data);
            o.close();
        } catch (Exception ignored) {
        }
    }

    /** Removes tiles from version 1.0 (watermarked) and keeps the cache under about 6000 tiles. */
    private void trimDisk() {
        File[] files = dir.listFiles();
        if (files == null) return;
        for (File f : files) {
            String n = f.getName();
            if (n.length() > 0 && Character.isDigit(n.charAt(0))) f.delete();
        }
        files = dir.listFiles();
        if (files == null || files.length < 6000) return;
        Arrays.sort(files, new Comparator<File>() {
            @Override
            public int compare(File a, File b) {
                return Long.compare(a.lastModified(), b.lastModified());
            }
        });
        for (int i = 0; i < files.length / 2; i++) files[i].delete();
    }
}
