package com.gladius.carlauncher;

import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageInfo;
import android.content.pm.PackageInstaller;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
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
    private static volatile boolean busy;

    interface Callback {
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
        check(c, true, new Callback() {
            @Override
            public void onResult(String message) {
                if (message.startsWith("Installing")) {
                    Toast.makeText(c.getApplicationContext(), message, Toast.LENGTH_LONG).show();
                }
            }
        });
    }

    /** Looks for a newer build; when {@code install} is true, downloads and installs it. */
    static void check(Context c, final boolean install, final Callback cb) {
        if (busy) {
            if (cb != null) cb.onResult("Already checking for updates");
            return;
        }
        busy = true;
        final Context app = c.getApplicationContext();
        final Handler main = new Handler(Looper.getMainLooper());
        new Thread(new Runnable() {
            @Override
            public void run() {
                String msg;
                try {
                    JSONObject rel = new JSONObject(new String(get(LATEST), "UTF-8"));
                    String tag = rel.optString("tag_name", "");
                    long remote = parseBuild(tag);
                    String url = null;
                    JSONArray assets = rel.optJSONArray("assets");
                    if (assets != null) {
                        for (int i = 0; i < assets.length(); i++) {
                            JSONObject a = assets.getJSONObject(i);
                            if (a.optString("name", "").endsWith(".apk")) {
                                url = a.optString("browser_download_url", null);
                                break;
                            }
                        }
                    }
                    long current = installedBuild(app);
                    if (remote <= current || url == null) {
                        msg = "You have the newest build (" + current + ")";
                    } else if (!install) {
                        msg = "Build " + remote + " is available";
                    } else if (!canInstall(app)) {
                        msg = "Build " + remote + " is ready. First allow updates in Car Launcher settings.";
                    } else {
                        File apk = new File(app.getCacheDir(), "update.apk");
                        write(apk, get(url));
                        installApk(app, apk);
                        msg = "Installing Car Launcher build " + remote;
                    }
                } catch (Exception e) {
                    msg = "Update check failed. Check the internet connection.";
                }
                busy = false;
                final String result = msg;
                if (cb != null) {
                    main.post(new Runnable() {
                        @Override
                        public void run() {
                            cb.onResult(result);
                        }
                    });
                }
            }
        }).start();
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

    private static byte[] get(String u) throws Exception {
        HttpURLConnection con = (HttpURLConnection) new URL(u).openConnection();
        con.setConnectTimeout(10000);
        con.setReadTimeout(30000);
        con.setRequestProperty("User-Agent", "CarLauncher-updater");
        con.setRequestProperty("Accept", "application/vnd.github+json");
        try {
            if (con.getResponseCode() != 200) throw new Exception("HTTP " + con.getResponseCode());
            InputStream in = con.getInputStream();
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            byte[] buf = new byte[65536];
            int r;
            while ((r = in.read(buf)) > 0) out.write(buf, 0, r);
            in.close();
            return out.toByteArray();
        } finally {
            con.disconnect();
        }
    }

    private static void write(File f, byte[] data) throws Exception {
        FileOutputStream o = new FileOutputStream(f);
        o.write(data);
        o.close();
    }
}
