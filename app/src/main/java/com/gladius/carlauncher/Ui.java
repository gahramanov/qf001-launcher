package com.gladius.carlauncher;

import android.annotation.SuppressLint;
import android.app.Activity;
import android.content.Context;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Build;
import android.text.TextUtils;
import android.util.DisplayMetrics;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

/**
 * Layout helpers. Everything is drawn on a 1024 x 564 "design" canvas
 * (the head unit screen minus its status bar) and scaled by {@link #s}.
 */
final class Ui {
    static float s = 1f;
    static Typeface light, regular, medium, semibold, bold;

    static final int WRAP = ViewGroup.LayoutParams.WRAP_CONTENT;
    static final int MATCH = ViewGroup.LayoutParams.MATCH_PARENT;

    static final int BG_TOP = 0xFF111318;
    static final int BG_BOTTOM = 0xFF07080A;
    static final int TEXT = 0xFFF2F2F4;
    static final int TEXT_DIM = 0xFFA8A8AE;
    static final int TEXT_FAINT = 0xFF8D8D93;
    static final int TILE = 0xFF22252C;

    private Ui() {}

    static void initFonts() {
        if (regular != null) return;
        light = Typeface.create("sans-serif-light", Typeface.NORMAL);
        regular = Typeface.create("sans-serif", Typeface.NORMAL);
        medium = Typeface.create("sans-serif-medium", Typeface.NORMAL);
        bold = Typeface.create("sans-serif", Typeface.BOLD);
        if (Build.VERSION.SDK_INT >= 28) {
            semibold = Typeface.create(Typeface.DEFAULT, 600, false);
        } else {
            semibold = medium;
        }
    }

    /** Scale for screens that are not the home screen (they use the whole display). */
    static void scaleFromDisplay(Activity a) {
        DisplayMetrics dm = a.getResources().getDisplayMetrics();
        float w = Math.max(dm.widthPixels, dm.heightPixels);
        float h = Math.min(dm.widthPixels, dm.heightPixels);
        s = Math.min(w / 1024f, h / 600f);
        if (s <= 0f) s = 1f;
    }

    static void darkWindow(Activity a) {
        Window w = a.getWindow();
        w.setStatusBarColor(0xFF000000);
        w.setNavigationBarColor(0xFF000000);
        w.getDecorView().setBackgroundColor(BG_BOTTOM);
    }

    static int px(float d) {
        return Math.round(d * s);
    }

    static int size(float d) {
        return d < 0 ? (int) d : px(d);
    }

    /** Absolute position inside a FrameLayout, in design units. */
    static FrameLayout.LayoutParams at(float x, float y, float w, float h) {
        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(size(w), size(h));
        lp.gravity = Gravity.TOP | Gravity.LEFT;
        lp.leftMargin = px(x);
        lp.topMargin = px(y);
        return lp;
    }

    static FrameLayout.LayoutParams fill() {
        return new FrameLayout.LayoutParams(MATCH, MATCH);
    }

    static LinearLayout.LayoutParams ll(float w, float h) {
        return new LinearLayout.LayoutParams(size(w), size(h));
    }

    static LinearLayout.LayoutParams ll(float w, float h, float weight) {
        return new LinearLayout.LayoutParams(size(w), size(h), weight);
    }

    static LinearLayout.LayoutParams margins(LinearLayout.LayoutParams lp, float l, float t, float r, float b) {
        lp.setMargins(px(l), px(t), px(r), px(b));
        return lp;
    }

    static TextView text(Context c, float size, int color, Typeface tf) {
        TextView t = new TextView(c);
        t.setTextSize(TypedValue.COMPLEX_UNIT_PX, size * s);
        t.setTextColor(color);
        t.setTypeface(tf);
        t.setIncludeFontPadding(false);
        t.setSingleLine(true);
        t.setEllipsize(TextUtils.TruncateAt.END);
        return t;
    }

    static TextView label(Context c, String txt, int color) {
        TextView t = text(c, 11, color, bold);
        t.setLetterSpacing(0.14f);
        t.setText(txt);
        return t;
    }

    static LinearLayout row(Context c) {
        LinearLayout l = new LinearLayout(c);
        l.setOrientation(LinearLayout.HORIZONTAL);
        l.setGravity(Gravity.CENTER_VERTICAL);
        return l;
    }

    static LinearLayout col(Context c) {
        LinearLayout l = new LinearLayout(c);
        l.setOrientation(LinearLayout.VERTICAL);
        return l;
    }

    static View spacer(Context c) {
        return new View(c);
    }

    static void pad(View v, float l, float t, float r, float b) {
        v.setPadding(px(l), px(t), px(r), px(b));
    }

    static GradientDrawable round(int color, float radius) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(color);
        g.setCornerRadius(px(radius));
        return g;
    }

    static GradientDrawable roundStroke(int color, float radius, int stroke, float strokeW) {
        GradientDrawable g = round(color, radius);
        g.setStroke(Math.max(1, px(strokeW)), stroke);
        return g;
    }

    static GradientDrawable vgrad(int top, int bottom, float radius) {
        GradientDrawable g = new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, new int[]{top, bottom});
        g.setCornerRadius(px(radius));
        return g;
    }

    static GradientDrawable card() {
        GradientDrawable g = vgrad(0xFF1A1D23, 0xFF15171C, 20);
        g.setStroke(Math.max(1, px(1)), 0x10FFFFFF);
        return g;
    }

    static GradientDrawable oval(int color) {
        GradientDrawable g = new GradientDrawable();
        g.setShape(GradientDrawable.OVAL);
        g.setColor(color);
        return g;
    }

    static GradientDrawable screenBg() {
        return new GradientDrawable(GradientDrawable.Orientation.TL_BR, new int[]{BG_TOP, BG_BOTTOM});
    }

    static ImageView glyph(Context c, String name, int color, float box, float glyphSize) {
        ImageView iv = new ImageView(c);
        iv.setImageDrawable(new GlyphDrawable(name, color));
        iv.setScaleType(ImageView.ScaleType.FIT_CENTER);
        int p = px((box - glyphSize) / 2f);
        iv.setPadding(p, p, p, p);
        return iv;
    }

    static int alpha(int color, int a) {
        return (color & 0x00FFFFFF) | ((a & 0xFF) << 24);
    }

    static int shade(int c, float f) {
        return Color.argb(Color.alpha(c),
                Math.min(255, (int) (Color.red(c) * f)),
                Math.min(255, (int) (Color.green(c) * f)),
                Math.min(255, (int) (Color.blue(c) * f)));
    }

    static int lighten(int c, float amt) {
        int r = Color.red(c), g = Color.green(c), b = Color.blue(c);
        return Color.argb(Color.alpha(c),
                (int) (r + (255 - r) * amt), (int) (g + (255 - g) * amt), (int) (b + (255 - b) * amt));
    }

    static boolean isLight(int c) {
        return (Color.red(c) * 299 + Color.green(c) * 587 + Color.blue(c) * 114) / 1000 > 160;
    }

    /** Dims a view while it is pressed. Clicks still go through. */
    @SuppressLint("ClickableViewAccessibility")
    static void pressable(View v) {
        v.setOnTouchListener(new View.OnTouchListener() {
            @Override
            public boolean onTouch(View view, MotionEvent e) {
                int a = e.getActionMasked();
                if (a == MotionEvent.ACTION_DOWN) view.setAlpha(0.6f);
                else if (a == MotionEvent.ACTION_UP || a == MotionEvent.ACTION_CANCEL) view.setAlpha(1f);
                return false;
            }
        });
    }

    static String upper(String s) {
        return s == null ? "" : s.toUpperCase(java.util.Locale.ROOT);
    }
}
