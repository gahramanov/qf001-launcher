package com.gladius.carlauncher;

import android.graphics.Canvas;
import android.view.View;

/** A map that follows the car. Implemented by the vector map and the simple tile map. */
interface CarMap {
    View view();

    void setAccent(int accent);

    void setLocation(double lat, double lon, float bearing, boolean hasBearing);

    /** Where the car sits on the map, as a fraction of the width and height. */
    void setAnchor(float fx, float fy);

    void setOnMapClick(Runnable r);

    /** Draws the current map picture into a glass panel's blurred copy. */
    void drawForBackdrop(Canvas c);

    void addBackdrop(GlassPanel g);

    void removeBackdrop(GlassPanel g);

    void onStart();

    void onResume();

    void onPause();

    void onStop();

    void onDestroy();

    void onLowMemory();
}
