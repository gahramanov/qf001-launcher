package com.gladius.carlauncher;

import android.content.Context;
import android.content.SharedPreferences;

import java.util.ArrayList;
import java.util.List;

/** All launcher settings, stored in SharedPreferences. */
final class Prefs {
    private Prefs() {}

    static final int SLOTS = 5;
    static final String STYLE_APP = "app";
    static final String STYLE_CUSTOM = "custom";

    static final int DEFAULT_ACCENT = 0xFFFF3B30;

    static final int[] ACCENTS = {
            0xFFFF3B30, 0xFFFF8A00, 0xFFFFD60A, 0xFF30D158, 0xFF40C8E0,
            0xFF0A84FF, 0xFFBF5AF2, 0xFFFF375F, 0xFFE5E5EA
    };

    static final int[] TILE_COLORS = {
            0xFFE8352B, 0xFFFF8A00, 0xFFF2C200, 0xFF2BB55A, 0xFF128C4B,
            0xFF18A8C4, 0xFF0A84FF, 0xFF1C3D8C, 0xFF5E5CE6, 0xFFBF5AF2,
            0xFFE0365A, 0xFF8E8E93, 0xFF3A3E47, 0xFF1F1F1F, 0xFF000000, 0xFFFFFFFF
    };

    static final int[] ICON_COLORS = {
            0xFFFFFFFF, 0xFF000000, 0xFFFF3B30, 0xFFFF8A00, 0xFFFFD60A, 0xFF30D158,
            0xFF1ED760, 0xFF40C8E0, 0xFF0A84FF, 0xFFBF5AF2, 0xFFFF375F, 0xFF8E8E93
    };

    static final String MAPS = "com.google.android.apps.maps";
    static final String SPOTIFY = "com.spotify.music";

    private static final String[] DEF_GLYPH = {"nav", "music", "radio", "phone", "link"};
    private static final int[] DEF_BG = {0xFFE8352B, 0xFF1F1F1F, 0xFF3A3E47, 0xFF2BB55A, 0xFF3A3E47};
    private static final int[] DEF_FG = {0xFFFFFFFF, 0xFF1ED760, 0xFFFF3B30, 0xFFFFFFFF, 0xFFFFFFFF};

    private static final String[][] GUESS_PKGS = {
            {MAPS, "com.waze"},
            {SPOTIFY},
            {},
            {},
            {}
    };
    private static final String[][] GUESS_WORDS = {
            {"maps", "navi", "nav"},
            {"spotify", "music", "muzyka", "musik"},
            {"radio", "fm"},
            {"bluetooth", "phone", "telefon", "dial", "bt"},
            {"zlink", "carplay", "carlink", "phone link", "link", "android auto"}
    };

    static SharedPreferences sp(Context c) {
        return c.getSharedPreferences("launcher", Context.MODE_PRIVATE);
    }

    /** Fills sensible defaults on the first start by looking at the installed apps. */
    static void ensureDefaults(Context c) {
        SharedPreferences p = sp(c);
        if (p.getBoolean("init", false)) return;
        List<Apps.AppEntry> apps = Apps.list(c);
        List<String> taken = new ArrayList<>();
        SharedPreferences.Editor e = p.edit();
        for (int i = 0; i < SLOTS; i++) {
            Apps.AppEntry a = Apps.guess(apps, GUESS_PKGS[i], GUESS_WORDS[i], taken);
            e.putString("slot" + i + "_glyph", DEF_GLYPH[i]);
            e.putInt("slot" + i + "_bg", DEF_BG[i]);
            e.putInt("slot" + i + "_fg", DEF_FG[i]);
            if (a != null) {
                taken.add(a.pkg);
                e.putString("slot" + i + "_pkg", a.pkg);
                e.putString("slot" + i + "_cls", a.cls);
                e.putString("slot" + i + "_style", STYLE_APP);
                if (i == 2) e.putString("radio_pkg", a.pkg);
            } else {
                e.putString("slot" + i + "_style", STYLE_CUSTOM);
            }
        }
        e.putString("nav_pkg", Apps.installed(c, MAPS) ? MAPS : first(p, apps, 0));
        e.putString("music_pkg", SPOTIFY);
        e.putBoolean("init", true);
        e.apply();
    }

    private static String first(SharedPreferences p, List<Apps.AppEntry> apps, int slot) {
        Apps.AppEntry a = Apps.guess(apps, GUESS_PKGS[slot], GUESS_WORDS[slot], new ArrayList<String>());
        return a == null ? "" : a.pkg;
    }

    static int rev(Context c) {
        return sp(c).getInt("rev", 0);
    }

    /** Call after any change, so the home screen rebuilds itself. */
    static void bump(Context c) {
        sp(c).edit().putInt("rev", rev(c) + 1).apply();
    }

    static int accent(Context c) {
        return sp(c).getInt("accent", DEFAULT_ACCENT);
    }

    static void setAccent(Context c, int color) {
        sp(c).edit().putInt("accent", color).apply();
        bump(c);
    }

    // ---- sidebar slots ----

    static String slotPkg(Context c, int i) {
        String s = sp(c).getString("slot" + i + "_pkg", null);
        return s == null || s.length() == 0 ? null : s;
    }

    static String slotCls(Context c, int i) {
        return sp(c).getString("slot" + i + "_cls", null);
    }

    static String slotStyle(Context c, int i) {
        return sp(c).getString("slot" + i + "_style", STYLE_APP);
    }

    static int slotBg(Context c, int i) {
        return sp(c).getInt("slot" + i + "_bg", DEF_BG[i % DEF_BG.length]);
    }

    static int slotFg(Context c, int i) {
        return sp(c).getInt("slot" + i + "_fg", DEF_FG[i % DEF_FG.length]);
    }

    static String slotGlyph(Context c, int i) {
        return sp(c).getString("slot" + i + "_glyph", DEF_GLYPH[i % DEF_GLYPH.length]);
    }

    static void setSlotApp(Context c, int i, String pkg, String cls) {
        sp(c).edit().putString("slot" + i + "_pkg", pkg == null ? "" : pkg)
                .putString("slot" + i + "_cls", cls).apply();
        bump(c);
    }

    static void setSlotStyle(Context c, int i, String style) {
        sp(c).edit().putString("slot" + i + "_style", style).apply();
        bump(c);
    }

    static void setSlotBg(Context c, int i, int color) {
        sp(c).edit().putInt("slot" + i + "_bg", color).putString("slot" + i + "_style", STYLE_CUSTOM).apply();
        bump(c);
    }

    static void setSlotFg(Context c, int i, int color) {
        sp(c).edit().putInt("slot" + i + "_fg", color).putString("slot" + i + "_style", STYLE_CUSTOM).apply();
        bump(c);
    }

    static void setSlotGlyph(Context c, int i, String glyph) {
        sp(c).edit().putString("slot" + i + "_glyph", glyph).putString("slot" + i + "_style", STYLE_CUSTOM).apply();
        bump(c);
    }

    static void resetSlotLook(Context c, int i) {
        sp(c).edit().putString("slot" + i + "_glyph", DEF_GLYPH[i])
                .putInt("slot" + i + "_bg", DEF_BG[i])
                .putInt("slot" + i + "_fg", DEF_FG[i])
                .putString("slot" + i + "_style", STYLE_APP).apply();
        bump(c);
    }

    static int lastSlot(Context c) {
        return sp(c).getInt("last_slot", -1);
    }

    static void setLastSlot(Context c, int i) {
        sp(c).edit().putInt("last_slot", i).apply();
    }

    // ---- card apps ----

    static String navPkg(Context c) {
        return sp(c).getString("nav_pkg", MAPS);
    }

    static String musicPkg(Context c) {
        return sp(c).getString("music_pkg", SPOTIFY);
    }

    static String radioPkg(Context c) {
        return sp(c).getString("radio_pkg", "");
    }

    static void setCardApp(Context c, String key, String pkg) {
        sp(c).edit().putString(key, pkg == null ? "" : pkg).apply();
        bump(c);
    }

    // ---- home layout ----

    static final String LAYOUT_GLASS = "glass";
    static final String LAYOUT_CARDS = "cards";

    static String layout(Context c) {
        return sp(c).getString("layout", LAYOUT_GLASS);
    }

    static void setLayout(Context c, String l) {
        sp(c).edit().putString("layout", l).apply();
        bump(c);
    }

    // ---- updates ----

    static boolean autoUpdate(Context c) {
        return sp(c).getBoolean("auto_update", true);
    }

    static void setAutoUpdate(Context c, boolean on) {
        sp(c).edit().putBoolean("auto_update", on).apply();
    }

    // ---- map ----

    static String mapStyle(Context c) {
        return sp(c).getString("map_style", TileMapView.STYLE_VECTOR);
    }

    static void setMapStyle(Context c, String style) {
        sp(c).edit().putString("map_style", style).apply();
        bump(c);
    }

    static String cartoKey(Context c) {
        String k = sp(c).getString("carto_key", "");
        return k == null ? "" : k.trim();
    }

    static void setCartoKey(Context c, String key) {
        sp(c).edit().putString("carto_key", key == null ? "" : key.trim()).apply();
        bump(c);
    }
    // ---- my car page ----

    static final String DEFAULT_CAR_NAME = "Alfa 159";

    static String carName(Context c) {
        String n = sp(c).getString("car_name", DEFAULT_CAR_NAME);
        return n == null || n.trim().length() == 0 ? DEFAULT_CAR_NAME : n.trim();
    }

    static void setCarName(Context c, String name) {
        sp(c).edit().putString("car_name", name == null ? "" : name.trim()).apply();
    }

    static boolean showCarButton(Context c) {
        return sp(c).getBoolean("car_button", true);
    }

    static void setShowCarButton(Context c, boolean on) {
        sp(c).edit().putBoolean("car_button", on).apply();
        bump(c);
    }

    static boolean carAuto(Context c) {
        return sp(c).getBoolean("car_auto", true);
    }

    static void setCarAuto(Context c, boolean on) {
        sp(c).edit().putBoolean("car_auto", on).apply();
    }

    static String camPkg(Context c) {
        String s = sp(c).getString("cam_pkg", "");
        return s == null ? "" : s;
    }

    static void setCamPkg(Context c, String pkg) {
        sp(c).edit().putString("cam_pkg", pkg == null ? "" : pkg).apply();
    }
}
