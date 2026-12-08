package com.gladius.carlauncher;

import android.app.Activity;
import android.view.Gravity;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

/** Shared pieces for the settings-style screens. */
final class Header {
    private Header() {}

    /** Back button, title and an optional accent action button on the right. */
    static LinearLayout make(final Activity a, String title, String action, View.OnClickListener onAction) {
        LinearLayout row = Ui.row(a);
        FrameLayout back = new FrameLayout(a);
        back.setBackground(Ui.round(0xFF1C1F25, 12));
        back.addView(Ui.glyph(a, "back", 0xFFEEEEEE, 44, 22), Ui.fill());
        back.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                a.finish();
            }
        });
        Ui.pressable(back);
        row.addView(back, Ui.ll(44, 44));
        TextView t = Ui.text(a, 22, Ui.TEXT, Ui.semibold);
        t.setText(title);
        row.addView(t, Ui.margins(Ui.ll(0, Ui.WRAP, 1), 14, 0, 0, 0));
        if (action != null) {
            row.addView(pill(a, action, Prefs.accent(a), onAction));
        }
        return row;
    }

    static TextView pill(Activity a, String label, int color, View.OnClickListener l) {
        TextView b = Ui.text(a, 14, Ui.isLight(color) ? 0xFF111111 : 0xFFFFFFFF, Ui.semibold);
        b.setText(label);
        b.setGravity(Gravity.CENTER);
        b.setBackground(Ui.round(color, 999));
        Ui.pad(b, 16, 11, 16, 11);
        b.setOnClickListener(l);
        Ui.pressable(b);
        return b;
    }

    static TextView smallButton(Activity a, String label, View.OnClickListener l) {
        TextView b = Ui.text(a, 13, 0xFFE4E4E8, Ui.semibold);
        b.setText(label);
        b.setGravity(Gravity.CENTER);
        b.setBackground(Ui.round(0xFF24272E, 10));
        Ui.pad(b, 14, 9, 14, 9);
        b.setOnClickListener(l);
        Ui.pressable(b);
        return b;
    }

    /** Rounded card with a small caps label; add rows to the returned layout. */
    static LinearLayout card(Activity a, String label) {
        LinearLayout c = Ui.col(a);
        c.setBackground(Ui.vgrad(0xFF1A1D23, 0xFF15171C, 18));
        Ui.pad(c, 16, 14, 16, 12);
        if (label != null) {
            c.addView(Ui.label(a, label, 0xFF8F8F95), Ui.margins(Ui.ll(Ui.WRAP, Ui.WRAP), 2, 2, 0, 8));
        }
        return c;
    }

    static LinearLayout.LayoutParams cardLp() {
        return Ui.margins(Ui.ll(Ui.MATCH, Ui.WRAP), 0, 0, 0, 12);
    }

    static View divider(Activity a) {
        View v = new View(a);
        v.setBackgroundColor(0x0DFFFFFF);
        v.setLayoutParams(Ui.ll(Ui.MATCH, 1));
        return v;
    }
}
