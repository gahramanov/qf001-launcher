package com.gladius.carlauncher;

import android.content.ActivityNotFoundException;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ActivityInfo;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.graphics.drawable.Drawable;
import android.net.Uri;
import android.provider.Settings;
import android.widget.Toast;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;

/** Finding, describing and starting installed apps. */
final class Apps {
    private Apps() {}

    static final class AppEntry {
        final String label;
        final String pkg;
        final String cls;
        private Drawable icon;

        AppEntry(String label, String pkg, String cls) {
            this.label = label;
            this.pkg = pkg;
            this.cls = cls;
        }

        Drawable icon(Context c) {
            if (icon == null) icon = Apps.icon(c, pkg, cls);
            return icon;
        }
    }

    static List<AppEntry> list(Context c) {
        PackageManager pm = c.getPackageManager();
        Intent i = new Intent(Intent.ACTION_MAIN);
        i.addCategory(Intent.CATEGORY_LAUNCHER);
        List<ResolveInfo> found = pm.queryIntentActivities(i, 0);
        ArrayList<AppEntry> out = new ArrayList<>();
        for (ResolveInfo ri : found) {
            ActivityInfo ai = ri.activityInfo;
            if (ai == null || c.getPackageName().equals(ai.packageName)) continue;
            CharSequence l = ri.loadLabel(pm);
            out.add(new AppEntry(l == null ? ai.packageName : l.toString(), ai.packageName, ai.name));
        }
        Collections.sort(out, new Comparator<AppEntry>() {
            @Override
            public int compare(AppEntry a, AppEntry b) {
                return a.label.compareToIgnoreCase(b.label);
            }
        });
        return out;
    }

    static Drawable icon(Context c, String pkg, String cls) {
        if (pkg == null) return null;
        PackageManager pm = c.getPackageManager();
        try {
            if (cls != null) return pm.getActivityIcon(new ComponentName(pkg, cls));
        } catch (Exception ignored) {
        }
        try {
            return pm.getApplicationIcon(pkg);
        } catch (Exception e) {
            return null;
        }
    }

    static String label(Context c, String pkg) {
        if (pkg == null || pkg.length() == 0) return null;
        PackageManager pm = c.getPackageManager();
        try {
            ApplicationInfo ai = pm.getApplicationInfo(pkg, 0);
            return pm.getApplicationLabel(ai).toString();
        } catch (Exception e) {
            return null;
        }
    }

    static boolean installed(Context c, String pkg) {
        return label(c, pkg) != null;
    }

    static boolean launch(Context c, String pkg, String cls) {
        if (pkg == null || pkg.length() == 0) return false;
        Intent i = null;
        if (cls != null && cls.length() > 0) {
            i = new Intent(Intent.ACTION_MAIN);
            i.addCategory(Intent.CATEGORY_LAUNCHER);
            i.setComponent(new ComponentName(pkg, cls));
        }
        if (i == null || c.getPackageManager().resolveActivity(i, 0) == null) {
            i = c.getPackageManager().getLaunchIntentForPackage(pkg);
        }
        if (i == null) {
            Toast.makeText(c, "App not found: " + pkg, Toast.LENGTH_SHORT).show();
            return false;
        }
        i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED);
        try {
            c.startActivity(i);
            return true;
        } catch (ActivityNotFoundException | SecurityException e) {
            Toast.makeText(c, "Can't open " + pkg, Toast.LENGTH_SHORT).show();
            return false;
        }
    }

    static void openAppInfo(Context c, String pkg) {
        try {
            Intent i = new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:" + pkg));
            i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            c.startActivity(i);
        } catch (Exception ignored) {
        }
    }

    /** First app whose package is in {@code pkgs}, else whose label contains a keyword. */
    static AppEntry guess(List<AppEntry> apps, String[] pkgs, String[] words, List<String> taken) {
        for (String p : pkgs) {
            for (AppEntry a : apps) {
                if (a.pkg.equals(p) && !taken.contains(a.pkg)) return a;
            }
        }
        for (String w : words) {
            for (AppEntry a : apps) {
                if (taken.contains(a.pkg)) continue;
                if (a.label.toLowerCase(Locale.ROOT).contains(w)) return a;
            }
        }
        return null;
    }
}
