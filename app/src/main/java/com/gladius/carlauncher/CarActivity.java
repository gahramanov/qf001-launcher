package com.gladius.carlauncher;

import android.Manifest;
import android.app.Activity;
import android.app.AlertDialog;
import android.content.DialogInterface;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.graphics.Bitmap;
import android.graphics.drawable.GradientDrawable;
import android.location.Location;
import android.location.LocationManager;
import android.media.AudioManager;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.text.InputType;
import android.text.format.DateFormat;
import android.view.Gravity;
import android.view.View;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import java.util.Calendar;
import java.util.Locale;

/** "My car": the car photo on a showroom stage, with quick shortcuts underneath. */
public class CarActivity extends Activity {

    static final String EXTRA_PICK = "pick";
    private static final int REQ_PICK = 21;
    private static final float W = 1024f, H = 564f;

    private FrameLayout root, stage;
    private int builtW, builtH, builtRev = -1;
    private int accent;

    private CarStageView car;
    private TextView nameText, subText, chooseText;
    private GlyphDrawable subGlyph, autoGlyph;
    private TextView autoText;
    private View autoBtn, hint, empty;
    private Bitmap photo;
    private boolean photoLoaded, saving;

    private final Handler h = new Handler(Looper.getMainLooper());
    private final Runnable tick = new Runnable() {
        @Override
        public void run() {
            updateSub();
            h.postDelayed(this, 15000);
        }
    };
    private final Runnable hideHint = new Runnable() {
        @Override
        public void run() {
            if (hint != null) hint.animate().alpha(0f).setDuration(400).start();
        }
    };
    private final Runnable weatherDone = new Runnable() {
        @Override
        public void run() {
            updateSub();
        }
    };

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        Ui.initFonts();
        Ui.darkWindow(this);
        Prefs.ensureDefaults(this);
        root = new FrameLayout(this);
        root.setBackgroundColor(0xFF030304);
        setContentView(root);
        root.addOnLayoutChangeListener(new View.OnLayoutChangeListener() {
            @Override
            public void onLayoutChange(View v, int l, int t, int r, int bt, int ol, int ot, int oRight, int oBottom) {
                final int ww = r - l, hh = bt - t;
                if (ww > 0 && hh > 0 && (ww != builtW || hh != builtH)) {
                    builtW = ww;
                    builtH = hh;
                    root.post(new Runnable() {
                        @Override
                        public void run() {
                            build();
                        }
                    });
                }
            }
        });
        CarPhoto.load(this, new CarPhoto.Done() {
            @Override
            public void onDone(Bitmap p, String error) {
                if (saving) return;
                photo = p;
                photoLoaded = true;
                applyPhoto();
            }
        });
        if (getIntent() != null && getIntent().getBooleanExtra(EXTRA_PICK, false)) {
            h.postDelayed(new Runnable() {
                @Override
                public void run() {
                    pick();
                }
            }, 400);
        }
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (builtW > 0 && Prefs.rev(this) != builtRev) build();
        if (car != null) car.setRunning(true);
        h.removeCallbacks(tick);
        h.post(tick);
        refreshWeather();
    }

    @Override
    protected void onPause() {
        super.onPause();
        if (car != null) car.setRunning(false);
        h.removeCallbacks(tick);
    }

    @Override
    public void finish() {
        super.finish();
        overridePendingTransition(android.R.anim.fade_in, android.R.anim.fade_out);
    }

    @Override
    protected void onActivityResult(int req, int res, Intent data) {
        super.onActivityResult(req, res, data);
        if (req != REQ_PICK || res != RESULT_OK || data == null || data.getData() == null) return;
        saving = true;
        Toast.makeText(this, "Loading the photo...", Toast.LENGTH_SHORT).show();
        CarPhoto.save(this, data.getData(), new CarPhoto.Done() {
            @Override
            public void onDone(Bitmap p, String error) {
                saving = false;
                if (p == null) {
                    Toast.makeText(CarActivity.this, error != null ? error : "Could not load that picture",
                            Toast.LENGTH_LONG).show();
                    return;
                }
                photo = p;
                photoLoaded = true;
                applyPhoto();
                if (car != null) car.resetView();
                if (!CarPhoto.isCutOut(p)) {
                    Toast.makeText(CarActivity.this,
                            "Saved. Tip: a PNG with the background removed looks best.", Toast.LENGTH_LONG).show();
                }
            }
        });
    }

    // ------------------------------------------------------------------ build

    private void build() {
        if (builtW <= 0 || builtH <= 0) return;
        Ui.s = Math.min(builtW / W, builtH / H);
        accent = Prefs.accent(this);
        builtRev = Prefs.rev(this);
        if (car != null) car.setRunning(false);
        h.removeCallbacks(hideHint);
        root.removeAllViews();
        stage = new FrameLayout(this);
        root.addView(stage, new FrameLayout.LayoutParams(Ui.px(W), Ui.px(H), Gravity.CENTER));

        car = new CarStageView(this, accent);
        car.setListener(new CarStageView.Listener() {
            @Override
            public void onTouched() {
                h.removeCallbacks(hideHint);
                h.post(hideHint);
            }
        });
        car.setAuto(Prefs.carAuto(this));
        car.setPhoto(photo);
        stage.addView(car, Ui.at(0, 0, W, H));

        buildTitle();
        buildTopButtons();
        buildHint();
        buildEmpty();
        buildTiles();
        buildDock();

        applyPhoto();
        updateAuto();
        updateSub();
        car.setRunning(true);
    }

    private void buildTitle() {
        LinearLayout title = Ui.col(this);
        Ui.pad(title, 4, 2, 10, 6);
        nameText = Ui.text(this, 30, 0xFFFFFFFF, Ui.bold);
        nameText.setText(Prefs.carName(this));
        title.addView(nameText);
        LinearLayout sub = Ui.row(this);
        subGlyph = new GlyphDrawable("cloud", 0x99FFFFFF);
        ImageView si = new ImageView(this);
        si.setImageDrawable(subGlyph);
        sub.addView(si, Ui.ll(15, 15));
        subText = Ui.text(this, 13, 0x99FFFFFF, Ui.medium);
        sub.addView(subText, Ui.margins(Ui.ll(Ui.WRAP, Ui.WRAP), 7, 0, 0, 0));
        title.addView(sub, Ui.margins(Ui.ll(Ui.WRAP, Ui.WRAP), 0, 9, 0, 0));
        title.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                rename();
            }
        });
        Ui.pressable(title);
        stage.addView(title, Ui.at(108, 14, Ui.WRAP, Ui.WRAP));
    }

    private void buildTopButtons() {
        LinearLayout choose = Ui.row(this);
        choose.setGravity(Gravity.CENTER);
        choose.setBackground(Ui.roundStroke(0x1FFFFFFF, 23, 0x29FFFFFF, 1));
        Ui.pad(choose, 16, 0, 18, 0);
        choose.addView(Ui.glyph(this, "camera", 0xFFFFFFFF, 18, 17), Ui.ll(18, 18));
        chooseText = Ui.text(this, 14, 0xFFFFFFFF, Ui.semibold);
        chooseText.setText("Choose photo");
        choose.addView(chooseText, Ui.margins(Ui.ll(Ui.WRAP, Ui.WRAP), 9, 0, 0, 0));
        choose.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                pick();
            }
        });
        choose.setOnLongClickListener(new View.OnLongClickListener() {
            @Override
            public boolean onLongClick(View v) {
                photoMenu();
                return true;
            }
        });
        Ui.pressable(choose);
        FrameLayout.LayoutParams clp = new FrameLayout.LayoutParams(Ui.WRAP, Ui.px(46), Gravity.TOP | Gravity.RIGHT);
        clp.topMargin = Ui.px(14);
        clp.rightMargin = Ui.px(14);
        stage.addView(choose, clp);

        LinearLayout ab = Ui.col(this);
        ab.setGravity(Gravity.CENTER);
        autoGlyph = new GlyphDrawable("rotate", 0xFFFFFFFF);
        ImageView ai = new ImageView(this);
        ai.setImageDrawable(autoGlyph);
        ab.addView(ai, Ui.ll(20, 20));
        autoText = Ui.text(this, 9.5f, 0x99FFFFFF, Ui.bold);
        autoText.setLetterSpacing(0.08f);
        autoText.setText("AUTO");
        ab.addView(autoText, Ui.margins(Ui.ll(Ui.WRAP, Ui.WRAP), 0, 4, 0, 0));
        ab.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                boolean on = !car.isAuto();
                car.setAuto(on);
                Prefs.setCarAuto(CarActivity.this, on);
                updateAuto();
            }
        });
        Ui.pressable(ab);
        FrameLayout.LayoutParams alp = new FrameLayout.LayoutParams(Ui.px(64), Ui.px(64), Gravity.TOP | Gravity.RIGHT);
        alp.topMargin = Ui.px(232);
        alp.rightMargin = Ui.px(14);
        stage.addView(ab, alp);
        autoBtn = ab;
    }

    private void buildHint() {
        FrameLayout box = new FrameLayout(this);
        LinearLayout pill = Ui.row(this);
        pill.setBackground(Ui.roundStroke(0x73000000, 17, 0x1AFFFFFF, 1));
        Ui.pad(pill, 14, 0, 16, 0);
        pill.addView(Ui.glyph(this, "rotate", accent, 15, 14), Ui.ll(15, 15));
        TextView t = Ui.text(this, 12.5f, 0xBFFFFFFF, Ui.semibold);
        t.setText("Drag to tilt · pinch to zoom · double-tap to reset");
        pill.addView(t, Ui.margins(Ui.ll(Ui.WRAP, Ui.WRAP), 9, 0, 0, 0));
        box.addView(pill, new FrameLayout.LayoutParams(Ui.WRAP, Ui.px(34), Gravity.CENTER));
        stage.addView(box, Ui.at(108, 392, 904, 34));
        hint = box;
        h.postDelayed(hideHint, 8000);
    }

    private void buildEmpty() {
        LinearLayout col = Ui.col(this);
        col.setGravity(Gravity.CENTER_HORIZONTAL);
        TextView a = Ui.text(this, 17, 0xFFFFFFFF, Ui.semibold);
        a.setText("Add a photo of your car");
        col.addView(a);
        TextView b = Ui.text(this, 12.5f, 0x99FFFFFF, Ui.regular);
        b.setText("Tap Choose photo. A PNG with the background removed looks best.");
        col.addView(b, Ui.margins(Ui.ll(Ui.WRAP, Ui.WRAP), 0, 6, 0, 0));
        FrameLayout box = new FrameLayout(this);
        box.addView(col, new FrameLayout.LayoutParams(Ui.WRAP, Ui.WRAP, Gravity.CENTER));
        stage.addView(box, Ui.at(108, 330, 904, 56));
        empty = box;
    }

    private void buildTiles() {
        GlassPanel panel = new GlassPanel(this, null, 26);
        stage.addView(panel, Ui.at(108, 440, 902, 110));
        LinearLayout row = Ui.row(this);
        Ui.pad(row, 7, 12, 7, 12);
        panel.addView(row, Ui.fill());
        row.addView(tile("wifi", "Wi-Fi", new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                if (!tryStart(new Intent(Settings.ACTION_WIFI_SETTINGS))) tryStart(new Intent(Settings.ACTION_SETTINGS));
            }
        }, null), Ui.margins(Ui.ll(0, Ui.MATCH, 1), 5, 0, 5, 0));
        row.addView(tile("gps", "GPS", new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                Intent i = new Intent(CarActivity.this, SettingsActivity.class);
                i.putExtra(SettingsActivity.EXTRA_GPS_TEST, true);
                startActivity(i);
            }
        }, new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                tryStart(new Intent(Settings.ACTION_LOCATION_SOURCE_SETTINGS));
            }
        }), Ui.margins(Ui.ll(0, Ui.MATCH, 1), 5, 0, 5, 0));
        row.addView(tile("monitor", "Display", new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                if (!tryStart(new Intent(Settings.ACTION_DISPLAY_SETTINGS))) tryStart(new Intent(Settings.ACTION_SETTINGS));
            }
        }, null), Ui.margins(Ui.ll(0, Ui.MATCH, 1), 5, 0, 5, 0));
        row.addView(tile("volume", "Volume", new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                showVolume();
            }
        }, new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                tryStart(new Intent(Settings.ACTION_SOUND_SETTINGS));
            }
        }), Ui.margins(Ui.ll(0, Ui.MATCH, 1), 5, 0, 5, 0));
        row.addView(tile("camera", "Camera", new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                openCamera(false);
            }
        }, new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                openCamera(true);
            }
        }), Ui.margins(Ui.ll(0, Ui.MATCH, 1), 5, 0, 5, 0));
        row.addView(tile("settings", "Settings", new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                tryStart(new Intent(Settings.ACTION_SETTINGS));
            }
        }, new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                startActivity(new Intent(CarActivity.this, SettingsActivity.class));
            }
        }), Ui.margins(Ui.ll(0, Ui.MATCH, 1), 5, 0, 5, 0));
    }

    private View tile(String glyph, String label, final View.OnClickListener click, final View.OnClickListener longClick) {
        LinearLayout t = Ui.col(this);
        t.setGravity(Gravity.CENTER);
        t.setBackground(Ui.roundStroke(0x12FFFFFF, 18, 0x14FFFFFF, 1));
        t.addView(Ui.glyph(this, glyph, 0xFFFFFFFF, 28, 26), Ui.ll(28, 28));
        TextView l = Ui.text(this, 13, 0xD9FFFFFF, Ui.semibold);
        l.setText(label);
        t.addView(l, Ui.margins(Ui.ll(Ui.WRAP, Ui.WRAP), 0, 9, 0, 0));
        View bar = new View(this);
        bar.setBackground(Ui.round(Ui.alpha(accent, 0xD9), 2));
        t.addView(bar, Ui.margins(Ui.ll(46, 3), 0, 10, 0, 0));
        t.setOnClickListener(click);
        if (longClick != null) {
            t.setOnLongClickListener(new View.OnLongClickListener() {
                @Override
                public boolean onLongClick(View v) {
                    longClick.onClick(v);
                    return true;
                }
            });
        }
        Ui.pressable(t);
        return t;
    }

    private void buildDock() {
        GlassPanel dock = new GlassPanel(this, null, 30);
        stage.addView(dock, Ui.at(14, 14, 80, 536));
        int last = Prefs.lastSlot(this);
        for (int i = 0; i < Prefs.SLOTS; i++) {
            final int slot = i;
            SidebarButtonView v = new SidebarButtonView(this);
            v.bindSlot(i);
            v.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View x) {
                    openSlot(slot);
                }
            });
            v.setOnLongClickListener(new View.OnLongClickListener() {
                @Override
                public boolean onLongClick(View x) {
                    Intent e = new Intent(CarActivity.this, ButtonEditorActivity.class);
                    e.putExtra("slot", slot);
                    startActivity(e);
                    return true;
                }
            });
            Ui.pressable(v);
            dock.addView(v, Ui.at(12, 14 + i * 70, 56, 56));
        }
        float carY = 14 + Prefs.SLOTS * 70;
        View ring = new View(this);
        ring.setBackground(Ui.roundStroke(0x00000000, 19, 0xE6FFFFFF, 2));
        dock.addView(ring, Ui.at(9, carY - 3, 62, 62));
        View carBtn = carButton(this, accent);
        carBtn.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View x) {
                finish();
            }
        });
        Ui.pressable(carBtn);
        dock.addView(carBtn, Ui.at(12, carY, 56, 56));
        View mark = new View(this);
        mark.setBackground(Ui.oval(0xFFFFFFFF));
        dock.addView(mark, Ui.at(37.5f, carY + 63, 5, 5));

        FrameLayout appsArea = new FrameLayout(this);
        FrameLayout apps = new FrameLayout(this);
        GradientDrawable abg = Ui.oval(0x24FFFFFF);
        abg.setStroke(Math.max(1, Ui.px(1)), 0x2EFFFFFF);
        apps.setBackground(abg);
        apps.addView(Ui.glyph(this, "apps", 0xFFFFFFFF, 50, 22), Ui.fill());
        FrameLayout.LayoutParams alp = new FrameLayout.LayoutParams(Ui.px(50), Ui.px(50),
                Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL);
        alp.bottomMargin = Ui.px(14);
        appsArea.addView(apps, alp);
        appsArea.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                startActivity(new Intent(CarActivity.this, AppDrawerActivity.class));
            }
        });
        appsArea.setOnLongClickListener(new View.OnLongClickListener() {
            @Override
            public boolean onLongClick(View v) {
                startActivity(new Intent(CarActivity.this, SettingsActivity.class));
                return true;
            }
        });
        Ui.pressable(appsArea);
        float areaTop = carY + 72;
        dock.addView(appsArea, Ui.at(0, areaTop, 80, 536 - areaTop));
    }

    /** The red car tile used in the docks. */
    static View carButton(Activity a, int accent) {
        FrameLayout b = new FrameLayout(a);
        b.setBackground(Ui.vgrad(Ui.lighten(accent, 0.18f), Ui.shade(accent, 0.72f), 16));
        b.addView(Ui.glyph(a, "car", 0xFFFFFFFF, 56, 28), Ui.fill());
        return b;
    }

    // ---------------------------------------------------------------- updates

    private void applyPhoto() {
        if (car != null) car.setPhoto(photo);
        if (chooseText != null) chooseText.setText(photo == null ? "Choose photo" : "Change photo");
        if (empty != null) empty.setVisibility(photoLoaded && photo == null ? View.VISIBLE : View.GONE);
        if (hint != null) hint.setVisibility(photo == null ? View.GONE : View.VISIBLE);
    }

    private void updateAuto() {
        if (autoBtn == null) return;
        boolean on = car != null && car.isAuto();
        GradientDrawable bg = Ui.oval(on ? Ui.alpha(accent, 0x33) : 0x1FFFFFFF);
        bg.setStroke(Math.max(1, Ui.px(on ? 2 : 1)), on ? accent : 0x29FFFFFF);
        autoBtn.setBackground(bg);
        autoGlyph.setColor(on ? 0xFFFFFFFF : 0xB3FFFFFF);
        autoText.setTextColor(on ? 0xFFFFFFFF : 0x99FFFFFF);
    }

    private void updateSub() {
        if (subText == null) return;
        Calendar cal = Calendar.getInstance();
        StringBuilder sb = new StringBuilder(DateFormat.format("EEEE, d MMMM", cal));
        Weather.Now w = Weather.current;
        if (w != null) {
            sb.append("  ·  ").append(Math.round(w.temp)).append("°C");
            if (w.label != null && w.label.length() > 0) {
                sb.append(' ').append(w.label.toLowerCase(Locale.getDefault()));
            }
            subGlyph.setName(w.glyph);
            subGlyph.setColor(0xCCFFFFFF);
        } else {
            subGlyph.setName("cloud");
            subGlyph.setColor(0x66FFFFFF);
        }
        subText.setText(sb.toString());
    }

    private void refreshWeather() {
        double lat = 52.2297, lon = 21.0122;
        try {
            if (checkSelfPermission(Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED
                    || checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED) {
                LocationManager lm = (LocationManager) getSystemService(LOCATION_SERVICE);
                Location l = null;
                if (lm != null) {
                    for (String p : lm.getProviders(true)) {
                        Location x = lm.getLastKnownLocation(p);
                        if (x != null && (l == null || x.getTime() > l.getTime())) l = x;
                    }
                }
                if (l != null) {
                    lat = l.getLatitude();
                    lon = l.getLongitude();
                }
            }
        } catch (Exception ignored) {
        }
        Weather.maybeFetch(lat, lon, weatherDone);
    }

    // ---------------------------------------------------------------- actions

    private void pick() {
        if (!CarPhoto.startPick(this, REQ_PICK)) {
            Toast.makeText(this, "This unit has no file or photo picker app.", Toast.LENGTH_LONG).show();
        }
    }

    private void photoMenu() {
        if (photo == null) {
            pick();
            return;
        }
        new AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert)
                .setTitle("Car photo")
                .setItems(new String[]{"Choose another photo", "Remove the photo"}, new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface d, int which) {
                        if (which == 0) {
                            pick();
                        } else {
                            CarPhoto.remove(CarActivity.this);
                            photo = null;
                            applyPhoto();
                        }
                    }
                })
                .setNegativeButton("Cancel", null)
                .show();
    }

    private void rename() {
        final EditText input = new EditText(this);
        input.setSingleLine(true);
        input.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_WORDS);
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
                        Prefs.setCarName(CarActivity.this, input.getText().toString());
                        if (nameText != null) nameText.setText(Prefs.carName(CarActivity.this));
                    }
                })
                .setNegativeButton("Cancel", null)
                .show();
    }

    private void openSlot(int slot) {
        String pkg = Prefs.slotPkg(this, slot);
        if (pkg == null) {
            Intent e = new Intent(this, ButtonEditorActivity.class);
            e.putExtra("slot", slot);
            startActivity(e);
            return;
        }
        if (Apps.launch(this, pkg, Prefs.slotCls(this, slot))) Prefs.setLastSlot(this, slot);
    }

    private void showVolume() {
        AudioManager am = (AudioManager) getSystemService(AUDIO_SERVICE);
        try {
            if (am != null) {
                am.adjustStreamVolume(AudioManager.STREAM_MUSIC, AudioManager.ADJUST_SAME, AudioManager.FLAG_SHOW_UI);
                return;
            }
        } catch (Exception ignored) {
        }
        tryStart(new Intent(Settings.ACTION_SOUND_SETTINGS));
    }

    private void openCamera(boolean choose) {
        String pkg = Prefs.camPkg(this);
        if (!choose && pkg.length() > 0 && Apps.launch(this, pkg, null)) return;
        AppPicker.show(this, "Which app shows your camera?", false, new AppPicker.Callback() {
            @Override
            public void onPicked(Apps.AppEntry app) {
                if (app == null) return;
                Prefs.setCamPkg(CarActivity.this, app.pkg);
                Apps.launch(CarActivity.this, app.pkg, app.cls);
            }
        });
    }

    private boolean tryStart(Intent i) {
        try {
            startActivity(i);
            return true;
        } catch (Exception e) {
            return false;
        }
    }
}
