package com.gladius.carlauncher;

import android.app.Notification;
import android.app.NotificationManager;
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
import java.util.Set;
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
    }

    private static final Set<String> NAV_PKGS = new HashSet<>(Arrays.asList(
            "com.google.android.apps.maps", "com.waze", "com.sygic.aura", "com.here.app.maps"));

    static volatile NotifListener instance;
    static volatile NavInfo current;
    private static final List<NavListener> LISTENERS = new CopyOnWriteArrayList<>();
    private static volatile Runnable connectedHook;
    private static final Handler MAIN = new Handler(Looper.getMainLooper());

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
