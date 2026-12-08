package com.gladius.carlauncher;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.Rect;
import android.os.SystemClock;
import android.view.Choreographer;
import android.view.View;
import android.widget.FrameLayout;

import org.maplibre.android.MapLibre;
import org.maplibre.android.camera.CameraPosition;
import org.maplibre.android.camera.CameraUpdateFactory;
import org.maplibre.android.geometry.LatLng;
import org.maplibre.android.maps.MapLibreMap;
import org.maplibre.android.maps.MapLibreMapOptions;
import org.maplibre.android.maps.MapView;
import org.maplibre.android.maps.OnMapReadyCallback;
import org.maplibre.android.maps.Style;
import org.maplibre.android.maps.UiSettings;

import java.util.ArrayList;
import java.util.List;

/**
 * Clean dark vector map (OpenFreeMap "dark" style, drawn by MapLibre).
 * Free, no API key. Heading-up: the map turns with the driving direction, tilted like a car navigator.
 * Map data (c) OpenStreetMap contributors, tiles from OpenFreeMap / OpenMapTiles.
 */
final class VectorMapView extends FrameLayout implements CarMap {
    static final String STYLE_URL = "https://tiles.openfreemap.org/styles/dark";
    private static final double ZOOM = 16.4;
    private static final long SNAP_GAP_MS = 700;

    private final MapView mapView;
    private final MarkerLayer marker;
    private MapLibreMap map;
    private float anchorX = 0.5f, anchorY = 0.62f;
    private double lat = 52.2297, lon = 21.0122;
    private float bearing;
    private boolean hasBearing;
    private boolean fix;
    private Runnable click;

    // What the camera shows right now. It glides towards each new GPS fix at a steady
    // pace, so the map moves smoothly between fixes instead of jumping once a second.
    private double dLat = lat, dLon = lon;
    private float dBearing;
    private double fromLat, fromLon;
    private long animStart, animDur, lastFixAt, lastFrameAt;
    private boolean active, looping;
    private final Choreographer.FrameCallback frame = new Choreographer.FrameCallback() {
        @Override
        public void doFrame(long frameTimeNanos) {
            looping = false;
            step();
        }
    };

    private Bitmap snapshot;
    private long lastSnap;
    private boolean snapPending;
    private final List<GlassPanel> backdrops = new ArrayList<>();
    private final Paint bmpPaint = new Paint(Paint.FILTER_BITMAP_FLAG);
    private final Rect dst = new Rect();

    private final Runnable snapNow = new Runnable() {
        @Override
        public void run() {
            snapPending = false;
            snap();
        }
    };

    VectorMapView(Context c) {
        super(c);
        MapLibre.getInstance(c);
        MapLibreMapOptions opts = MapLibreMapOptions.createFromAttributes(c)
                .textureMode(true)
                .logoEnabled(false)
                .attributionEnabled(false)
                .compassEnabled(false);
        mapView = new MapView(c, opts);
        mapView.onCreate(null);
        addView(mapView, new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT));
        marker = new MarkerLayer(c);
        addView(marker, new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT));
        setBackgroundColor(0xFF14171C);

        mapView.getMapAsync(new OnMapReadyCallback() {
            @Override
            public void onMapReady(MapLibreMap m) {
                map = m;
                UiSettings u = m.getUiSettings();
                u.setAllGesturesEnabled(false);
                u.setLogoEnabled(false);
                u.setAttributionEnabled(false);
                u.setCompassEnabled(false);
                m.setStyle(new Style.Builder().fromUri(STYLE_URL), new Style.OnStyleLoaded() {
                    @Override
                    public void onStyleLoaded(Style style) {
                        moveCamera();
                        requestSnap();
                    }
                });
                m.addOnMapClickListener(new MapLibreMap.OnMapClickListener() {
                    @Override
                    public boolean onMapClick(LatLng point) {
                        if (click != null) click.run();
                        return true;
                    }
                });
                m.addOnCameraIdleListener(new MapLibreMap.OnCameraIdleListener() {
                    @Override
                    public void onCameraIdle() {
                        requestSnap();
                    }
                });
                moveCamera();
            }
        });
        mapView.addOnDidFinishRenderingMapListener(new MapView.OnDidFinishRenderingMapListener() {
            @Override
            public void onDidFinishRenderingMap(boolean fully) {
                requestSnap();
            }
        });
    }

    // ---------------------------------------------------------------- CarMap

    @Override
    public View view() {
        return this;
    }

    @Override
    public void setAccent(int accent) {
        marker.accent = accent;
        marker.invalidate();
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
        marker.invalidate();
        if (jump) {
            // First fix, or a big jump: go straight there.
            dLat = lat;
            dLon = lon;
            dBearing = this.bearing;
            animDur = 0;
            lastFixAt = now;
            moveCamera();
            return;
        }
        long gap = lastFixAt == 0 ? 1000 : now - lastFixAt;
        lastFixAt = now;
        fromLat = dLat;
        fromLon = dLon;
        animStart = now;
        // A steady glide that lasts a little longer than the gap between fixes,
        // so the next fix arrives while the car is still moving: no stop-and-go.
        animDur = Math.max(200, Math.min(2000, Math.round(gap * 1.1)));
        loop();
    }

    private void loop() {
        if (!active || looping) return;
        looping = true;
        Choreographer.getInstance().postFrameCallback(frame);
    }

    private void step() {
        long now = SystemClock.uptimeMillis();
        float dt = lastFrameAt == 0 ? 0.016f : Math.min(0.1f, (now - lastFrameAt) / 1000f);
        lastFrameAt = now;
        float t = animDur <= 0 ? 1f : Math.min(1f, (now - animStart) / (float) animDur);
        dLat = fromLat + (lat - fromLat) * t;
        dLon = fromLon + (lon - fromLon) * t;
        if (t >= 1f) {
            dLat = lat;
            dLon = lon;
        }
        // Turn smoothly, the short way round.
        float diff = turn(dBearing, bearing);
        dBearing = Math.abs(diff) < 0.15f ? bearing : norm(dBearing + diff * (1f - (float) Math.exp(-dt / 0.45f)));
        moveCamera();
        if (t < 1f || dBearing != bearing) loop();
        else lastFrameAt = 0;
    }

    private static float norm(float b) {
        return ((b % 360f) + 360f) % 360f;
    }

    /** Signed smallest turn from a to b, in degrees (-180..180). */
    private static float turn(float a, float b) {
        return ((norm(b) - norm(a) + 540f) % 360f) - 180f;
    }

    private static double metres(double lat1, double lon1, double lat2, double lon2) {
        double k = Math.cos(Math.toRadians((lat1 + lat2) / 2));
        double dy = (lat2 - lat1) * 111320.0, dx = (lon2 - lon1) * 111320.0 * k;
        return Math.sqrt(dx * dx + dy * dy);
    }

    @Override
    public void setAnchor(float fx, float fy) {
        anchorX = fx;
        anchorY = fy;
        marker.invalidate();
        moveCamera();
    }

    @Override
    public void setOnMapClick(Runnable r) {
        click = r;
    }

    @Override
    public void drawForBackdrop(Canvas c) {
        Bitmap b = snapshot;
        if (b == null || b.isRecycled()) {
            c.drawColor(0xFF14171C);
            return;
        }
        dst.set(0, 0, getWidth(), getHeight());
        c.drawBitmap(b, null, dst, bmpPaint);
    }

    @Override
    public void addBackdrop(GlassPanel g) {
        if (!backdrops.contains(g)) backdrops.add(g);
    }

    @Override
    public void removeBackdrop(GlassPanel g) {
        backdrops.remove(g);
    }

    @Override
    public void onStart() {
        mapView.onStart();
    }

    @Override
    public void onResume() {
        mapView.onResume();
        active = true;
        lastFrameAt = 0;
        loop();
    }

    @Override
    public void onPause() {
        active = false;
        looping = false;
        Choreographer.getInstance().removeFrameCallback(frame);
        // Land on the latest fix so nothing is left half-way.
        dLat = lat;
        dLon = lon;
        dBearing = bearing;
        animDur = 0;
        moveCamera();
        mapView.onPause();
    }

    @Override
    public void onStop() {
        mapView.onStop();
    }

    @Override
    public void onDestroy() {
        active = false;
        Choreographer.getInstance().removeFrameCallback(frame);
        removeCallbacks(snapNow);
        mapView.onDestroy();
    }

    @Override
    public void onLowMemory() {
        mapView.onLowMemory();
    }

    // ---------------------------------------------------------------- camera

    @Override
    protected void onSizeChanged(int w, int h, int oldw, int oldh) {
        super.onSizeChanged(w, h, oldw, oldh);
        moveCamera();
    }

    private void moveCamera() {
        MapLibreMap m = map;
        int w = getWidth(), h = getHeight();
        if (m == null || w == 0 || h == 0) return;
        double ax = w * anchorX, ay = h * anchorY;
        double left = Math.max(0, 2 * ax - w), right = Math.max(0, w - 2 * ax);
        double top = Math.max(0, 2 * ay - h), bottom = Math.max(0, h - 2 * ay);
        CameraPosition pos = new CameraPosition.Builder()
                .target(new LatLng(dLat, dLon))
                .zoom(ZOOM)
                // Heading-up like a car navigator: the map turns, the arrow keeps pointing forward.
                .bearing(dBearing)
                .tilt(45)
                .padding(left, top, right, bottom)
                .build();
        m.moveCamera(CameraUpdateFactory.newCameraPosition(pos));
    }

    // -------------------------------------------------------------- snapshot

    private void requestSnap() {
        if (backdrops.isEmpty() || snapPending) return;
        long wait = SNAP_GAP_MS - (SystemClock.elapsedRealtime() - lastSnap);
        snapPending = true;
        postDelayed(snapNow, Math.max(0, wait));
    }

    private void snap() {
        MapLibreMap m = map;
        if (m == null || backdrops.isEmpty()) return;
        lastSnap = SystemClock.elapsedRealtime();
        m.snapshot(new MapLibreMap.SnapshotReadyCallback() {
            @Override
            public void onSnapshotReady(Bitmap b) {
                snapshot = b;
                for (GlassPanel g : backdrops) g.refreshBackdrop();
            }
        });
    }

    // ---------------------------------------------------------------- marker

    /** The car marker and the map credit, drawn above the map. */
    private final class MarkerLayer extends View {
        int accent = Prefs.DEFAULT_ACCENT;
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint txt = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Path arrow = new Path();

        MarkerLayer(Context c) {
            super(c);
            txt.setColor(0x99FFFFFF);
            txt.setTextAlign(Paint.Align.CENTER);
        }

        @Override
        protected void onDraw(Canvas c) {
            float w = getWidth(), h = getHeight(), s = Ui.s;
            float cx = w * anchorX, cy = h * anchorY;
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
            // The map turns with the car, so the arrow always points straight up (forward).
            arrow.reset();
            arrow.moveTo(cx, cy - 11 * s);
            arrow.lineTo(cx + 9 * s, cy + 10 * s);
            arrow.lineTo(cx, cy + 5 * s);
            arrow.lineTo(cx - 9 * s, cy + 10 * s);
            arrow.close();
            p.setColor(fix ? accent : 0xFF8E8E93);
            c.drawPath(arrow, p);
            txt.setTextSize(Math.max(8f, 9f * s));
            c.drawText("© OpenFreeMap © OpenMapTiles © OpenStreetMap contributors", w / 2f, h - 4f * s, txt);
        }
    }
}
