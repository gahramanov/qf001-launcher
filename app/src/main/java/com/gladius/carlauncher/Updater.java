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

/**
 * Checks the GitHub releases of this project and installs newer builds.
 * Every build's version number is its GitHub build number, and its release tag is "build-N".
 * Updates only install when every build is signed with the same permanent key.
 */
final class Updater {
    private Updater() {}

    static final String REPO = "gahramanov/qf001-launcher";
    private static final String LATEST = "https://api.github.com/repos/" + REPO + "/releases/latest";
    private static final long AUTO_INTERVAL_MS = 3L * 60 * 60 * 1000;
    private static final long STUCK_MS = 10L * 60 * 1000;
    private static volatile boolean busy;
    private static volatile long busySince;

    interface Callback {
        /** Called with progress and with the final result, on the main thread. */
        void onResult(String message);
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

    /** Called when the home screen opens: checks at most every 3 hours. */
    static void maybeAutoCheck(final Context c) {
        if (!Prefs.autoUpdate(c) || !canInstall(c)) return;
        long last = Prefs.sp(c).getLong("update_checked_at", 0);
        long now = System.currentTimeMillis();
        if (now - last < AUTO_INTERVAL_MS) return;
        Prefs.sp(c).edit().putLong("update_checked_at", now).apply();
        check(c, true, false, new Callback() {
            @Override
            public void onResult(String message) {
                if (message.startsWith("Installing")) {
                    Toast.makeText(c.getApplicationContext(), message, Toast.LENGTH_LONG).show();
                }
            }
        });
    }

    /**
     * Looks for a newer build; when {@code install} is true, downloads and installs it.
     * {@code manual} is true when the user pressed "Check".
     */
    static void check(Context c, final boolean install, final boolean manual, final Callback cb) {
        if (busy && SystemClock.elapsedRealtime() - busySince < STUCK_MS) {
            if (cb != null) cb.onResult("An update is already downloading. Please wait a moment.");
            return;
        }
        busy = true;
        busySince = SystemClock.elapsedRealtime();
        final Context app = c.getApplicationContext();
        final Handler main = new Handler(Looper.getMainLooper());
        new Thread(new Runnable() {
            @Override
            public void run() {
                String msg;
                File apk = new File(app.getCacheDir(), "update.apk");
                try {
                    JSONObject rel = new JSONObject(new String(get(LATEST), "UTF-8"));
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
                    long current = installedBuild(app);
                    long skip = Prefs.sp(app).getLong("update_skip_build", -1);
                    if (remote <= current || url == null) {
                        msg = "You have the newest build (" + current + ")";
                    } else if (!install) {
                        msg = "Build " + remote + " is available";
                    } else if (!canInstall(app)) {
                        msg = "Build " + remote + " is ready. First allow installing updates in Car Launcher settings.";
                    } else if (!manual && remote == skip) {
                        msg = "";
                    } else {
                        post(main, cb, "Downloading build " + remote
                                + (size > 0 ? " (" + Math.round(size / 1048576.0) + " MB)" : "") + "...");
                        download(url, apk);
                        if (!sameSigner(app, apk)) {
                            Prefs.sp(app).edit().putLong("update_skip_build", remote).apply();
                            apk.delete();
                            msg = "Build " + remote + " is signed with a different key, so it can't update this copy. "
                                    + "Once the signing key is in GitHub, uninstall once and install the newest build.";
                        } else {
                            installApk(app, apk);
                            msg = "Installing Car Launcher build " + remote;
                        }
                    }
                } catch (Throwable t) {
                    apk.delete();
                    msg = "Update check failed. Check the internet connection and try again.";
                } finally {
                    busy = false;
                }
                post(main, cb, msg);
            }
        }).start();
    }

    private static void post(Handler main, final Callback cb, final String message) {
        if (cb == null || message == null || message.length() == 0) return;
        main.post(new Runnable() {
            @Override
            public void run() {
                cb.onResult(message);
            }
        });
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

    /** Streams a large file (the APK) straight to disk, so it never has to fit in memory. */
    private static void download(String u, File f) throws Exception {
        HttpURLConnection con = open(u);
        try {
            if (con.getResponseCode() != 200) throw new Exception("HTTP " + con.getResponseCode());
            InputStream in = con.getInputStream();
            FileOutputStream out = new FileOutputStream(f);
            byte[] buf = new byte[65536];
            int r;
            while ((r = in.read(buf)) > 0) out.write(buf, 0, r);
            out.close();
            in.close();
        } finally {
            con.disconnect();
        }
    }
}
