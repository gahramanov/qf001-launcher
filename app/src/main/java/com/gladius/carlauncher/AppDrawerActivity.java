package com.gladius.carlauncher;

import android.app.Activity;
import android.content.Intent;
import android.graphics.Color;
import android.graphics.drawable.ColorDrawable;
import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.AdapterView;
import android.widget.BaseAdapter;
import android.widget.GridView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.List;

/** Grid of all installed apps. */
public class AppDrawerActivity extends Activity {

    private final List<Apps.AppEntry> apps = new ArrayList<>();
    private BaseAdapter adapter;

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        Ui.initFonts();
        Ui.scaleFromDisplay(this);
        Ui.darkWindow(this);

        LinearLayout root = Ui.col(this);
        root.setBackground(Ui.screenBg());
        Ui.pad(root, 16, 12, 16, 0);
        setContentView(root);

        LinearLayout head = Header.make(this, "Apps", "Launcher settings", new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                startActivity(new Intent(AppDrawerActivity.this, SettingsActivity.class));
            }
        });
        root.addView(head, Ui.ll(Ui.MATCH, 60));

        GridView grid = new GridView(this);
        grid.setNumColumns(GridView.AUTO_FIT);
        grid.setColumnWidth(Ui.px(120));
        grid.setStretchMode(GridView.STRETCH_COLUMN_WIDTH);
        grid.setVerticalSpacing(Ui.px(10));
        grid.setSelector(new ColorDrawable(Color.TRANSPARENT));
        grid.setClipToPadding(false);
        Ui.pad(grid, 0, 10, 0, 16);
        root.addView(grid, Ui.ll(Ui.MATCH, 0, 1));

        adapter = new BaseAdapter() {
            @Override
            public int getCount() {
                return apps.size();
            }

            @Override
            public Object getItem(int i) {
                return apps.get(i);
            }

            @Override
            public long getItemId(int i) {
                return i;
            }

            @Override
            public View getView(int i, View convert, ViewGroup parent) {
                LinearLayout cell;
                ImageView icon;
                TextView label;
                if (convert instanceof LinearLayout) {
                    cell = (LinearLayout) convert;
                    icon = (ImageView) cell.getChildAt(0);
                    label = (TextView) cell.getChildAt(1);
                } else {
                    cell = Ui.col(AppDrawerActivity.this);
                    cell.setGravity(Gravity.CENTER_HORIZONTAL);
                    Ui.pad(cell, 4, 8, 4, 8);
                    icon = new ImageView(AppDrawerActivity.this);
                    label = Ui.text(AppDrawerActivity.this, 13, 0xFFDDDDE2, Ui.medium);
                    label.setGravity(Gravity.CENTER);
                    cell.addView(icon, Ui.ll(64, 64));
                    cell.addView(label, Ui.margins(Ui.ll(Ui.MATCH, Ui.WRAP), 0, 8, 0, 0));
                }
                Apps.AppEntry e = apps.get(i);
                icon.setImageDrawable(e.icon(AppDrawerActivity.this));
                label.setText(e.label);
                return cell;
            }
        };
        grid.setAdapter(adapter);
        grid.setOnItemClickListener(new AdapterView.OnItemClickListener() {
            @Override
            public void onItemClick(AdapterView<?> p, View v, int pos, long id) {
                Apps.AppEntry e = apps.get(pos);
                if (Apps.launch(AppDrawerActivity.this, e.pkg, e.cls)) finish();
            }
        });
        grid.setOnItemLongClickListener(new AdapterView.OnItemLongClickListener() {
            @Override
            public boolean onItemLongClick(AdapterView<?> p, View v, int pos, long id) {
                Apps.openAppInfo(AppDrawerActivity.this, apps.get(pos).pkg);
                return true;
            }
        });

        new Thread(new Runnable() {
            @Override
            public void run() {
                final List<Apps.AppEntry> list = Apps.list(AppDrawerActivity.this);
                for (Apps.AppEntry e : list) e.icon(AppDrawerActivity.this);
                runOnUiThread(new Runnable() {
                    @Override
                    public void run() {
                        apps.clear();
                        apps.addAll(list);
                        adapter.notifyDataSetChanged();
                    }
                });
            }
        }).start();
    }
}
