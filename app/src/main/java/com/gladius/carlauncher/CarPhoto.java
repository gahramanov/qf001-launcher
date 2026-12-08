package com.gladius.carlauncher;

import android.app.Activity;
import android.content.ActivityNotFoundException;
import android.content.Context;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.PorterDuff;
import android.graphics.PorterDuffXfermode;
import android.graphics.Shader;
import android.net.Uri;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.provider.MediaStore;

import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;

/** The photo shown on the My car page: picking it, saving a copy, loading it back. */
final class CarPhoto {
    private CarPhoto() {}

    /** Longest side kept, in pixels. Big enough for the screen, small enough for memory. */
    private static final int MAX_SIDE = 1600;

    private static final Handler MAIN = new Handler(Looper.getMainLooper());

    interface Done {
        void onDone(Bitmap photo, String error);
    }

    static File file(Context c) {
        return new File(c.getFilesDir(), "car_photo.png");
    }

    static boolean has(Context c) {
        File f = file(c);
        return f.isFile() && f.length() > 0;
    }

    static void remove(Context c) {
        File f = file(c);
        if (f.exists()) f.delete();
    }

    /** Opens a picker. Tries the file browser first (it can see USB sticks), then the others. */
    static boolean startPick(Activity a, int req) {
        Intent open = new Intent(Intent.ACTION_OPEN_DOCUMENT);
        open.addCategory(Intent.CATEGORY_OPENABLE);
        open.setType("image/*");
        open.putExtra("android.content.extra.SHOW_ADVANCED", true);
        open.putExtra("android.content.extra.FANCY", true);

        Intent get = new Intent(Intent.ACTION_GET_CONTENT);
        get.addCategory(Intent.CATEGORY_OPENABLE);
        get.setType("image/*");

        Intent photos = Build.VERSION.SDK_INT >= 33 ? new Intent("android.provider.action.PICK_IMAGES") : null;
        Intent pick = new Intent(Intent.ACTION_PICK, MediaStore.Images.Media.EXTERNAL_CONTENT_URI);

        Intent[] tries = {open, get, photos, pick};
        for (Intent i : tries) {
            if (i == null) continue;
            try {
                a.startActivityForResult(i, req);
                return true;
            } catch (ActivityNotFoundException ignored) {
            } catch (SecurityException ignored) {
            }
        }
        return false;
    }

    /** Copies the picked image into the launcher's own storage, trimmed and resized. */
    static void save(final Context c, final Uri uri, final Done done) {
        final Context app = c.getApplicationContext();
        new Thread(new Runnable() {
            @Override
            public void run() {
                Bitmap out = null;
                String err = null;
                try {
                    Bitmap b = decode(app, uri);
                    if (b == null) {
                        err = "That file is not a picture the unit can read";
                    } else {
                        b = trim(b);
                        File tmp = new File(app.getFilesDir(), "car_photo.tmp");
                        FileOutputStream os = new FileOutputStream(tmp);
                        try {
                            b.compress(Bitmap.CompressFormat.PNG, 100, os);
                        } finally {
                            os.close();
                        }
                        File f = file(app);
                        if (f.exists()) f.delete();
                        if (!tmp.renameTo(f)) throw new Exception("could not save");
                        out = b;
                    }
                } catch (OutOfMemoryError e) {
                    err = "That picture is too big";
                } catch (Throwable t) {
                    err = "Could not open that picture";
                }
                final Bitmap res = out;
                final String e2 = err;
                MAIN.post(new Runnable() {
                    @Override
                    public void run() {
                        done.onDone(res, e2);
                    }
                });
            }
        }, "car-photo").start();
    }

    /** Loads the saved photo on a background thread. Gives null if there is none. */
    static void load(final Context c, final Done done) {
        final Context app = c.getApplicationContext();
        new Thread(new Runnable() {
            @Override
            public void run() {
                Bitmap b = null;
                try {
                    File f = file(app);
                    if (f.isFile()) {
                        BitmapFactory.Options o = new BitmapFactory.Options();
                        o.inPreferredConfig = Bitmap.Config.ARGB_8888;
                        b = BitmapFactory.decodeFile(f.getAbsolutePath(), o);
                    }
                } catch (Throwable ignored) {
                    b = null;
                }
                final Bitmap res = b;
                MAIN.post(new Runnable() {
                    @Override
                    public void run() {
                        done.onDone(res, null);
                    }
                });
            }
        }, "car-photo-load").start();
    }

    private static Bitmap decode(Context c, Uri uri) throws Exception {
        BitmapFactory.Options bounds = new BitmapFactory.Options();
        bounds.inJustDecodeBounds = true;
        InputStream in = c.getContentResolver().openInputStream(uri);
        if (in == null) return null;
        try {
            BitmapFactory.decodeStream(in, null, bounds);
        } finally {
            in.close();
        }
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null;
        int sample = 1;
        while (Math.max(bounds.outWidth, bounds.outHeight) / (sample * 2) >= MAX_SIDE) sample *= 2;
        BitmapFactory.Options o = new BitmapFactory.Options();
        o.inSampleSize = sample;
        o.inPreferredConfig = Bitmap.Config.ARGB_8888;
        in = c.getContentResolver().openInputStream(uri);
        if (in == null) return null;
        Bitmap b;
        try {
            b = BitmapFactory.decodeStream(in, null, o);
        } finally {
            in.close();
        }
        if (b == null) return null;
        int big = Math.max(b.getWidth(), b.getHeight());
        if (big > MAX_SIDE) {
            float k = MAX_SIDE / (float) big;
            Bitmap s = Bitmap.createScaledBitmap(b, Math.round(b.getWidth() * k), Math.round(b.getHeight() * k), true);
            if (s != b) b.recycle();
            b = s;
        }
        if (b.getConfig() != Bitmap.Config.ARGB_8888) {
            Bitmap s = b.copy(Bitmap.Config.ARGB_8888, false);
            b.recycle();
            b = s;
        }
        return b;
    }

    /** Cuts away empty transparent margins around a cut-out picture. */
    private static Bitmap trim(Bitmap b) {
        if (!b.hasAlpha()) return b;
        int w = b.getWidth(), h = b.getHeight();
        int[] row = new int[w];
        int top = -1, bottom = -1, left = w, right = -1;
        for (int y = 0; y < h; y++) {
            b.getPixels(row, 0, w, 0, y, w, 1);
            boolean any = false;
            for (int x = 0; x < w; x++) {
                if ((row[x] >>> 24) > 16) {
                    any = true;
                    if (x < left) left = x;
                    if (x > right) right = x;
                }
            }
            if (any) {
                if (top < 0) top = y;
                bottom = y;
            }
        }
        if (top < 0 || right < left) return b;
        int pad = 4;
        left = Math.max(0, left - pad);
        top = Math.max(0, top - pad);
        right = Math.min(w - 1, right + pad);
        bottom = Math.min(h - 1, bottom + pad);
        if (left == 0 && top == 0 && right == w - 1 && bottom == h - 1) return b;
        Bitmap t = Bitmap.createBitmap(b, left, top, right - left + 1, bottom - top + 1);
        if (t != b) b.recycle();
        return t;
    }

    /** True when the picture has its background removed (see-through corners). */
    static boolean isCutOut(Bitmap b) {
        if (b == null || !b.hasAlpha()) return false;
        int w = b.getWidth() - 1, h = b.getHeight() - 1;
        int clear = 0;
        int[][] pts = {{0, 0}, {w, 0}, {0, h}, {w, h}, {w / 2, 0}, {0, h / 2}, {w, h / 2}};
        for (int[] p : pts) {
            if ((b.getPixel(p[0], p[1]) >>> 24) < 40) clear++;
        }
        return clear >= 4;
    }

    /** Upside-down copy that fades out, used as the reflection on the floor. */
    static Bitmap reflection(Bitmap src) {
        int w = src.getWidth(), h = src.getHeight();
        int rh = Math.max(1, Math.round(h * 0.45f));
        Bitmap r = Bitmap.createBitmap(w, rh, Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(r);
        Matrix m = new Matrix();
        m.setScale(1, -1);
        m.postTranslate(0, h);
        Paint p = new Paint(Paint.FILTER_BITMAP_FLAG);
        c.drawBitmap(src, m, p);
        Paint fade = new Paint();
        fade.setShader(new LinearGradient(0, 0, 0, rh, 0xFF000000, 0x00000000, Shader.TileMode.CLAMP));
        fade.setXfermode(new PorterDuffXfermode(PorterDuff.Mode.DST_IN));
        c.drawRect(0, 0, w, rh, fade);
        return r;
    }
}
