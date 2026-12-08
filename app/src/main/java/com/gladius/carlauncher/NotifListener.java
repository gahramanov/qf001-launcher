package com.gladius.carlauncher;

import android.app.Notification;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.ComponentName;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.drawable.BitmapDrawable;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.Icon;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.service.notification.NotificationListenerService;
import android.service.notification.StatusBarNotification;

import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * Needed for two things: reading media sessions (Spotify etc.) and reading
 * the turn-by-turn notification that Google Maps / Waze show while navigating.
 */
public class NotifListener extends NotificationListenerService {

    interface NavListener {
        void onNav(NavInfo info);
    }

    static final class NavInfo {
        String pkg;
        int id;
        String tag;
        CharSequence title;
        CharSequence text;
        CharSequence sub;
        Bitmap icon;
        /** The navigation app's own "exit navigation" button, if it has one. */
        PendingIntent exit;
    }

    private static final String[] EXIT_WORDS = {
            "exit", "end", "stop", "close", "zako", "wyjd", "beend", "quitter", "salir", "chiudi"};

    private static final Set<String> NAV_PKGS = new HashSet<>(Arrays.asList(
            "com.google.android.apps.maps", "com.waze", "com.sygic.aura", "com.here.app.maps"));

    static volatile NotifListener instance;
    static volatile NavInfo current;
    private static final List<NavListener> LISTENERS = new CopyOnWriteArrayList<>();
    private static volatile Runnable connectedHook;
    private static final Handler MAIN = new Handler(Looper.getMainLooper());
    /** Last album cover seen in each app's music notification. */
    private static final Map<String, Bitmap> MEDIA_ART = new ConcurrentHashMap<>();
    private static volatile Runnable mediaHook;

    static void setMediaHook(Runnable r) {
        mediaHook = r;
    }

    static Bitmap mediaArt(String pkg) {
        return pkg == null ? null : MEDIA_ART.get(pkg);
    }

    static void addListener(NavListener l) {
        if (!LISTENERS.contains(l)) LISTENERS.add(l);
    }

    static void removeListener(NavListener l) {
        LISTENERS.remove(l);
    }

    static void setConnectedHook(Runnable r) {
        connectedHook = r;
    }

    static ComponentName component(Context c) {
        return new ComponentName(c, NotifListener.class);
    }

    static boolean isEnabled(Context c) {
        ComponentName cn = component(c);
        if (Build.VERSION.SDK_INT >= 27) {
            NotificationManager nm = (NotificationManager) c.getSystemService(Context.NOTIFICATION_SERVICE);
            if (nm != null) return nm.isNotificationListenerAccessGranted(cn);
        }
        String flat = Settings.Secure.getString(c.getContentResolver(), "enabled_notification_listeners");
        return flat != null && flat.contains(cn.flattenToString());
    }

    @Override
    public void onListenerConnected() {
        instance = this;
        try {
            StatusBarNotification[] all = getActiveNotifications();
            if (all != null) {
                for (StatusBarNotification sbn : all) {
                    if (isNav(sbn)) update(sbn);
                    if (isMedia(sbn)) storeMedia(sbn);
                }
            }
        } catch (Exception ignored) {
        }
        final Runnable hook = connectedHook;
        if (hook != null) MAIN.post(hook);
    }

    @Override
    public void onListenerDisconnected() {
        instance = null;
    }

    @Override
    public void onNotificationPosted(StatusBarNotification sbn) {
        if (isNav(sbn)) update(sbn);
        if (isMedia(sbn)) {
            storeMedia(sbn);
            final Runnable hook = mediaHook;
            if (hook != null) MAIN.post(hook);
        }
    }

    private static boolean isMedia(StatusBarNotification sbn) {
        if (sbn == null) return false;
        Bundle ex = sbn.getNotification().extras;
        return ex != null && ex.containsKey(Notification.EXTRA_MEDIA_SESSION);
    }

    private void storeMedia(StatusBarNotification sbn) {
        Bitmap b = largeIcon(sbn.getNotification());
        if (b != null) MEDIA_ART.put(sbn.getPackageName(), b);
    }

    @Override
    public void onNotificationRemoved(StatusBarNotification sbn) {
        NavInfo n = current;
        if (n != null && n.pkg.equals(sbn.getPackageName()) && n.id == sbn.getId()) {
            current = null;
            dispatch(null);
        }
    }

    private static boolean isNav(StatusBarNotification sbn) {
        if (sbn == null || !NAV_PKGS.contains(sbn.getPackageName())) return false;
        Notification n = sbn.getNotification();
        return sbn.isOngoing() || Notification.CATEGORY_NAVIGATION.equals(n.category);
    }

    private void update(StatusBarNotification sbn) {
        Notification n = sbn.getNotification();
        Bundle ex = n.extras;
        NavInfo info = new NavInfo();
        info.pkg = sbn.getPackageName();
        info.id = sbn.getId();
        info.tag = sbn.getTag();
        if (ex != null) {
            info.title = ex.getCharSequence(Notification.EXTRA_TITLE);
            info.text = ex.getCharSequence(Notification.EXTRA_TEXT);
            info.sub = ex.getCharSequence(Notification.EXTRA_SUB_TEXT);
            if (info.text == null) info.text = ex.getCharSequence(Notification.EXTRA_BIG_TEXT);
        }
        info.icon = largeIcon(n);
        if (n.actions != null) {
            for (Notification.Action a : n.actions) {
                if (a == null || a.title == null || a.actionIntent == null) continue;
                String t = a.title.toString().toLowerCase(java.util.Locale.ROOT);
                for (String w : EXIT_WORDS) {
                    if (t.contains(w)) {
                        info.exit = a.actionIntent;
                        break;
                    }
                }
                if (info.exit != null) break;
            }
        }
        current = info;
        dispatch(info);
    }

    private Bitmap largeIcon(Notification n) {
        try {
            Icon ic = n.getLargeIcon();
            if (ic != null) {
                Drawable d = ic.loadDrawable(this);
                if (d instanceof BitmapDrawable) return ((BitmapDrawable) d).getBitmap();
                if (d != null) {
                    int w = Math.max(1, d.getIntrinsicWidth()), h = Math.max(1, d.getIntrinsicHeight());
                    Bitmap b = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
                    Canvas c = new Canvas(b);
                    d.setBounds(0, 0, w, h);
                    d.draw(c);
                    return b;
                }
            }
        } catch (Exception ignored) {
        }
        try {
            Bundle ex = n.extras;
            Object o = ex == null ? null : ex.get(Notification.EXTRA_LARGE_ICON);
            if (o instanceof Bitmap) return (Bitmap) o;
        } catch (Exception ignored) {
        }
        return null;
    }

    private static void dispatch(final NavInfo info) {
        MAIN.post(new Runnable() {
            @Override
            public void run() {
                for (NavListener l : LISTENERS) l.onNav(info);
            }
        });
    }
}
