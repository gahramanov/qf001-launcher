package com.gladius.carlauncher;

import android.app.Activity;
import android.content.Intent;
import android.net.Uri;
import android.provider.Settings;
import android.view.Gravity;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

/**
 * The glass bar on the home screen that appears when a new build is found:
 * an Update button, then a progress bar while it downloads and installs.
 */
final class UpdateBanner implements Updater.Listener {
    final GlassPanel root;
    private final Activity a;
    private final TextView title, sub, button;
    private final ProgressBarView bar;
    private final View close;
    private final GlyphDrawable icon;
    private boolean attached;

    UpdateBanner(Activity activity, CarMap map, int accent) {
        a = activity;
        root = new GlassPanel(a, map, 22);
        root.setVisibility(View.GONE);

        LinearLayout row = Ui.row(a);
        Ui.pad(row, 12, 10, 10, 10);
        root.addView(row, Ui.fill());

        FrameLayout ic = new FrameLayout(a);
        ic.setBackground(Ui.oval(Ui.alpha(accent, 0x40)));
        icon = new GlyphDrawable("download", 0xFFFFFFFF);
        android.widget.ImageView iv = new android.widget.ImageView(a);
        iv.setImageDrawable(icon);
        int p = Ui.px(10);
        iv.setPadding(p, p, p, p);
        ic.addView(iv, Ui.fill());
        row.addView(ic, Ui.ll(40, 40));

        LinearLayout col = Ui.col(a);
        title = Ui.text(a, 14, 0xFFFFFFFF, Ui.semibold);
        col.addView(title, Ui.ll(Ui.MATCH, Ui.WRAP));
        bar = new ProgressBarView(a, accent, false);
        col.addView(bar, Ui.margins(Ui.ll(Ui.MATCH, 8), 0, 6, 0, 0));
        sub = Ui.text(a, 12, 0xB3FFFFFF, Ui.medium);
        col.addView(sub, Ui.margins(Ui.ll(Ui.MATCH, Ui.WRAP), 0, 4, 0, 0));
        row.addView(col, Ui.margins(Ui.ll(0, Ui.WRAP, 1), 12, 0, 10, 0));

        button = Ui.text(a, 13, 0xFFFFFFFF, Ui.bold);
        button.setGravity(Gravity.CENTER);
        button.setBackground(Ui.vgrad(Ui.lighten(accent, 0.12f), Ui.shade(accent, 0.82f), 17));
        Ui.pad(button, 16, 0, 16, 0);
        button.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                onButton();
            }
        });
        Ui.pressable(button);
        row.addView(button, Ui.ll(Ui.WRAP, 34));

        FrameLayout x = new FrameLayout(a);
        x.addView(Ui.glyph(a, "x", 0xB3FFFFFF, 30, 15), Ui.fill());
        x.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                Updater.dismiss(a);
            }
        });
        Ui.pressable(x);
        row.addView(x, Ui.margins(Ui.ll(30, 30), 6, 0, 0, 0));
        close = x;
    }

    void attach() {
        if (attached) return;
        attached = true;
        Updater.addListener(this);
    }

    void detach() {
        attached = false;
        Updater.removeListener(this);
    }

    private void onButton() {
        Updater.State s = Updater.state();
        if (s.phase == Updater.NEEDS_PERMISSION) {
            try {
                a.startActivity(new Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                        Uri.parse("package:" + a.getPackageName())));
            } catch (Exception e) {
                Apps.openAppInfo(a, a.getPackageName());
            }
            return;
        }
        Updater.updateNow(a);
    }

    @Override
    public void onUpdate(Updater.State s) {
        boolean show = s.phase == Updater.AVAILABLE || s.phase == Updater.DOWNLOADING
                || s.phase == Updater.INSTALLING || s.phase == Updater.FAILED
                || s.phase == Updater.NEEDS_PERMISSION;
        root.setVisibility(show ? View.VISIBLE : View.GONE);
        if (!show) return;
        String mb = s.total > 0 ? Math.max(1, Math.round(s.total / 1048576.0)) + " MB" : "";
        switch (s.phase) {
            case Updater.AVAILABLE:
                icon.setName("download");
                title.setText("Build " + s.build + " is ready");
                sub.setText(mb.length() > 0 ? mb + " download" : "New version of Car Launcher");
                showButton("Update");
                bar.setVisibility(View.GONE);
                close.setVisibility(View.VISIBLE);
                break;
            case Updater.NEEDS_PERMISSION:
                icon.setName("download");
                title.setText("Build " + s.build + " is ready");
                sub.setText("Allow Car Launcher to install updates");
                showButton("Allow");
                bar.setVisibility(View.GONE);
                close.setVisibility(View.VISIBLE);
                break;
            case Updater.DOWNLOADING:
                icon.setName("download");
                title.setText("Downloading build " + s.build);
                sub.setText(Updater.sizeText(s) + "  ·  " + Math.round(s.fraction() * 100) + "%");
                bar.setVisibility(View.VISIBLE);
                bar.setFraction(s.fraction(), false);
                button.setVisibility(View.GONE);
                close.setVisibility(View.GONE);
                break;
            case Updater.INSTALLING:
                icon.setName("check");
                title.setText("Installing build " + s.build);
                sub.setText("The launcher restarts by itself");
                bar.setVisibility(View.VISIBLE);
                bar.setFraction(1f, false);
                button.setVisibility(View.GONE);
                close.setVisibility(View.GONE);
                break;
            default: // FAILED
                icon.setName("x");
                title.setText("Update didn't finish");
                sub.setText(s.message);
                showButton("Retry");
                bar.setVisibility(View.GONE);
                close.setVisibility(View.VISIBLE);
                break;
        }
    }

    private void showButton(String label) {
        button.setText(label);
        button.setVisibility(View.VISIBLE);
    }
}
