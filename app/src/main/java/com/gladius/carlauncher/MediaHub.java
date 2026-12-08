package com.gladius.carlauncher;

import android.content.ComponentName;
import android.content.Context;
import android.media.MediaMetadata;
import android.media.session.MediaController;
import android.media.session.MediaSessionManager;
import android.media.session.PlaybackState;
import android.os.Handler;
import android.os.Looper;

import java.util.List;

/**
 * Picks the media session for the music card (playing app first, then the
 * chosen music app such as Spotify) and for the radio card (the radio app).
 */
final class MediaHub implements MediaSessionManager.OnActiveSessionsChangedListener {

    interface Listener {
        void onMusic(MediaController c);

        void onRadio(MediaController c);
    }

    private final Context ctx;
    private final Listener listener;
    private final MediaSessionManager msm;
    private final ComponentName cn;
    private final Handler h = new Handler(Looper.getMainLooper());
    private MediaController music, radio;
    private boolean started;

    private final MediaController.Callback musicCb = new MediaController.Callback() {
        @Override
        public void onPlaybackStateChanged(PlaybackState state) {
            listener.onMusic(music);
        }

        @Override
        public void onMetadataChanged(MediaMetadata metadata) {
            listener.onMusic(music);
        }

        @Override
        public void onSessionDestroyed() {
            refresh();
        }
    };

    private final MediaController.Callback radioCb = new MediaController.Callback() {
        @Override
        public void onPlaybackStateChanged(PlaybackState state) {
            listener.onRadio(radio);
        }

        @Override
        public void onMetadataChanged(MediaMetadata metadata) {
            listener.onRadio(radio);
        }

        @Override
        public void onSessionDestroyed() {
            refresh();
        }
    };

    MediaHub(Context c, Listener l) {
        ctx = c.getApplicationContext();
        listener = l;
        msm = (MediaSessionManager) c.getSystemService(Context.MEDIA_SESSION_SERVICE);
        cn = NotifListener.component(c);
    }

    MediaController music() {
        return music;
    }

    MediaController radio() {
        return radio;
    }

    void start() {
        if (started) return;
        if (msm == null || !NotifListener.isEnabled(ctx)) {
            listener.onMusic(null);
            listener.onRadio(null);
            return;
        }
        try {
            msm.addOnActiveSessionsChangedListener(this, cn, h);
            started = true;
            refresh();
        } catch (SecurityException e) {
            listener.onMusic(null);
            listener.onRadio(null);
        }
    }

    void stop() {
        if (started) {
            try {
                msm.removeOnActiveSessionsChangedListener(this);
            } catch (Exception ignored) {
            }
            started = false;
        }
        setMusic(null);
        setRadio(null);
    }

    void restart() {
        stop();
        start();
    }

    void refresh() {
        if (!started) return;
        try {
            onActiveSessionsChanged(msm.getActiveSessions(cn));
        } catch (SecurityException ignored) {
        }
    }

    @Override
    public void onActiveSessionsChanged(List<MediaController> list) {
        String rp = Prefs.radioPkg(ctx);
        String mp = Prefs.musicPkg(ctx);
        MediaController r = null, preferred = null, playing = null, first = null;
        if (list != null) {
            for (MediaController c : list) {
                String p = c.getPackageName();
                if (rp != null && rp.length() > 0 && rp.equals(p)) {
                    if (r == null) r = c;
                    continue;
                }
                if (first == null) first = c;
                if (preferred == null && p.equals(mp)) preferred = c;
                if (playing == null && isPlaying(c)) playing = c;
            }
        }
        setRadio(r);
        setMusic(playing != null ? playing : (preferred != null ? preferred : first));
    }

    static boolean isPlaying(MediaController c) {
        if (c == null) return false;
        PlaybackState s = c.getPlaybackState();
        return s != null && (s.getState() == PlaybackState.STATE_PLAYING
                || s.getState() == PlaybackState.STATE_BUFFERING);
    }

    private static boolean same(MediaController a, MediaController b) {
        if (a == null || b == null) return a == b;
        return a.getSessionToken().equals(b.getSessionToken());
    }

    private void setMusic(MediaController c) {
        if (!same(music, c)) {
            if (music != null) music.unregisterCallback(musicCb);
            music = c;
            if (music != null) music.registerCallback(musicCb, h);
        }
        listener.onMusic(music);
    }

    private void setRadio(MediaController c) {
        if (!same(radio, c)) {
            if (radio != null) radio.unregisterCallback(radioCb);
            radio = c;
            if (radio != null) radio.registerCallback(radioCb, h);
        }
        listener.onRadio(radio);
    }
}
