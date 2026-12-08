package com.gladius.carlauncher;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.DialogInterface;
import android.graphics.drawable.Drawable;
import android.view.View;
import android.view.ViewGroup;
import android.widget.BaseAdapter;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.List;

/** Dialog listing installed apps. A null pick means "none". */
final class AppPicker {
    private AppPicker() {}

    interface Callback {
        void onPicked(Apps.AppEntry app);
    }

    static void show(final Activity a, String title, boolean allowNone, final Callback cb) {
        final List<Apps.AppEntry> items = new ArrayList<>();
        if (allowNone) items.add(null);
        items.addAll(Apps.list(a));
        BaseAdapter adapter = new BaseAdapter() {
            @Override
            public int getCount() {
                return items.size();
            }

            @Override
            public Object getItem(int i) {
                return items.get(i);
            }

            @Override
            public long getItemId(int i) {
                return i;
            }

            @Override
            public View getView(int i, View convert, ViewGroup parent) {
                LinearLayout row;
                ImageView icon;
                TextView label;
                if (convert instanceof LinearLayout) {
                    row = (LinearLayout) convert;
                    icon = (ImageView) row.getChildAt(0);
                    label = (TextView) row.getChildAt(1);
                } else {
                    row = Ui.row(a);
                    Ui.pad(row, 20, 10, 20, 10);
                    icon = new ImageView(a);
                    label = Ui.text(a, 17, Ui.TEXT, Ui.medium);
                    row.addView(icon, Ui.ll(40, 40));
                    row.addView(label, Ui.margins(Ui.ll(0, Ui.WRAP, 1), 16, 0, 0, 0));
                }
                Apps.AppEntry e = items.get(i);
                if (e == null) {
                    icon.setImageDrawable(new GlyphDrawable("plus", 0xFF8E8E93));
                    label.setText("None (empty)");
                } else {
                    Drawable d = e.icon(a);
                    icon.setImageDrawable(d);
                    label.setText(e.label);
                }
                return row;
            }
        };
        new AlertDialog.Builder(a, android.R.style.Theme_DeviceDefault_Dialog_Alert)
                .setTitle(title)
                .setAdapter(adapter, new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface d, int which) {
                        cb.onPicked(items.get(which));
                    }
                })
                .setNegativeButton("Cancel", null)
                .show();
    }
}
