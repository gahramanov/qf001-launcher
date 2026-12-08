package com.gladius.carlauncher;

import android.app.Activity;
import android.graphics.drawable.Drawable;
import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.List;

/** Edits one sidebar button: app, style, icon, background colour and icon colour. */
public class ButtonEditorActivity extends Activity {

    private int slot;
    private int accent;
    private SidebarButtonView preview;
    private TextView previewName, appName;
    private ImageView appIcon;
    private TextView segApp, segCustom;
    private final List<FrameLayout> glyphTiles = new ArrayList<>();
    private final List<SwatchView> bgSwatches = new ArrayList<>();
    private final List<SwatchView> fgSwatches = new ArrayList<>();

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        Ui.initFonts();
        Ui.scaleFromDisplay(this);
        Ui.darkWindow(this);
        slot = Math.max(0, Math.min(Prefs.SLOTS - 1, getIntent().getIntExtra("slot", 0)));
        accent = Prefs.accent(this);

        LinearLayout root = Ui.col(this);
        root.setBackground(Ui.screenBg());
        Ui.pad(root, 16, 12, 16, 0);
        setContentView(root);
        root.addView(Header.make(this, "Sidebar button " + (slot + 1), "Done", new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                finish();
            }
        }), Ui.ll(Ui.MATCH, 60));

        LinearLayout body = Ui.row(this);
        body.setGravity(Gravity.TOP);
        root.addView(body, Ui.margins(Ui.ll(Ui.MATCH, 0, 1), 0, 8, 0, 0));

        // ---- preview
        LinearLayout left = Header.card(this, "PREVIEW");
        left.setGravity(Gravity.CENTER_HORIZONTAL);
        FrameLayout strip = new FrameLayout(this);
        strip.setBackground(Ui.vgrad(0xFF121419, 0xFF0D0E12, 18));
        preview = new SidebarButtonView(this);
        strip.addView(preview, new FrameLayout.LayoutParams(Ui.px(128), Ui.px(128), Gravity.CENTER));
        left.addView(strip, Ui.margins(Ui.ll(220, 200), 0, 8, 0, 0));
        previewName = Ui.text(this, 16, Ui.TEXT, Ui.semibold);
        previewName.setGravity(Gravity.CENTER);
        left.addView(previewName, Ui.margins(Ui.ll(Ui.MATCH, Ui.WRAP), 0, 14, 0, 0));
        TextView tip = Ui.text(this, 12, 0xFF7F7F86, Ui.regular);
        tip.setSingleLine(false);
        tip.setGravity(Gravity.CENTER);
        tip.setText("Picking an icon or a colour switches this button to Custom tile.");
        left.addView(tip, Ui.margins(Ui.ll(Ui.MATCH, Ui.WRAP), 4, 10, 4, 8));
        body.addView(left, Ui.margins(Ui.ll(268, Ui.WRAP), 0, 0, 12, 0));

        // ---- options
        ScrollView sv = new ScrollView(this);
        LinearLayout col = Ui.col(this);
        sv.addView(col);
        body.addView(sv, Ui.ll(0, Ui.MATCH, 1));

        LinearLayout app = Header.card(this, "APP");
        LinearLayout ar = Ui.row(this);
        Ui.pad(ar, 2, 4, 2, 4);
        appIcon = new ImageView(this);
        ar.addView(appIcon, Ui.ll(40, 40));
        appName = Ui.text(this, 16, Ui.TEXT, Ui.semibold);
        ar.addView(appName, Ui.margins(Ui.ll(0, Ui.WRAP, 1), 12, 0, 8, 0));
        ar.addView(Header.smallButton(this, "Change", new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                AppPicker.show(ButtonEditorActivity.this, "Button " + (slot + 1) + " opens", true,
                        new AppPicker.Callback() {
                            @Override
                            public void onPicked(Apps.AppEntry e) {
                                if (e == null) Prefs.setSlotApp(ButtonEditorActivity.this, slot, null, null);
                                else Prefs.setSlotApp(ButtonEditorActivity.this, slot, e.pkg, e.cls);
                                refresh();
                            }
                        });
            }
        }));
        app.addView(ar);
        col.addView(app, Header.cardLp());

        LinearLayout style = Header.card(this, "STYLE");
        LinearLayout seg = Ui.row(this);
        segApp = segment("App icon", Prefs.STYLE_APP);
        segCustom = segment("Custom tile", Prefs.STYLE_CUSTOM);
        seg.addView(segApp, Ui.margins(Ui.ll(0, 46, 1), 0, 0, 5, 0));
        seg.addView(segCustom, Ui.margins(Ui.ll(0, 46, 1), 5, 0, 0, 0));
        style.addView(seg);
        col.addView(style, Header.cardLp());

        LinearLayout icons = Header.card(this, "ICON");
        List<View> tiles = new ArrayList<>();
        for (final String g : GlyphDrawable.PICKABLE) {
            FrameLayout t = new FrameLayout(this);
            t.setTag(g);
            t.addView(Ui.glyph(this, g, 0xFFFFFFFF, 52, 24), Ui.fill());
            t.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    Prefs.setSlotGlyph(ButtonEditorActivity.this, slot, g);
                    refresh();
                }
            });
            Ui.pressable(t);
            glyphTiles.add(t);
            tiles.add(t);
        }
        icons.addView(grid(tiles, 7, 52, 10));
        col.addView(icons, Header.cardLp());

        LinearLayout bgCard = Header.card(this, "BACKGROUND COLOUR");
        List<View> bgs = new ArrayList<>();
        for (final int c : Prefs.TILE_COLORS) {
            SwatchView s = new SwatchView(this, c);
            s.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    Prefs.setSlotBg(ButtonEditorActivity.this, slot, c);
                    refresh();
                }
            });
            bgSwatches.add(s);
            bgs.add(s);
        }
        bgCard.addView(grid(bgs, 8, 40, 12));
        col.addView(bgCard, Header.cardLp());

        LinearLayout fgCard = Header.card(this, "ICON COLOUR");
        List<View> fgs = new ArrayList<>();
        for (final int c : Prefs.ICON_COLORS) {
            SwatchView s = new SwatchView(this, c);
            s.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    Prefs.setSlotFg(ButtonEditorActivity.this, slot, c);
                    refresh();
                }
            });
            fgSwatches.add(s);
            fgs.add(s);
        }
        fgCard.addView(grid(fgs, 8, 40, 12));
        col.addView(fgCard, Header.cardLp());

        LinearLayout reset = Ui.row(this);
        reset.addView(Header.smallButton(this, "Reset to default look", new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                Prefs.resetSlotLook(ButtonEditorActivity.this, slot);
                refresh();
            }
        }));
        col.addView(reset, Ui.margins(Ui.ll(Ui.MATCH, Ui.WRAP), 0, 0, 0, 20));

        refresh();
    }

    private TextView segment(String label, final String value) {
        TextView t = Ui.text(this, 15, Ui.TEXT, Ui.semibold);
        t.setText(label);
        t.setGravity(Gravity.CENTER);
        t.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                Prefs.setSlotStyle(ButtonEditorActivity.this, slot, value);
                refresh();
            }
        });
        return t;
    }

    private LinearLayout grid(List<View> views, int perRow, float cell, float gap) {
        LinearLayout g = Ui.col(this);
        LinearLayout row = null;
        for (int i = 0; i < views.size(); i++) {
            if (i % perRow == 0) {
                row = Ui.row(this);
                g.addView(row, Ui.margins(Ui.ll(Ui.WRAP, Ui.WRAP), 0, i == 0 ? 0 : gap, 0, 0));
            }
            row.addView(views.get(i), Ui.margins(Ui.ll(cell, cell), 0, 0, gap, 0));
        }
        return g;
    }

    private void refresh() {
        String pkg = Prefs.slotPkg(this, slot);
        String style = Prefs.slotStyle(this, slot);
        String glyph = Prefs.slotGlyph(this, slot);
        int bg = Prefs.slotBg(this, slot), fg = Prefs.slotFg(this, slot);
        preview.bindSlot(slot);

        String lab = Apps.label(this, pkg);
        previewName.setText(pkg == null ? "Empty button" : (lab != null ? lab : pkg));
        appName.setText(pkg == null ? "No app" : (lab != null ? lab : pkg));
        Drawable d = Apps.icon(this, pkg, Prefs.slotCls(this, slot));
        if (d != null) {
            appIcon.setImageDrawable(d);
            appIcon.setPadding(0, 0, 0, 0);
            appIcon.setBackground(null);
        } else {
            appIcon.setImageDrawable(new GlyphDrawable("plus", 0xFF8E8E93));
            int p = Ui.px(8);
            appIcon.setPadding(p, p, p, p);
            appIcon.setBackground(Ui.round(0xFF24272E, 10));
        }

        boolean custom = Prefs.STYLE_CUSTOM.equals(style);
        styleSeg(segApp, !custom);
        styleSeg(segCustom, custom);

        for (FrameLayout t : glyphTiles) {
            boolean sel = t.getTag().equals(glyph);
            t.setBackground(sel ? Ui.roundStroke(Ui.alpha(accent, 0x33), 12, accent, 2) : Ui.round(0xFF24272E, 12));
        }
        for (SwatchView s : bgSwatches) s.setChosen(s.color() == bg);
        for (SwatchView s : fgSwatches) s.setChosen(s.color() == fg);
    }

    private void styleSeg(TextView t, boolean on) {
        if (on) {
            t.setBackground(Ui.roundStroke(Ui.alpha(accent, 0x33), 12, accent, 2));
            t.setTextColor(0xFFFFFFFF);
        } else {
            t.setBackground(Ui.round(0xFF24272E, 12));
            t.setTextColor(0xFFB5B5BB);
        }
    }
}
