package com.gladius.carlauncher;

import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageInfo;
import android.content.pm.PackageInstaller;
import android.content.pm.PackageManager;
import android.content.pm.Signature;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.widget.Toast;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * Checks the GitHub releases of this project and installs newer builds.
 * Every build's version number is its GitHub build number, and its release tag is "build-N".
 * Updates only install when every build is signed with the same permanent key.
 *
 * The current state (checking, available, downloading with progress, installing, failed)
 * is shared, so the home screen bar and the settings page show the same thing.
 */
final class Updater {
    private Updater() {}

    static final String REPO = "gahramanov/qf001-launcher";
    private static final String LATEST_URL = "https://api.github.com/repos/" + REPO + "/releases/latest";
    private static final long AUTO_INTERVAL_MS = 3L * 60 * 60 * 1000;
    private static final long STUCK_MS = 10L * 60 * 1000;

    // Phases
    static final int IDLE = 0;
    static final int CHECKING = 1;
    static final int LATEST = 2;
    static final int AVAILABLE = 3;
    static final int DOWNLOADING = 4;
    static final int INSTALLING = 5;
    static final int FAILED = 6;
    static final int NEEDS_PERMISSION = 7;

    static final class State {
        final int phase;
        final long build;
        final long done;
        final long total;
        final String message;

        State(int phase, long build, long done, long total, String message) {
            this.phase = phase;
            this.build = build;
            this.done = done;
            this.total = total;
            this.message = message == null ? "" : message;
        }

        float fraction() {
            return total > 0 ? Math.min(1f, done / (float) total) : 0f;
        }

        boolean working() {
            return phase == CHECKING || phase == DOWNLOADING || phase == INSTALLING;
        }
    }

    interface Listener {
        /** Called on the main thread whenever the update state changes. */
        void onUpdate(State s);
    }

    private static final Handler MAIN = new Handler(Looper.getMainLooper());
    private static final List<Listener> LISTENERS = new CopyOnWriteArrayList<>();
    private static volatile State state = new State(IDLE, 0, 0, 0, "");
    private static volatile boolean busy;
    private static volatile long busySince;
    private static volatile String foundUrl;
    private static volatile long foundBuild, foundSize;

    static State state() {
        return state;
    }

    static void addListener(Listener l) {
        if (!LISTENERS.contains(l)) LISTENERS.add(l);
        l.onUpdate(state);
    }

    static void removeListener(Listener l) {
        LISTENERS.remove(l);
    }

    private static void set(final State s) {
        state = s;
        MAIN.post(new Runnable() {
            @Override
            public void run() {
                for (Listener l : LISTENERS) l.onUpdate(s);
            }
        });
    }

    static long installedBuild(Context c) {
        try {
            PackageInfo p = c.getPackageManager().getPackageInfo(c.getPackageName(), 0);
            return Build.VERSION.SDK_INT >= 28 ? p.getLongVersionCode() : p.versionCode;
        } catch (Exception e) {
            return 0;
        }
    }

    static boolean canInstall(Context c) {
        return c.getPackageManager().canRequestPackageInstalls();
    }

    /**
     * Called when the home screen opens. Checks at most every 3 hours. A new build shows
     * on the home screen with an Update button; with "Update automatically" on, it also
     * starts downloading by itself.
     */
    static void maybeAutoCheck(final Context c) {
        final Context app = c.getApplicationContext();
        long justInstalled = Prefs.sp(app).getLong("update_installing", 0);
        if (justInstalled > 0) {
            Prefs.sp(app).edit().remove("update_installing").apply();
            if (installedBuild(app) >= justInstalled) {
                Toast.makeText(app, "Car Launcher updated to build " + installedBuild(app), Toast.LENGTH_LONG).show();
            }
        }
        long last = Prefs.sp(app).getLong("update_checked_at", 0);
        long now = System.currentTimeMillis();
        if (now - last < AUTO_INTERVAL_MS) return;
        Prefs.sp(app).edit().putLong("update_checked_at", now).apply();
        run(app, false, Prefs.autoUpdate(app));
    }

    /** The Update button: checks for a newer build and installs it, with progress. */
    static void updateNow(Context c) {
        run(c.getApplicationContext(), true, true);
    }

    /** Hides the home screen bar; a skipped build is not offered again by the automatic check. */
    static void dismiss(Context c) {
        State s = state;
        if (s.working()) return;
        if ((s.phase == AVAILABLE || s.phase == NEEDS_PERMISSION) && s.build > 0) {
            Prefs.sp(c).edit().putLong("update_skip_build", s.build).apply();
        }
        set(new State(IDLE, 0, 0, 0, ""));
    }

    /** The install finished with an error (from {@link InstallReceiver}). */
    static void installFailed(Context c, String message) {
        set(new State(FAILED, state.build, 0, 0, message));
        Prefs.sp(c).edit().remove("update_installing").apply();
        if (LISTENERS.isEmpty()) {
            Toast.makeText(c.getApplicationContext(), message, Toast.LENGTH_LONG).show();
        }
    }

    /**
     * Looks for a newer build and, when {@code install} is true, downloads and installs it.
     * {@code manual} is true when the user pressed a button.
     */
    private static void run(final Context app, final boolean manual, final boolean install) {
        if (busy && SystemClock.elapsedRealtime() - busySince < STUCK_MS) return;
        busy = true;
        busySince = SystemClock.elapsedRealtime();
        new Thread(new Runnable() {
            @Override
            public void run() {
                File apk = new File(app.getCacheDir(), "update.apk");
                long remote = foundBuild;
                try {
                    if (manual) set(new State(CHECKING, 0, 0, 0, ""));
                    find(app);
                    remote = foundBuild;
                    long current = installedBuild(app);
                    long skip = Prefs.sp(app).getLong("update_skip_build", -1);
                    if (remote <= current || foundUrl == null) {
                        set(manual ? new State(LATEST, current, 0, 0, "You have the newest build (" + current + ")")
                                : new State(IDLE, 0, 0, 0, ""));
                        return;
                    }
                    if (!manual && remote == skip) {
                        set(new State(IDLE, 0, 0, 0, ""));
                        return;
                    }
                    if (!canInstall(app)) {
                        set(new State(NEEDS_PERMISSION, remote, 0, foundSize,
                                "Allow Car Launcher to install updates first"));
                        return;
                    }
                    if (!install) {
                        set(new State(AVAILABLE, remote, 0, foundSize, ""));
                        return;
                    }
                    download(foundUrl, apk, remote, foundSize);
                    if (!sameSigner(app, apk)) {
                        Prefs.sp(app).edit().putLong("update_skip_build", remote).apply();
                        apk.delete();
                        set(new State(FAILED, remote, 0, 0, "Build " + remote
                                + " is signed with a different key. Uninstall Car Launcher once, then install it by hand."));
                        return;
                    }
                    set(new State(INSTALLING, remote, foundSize, foundSize, ""));
                    Prefs.sp(app).edit().putLong("update_installing", remote).apply();
                    installApk(app, apk);
                } catch (Throwable t) {
                    apk.delete();
                    set(new State(FAILED, remote, 0, 0,
                            "Update failed. Check the internet connection and try again."));
                } finally {
                    busy = false;
                }
            }
        }, "updater").start();
    }

    /** Reads the newest release from GitHub into foundBuild / foundUrl / foundSize. */
    private static void find(Context app) throws Exception {
        JSONObject rel = new JSONObject(new String(get(LATEST_URL), "UTF-8"));
        long remote = parseBuild(rel.optString("tag_name", ""));
        String url = null;
        long size = 0;
        JSONArray assets = rel.optJSONArray("assets");
        if (assets != null) {
            for (int i = 0; i < assets.length(); i++) {
                JSONObject a = assets.getJSONObject(i);
                if (a.optString("name", "").endsWith(".apk")) {
                    url = a.optString("browser_download_url", null);
                    size = a.optLong("size", 0);
                    break;
                }
            }
        }
        foundBuild = remote;
        foundUrl = url;
        foundSize = size;
    }

    private static long parseBuild(String tag) {
        StringBuilder d = new StringBuilder();
        for (char ch : tag.toCharArray()) {
            if (ch >= '0' && ch <= '9') d.append(ch);
        }
        try {
            return d.length() == 0 ? 0 : Long.parseLong(d.toString());
        } catch (NumberFormatException e) {
            return 0;
        }
    }

    /** True when the downloaded APK has the same signing key as this app, or when it can't tell. */
    private static boolean sameSigner(Context c, File apk) {
        if (Build.VERSION.SDK_INT < 28) return true;
        try {
            PackageManager pm = c.getPackageManager();
            PackageInfo mine = pm.getPackageInfo(c.getPackageName(), PackageManager.GET_SIGNING_CERTIFICATES);
            PackageInfo other = pm.getPackageArchiveInfo(apk.getAbsolutePath(), PackageManager.GET_SIGNING_CERTIFICATES);
            if (mine == null || other == null || mine.signingInfo == null || other.signingInfo == null) return true;
            Signature[] a = mine.signingInfo.getApkContentsSigners();
            Signature[] b = other.signingInfo.getApkContentsSigners();
            if (a == null || b == null || a.length == 0 || b.length == 0) return true;
            return a[0].equals(b[0]);
        } catch (Throwable t) {
            return true;
        }
    }

    private static void installApk(Context c, File apk) throws Exception {
        PackageInstaller pi = c.getPackageManager().getPackageInstaller();
        PackageInstaller.SessionParams params =
                new PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL);
        params.setAppPackageName(c.getPackageName());
        if (Build.VERSION.SDK_INT >= 31) {
            // Silent once this app installed the previous version itself; otherwise Android asks once.
            params.setRequireUserAction(PackageInstaller.SessionParams.USER_ACTION_NOT_REQUIRED);
        }
        int id = pi.createSession(params);
        PackageInstaller.Session s = pi.openSession(id);
        InputStream in = new FileInputStream(apk);
        OutputStream out = s.openWrite("base.apk", 0, apk.length());
        byte[] buf = new byte[65536];
        int r;
        while ((r = in.read(buf)) > 0) out.write(buf, 0, r);
        s.fsync(out);
        out.close();
        in.close();
        Intent done = new Intent(c, InstallReceiver.class);
        int flags = PendingIntent.FLAG_UPDATE_CURRENT;
        if (Build.VERSION.SDK_INT >= 31) flags |= PendingIntent.FLAG_MUTABLE;
        PendingIntent pend = PendingIntent.getBroadcast(c, id, done, flags);
        s.commit(pend.getIntentSender());
        s.close();
    }

    private static HttpURLConnection open(String u) throws Exception {
        HttpURLConnection con = (HttpURLConnection) new URL(u).openConnection();
        con.setConnectTimeout(10000);
        con.setReadTimeout(30000);
        con.setRequestProperty("User-Agent", "CarLauncher-updater");
        con.setRequestProperty("Accept", "application/vnd.github+json");
        return con;
    }

    /** Small downloads only (the release information). */
    private static byte[] get(String u) throws Exception {
        HttpURLConnection con = open(u);
        try {
            if (con.getResponseCode() != 200) throw new Exception("HTTP " + con.getResponseCode());
            InputStream in = con.getInputStream();
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            byte[] buf = new byte[16384];
            int r;
            while ((r = in.read(buf)) > 0) out.write(buf, 0, r);
            in.close();
            return out.toByteArray();
        } finally {
            con.disconnect();
        }
    }

    /**
     * Streams the APK straight to disk (it never has to fit in memory),
     * reporting progress a few times a second.
     */
    private static void download(String u, File f, long build, long expected) throws Exception {
        set(new State(DOWNLOADING, build, 0, expected, ""));
        HttpURLConnection con = open(u);
        try {
            if (con.getResponseCode() != 200) throw new Exception("HTTP " + con.getResponseCode());
            long total = con.getContentLength();
            if (total <= 0) total = expected;
            InputStream in = con.getInputStream();
            FileOutputStream out = new FileOutputStream(f);
            byte[] buf = new byte[65536];
            long done = 0, lastPost = 0;
            int r;
            try {
                while ((r = in.read(buf)) > 0) {
                    out.write(buf, 0, r);
                    done += r;
                    busySince = SystemClock.elapsedRealtime();
                    long now = SystemClock.elapsedRealtime();
                    if (now - lastPost > 150) {
                        lastPost = now;
                        set(new State(DOWNLOADING, build, done, total, ""));
                    }
                }
            } finally {
                out.close();
                in.close();
            }
            if (total > 0 && done < total) throw new Exception("incomplete download");
            set(new State(DOWNLOADING, build, done, Math.max(total, done), ""));
        } finally {
            con.disconnect();
        }
    }

    /** "12 of 39 MB" style text for a download in progress. */
    static String sizeText(State s) {
        long mb = 1048576L;
        if (s.total <= 0) return (s.done / mb) + " MB";
        return (s.done / mb) + " of " + Math.max(1, Math.round(s.total / (double) mb)) + " MB";
    }
}
