package com.gladius.carlauncher;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Context;
import android.content.DialogInterface;
import android.content.Intent;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.RadialGradient;
import android.graphics.Shader;
import android.graphics.drawable.ColorDrawable;
import android.net.Uri;
import android.os.Bundle;
import android.text.Editable;
import android.text.InputType;
import android.text.TextWatcher;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.animation.AlphaAnimation;
import android.view.animation.AnimationSet;
import android.view.animation.DecelerateInterpolator;
import android.view.animation.GridLayoutAnimationController;
import android.view.animation.TranslateAnimation;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputMethodManager;
import android.widget.AbsListView;
import android.widget.AdapterView;
import android.widget.BaseAdapter;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.GridView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/** All installed apps, as glass tiles on a dark glowing background, with search. */
public class AppDrawerActivity extends Activity {

    private final List<Apps.AppEntry> all = new ArrayList<>();
    private final List<Apps.AppEntry> shown = new ArrayList<>();
    private BaseAdapter adapter;
    private GridView grid;
    private EditText search;
    private View clear;
    private TextView count, empty;
    private int accent;
    private boolean animated;

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        Ui.initFonts();
        Ui.scaleFromDisplay(this);
        Ui.darkWindow(this);
        accent = Prefs.accent(this);

        FrameLayout root = new FrameLayout(this);
        root.setBackgroundColor(0xFF0A0B0F);
        root.addView(glowView(), Ui.fill());
        setContentView(root);

        LinearLayout col = Ui.col(this);
        Ui.pad(col, 24, 14, 24, 0);
        // Keeps the search box from grabbing focus (and the keyboard) on open.
        col.setFocusableInTouchMode(true);
        root.addView(col, Ui.fill());

        col.addView(header(), Ui.ll(Ui.MATCH, 52));

        FrameLayout body = new FrameLayout(this);
        col.addView(body, Ui.margins(Ui.ll(Ui.MATCH, 0, 1), 0, 10, 0, 0));

        grid = new GridView(this);
        grid.setNumColumns(GridView.AUTO_FIT);
        grid.setColumnWidth(Ui.px(118));
        grid.setStretchMode(GridView.STRETCH_COLUMN_WIDTH);
        grid.setVerticalSpacing(Ui.px(4));
        grid.setSelector(new ColorDrawable(Color.TRANSPARENT));
        grid.setDrawSelectorOnTop(false);
        grid.setClipToPadding(false);
        grid.setVerticalScrollBarEnabled(false);
        grid.setVerticalFadingEdgeEnabled(true);
        grid.setFadingEdgeLength(Ui.px(26));
        Ui.pad(grid, 0, 8, 0, 20);
        body.addView(grid, Ui.fill());

        empty = Ui.text(this, 15, 0x80FFFFFF, Ui.medium);
        empty.setGravity(Gravity.CENTER);
        empty.setText("No apps match");
        empty.setVisibility(View.GONE);
        body.addView(empty, new FrameLayout.LayoutParams(Ui.MATCH, Ui.px(120), Gravity.TOP));

        adapter = new BaseAdapter() {
            @Override
            public int getCount() {
                return shown.size();
            }

            @Override
            public Object getItem(int i) {
                return shown.get(i);
            }

            @Override
            public long getItemId(int i) {
                return i;
            }

            @Override
            public View getView(int i, View convert, ViewGroup parent) {
                Cell cell = convert instanceof Cell ? (Cell) convert : new Cell(AppDrawerActivity.this);
                Apps.AppEntry e = shown.get(i);
                cell.icon.setIcon(e.icon(AppDrawerActivity.this));
                cell.label.setText(e.label);
                return cell;
            }
        };
        grid.setAdapter(adapter);
        grid.setOnItemClickListener(new AdapterView.OnItemClickListener() {
            @Override
            public void onItemClick(AdapterView<?> p, View v, int pos, long id) {
                open(shown.get(pos));
            }
        });
        grid.setOnItemLongClickListener(new AdapterView.OnItemLongClickListener() {
            @Override
            public boolean onItemLongClick(AdapterView<?> p, View v, int pos, long id) {
                appMenu(shown.get(pos));
                return true;
            }
        });
        grid.setOnScrollListener(new AbsListView.OnScrollListener() {
            @Override
            public void onScrollStateChanged(AbsListView v, int state) {
                if (state != SCROLL_STATE_IDLE) hideKeyboard();
            }

            @Override
            public void onScroll(AbsListView v, int first, int visible, int total) {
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
                        all.clear();
                        all.addAll(list);
                        filter();
                    }
                });
            }
        }).start();
    }

    @Override
    public void finish() {
        super.finish();
        overridePendingTransition(android.R.anim.fade_in, android.R.anim.fade_out);
    }

    @Override
    public void onBackPressed() {
        if (search != null && search.getText().length() > 0) {
            search.setText("");
            return;
        }
        super.onBackPressed();
    }

    // ------------------------------------------------------------------ header

    private View header() {
        LinearLayout row = Ui.row(this);

        View back = roundButton("back", 20);
        back.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                finish();
            }
        });
        row.addView(back, Ui.ll(46, 46));

        LinearLayout titles = Ui.col(this);
        TextView t = Ui.text(this, 26, 0xFFFFFFFF, Ui.bold);
        t.setText("Apps");
        titles.addView(t);
        count = Ui.text(this, 12.5f, 0x80FFFFFF, Ui.medium);
        count.setText(" ");
        titles.addView(count, Ui.margins(Ui.ll(Ui.WRAP, Ui.WRAP), 0, 4, 0, 0));
        row.addView(titles, Ui.margins(Ui.ll(0, Ui.WRAP, 1), 16, 0, 12, 0));

        row.addView(searchBox(), Ui.ll(340, 46));

        View gear = roundButton("settings", 21);
        gear.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                hideKeyboard();
                startActivity(new Intent(AppDrawerActivity.this, SettingsActivity.class));
            }
        });
        row.addView(gear, Ui.margins(Ui.ll(46, 46), 10, 0, 0, 0));
        return row;
    }

    private View roundButton(String glyph, float size) {
        FrameLayout b = new FrameLayout(this);
        b.setBackground(glass(23));
        b.addView(Ui.glyph(this, glyph, 0xFFFFFFFF, 46, size), Ui.fill());
        Ui.pressable(b);
        return b;
    }

    private View searchBox() {
        LinearLayout box = Ui.row(this);
        box.setBackground(glass(23));
        Ui.pad(box, 16, 0, 8, 0);
        box.addView(Ui.glyph(this, "search", 0x99FFFFFF, 18, 17), Ui.ll(18, 18));

        search = new EditText(this);
        search.setBackground(null);
        search.setPadding(0, 0, 0, 0);
        search.setSingleLine(true);
        search.setTextSize(TypedValue.COMPLEX_UNIT_PX, Ui.px(15));
        search.setTextColor(0xFFFFFFFF);
        search.setHintTextColor(0x73FFFFFF);
        search.setTypeface(Ui.medium);
        search.setHint("Search apps");
        search.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        search.setImeOptions(EditorInfo.IME_ACTION_GO | EditorInfo.IME_FLAG_NO_EXTRACT_UI);
        search.addTextChangedListener(new TextWatcher() {
            @Override
            public void beforeTextChanged(CharSequence s, int st, int c, int a) {
            }

            @Override
            public void onTextChanged(CharSequence s, int st, int b, int c) {
            }

            @Override
            public void afterTextChanged(Editable s) {
                filter();
            }
        });
        search.setOnEditorActionListener(new TextView.OnEditorActionListener() {
            @Override
            public boolean onEditorAction(TextView v, int action, KeyEvent ev) {
                if (!shown.isEmpty() && search.getText().length() > 0) open(shown.get(0));
                return true;
            }
        });
        box.addView(search, Ui.margins(Ui.ll(0, Ui.MATCH, 1), 10, 0, 4, 0));

        FrameLayout x = new FrameLayout(this);
        x.setBackground(Ui.oval(0x26FFFFFF));
        x.addView(Ui.glyph(this, "x", 0xFFFFFFFF, 26, 13), Ui.fill());
        x.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                search.setText("");
            }
        });
        x.setVisibility(View.GONE);
        Ui.pressable(x);
        box.addView(x, Ui.ll(26, 26));
        clear = x;
        return box;
    }

    private static android.graphics.drawable.GradientDrawable glass(float radius) {
        android.graphics.drawable.GradientDrawable g = new android.graphics.drawable.GradientDrawable(
                android.graphics.drawable.GradientDrawable.Orientation.TL_BR, new int[]{0x2EFFFFFF, 0x14FFFFFF});
        g.setCornerRadius(Ui.px(radius));
        g.setStroke(Math.max(1, Ui.px(1)), 0x29FFFFFF);
        return g;
    }

    // ------------------------------------------------------------------ list

    private void filter() {
        String q = search == null ? "" : search.getText().toString().trim().toLowerCase(Locale.getDefault());
        shown.clear();
        if (q.length() == 0) {
            shown.addAll(all);
        } else {
            // Names that start with the text first, then names that contain it.
            List<Apps.AppEntry> later = new ArrayList<>();
            for (Apps.AppEntry e : all) {
                String l = e.label.toLowerCase(Locale.getDefault());
                if (l.startsWith(q) || l.contains(" " + q)) shown.add(e);
                else if (l.contains(q)) later.add(e);
            }
            shown.addAll(later);
        }
        if (clear != null) clear.setVisibility(q.length() > 0 ? View.VISIBLE : View.GONE);
        int n = all.size();
        count.setText(q.length() > 0 ? shown.size() + " of " + n + " apps" : n + (n == 1 ? " app" : " apps"));
        empty.setVisibility(shown.isEmpty() && !all.isEmpty() ? View.VISIBLE : View.GONE);
        if (!animated && !shown.isEmpty()) {
            animated = true;
            grid.setLayoutAnimation(entrance());
        }
        adapter.notifyDataSetChanged();
    }

    /** Tiles fade in and rise a little, row by row, when the menu opens. */
    private GridLayoutAnimationController entrance() {
        AnimationSet set = new AnimationSet(true);
        AlphaAnimation fade = new AlphaAnimation(0f, 1f);
        TranslateAnimation rise = new TranslateAnimation(0, 0, Ui.px(18), 0);
        set.addAnimation(fade);
        set.addAnimation(rise);
        set.setDuration(260);
        set.setInterpolator(new DecelerateInterpolator());
        GridLayoutAnimationController c = new GridLayoutAnimationController(set, 0.08f, 0.18f);
        c.setDirection(GridLayoutAnimationController.DIRECTION_TOP_TO_BOTTOM
                | GridLayoutAnimationController.DIRECTION_LEFT_TO_RIGHT);
        return c;
    }

    private void open(Apps.AppEntry e) {
        hideKeyboard();
        if (Apps.launch(this, e.pkg, e.cls)) finish();
    }

    private void appMenu(final Apps.AppEntry e) {
        new AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert)
                .setTitle(e.label)
                .setItems(new String[]{"Open", "App info", "Uninstall"}, new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface d, int which) {
                        if (which == 0) {
                            open(e);
                        } else if (which == 1) {
                            Apps.openAppInfo(AppDrawerActivity.this, e.pkg);
                        } else {
                            try {
                                startActivity(new Intent(Intent.ACTION_DELETE, Uri.parse("package:" + e.pkg)));
                            } catch (Exception ex) {
                                Apps.openAppInfo(AppDrawerActivity.this, e.pkg);
                            }
                        }
                    }
                })
                .show();
    }

    private void hideKeyboard() {
        if (search == null) return;
        InputMethodManager im = (InputMethodManager) getSystemService(Context.INPUT_METHOD_SERVICE);
        if (im != null) im.hideSoftInputFromWindow(search.getWindowToken(), 0);
        search.clearFocus();
    }

    @Override
    protected void onResume() {
        super.onResume();
        // Picks up apps installed or removed while the menu was in the background.
        if (!all.isEmpty()) {
            new Thread(new Runnable() {
                @Override
                public void run() {
                    final List<Apps.AppEntry> list = Apps.list(AppDrawerActivity.this);
                    if (list.size() == all.size()) return;
                    for (Apps.AppEntry e : list) e.icon(AppDrawerActivity.this);
                    runOnUiThread(new Runnable() {
                        @Override
                        public void run() {
                            all.clear();
                            all.addAll(list);
                            filter();
                        }
                    });
                }
            }).start();
        }
    }

    /** Soft coloured light behind the tiles, matching the home screen. */
    private View glowView() {
        return new View(this) {
            private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);

            private void glow(Canvas c, float x, float y, float r, int color) {
                p.setShader(new RadialGradient(x, y, r, color, 0x00000000, Shader.TileMode.CLAMP));
                c.drawCircle(x, y, r, p);
            }

            @Override
            protected void onDraw(Canvas c) {
                float w = getWidth(), h = getHeight();
                glow(c, w * 0.90f, h * 0.05f, w * 0.45f, 0x405E5CE6);
                glow(c, w * 0.78f, h * 1.02f, w * 0.40f, Ui.alpha(accent, 0x30));
                glow(c, w * 0.06f, h * 0.70f, w * 0.34f, 0x260A84FF);
                p.setShader(new LinearGradient(0, 0, 0, h, new int[]{0x00000000, 0x00000000, 0x66000000},
                        new float[]{0f, 0.6f, 1f}, Shader.TileMode.CLAMP));
                c.drawRect(0, 0, w, h, p);
                p.setShader(null);
            }
        };
    }

    /** One grid cell: the icon tile and its name. Shrinks a little while pressed. */
    private static final class Cell extends LinearLayout {
        final AppIconView icon;
        final TextView label;

        Cell(Context c) {
            super(c);
            setOrientation(VERTICAL);
            setGravity(Gravity.CENTER_HORIZONTAL);
            Ui.pad(this, 6, 10, 6, 10);
            icon = new AppIconView(c);
            addView(icon, Ui.ll(66, 66));
            label = Ui.text(c, 13, 0xE6FFFFFF, Ui.medium);
            label.setGravity(Gravity.CENTER);
            label.setShadowLayer(Ui.px(3), 0, Ui.px(1), 0x80000000);
            addView(label, Ui.margins(Ui.ll(Ui.MATCH, Ui.WRAP), 0, 9, 0, 0));
        }

        @Override
        public void setPressed(boolean pressed) {
            super.setPressed(pressed);
            float s = pressed ? 0.9f : 1f;
            icon.animate().scaleX(s).scaleY(s).setDuration(pressed ? 90 : 160).start();
        }
    }
}
