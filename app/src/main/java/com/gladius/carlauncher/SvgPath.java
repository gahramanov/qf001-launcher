package com.gladius.carlauncher;

import android.graphics.Path;
import android.graphics.RectF;

/** Minimal SVG path-data parser (M L H V C S Q T A Z, absolute and relative). */
final class SvgPath {
    private SvgPath() {}

    static Path parse(String d) {
        Path p = new Path();
        Reader r = new Reader(d);
        float cx = 0, cy = 0, sx = 0, sy = 0;
        float ctrlX = 0, ctrlY = 0;
        char cmd = ' ';
        char last = ' ';
        while (true) {
            r.skip();
            if (r.end()) break;
            char ch = r.peek();
            if (Character.isLetter(ch)) {
                cmd = ch;
                r.i++;
            } else if (cmd == ' ') {
                break;
            }
            boolean rel = Character.isLowerCase(cmd);
            char up = Character.toUpperCase(cmd);
            switch (up) {
                case 'M': {
                    float x = r.num(), y = r.num();
                    if (rel) { x += cx; y += cy; }
                    p.moveTo(x, y);
                    cx = sx = x;
                    cy = sy = y;
                    cmd = rel ? 'l' : 'L';
                    break;
                }
                case 'L': {
                    float x = r.num(), y = r.num();
                    if (rel) { x += cx; y += cy; }
                    p.lineTo(x, y);
                    cx = x;
                    cy = y;
                    break;
                }
                case 'H': {
                    float x = r.num();
                    if (rel) x += cx;
                    p.lineTo(x, cy);
                    cx = x;
                    break;
                }
                case 'V': {
                    float y = r.num();
                    if (rel) y += cy;
                    p.lineTo(cx, y);
                    cy = y;
                    break;
                }
                case 'C': {
                    float x1 = r.num(), y1 = r.num(), x2 = r.num(), y2 = r.num(), x = r.num(), y = r.num();
                    if (rel) { x1 += cx; y1 += cy; x2 += cx; y2 += cy; x += cx; y += cy; }
                    p.cubicTo(x1, y1, x2, y2, x, y);
                    ctrlX = x2; ctrlY = y2;
                    cx = x; cy = y;
                    break;
                }
                case 'S': {
                    float x2 = r.num(), y2 = r.num(), x = r.num(), y = r.num();
                    if (rel) { x2 += cx; y2 += cy; x += cx; y += cy; }
                    float x1 = cx, y1 = cy;
                    if (last == 'C' || last == 'S') { x1 = 2 * cx - ctrlX; y1 = 2 * cy - ctrlY; }
                    p.cubicTo(x1, y1, x2, y2, x, y);
                    ctrlX = x2; ctrlY = y2;
                    cx = x; cy = y;
                    break;
                }
                case 'Q': {
                    float x1 = r.num(), y1 = r.num(), x = r.num(), y = r.num();
                    if (rel) { x1 += cx; y1 += cy; x += cx; y += cy; }
                    p.quadTo(x1, y1, x, y);
                    ctrlX = x1; ctrlY = y1;
                    cx = x; cy = y;
                    break;
                }
                case 'T': {
                    float x = r.num(), y = r.num();
                    if (rel) { x += cx; y += cy; }
                    float x1 = cx, y1 = cy;
                    if (last == 'Q' || last == 'T') { x1 = 2 * cx - ctrlX; y1 = 2 * cy - ctrlY; }
                    p.quadTo(x1, y1, x, y);
                    ctrlX = x1; ctrlY = y1;
                    cx = x; cy = y;
                    break;
                }
                case 'A': {
                    float rx = r.num(), ry = r.num();
                    r.num(); // x-axis rotation (icons here use 0)
                    boolean large = r.flag(), sweep = r.flag();
                    float x = r.num(), y = r.num();
                    if (rel) { x += cx; y += cy; }
                    arc(p, cx, cy, x, y, rx, ry, large, sweep);
                    cx = x; cy = y;
                    break;
                }
                case 'Z': {
                    p.close();
                    cx = sx;
                    cy = sy;
                    cmd = ' ';
                    break;
                }
                default:
                    return p;
            }
            last = up;
        }
        return p;
    }

    private static void arc(Path p, float x1, float y1, float x2, float y2, float rx, float ry,
                            boolean large, boolean sweep) {
        rx = Math.abs(rx);
        ry = Math.abs(ry);
        if (rx == 0 || ry == 0 || (x1 == x2 && y1 == y2)) {
            p.lineTo(x2, y2);
            return;
        }
        double dx2 = (x1 - x2) / 2.0, dy2 = (y1 - y2) / 2.0;
        double x1p = dx2, y1p = dy2;
        double lambda = (x1p * x1p) / (rx * rx) + (y1p * y1p) / (ry * ry);
        if (lambda > 1) {
            double sq = Math.sqrt(lambda);
            rx *= sq;
            ry *= sq;
        }
        double rx2 = rx * rx, ry2 = ry * ry;
        double num = rx2 * ry2 - rx2 * y1p * y1p - ry2 * x1p * x1p;
        double den = rx2 * y1p * y1p + ry2 * x1p * x1p;
        double coef = (large == sweep ? -1 : 1) * Math.sqrt(Math.max(0, num / den));
        double cxp = coef * (rx * y1p / ry);
        double cyp = coef * -(ry * x1p / rx);
        double cx = cxp + (x1 + x2) / 2.0;
        double cy = cyp + (y1 + y2) / 2.0;
        double ux = (x1p - cxp) / rx, uy = (y1p - cyp) / ry;
        double vx = (-x1p - cxp) / rx, vy = (-y1p - cyp) / ry;
        double start = angle(1, 0, ux, uy);
        double delta = angle(ux, uy, vx, vy);
        if (!sweep && delta > 0) delta -= 360;
        else if (sweep && delta < 0) delta += 360;
        RectF oval = new RectF((float) (cx - rx), (float) (cy - ry), (float) (cx + rx), (float) (cy + ry));
        p.arcTo(oval, (float) start, (float) delta, false);
    }

    private static double angle(double ux, double uy, double vx, double vy) {
        return Math.toDegrees(Math.atan2(ux * vy - uy * vx, ux * vx + uy * vy));
    }

    private static final class Reader {
        final String s;
        final int n;
        int i;

        Reader(String s) {
            this.s = s;
            this.n = s.length();
        }

        boolean end() { return i >= n; }

        char peek() { return s.charAt(i); }

        void skip() {
            while (i < n) {
                char c = s.charAt(i);
                if (c == ' ' || c == ',' || c == '\n' || c == '\t' || c == '\r') i++;
                else break;
            }
        }

        float num() {
            skip();
            int st = i;
            if (i < n && (s.charAt(i) == '-' || s.charAt(i) == '+')) i++;
            boolean dot = false;
            while (i < n) {
                char c = s.charAt(i);
                if (c >= '0' && c <= '9') i++;
                else if (c == '.' && !dot) { dot = true; i++; }
                else break;
            }
            if (i < n && (s.charAt(i) == 'e' || s.charAt(i) == 'E')) {
                int save = i;
                i++;
                if (i < n && (s.charAt(i) == '-' || s.charAt(i) == '+')) i++;
                int ds = i;
                while (i < n && Character.isDigit(s.charAt(i))) i++;
                if (ds == i) i = save;
            }
            if (st == i) throw new IllegalArgumentException("Bad path data at " + i + ": " + s);
            return Float.parseFloat(s.substring(st, i));
        }

        boolean flag() {
            skip();
            char c = s.charAt(i++);
            return c == '1';
        }
    }
}
