package com.gladius.carlauncher;

import android.Manifest;
import android.app.Activity;
import android.app.AlertDialog;
import android.content.ComponentName;
import android.content.DialogInterface;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.location.GnssStatus;
import android.location.Location;
import android.location.LocationListener;
import android.location.LocationManager;
import android.graphics.drawable.Drawable;
import android.os.Build;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.provider.Settings;
import android.view.Gravity;
import android.view.View;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/** Launcher settings: sidebar buttons, accent colour, card apps, permissions. */
public class SettingsActivity extends Activity {

    static final String EXTRA_GPS_TEST = "gps_test";
    private static final int REQ_LOCATION = 11;

    private LinearLayout carBox;
    private LinearLayout slotsBox, accentBox, cardsBox, mapBox, permsBox, layoutBox, updatesBox;

    private static final String[] MAP_STYLES = {
            TileMapView.STYLE_VECTOR, TileMapView.STYLE_OSM_DARK, TileMapView.STYLE_OSM, TileMapView.STYLE_CARTO};
    private static final String[] MAP_STYLE_NAMES = {
            "Clean dark (OpenFreeMap)", "Detailed dark (OpenStreetMap)", "Light (OpenStreetMap)",
            "Dark Matter (CARTO, needs key)"};

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        Ui.initFonts();
        Ui.scaleFromDisplay(this);
        Ui.darkWindow(this);

        LinearLayout root = Ui.col(this);
        root.setBackground(Ui.screenBg());
        Ui.pad(root, 16, 12, 16, 0);
        setContentView(root);

        root.addView(Header.make(this, "Launcher settings", "Set as home app", new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                openHomeSettings(SettingsActivity.this);
            }
        }), Ui.ll(Ui.MATCH, 60));

        LinearLayout body = Ui.row(this);
        body.setGravity(Gravity.TOP);
        root.addView(body, Ui.margins(Ui.ll(Ui.MATCH, 0, 1), 0, 8, 0, 0));

        ScrollView left = new ScrollView(this);
        LinearLayout lcol = Ui.col(this);
        left.addView(lcol);
        body.addView(left, Ui.margins(Ui.ll(0, Ui.MATCH, 1), 0, 0, 6, 0));

        ScrollView right = new ScrollView(this);
        LinearLayout rcol = Ui.col(this);
        right.addView(rcol);
        body.addView(right, Ui.margins(Ui.ll(0, Ui.MATCH, 1), 6, 0, 0, 0));

        LinearLayout slots = Header.card(this, "SIDEBAR BUTTONS");
        slotsBox = Ui.col(this);
        slots.addView(slotsBox);
        TextView hint = Ui.text(this, 12, 0xFF7F7F86, Ui.regular);
        hint.setSingleLine(false);
        hint.setText("Edit picks the app, the icon style, the background colour and the icon colour. "
                + "You can also long-press a sidebar button on the home screen. "
                + "Long-press the app grid button to open these settings.");
        slots.addView(hint, Ui.margins(Ui.ll(Ui.MATCH, Ui.WRAP), 6, 10, 6, 4));
        lcol.addView(slots, Header.cardLp());

        LinearLayout carCard = Header.card(this, "MY CAR PAGE");
        carBox = Ui.col(this);
        carCard.addView(carBox);
        TextView carHint = Ui.text(this, 12, 0xFF7F7F86, Ui.regular);
        carHint.setSingleLine(false);
        carHint.setText("Shows your car on a showroom stage. A PNG with the background removed looks best. "
                + "Long-press the Camera tile there to pick another camera app.");
        carCard.addView(carHint, Ui.margins(Ui.ll(Ui.MATCH, Ui.WRAP), 4, 6, 4, 4));
        lcol.addView(carCard, Header.cardLp());

        LinearLayout acc = Header.card(this, "ACCENT COLOUR");
        accentBox = Ui.row(this);
        acc.addView(accentBox);
        rcol.addView(acc, Header.cardLp());

        LinearLayout lay = Header.card(this, "HOME SCREEN");
        layoutBox = Ui.col(this);
        lay.addView(layoutBox);
        rcol.addView(lay, Header.cardLp());

        LinearLayout cards = Header.card(this, "CARDS");
        cardsBox = Ui.col(this);
        cards.addView(cardsBox);
        rcol.addView(cards, Header.cardLp());

        LinearLayout mapCard = Header.card(this, "MAP");
        mapBox = Ui.col(this);
        mapCard.addView(mapBox);
        TextView mapHint = Ui.text(this, 12, 0xFF7F7F86, Ui.regular);
        mapHint.setSingleLine(false);
        mapHint.setText("Clean dark turns with your driving direction. Only Dark Matter (CARTO) needs a key, "
                + "free from carto.com/basemaps/apikey.");
        mapCard.addView(mapHint, Ui.margins(Ui.ll(Ui.MATCH, Ui.WRAP), 4, 6, 4, 4));
        rcol.addView(mapCard, Header.cardLp());

        LinearLayout perms = Header.card(this, "PERMISSIONS");
        permsBox = Ui.col(this);
        perms.addView(permsBox);
        rcol.addView(perms, Header.cardLp());

        LinearLayout upd = Header.card(this, "UPDATES");
        updatesBox = Ui.col(this);
        upd.addView(updatesBox);
        rcol.addView(upd, Header.cardLp());

        LinearLayout back = Header.card(this, "SWITCH BACK");
        back.addView(actionRow("Bring back the stock launcher", "Switch", new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                switchBack(false);
            }
        }));
        back.addView(Header.divider(this));
        back.addView(actionRow("Bring it back and uninstall Car Launcher", "Remove", new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                switchBack(true);
            }
        }));
        rcol.addView(back, Header.cardLp());

        LinearLayout unit = Header.card(this, "HEAD UNIT");
        unit.addView(actionRow("Make the QF system use this launcher", "Apply", new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                applyQfLauncher();
            }
        }));
        unit.addView(Header.divider(this));
        unit.addView(actionRow("Android default home app", "Open", new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                openHomeSettings(SettingsActivity.this);
            }
        }));
        rcol.addView(unit, Header.cardLp());

        LinearLayout about = Header.card(this, "ABOUT");
        about.addView(infoText("Car Launcher " + version()));
        about.addView(infoText("Subhan Gahramanov (Gladius Agency)"));
        about.addView(infoText("Map data © OpenStreetMap contributors, map tiles OpenFreeMap / OpenMapTiles. Dark Matter tiles © CARTO. Weather data by Open-Meteo.com."));
        rcol.addView(about, Header.cardLp());

        if (getIntent() != null && getIntent().getBooleanExtra(EXTRA_GPS_TEST, false)) {
            root.post(new Runnable() {
                @Override
                public void run() {
                    showGpsTest();
                }
            });
        }
    }

    @Override
    protected void onResume() {
        super.onResume();
        refresh();
    }

    @Override
    public void onRequestPermissionsResult(int code, String[] perms, int[] res) {
        super.onRequestPermissionsResult(code, perms, res);
        refresh();
    }

    private void refresh() {
        fillCar();
        fillSlots();
        fillAccent();
        fillLayout();
        fillCards();
        fillMap();
        fillPerms();
        fillUpdates();
    }

    private void fillCar() {
        carBox.removeAllViews();
        final boolean on = Prefs.showCarButton(this);
        carBox.addView(valueRow("Car button in the dock", on ? "On" : "Off", new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                Prefs.setShowCarButton(SettingsActivity.this, !on);
                refresh();
            }
        }));
        carBox.addView(Header.divider(this));
        carBox.addView(valueRow("Car name", Prefs.carName(this), new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                askCarName();
            }
        }));
        carBox.addView(Header.divider(this));
        carBox.addView(valueRow("Car photo", CarPhoto.has(this) ? "Change" : "Choose", new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                Intent i = new Intent(SettingsActivity.this, CarActivity.class);
                i.putExtra(CarActivity.EXTRA_PICK, true);
                startActivity(i);
            }
        }));
        carBox.addView(Header.divider(this));
        String cam = Prefs.camPkg(this);
        carBox.addView(valueRow("Camera tile opens", cam.length() == 0 ? "Ask first time" : Apps.label(this, cam),
                new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        AppPicker.show(SettingsActivity.this, "Which app shows your camera?", true, new AppPicker.Callback() {
                            @Override
                            public void onPicked(Apps.AppEntry app) {
                                Prefs.setCamPkg(SettingsActivity.this, app == null ? "" : app.pkg);
                                refresh();
                            }
                        });
                    }
                }));
        carBox.addView(Header.divider(this));
        carBox.addView(actionRow("Open the My car page", "Open", new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                startActivity(new Intent(SettingsActivity.this, CarActivity.class));
            }
        }));
    }

    private void askCarName() {
        final EditText input = new EditText(this);
        input.setSingleLine(true);
        input.setText(Prefs.carName(this));
        input.setSelection(input.getText().length());
        int p = Ui.px(20);
        input.setPadding(p, p / 2, p, p / 2);
        new AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert)
                .setTitle("Car name")
                .setView(input)
                .setPositiveButton("Save", new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface d, int which) {
                        Prefs.setCarName(SettingsActivity.this, input.getText().toString());
                        refresh();
                    }
                })
                .setNegativeButton("Cancel", null)
                .show();
    }

    private void fillMap() {
        mapBox.removeAllViews();
        String style = Prefs.mapStyle(this);
        int idx = 0;
        for (int i = 0; i < MAP_STYLES.length; i++) {
            if (MAP_STYLES[i].equals(style)) idx = i;
        }
        final int current = idx;
        mapBox.addView(valueRow("Map style", MAP_STYLE_NAMES[idx], new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                new AlertDialog.Builder(SettingsActivity.this, android.R.style.Theme_DeviceDefault_Dialog_Alert)
                        .setTitle("Map style")
                        .setSingleChoiceItems(MAP_STYLE_NAMES, current, new DialogInterface.OnClickListener() {
                            @Override
                            public void onClick(DialogInterface d, int which) {
                                d.dismiss();
                                if (TileMapView.STYLE_CARTO.equals(MAP_STYLES[which])
                                        && Prefs.cartoKey(SettingsActivity.this).length() == 0) {
                                    askCartoKey();
                                    return;
                                }
                                Prefs.setMapStyle(SettingsActivity.this, MAP_STYLES[which]);
                                refresh();
                            }
                        })
                        .setNegativeButton("Cancel", null)
                        .show();
            }
        }));
        mapBox.addView(Header.divider(this));
        String key = Prefs.cartoKey(this);
        mapBox.addView(valueRow("CARTO key", key.length() == 0 ? "Not set" : "Saved", new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                askCartoKey();
            }
        }));
    }

    private void askCartoKey() {
        final EditText input = new EditText(this);
        input.setSingleLine(true);
        input.setHint("Paste your CARTO basemaps key");
        input.setText(Prefs.cartoKey(this));
        int p = Ui.px(20);
        input.setPadding(p, p / 2, p, p / 2);
        new AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert)
                .setTitle("CARTO key")
                .setMessage("Free from carto.com/basemaps/apikey. Saving a key switches the map to Dark Matter.")
                .setView(input)
                .setPositiveButton("Save", new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface d, int which) {
                        String k = input.getText().toString().trim();
                        Prefs.setCartoKey(SettingsActivity.this, k);
                        if (k.length() > 0) Prefs.setMapStyle(SettingsActivity.this, TileMapView.STYLE_CARTO);
                        refresh();
                    }
                })
                .setNeutralButton("Clear", new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface d, int which) {
                        Prefs.setCartoKey(SettingsActivity.this, "");
                        if (TileMapView.STYLE_CARTO.equals(Prefs.mapStyle(SettingsActivity.this))) {
                            Prefs.setMapStyle(SettingsActivity.this, TileMapView.STYLE_VECTOR);
                        }
                        refresh();
                    }
                })
                .setNegativeButton("Cancel", null)
                .show();
    }

    private View valueRow(String title, String value, View.OnClickListener l) {
        LinearLayout r = Ui.row(this);
        Ui.pad(r, 4, 12, 4, 12);
        TextView t = Ui.text(this, 15, 0xFFE2E2E6, Ui.medium);
        t.setText(title);
        r.addView(t, Ui.margins(Ui.ll(0, Ui.WRAP, 1), 0, 0, 8, 0));
        TextView v = Ui.text(this, 14, 0xFFB5B5BB, Ui.semibold);
        v.setText(value);
        r.addView(v);
        if (l != null) {
            r.addView(Ui.glyph(this, "chev", 0xFFB5B5BB, 20, 16), Ui.ll(20, 20));
            r.setOnClickListener(l);
            Ui.pressable(r);
        }
        return r;
    }

    // ---------------------------------------------------------------- sections

    private void fillSlots() {
        slotsBox.removeAllViews();
        for (int i = 0; i < Prefs.SLOTS; i++) {
            final int slot = i;
            LinearLayout r = Ui.row(this);
            Ui.pad(r, 6, 10, 4, 10);
            TextView num = Ui.text(this, 12, 0xFFBFBFC4, Ui.bold);
            num.setText(String.valueOf(i + 1));
            num.setGravity(Gravity.CENTER);
            num.setBackground(Ui.oval(0xFF2A2D34));
            r.addView(num, Ui.ll(24, 24));
            SidebarButtonView sv = new SidebarButtonView(this);
            sv.bindSlot(i);
            sv.setClickable(false);
            r.addView(sv, Ui.margins(Ui.ll(46, 46), 12, 0, 0, 0));
            LinearLayout nm = Ui.col(this);
            TextView n1 = Ui.text(this, 16, Ui.TEXT, Ui.semibold);
            TextView n2 = Ui.text(this, 12, 0xFF7F7F86, Ui.regular);
            String pkg = Prefs.slotPkg(this, i);
            String lab = Apps.label(this, pkg);
            if (pkg == null) {
                n1.setText("Empty");
                n2.setText("Tap Edit to choose an app");
            } else {
                n1.setText(lab != null ? lab : pkg);
                n2.setText(Prefs.STYLE_CUSTOM.equals(Prefs.slotStyle(this, i)) ? "Custom tile" : "App icon");
            }
            nm.addView(n1);
            nm.addView(n2, Ui.margins(Ui.ll(Ui.WRAP, Ui.WRAP), 0, 4, 0, 0));
            r.addView(nm, Ui.margins(Ui.ll(0, Ui.WRAP, 1), 12, 0, 8, 0));
            View.OnClickListener edit = new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    Intent it = new Intent(SettingsActivity.this, ButtonEditorActivity.class);
                    it.putExtra("slot", slot);
                    startActivity(it);
                }
            };
            r.addView(Header.smallButton(this, "Edit", edit));
            r.setOnClickListener(edit);
            if (i > 0) slotsBox.addView(Header.divider(this));
            slotsBox.addView(r);
        }
    }

    private void fillAccent() {
        accentBox.removeAllViews();
        int cur = Prefs.accent(this);
        for (final int c : Prefs.ACCENTS) {
            SwatchView s = new SwatchView(this, c);
            s.setChosen(c == cur);
            s.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    Prefs.setAccent(SettingsActivity.this, c);
                    recreate();
                }
            });
            accentBox.addView(s, Ui.margins(Ui.ll(40, 40), 0, 0, 10, 4));
        }
    }

    private void fillCards() {
        cardsBox.removeAllViews();
        cardsBox.addView(cardRow("nav", "Map card opens", "nav_pkg", Prefs.navPkg(this)));
        cardsBox.addView(Header.divider(this));
        cardsBox.addView(cardRow("music", "Music card prefers", "music_pkg", Prefs.musicPkg(this)));
        cardsBox.addView(Header.divider(this));
        cardsBox.addView(cardRow("radio", "Radio card opens", "radio_pkg", Prefs.radioPkg(this)));
    }

    private View cardRow(String glyph, final String title, final String key, String pkg) {
        LinearLayout r = Ui.row(this);
        Ui.pad(r, 4, 10, 4, 10);
        ImageView ic = new ImageView(this);
        Drawable d = Apps.icon(this, pkg, null);
        if (d != null) {
            ic.setImageDrawable(d);
        } else {
            ic.setImageDrawable(new GlyphDrawable(glyph, Prefs.accent(this)));
            int p = Ui.px(7);
            ic.setPadding(p, p, p, p);
            ic.setBackground(Ui.round(0xFF24272E, 10));
        }
        r.addView(ic, Ui.ll(36, 36));
        TextView t = Ui.text(this, 15, 0xFFE2E2E6, Ui.medium);
        t.setText(title);
        r.addView(t, Ui.margins(Ui.ll(0, Ui.WRAP, 1), 12, 0, 8, 0));
        String lab = Apps.label(this, pkg);
        TextView v = Ui.text(this, 14, 0xFFB5B5BB, Ui.semibold);
        v.setText(lab != null ? lab : (pkg == null || pkg.length() == 0 ? "Not set" : pkg));
        v.setMaxWidth(Ui.px(160));
        r.addView(v);
        r.addView(Ui.glyph(this, "chev", 0xFFB5B5BB, 20, 16), Ui.ll(20, 20));
        r.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View view) {
                AppPicker.show(SettingsActivity.this, title, true, new AppPicker.Callback() {
                    @Override
                    public void onPicked(Apps.AppEntry app) {
                        Prefs.setCardApp(SettingsActivity.this, key, app == null ? null : app.pkg);
                        refresh();
                    }
                });
            }
        });
        Ui.pressable(r);
        return r;
    }

    private void fillPerms() {
        permsBox.removeAllViews();
        boolean loc = checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED;
        permsBox.addView(permRow("Location (map and speed)", loc, new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                if (shouldShowRequestPermissionRationale(Manifest.permission.ACCESS_FINE_LOCATION)
                        || !Prefs.sp(SettingsActivity.this).getBoolean("asked_location", false)) {
                    Prefs.sp(SettingsActivity.this).edit().putBoolean("asked_location", true).apply();
                    requestPermissions(new String[]{Manifest.permission.ACCESS_FINE_LOCATION,
                            Manifest.permission.ACCESS_COARSE_LOCATION}, REQ_LOCATION);
                } else {
                    Apps.openAppInfo(SettingsActivity.this, getPackageName());
                }
            }
        }));
        permsBox.addView(Header.divider(this));
        permsBox.addView(permRow("Music and navigation info", NotifListener.isEnabled(this), new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                openNotificationAccess(SettingsActivity.this);
            }
        }));
        permsBox.addView(Header.divider(this));
        permsBox.addView(actionRow("GPS test (speed, satellites)", "Open", new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                showGpsTest();
            }
        }));
    }

    private void fillLayout() {
        layoutBox.removeAllViews();
        final boolean isGlass = Prefs.LAYOUT_GLASS.equals(Prefs.layout(this));
        final String[] names = {"Glass (map and widgets)", "Cards (classic)"};
        final String[] values = {Prefs.LAYOUT_GLASS, Prefs.LAYOUT_CARDS};
        layoutBox.addView(valueRow("Layout", names[isGlass ? 0 : 1], new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                new AlertDialog.Builder(SettingsActivity.this, android.R.style.Theme_DeviceDefault_Dialog_Alert)
                        .setTitle("Home screen layout")
                        .setSingleChoiceItems(names, isGlass ? 0 : 1, new DialogInterface.OnClickListener() {
                            @Override
                            public void onClick(DialogInterface d, int which) {
                                d.dismiss();
                                Prefs.setLayout(SettingsActivity.this, values[which]);
                                refresh();
                            }
                        })
                        .setNegativeButton("Cancel", null)
                        .show();
            }
        }));
    }

    /** Live view of what the unit's GPS reports, to check speed and heading. */
    private void showGpsTest() {
        final LocationManager lm = (LocationManager) getSystemService(LOCATION_SERVICE);
        final TextView tv = Ui.text(this, 15, Ui.TEXT, Ui.regular);
        tv.setSingleLine(false);
        tv.setLineSpacing(0, 1.3f);
        Ui.pad(tv, 24, 12, 24, 8);
        final long[] fixAt = {0};
        final Location[] last = {null};
        final int[] sats = {0, 0};
        final LocationListener ll = new LocationListener() {
            @Override
            public void onLocationChanged(Location l) {
                if (LocationManager.GPS_PROVIDER.equals(l.getProvider())) {
                    last[0] = l;
                    fixAt[0] = SystemClock.elapsedRealtime();
                }
            }

            @Override
            public void onStatusChanged(String provider, int status, Bundle extras) {
            }

            @Override
            public void onProviderEnabled(String provider) {
            }

            @Override
            public void onProviderDisabled(String provider) {
            }
        };
        final GnssStatus.Callback cb = new GnssStatus.Callback() {
            @Override
            public void onSatelliteStatusChanged(GnssStatus status) {
                int seen = status.getSatelliteCount(), used = 0;
                for (int i = 0; i < seen; i++) {
                    if (status.usedInFix(i)) used++;
                }
                sats[0] = used;
                sats[1] = seen;
            }
        };
        if (lm != null) {
            try {
                lm.requestLocationUpdates(LocationManager.GPS_PROVIDER, 1000, 0, ll, Looper.getMainLooper());
            } catch (SecurityException | IllegalArgumentException ignored) {
            }
            try {
                lm.registerGnssStatusCallback(cb, new Handler(Looper.getMainLooper()));
            } catch (SecurityException ignored) {
            }
        }
        final Handler h = new Handler(Looper.getMainLooper());
        final Runnable update = new Runnable() {
            @Override
            public void run() {
                tv.setText(gpsReport(lm, last[0], fixAt[0], sats[0], sats[1]));
                h.postDelayed(this, 1000);
            }
        };
        AlertDialog d = new AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert)
                .setTitle("GPS test")
                .setView(tv)
                .setPositiveButton("Close", null)
                .create();
        d.setOnDismissListener(new DialogInterface.OnDismissListener() {
            @Override
            public void onDismiss(DialogInterface dialog) {
                h.removeCallbacks(update);
                if (lm == null) return;
                try {
                    lm.removeUpdates(ll);
                } catch (Exception ignored) {
                }
                try {
                    lm.unregisterGnssStatusCallback(cb);
                } catch (Exception ignored) {
                }
            }
        });
        d.show();
        h.post(update);
    }

    private String gpsReport(LocationManager lm, Location l, long fixAt, int used, int seen) {
        StringBuilder b = new StringBuilder();
        boolean fine = checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED;
        boolean coarse = checkSelfPermission(Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED;
        line(b, "Permission", fine ? "precise location" : coarse ? "approximate only (speed needs precise)" : "not allowed");
        boolean on = true, gpsOn = false;
        if (lm != null) {
            try {
                on = Build.VERSION.SDK_INT >= 28 ? lm.isLocationEnabled() : lm.isProviderEnabled(LocationManager.GPS_PROVIDER);
                gpsOn = lm.isProviderEnabled(LocationManager.GPS_PROVIDER);
            } catch (Exception ignored) {
            }
        }
        line(b, "Location", on ? "on" : "off");
        line(b, "GPS receiver", gpsOn ? "on" : "off or missing");
        line(b, "Satellites", used + " used of " + seen + " seen");
        if (l == null) {
            line(b, "GPS fix", seen == 0 ? "none yet (no satellites: check the GPS antenna)" : "none yet, still searching");
        } else {
            long age = (SystemClock.elapsedRealtime() - fixAt) / 1000;
            line(b, "GPS fix", age + " s ago, accuracy " + Math.round(l.getAccuracy()) + " m");
            line(b, "Speed", l.hasSpeed() ? Math.round(l.getSpeed() * 3.6f) + " km/h (sent by the unit)"
                    : "not sent by the unit (the launcher works it out)");
            line(b, "Heading", l.hasBearing() ? Math.round(l.getBearing()) + " degrees" : "not sent yet (needs movement)");
            line(b, "Altitude", l.hasAltitude() ? Math.round(l.getAltitude()) + " m" : "not sent");
            line(b, "Position", String.format(Locale.ROOT, "%.5f, %.5f", l.getLatitude(), l.getLongitude()));
        }
        return b.toString();
    }

    private static void line(StringBuilder b, String k, String v) {
        if (b.length() > 0) b.append((char) 10);
        b.append(k).append(": ").append(v);
    }

    private void fillUpdates() {
        updatesBox.removeAllViews();
        updatesBox.addView(valueRow("Installed", "Build " + Updater.installedBuild(this), null));
        updatesBox.addView(Header.divider(this));
        final boolean auto = Prefs.autoUpdate(this);
        updatesBox.addView(valueRow("Update automatically", auto ? "On" : "Off", new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                Prefs.setAutoUpdate(SettingsActivity.this, !auto);
                refresh();
            }
        }));
        updatesBox.addView(Header.divider(this));
        updatesBox.addView(permRow("Allow installing updates", Updater.canInstall(this), new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                try {
                    startActivity(new Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                            Uri.parse("package:" + getPackageName())));
                } catch (Exception e) {
                    Apps.openAppInfo(SettingsActivity.this, getPackageName());
                }
            }
        }));
        updatesBox.addView(Header.divider(this));
        updatesBox.addView(actionRow("Check for a new build now", "Check", new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                Toast.makeText(SettingsActivity.this, "Checking for updates...", Toast.LENGTH_SHORT).show();
                Updater.check(SettingsActivity.this, true, true, new Updater.Callback() {
                    @Override
                    public void onResult(String message) {
                        Toast.makeText(SettingsActivity.this, message, Toast.LENGTH_LONG).show();
                    }
                });
            }
        }));
    }

    /** Other home apps on the unit, for example the stock launchers. */
    private List<ResolveInfo> otherLaunchers() {
        Intent home = new Intent(Intent.ACTION_MAIN);
        home.addCategory(Intent.CATEGORY_HOME);
        List<ResolveInfo> all = getPackageManager().queryIntentActivities(home, 0);
        List<ResolveInfo> out = new ArrayList<>();
        for (ResolveInfo ri : all) {
            if (ri.activityInfo == null) continue;
            String p = ri.activityInfo.packageName;
            if (p.equals(getPackageName()) || p.equals("com.android.settings")) continue;
            out.add(ri);
        }
        return out;
    }

    /** Hands the home screen back to a stock launcher; optionally asks to uninstall this app. */
    private void switchBack(final boolean uninstall) {
        final List<ResolveInfo> homes = otherLaunchers();
        if (homes.isEmpty()) {
            Toast.makeText(this, "No other launcher found on this unit.", Toast.LENGTH_LONG).show();
            if (uninstall) askUninstall();
            return;
        }
        if (homes.size() == 1) {
            useLauncher(homes.get(0), uninstall);
            return;
        }
        String[] names = new String[homes.size()];
        for (int i = 0; i < homes.size(); i++) {
            CharSequence l = homes.get(i).loadLabel(getPackageManager());
            names[i] = l != null ? l.toString() : homes.get(i).activityInfo.packageName;
        }
        new AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert)
                .setTitle("Which launcher should come back?")
                .setItems(names, new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface d, int which) {
                        useLauncher(homes.get(which), uninstall);
                    }
                })
                .setNegativeButton("Cancel", null)
                .show();
    }

    private void useLauncher(ResolveInfo ri, boolean uninstall) {
        String pkg = ri.activityInfo.packageName;
        // Forget "Always" for Car Launcher, so Android stops opening it on Home.
        try {
            getPackageManager().clearPackagePreferredActivities(getPackageName());
        } catch (Exception ignored) {
        }
        // QF units keep their own launcher setting: point it at the stock launcher.
        Intent qf = new Intent("com.qf.action.SET_LAUNCHER");
        qf.putExtra("packageName", pkg);
        qf.addFlags(0x01000000);
        try {
            sendBroadcast(qf);
        } catch (Exception ignored) {
        }
        if (uninstall) {
            askUninstall();
            return;
        }
        Intent home = new Intent(Intent.ACTION_MAIN);
        home.addCategory(Intent.CATEGORY_HOME);
        home.setComponent(new ComponentName(pkg, ri.activityInfo.name));
        home.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        try {
            startActivity(home);
        } catch (Exception e) {
            Toast.makeText(this, "Couldn't open that launcher.", Toast.LENGTH_LONG).show();
        }
    }

    private void askUninstall() {
        Intent del = new Intent(Intent.ACTION_DELETE, Uri.parse("package:" + getPackageName()));
        del.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        try {
            startActivity(del);
        } catch (Exception e) {
            Apps.openAppInfo(this, getPackageName());
        }
    }

    private View permRow(String title, boolean ok, View.OnClickListener allow) {
        LinearLayout r = Ui.row(this);
        Ui.pad(r, 4, 10, 4, 10);
        TextView t = Ui.text(this, 15, 0xFFE2E2E6, Ui.medium);
        t.setText(title);
        r.addView(t, Ui.ll(0, Ui.WRAP, 1));
        if (ok) {
            r.addView(Ui.glyph(this, "check", 0xFF30D158, 18, 16), Ui.ll(18, 18));
            TextView s = Ui.text(this, 13, 0xFF30D158, Ui.bold);
            s.setText("Allowed");
            r.addView(s, Ui.margins(Ui.ll(Ui.WRAP, Ui.WRAP), 6, 0, 0, 0));
        } else {
            r.addView(Header.smallButton(this, "Allow", allow));
        }
        return r;
    }

    private View actionRow(String title, String button, View.OnClickListener l) {
        LinearLayout r = Ui.row(this);
        Ui.pad(r, 4, 10, 4, 10);
        TextView t = Ui.text(this, 15, 0xFFE2E2E6, Ui.medium);
        t.setText(title);
        r.addView(t, Ui.margins(Ui.ll(0, Ui.WRAP, 1), 0, 0, 8, 0));
        r.addView(Header.smallButton(this, button, l));
        return r;
    }

    private TextView infoText(String s) {
        TextView t = Ui.text(this, 13, 0xFFA8A8AE, Ui.regular);
        t.setSingleLine(false);
        t.setText(s);
        Ui.pad(t, 4, 4, 4, 4);
        return t;
    }

    private String version() {
        try {
            return getPackageManager().getPackageInfo(getPackageName(), 0).versionName;
        } catch (Exception e) {
            return "";
        }
    }

    // ----------------------------------------------------------------- helpers

    private void applyQfLauncher() {
        Intent i = new Intent("com.qf.action.SET_LAUNCHER");
        i.putExtra("packageName", getPackageName());
        i.addFlags(0x01000000); // include manifest receivers of system apps
        try {
            sendBroadcast(i);
            Toast.makeText(this, "Sent. Press Home to check. If the old launcher still opens, "
                    + "use Set as home app.", Toast.LENGTH_LONG).show();
        } catch (Exception e) {
            Toast.makeText(this, "The unit did not accept it. Use Set as home app.", Toast.LENGTH_LONG).show();
        }
    }

    static void openHomeSettings(Activity a) {
        if (tryStart(a, new Intent(Settings.ACTION_HOME_SETTINGS))) return;
        tryStart(a, new Intent(Settings.ACTION_SETTINGS));
    }

    static void openNotificationAccess(Activity a) {
        if (Build.VERSION.SDK_INT >= 30) {
            Intent i = new Intent(Settings.ACTION_NOTIFICATION_LISTENER_DETAIL_SETTINGS);
            i.putExtra(Settings.EXTRA_NOTIFICATION_LISTENER_COMPONENT_NAME,
                    NotifListener.component(a).flattenToString());
            if (tryStart(a, i)) return;
        }
        if (tryStart(a, new Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS))) return;
        new AlertDialog.Builder(a, android.R.style.Theme_DeviceDefault_Dialog_Alert)
                .setTitle("Allow music and navigation info")
                .setMessage("This unit hides the screen for this permission. Connect with ADB and run:\n\n"
                        + "adb shell cmd notification allow_listener "
                        + NotifListener.component(a).flattenToString())
                .setPositiveButton("OK", null)
                .show();
    }

    private static boolean tryStart(Activity a, Intent i) {
        try {
            a.startActivity(i);
            return true;
        } catch (Exception e) {
            return false;
        }
    }
}
