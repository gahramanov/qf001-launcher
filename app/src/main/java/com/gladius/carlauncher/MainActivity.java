package com.gladius.carlauncher;

import android.Manifest;
import android.app.Activity;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.graphics.Color;
import android.graphics.Insets;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.RadialGradient;
import android.graphics.Shader;
import android.graphics.BitmapFactory;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.LayerDrawable;
import android.location.GnssStatus;
import android.location.Location;
import android.location.LocationListener;
import android.location.LocationManager;
import android.media.AudioManager;
import android.media.MediaDescription;
import android.media.MediaMetadata;
import android.media.session.MediaController;
import android.media.session.PlaybackState;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.provider.Settings;
import android.service.notification.NotificationListenerService;
import android.text.TextUtils;
import android.text.format.DateFormat;
import android.util.TypedValue;
import android.view.Window;
import android.view.WindowInsets;
import android.view.WindowManager;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.Calendar;
import java.util.HashSet;
import java.util.Locale;
import java.util.Set;

/** The home screen: sidebar, map card, music card and radio card. */
public class MainActivity extends Activity implements MediaHub.Listener, NotifListener.NavListener {

    private static final int REQ_LOCATION = 7;
    private static final float W = 1024f, H = 564f;

    private FrameLayout root, stage;
    private int builtW, builtH, builtRev = -1;
    /** Height of the system status bar; the map runs up behind it. */
    private int topInset, builtTop = -1;
    private int accent;

    private final SidebarButtonView[] slotViews = new SidebarButtonView[Prefs.SLOTS];
    private final View[] slotMarks = new View[Prefs.SLOTS];

    // map card
    private CarMap map;
    private boolean started, resumed;
    private TextView speedText, headingText;
    private float speedPx;
    private UpdateBanner updBanner;
    private float calcSpeed;
    private TextView clockText, dayText, dateText, tempText, condText;
    private ImageView weatherIcon;
    private int lastClockMinute = -1;
    private final Runnable weatherDone = new Runnable() {
        @Override
        public void run() {
            renderWeather();
        }
    };
    private View pill;
    private View navBox;
    private FrameLayout navIconBox;
    private ImageView navIcon;
    private TextView navTitle, navText, navEta;
    private View navEtaBox;

    // music card
    private ImageView art;
    private TextView mSource, mTitle, mArtist, mPos, mDur;
    private ProgressBarView mBar;
    private ImageView mPlay;

    // radio card
    private TextView rStatus, rTitle, rSub;

    // glass layout only
    private boolean glass;
    private TextView headingBig;
    private CompassView compassView;
    private View navExit;

    private MediaHub media;
    private MediaController music, radio;
    private String artLoading, lastArtUri;
    private Bitmap lastArtBmp;
    private final Set<String> failedArt = new HashSet<>();
    private final Runnable musicRefresh = new Runnable() {
        @Override
        public void run() {
            renderMusic();
        }
    };
    private LocationManager lm;
    private boolean locationOn;
    private Location lastLoc;
    private long lastGpsAt;
    private float lastBearing;
    private boolean bearingKnown;
    private float savedBearing = Float.NaN;
    private long bearingSavedAt;
    private Location lastKnown, prevGps, prevBearingFix;
    private GnssStatus.Callback gnssCb;
    private int satsUsed, satsSeen;
    private int ticks;
    private boolean askedFromChip;

    private final Handler h = new Handler(Looper.getMainLooper());
    private final Runnable tick = new Runnable() {
        @Override
        public void run() {
            updateProgress();
            if (++ticks % 2 == 0) {
                checkGps();
                updateClock();
            }
            if (ticks % 60 == 1) refreshWeather();
            h.postDelayed(this, 500);
        }
    };

    private final LocationListener locListener = new LocationListener() {
        @Override
        public void onLocationChanged(Location l) {
            applyLocation(l);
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

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        Ui.initFonts();
        Ui.darkWindow(this);
        Prefs.ensureDefaults(this);
        root = new FrameLayout(this);
        root.setBackground(Ui.screenBg());
        setContentView(root);
        seeThroughStatusBar();
        root.addOnLayoutChangeListener(new View.OnLayoutChangeListener() {
            @Override
            public void onLayoutChange(View v, int l, int t, int r, int bt, int ol, int ot, int oRight, int oBottom) {
                // Lay out in the same area as before (below the status bar), so nothing moves.
                final int ww = r - l - root.getPaddingLeft() - root.getPaddingRight();
                final int hh = bt - t - root.getPaddingTop() - root.getPaddingBottom();
                if (ww > 0 && hh > 0 && (ww != builtW || hh != builtH || topInset != builtTop)) {
                    builtW = ww;
                    builtH = hh;
                    builtTop = topInset;
                    root.post(new Runnable() {
                        @Override
                        public void run() {
                            build();
                        }
                    });
                }
            }
        });
        media = new MediaHub(this, this);
        if (Prefs.hasLastBearing(this)) {
            // Face the way the car was last driving until it moves again.
            lastBearing = Prefs.lastBearing(this);
            savedBearing = lastBearing;
            bearingKnown = true;
        }
        lm = (LocationManager) getSystemService(LOCATION_SERVICE);
        if (!hasLocationPermission()) {
            requestPermissions(new String[]{Manifest.permission.ACCESS_FINE_LOCATION,
                    Manifest.permission.ACCESS_COARSE_LOCATION}, REQ_LOCATION);
        }
    }

    @Override
    protected void onStart() {
        super.onStart();
        started = true;
        if (map != null) map.onStart();
    }

    @Override
    protected void onStop() {
        super.onStop();
        started = false;
        if (map != null) map.onStop();
    }

    @Override
    protected void onDestroy() {
        if (map != null) map.onDestroy();
        map = null;
        super.onDestroy();
    }

    @Override
    public void onLowMemory() {
        super.onLowMemory();
        if (map != null) map.onLowMemory();
    }

    @Override
    protected void onResume() {
        super.onResume();
        resumed = true;
        if (map != null) map.onResume();
        if (builtW > 0 && Prefs.rev(this) != builtRev) build();
        NotifListener.addListener(this);
        NotifListener.setConnectedHook(new Runnable() {
            @Override
            public void run() {
                media.restart();
            }
        });
        if (NotifListener.isEnabled(this) && NotifListener.instance == null) {
            try {
                NotificationListenerService.requestRebind(NotifListener.component(this));
            } catch (Exception ignored) {
            }
        }
        onNav(NotifListener.current);
        NotifListener.setMediaHook(musicRefresh);
        media.start();
        startLocation();
        h.removeCallbacks(tick);
        h.post(tick);
        updateMarks();
        if (updBanner != null) updBanner.attach();
        Updater.maybeAutoCheck(this);
    }

    @Override
    protected void onPause() {
        super.onPause();
        resumed = false;
        if (updBanner != null) updBanner.detach();
        if (map != null) map.onPause();
        NotifListener.removeListener(this);
        NotifListener.setConnectedHook(null);
        NotifListener.setMediaHook(null);
        media.stop();
        stopLocation();
        h.removeCallbacks(tick);
        saveBearing(true);
    }

    @Override
    public void onBackPressed() {
        // Home screen: nothing to go back to.
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        // Home pressed while already home: nothing to do.
    }

    @Override
    public void onRequestPermissionsResult(int code, String[] perms, int[] res) {
        super.onRequestPermissionsResult(code, perms, res);
        if (code == REQ_LOCATION) {
            startLocation();
            registerGnss();
            showNoFix();
            if (askedFromChip && !hasFineLocation()) Apps.openAppInfo(this, getPackageName());
            askedFromChip = false;
        }
    }

    // ------------------------------------------------------------------ build

    private void build() {
        if (builtW <= 0 || builtH <= 0) return;
        Ui.s = Math.min(builtW / W, builtH / H);
        accent = Prefs.accent(this);
        builtRev = Prefs.rev(this);
        if (map != null) {
            if (resumed) map.onPause();
            if (started) map.onStop();
            map.onDestroy();
            map = null;
        }
        if (updBanner != null) {
            updBanner.detach();
            updBanner = null;
        }
        root.removeAllViews();
        stage = new FrameLayout(this);
        stage.setClipChildren(false);
        stage.setClipToPadding(false);
        root.addView(stage, new FrameLayout.LayoutParams(Ui.px(W), Ui.px(H), Gravity.CENTER));
        glass = Prefs.LAYOUT_GLASS.equals(Prefs.layout(this));
        headingBig = null;
        compassView = null;
        navExit = null;
        if (glass) {
            buildGlass();
        } else {
            buildSidebar();
            buildMap();
            buildMusic();
            buildRadio();
        }
        if (updBanner != null && resumed) updBanner.attach();
        onNav(NotifListener.current);
        renderMusic();
        renderRadio();
        if (lastLoc != null) {
            applyLocation(lastLoc);
        } else if (lastKnown != null) {
            map.setLocation(lastKnown.getLatitude(), lastKnown.getLongitude(), lastBearing, bearingKnown);
        }
        checkGps();
    }


    /** The clean vector map, or the simple tile map if that style is chosen or MapLibre fails. */
    private CarMap createMap() {
        CarMap m = null;
        if (TileMapView.STYLE_VECTOR.equals(Prefs.mapStyle(this))) {
            try {
                m = new VectorMapView(this);
            } catch (Throwable t) {
                m = null;
            }
        }
        if (m == null) m = new TileMapView(this);
        m.setAccent(accent);
        return m;
    }

    private void startMap() {
        if (started) map.onStart();
        if (resumed) map.onResume();
    }

    /** Time, date and weather, shown where the next-turn card goes while not navigating. */
    private LinearLayout infoRow() {
        LinearLayout r = Ui.row(this);
        Ui.pad(r, 20, 12, 22, 12);
        clockText = Ui.text(this, 34, 0xFFFFFFFF, Ui.bold);
        r.addView(clockText);
        LinearLayout dc = Ui.col(this);
        dayText = Ui.text(this, 13, 0xFFFFFFFF, Ui.semibold);
        dateText = Ui.text(this, 13, 0xB3FFFFFF, Ui.regular);
        dc.addView(dayText);
        dc.addView(dateText, Ui.margins(Ui.ll(Ui.WRAP, Ui.WRAP), 0, 3, 0, 0));
        r.addView(dc, Ui.margins(Ui.ll(Ui.WRAP, Ui.WRAP), 14, 0, 0, 0));
        View d = new View(this);
        d.setBackgroundColor(0x26FFFFFF);
        r.addView(d, Ui.margins(Ui.ll(1, 36), 18, 0, 18, 0));
        weatherIcon = new ImageView(this);
        weatherIcon.setImageDrawable(new GlyphDrawable("cloud", 0x99FFFFFF));
        r.addView(weatherIcon, Ui.ll(30, 30));
        LinearLayout wc = Ui.col(this);
        tempText = Ui.text(this, 22, 0xFFFFFFFF, Ui.bold);
        condText = Ui.text(this, 12, 0xB3FFFFFF, Ui.regular);
        wc.addView(tempText);
        wc.addView(condText, Ui.margins(Ui.ll(Ui.WRAP, Ui.WRAP), 0, 2, 0, 0));
        r.addView(wc, Ui.margins(Ui.ll(Ui.WRAP, Ui.WRAP), 10, 0, 0, 0));
        lastClockMinute = -1;
        updateClock();
        renderWeather();
        return r;
    }

    private void updateClock() {
        if (clockText == null) return;
        Calendar cal = Calendar.getInstance();
        int m = cal.get(Calendar.HOUR_OF_DAY) * 60 + cal.get(Calendar.MINUTE);
        if (m == lastClockMinute) return;
        lastClockMinute = m;
        clockText.setText(DateFormat.format(DateFormat.is24HourFormat(this) ? "HH:mm" : "h:mm", cal));
        dayText.setText(DateFormat.format("EEEE", cal));
        dateText.setText(DateFormat.format("d MMMM", cal));
    }

    private void renderWeather() {
        if (tempText == null) return;
        Weather.Now w = Weather.current;
        GlyphDrawable g = (GlyphDrawable) weatherIcon.getDrawable();
        if (w == null) {
            tempText.setText("--");
            condText.setText("Weather");
            g.setName("cloud");
            g.setColor(0x99FFFFFF);
            return;
        }
        tempText.setText(Math.round(w.temp) + "°");
        condText.setText(w.label);
        g.setName(w.glyph);
        g.setColor(0xFFFFFFFF);
    }

    /** Asks for fresh weather for where the car is (or was last), at most every 20 minutes. */
    private void refreshWeather() {
        Location l = lastLoc != null ? lastLoc : lastKnown;
        double lat = l != null ? l.getLatitude() : 52.2297, lon = l != null ? l.getLongitude() : 21.0122;
        Weather.maybeFetch(lat, lon, weatherDone);
    }

    /**
     * Makes the status bar see-through. The window then reaches up behind it, so the
     * root gets the bars' height as padding: the widgets keep exactly their old places.
     */
    private void seeThroughStatusBar() {
        Window w = getWindow();
        w.clearFlags(WindowManager.LayoutParams.FLAG_TRANSLUCENT_STATUS);
        w.addFlags(WindowManager.LayoutParams.FLAG_DRAWS_SYSTEM_BAR_BACKGROUNDS);
        w.setStatusBarColor(Color.TRANSPARENT);
        if (Build.VERSION.SDK_INT >= 30) {
            w.setDecorFitsSystemWindows(false);
        } else {
            w.getDecorView().setSystemUiVisibility(View.SYSTEM_UI_FLAG_LAYOUT_STABLE
                    | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN | View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION);
        }
        root.setClipChildren(false);
        root.setClipToPadding(false);
        root.setOnApplyWindowInsetsListener(new View.OnApplyWindowInsetsListener() {
            @Override
            public WindowInsets onApplyWindowInsets(View v, WindowInsets in) {
                int l, t, r, b;
                if (Build.VERSION.SDK_INT >= 30) {
                    Insets bars = in.getInsets(WindowInsets.Type.systemBars() | WindowInsets.Type.displayCutout());
                    l = bars.left;
                    t = bars.top;
                    r = bars.right;
                    b = bars.bottom;
                } else {
                    l = in.getSystemWindowInsetLeft();
                    t = in.getSystemWindowInsetTop();
                    r = in.getSystemWindowInsetRight();
                    b = in.getSystemWindowInsetBottom();
                }
                topInset = t;
                if (root.getPaddingLeft() != l || root.getPaddingTop() != t
                        || root.getPaddingRight() != r || root.getPaddingBottom() != b) {
                    root.setPadding(l, t, r, b);
                }
                return in;
            }
        });
        root.requestApplyInsets();
    }

    /** Pixels between the top of the screen and the top of the stage (status bar plus any gap). */
    private int aboveStage() {
        return root.getPaddingTop() + Math.max(0, (builtH - Ui.px(H)) / 2);
    }

    // ------------------------------------------------------------ glass layout

    private void buildGlass() {
        map = createMap();
        // The map also fills the see-through status bar above the stage. The car stays
        // at the same spot on screen as before.
        int above = aboveStage();
        int mapH = Ui.px(H) + above;
        map.setAnchor(400f / W, (above + Ui.px(H) * 0.62f) / mapH);
        FrameLayout.LayoutParams mlp = Ui.at(0, 0, W, H);
        mlp.topMargin = -above;
        mlp.height = mapH;
        stage.addView(map.view(), mlp);
        map.setOnMapClick(new Runnable() {
            @Override
            public void run() {
                openCardApp(Prefs.navPkg(MainActivity.this));
            }
        });
        startMap();
        FrameLayout.LayoutParams slp = Ui.at(0, 0, W, H);
        slp.topMargin = -above;
        slp.height = mapH;
        stage.addView(shadeView(), slp);
        if (above > 0) {
            // A light dark fade under the status bar icons, so they stay readable on the map.
            View scrim = new View(this);
            scrim.setBackground(new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,
                    new int[]{0x8C000000, 0x33000000, 0x00000000}));
            FrameLayout.LayoutParams sc = new FrameLayout.LayoutParams(Ui.px(W), above + Ui.px(18));
            sc.gravity = Gravity.TOP | Gravity.LEFT;
            sc.topMargin = -above;
            stage.addView(scrim, sc);
        }
        buildGlassDock();
        buildGlassNav();
        buildGlassMusic();
        buildGlassRadio();
        buildGlassCompass();
        // New build found: Update button, then download progress.
        updBanner = new UpdateBanner(this, map, accent);
        stage.addView(updBanner.root, Ui.at(108, 126, 430, 66));
    }

    /** Soft coloured light over the map, so the glass panels have something to catch. */
    private View shadeView() {
        return new View(this) {
            private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);

            private void glow(Canvas c, float x, float y, float r, int color) {
                p.setShader(new RadialGradient(x, y, r, color, 0x00000000, Shader.TileMode.CLAMP));
                c.drawCircle(x, y, r, p);
            }

            @Override
            protected void onDraw(Canvas c) {
                float w = getWidth(), h = getHeight();
                glow(c, w * 0.88f, h * 0.32f, w * 0.42f, 0x475E5CE6);
                glow(c, w * 0.80f, h * 0.92f, w * 0.36f, Ui.alpha(accent, 0x33));
                glow(c, w * 0.10f, h * 0.60f, w * 0.30f, 0x290A84FF);
                p.setShader(new LinearGradient(0, 0, w, 0, new int[]{0x59000000, 0x00000000, 0x00000000, 0x59000000},
                        new float[]{0f, 0.22f, 0.62f, 1f}, Shader.TileMode.CLAMP));
                c.drawRect(0, 0, w, h, p);
                p.setShader(null);
            }
        };
    }

    private void buildGlassDock() {
        GlassPanel dock = new GlassPanel(this, map, 30);
        stage.addView(dock, Ui.at(14, 14, 80, 536));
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
                    editSlot(slot);
                    return true;
                }
            });
            Ui.pressable(v);
            dock.addView(v, Ui.at(12, 14 + i * 70, 56, 56));
            slotViews[i] = v;
            View mark = new View(this);
            mark.setBackground(Ui.oval(0xFFFFFFFF));
            dock.addView(mark, Ui.at(37.5f, 14 + i * 70 + 60, 5, 5));
            slotMarks[i] = mark;
        }
        updateMarks();
        // The whole empty lower part of the dock is the app grid button,
        // so a slightly missed tap never falls through to the map.
        FrameLayout appsArea = new FrameLayout(this);
        FrameLayout apps = new FrameLayout(this);
        GradientDrawable ab = Ui.oval(0x24FFFFFF);
        ab.setStroke(Math.max(1, Ui.px(1)), 0x2EFFFFFF);
        apps.setBackground(ab);
        apps.addView(Ui.glyph(this, "apps", 0xFFFFFFFF, 50, 22), Ui.fill());
        FrameLayout.LayoutParams alp = new FrameLayout.LayoutParams(Ui.px(50), Ui.px(50),
                Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL);
        alp.bottomMargin = Ui.px(14);
        appsArea.addView(apps, alp);
        appsArea.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                startActivity(new Intent(MainActivity.this, AppDrawerActivity.class));
                overridePendingTransition(android.R.anim.fade_in, android.R.anim.fade_out);
            }
        });
        appsArea.setOnLongClickListener(new View.OnLongClickListener() {
            @Override
            public boolean onLongClick(View v) {
                startActivity(new Intent(MainActivity.this, SettingsActivity.class));
                return true;
            }
        });
        Ui.pressable(appsArea);
        float areaTop = 14 + Prefs.SLOTS * 70;
        dock.addView(appsArea, Ui.at(0, areaTop, 80, 536 - areaTop));
    }

    private void buildGlassNav() {
        // Time, date and weather, shown while not navigating
        GlassPanel pl = new GlassPanel(this, map, 26);
        pl.addView(infoRow(), new FrameLayout.LayoutParams(Ui.WRAP, Ui.WRAP));
        stage.addView(pl, Ui.at(108, 14, Ui.WRAP, Ui.WRAP));
        pill = pl;

        // Next turn
        GlassPanel nb = new GlassPanel(this, map, 28);
        LinearLayout row = Ui.row(this);
        Ui.pad(row, 17, 0, 18, 0);
        navIconBox = new FrameLayout(this);
        navIconBox.setBackground(Ui.vgrad(0xFF34C759, 0xFF1F9E45, 20));
        navIcon = new ImageView(this);
        navIcon.setScaleType(ImageView.ScaleType.FIT_CENTER);
        Ui.pad(navIcon, 10, 10, 10, 10);
        navIconBox.addView(navIcon, Ui.fill());
        row.addView(navIconBox, Ui.ll(66, 66));
        LinearLayout tc = Ui.col(this);
        navTitle = Ui.text(this, 32, 0xFFFFFFFF, Ui.bold);
        navText = Ui.text(this, 16, 0xD9FFFFFF, Ui.medium);
        tc.addView(navTitle);
        tc.addView(navText, Ui.margins(Ui.ll(Ui.WRAP, Ui.WRAP), 0, 6, 0, 0));
        row.addView(tc, Ui.margins(Ui.ll(0, Ui.WRAP, 1), 16, 0, 0, 0));
        nb.addView(row, Ui.fill());
        nb.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                NotifListener.NavInfo n = NotifListener.current;
                openCardApp(n != null ? n.pkg : Prefs.navPkg(MainActivity.this));
            }
        });
        stage.addView(nb, Ui.at(108, 14, 430, 100));
        navBox = nb;

        // Arrival / time / distance, with the navigation app's own exit button
        GlassPanel eta = new GlassPanel(this, map, 26);
        LinearLayout er = Ui.row(this);
        Ui.pad(er, 22, 0, 9, 0);
        navEta = Ui.text(this, 17, 0xFFFFFFFF, Ui.semibold);
        navEta.setMaxWidth(Ui.px(360));
        er.addView(navEta, Ui.margins(Ui.ll(Ui.WRAP, Ui.WRAP), 0, 0, 14, 0));
        FrameLayout exit = new FrameLayout(this);
        exit.setBackground(Ui.oval(accent));
        exit.addView(Ui.glyph(this, "x", 0xFFFFFFFF, 34, 14), Ui.fill());
        exit.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                NotifListener.NavInfo n = NotifListener.current;
                if (n == null || n.exit == null) return;
                try {
                    n.exit.send();
                } catch (Exception ignored) {
                }
            }
        });
        Ui.pressable(exit);
        er.addView(exit, Ui.ll(34, 34));
        eta.addView(er, new FrameLayout.LayoutParams(Ui.WRAP, Ui.MATCH));
        stage.addView(eta, Ui.at(196, 494, Ui.WRAP, 52));
        navEtaBox = eta;
        navExit = exit;

        // Speed
        GlassPanel sp = new GlassPanel(this, map, 41);
        LinearLayout sc = Ui.col(this);
        sc.setGravity(Gravity.CENTER);
        speedText = Ui.text(this, 32, 0xFFFFFFFF, Ui.bold);
        speedText.setGravity(Gravity.CENTER);
        speedText.setEllipsize(null);
        speedPx = speedText.getTextSize();
        speedText.setText("--");
        TextView unit = Ui.text(this, 10, 0xB3FFFFFF, Ui.bold);
        unit.setLetterSpacing(0.1f);
        unit.setText("KM/H");
        // The number gets the full width of the circle, not just the width of "KM/H".
        sc.addView(speedText, Ui.ll(Ui.MATCH, Ui.WRAP));
        sc.addView(unit, Ui.margins(Ui.ll(Ui.WRAP, Ui.WRAP), 0, 2, 0, 0));
        sp.addView(sc, new FrameLayout.LayoutParams(Ui.MATCH, Ui.WRAP, Gravity.CENTER));
        sp.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                onChipClick();
            }
        });
        stage.addView(sp, Ui.at(108, 464, 82, 82));
    }

    private void buildGlassMusic() {
        GlassPanel card = new GlassPanel(this, map, 28);
        stage.addView(card, Ui.at(700, 14, 310, 270));
        LinearLayout col = Ui.col(this);
        Ui.pad(col, 18, 18, 18, 14);
        card.addView(col, Ui.fill());

        LinearLayout top = Ui.row(this);
        art = new ImageView(this);
        art.setBackground(ambientRed(20, 104));
        art.setClipToOutline(true);
        top.addView(art, Ui.ll(104, 104));
        LinearLayout tc = Ui.col(this);
        mSource = Ui.text(this, 11, accent, Ui.bold);
        mSource.setLetterSpacing(0.04f);
        mTitle = Ui.text(this, 22, 0xFFFFFFFF, Ui.bold);
        mArtist = Ui.text(this, 14, 0xB8FFFFFF, Ui.regular);
        tc.addView(mSource);
        tc.addView(mTitle, Ui.margins(Ui.ll(Ui.MATCH, Ui.WRAP), 0, 7, 0, 0));
        tc.addView(mArtist, Ui.margins(Ui.ll(Ui.MATCH, Ui.WRAP), 0, 4, 0, 0));
        top.addView(tc, Ui.margins(Ui.ll(0, Ui.WRAP, 1), 14, 0, 0, 0));
        top.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                if (!NotifListener.isEnabled(MainActivity.this)) {
                    SettingsActivity.openNotificationAccess(MainActivity.this);
                    return;
                }
                openCardApp(music != null ? music.getPackageName() : Prefs.musicPkg(MainActivity.this));
            }
        });
        col.addView(top, Ui.ll(Ui.MATCH, Ui.WRAP));
        col.addView(Ui.spacer(this), Ui.ll(Ui.MATCH, 0, 1));

        mBar = new ProgressBarView(this, 0xFFFFFFFF, false);
        col.addView(mBar, Ui.ll(Ui.MATCH, 14));
        LinearLayout times = Ui.row(this);
        mPos = Ui.text(this, 11.5f, 0x99FFFFFF, Ui.semibold);
        mDur = Ui.text(this, 11.5f, 0x99FFFFFF, Ui.semibold);
        times.addView(mPos);
        times.addView(Ui.spacer(this), Ui.ll(0, 1, 1));
        times.addView(mDur);
        col.addView(times, Ui.margins(Ui.ll(Ui.MATCH, Ui.WRAP), 0, 4, 0, 0));
        col.addView(Ui.spacer(this), Ui.ll(Ui.MATCH, 0, 1));

        LinearLayout ctl = Ui.row(this);
        ImageView prev = Ui.glyph(this, "prev", 0xFFFFFFFF, 52, 26);
        ImageView next = Ui.glyph(this, "next", 0xFFFFFFFF, 52, 26);
        FrameLayout play = new FrameLayout(this);
        play.setBackground(Ui.oval(0xFFFFFFFF));
        mPlay = Ui.glyph(this, "play", 0xFF111111, 56, 24);
        play.addView(mPlay, Ui.fill());
        ctl.addView(Ui.spacer(this), Ui.ll(0, 1, 1));
        ctl.addView(prev, Ui.ll(52, 52));
        ctl.addView(Ui.spacer(this), Ui.ll(0, 1, 1));
        ctl.addView(play, Ui.ll(56, 56));
        ctl.addView(Ui.spacer(this), Ui.ll(0, 1, 1));
        ctl.addView(next, Ui.ll(52, 52));
        ctl.addView(Ui.spacer(this), Ui.ll(0, 1, 1));
        col.addView(ctl, Ui.ll(Ui.MATCH, Ui.WRAP));
        Ui.pressable(prev);
        Ui.pressable(play);
        Ui.pressable(next);
        prev.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                if (music != null) music.getTransportControls().skipToPrevious();
                else mediaKey(KeyEvent.KEYCODE_MEDIA_PREVIOUS);
            }
        });
        next.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                if (music != null) music.getTransportControls().skipToNext();
                else mediaKey(KeyEvent.KEYCODE_MEDIA_NEXT);
            }
        });
        play.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                togglePlay();
            }
        });
    }

    private void buildGlassRadio() {
        GlassPanel card = new GlassPanel(this, map, 28);
        stage.addView(card, Ui.at(700, 296, 149, 254));
        LinearLayout col = Ui.col(this);
        Ui.pad(col, 16, 16, 16, 16);
        card.addView(col, Ui.fill());
        rTitle = Ui.text(this, 30, 0xFFFFFFFF, Ui.bold);
        rSub = Ui.text(this, 12.5f, 0xB3FFFFFF, Ui.regular);
        rSub.setSingleLine(false);
        rSub.setMaxLines(2);
        rStatus = Ui.text(this, 11, 0x99FFFFFF, Ui.semibold);
        col.addView(rTitle, Ui.margins(Ui.ll(Ui.MATCH, Ui.WRAP), 0, 4, 0, 0));
        col.addView(rSub, Ui.margins(Ui.ll(Ui.MATCH, Ui.WRAP), 0, 6, 0, 0));
        col.addView(Ui.spacer(this), Ui.ll(Ui.MATCH, 0, 1));
        LinearLayout btns = Ui.row(this);
        View prev = glassButton("prev");
        View next = glassButton("next");
        btns.addView(prev, Ui.margins(Ui.ll(0, 48, 1), 0, 0, 4, 0));
        btns.addView(next, Ui.margins(Ui.ll(0, 48, 1), 4, 0, 0, 0));
        col.addView(btns, Ui.ll(Ui.MATCH, Ui.WRAP));
        prev.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                if (radio != null) radio.getTransportControls().skipToPrevious();
                else openRadio();
            }
        });
        next.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                if (radio != null) radio.getTransportControls().skipToNext();
                else openRadio();
            }
        });
        card.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                openRadio();
            }
        });
    }

    private void buildGlassCompass() {
        GlassPanel card = new GlassPanel(this, map, 28);
        stage.addView(card, Ui.at(861, 296, 149, 254));
        LinearLayout col = Ui.col(this);
        col.setGravity(Gravity.CENTER);
        Ui.pad(col, 16, 14, 16, 14);
        card.addView(col, Ui.fill());
        compassView = new CompassView(this, accent);
        col.addView(compassView, Ui.ll(96, 96));
        headingBig = Ui.text(this, 24, 0xFFFFFFFF, Ui.bold);
        headingBig.setGravity(Gravity.CENTER);
        headingText = Ui.text(this, 12, 0xB3FFFFFF, Ui.semibold);
        headingText.setGravity(Gravity.CENTER);
        headingText.setSingleLine(false);
        headingText.setMaxLines(2);
        col.addView(headingBig, Ui.margins(Ui.ll(Ui.MATCH, Ui.WRAP), 0, 8, 0, 0));
        col.addView(headingText, Ui.margins(Ui.ll(Ui.MATCH, Ui.WRAP), 0, 5, 0, 0));
        card.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                onChipClick();
            }
        });
    }

    private View glassButton(String glyph) {
        FrameLayout b = new FrameLayout(this);
        b.setBackground(Ui.roundStroke(0x24FFFFFF, 16, 0x1FFFFFFF, 1));
        b.addView(Ui.glyph(this, glyph, 0xFFFFFFFF, 48, 18), Ui.fill());
        Ui.pressable(b);
        return b;
    }

    // ------------------------------------------------------------ cards layout

    private void buildSidebar() {
        View bg = new View(this);
        bg.setBackground(new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,
                new int[]{0xFF121419, 0xFF0D0E12}));
        stage.addView(bg, Ui.at(0, 0, 96, H));
        View line = new View(this);
        line.setBackgroundColor(0x10FFFFFF);
        stage.addView(line, Ui.at(95, 0, 1, H));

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
                    editSlot(slot);
                    return true;
                }
            });
            Ui.pressable(v);
            stage.addView(v, Ui.at(16, 14 + i * 78, 64, 64));
            slotViews[i] = v;

            View mark = new View(this);
            mark.setBackground(Ui.round(0xFFFFFFFF, 3));
            stage.addView(mark, Ui.at(3, 14 + i * 78 + 22, 5, 20));
            slotMarks[i] = mark;
        }
        updateMarks();

        FrameLayout apps = new FrameLayout(this);
        GradientDrawable ab = Ui.oval(0xFF1F2228);
        ab.setStroke(Math.max(1, Ui.px(1)), 0x14FFFFFF);
        apps.setBackground(ab);
        apps.addView(Ui.glyph(this, "apps", 0xFFE6E6EA, 60, 26), Ui.fill());
        apps.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                startActivity(new Intent(MainActivity.this, AppDrawerActivity.class));
                overridePendingTransition(android.R.anim.fade_in, android.R.anim.fade_out);
            }
        });
        apps.setOnLongClickListener(new View.OnLongClickListener() {
            @Override
            public boolean onLongClick(View v) {
                startActivity(new Intent(MainActivity.this, SettingsActivity.class));
                return true;
            }
        });
        Ui.pressable(apps);
        stage.addView(apps, Ui.at(18, H - 16 - 60, 60, 60));
    }

    private void updateMarks() {
        int last = Prefs.lastSlot(this);
        for (int i = 0; i < Prefs.SLOTS; i++) {
            if (slotMarks[i] != null) slotMarks[i].setVisibility(i == last ? View.VISIBLE : View.INVISIBLE);
        }
    }

    private void buildMap() {
        FrameLayout card = new FrameLayout(this);
        card.setBackground(Ui.card());
        card.setClipToOutline(true);
        stage.addView(card, Ui.at(108, 12, 540, 540));

        map = createMap();
        card.addView(map.view(), Ui.fill());
        map.setOnMapClick(new Runnable() {
            @Override
            public void run() {
                openCardApp(Prefs.navPkg(MainActivity.this));
            }
        });
        startMap();

        // Time, date and weather, shown when not navigating
        LinearLayout pl = infoRow();
        pl.setBackground(Ui.roundStroke(0xD90E0F13, 22, 0x14FFFFFF, 1));
        pl.setClickable(true);
        card.addView(pl, Ui.at(16, 16, Ui.WRAP, Ui.WRAP));
        updBanner = new UpdateBanner(this, map, accent);
        card.addView(updBanner.root, Ui.at(16, 124, 430, 66));
        pill = pl;

        // Next-turn card, filled from the navigation app's notification
        LinearLayout nbx = Ui.row(this);
        navBox = nbx;
        nbx.setBackground(Ui.roundStroke(0xEB0E0F13, 16, 0x14FFFFFF, 1));
        Ui.pad(nbx, 14, 14, 16, 14);
        navIconBox = new FrameLayout(this);
        navIconBox.setBackground(Ui.round(accent, 14));
        navIcon = new ImageView(this);
        navIcon.setScaleType(ImageView.ScaleType.FIT_CENTER);
        Ui.pad(navIcon, 9, 9, 9, 9);
        navIconBox.addView(navIcon, Ui.fill());
        nbx.addView(navIconBox, Ui.ll(60, 60));
        LinearLayout tc = Ui.col(this);
        navTitle = Ui.text(this, 28, 0xFFFFFFFF, Ui.semibold);
        navText = Ui.text(this, 15, 0xFFD0D0D5, Ui.medium);
        tc.addView(navTitle);
        tc.addView(navText, Ui.margins(Ui.ll(Ui.WRAP, Ui.WRAP), 0, 6, 0, 0));
        nbx.addView(tc, Ui.margins(Ui.ll(0, Ui.WRAP, 1), 14, 0, 8, 0));
        View div = new View(this);
        div.setBackgroundColor(0x1AFFFFFF);
        nbx.addView(div, Ui.ll(1, 40));
        navEta = Ui.text(this, 14, 0xFFC8C8CE, Ui.semibold);
        navEta.setSingleLine(false);
        navEta.setMaxLines(2);
        navEta.setGravity(Gravity.RIGHT);
        navEta.setMaxWidth(Ui.px(130));
        nbx.addView(navEta, Ui.margins(Ui.ll(Ui.WRAP, Ui.WRAP), 12, 0, 0, 0));
        navEtaBox = div;
        nbx.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                NotifListener.NavInfo n = NotifListener.current;
                openCardApp(n != null ? n.pkg : Prefs.navPkg(MainActivity.this));
            }
        });
        card.addView(nbx, Ui.at(14, 14, 512, Ui.WRAP));

        // Speed badge
        FrameLayout badge = new FrameLayout(this);
        GradientDrawable bb = Ui.oval(0xE60A0B0E);
        bb.setStroke(Ui.px(3), accent);
        badge.setBackground(bb);
        LinearLayout bc = Ui.col(this);
        bc.setGravity(Gravity.CENTER);
        speedText = Ui.text(this, 34, 0xFFFFFFFF, Ui.medium);
        speedText.setGravity(Gravity.CENTER);
        speedText.setEllipsize(null);
        speedPx = speedText.getTextSize();
        speedText.setText("--");
        TextView unit = Ui.text(this, 10, 0xFFA5A5AB, Ui.semibold);
        unit.setLetterSpacing(0.1f);
        unit.setText("KM/H");
        bc.addView(speedText, Ui.ll(Ui.MATCH, Ui.WRAP));
        bc.addView(unit, Ui.margins(Ui.ll(Ui.WRAP, Ui.WRAP), 0, 3, 0, 0));
        badge.addView(bc, new FrameLayout.LayoutParams(Ui.MATCH, Ui.WRAP, Gravity.CENTER));
        card.addView(badge, Ui.at(16, 540 - 16 - 88, 88, 88));

        // Heading / altitude chip
        LinearLayout chip = Ui.row(this);
        chip.setBackground(Ui.roundStroke(0xD90A0B0E, 13, 0x14FFFFFF, 1));
        Ui.pad(chip, 12, 9, 13, 9);
        chip.addView(Ui.glyph(this, "gps", 0xFFD9D9DD, 16, 15), Ui.ll(16, 16));
        headingText = Ui.text(this, 13, 0xFFD9D9DD, Ui.semibold);
        chip.addView(headingText, Ui.margins(Ui.ll(Ui.WRAP, Ui.WRAP), 7, 0, 0, 0));
        FrameLayout.LayoutParams clp = new FrameLayout.LayoutParams(Ui.WRAP, Ui.WRAP, Gravity.BOTTOM | Gravity.RIGHT);
        clp.rightMargin = Ui.px(14);
        clp.bottomMargin = Ui.px(18);
        chip.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                onChipClick();
            }
        });
        card.addView(chip, clp);
    }

    private void buildMusic() {
        FrameLayout card = new FrameLayout(this);
        card.setBackground(Ui.card());
        stage.addView(card, Ui.at(660, 12, 352, 300));
        LinearLayout col = Ui.col(this);
        Ui.pad(col, 20, 20, 20, 16);
        card.addView(col, Ui.fill());

        LinearLayout top = Ui.row(this);
        art = new ImageView(this);
        art.setClipToOutline(true);
        art.setBackground(ambientRed(14, 112));
        top.addView(art, Ui.ll(112, 112));
        LinearLayout tc = Ui.col(this);
        mSource = Ui.text(this, 10.5f, accent, Ui.bold);
        mSource.setLetterSpacing(0.15f);
        mTitle = Ui.text(this, 22, 0xFFFFFFFF, Ui.semibold);
        mArtist = Ui.text(this, 14, Ui.TEXT_DIM, Ui.regular);
        tc.addView(mSource);
        tc.addView(mTitle, Ui.margins(Ui.ll(Ui.MATCH, Ui.WRAP), 0, 8, 0, 0));
        tc.addView(mArtist, Ui.margins(Ui.ll(Ui.MATCH, Ui.WRAP), 0, 5, 0, 0));
        top.addView(tc, Ui.margins(Ui.ll(0, Ui.WRAP, 1), 16, 0, 0, 0));
        top.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                if (!NotifListener.isEnabled(MainActivity.this)) {
                    SettingsActivity.openNotificationAccess(MainActivity.this);
                    return;
                }
                openCardApp(music != null ? music.getPackageName() : Prefs.musicPkg(MainActivity.this));
            }
        });
        col.addView(top, Ui.ll(Ui.MATCH, Ui.WRAP));

        col.addView(Ui.spacer(this), Ui.ll(Ui.MATCH, 0, 1));
        mBar = new ProgressBarView(this, accent);
        col.addView(mBar, Ui.ll(Ui.MATCH, 14));
        LinearLayout times = Ui.row(this);
        mPos = Ui.text(this, 12, Ui.TEXT_FAINT, Ui.regular);
        mDur = Ui.text(this, 12, Ui.TEXT_FAINT, Ui.regular);
        times.addView(mPos);
        times.addView(Ui.spacer(this), Ui.ll(0, 1, 1));
        times.addView(mDur);
        col.addView(times, Ui.margins(Ui.ll(Ui.MATCH, Ui.WRAP), 0, 5, 0, 0));
        col.addView(Ui.spacer(this), Ui.ll(Ui.MATCH, 0, 1));

        LinearLayout ctl = Ui.row(this);
        ctl.setGravity(Gravity.CENTER);
        ImageView prev = Ui.glyph(this, "prev", 0xFFECECEF, 52, 24);
        ImageView next = Ui.glyph(this, "next", 0xFFECECEF, 52, 24);
        FrameLayout play = new FrameLayout(this);
        play.setBackground(Ui.oval(0xFFFFFFFF));
        mPlay = Ui.glyph(this, "play", 0xFF111111, 54, 22);
        play.addView(mPlay, Ui.fill());
        ctl.addView(prev, Ui.ll(52, 52));
        ctl.addView(play, Ui.margins(Ui.ll(54, 54), 30, 0, 30, 0));
        ctl.addView(next, Ui.ll(52, 52));
        col.addView(ctl, Ui.ll(Ui.MATCH, Ui.WRAP));
        Ui.pressable(prev);
        Ui.pressable(play);
        Ui.pressable(next);
        prev.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                if (music != null) music.getTransportControls().skipToPrevious();
                else mediaKey(KeyEvent.KEYCODE_MEDIA_PREVIOUS);
            }
        });
        next.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                if (music != null) music.getTransportControls().skipToNext();
                else mediaKey(KeyEvent.KEYCODE_MEDIA_NEXT);
            }
        });
        play.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                togglePlay();
            }
        });
    }

    private void buildRadio() {
        FrameLayout card = new FrameLayout(this);
        card.setBackground(Ui.card());
        stage.addView(card, Ui.at(660, 324, 352, 228));
        LinearLayout col = Ui.col(this);
        Ui.pad(col, 20, 18, 20, 18);
        card.addView(col, Ui.fill());

        LinearLayout head = Ui.row(this);
        head.addView(Ui.glyph(this, "radio", accent, 16, 15), Ui.ll(16, 16));
        TextView lab = Ui.text(this, 10.5f, accent, Ui.bold);
        lab.setLetterSpacing(0.15f);
        lab.setText("RADIO");
        head.addView(lab, Ui.margins(Ui.ll(Ui.WRAP, Ui.WRAP), 7, 0, 0, 0));
        head.addView(Ui.spacer(this), Ui.ll(0, 1, 1));
        rStatus = Ui.text(this, 12, Ui.TEXT_FAINT, Ui.semibold);
        head.addView(rStatus);
        col.addView(head, Ui.ll(Ui.MATCH, Ui.WRAP));

        rTitle = Ui.text(this, 40, 0xFFFFFFFF, Ui.light);
        rSub = Ui.text(this, 14, Ui.TEXT_DIM, Ui.regular);
        col.addView(rTitle, Ui.margins(Ui.ll(Ui.MATCH, Ui.WRAP), 0, 12, 0, 0));
        col.addView(rSub, Ui.margins(Ui.ll(Ui.MATCH, Ui.WRAP), 0, 6, 0, 0));
        col.addView(Ui.spacer(this), Ui.ll(Ui.MATCH, 0, 1));

        LinearLayout btns = Ui.row(this);
        View prev = radioButton("prev", null, false);
        View open = radioButton("radio", "Open", true);
        View next = radioButton("next", null, false);
        btns.addView(prev, Ui.margins(Ui.ll(0, 60, 1), 0, 0, 5, 0));
        btns.addView(open, Ui.margins(Ui.ll(0, 60, 1.3f), 5, 0, 5, 0));
        btns.addView(next, Ui.margins(Ui.ll(0, 60, 1), 5, 0, 0, 0));
        col.addView(btns, Ui.ll(Ui.MATCH, Ui.WRAP));
        prev.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                if (radio != null) radio.getTransportControls().skipToPrevious();
                else openRadio();
            }
        });
        next.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                if (radio != null) radio.getTransportControls().skipToNext();
                else openRadio();
            }
        });
        View.OnClickListener openL = new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                openRadio();
            }
        };
        open.setOnClickListener(openL);
        rTitle.setOnClickListener(openL);
    }

    private View radioButton(String glyph, String label, boolean main) {
        LinearLayout b = Ui.row(this);
        b.setGravity(Gravity.CENTER);
        if (main) {
            b.setBackground(Ui.roundStroke(Ui.alpha(accent, 0x29), 13, accent, 2));
        } else {
            b.setBackground(Ui.round(Ui.TILE, 13));
        }
        b.addView(Ui.glyph(this, glyph, main ? accent : 0xFFECECEF, 24, 22), Ui.ll(24, 24));
        if (label != null) {
            TextView t = Ui.text(this, 15, 0xFFFFFFFF, Ui.semibold);
            t.setText(label);
            b.addView(t, Ui.margins(Ui.ll(Ui.WRAP, Ui.WRAP), 8, 0, 0, 0));
        }
        Ui.pressable(b);
        return b;
    }

    /**
     * Album art placeholder: deep red that glows brighter in one corner,
     * like the red interior lights, instead of one flat colour.
     */
    private static Drawable ambientRed(float radius, float size) {
        float r = Ui.px(radius);
        GradientDrawable base = new GradientDrawable(GradientDrawable.Orientation.TL_BR,
                new int[]{0xFFFF4636, 0xFFD0122B, 0xFF5A0611});
        base.setCornerRadius(r);
        GradientDrawable glow = new GradientDrawable();
        glow.setGradientType(GradientDrawable.RADIAL_GRADIENT);
        glow.setColors(new int[]{0x99FF8F70, 0x33FF3B30, 0x00FF3B30});
        glow.setGradientCenter(0.2f, 0.16f);
        glow.setGradientRadius(Ui.px(size * 0.85f));
        glow.setCornerRadius(r);
        GradientDrawable edge = new GradientDrawable();
        edge.setCornerRadius(r);
        edge.setColor(0x00000000);
        edge.setStroke(Math.max(1, Ui.px(1)), 0x33FFB4A8);
        return new LayerDrawable(new Drawable[]{base, glow, edge});
    }

    // ---------------------------------------------------------------- actions

    private void openSlot(int slot) {
        String pkg = Prefs.slotPkg(this, slot);
        if (pkg == null) {
            editSlot(slot);
            return;
        }
        if (Apps.launch(this, pkg, Prefs.slotCls(this, slot))) {
            Prefs.setLastSlot(this, slot);
            updateMarks();
        }
    }

    private void editSlot(int slot) {
        Intent i = new Intent(this, ButtonEditorActivity.class);
        i.putExtra("slot", slot);
        startActivity(i);
    }

    private void openCardApp(String pkg) {
        if (pkg == null || pkg.length() == 0) {
            startActivity(new Intent(this, SettingsActivity.class));
            return;
        }
        if (Apps.launch(this, pkg, null)) {
            for (int i = 0; i < Prefs.SLOTS; i++) {
                if (pkg.equals(Prefs.slotPkg(this, i))) {
                    Prefs.setLastSlot(this, i);
                    break;
                }
            }
            updateMarks();
        }
    }

    private void openRadio() {
        openCardApp(Prefs.radioPkg(this));
    }

    private void togglePlay() {
        if (music != null) {
            if (MediaHub.isPlaying(music)) music.getTransportControls().pause();
            else music.getTransportControls().play();
            return;
        }
        // No session yet: ask the last media app to play, then open the music app if nothing starts.
        mediaKey(KeyEvent.KEYCODE_MEDIA_PLAY);
        h.postDelayed(new Runnable() {
            @Override
            public void run() {
                if (music == null || !MediaHub.isPlaying(music)) openCardApp(Prefs.musicPkg(MainActivity.this));
            }
        }, 1500);
    }

    private void mediaKey(int code) {
        AudioManager am = (AudioManager) getSystemService(AUDIO_SERVICE);
        if (am == null) return;
        long t = SystemClock.uptimeMillis();
        am.dispatchMediaKeyEvent(new KeyEvent(t, t, KeyEvent.ACTION_DOWN, code, 0));
        am.dispatchMediaKeyEvent(new KeyEvent(t, t, KeyEvent.ACTION_UP, code, 0));
    }

    // ------------------------------------------------------------- navigation

    @Override
    public void onNav(NotifListener.NavInfo n) {
        if (navBox == null) return;
        if (n == null) {
            navBox.setVisibility(View.GONE);
            pill.setVisibility(View.VISIBLE);
            if (glass && navEtaBox != null) navEtaBox.setVisibility(View.GONE);
            return;
        }
        pill.setVisibility(View.GONE);
        navBox.setVisibility(View.VISIBLE);
        CharSequence title = n.title, text = n.text;
        if (TextUtils.isEmpty(title)) {
            title = TextUtils.isEmpty(text) ? "Navigating" : text;
            text = null;
        }
        navTitle.setText(title);
        navText.setText(text == null ? "" : text);
        navText.setVisibility(TextUtils.isEmpty(text) ? View.GONE : View.VISIBLE);
        boolean eta = !TextUtils.isEmpty(n.sub);
        navEta.setText(eta ? n.sub : "");
        navEta.setVisibility(eta ? View.VISIBLE : View.GONE);
        navEtaBox.setVisibility(eta || (glass && n.exit != null) ? View.VISIBLE : View.GONE);
        if (navExit != null) navExit.setVisibility(n.exit != null ? View.VISIBLE : View.GONE);
        if (n.icon != null) {
            navIcon.setImageBitmap(n.icon);
        } else {
            navIcon.setImageDrawable(new GlyphDrawable("turn", 0xFFFFFFFF));
        }
    }

    // ------------------------------------------------------------------ media

    @Override
    public void onMusic(MediaController c) {
        music = c;
        renderMusic();
    }

    @Override
    public void onRadio(MediaController c) {
        radio = c;
        renderRadio();
    }

    private void renderMusic() {
        if (mTitle == null) return;
        if (!NotifListener.isEnabled(this)) {
            mSource.setText("MUSIC");
            mTitle.setText("Allow music info");
            mArtist.setText("Tap here, then turn on Car Launcher");
            setArt(null);
            mBar.setFraction(0, false);
            mPos.setText("");
            mDur.setText("");
            setPlayIcon(false);
            return;
        }
        MediaController c = music;
        if (c == null) {
            String lab = Apps.label(this, Prefs.musicPkg(this));
            mSource.setText(Ui.upper(lab != null ? lab : "Music"));
            mTitle.setText("Not playing");
            mArtist.setText("Press play to start");
            setArt(null);
            mBar.setFraction(0, false);
            mPos.setText("");
            mDur.setText("");
            setPlayIcon(false);
            return;
        }
        String lab = Apps.label(this, c.getPackageName());
        mSource.setText(Ui.upper(lab != null ? lab : c.getPackageName()));
        MediaMetadata md = c.getMetadata();
        String title = null, artist = null;
        Bitmap bmp = null;
        if (md != null) {
            title = md.getString(MediaMetadata.METADATA_KEY_TITLE);
            if (title == null) title = md.getString(MediaMetadata.METADATA_KEY_DISPLAY_TITLE);
            artist = md.getString(MediaMetadata.METADATA_KEY_ARTIST);
            if (artist == null) artist = md.getString(MediaMetadata.METADATA_KEY_ALBUM_ARTIST);
            if (artist == null) artist = md.getString(MediaMetadata.METADATA_KEY_DISPLAY_SUBTITLE);
            bmp = md.getBitmap(MediaMetadata.METADATA_KEY_ALBUM_ART);
            if (bmp == null) bmp = md.getBitmap(MediaMetadata.METADATA_KEY_ART);
            if (bmp == null) bmp = md.getBitmap(MediaMetadata.METADATA_KEY_DISPLAY_ICON);
            if (bmp == null) {
                MediaDescription desc = md.getDescription();
                if (desc != null) bmp = desc.getIconBitmap();
            }
        }
        // Some apps only put the cover in their music notification.
        if (bmp == null) bmp = NotifListener.mediaArt(c.getPackageName());
        // Others only give a link to the cover.
        if (bmp == null && md != null) {
            String u = artUri(md);
            if (u != null) {
                if (u.equals(lastArtUri)) bmp = lastArtBmp;
                else loadArt(u);
            }
        }
        mTitle.setText(title != null ? title : "Unknown track");
        mArtist.setText(artist != null ? artist : "");
        setArt(bmp);
        setPlayIcon(MediaHub.isPlaying(c));
        updateProgress();
    }

    private static String artUri(MediaMetadata md) {
        String u = md.getString(MediaMetadata.METADATA_KEY_ALBUM_ART_URI);
        if (u == null) u = md.getString(MediaMetadata.METADATA_KEY_ART_URI);
        if (u == null) u = md.getString(MediaMetadata.METADATA_KEY_DISPLAY_ICON_URI);
        if (u == null) {
            MediaDescription d = md.getDescription();
            if (d != null && d.getIconUri() != null) u = d.getIconUri().toString();
        }
        return u == null || u.length() == 0 ? null : u;
    }

    /** Loads a cover from a content:// or https:// link off the main thread. */
    private void loadArt(final String u) {
        if (u.equals(artLoading) || failedArt.contains(u)) return;
        artLoading = u;
        new Thread(new Runnable() {
            @Override
            public void run() {
                Bitmap b = null;
                InputStream in = null;
                HttpURLConnection con = null;
                try {
                    if (u.startsWith("http://") || u.startsWith("https://")) {
                        con = (HttpURLConnection) new URL(u).openConnection();
                        con.setConnectTimeout(8000);
                        con.setReadTimeout(10000);
                        if (con.getResponseCode() == 200) in = con.getInputStream();
                    } else {
                        in = getContentResolver().openInputStream(Uri.parse(u));
                    }
                    if (in != null) b = BitmapFactory.decodeStream(in);
                } catch (Exception ignored) {
                } finally {
                    try {
                        if (in != null) in.close();
                    } catch (Exception ignored) {
                    }
                    if (con != null) con.disconnect();
                }
                final Bitmap result = b;
                runOnUiThread(new Runnable() {
                    @Override
                    public void run() {
                        artLoading = null;
                        if (result == null) {
                            failedArt.add(u);
                            return;
                        }
                        lastArtUri = u;
                        lastArtBmp = result;
                        renderMusic();
                    }
                });
            }
        }).start();
    }

    private void setArt(Bitmap b) {
        if (b != null) {
            art.setPadding(0, 0, 0, 0);
            art.setScaleType(ImageView.ScaleType.CENTER_CROP);
            art.setImageBitmap(b);
        } else {
            int p = Ui.px(32);
            art.setPadding(p, p, p, p);
            art.setScaleType(ImageView.ScaleType.FIT_CENTER);
            art.setImageDrawable(new GlyphDrawable("music", 0xD9FFFFFF));
        }
    }

    private void setPlayIcon(boolean playing) {
        Object d = mPlay.getDrawable();
        if (d instanceof GlyphDrawable) ((GlyphDrawable) d).setName(playing ? "pause" : "play");
    }

    private void updateProgress() {
        if (mBar == null) return;
        MediaController c = music;
        if (c == null) return;
        MediaMetadata md = c.getMetadata();
        PlaybackState st = c.getPlaybackState();
        long dur = md != null ? md.getLong(MediaMetadata.METADATA_KEY_DURATION) : 0;
        if (st == null || dur <= 0) {
            mBar.setFraction(0, false);
            mPos.setText("");
            mDur.setText("");
            return;
        }
        long pos = st.getPosition();
        if (st.getState() == PlaybackState.STATE_PLAYING && st.getLastPositionUpdateTime() > 0) {
            pos += (long) ((SystemClock.elapsedRealtime() - st.getLastPositionUpdateTime()) * st.getPlaybackSpeed());
        }
        pos = Math.max(0, Math.min(pos, dur));
        mBar.setFraction(pos / (float) dur, true);
        mPos.setText(time(pos));
        mDur.setText(time(dur));
    }

    private static String time(long ms) {
        long s = ms / 1000;
        if (s >= 3600) return String.format(Locale.ROOT, "%d:%02d:%02d", s / 3600, (s / 60) % 60, s % 60);
        return String.format(Locale.ROOT, "%d:%02d", s / 60, s % 60);
    }

    private void renderRadio() {
        if (rTitle == null) return;
        String rp = Prefs.radioPkg(this);
        String lab = Apps.label(this, rp);
        MediaController c = radio;
        if (c != null) {
            MediaMetadata md = c.getMetadata();
            String t = md != null ? md.getString(MediaMetadata.METADATA_KEY_TITLE) : null;
            String sub = md != null ? md.getString(MediaMetadata.METADATA_KEY_ARTIST) : null;
            if (sub == null && md != null) sub = md.getString(MediaMetadata.METADATA_KEY_ALBUM);
            rTitle.setText(t != null ? t : (lab != null ? lab : "Radio"));
            rSub.setText(sub != null ? sub : "");
            rStatus.setText(MediaHub.isPlaying(c) ? "Playing" : "Paused");
        } else if (lab == null) {
            rTitle.setText("Radio");
            rSub.setText("Pick your radio app in settings");
            rStatus.setText("Not set");
        } else {
            rTitle.setText(lab);
            rSub.setText(glass ? "Tap to open the radio" : "Tap Open to start the radio");
            rStatus.setText("");
        }
    }

    // --------------------------------------------------------------- location

    private boolean hasLocationPermission() {
        return checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED
                || checkSelfPermission(Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED;
    }

    private boolean hasFineLocation() {
        return checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED;
    }

    private boolean locationEnabled() {
        if (lm == null) return false;
        try {
            if (Build.VERSION.SDK_INT >= 28) return lm.isLocationEnabled();
            return lm.isProviderEnabled(LocationManager.GPS_PROVIDER)
                    || lm.isProviderEnabled(LocationManager.NETWORK_PROVIDER);
        } catch (Exception e) {
            return true;
        }
    }

    private void startLocation() {
        if (locationOn || lm == null) return;
        if (!hasLocationPermission()) {
            showNoFix();
            return;
        }
        // Asking for updates also works while location is off: they start once it is turned on.
        try {
            lm.requestLocationUpdates(LocationManager.GPS_PROVIDER, 0, 0, locListener, Looper.getMainLooper());
        } catch (SecurityException | IllegalArgumentException ignored) {
        }
        try {
            lm.requestLocationUpdates(LocationManager.NETWORK_PROVIDER, 5000, 0, locListener, Looper.getMainLooper());
        } catch (SecurityException | IllegalArgumentException ignored) {
        }
        registerGnss();
        locationOn = true;
        if (lastLoc == null && lastKnown == null) {
            try {
                Location g = lm.getLastKnownLocation(LocationManager.GPS_PROVIDER);
                Location n = lm.getLastKnownLocation(LocationManager.NETWORK_PROVIDER);
                lastKnown = g != null ? g : n;
            } catch (SecurityException | IllegalArgumentException ignored) {
            }
            if (lastKnown != null && map != null) {
                map.setLocation(lastKnown.getLatitude(), lastKnown.getLongitude(), lastBearing, bearingKnown);
            }
        }
        if (lastGpsAt == 0) showNoFix();
    }

    private void registerGnss() {
        if (gnssCb != null || !hasFineLocation()) return;
        GnssStatus.Callback cb = new GnssStatus.Callback() {
            @Override
            public void onSatelliteStatusChanged(GnssStatus status) {
                int seen = status.getSatelliteCount(), used = 0;
                for (int i = 0; i < seen; i++) {
                    if (status.usedInFix(i)) used++;
                }
                satsSeen = seen;
                satsUsed = used;
            }
        };
        try {
            lm.registerGnssStatusCallback(cb, new Handler(Looper.getMainLooper()));
            gnssCb = cb;
        } catch (SecurityException ignored) {
        }
    }

    private void stopLocation() {
        if (lm == null) return;
        if (gnssCb != null) {
            try {
                lm.unregisterGnssStatusCallback(gnssCb);
            } catch (Exception ignored) {
            }
            gnssCb = null;
        }
        if (!locationOn) return;
        try {
            lm.removeUpdates(locListener);
        } catch (Exception ignored) {
        }
        locationOn = false;
    }

    /** Called about once a second: shows "--" and the reason while there is no fresh GPS fix. */
    private void checkGps() {
        if (lastGpsAt == 0 || SystemClock.elapsedRealtime() - lastGpsAt > 5000) showNoFix();
    }

    private void showNoFix() {
        if (speedText == null) return;
        showSpeed("--");
        String s;
        if (!hasLocationPermission()) s = "Location not allowed \u00B7 tap here";
        else if (!hasFineLocation()) s = "Allow precise location \u00B7 tap here";
        else if (!locationEnabled()) s = "Location is off \u00B7 tap here";
        else if (satsSeen > 0) s = "Searching GPS \u00B7 " + satsUsed + "/" + satsSeen + " satellites";
        else s = "Searching GPS";
        showHeading("", s);
        if (compassView != null) compassView.setBearing(lastBearing, false);
    }

    /** Big text is the heading (empty if unknown); small text is status or altitude. */
    private void showHeading(String big, String small) {
        if (headingText == null) return;
        if (headingBig != null) {
            headingBig.setText(big.length() == 0 ? "--" : big);
            headingText.setText(small);
        } else if (big.length() == 0) {
            headingText.setText(small);
        } else {
            headingText.setText(small.length() == 0 ? big : big + " · " + small);
        }
    }

    private void onChipClick() {
        if (!hasFineLocation()) {
            askedFromChip = true;
            requestPermissions(new String[]{Manifest.permission.ACCESS_FINE_LOCATION,
                    Manifest.permission.ACCESS_COARSE_LOCATION}, REQ_LOCATION);
        } else if (!locationEnabled()) {
            try {
                startActivity(new Intent(Settings.ACTION_LOCATION_SOURCE_SETTINGS));
            } catch (Exception e) {
                Apps.openAppInfo(this, getPackageName());
            }
        }
    }

    private void applyLocation(Location l) {
        boolean gps = LocationManager.GPS_PROVIDER.equals(l.getProvider());
        if (!gps && lastGpsAt > 0 && SystemClock.elapsedRealtime() - lastGpsAt < 10000) return;
        lastLoc = l;
        float speed = -1f;
        if (gps) {
            lastGpsAt = SystemClock.elapsedRealtime();
            if (l.hasSpeed()) {
                speed = l.getSpeed();
                prevGps = l;
            } else {
                // Some units leave out the speed: work it out from fixes at least 0.8 s apart,
                // and keep that value for fixes that come quicker than that.
                if (prevGps == null) {
                    prevGps = l;
                } else {
                    double dt = (l.getElapsedRealtimeNanos() - prevGps.getElapsedRealtimeNanos()) / 1e9;
                    if (l.getElapsedRealtimeNanos() == 0 || prevGps.getElapsedRealtimeNanos() == 0) {
                        dt = (l.getTime() - prevGps.getTime()) / 1000.0;
                    }
                    if (dt >= 0.8) {
                        calcSpeed = dt < 10 ? (float) (prevGps.distanceTo(l) / dt) : 0f;
                        prevGps = l;
                    } else if (dt < 0) {
                        prevGps = l;
                    }
                }
                speed = calcSpeed;
            }
            if (speed < 0) speed = 0f;
        }
        if (speed > 1.5f && l.hasBearing()) {
            lastBearing = l.getBearing();
            bearingKnown = true;
        } else if (speed > 1.5f && prevBearingFix != null && prevBearingFix.distanceTo(l) > 8) {
            lastBearing = prevBearingFix.bearingTo(l);
            bearingKnown = true;
        }
        if (gps && (prevBearingFix == null || prevBearingFix.distanceTo(l) > 8)) prevBearingFix = l;
        saveBearing(false);
        if (map == null) return;
        map.setLocation(l.getLatitude(), l.getLongitude(), lastBearing, bearingKnown);
        if (compassView != null) compassView.setBearing(lastBearing, bearingKnown);
        if (!gps) {
            showSpeed("--");
            showHeading("", "Approximate position · searching GPS");
            return;
        }
        showSpeed(String.valueOf(Math.round(speed * 3.6f)));
        String big = bearingKnown
                ? compass(lastBearing) + " " + (Math.round((lastBearing + 360) % 360) % 360) + "°" : "";
        StringBuilder small = new StringBuilder();
        if (!bearingKnown) {
            small.append("GPS fix");
            if (satsUsed > 0) small.append(" · ").append(satsUsed).append(" satellites");
        }
        if (l.hasAltitude()) {
            if (small.length() > 0) small.append(" · ");
            small.append("ALT ").append(Math.round(l.getAltitude())).append(" m");
        }
        showHeading(big, small.toString());
    }

    /** Shows the speed; three-digit speeds get a slightly smaller font so they fit the circle. */
    private void showSpeed(String v) {
        if (speedText == null) return;
        if (!v.contentEquals(speedText.getText())) speedText.setText(v);
        if (speedPx > 0) {
            float px = v.length() >= 3 ? speedPx * 0.8f : speedPx;
            if (Math.abs(speedText.getTextSize() - px) > 0.5f) speedText.setTextSize(TypedValue.COMPLEX_UNIT_PX, px);
        }
    }

    /** Remembers the driving direction now and then, and always when leaving the home screen. */
    private void saveBearing(boolean now) {
        if (!bearingKnown) return;
        if (!Float.isNaN(savedBearing) && Math.abs(savedBearing - lastBearing) < 2f) return;
        long t = SystemClock.elapsedRealtime();
        if (!now && t - bearingSavedAt < 15000) return;
        bearingSavedAt = t;
        savedBearing = lastBearing;
        Prefs.setLastBearing(this, lastBearing);
    }

    private static String compass(float deg) {
        String[] n = {"N", "NE", "E", "SE", "S", "SW", "W", "NW"};
        int i = Math.round(((deg % 360) + 360) % 360 / 45f) % 8;
        return n[i];
    }
}
