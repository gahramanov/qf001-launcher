package com.gladius.carlauncher;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Camera;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PorterDuff;
import android.graphics.PorterDuffXfermode;
import android.graphics.RadialGradient;
import android.graphics.RectF;
import android.graphics.Shader;
import android.os.SystemClock;
import android.view.GestureDetector;
import android.view.MotionEvent;
import android.view.ScaleGestureDetector;
import android.view.View;

/**
 * The showroom on the My car page: a dark stage with a glowing grid floor and
 * the car photo standing on it. Drag tilts the photo in 3D, pinch zooms,
 * double-tap resets, and "auto" sways it slowly with a moving light sweep.
 */
final class CarStageView extends View {

    interface Listener {
        void onTouched();
    }

    // Layout in design units on the 1024 x 564 stage.
    private static final float CX = 560f, BY = 380f, MAX_H = 300f, MAX_W = 610f;
    private static final float VX = 610f, VY = 250f;
    private static final float AUTO_SWING = 13f, AUTO_PERIOD = 10f;

    private Bitmap photo, refl;
    private boolean cutOut;
    private final int accent;
    private Listener listener;

    private float dragY, dragX;
    private float zoom = 1f;
    private boolean down, auto, running;
    private float lastX, lastY;
    private long lastFrame;
    private float autoTime, gridPhase;

    private final Camera cam = new Camera();
    private final Matrix m = new Matrix(), cm = new Matrix(), mr = new Matrix();
    private final Paint bmp = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
    private final Paint reflPaint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
    private final Paint grid = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint sweep = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint edge = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF rect = new RectF();
    private final Path clip = new Path();
    private final ScaleGestureDetector scaleDet;
    private final GestureDetector tapDet;
    private final GlyphDrawable placeholder;

    private int shadersW, shadersH;
    private Shader bgShader, fadeShader, vigShader, spotShader, shadowShader;

    CarStageView(Context c, int accent) {
        super(c);
        this.accent = accent;
        grid.setStyle(Paint.Style.STROKE);
        grid.setColor(Ui.alpha(accent, 0x4A));
        sweep.setXfermode(new PorterDuffXfermode(PorterDuff.Mode.SRC_ATOP));
        edge.setStyle(Paint.Style.STROKE);
        edge.setColor(0x2EFFFFFF);
        placeholder = new GlyphDrawable("car", 0x2EFFFFFF);
        placeholder.setStrokeWidth(1.1f);
        shadowShader = new RadialGradient(0, 0, 1f, new int[]{0xE6000000, 0x99000000, 0x00000000},
                new float[]{0f, 0.45f, 1f}, Shader.TileMode.CLAMP);

        scaleDet = new ScaleGestureDetector(c, new ScaleGestureDetector.SimpleOnScaleGestureListener() {
            @Override
            public boolean onScale(ScaleGestureDetector d) {
                zoom = Math.max(0.7f, Math.min(1.7f, zoom * d.getScaleFactor()));
                kick();
                return true;
            }
        });
        tapDet = new GestureDetector(c, new GestureDetector.SimpleOnGestureListener() {
            @Override
            public boolean onDoubleTap(MotionEvent e) {
                resetView();
                return true;
            }
        });
    }

    void setListener(Listener l) {
        listener = l;
    }

    void setPhoto(Bitmap b) {
        photo = b;
        refl = null;
        cutOut = false;
        if (b != null) {
            cutOut = CarPhoto.isCutOut(b);
            try {
                refl = CarPhoto.reflection(b);
            } catch (Throwable t) {
                refl = null;
            }
        }
        invalidate();
    }

    void setAuto(boolean on) {
        auto = on;
        kick();
    }

    boolean isAuto() {
        return auto;
    }

    /** The page is on screen (true) or not (false); stops drawing in the background. */
    void setRunning(boolean on) {
        running = on;
        lastFrame = 0;
        if (on) kick();
    }

    void resetView() {
        zoom = 1f;
        dragY = 0f;
        dragX = 0f;
        autoTime = 0f;
        kick();
    }

    private void kick() {
        if (running) postInvalidateOnAnimation();
    }

    @Override
    protected void onSizeChanged(int w, int h, int ow, int oh) {
        super.onSizeChanged(w, h, ow, oh);
        shadersW = 0;
    }

    private void makeShaders(float w, float h, float k) {
        if (shadersW == (int) w && shadersH == (int) h) return;
        shadersW = (int) w;
        shadersH = (int) h;
        int glow = Ui.shade(accent, 0.17f) | 0xFF000000;
        bgShader = new RadialGradient(w * 0.58f, h * 0.48f, w * 0.62f,
                new int[]{glow, 0xFF0D0B0C, 0xFF030304}, new float[]{0f, 0.55f, 1f}, Shader.TileMode.CLAMP);
        fadeShader = new LinearGradient(0, VY * k, 0, h,
                new int[]{0xF2050405, 0x33050405, 0x00050405}, new float[]{0f, 0.25f, 1f}, Shader.TileMode.CLAMP);
        vigShader = new RadialGradient(w * 0.5f, h * 0.55f, w * 0.62f,
                new int[]{0x00000000, 0x00000000, 0xE6000000}, new float[]{0f, 0.55f, 1f}, Shader.TileMode.CLAMP);
        spotShader = new RadialGradient(CX * k, 210 * k, 300 * k,
                new int[]{0x1CFFFFFF, 0x00FFFFFF}, null, Shader.TileMode.CLAMP);
    }

    @Override
    protected void onDraw(Canvas c) {
        float w = getWidth(), h = getHeight();
        if (w <= 0 || h <= 0) return;
        float k = w / 1024f;
        makeShaders(w, h, k);

        long now = SystemClock.uptimeMillis();
        float dt = lastFrame == 0 ? 0f : Math.min(0.05f, (now - lastFrame) / 1000f);
        lastFrame = now;
        if (!down) {
            float f = (float) Math.exp(-dt * 3.2f);
            dragY *= f;
            dragX *= f;
            if (Math.abs(dragY) < 0.03f) dragY = 0f;
            if (Math.abs(dragX) < 0.03f) dragX = 0f;
        }
        if (auto) {
            autoTime += dt;
            gridPhase += dt * 0.35f;
        }
        float tiltY = (auto ? AUTO_SWING * (float) Math.sin(2 * Math.PI * autoTime / AUTO_PERIOD) : 0f) + dragY;
        float tiltX = dragX;

        // Background glow
        fill.setShader(bgShader);
        c.drawRect(0, 0, w, h, fill);

        // Grid floor running to the horizon
        float vx = VX * k, vy = VY * k;
        grid.setStrokeWidth(Math.max(1f, 1.3f * k));
        for (int i = -16; i <= 16; i++) {
            c.drawLine(vx, vy, vx + i * 120f * k, h, grid);
        }
        float base = 6f * k;
        float frac = gridPhase - (float) Math.floor(gridPhase);
        for (int n = 0; n < 40; n++) {
            float y = vy + base * ((float) Math.pow(1.32, n + frac) - 1f);
            if (y > h) break;
            c.drawLine(0, y, w, y, grid);
        }
        fill.setShader(fadeShader);
        c.drawRect(0, vy, w, h, fill);
        fill.setShader(spotShader);
        c.drawCircle(CX * k, 210 * k, 300 * k, fill);

        if (photo == null) {
            int s = Math.round(200 * k);
            int cx = Math.round(CX * k), cy = Math.round((BY - 120) * k);
            placeholder.setBounds(cx - s / 2, cy - s / 2, cx + s / 2, cy + s / 2);
            placeholder.draw(c);
        } else {
            drawCar(c, k, tiltY, tiltX);
        }

        fill.setShader(vigShader);
        c.drawRect(0, 0, w, h, fill);
        fill.setShader(null);

        boolean moving = down || auto || dragY != 0f || dragX != 0f;
        if (moving && running) postInvalidateOnAnimation();
        else lastFrame = 0;
    }

    private void drawCar(Canvas c, float k, float tiltY, float tiltX) {
        float bw = photo.getWidth(), bh = photo.getHeight();
        float sc = Math.min(MAX_H * k / bh, MAX_W * k / bw) * zoom;
        float dw = bw * sc, dh = bh * sc;
        float cx = CX * k, by = BY * k;

        // Soft shadow on the floor
        float sw = dw * 0.5f * (cutOut ? 0.98f : 0.9f), sh = Math.max(6f * k, dh * 0.09f);
        int save = c.save();
        c.translate(cx, by - sh * 0.3f);
        c.scale(sw, sh);
        fill.setShader(shadowShader);
        c.drawCircle(0, 0, 1f, fill);
        fill.setShader(null);
        c.restoreToCount(save);

        // 3D tilt around the middle of the picture
        m.setTranslate(-bw / 2f, -bh / 2f);
        m.postScale(sc, sc);
        cam.save();
        cam.setLocation(0, 0, -14f * Math.max(1f, k));
        cam.rotateX(tiltX);
        cam.rotateY(tiltY);
        cam.getMatrix(cm);
        cam.restore();
        m.postConcat(cm);
        m.postTranslate(cx, by - dh / 2f);

        // Reflection on the glossy floor
        if (refl != null) {
            mr.set(m);
            mr.preTranslate(0, bh);
            reflPaint.setAlpha(cutOut ? 60 : 34);
            c.drawBitmap(refl, mr, reflPaint);
        }

        rect.set(0, 0, bw, bh);
        m.mapRect(rect);
        int layer = c.saveLayer(rect, null);
        if (cutOut) {
            c.drawBitmap(photo, m, bmp);
        } else {
            int s2 = c.save();
            c.concat(m);
            clip.reset();
            float r = 22f * k / sc;
            clip.addRoundRect(0, 0, bw, bh, r, r, Path.Direction.CW);
            c.clipPath(clip);
            c.drawBitmap(photo, 0, 0, bmp);
            edge.setStrokeWidth(2f / sc);
            c.drawPath(clip, edge);
            c.restoreToCount(s2);
        }
        // A band of light that moves across the paint as the car turns
        float pos = 0.5f + tiltY / 34f;
        float bx = rect.left + rect.width() * pos;
        float band = rect.width() * 0.22f;
        sweep.setShader(new LinearGradient(bx - band, rect.top, bx + band, rect.bottom,
                new int[]{0x00FFFFFF, 0x30FFFFFF, 0x00FFFFFF}, null, Shader.TileMode.CLAMP));
        c.drawRect(rect, sweep);
        sweep.setShader(null);
        c.restoreToCount(layer);
    }

    @Override
    public boolean onTouchEvent(MotionEvent e) {
        int a = e.getActionMasked();
        if (a == MotionEvent.ACTION_DOWN && listener != null) listener.onTouched();
        scaleDet.onTouchEvent(e);
        tapDet.onTouchEvent(e);
        float k = Math.max(0.1f, getWidth() / 1024f);
        switch (a) {
            case MotionEvent.ACTION_DOWN:
                down = true;
                lastX = e.getX();
                lastY = e.getY();
                kick();
                break;
            case MotionEvent.ACTION_POINTER_UP: {
                int keep = e.getActionIndex() == 0 ? 1 : 0;
                lastX = e.getX(keep);
                lastY = e.getY(keep);
                break;
            }
            case MotionEvent.ACTION_MOVE:
                if (e.getPointerCount() == 1 && !scaleDet.isInProgress()) {
                    float dx = (e.getX() - lastX) / k, dy = (e.getY() - lastY) / k;
                    dragY = Math.max(-34f, Math.min(34f, dragY + dx * 0.16f));
                    dragX = Math.max(-9f, Math.min(9f, dragX - dy * 0.06f));
                }
                lastX = e.getX();
                lastY = e.getY();
                kick();
                break;
            case MotionEvent.ACTION_UP:
            case MotionEvent.ACTION_CANCEL:
                down = false;
                kick();
                break;
            default:
                break;
        }
        return true;
    }
}
