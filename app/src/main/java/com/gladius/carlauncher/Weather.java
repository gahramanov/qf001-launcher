package com.gladius.carlauncher;

import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;

import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.Locale;

/**
 * Current weather from Open-Meteo (free, no API key). Refreshed every 20 minutes,
 * or sooner after driving more than about 10 km. Weather data by Open-Meteo.com.
 */
final class Weather {
    private Weather() {}

    static final class Now {
        double temp;
        int code;
        boolean day;
        String label;
        String glyph;
    }

    static volatile Now current;
    private static long fetchedAt;
    private static double fetchedLat = 999, fetchedLon = 999;
    private static volatile boolean busy;
    private static final Handler MAIN = new Handler(Looper.getMainLooper());

    static void maybeFetch(final double lat, final double lon, final Runnable done) {
        if (busy) return;
        long now = SystemClock.elapsedRealtime();
        boolean moved = Math.abs(lat - fetchedLat) > 0.1 || Math.abs(lon - fetchedLon) > 0.1;
        if (fetchedAt != 0) {
            long age = now - fetchedAt;
            if (current != null && !moved && age < 20 * 60 * 1000L) return;
            if (age < 60 * 1000L) return; // after a failure, retry at most once a minute
        }
        busy = true;
        new Thread(new Runnable() {
            @Override
            public void run() {
                try {
                    String url = String.format(Locale.ROOT,
                            "https://api.open-meteo.com/v1/forecast?latitude=%.3f&longitude=%.3f"
                                    + "&current=temperature_2m,weather_code,is_day", lat, lon);
                    JSONObject cur = new JSONObject(get(url)).getJSONObject("current");
                    Now n = new Now();
                    n.temp = cur.getDouble("temperature_2m");
                    n.code = cur.getInt("weather_code");
                    n.day = cur.optInt("is_day", 1) == 1;
                    describe(n);
                    current = n;
                    fetchedLat = lat;
                    fetchedLon = lon;
                } catch (Exception ignored) {
                }
                fetchedAt = SystemClock.elapsedRealtime();
                busy = false;
                if (done != null) MAIN.post(done);
            }
        }).start();
    }

    /** WMO weather codes, as used by Open-Meteo. */
    private static void describe(Now n) {
        int c = n.code;
        if (c == 0) {
            n.label = "Clear";
            n.glyph = n.day ? "sun" : "moon";
        } else if (c == 1) {
            n.label = "Mostly clear";
            n.glyph = n.day ? "sun" : "moon";
        } else if (c == 2) {
            n.label = "Partly cloudy";
            n.glyph = "cloud";
        } else if (c == 3) {
            n.label = "Cloudy";
            n.glyph = "cloud";
        } else if (c == 45 || c == 48) {
            n.label = "Fog";
            n.glyph = "fog";
        } else if (c >= 51 && c <= 57) {
            n.label = "Drizzle";
            n.glyph = "drizzle";
        } else if ((c >= 61 && c <= 67) || (c >= 80 && c <= 82)) {
            n.label = c >= 80 ? "Showers" : "Rain";
            n.glyph = "rain";
        } else if ((c >= 71 && c <= 77) || c == 85 || c == 86) {
            n.label = "Snow";
            n.glyph = "snow";
        } else if (c >= 95) {
            n.label = "Thunderstorm";
            n.glyph = "storm";
        } else {
            n.label = "Weather";
            n.glyph = "cloud";
        }
    }

    private static String get(String u) throws Exception {
        HttpURLConnection con = (HttpURLConnection) new URL(u).openConnection();
        con.setConnectTimeout(8000);
        con.setReadTimeout(10000);
        con.setRequestProperty("User-Agent", "CarLauncher/1.1");
        try {
            if (con.getResponseCode() != 200) throw new Exception("HTTP " + con.getResponseCode());
            InputStream in = con.getInputStream();
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            byte[] buf = new byte[8192];
            int r;
            while ((r = in.read(buf)) > 0) out.write(buf, 0, r);
            in.close();
            return out.toString("UTF-8");
        } finally {
            con.disconnect();
        }
    }
}
