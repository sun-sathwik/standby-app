package com.sath.aura;

import android.Manifest;
import android.animation.Animator;
import android.animation.AnimatorListenerAdapter;
import android.app.Activity;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.RenderEffect;
import android.graphics.Shader;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Parcelable;
import android.text.Editable;
import android.text.InputType;
import android.text.TextWatcher;
import android.view.GestureDetector;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowInsets;
import android.view.animation.DecelerateInterpolator;
import android.view.animation.PathInterpolator;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputMethodManager;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import java.util.ArrayList;
import java.util.Calendar;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static com.sath.aura.U.DIM;
import static com.sath.aura.U.INK;
import static com.sath.aura.U.MP;
import static com.sath.aura.U.WC;
import static com.sath.aura.U.dp;

public class MainActivity extends Activity {
    private static final int REQ_IMPORT = 1, REQ_LYRICS = 2, REQ_SCAN = 3, REQ_NOTIF = 4;

    Library lib;
    Player pl;
    FrameLayout root, content, pageHost, sheetLayer;
    Views.Bg bg;
    Glass.Pane nav, mini;
    int topInset, botInset, imeInset;
    int accent = U.ACCENT;
    static final String THEME_KEY = "glassTheme";
    int tab;
    final ArrayList<ArrayList<Page>> stacks = new ArrayList<>();
    final ArrayList<Object[]> titleViews = new ArrayList<>();
    Page shown;
    Song lyricsFor;

    // ================================================================== lifecycle

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        U.init(this);
        U.GLASS = getSharedPreferences("ui", MODE_PRIVATE).getBoolean(THEME_KEY, true);
        accent = U.GLASS ? U.ACCENT : U.GREEN;
        Art.ctx = getApplicationContext();
        lib = Library.get(this);
        pl = Player.get(this);

        Window w = getWindow();
        w.setStatusBarColor(Color.TRANSPARENT);
        w.setNavigationBarColor(Color.TRANSPARENT);
        if (Build.VERSION.SDK_INT >= 29) w.setNavigationBarContrastEnforced(false);
        if (Build.VERSION.SDK_INT >= 30) w.setDecorFitsSystemWindows(false);
        else w.getDecorView().setSystemUiVisibility(View.SYSTEM_UI_FLAG_LAYOUT_STABLE
                | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN | View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION);

        buildShell();
        setContentView(root);

        stacks.add(list(new HomePage()));
        stacks.add(list(new SearchPage()));
        stacks.add(list(new LibraryPage()));
        stacks.add(list(new DownloadsPage()));

        lib.listeners.add(onLib);
        lib.dlListeners.add(onDl);
        pl.listeners.add(onPlayer);
        pl.restore();
        selectTab(0, false);
        onPlayer.run();
        handleIntent(getIntent());

        if (Build.VERSION.SDK_INT >= 33 && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
                && !getSharedPreferences("ui", MODE_PRIVATE).getBoolean("askedNotif", false)) {
            getSharedPreferences("ui", MODE_PRIVATE).edit().putBoolean("askedNotif", true).apply();
            requestPermissions(new String[]{Manifest.permission.POST_NOTIFICATIONS}, REQ_NOTIF);
        }
    }

    private static ArrayList<Page> list(Page p) { ArrayList<Page> l = new ArrayList<>(); l.add(p); return l; }

    @Override protected void onNewIntent(Intent i) { super.onNewIntent(i); setIntent(i); handleIntent(i); }

    @Override protected void onResume() {
        super.onResume();
        bg.setRunning(!npOpen);
        U.MAIN.removeCallbacks(ticker);
        U.MAIN.post(ticker);
    }

    @Override protected void onPause() {
        super.onPause();
        bg.setRunning(false);
        U.MAIN.removeCallbacks(ticker);
        pl.persistQueue();
    }

    @Override protected void onDestroy() {
        lib.listeners.remove(onLib);
        lib.dlListeners.remove(onDl);
        pl.listeners.remove(onPlayer);
        U.MAIN.removeCallbacks(ticker);
        super.onDestroy();
    }

    @Override public void onBackPressed() {
        if (lyrOpen) { closeLyrics(); return; }
        if (sheetOpen) { closeSheet(); return; }
        if (npOpen) { closeNp(); return; }
        ArrayList<Page> st = stacks.get(tab);
        if (st.size() > 1) { st.remove(st.size() - 1); render(true); return; }
        if (tab != 0) { selectTab(0, true); return; }
        super.onBackPressed();
    }

    // ================================================================== intents: share a link or a file to Aura

    private void handleIntent(Intent i) {
        if (i == null) return;
        // Shortcuts (also used by the automated screen test): theme, tab, play, open, sheet, q
        String theme = i.getStringExtra("theme");
        if (theme != null) {
            i.removeExtra("theme");
            boolean g = !theme.equals("classic");
            if (g != U.GLASS) {
                getSharedPreferences("ui", MODE_PRIVATE).edit().putBoolean(THEME_KEY, g).commit();
                AuraWidget.push(this, true);
                recreate();
                return;
            }
        }
        if (i.hasExtra("tab")) {
            if (sheetOpen) closeSheet();
            closeNpQuiet();
            selectTab(i.getIntExtra("tab", 0), false);
            i.removeExtra("tab");
        }
        String play = i.getStringExtra("play");
        if (play != null) {
            Library.Group g = resolve(play);
            if (g != null && !g.songs.isEmpty()) pl.playList(g.songs, 0, g.title, false);
            i.removeExtra("play");
        }
        String openKey = i.getStringExtra("open");
        if (openKey != null) { open(new ListPage(openKey)); i.removeExtra("open"); }
        String q = i.getStringExtra("q");
        if (q != null && top() instanceof SearchPage) { ((SearchPage) top()).field.setText(q); i.removeExtra("q"); }
        final String sheet = i.getStringExtra("sheet");
        if (sheet != null) {
            i.removeExtra("sheet");
            U.MAIN.postDelayed(() -> {
                if (sheet.equals("queue")) queueSheet();
                else if (sheet.equals("settings")) settingsSheet();
                else if (sheet.equals("song") && pl.cur() != null) songMenu(pl.cur(), null, pl.queue);
                else if (sheet.equals("scan")) askScan();
                else if (sheet.equals("lyrics")) openLyrics();
                else if (sheet.equals("widgets")) widgetSheet();
            }, 300);
        }
        if (i.getBooleanExtra("nowPlaying", false)) { U.MAIN.postDelayed(this::openNp, 200); i.removeExtra("nowPlaying"); return; }
        String a = i.getAction();
        ArrayList<Uri> files = new ArrayList<>();
        String link = null;
        if (Intent.ACTION_SEND.equals(a)) {
            Uri u = getParcelable(i);
            if (u != null) files.add(u);
            else link = findLink(i.getStringExtra(Intent.EXTRA_TEXT));
        } else if (Intent.ACTION_SEND_MULTIPLE.equals(a)) {
            ArrayList<Parcelable> ps = i.getParcelableArrayListExtra(Intent.EXTRA_STREAM);
            if (ps != null) for (Parcelable p : ps) if (p instanceof Uri) files.add((Uri) p);
        } else if (Intent.ACTION_VIEW.equals(a) && i.getData() != null) {
            Uri u = i.getData();
            if ("http".equals(u.getScheme()) || "https".equals(u.getScheme())) link = u.toString();
            else files.add(u);
        }
        i.setAction(null);
        if (link != null) {
            selectTab(3, true);
            lib.download(link);
            toast("Downloading…");
        } else if (!files.isEmpty()) {
            selectTab(3, true);
            importFiles(files);
        }
    }

    @SuppressWarnings("deprecation")
    private static Uri getParcelable(Intent i) {
        Parcelable p = i.getParcelableExtra(Intent.EXTRA_STREAM);
        return p instanceof Uri ? (Uri) p : null;
    }

    static String findLink(String text) {
        if (text == null) return null;
        Matcher m = Pattern.compile("https?://\\S+").matcher(text);
        return m.find() ? m.group() : null;
    }

    private void importFiles(List<Uri> files) {
        toast("Adding " + U.plural(files.size(), "song") + "…");
        lib.importUris(files, (n, err) -> {
            if (n > 0) toast("Added " + U.plural(n, "song"));
            else toast(err == null ? "Nothing was added." : err);
        });
    }

    @Override protected void onActivityResult(int req, int res, Intent data) {
        super.onActivityResult(req, res, data);
        if (res != RESULT_OK || data == null) return;
        if (req == REQ_IMPORT) {
            ArrayList<Uri> uris = new ArrayList<>();
            if (data.getClipData() != null) {
                ClipData cd = data.getClipData();
                for (int k = 0; k < cd.getItemCount(); k++) uris.add(cd.getItemAt(k).getUri());
            } else if (data.getData() != null) uris.add(data.getData());
            if (!uris.isEmpty()) importFiles(uris);
        } else if (req == REQ_LYRICS && lyricsFor != null && data.getData() != null) {
            String txt = lib.readText(data.getData());
            if (txt == null || txt.trim().isEmpty()) toast("That file had no text.");
            else { lib.setLyrics(lyricsFor, txt); toast("Lyrics added"); refreshNp(); }
        }
    }

    @Override public void onRequestPermissionsResult(int req, String[] perms, int[] res) {
        super.onRequestPermissionsResult(req, perms, res);
        if (req == REQ_SCAN) {
            if (res.length > 0 && res[0] == PackageManager.PERMISSION_GRANTED) scanPhone();
            else toast("Aura needs music access to find songs on your phone.");
        }
    }

    void pickFiles() {
        Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("audio/*")
                .putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true);
        try { startActivityForResult(i, REQ_IMPORT); } catch (Exception e) { toast("No file picker on this phone."); }
    }

    void askScan() {
        String perm = Build.VERSION.SDK_INT >= 33 ? Manifest.permission.READ_MEDIA_AUDIO : Manifest.permission.READ_EXTERNAL_STORAGE;
        if (checkSelfPermission(perm) == PackageManager.PERMISSION_GRANTED) scanPhone();
        else requestPermissions(new String[]{perm}, REQ_SCAN);
    }

    void scanPhone() {
        toast("Looking for music on your phone…");
        lib.scanPhone((n, err) -> toast(err != null ? "Couldn't scan: " + err : n == 0 ? "No new songs found." : "Found " + U.plural(n, "new song")));
    }

    void toast(String s) { Toast.makeText(this, s, Toast.LENGTH_SHORT).show(); }

    // ================================================================== shell: background, pages, glass nav, mini player

    LinearLayout navRow;
    View navBubble;
    final ImageView[] navIcons = new ImageView[4];
    final TextView[] navLabels = new TextView[4];
    ImageView miniArt, miniPlay, miniHeart;
    TextView miniTitle, miniSub;
    Views.Line miniLine;

    private void buildShell() {
        root = new FrameLayout(this);
        root.setBackgroundColor(U.BG);
        content = new FrameLayout(this);
        bg = new Views.Bg(this);
        content.addView(bg, new FrameLayout.LayoutParams(MP, MP));
        pageHost = new FrameLayout(this);
        content.addView(pageHost, new FrameLayout.LayoutParams(MP, MP));
        root.addView(content, new FrameLayout.LayoutParams(MP, MP));

        // ---- mini player
        mini = new Glass.Pane(this, content, 20, 0x14FFFFFF, 1f);
        LinearLayout mr = U.row(this);
        mr.setPadding(dp(8), dp(8), dp(6), dp(8));
        miniArt = new ImageView(this);
        U.round(miniArt, dp(9));
        mr.addView(miniArt, U.lp(dp(44), dp(44)));
        LinearLayout mc = U.col(this);
        mc.setPadding(dp(11), 0, dp(4), 0);
        miniTitle = U.line(this, "", 15, INK, U.MED);
        miniSub = U.line(this, "", 13, DIM, U.REG);
        mc.addView(miniTitle);
        mc.addView(miniSub, U.lpm(WC, WC, 0, dp(3), 0, 0));
        mr.addView(mc, U.lp(0, WC, 1));
        miniHeart = U.icon(this, Ic.HEART, INK, 44, 11);
        miniHeart.setOnClickListener(v -> { Song s = pl.cur(); if (s != null) like(s, !s.liked); });
        mr.addView(miniHeart);
        miniPlay = U.icon(this, Ic.PLAY, INK, 44, 10);
        miniPlay.setOnClickListener(v -> pl.toggle());
        mr.addView(miniPlay);
        mini.addView(mr, new FrameLayout.LayoutParams(MP, MP));
        miniLine = new Views.Line(this, 0xFFFFFFFF);
        FrameLayout.LayoutParams ll = U.flp(MP, dp(2), Gravity.BOTTOM);
        ll.setMargins(dp(16), 0, dp(16), dp(1));
        mini.addView(miniLine, ll);
        mini.setOnClickListener(v -> openNp());
        final GestureDetector mg = new GestureDetector(this, new GestureDetector.SimpleOnGestureListener() {
            @Override public boolean onFling(MotionEvent e1, MotionEvent e2, float vx, float vy) {
                if (Math.abs(vx) > Math.abs(vy) && Math.abs(vx) > 600) { if (vx < 0) pl.next(false); else pl.prev(); return true; }
                if (vy < -600) { openNp(); return true; }
                return false;
            }
        });
        mr.setOnTouchListener((v, e) -> { mg.onTouchEvent(e); return false; });
        mr.setOnClickListener(v -> openNp());
        mini.setVisibility(View.GONE);
        root.addView(mini, U.flp(MP, dp(62), Gravity.BOTTOM));

        // ---- floating glass tab bar
        nav = new Glass.Pane(this, content, 34, 0x10FFFFFF, 1f);
        navBubble = new View(this);
        navBubble.setBackground(new Glass.Bg(30, 0x22FFFFFF, 0.9f));
        nav.addView(navBubble, U.flp(0, MP, Gravity.START));
        navRow = U.row(this);
        int[] ic = {Ic.HOME, Ic.SEARCH, Ic.LIB, Ic.DL};
        String[] lb = {"Home", "Search", "Library", "Downloads"};
        for (int i = 0; i < 4; i++) {
            final int t = i;
            LinearLayout it = U.col(this);
            it.setGravity(Gravity.CENTER);
            navIcons[i] = new ImageView(this);
            navIcons[i].setImageDrawable(new Ic(ic[i], DIM));
            it.addView(navIcons[i], U.lp(dp(24), dp(24)));
            navLabels[i] = U.text(this, lb[i], 11, DIM, U.MED);
            it.addView(navLabels[i], U.lpm(WC, WC, 0, dp(4), 0, 0));
            it.setOnClickListener(v -> {
                if (tab == t) { // tap again: back to the top of this tab
                    ArrayList<Page> st = stacks.get(t);
                    if (st.size() > 1) { while (st.size() > 1) st.remove(st.size() - 1); render(true); }
                    else if (shown != null && shown.sv != null) shown.sv.smoothScrollTo(0, 0);
                } else selectTab(t, true);
            });
            U.press(it);
            navRow.addView(it, U.lp(0, MP, 1));
        }
        nav.addView(navRow, new FrameLayout.LayoutParams(MP, MP));
        root.addView(nav, U.flp(MP, dp(66), Gravity.BOTTOM));

        if (!U.GLASS) {
            nav.flat = new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, new int[]{0x00121212, 0xE6000000, 0xFF000000});
            navBubble.setVisibility(View.GONE);
            GradientDrawable mf = new GradientDrawable();
            mf.setColor(0xFF2A2A2A);
            mf.setCornerRadius(dp(8));
            mini.flat = mf;
        }
        buildNp();
        sheetLayer = new FrameLayout(this);
        sheetLayer.setVisibility(View.GONE);
        root.addView(sheetLayer, new FrameLayout.LayoutParams(MP, MP));
        buildLyrics();

        root.setOnApplyWindowInsetsListener((v, ins) -> {
            int t, bt, ime = 0;
            if (Build.VERSION.SDK_INT >= 30) {
                android.graphics.Insets s = ins.getInsets(WindowInsets.Type.systemBars() | WindowInsets.Type.displayCutout());
                t = s.top; bt = s.bottom;
                ime = ins.getInsets(WindowInsets.Type.ime()).bottom;
            } else {
                t = ins.getSystemWindowInsetTop();
                bt = ins.getStableInsetBottom();
                ime = Math.max(0, ins.getSystemWindowInsetBottom() - bt);
            }
            boolean changed = t != topInset || bt != botInset;
            topInset = t; botInset = bt; imeInset = ime;
            layoutChrome();
            if (changed) { render(false); layoutNp(); }
            return ins;
        });
    }

    int chromeBottom() {
        int h = U.GLASS ? botInset + dp(10) + dp(66) + dp(12) : botInset + dp(66) + dp(12);
        if (pl.cur() != null) h += dp(62) + dp(8);
        return h;
    }

    void layoutChrome() {
        boolean typing = imeInset > dp(80);
        FrameLayout.LayoutParams n = (FrameLayout.LayoutParams) nav.getLayoutParams();
        FrameLayout.LayoutParams m = (FrameLayout.LayoutParams) mini.getLayoutParams();
        if (U.GLASS) {
            n.setMargins(dp(14), 0, dp(14), botInset + dp(10));
            m.setMargins(dp(10), 0, dp(10), botInset + dp(10) + dp(66) + dp(8));
        } else { // classic: bar across the whole bottom edge, player resting just above it
            n.setMargins(0, 0, 0, 0);
            n.height = dp(66) + botInset;
            nav.setPadding(0, dp(4), 0, botInset);
            m.setMargins(dp(8), 0, dp(8), botInset + dp(66) + dp(2));
        }
        nav.setLayoutParams(n);
        mini.setLayoutParams(m);
        nav.setVisibility(typing ? View.GONE : View.VISIBLE);
        mini.setVisibility(typing || pl.cur() == null ? View.GONE : View.VISIBLE);
        if (sheetPane != null) sheetPane.setTranslationY(-Math.max(0, imeInset - botInset));
        if (shown != null && shown.body != null) shown.body.setPadding(0, topInset + dp(14), 0, typing ? imeInset + dp(20) : chromeBottom());
        moveBubble(false);
    }

    void selectTab(int t, boolean animate) {
        if (shown != null && shown.sv != null) shown.scroll = shown.sv.getScrollY();
        tab = t;
        for (int i = 0; i < 4; i++) {
            int c = i == t ? INK : DIM;
            ((Ic) navIcons[i].getDrawable()).setColor(c);
            navLabels[i].setTextColor(c);
        }
        moveBubble(animate);
        render(false);
    }

    void moveBubble(boolean animate) {
        nav.post(() -> {
            int w = navRow.getWidth() / 4;
            if (w == 0) return;
            FrameLayout.LayoutParams p = (FrameLayout.LayoutParams) navBubble.getLayoutParams();
            if (p.width != w - dp(8)) {
                p.width = w - dp(8);
                p.topMargin = dp(5);
                p.bottomMargin = dp(5);
                navBubble.setLayoutParams(p);
            }
            float x = w * tab + dp(4);
            if (animate) navBubble.animate().translationX(x).setDuration(380)
                    .setInterpolator(new PathInterpolator(0.3f, 1.35f, 0.4f, 1f)).start();
            else navBubble.setTranslationX(x);
        });
    }

    // ================================================================== pages

    abstract class Page {
        ScrollView sv;
        LinearLayout body;
        int scroll;

        abstract void fill(LinearLayout b);

        void refresh() { full(); }

        void full() {
            body.removeAllViews();
            fill(body);
        }
    }

    Page top() { ArrayList<Page> st = stacks.get(tab); return st.get(st.size() - 1); }

    void open(Page p) {
        if (shown != null && shown.sv != null) shown.scroll = shown.sv.getScrollY();
        stacks.get(tab).add(p);
        render(true);
    }

    void render(boolean animate) {
        Page p = top();
        if (p.sv == null) {
            p.sv = new ScrollView(this);
            p.sv.setVerticalScrollBarEnabled(false);
            p.sv.setOverScrollMode(View.OVER_SCROLL_NEVER);
            p.sv.setClipToPadding(false);
            p.body = U.col(this);
            p.sv.addView(p.body, new FrameLayout.LayoutParams(MP, WC));
            p.sv.setOnScrollChangeListener((v, x, y, ox, oy) -> Glass.invalidateAll());
        }
        boolean same = shown == p;
        int y = same ? p.sv.getScrollY() : p.scroll;
        titleViews.clear();
        p.body.setPadding(0, topInset + dp(14), 0, chromeBottom());
        p.full();
        if (!same) {
            pageHost.removeAllViews();
            if (p.sv.getParent() != null) ((ViewGroup) p.sv.getParent()).removeView(p.sv);
            pageHost.addView(p.sv, new FrameLayout.LayoutParams(MP, MP));
            if (animate) {
                p.sv.setAlpha(0f);
                p.sv.setTranslationX(dp(18));
                p.sv.animate().alpha(1f).translationX(0).setDuration(220).setInterpolator(new DecelerateInterpolator()).start();
            }
        }
        shown = p;
        final int fy = y;
        p.sv.post(() -> p.sv.scrollTo(0, fy));
    }

    final Runnable onLib = () -> {
        if (shown != null) {
            int y = shown.sv.getScrollY();
            titleViews.clear();
            shown.refresh();
            shown.sv.post(() -> shown.sv.scrollTo(0, y));
        }
        updateMini();
        refreshNp();
    };

    final Runnable onDl = () -> { if (shown instanceof DownloadsPage) ((DownloadsPage) shown).updateDownloads(); };

    // ---------------------------------------------------------------- building blocks

    TextView h1(LinearLayout b, String s) {
        TextView t = U.text(this, s, 28, INK, U.BOLD);
        t.setPadding(dp(18), dp(6), dp(18), dp(12));
        b.addView(t);
        return t;
    }

    TextView section(LinearLayout b, String s) {
        TextView t = U.text(this, s, 21, INK, U.BOLD);
        t.setPadding(dp(18), dp(24), dp(18), dp(12));
        b.addView(t);
        return t;
    }

    TextView note(LinearLayout b, String s) {
        TextView t = U.text(this, s, 14, DIM, U.REG);
        t.setLineSpacing(0, 1.25f);
        t.setPadding(dp(18), dp(2), dp(18), dp(8));
        b.addView(t);
        return t;
    }

    static RippleDrawable ripple(float r) {
        GradientDrawable mask = new GradientDrawable();
        mask.setColor(0xFFFFFFFF);
        mask.setCornerRadius(r);
        return new RippleDrawable(ColorStateList.valueOf(0x22FFFFFF), null, mask);
    }

    /** Pill button: glass, or filled with the accent for the main action. */
    View pill(String label, int icon, boolean primary, View.OnClickListener l) {
        LinearLayout p = U.row(this);
        p.setGravity(Gravity.CENTER);
        p.setPadding(dp(18), 0, dp(18), 0);
        int fg = primary ? 0xFF0B0B12 : INK;
        if (primary) {
            GradientDrawable g = new GradientDrawable(GradientDrawable.Orientation.TL_BR,
                    new int[]{U.GLASS ? U.mix(accent, 0xFFFFFFFF, 0.35f) : accent, accent});
            g.setCornerRadius(dp(100));
            p.setBackground(g);
        } else p.setBackground(Glass.Bg.pill());
        p.setForeground(ripple(dp(100)));
        if (icon != 0) {
            ImageView iv = new ImageView(this);
            iv.setImageDrawable(new Ic(icon, fg));
            p.addView(iv, U.lpm(dp(18), dp(18), 0, 0, dp(8), 0));
        }
        p.addView(U.text(this, label, 14.5f, fg, U.MED));
        p.setOnClickListener(l);
        U.press(p);
        p.setLayoutParams(U.lp(WC, dp(44)));
        return p;
    }

    View circle(int icon, int sizeDp, int bgColor, int fg, View.OnClickListener l) {
        ImageView iv = new ImageView(this);
        iv.setImageDrawable(new Ic(icon, fg));
        int pad = sizeDp / 4;
        iv.setPadding(dp(pad), dp(pad), dp(pad), dp(pad));
        if (bgColor == 0) iv.setBackground(new Glass.Bg(100, 0x1AFFFFFF, 1f));
        else {
            GradientDrawable g = new GradientDrawable(GradientDrawable.Orientation.TL_BR,
                    new int[]{U.GLASS ? U.mix(bgColor, 0xFFFFFFFF, 0.4f) : bgColor, bgColor});
            g.setShape(GradientDrawable.OVAL);
            iv.setBackground(g);
            iv.setElevation(dp(6));
        }
        iv.setOnClickListener(l);
        U.press(iv);
        iv.setLayoutParams(U.lp(dp(sizeDp), dp(sizeDp)));
        return iv;
    }

    View backBar(LinearLayout b) {
        LinearLayout r = U.row(this);
        r.setPadding(dp(10), 0, dp(10), dp(4));
        r.addView(circle(Ic.BACK, 40, 0, INK, v -> onBackPressed()));
        b.addView(r);
        return r;
    }

    HorizontalScrollView shelf(LinearLayout b, List<View> items) {
        HorizontalScrollView h = new HorizontalScrollView(this);
        h.setHorizontalScrollBarEnabled(false);
        h.setOverScrollMode(View.OVER_SCROLL_NEVER);
        LinearLayout r = U.row(this);
        r.setGravity(Gravity.TOP);
        r.setPadding(dp(12), 0, dp(12), 0);
        for (View v : items) r.addView(v);
        h.addView(r);
        b.addView(h);
        return h;
    }

    boolean isCur(Song s) { return pl.cur() == s; }

    View songRow(final Song s, final List<Song> ctx, final int i, final String from, final String key, final Library.Playlist inPl) {
        LinearLayout r = U.row(this);
        r.setPadding(dp(16), dp(7), dp(4), dp(7));
        r.setBackground(ripple(0));
        ImageView art = new ImageView(this);
        Art.into(art, s, dp(52));
        U.round(art, dp(7));
        r.addView(art, U.lp(dp(50), dp(50)));
        LinearLayout c = U.col(this);
        c.setPadding(dp(13), 0, dp(6), 0);
        TextView t = U.line(this, s.title, 16, isCur(s) ? accent : INK, U.MED);
        titleViews.add(new Object[]{s, t});
        c.addView(t);
        LinearLayout sr = U.row(this);
        sr.setPadding(0, dp(4), 0, 0);
        if (s.liked) { ImageView h = new ImageView(this); h.setImageDrawable(new Ic(Ic.HEART_F, accent)); sr.addView(h, U.lpm(dp(13), dp(13), 0, 0, dp(5), 0)); }
        if (!s.isUri()) { ImageView d = new ImageView(this); d.setImageDrawable(new Ic(Ic.DL, U.ACCENT2)); sr.addView(d, U.lpm(dp(13), dp(13), 0, 0, dp(5), 0)); }
        sr.addView(U.line(this, s.artist + (s.duration > 0 ? "  ·  " + U.time(s.duration) : ""), 13.5f, DIM, U.REG));
        c.addView(sr);
        r.addView(c, U.lp(0, WC, 1));
        ImageView more = U.icon(this, Ic.MORE, DIM, 44, 12);
        more.setOnClickListener(v -> songMenu(s, inPl, ctx));
        r.addView(more);
        r.setOnClickListener(v -> playFrom(ctx, i, from, key));
        r.setOnLongClickListener(v -> { songMenu(s, inPl, ctx); return true; });
        return r;
    }

    void playFrom(List<Song> ctx, int i, String from, String key) {
        if (i >= 0 && i < ctx.size() && isCur(ctx.get(i)) && pl.from.equals(from)) { pl.toggle(); return; }
        pl.playList(ctx, i, from, null);
        if (key != null) lib.touchRecent(key);
    }

    /** Square cover for any collection; a 2×2 mosaic for playlists with four or more songs. */
    View cover(Library.Group g, int sizeDp, boolean circleShape) {
        int px = dp(sizeDp);
        View v;
        switch (g.kind) {
            case "liked": {
                ImageView iv = new ImageView(this);
                iv.setImageDrawable(new Art.Cover(0xFF5A3BDA, 0xFF8AD2FF, null, Ic.HEART_F));
                v = iv; break;
            }
            case "mix": case "genre": case "decade": {
                ImageView iv = new ImageView(this);
                iv.setImageDrawable(new Art.Cover(g.key, g.title, g.kind.equals("mix") ? Ic.NOTE : 0));
                if (sizeDp < 80) iv.setImageDrawable(new Art.Cover(g.key, null, g.kind.equals("mix") ? Ic.NOTE : Ic.ALBUM));
                v = iv; break;
            }
            case "special": {
                ImageView iv = new ImageView(this);
                int k = g.key.equals("recent") ? Ic.CLOCK : g.key.equals("added") ? Ic.PLUS : g.key.equals("repeat") ? Ic.REP
                        : g.key.startsWith("origin:2") ? Ic.PHONE : g.key.startsWith("origin:1") ? Ic.UPLOAD : g.key.startsWith("origin") ? Ic.DL : Ic.NOTE;
                iv.setImageDrawable(new Art.Cover(g.key + "*", null, k));
                v = iv; break;
            }
            default: {
                if (g.kind.equals("playlist") && g.songs.size() >= 4 && sizeDp >= 56) {
                    LinearLayout grid = U.col(this);
                    for (int r = 0; r < 2; r++) {
                        LinearLayout row = U.row(this);
                        for (int k = 0; k < 2; k++) {
                            ImageView iv = new ImageView(this);
                            Art.into(iv, g.songs.get(r * 2 + k), px / 2);
                            row.addView(iv, U.lp(px / 2, px / 2));
                        }
                        grid.addView(row);
                    }
                    v = grid;
                } else if (!g.songs.isEmpty()) {
                    ImageView iv = new ImageView(this);
                    Art.into(iv, g.songs.get(0), px);
                    v = iv;
                } else {
                    ImageView iv = new ImageView(this);
                    iv.setImageDrawable(new Art.Cover(g.key, null, Ic.NOTE));
                    v = iv;
                }
            }
        }
        U.round(v, circleShape ? px / 2f : Math.max(dp(6), px * 0.06f));
        v.setLayoutParams(U.lp(px, px));
        return v;
    }

    View card(final Library.Group g, int sizeDp, boolean circleShape) {
        LinearLayout c = U.col(this);
        c.setPadding(dp(6), 0, dp(6), 0);
        if (circleShape) c.setGravity(Gravity.CENTER_HORIZONTAL);
        c.addView(cover(g, sizeDp, circleShape));
        TextView t = U.line(this, g.title, 14, INK, U.MED);
        t.setPadding(0, dp(8), 0, 0);
        if (circleShape) t.setGravity(Gravity.CENTER);
        c.addView(t, U.lp(dp(sizeDp), WC));
        if (g.sub != null && !g.sub.isEmpty()) {
            TextView s = U.text(this, g.sub, 12.5f, DIM, U.REG);
            s.setMaxLines(2);
            s.setEllipsize(android.text.TextUtils.TruncateAt.END);
            s.setPadding(0, dp(3), 0, 0);
            if (circleShape) s.setGravity(Gravity.CENTER);
            c.addView(s, U.lp(dp(sizeDp), WC));
        }
        c.setOnClickListener(v -> open(new ListPage(g.key)));
        c.setOnLongClickListener(v -> { groupMenu(g); return true; });
        U.press(c);
        return c;
    }

    View songCard(final Song s, final List<Song> ctx, final int i, final String from) {
        LinearLayout c = U.col(this);
        c.setPadding(dp(6), 0, dp(6), 0);
        ImageView iv = new ImageView(this);
        Art.into(iv, s, dp(140));
        U.round(iv, dp(10));
        c.addView(iv, U.lp(dp(140), dp(140)));
        TextView t = U.line(this, s.title, 14, isCur(s) ? accent : INK, U.MED);
        titleViews.add(new Object[]{s, t});
        t.setPadding(0, dp(8), 0, 0);
        c.addView(t, U.lp(dp(140), WC));
        TextView a = U.line(this, s.artist, 12.5f, DIM, U.REG);
        a.setPadding(0, dp(3), 0, 0);
        c.addView(a, U.lp(dp(140), WC));
        c.setOnClickListener(v -> playFrom(ctx, i, from, null));
        c.setOnLongClickListener(v -> { songMenu(s, null, ctx); return true; });
        U.press(c);
        return c;
    }

    /** Compact two-column tile used at the top of Home. */
    View quickTile(final Library.Group g) {
        LinearLayout t = U.row(this);
        t.setBackground(new Glass.Bg(10, 0x16FFFFFF, 0.8f));
        t.setForeground(ripple(dp(10)));
        View cv = cover(g, 54, false);
        U.round(cv, dp(10));
        t.addView(cv);
        TextView tx = U.text(this, g.title, 13.5f, INK, U.BOLD);
        tx.setMaxLines(2);
        tx.setEllipsize(android.text.TextUtils.TruncateAt.END);
        tx.setPadding(dp(10), 0, dp(8), 0);
        t.addView(tx, U.lp(0, WC, 1));
        t.setOnClickListener(v -> open(new ListPage(g.key)));
        U.press(t);
        return t;
    }

    View listEntry(final Library.Group g, String sub, boolean circleShape, boolean pinned) {
        LinearLayout r = U.row(this);
        r.setPadding(dp(16), dp(7), dp(12), dp(7));
        r.setBackground(ripple(0));
        r.addView(cover(g, 60, circleShape));
        LinearLayout c = U.col(this);
        c.setPadding(dp(13), 0, 0, 0);
        c.addView(U.line(this, g.title, 16, INK, U.MED));
        LinearLayout sr = U.row(this);
        sr.setPadding(0, dp(4), 0, 0);
        if (pinned) { ImageView p = new ImageView(this); p.setImageDrawable(new Ic(Ic.PIN, accent)); sr.addView(p, U.lpm(dp(13), dp(13), 0, 0, dp(5), 0)); }
        sr.addView(U.line(this, sub, 13.5f, DIM, U.REG));
        c.addView(sr);
        r.addView(c, U.lp(0, WC, 1));
        r.setOnClickListener(v -> open(new ListPage(g.key)));
        r.setOnLongClickListener(v -> { groupMenu(g); return true; });
        return r;
    }

    View emptyHero(LinearLayout b) {
        LinearLayout c = U.col(this);
        c.setBackground(Glass.Bg.card());
        c.setPadding(dp(20), dp(22), dp(20), dp(20));
        ImageView iv = new ImageView(this);
        iv.setImageDrawable(new Ic(Ic.NOTE, accent));
        c.addView(iv, U.lp(dp(40), dp(40)));
        TextView t = U.text(this, "Your music lives here", 22, INK, U.BOLD);
        t.setPadding(0, dp(14), 0, dp(6));
        c.addView(t);
        TextView s = U.text(this, "Download songs from a link, upload them from your files, or let Aura find the music already on your phone.", 14.5f, DIM, U.REG);
        s.setLineSpacing(0, 1.25f);
        c.addView(s);
        LinearLayout btns = U.col(this);
        btns.setPadding(0, dp(16), 0, 0);
        View d = pill("Download from a link", Ic.LINK, true, v -> selectTab(3, true));
        btns.addView(d, U.lpm(MP, dp(46), 0, 0, 0, dp(8)));
        btns.addView(pill("Upload from your phone", Ic.UPLOAD, false, v -> pickFiles()), U.lpm(MP, dp(46), 0, 0, 0, dp(8)));
        btns.addView(pill("Find songs on this phone", Ic.PHONE, false, v -> askScan()), U.lp(MP, dp(46)));
        c.addView(btns);
        b.addView(c, U.lpm(MP, WC, dp(14), dp(8), dp(14), 0));
        return c;
    }

    // ---------------------------------------------------------------- groups

    Library.Group resolve(String key) {
        if (key.equals("liked")) return new Library.Group("liked", key, "Liked Songs", "Playlist", lib.liked());
        if (key.equals("recent")) return new Library.Group("special", key, "Recently played", "Your history", lib.recentlyPlayed(100));
        if (key.equals("added")) return new Library.Group("special", key, "Recently added", "Newest first", lib.recentlyAdded(200));
        if (key.equals("repeat")) return new Library.Group("special", key, "On repeat", "Songs you keep playing", lib.onRepeat());
        if (key.equals("all")) {
            ArrayList<Song> all = new ArrayList<>(lib.songs);
            Collections.sort(all, (a, b) -> a.title.compareToIgnoreCase(b.title));
            return new Library.Group("special", key, "All songs", "Everything in Aura", all);
        }
        int colon = key.indexOf(':');
        if (colon < 0) return null;
        String k = key.substring(0, colon), v = key.substring(colon + 1);
        switch (k) {
            case "pl": {
                Library.Playlist p = lib.playlist(v);
                return p == null ? null : new Library.Group("playlist", key, p.name, "Playlist", lib.songsOf(p));
            }
            case "album": {
                List<Song> l = lib.albums().get(v);
                if (l == null) return null;
                Collections.sort(l, (a, b) -> Long.compare(a.added, b.added));
                return new Library.Group("album", key, v, "Album · " + l.get(0).artist + (l.get(0).year > 0 ? " · " + l.get(0).year : ""), l);
            }
            case "artist": {
                List<Song> l = lib.artists().get(v);
                return l == null ? null : new Library.Group("artist", key, v, "Artist", l);
            }
            case "mix": {
                for (Library.Group g : lib.mixes()) if (g.key.equals(key)) return g;
                return null;
            }
            case "genre": {
                List<Song> l = lib.genres().get(v);
                return l == null ? null : new Library.Group("genre", key, v, "Genre", l);
            }
            case "decade": {
                int d;
                try { d = Integer.parseInt(v); } catch (Exception e) { return null; }
                ArrayList<Song> l = new ArrayList<>();
                for (Song s : lib.songs) if (s.year / 10 * 10 == d) l.add(s);
                return new Library.Group("decade", key, d + "s", "Songs from the " + d + "s", l);
            }
            case "origin": {
                int o;
                try { o = Integer.parseInt(v); } catch (Exception e) { return null; }
                ArrayList<Song> l = new ArrayList<>();
                for (Song s : lib.songs) if (s.origin == o) l.add(s);
                String[] names = {"Downloaded", "Uploaded", "On this phone"};
                return new Library.Group("special", key, names[o], "Songs " + names[o].toLowerCase(Locale.ROOT), l);
            }
        }
        return null;
    }

    // ---------------------------------------------------------------- Home

    class HomePage extends Page {
        @Override void fill(LinearLayout b) {
            LinearLayout head = U.row(this0());
            int h = Calendar.getInstance().get(Calendar.HOUR_OF_DAY);
            String greet = h < 5 ? "Good night" : h < 12 ? "Good morning" : h < 17 ? "Good afternoon" : "Good evening";
            TextView g = U.text(this0(), greet, 27, INK, U.BOLD);
            head.addView(g, U.lp(0, WC, 1));
            head.addView(circle(Ic.CLOCK, 40, 0, INK, v -> open(new ListPage("recent"))));
            View set = circle(Ic.SET, 40, 0, INK, v -> settingsSheet());
            ((LinearLayout.LayoutParams) set.getLayoutParams()).leftMargin = dp(8);
            head.addView(set);
            head.setPadding(dp(18), dp(4), dp(14), dp(14));
            b.addView(head);

            if (lib.songs.isEmpty()) { emptyHero(b); return; }

            // quick grid: liked, pinned, recently played collections
            ArrayList<Library.Group> quick = new ArrayList<>();
            ArrayList<String> keys = new ArrayList<>();
            keys.add("liked");
            keys.addAll(lib.pinned);
            keys.addAll(lib.recents);
            for (Library.Group m : lib.mixes()) keys.add(m.key);
            keys.add("added");
            for (String k : keys) {
                if (quick.size() >= 8) break;
                boolean dup = false;
                for (Library.Group q : quick) if (q.key.equals(k)) dup = true;
                if (dup) continue;
                Library.Group gr = resolve(k);
                if (gr != null && (!gr.songs.isEmpty() || k.equals("liked"))) quick.add(gr);
            }
            LinearLayout grid = U.col(this0());
            grid.setPadding(dp(14), 0, dp(14), 0);
            for (int i = 0; i < quick.size(); i += 2) {
                LinearLayout row = U.row(this0());
                for (int k = 0; k < 2; k++) {
                    LinearLayout.LayoutParams p = U.lpm(0, dp(54), k == 0 ? 0 : dp(4), dp(4), k == 0 ? dp(4) : 0, dp(4));
                    p.weight = 1;
                    if (i + k < quick.size()) row.addView(quickTile(quick.get(i + k)), p);
                    else row.addView(new View(this0()), p);
                }
                grid.addView(row);
            }
            b.addView(grid);

            List<Song> recent = lib.recentlyPlayed(20);
            if (!recent.isEmpty()) {
                section(b, "Jump back in");
                ArrayList<View> v = new ArrayList<>();
                for (int i = 0; i < recent.size(); i++) v.add(songCard(recent.get(i), recent, i, "Recently played"));
                shelf(b, v);
            }
            List<Library.Group> mixes = lib.mixes();
            if (!mixes.isEmpty()) {
                section(b, "Made for you");
                ArrayList<View> v = new ArrayList<>();
                for (Library.Group m : mixes) v.add(card(m, 148, false));
                shelf(b, v);
            }
            List<Song> rep = lib.onRepeat();
            if (rep.size() >= 3) {
                section(b, "On repeat");
                ArrayList<View> v = new ArrayList<>();
                for (int i = 0; i < Math.min(15, rep.size()); i++) v.add(songCard(rep.get(i), rep, i, "On repeat"));
                shelf(b, v);
            }
            List<Song> added = lib.recentlyAdded(20);
            section(b, "Recently added");
            ArrayList<View> av = new ArrayList<>();
            for (int i = 0; i < added.size(); i++) av.add(songCard(added.get(i), added, i, "Recently added"));
            shelf(b, av);

            LinkedHashMap<String, List<Song>> arts = lib.artists();
            arts.remove("Unknown artist");
            if (!arts.isEmpty()) {
                section(b, "Your top artists");
                ArrayList<Map.Entry<String, List<Song>>> es = new ArrayList<>(arts.entrySet());
                Collections.sort(es, (x, y) -> score(y.getValue()) - score(x.getValue()));
                ArrayList<View> v = new ArrayList<>();
                for (int i = 0; i < Math.min(12, es.size()); i++)
                    v.add(card(new Library.Group("artist", "artist:" + es.get(i).getKey(), es.get(i).getKey(), "Artist", es.get(i).getValue()), 128, true));
                shelf(b, v);
            }
            LinkedHashMap<String, List<Song>> albums = lib.albums();
            ArrayList<View> alv = new ArrayList<>();
            for (Map.Entry<String, List<Song>> e : albums.entrySet()) {
                if (e.getValue().size() < 2) continue;
                if (alv.size() >= 12) break;
                alv.add(card(new Library.Group("album", "album:" + e.getKey(), e.getKey(), e.getValue().get(0).artist, e.getValue()), 148, false));
            }
            if (!alv.isEmpty()) { section(b, "Albums for you"); shelf(b, alv); }
        }
    }

    static int score(List<Song> l) { int s = 0; for (Song x : l) s += 1 + x.plays * 2 + (x.liked ? 3 : 0); return s; }

    MainActivity this0() { return this; }

    // ---------------------------------------------------------------- Search

    class SearchPage extends Page {
        EditText field;
        LinearLayout results;
        LinearLayout header;

        @Override void fill(LinearLayout b) {
            if (header == null) {
                header = U.col(this0());
                TextView t = U.text(this0(), "Search", 28, INK, U.BOLD);
                t.setPadding(dp(18), dp(6), dp(18), dp(14));
                header.addView(t);
                LinearLayout box = U.row(this0());
                box.setBackground(new Glass.Bg(100, 0x1CFFFFFF, 1f));
                box.setPadding(dp(14), 0, dp(6), 0);
                ImageView ic = new ImageView(this0());
                ic.setImageDrawable(new Ic(Ic.SEARCH, INK));
                box.addView(ic, U.lp(dp(20), dp(20)));
                field = field("What do you want to listen to?");
                field.setImeOptions(EditorInfo.IME_ACTION_SEARCH);
                field.setOnEditorActionListener((v, id, e) -> { lib.addSearch(field.getText().toString()); hideKeys(); return true; });
                field.addTextChangedListener(new TextWatcher() {
                    public void beforeTextChanged(CharSequence s, int a, int c, int d) { }
                    public void onTextChanged(CharSequence s, int a, int c, int d) { }
                    public void afterTextChanged(Editable s) { showResults(); }
                });
                box.addView(field, U.lpm(0, dp(48), dp(10), 0, 0, 0));
                ((LinearLayout.LayoutParams) field.getLayoutParams()).weight = 1;
                ImageView clear = U.icon(this0(), Ic.CLOSE, DIM, 40, 11);
                clear.setOnClickListener(v -> field.setText(""));
                box.addView(clear);
                header.addView(box, U.lpm(MP, dp(50), dp(14), 0, dp(14), dp(6)));
                results = U.col(this0());
            }
            if (header.getParent() != null) ((ViewGroup) header.getParent()).removeView(header);
            if (results.getParent() != null) ((ViewGroup) results.getParent()).removeView(results);
            b.addView(header);
            b.addView(results);
            showResults();
        }

        @Override void refresh() { showResults(); }

        void showResults() {
            titleViews.clear();
            results.removeAllViews();
            String q = field.getText().toString().trim();
            LinearLayout b = results;
            if (q.isEmpty()) {
                if (!lib.searches.isEmpty()) {
                    section(b, "Recent searches");
                    for (final String s : new ArrayList<>(lib.searches)) {
                        LinearLayout r = U.row(this0());
                        r.setPadding(dp(18), 0, dp(8), 0);
                        r.setBackground(ripple(0));
                        ImageView ic = new ImageView(this0());
                        ic.setImageDrawable(new Ic(Ic.CLOCK, DIM));
                        r.addView(ic, U.lp(dp(20), dp(20)));
                        TextView t = U.line(this0(), s, 15.5f, INK, U.REG);
                        t.setPadding(dp(14), 0, 0, 0);
                        r.addView(t, U.lp(0, WC, 1));
                        ImageView x = U.icon(this0(), Ic.CLOSE, DIM, 40, 12);
                        x.setOnClickListener(v -> { lib.searches.remove(s); lib.save(); showResults(); });
                        r.addView(x);
                        r.setOnClickListener(v -> { field.setText(s); field.setSelection(s.length()); });
                        b.addView(r, U.lp(MP, dp(48)));
                    }
                }
                section(b, "Browse all");
                ArrayList<Library.Group> tiles = new ArrayList<>();
                tiles.add(resolve("liked"));
                tiles.add(resolve("added"));
                if (!lib.onRepeat().isEmpty()) tiles.add(resolve("repeat"));
                if (!lib.recentlyPlayed(1).isEmpty()) tiles.add(resolve("recent"));
                for (int o = 0; o < 3; o++) { Library.Group g = resolve("origin:" + o); if (g != null && !g.songs.isEmpty()) tiles.add(g); }
                for (String g : lib.genres().keySet()) tiles.add(resolve("genre:" + g));
                java.util.TreeSet<Integer> decades = new java.util.TreeSet<>(Collections.reverseOrder());
                for (Song s : lib.songs) if (s.year > 1900) decades.add(s.year / 10 * 10);
                for (int d : decades) tiles.add(resolve("decade:" + d));
                tiles.add(resolve("all"));
                LinearLayout grid = U.col(this0());
                grid.setPadding(dp(14), 0, dp(14), 0);
                for (int i = 0; i < tiles.size(); i += 2) {
                    LinearLayout row = U.row(this0());
                    for (int k = 0; k < 2; k++) {
                        LinearLayout.LayoutParams p = U.lpm(0, dp(96), k == 0 ? 0 : dp(5), dp(5), k == 0 ? dp(5) : 0, dp(5));
                        p.weight = 1;
                        if (i + k < tiles.size() && tiles.get(i + k) != null) row.addView(browseTile(tiles.get(i + k)), p);
                        else row.addView(new View(this0()), p);
                    }
                    grid.addView(row);
                }
                b.addView(grid);
                return;
            }
            String ql = q.toLowerCase(Locale.ROOT);
            List<Song> songs = lib.search(q, 60);
            ArrayList<Library.Group> artists = new ArrayList<>(), albums = new ArrayList<>(), pls = new ArrayList<>();
            for (Map.Entry<String, List<Song>> e : lib.artists().entrySet())
                if (e.getKey().toLowerCase(Locale.ROOT).contains(ql)) artists.add(new Library.Group("artist", "artist:" + e.getKey(), e.getKey(), "Artist", e.getValue()));
            for (Map.Entry<String, List<Song>> e : lib.albums().entrySet())
                if (e.getKey().toLowerCase(Locale.ROOT).contains(ql)) albums.add(new Library.Group("album", "album:" + e.getKey(), e.getKey(), "Album · " + e.getValue().get(0).artist, e.getValue()));
            for (Library.Playlist p : lib.playlists)
                if (p.name.toLowerCase(Locale.ROOT).contains(ql)) pls.add(new Library.Group("playlist", "pl:" + p.id, p.name, "Playlist", lib.songsOf(p)));
            if (songs.isEmpty() && artists.isEmpty() && albums.isEmpty() && pls.isEmpty()) {
                TextView t = U.text(this0(), "No results for “" + q + "”", 19, INK, U.BOLD);
                t.setGravity(Gravity.CENTER);
                t.setPadding(dp(24), dp(48), dp(24), dp(8));
                b.addView(t);
                TextView n = U.text(this0(), "Check the spelling, or add the song from the Downloads tab.", 14.5f, DIM, U.REG);
                n.setGravity(Gravity.CENTER);
                n.setPadding(dp(24), 0, dp(24), 0);
                b.addView(n);
                return;
            }
            // top result
            section(b, "Top result");
            LinearLayout top = U.col(this0());
            top.setBackground(Glass.Bg.card());
            top.setForeground(ripple(dp(18)));
            top.setPadding(dp(18), dp(18), dp(18), dp(18));
            boolean artistTop = !artists.isEmpty() && (songs.isEmpty() || artists.get(0).title.toLowerCase(Locale.ROOT).startsWith(ql));
            if (artistTop) {
                final Library.Group a = artists.get(0);
                top.addView(cover(a, 92, true));
                TextView tt = U.line(this0(), a.title, 26, INK, U.BOLD);
                tt.setPadding(0, dp(14), 0, dp(4));
                top.addView(tt);
                top.addView(U.text(this0(), "Artist · " + U.plural(a.songs.size(), "song"), 14, DIM, U.REG));
                top.setOnClickListener(v -> { lib.addSearch(q); open(new ListPage(a.key)); });
            } else {
                final Song s = songs.get(0);
                ImageView iv = new ImageView(this0());
                Art.into(iv, s, dp(92));
                U.round(iv, dp(8));
                top.addView(iv, U.lp(dp(92), dp(92)));
                TextView tt = U.line(this0(), s.title, 26, isCur(s) ? accent : INK, U.BOLD);
                titleViews.add(new Object[]{s, tt});
                tt.setPadding(0, dp(14), 0, dp(4));
                top.addView(tt);
                top.addView(U.line(this0(), "Song · " + s.artist, 14, DIM, U.REG));
                top.setOnClickListener(v -> { lib.addSearch(q); playFrom(songs, 0, "Search", null); });
            }
            b.addView(top, U.lpm(MP, WC, dp(14), 0, dp(14), 0));
            if (!songs.isEmpty()) {
                section(b, "Songs");
                for (int i = 0; i < Math.min(songs.size(), 40); i++) b.addView(songRow(songs.get(i), songs, i, "Search", null, null));
            }
            if (!artists.isEmpty()) {
                section(b, "Artists");
                ArrayList<View> v = new ArrayList<>();
                for (Library.Group g : artists) v.add(card(g, 120, true));
                shelf(b, v);
            }
            if (!albums.isEmpty()) {
                section(b, "Albums");
                ArrayList<View> v = new ArrayList<>();
                for (Library.Group g : albums) v.add(card(g, 140, false));
                shelf(b, v);
            }
            if (!pls.isEmpty()) {
                section(b, "Playlists");
                for (Library.Group g : pls) b.addView(listEntry(g, "Playlist · " + U.plural(g.songs.size(), "song"), false, false));
            }
        }
    }

    View browseTile(final Library.Group g) {
        FrameLayout t = new FrameLayout(this);
        int c1 = g.kind.equals("liked") ? 0xFF5A3BDA : U.hue(g.key, 0.6f, 0.72f);
        GradientDrawable gd = new GradientDrawable(GradientDrawable.Orientation.TL_BR, new int[]{c1, U.mix(c1, 0xFF000000, 0.45f)});
        gd.setCornerRadius(dp(14));
        t.setBackground(gd);
        t.setForeground(new Glass.Bg(14, 0x00FFFFFF, 0.9f));
        TextView tx = U.text(this, g.title, 17, 0xFFFFFFFF, U.BOLD);
        tx.setPadding(dp(14), dp(14), dp(14), 0);
        t.addView(tx, new FrameLayout.LayoutParams(MP, WC));
        TextView n = U.text(this, U.plural(g.songs.size(), "song"), 12.5f, 0xCCFFFFFF, U.REG);
        FrameLayout.LayoutParams np = U.flp(WC, WC, Gravity.BOTTOM | Gravity.START);
        np.setMargins(dp(14), 0, 0, dp(12));
        t.addView(n, np);
        t.setOnClickListener(v -> open(new ListPage(g.key)));
        U.press(t);
        return t;
    }

    EditText field(String hint) {
        EditText e = new EditText(this);
        e.setHint(hint);
        e.setHintTextColor(0x99FFFFFF);
        e.setTextColor(INK);
        e.setTextSize(16);
        e.setBackground(null);
        e.setSingleLine(true);
        e.setPadding(0, 0, 0, 0);
        e.setTypeface(U.REG);
        if (Build.VERSION.SDK_INT >= 29) {
            GradientDrawable cur = new GradientDrawable();
            cur.setColor(accent);
            cur.setSize(dp(2), dp(20));
            e.setTextCursorDrawable(cur);
        }
        return e;
    }

    void hideKeys() {
        View f = getCurrentFocus();
        if (f != null) ((InputMethodManager) getSystemService(INPUT_METHOD_SERVICE)).hideSoftInputFromWindow(f.getWindowToken(), 0);
    }

    // ---------------------------------------------------------------- Library

    int libFilter = -1; // -1 all, 0 playlists, 1 albums, 2 artists, 3 songs, 4 downloaded
    int libSort; // 0 recents, 1 a-z, 2 added

    class LibraryPage extends Page {
        @Override void fill(LinearLayout b) {
            LinearLayout head = U.row(this0());
            head.setPadding(dp(18), dp(4), dp(14), dp(12));
            head.addView(U.text(this0(), "Your Library", 27, INK, U.BOLD), U.lp(0, WC, 1));
            head.addView(circle(Ic.DL, 40, 0, INK, v -> selectTab(3, true)));
            View add = circle(Ic.PLUS, 40, 0, INK, v -> createPlaylist(null));
            ((LinearLayout.LayoutParams) add.getLayoutParams()).leftMargin = dp(8);
            head.addView(add);
            b.addView(head);

            String[] chips = {"Playlists", "Albums", "Artists", "Songs", "Downloaded"};
            ArrayList<View> cv = new ArrayList<>();
            for (int i = 0; i < chips.length; i++) {
                final int f = i;
                TextView c = U.text(this0(), chips[i], 14, libFilter == i ? 0xFF0B0B12 : INK, U.MED);
                c.setGravity(Gravity.CENTER);
                c.setPadding(dp(16), 0, dp(16), 0);
                if (libFilter == i) { GradientDrawable g = new GradientDrawable(); g.setColor(0xF2FFFFFF); g.setCornerRadius(dp(100)); c.setBackground(g); }
                else c.setBackground(Glass.Bg.pill());
                c.setOnClickListener(v -> { libFilter = libFilter == f ? -1 : f; render(false); });
                U.press(c);
                LinearLayout.LayoutParams p = U.lpm(WC, dp(36), dp(4), 0, dp(4), 0);
                c.setLayoutParams(p);
                cv.add(c);
            }
            shelf(b, cv);

            LinearLayout sort = U.row(this0());
            sort.setPadding(dp(18), dp(14), dp(18), dp(6));
            ImageView si = new ImageView(this0());
            si.setImageDrawable(new Ic(Ic.SORT, INK));
            sort.addView(si, U.lp(dp(16), dp(16)));
            String[] sorts = {"Recents", "Alphabetical", "Recently added"};
            TextView st = U.text(this0(), sorts[libSort], 14, INK, U.MED);
            st.setPadding(dp(8), 0, 0, 0);
            sort.addView(st);
            sort.setOnClickListener(v -> { libSort = (libSort + 1) % 3; render(false); });
            b.addView(sort);

            if (lib.songs.isEmpty() && lib.playlists.isEmpty()) { emptyHero(b); return; }

            if (libFilter == 3 || libFilter == 4) {
                List<Song> l = new ArrayList<>(libFilter == 3 ? lib.songs : lib.stored());
                sortSongs(l);
                if (libFilter == 4) {
                    long size = 0;
                    for (Song s : l) size += new java.io.File(s.src).length();
                    note(b, U.plural(l.size(), "song") + " saved in Aura · " + U.bytes(size) + ". These play without internet.");
                }
                String from = libFilter == 3 ? "Your Library" : "Downloaded";
                for (int i = 0; i < l.size(); i++) b.addView(songRow(l.get(i), l, i, from, null, null));
                if (l.isEmpty()) note(b, "Nothing here yet.");
                return;
            }

            class E { Library.Group g; String sub; boolean circle; long recent, added; String sortKey; }
            ArrayList<E> es = new ArrayList<>();
            if (libFilter == -1 || libFilter == 0) {
                E e = new E();
                e.g = resolve("liked");
                e.sub = "Playlist · " + U.plural(e.g.songs.size(), "song");
                e.recent = Long.MAX_VALUE; e.added = Long.MAX_VALUE; e.sortKey = " ";
                es.add(e);
                for (Library.Playlist p : lib.playlists) {
                    E x = new E();
                    x.g = new Library.Group("playlist", "pl:" + p.id, p.name, "Playlist", lib.songsOf(p));
                    x.sub = "Playlist · " + U.plural(p.ids.size(), "song");
                    x.recent = Math.max(p.touched, recentOf(x.g.songs)); x.added = p.created; x.sortKey = p.name;
                    es.add(x);
                }
            }
            if (libFilter == -1 || libFilter == 1) {
                for (Map.Entry<String, List<Song>> en : lib.albums().entrySet()) {
                    E x = new E();
                    x.g = new Library.Group("album", "album:" + en.getKey(), en.getKey(), "Album", en.getValue());
                    x.sub = "Album · " + en.getValue().get(0).artist;
                    x.recent = recentOf(en.getValue()); x.added = addedOf(en.getValue()); x.sortKey = en.getKey();
                    es.add(x);
                }
            }
            if (libFilter == -1 || libFilter == 2) {
                for (Map.Entry<String, List<Song>> en : lib.artists().entrySet()) {
                    E x = new E();
                    x.g = new Library.Group("artist", "artist:" + en.getKey(), en.getKey(), "Artist", en.getValue());
                    x.sub = "Artist · " + U.plural(en.getValue().size(), "song");
                    x.circle = true;
                    x.recent = recentOf(en.getValue()); x.added = addedOf(en.getValue()); x.sortKey = en.getKey();
                    es.add(x);
                }
            }
            Collections.sort(es, (x, y) -> {
                boolean px = lib.pinned.contains(x.g.key) || x.g.key.equals("liked"), py = lib.pinned.contains(y.g.key) || y.g.key.equals("liked");
                if (px != py) return px ? -1 : 1;
                if (libSort == 1) return x.sortKey.compareToIgnoreCase(y.sortKey);
                if (libSort == 2) return Long.compare(y.added, x.added);
                return Long.compare(y.recent, x.recent);
            });
            for (E e : es) b.addView(listEntry(e.g, e.sub, e.circle, lib.pinned.contains(e.g.key)));
        }
    }

    void sortSongs(List<Song> l) {
        if (libSort == 1) Collections.sort(l, (a, b) -> a.title.compareToIgnoreCase(b.title));
        else if (libSort == 2) Collections.sort(l, (a, b) -> Long.compare(b.added, a.added));
        else Collections.sort(l, (a, b) -> Long.compare(Math.max(b.lastPlayed, b.added), Math.max(a.lastPlayed, a.added)));
    }

    static long recentOf(List<Song> l) { long m = 0; for (Song s : l) m = Math.max(m, s.lastPlayed); return m; }

    static long addedOf(List<Song> l) { long m = 0; for (Song s : l) m = Math.max(m, s.added); return m; }

    // ---------------------------------------------------------------- Downloads window

    class DownloadsPage extends Page {
        EditText url;
        LinearLayout dlBox;
        String signature = "";
        final HashMap<Library.Dl, Object[]> live = new HashMap<>();

        @Override void fill(LinearLayout b) {
            h1(b, "Downloads");

            // ---- download from link card
            LinearLayout c = U.col(this0());
            c.setBackground(Glass.Bg.card());
            c.setPadding(dp(18), dp(18), dp(18), dp(18));
            LinearLayout tr = U.row(this0());
            ImageView li = new ImageView(this0());
            li.setImageDrawable(new Ic(Ic.LINK, accent));
            tr.addView(li, U.lp(dp(22), dp(22)));
            TextView tt = U.text(this0(), "Download from a link", 18, INK, U.BOLD);
            tt.setPadding(dp(10), 0, 0, 0);
            tr.addView(tt);
            c.addView(tr);
            TextView hint = U.text(this0(), "Paste a direct link to a song file (.mp3, .m4a, .flac, .ogg, .wav). Or share a link to Aura from your browser.", 13.5f, DIM, U.REG);
            hint.setLineSpacing(0, 1.25f);
            hint.setPadding(0, dp(8), 0, dp(14));
            c.addView(hint);
            if (url == null) {
                url = field("https://…/song.mp3");
                url.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_URI);
                url.setImeOptions(EditorInfo.IME_ACTION_GO);
                url.setOnEditorActionListener((v, id, e) -> { startDownload(); return true; });
            }
            if (url.getParent() != null) ((ViewGroup) url.getParent()).removeView(url);
            LinearLayout box = U.row(this0());
            box.setBackground(new Glass.Bg(14, 0x1AFFFFFF, 0.9f));
            box.setPadding(dp(14), 0, dp(4), 0);
            box.addView(url, U.lp(0, dp(48), 1));
            ImageView paste = U.icon(this0(), Ic.PASTE, INK, 42, 11);
            paste.setOnClickListener(v -> {
                ClipboardManager cm = (ClipboardManager) getSystemService(CLIPBOARD_SERVICE);
                ClipData cd = cm.getPrimaryClip();
                if (cd != null && cd.getItemCount() > 0 && cd.getItemAt(0).getText() != null) {
                    String l = findLink(cd.getItemAt(0).getText().toString());
                    if (l != null) { url.setText(l); url.setSelection(l.length()); } else toast("No link on the clipboard.");
                } else toast("Clipboard is empty.");
            });
            box.addView(paste);
            c.addView(box, U.lp(MP, dp(50)));
            View go = pill("Download", Ic.DL, true, v -> startDownload());
            c.addView(go, U.lpm(MP, dp(46), 0, dp(12), 0, 0));
            b.addView(c, U.lpm(MP, WC, dp(14), dp(4), dp(14), 0));

            // ---- upload card
            LinearLayout u = U.col(this0());
            u.setBackground(Glass.Bg.card());
            u.setPadding(dp(18), dp(18), dp(18), dp(18));
            LinearLayout ur = U.row(this0());
            ImageView ui = new ImageView(this0());
            ui.setImageDrawable(new Ic(Ic.UPLOAD, U.ACCENT2));
            ur.addView(ui, U.lp(dp(22), dp(22)));
            TextView ut = U.text(this0(), "Upload from your phone", 18, INK, U.BOLD);
            ut.setPadding(dp(10), 0, 0, 0);
            ur.addView(ut);
            u.addView(ur);
            TextView uh = U.text(this0(), "Pick song files to copy into Aura, or find the music already saved on this phone.", 13.5f, DIM, U.REG);
            uh.setLineSpacing(0, 1.25f);
            uh.setPadding(0, dp(8), 0, dp(14));
            u.addView(uh);
            LinearLayout ub = U.row(this0());
            LinearLayout.LayoutParams p1 = U.lpm(0, dp(46), 0, 0, dp(5), 0); p1.weight = 1;
            LinearLayout.LayoutParams p2 = U.lpm(0, dp(46), dp(5), 0, 0, 0); p2.weight = 1;
            ub.addView(pill("Upload files", Ic.UPLOAD, false, v -> pickFiles()), p1);
            ub.addView(pill("Scan phone", Ic.PHONE, false, v -> askScan()), p2);
            u.addView(ub);
            b.addView(u, U.lpm(MP, WC, dp(14), dp(12), dp(14), 0));

            dlBox = U.col(this0());
            b.addView(dlBox);
            signature = "";
            updateDownloads();

            List<Song> saved = new ArrayList<>(lib.stored());
            Collections.sort(saved, (x, y) -> Long.compare(y.added, x.added));
            section(b, "Saved in Aura");
            long size = 0;
            for (Song s : saved) size += new java.io.File(s.src).length();
            note(b, saved.isEmpty() ? "Songs you download or upload appear here and play without internet."
                    : U.plural(saved.size(), "song") + " · " + U.bytes(size) + " on this phone");
            for (int i = 0; i < saved.size(); i++) b.addView(songRow(saved.get(i), saved, i, "Downloads", "origin:0", null));
        }

        void startDownload() {
            String l = findLink(url.getText().toString());
            if (l == null) { toast("Paste a link that starts with https://"); return; }
            lib.download(l);
            url.setText("");
            hideKeys();
        }

        void updateDownloads() {
            if (dlBox == null) return;
            StringBuilder sig = new StringBuilder();
            for (Library.Dl d : lib.downloads) sig.append(System.identityHashCode(d)).append(d.state).append(d.total > 0).append(',');
            if (!sig.toString().equals(signature)) {
                signature = sig.toString();
                dlBox.removeAllViews();
                live.clear();
                if (lib.downloads.isEmpty()) return;
                LinearLayout hr = U.row(this0());
                TextView h = U.text(this0(), "Your downloads", 21, INK, U.BOLD);
                hr.addView(h, U.lp(0, WC, 1));
                boolean anyDone = false;
                for (Library.Dl d : lib.downloads) if (d.state != 0) anyDone = true;
                if (anyDone) {
                    TextView clr = U.text(this0(), "Clear finished", 14, DIM, U.MED);
                    clr.setPadding(dp(8), dp(8), dp(4), dp(8));
                    clr.setOnClickListener(v -> {
                        for (int i = lib.downloads.size() - 1; i >= 0; i--) if (lib.downloads.get(i).state != 0) lib.downloads.remove(i);
                        lib.dlChanged();
                    });
                    hr.addView(clr);
                }
                hr.setPadding(dp(18), dp(24), dp(14), dp(10));
                dlBox.addView(hr);
                for (final Library.Dl d : lib.downloads) {
                    LinearLayout r = U.row(this0());
                    r.setPadding(dp(18), dp(8), dp(8), dp(8));
                    ImageView ic = new ImageView(this0());
                    int kind = d.state == 1 ? Ic.CHECK : d.state == 2 ? Ic.CLOSE : d.state == 3 ? Ic.CLOSE : Ic.DL;
                    int col = d.state == 1 ? U.ACCENT2 : d.state == 0 ? accent : 0xFFFF7A8A;
                    ic.setImageDrawable(new Ic(kind, col));
                    ic.setPadding(dp(9), dp(9), dp(9), dp(9));
                    ic.setBackground(new Glass.Bg(100, 0x14FFFFFF, 0.8f));
                    r.addView(ic, U.lp(dp(40), dp(40)));
                    LinearLayout cc = U.col(this0());
                    cc.setPadding(dp(12), 0, dp(8), 0);
                    String name = d.song != null ? d.song.title : Library.stripExt(d.name);
                    cc.addView(U.line(this0(), name, 15, INK, U.MED));
                    TextView st = U.text(this0(), "", 13, d.state == 2 ? 0xFFFF9AA6 : DIM, U.REG);
                    st.setMaxLines(3);
                    st.setPadding(0, dp(4), 0, 0);
                    cc.addView(st);
                    Views.Line line = null;
                    if (d.state == 0) {
                        line = new Views.Line(this0(), accent);
                        cc.addView(line, U.lpm(MP, dp(4), 0, dp(7), 0, 0));
                    }
                    r.addView(cc, U.lp(0, WC, 1));
                    if (d.state == 0) {
                        ImageView x = U.icon(this0(), Ic.CLOSE, DIM, 40, 11);
                        x.setOnClickListener(v -> d.cancel = true);
                        r.addView(x);
                    } else if (d.state == 1 && d.song != null) {
                        ImageView p = U.icon(this0(), Ic.PLAY, INK, 40, 11);
                        p.setOnClickListener(v -> pl.playList(Collections.singletonList(d.song), 0, "Downloads", false));
                        r.addView(p);
                    } else {
                        ImageView re = U.icon(this0(), Ic.REP, INK, 40, 10);
                        re.setOnClickListener(v -> { lib.downloads.remove(d); lib.download(d.url); });
                        r.addView(re);
                    }
                    dlBox.addView(r);
                    live.put(d, new Object[]{st, line});
                }
            }
            for (Map.Entry<Library.Dl, Object[]> e : live.entrySet()) {
                Library.Dl d = e.getKey();
                TextView st = (TextView) e.getValue()[0];
                Views.Line line = (Views.Line) e.getValue()[1];
                switch (d.state) {
                    case 0:
                        st.setText(d.total > 0 ? U.bytes(d.done) + " of " + U.bytes(d.total) + "  ·  " + (int) (d.done * 100 / d.total) + "%"
                                : d.done > 0 ? U.bytes(d.done) : "Connecting…");
                        if (line != null) line.set(d.total > 0 ? d.done / (float) d.total : -1);
                        break;
                    case 1: st.setText("Saved · " + (d.song != null ? d.song.artist : "")); break;
                    case 2: st.setText(d.error); break;
                    default: st.setText("Cancelled");
                }
            }
        }
    }

    // ---------------------------------------------------------------- collection page

    class ListPage extends Page {
        final String key;
        ListPage(String key) { this.key = key; }

        @Override void fill(LinearLayout b) {
            backBar(b);
            final Library.Group g = resolve(key);
            if (g == null) { note(b, "This isn't in your library any more."); return; }
            final Library.Playlist p = key.startsWith("pl:") ? lib.playlist(key.substring(3)) : null;
            LinearLayout head = U.col(this0());
            head.setGravity(Gravity.CENTER_HORIZONTAL);
            View cv = cover(g, 220, g.kind.equals("artist"));
            cv.setElevation(dp(18));
            head.addView(cv);
            b.addView(head, U.lpm(MP, WC, 0, dp(6), 0, dp(18)));
            LinearLayout info = U.col(this0());
            info.setPadding(dp(18), 0, dp(18), 0);
            TextView t = U.text(this0(), g.title, 28, INK, U.BOLD);
            t.setMaxLines(2);
            info.addView(t);
            String meta = (g.sub == null ? "" : g.sub + " · ") + U.plural(g.songs.size(), "song")
                    + (g.songs.isEmpty() ? "" : ", " + U.longTime(lib.totalDuration(g.songs)));
            TextView m = U.text(this0(), meta, 14, DIM, U.REG);
            m.setPadding(0, dp(8), 0, 0);
            info.addView(m);
            b.addView(info);

            LinearLayout act = U.row(this0());
            act.setPadding(dp(12), dp(10), dp(18), dp(8));
            if (p != null) act.addView(circle(Ic.PLUS, 40, 0, INK, v -> addSongsSheet(p)));
            View more = circle(Ic.MORE, 40, 0, INK, v -> groupMenu(g));
            ((LinearLayout.LayoutParams) more.getLayoutParams()).leftMargin = dp(p != null ? 8 : 6);
            act.addView(more);
            act.addView(new View(this0()), U.lp(0, 1, 1));
            final ImageView shuf = (ImageView) circle(Ic.SHUF, 44, 0, pl.shuffle ? accent : INK, v -> {
                pl.setShuffle(!pl.shuffle);
                render(false);
            });
            act.addView(shuf);
            boolean playingThis = pl.cur() != null && g.title.equals(pl.from) && pl.isPlaying();
            View play = circle(playingThis ? Ic.PAUSE : Ic.PLAY, 58, accent, 0xFF0B0B12, v -> {
                if (g.songs.isEmpty()) return;
                if (pl.cur() != null && g.title.equals(pl.from)) { pl.toggle(); return; }
                pl.playList(g.songs, -1, g.title, null);
                lib.touchRecent(key);
            });
            ((LinearLayout.LayoutParams) play.getLayoutParams()).leftMargin = dp(12);
            act.addView(play);
            b.addView(act);

            if (g.songs.isEmpty()) {
                LinearLayout e = U.col(this0());
                e.setGravity(Gravity.CENTER_HORIZONTAL);
                e.setPadding(dp(24), dp(30), dp(24), 0);
                TextView et = U.text(this0(), p != null ? "Let's find something for your playlist" : g.kind.equals("liked")
                        ? "Songs you like will appear here" : "Nothing here yet", 19, INK, U.BOLD);
                et.setGravity(Gravity.CENTER);
                e.addView(et);
                TextView en = U.text(this0(), g.kind.equals("liked") ? "Tap the heart on any song to save it here." : "", 14.5f, DIM, U.REG);
                en.setGravity(Gravity.CENTER);
                en.setPadding(0, dp(8), 0, dp(16));
                e.addView(en);
                if (p != null) e.addView(pill("Add songs", Ic.PLUS, true, v -> addSongsSheet(p)));
                b.addView(e);
                return;
            }
            for (int i = 0; i < g.songs.size(); i++) b.addView(songRow(g.songs.get(i), g.songs, i, g.title, key, p));
            if (g.kind.equals("artist")) {
                // albums by this artist
                LinkedHashMap<String, List<Song>> al = new LinkedHashMap<>();
                for (Song s : g.songs) { List<Song> l = al.get(s.album); if (l == null) { l = new ArrayList<>(); al.put(s.album, l); } l.add(s); }
                if (al.size() > 1) {
                    section(b, "Albums");
                    ArrayList<View> v = new ArrayList<>();
                    for (Map.Entry<String, List<Song>> e : al.entrySet())
                        v.add(card(new Library.Group("album", "album:" + e.getKey(), e.getKey(), String.valueOf(e.getValue().get(0).year > 0 ? e.getValue().get(0).year : "Album"),
                                lib.albums().get(e.getKey())), 140, false));
                    shelf(b, v);
                }
            }
            if (p != null && g.songs.size() > 0) {
                LinearLayout r = U.row(this0());
                r.setPadding(dp(18), dp(16), dp(18), 0);
                r.addView(pill("Add songs", Ic.PLUS, false, v -> addSongsSheet(p)));
                b.addView(r);
            }
        }
    }

    // ================================================================== sheets (menus that slide up)

    boolean sheetOpen;
    Glass.Pane sheetPane;

    LinearLayout showSheet(String title) {
        sheetLayer.removeAllViews();
        View scrim = new View(this);
        scrim.setBackgroundColor(0x99000000);
        scrim.setOnClickListener(v -> closeSheet());
        sheetLayer.addView(scrim, new FrameLayout.LayoutParams(MP, MP));
        sheetPane = new Glass.Pane(this, npOpen ? np : content, 30, 0x2E15141E, 1f);
        sheetPane.setBlur(34);
        if (!U.GLASS) {
            GradientDrawable sf = new GradientDrawable();
            sf.setColor(0xFF242424);
            sf.setCornerRadius(dp(16));
            sheetPane.flat = sf;
        }
        sheetPane.setClickable(true);
        ScrollView sv = new ScrollView(this) {
            @Override protected void onMeasure(int w, int h) {
                int max = (int) (root.getHeight() * 0.78f);
                super.onMeasure(w, MeasureSpec.makeMeasureSpec(max, MeasureSpec.AT_MOST));
            }
        };
        sv.setVerticalScrollBarEnabled(false);
        sv.setOverScrollMode(View.OVER_SCROLL_NEVER);
        LinearLayout body = U.col(this);
        body.setPadding(0, dp(10), 0, botInset + dp(30) + dp(16));
        View grip = new View(this);
        GradientDrawable gd = new GradientDrawable();
        gd.setColor(0x55FFFFFF);
        gd.setCornerRadius(dp(3));
        grip.setBackground(gd);
        LinearLayout.LayoutParams gp = U.lpm(dp(38), dp(5), 0, 0, 0, dp(10));
        gp.gravity = Gravity.CENTER_HORIZONTAL;
        body.addView(grip, gp);
        if (title != null) {
            TextView t = U.text(this, title, 18, INK, U.BOLD);
            t.setPadding(dp(20), dp(4), dp(20), dp(10));
            body.addView(t);
        }
        sv.addView(body);
        sheetPane.addView(sv, new FrameLayout.LayoutParams(MP, WC));
        FrameLayout.LayoutParams lp = U.flp(MP, WC, Gravity.BOTTOM);
        lp.setMargins(dp(6), 0, dp(6), -dp(30));
        sheetLayer.addView(sheetPane, lp);
        sheetLayer.setVisibility(View.VISIBLE);
        sheetOpen = true;
        scrim.setAlpha(0f);
        scrim.animate().alpha(1f).setDuration(200).start();
        sheetPane.setTranslationY(root.getHeight());
        sheetPane.animate().translationY(-Math.max(0, imeInset - botInset)).setDuration(340)
                .setInterpolator(new PathInterpolator(0.2f, 1.1f, 0.3f, 1f)).start();
        return body;
    }

    void closeSheet() {
        if (!sheetOpen) return;
        sheetOpen = false;
        hideKeys();
        final Glass.Pane p = sheetPane;
        sheetPane = null;
        sheetLayer.getChildAt(0).animate().alpha(0f).setDuration(180).start();
        p.animate().translationY(p.getHeight() + dp(40)).setDuration(220).setInterpolator(new DecelerateInterpolator())
                .setListener(new AnimatorListenerAdapter() {
                    @Override public void onAnimationEnd(Animator a) {
                        if (!sheetOpen) { sheetLayer.removeAllViews(); sheetLayer.setVisibility(View.GONE); }
                    }
                }).start();
    }

    View item(LinearLayout b, int icon, String label, Runnable r) { return item(b, icon, label, INK, r); }

    View item(LinearLayout b, int icon, String label, int color, Runnable r) {
        LinearLayout row = U.row(this);
        row.setPadding(dp(20), 0, dp(20), 0);
        row.setBackground(ripple(0));
        ImageView iv = new ImageView(this);
        iv.setImageDrawable(new Ic(icon, color));
        row.addView(iv, U.lp(dp(22), dp(22)));
        TextView t = U.line(this, label, 16, color, U.REG);
        t.setPadding(dp(16), 0, 0, 0);
        row.addView(t, U.lp(0, WC, 1));
        row.setOnClickListener(v -> { closeSheet(); if (r != null) U.MAIN.postDelayed(r, 120); });
        b.addView(row, U.lp(MP, dp(54)));
        return row;
    }

    void sheetHeader(LinearLayout b, Song s) {
        LinearLayout r = U.row(this);
        r.setPadding(dp(20), 0, dp(20), dp(12));
        ImageView iv = new ImageView(this);
        Art.into(iv, s, dp(56));
        U.round(iv, dp(8));
        r.addView(iv, U.lp(dp(54), dp(54)));
        LinearLayout c = U.col(this);
        c.setPadding(dp(14), 0, 0, 0);
        c.addView(U.line(this, s.title, 16.5f, INK, U.BOLD));
        TextView a = U.line(this, s.artist + " · " + s.album, 13.5f, DIM, U.REG);
        a.setPadding(0, dp(4), 0, 0);
        c.addView(a);
        r.addView(c, U.lp(0, WC, 1));
        b.addView(r);
        View div = new View(this);
        div.setBackgroundColor(0x1FFFFFFF);
        b.addView(div, U.lpm(MP, 1, dp(20), 0, dp(20), dp(6)));
    }

    void songMenu(final Song s, final Library.Playlist inPl, final List<Song> ctx) {
        LinearLayout b = showSheet(null);
        sheetHeader(b, s);
        item(b, s.liked ? Ic.HEART_F : Ic.HEART, s.liked ? "Remove from Liked Songs" : "Add to Liked Songs", s.liked ? accent : INK, () -> like(s, !s.liked));
        item(b, Ic.PLUS, "Add to playlist", () -> addToPlaylistSheet(Collections.singletonList(s)));
        if (inPl != null) {
            item(b, Ic.CLOSE, "Remove from this playlist", () -> lib.removeFrom(inPl, s));
            int at = inPl.ids.indexOf(s.id);
            if (at > 0) item(b, Ic.UPLOAD, "Move up", () -> lib.move(inPl, at, at - 1));
            if (at >= 0 && at < inPl.ids.size() - 1) item(b, Ic.DL, "Move down", () -> lib.move(inPl, at, at + 1));
        }
        item(b, Ic.QUEUE, "Add to queue", () -> { pl.addToQueue(s); toast("Added to queue"); });
        item(b, Ic.NEXT, "Play next", () -> { pl.playNext(s); toast("Plays next"); });
        item(b, Ic.ALBUM, "Go to album", () -> { closeNpQuiet(); open(new ListPage("album:" + s.album)); });
        String[] arts = s.artists();
        if (arts.length == 1) item(b, Ic.USER, "Go to artist", () -> { closeNpQuiet(); open(new ListPage("artist:" + arts[0])); });
        else item(b, Ic.USER, "Go to artists", () -> {
            LinearLayout bb = showSheet("Artists");
            for (final String a : arts) item(bb, Ic.USER, a, () -> { closeNpQuiet(); open(new ListPage("artist:" + a)); });
        });
        item(b, Ic.LYR, lib.lyrics(s) == null ? "Add lyrics" : "Change lyrics", () -> lyricsMenu(s));
        item(b, Ic.EDIT, "Edit song info", () -> editSong(s));
        item(b, Ic.NOTE, "Song details", () -> detailsSheet(s));
        item(b, Ic.TRASH, s.origin == Song.ON_PHONE ? "Remove from Aura" : "Delete from Aura", 0xFFFF8F9C, () -> confirm(
                s.origin == Song.ON_PHONE ? "Remove “" + s.title + "”?" : "Delete “" + s.title + "”?",
                s.origin == Song.ON_PHONE ? "The file stays on your phone; it just leaves Aura." : "The file saved in Aura will be deleted from this phone.",
                s.origin == Song.ON_PHONE ? "Remove" : "Delete", () -> { pl.forget(s); lib.delete(s); toast("Removed"); }));
    }

    void groupMenu(final Library.Group g) {
        LinearLayout b = showSheet(g.title);
        final Library.Playlist p = g.key.startsWith("pl:") ? lib.playlist(g.key.substring(3)) : null;
        if (!g.songs.isEmpty()) {
            item(b, Ic.PLAY, "Play", () -> { pl.playList(g.songs, 0, g.title, false); lib.touchRecent(g.key); });
            item(b, Ic.SHUF, "Shuffle play", () -> { pl.playList(g.songs, -1, g.title, true); lib.touchRecent(g.key); });
            item(b, Ic.QUEUE, "Add to queue", () -> { for (Song s : g.songs) pl.addToQueue(s); toast("Added " + U.plural(g.songs.size(), "song") + " to queue"); });
            item(b, Ic.PLUS, "Add to playlist", () -> addToPlaylistSheet(g.songs));
        }
        if (!g.key.equals("liked")) {
            boolean pinned = lib.pinned.contains(g.key);
            item(b, Ic.PIN, pinned ? "Unpin" : "Pin to the top of your library", () -> lib.togglePin(g.key));
        }
        if (p != null) {
            item(b, Ic.PLUS, "Add songs", () -> addSongsSheet(p));
            item(b, Ic.EDIT, "Rename", () -> prompt("Rename playlist", p.name, "Save", name -> {
                if (!name.trim().isEmpty()) { p.name = name.trim(); lib.changed(); }
            }));
            item(b, Ic.TRASH, "Delete playlist", 0xFFFF8F9C, () -> confirm("Delete “" + p.name + "”?",
                    "The songs stay in your library.", "Delete", () -> {
                        lib.deletePlaylist(p);
                        ArrayList<Page> st = stacks.get(tab);
                        if (st.size() > 1 && top() instanceof ListPage && ((ListPage) top()).key.equals(g.key)) st.remove(st.size() - 1);
                        render(false);
                    }));
        }
    }

    interface Text { void got(String s); }

    void prompt(String title, String initial, String button, final Text cb) {
        LinearLayout b = showSheet(title);
        final EditText e = field("Name");
        e.setText(initial);
        e.setSelection(e.getText().length());
        LinearLayout box = U.row(this);
        box.setBackground(new Glass.Bg(14, 0x1AFFFFFF, 0.9f));
        box.setPadding(dp(16), 0, dp(16), 0);
        box.addView(e, U.lp(MP, dp(50)));
        b.addView(box, U.lpm(MP, dp(52), dp(20), dp(4), dp(20), dp(14)));
        e.setImeOptions(EditorInfo.IME_ACTION_DONE);
        Runnable done = () -> { String s = e.getText().toString(); closeSheet(); cb.got(s); };
        e.setOnEditorActionListener((v, id, ev) -> { done.run(); return true; });
        View go = pill(button, 0, true, v -> done.run());
        b.addView(go, U.lpm(MP, dp(48), dp(20), 0, dp(20), 0));
        e.requestFocus();
        U.MAIN.postDelayed(() -> ((InputMethodManager) getSystemService(INPUT_METHOD_SERVICE)).showSoftInput(e, 0), 250);
    }

    void confirm(String title, String msg, String button, Runnable r) {
        LinearLayout b = showSheet(title);
        note(b, msg).setPadding(dp(20), 0, dp(20), dp(18));
        LinearLayout row = U.row(this);
        row.setPadding(dp(20), 0, dp(20), 0);
        LinearLayout.LayoutParams p1 = U.lpm(0, dp(48), 0, 0, dp(6), 0); p1.weight = 1;
        LinearLayout.LayoutParams p2 = U.lpm(0, dp(48), dp(6), 0, 0, 0); p2.weight = 1;
        row.addView(pill("Cancel", 0, false, v -> closeSheet()), p1);
        row.addView(pill(button, 0, true, v -> { closeSheet(); r.run(); }), p2);
        b.addView(row);
    }

    void createPlaylist(final List<Song> add) {
        prompt("Give your playlist a name", "My playlist #" + (lib.playlists.size() + 1), "Create", name -> {
            Library.Playlist p = lib.newPlaylist(name);
            if (add != null) for (Song s : add) lib.addTo(p, s);
            if (add == null) { selectTab(2, true); open(new ListPage("pl:" + p.id)); }
            else toast("Added to " + p.name);
        });
    }

    void addToPlaylistSheet(final List<Song> songs) {
        LinearLayout b = showSheet("Add to playlist");
        item(b, Ic.PLUS, "New playlist", () -> createPlaylist(songs));
        if (songs.size() == 1) {
            final Song s = songs.get(0);
            item(b, s.liked ? Ic.HEART_F : Ic.HEART, "Liked Songs", s.liked ? accent : INK, () -> like(s, true));
        }
        for (final Library.Playlist p : lib.playlists) {
            boolean has = songs.size() == 1 && p.ids.contains(songs.get(0).id);
            item(b, has ? Ic.CHECK : Ic.NOTE, p.name + "  ·  " + p.ids.size(), has ? accent : INK, () -> {
                int n = 0;
                for (Song s : songs) if (lib.addTo(p, s)) n++;
                toast(n == 0 ? "Already in " + p.name : "Added to " + p.name);
            });
        }
    }

    void addSongsSheet(final Library.Playlist p) {
        LinearLayout b = showSheet("Add to " + p.name);
        if (lib.songs.isEmpty()) { note(b, "Your library is empty. Add music from the Downloads tab first."); return; }
        ArrayList<Song> all = new ArrayList<>(lib.songs);
        Collections.sort(all, (x, y) -> x.title.compareToIgnoreCase(y.title));
        for (final Song s : all) {
            LinearLayout r = U.row(this);
            r.setPadding(dp(20), dp(6), dp(10), dp(6));
            ImageView iv = new ImageView(this);
            Art.into(iv, s, dp(44));
            U.round(iv, dp(6));
            r.addView(iv, U.lp(dp(44), dp(44)));
            LinearLayout c = U.col(this);
            c.setPadding(dp(12), 0, 0, 0);
            c.addView(U.line(this, s.title, 15, INK, U.MED));
            TextView a = U.line(this, s.artist, 13, DIM, U.REG);
            a.setPadding(0, dp(3), 0, 0);
            c.addView(a);
            r.addView(c, U.lp(0, WC, 1));
            final ImageView add = U.icon(this, p.ids.contains(s.id) ? Ic.CHECK : Ic.PLUS, p.ids.contains(s.id) ? accent : INK, 42, 10);
            add.setBackground(new Glass.Bg(100, 0x14FFFFFF, 0.8f));
            add.setOnClickListener(v -> {
                if (p.ids.contains(s.id)) { p.ids.remove(s.id); add.setImageDrawable(new Ic(Ic.PLUS, INK)); }
                else { p.ids.add(s.id); add.setImageDrawable(new Ic(Ic.CHECK, accent)); }
                p.touched = System.currentTimeMillis();
                lib.save();
                dirtyAfterSheet = true;
            });
            r.addView(add);
            b.addView(r);
        }
    }

    boolean dirtyAfterSheet;

    void editSong(final Song s) {
        LinearLayout b = showSheet("Edit song info");
        final EditText t = labeled(b, "Title", s.title);
        final EditText a = labeled(b, "Artist", s.artist);
        final EditText al = labeled(b, "Album", s.album);
        b.addView(pill("Save", 0, true, v -> {
            closeSheet();
            lib.edit(s, t.getText().toString(), a.getText().toString(), al.getText().toString());
            pl.fire();
        }), U.lpm(MP, dp(48), dp(20), dp(10), dp(20), 0));
    }

    EditText labeled(LinearLayout b, String label, String value) {
        TextView l = U.text(this, label, 13, DIM, U.MED);
        l.setPadding(dp(22), dp(6), 0, dp(6));
        b.addView(l);
        EditText e = field(label);
        e.setText(value);
        LinearLayout box = U.row(this);
        box.setBackground(new Glass.Bg(14, 0x1AFFFFFF, 0.9f));
        box.setPadding(dp(16), 0, dp(16), 0);
        box.addView(e, U.lp(MP, dp(48)));
        b.addView(box, U.lpm(MP, dp(50), dp(20), 0, dp(20), dp(6)));
        return e;
    }

    void detailsSheet(Song s) {
        LinearLayout b = showSheet("Song details");
        sheetHeader(b, s);
        String[][] rows = {{"Album", s.album}, {"Artist", s.artist}, {"Genre", s.genre == null || s.genre.isEmpty() ? "—" : s.genre},
                {"Year", s.year > 0 ? String.valueOf(s.year) : "—"}, {"Length", U.time(s.duration)}, {"Plays", String.valueOf(s.plays)},
                {"Source", s.originLabel()}, {"Size", s.isUri() ? "—" : U.bytes(new java.io.File(s.src).length())}};
        for (String[] r : rows) {
            LinearLayout row = U.row(this);
            row.setPadding(dp(20), dp(10), dp(20), dp(10));
            row.addView(U.text(this, r[0], 14.5f, DIM, U.REG), U.lp(dp(90), WC));
            row.addView(U.line(this, r[1], 14.5f, INK, U.MED), U.lp(0, WC, 1));
            b.addView(row);
        }
    }

    void lyricsMenu(final Song s) {
        LinearLayout b = showSheet("Lyrics for “" + s.title + "”");
        note(b, "Time-synced .lrc files scroll along with the song. Plain text works too.").setPadding(dp(20), 0, dp(20), dp(8));
        item(b, Ic.UPLOAD, "Pick a lyrics file (.lrc or .txt)", () -> {
            lyricsFor = s;
            Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("*/*");
            try { startActivityForResult(i, REQ_LYRICS); } catch (Exception e) { toast("No file picker on this phone."); }
        });
        item(b, Ic.PASTE, "Paste or type lyrics", () -> {
            LinearLayout bb = showSheet("Lyrics");
            final EditText e = field("Paste lyrics here");
            e.setSingleLine(false);
            e.setMinLines(6);
            e.setMaxLines(12);
            e.setGravity(Gravity.TOP);
            String cur = lib.lyrics(s);
            if (cur != null) e.setText(cur);
            e.setPadding(dp(14), dp(12), dp(14), dp(12));
            e.setBackground(new Glass.Bg(14, 0x1AFFFFFF, 0.9f));
            bb.addView(e, U.lpm(MP, WC, dp(20), 0, dp(20), dp(12)));
            bb.addView(pill("Save lyrics", 0, true, v -> { closeSheet(); lib.setLyrics(s, e.getText().toString()); }), U.lpm(MP, dp(48), dp(20), 0, dp(20), 0));
        });
        if (lib.lyrics(s) != null) item(b, Ic.TRASH, "Remove lyrics", 0xFFFF8F9C, () -> lib.setLyrics(s, null));
    }

    void settingsSheet() {
        LinearLayout b = showSheet("Settings");
        TextView th = U.text(this, "Theme", 14, DIM, U.MED);
        th.setPadding(dp(20), dp(6), dp(20), dp(8));
        b.addView(th);
        LinearLayout tr = U.row(this);
        tr.setPadding(dp(16), 0, dp(16), dp(10));
        tr.addView(themeCard("Liquid glass", true));
        tr.addView(themeCard("Classic dark", false));
        b.addView(tr);
        TextView h = U.text(this, "Playback speed", 14, DIM, U.MED);
        h.setPadding(dp(20), dp(6), dp(20), dp(8));
        b.addView(h);
        b.addView(speedChips());
        List<String> presets = pl.eqPresets();
        if (!presets.isEmpty()) {
            TextView e = U.text(this, "Equalizer", 14, DIM, U.MED);
            e.setPadding(dp(20), dp(18), dp(20), dp(8));
            b.addView(e);
            ArrayList<View> chips = new ArrayList<>();
            chips.add(chip("Off", pl.eqPreset < 0, v -> { pl.setEq(-1); settingsSheet(); }));
            for (int i = 0; i < presets.size(); i++) {
                final int k = i;
                chips.add(chip(presets.get(i), pl.eqPreset == i, v -> { pl.setEq(k); settingsSheet(); }));
            }
            shelf(b, chips);
        }
        TextView s = U.text(this, "More", 14, DIM, U.MED);
        s.setPadding(dp(20), dp(18), dp(20), dp(2));
        b.addView(s);
        item(b, Ic.LIB, "Home-screen widgets", this::widgetSheet);
        item(b, Ic.TIMER, sleepLabel(), this::sleepSheet);
        item(b, Ic.PHONE, "Find songs on this phone", this::askScan);
        item(b, Ic.UPLOAD, "Upload song files", this::pickFiles);
        item(b, Ic.CLOCK, "Clear search history", () -> { lib.searches.clear(); lib.save(); toast("Search history cleared"); });
        note(b, "Aura keeps your music on this phone. " + U.plural(lib.songs.size(), "song") + " · " + U.plural(lib.playlists.size(), "playlist") + ".")
                .setPadding(dp(20), dp(14), dp(20), 0);
    }

    /** Live previews of each widget with a button that pins it to the home screen. */
    void widgetSheet() {
        Song cur = pl.cur();
        if (cur != null && !widgetArtReady) {
            Art.load(cur, 400, bm -> { AuraWidget.useArt(cur, bm); widgetArtReady = true; widgetSheet(); });
            return;
        }
        widgetArtReady = false;
        LinearLayout b = showSheet("Widgets");
        note(b, "Add one straight to your home screen, or long-press your home screen, tap Widgets and find Aura. Resize Now playing to switch between small, wide and large.")
                .setPadding(dp(20), 0, dp(20), dp(6));
        Object[][] ws = {
                {"Now playing · wide", R.layout.widget_wide, 140, false},
                {"Now playing · large", R.layout.widget_large, 380, false},
                {"Now playing · small", R.layout.widget_small, 160, false},
                {"Quick play", R.layout.widget_quick, 64, true}};
        for (Object[] w : ws) {
            final boolean quick = (Boolean) w[3];
            LinearLayout row = U.row(this);
            row.setPadding(dp(20), dp(16), dp(14), dp(8));
            row.addView(U.text(this, (String) w[0], 15, INK, U.BOLD), U.lp(0, WC, 1));
            TextView add = U.text(this, "Add to home screen", 13.5f, accent, U.MED);
            add.setPadding(dp(10), dp(6), dp(6), dp(6));
            add.setOnClickListener(v -> pinWidget(quick));
            row.addView(add);
            b.addView(row);
            FrameLayout holder = new FrameLayout(this);
            int layout = (Integer) w[1];
            int h = (Integer) w[2];
            int width = layout == R.layout.widget_small ? dp(h) : layout == R.layout.widget_large ? dp(300) : MP;
            try {
                View v = AuraWidget.preview(this, layout).apply(this, holder);
                holder.addView(v, new FrameLayout.LayoutParams(width, dp(h), Gravity.CENTER_HORIZONTAL));
            } catch (Exception e) {
                holder.addView(U.text(this, "Preview unavailable", 13, DIM, U.REG));
            }
            // a hint of wallpaper behind, so the glass reads the way it will on the home screen
            holder.setBackground(new GradientDrawable(GradientDrawable.Orientation.TL_BR, new int[]{0xFF2B5876, 0xFF4E4376, 0xFF8E2DE2}));
            holder.setPadding(dp(12), dp(12), dp(12), dp(12));
            U.round(holder, dp(18));
            b.addView(holder, U.lpm(MP, WC, dp(16), 0, dp(16), 0));
        }
    }

    boolean widgetArtReady;

    void pinWidget(boolean quick) {
        android.appwidget.AppWidgetManager m = getSystemService(android.appwidget.AppWidgetManager.class);
        android.content.ComponentName cn = new android.content.ComponentName(this, quick ? AuraWidget.Quick.class : AuraWidget.class);
        if (m != null && m.isRequestPinAppWidgetSupported()) {
            m.requestPinAppWidget(cn, null, null);
            closeSheet();
        } else toast("Long-press your home screen, tap Widgets, then find Aura.");
    }

    /** A small preview of each theme; tapping one switches the whole app. */
    View themeCard(String name, final boolean glass) {
        boolean on = U.GLASS == glass;
        LinearLayout c = U.col(this);
        c.setPadding(dp(10), dp(10), dp(10), dp(12));
        GradientDrawable frame = new GradientDrawable();
        frame.setCornerRadius(dp(16));
        frame.setStroke(dp(on ? 2 : 1), on ? (glass ? U.ACCENT : U.GREEN) : 0x33FFFFFF);
        frame.setColor(0x14FFFFFF);
        c.setBackground(frame);
        FrameLayout prev = new FrameLayout(this);
        GradientDrawable pbg = glass
                ? new GradientDrawable(GradientDrawable.Orientation.TL_BR, new int[]{0xFF4B2FA8, 0xFF0E1B3D, 0xFF5A1F55})
                : new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, new int[]{0xFF3A2A5C, 0xFF121212, 0xFF121212});
        pbg.setCornerRadius(dp(10));
        prev.setBackground(pbg);
        View bar = new View(this);
        if (glass) bar.setBackground(new Glass.Bg(100, 0x26FFFFFF, 1f));
        else { GradientDrawable g = new GradientDrawable(); g.setColor(0xFF000000); g.setCornerRadii(new float[]{0, 0, 0, 0, dp(10), dp(10), dp(10), dp(10)}); bar.setBackground(g); }
        FrameLayout.LayoutParams bp = U.flp(MP, dp(glass ? 16 : 18), Gravity.BOTTOM);
        if (glass) bp.setMargins(dp(8), 0, dp(8), dp(6));
        prev.addView(bar, bp);
        View mini = new View(this);
        if (glass) mini.setBackground(new Glass.Bg(8, 0x26FFFFFF, 1f));
        else { GradientDrawable g = new GradientDrawable(); g.setColor(0xFF3B2F55); g.setCornerRadius(dp(4)); mini.setBackground(g); }
        FrameLayout.LayoutParams mp = U.flp(MP, dp(12), Gravity.BOTTOM);
        mp.setMargins(dp(8), 0, dp(8), dp(glass ? 26 : 22));
        prev.addView(mini, mp);
        View dot = new View(this);
        GradientDrawable d = new GradientDrawable();
        d.setShape(GradientDrawable.OVAL);
        d.setColor(glass ? U.ACCENT : U.GREEN);
        dot.setBackground(d);
        FrameLayout.LayoutParams dp2 = U.flp(dp(14), dp(14), Gravity.TOP | Gravity.START);
        dp2.setMargins(dp(10), dp(10), 0, 0);
        prev.addView(dot, dp2);
        c.addView(prev, U.lp(MP, dp(96)));
        TextView t = U.text(this, name, 14.5f, INK, U.MED);
        t.setGravity(Gravity.CENTER);
        t.setPadding(0, dp(10), 0, 0);
        c.addView(t, U.lp(MP, WC));
        c.setOnClickListener(v -> {
            if (U.GLASS == glass) return;
            getSharedPreferences("ui", MODE_PRIVATE).edit().putBoolean(THEME_KEY, glass).commit();
            AuraWidget.push(this, true);
            closeSheet();
            U.MAIN.postDelayed(this::recreate, 260);
        });
        U.press(c);
        LinearLayout.LayoutParams lp = U.lpm(0, WC, dp(4), 0, dp(4), 0);
        lp.weight = 1;
        c.setLayoutParams(lp);
        return c;
    }

    View chip(String label, boolean on, View.OnClickListener l) {
        TextView c = U.text(this, label, 14, on ? 0xFF0B0B12 : INK, U.MED);
        c.setGravity(Gravity.CENTER);
        c.setPadding(dp(16), 0, dp(16), 0);
        if (on) { GradientDrawable g = new GradientDrawable(); g.setColor(0xF2FFFFFF); g.setCornerRadius(dp(100)); c.setBackground(g); }
        else c.setBackground(Glass.Bg.pill());
        c.setOnClickListener(l);
        U.press(c);
        c.setLayoutParams(U.lpm(WC, dp(38), dp(4), 0, dp(4), 0));
        return c;
    }

    View speedChips() {
        HorizontalScrollView h = new HorizontalScrollView(this);
        h.setHorizontalScrollBarEnabled(false);
        LinearLayout r = U.row(this);
        r.setPadding(dp(16), 0, dp(16), 0);
        float[] sp = {0.5f, 0.75f, 1f, 1.25f, 1.5f, 2f};
        for (final float f : sp) {
            String l = (f == (int) f ? String.valueOf((int) f) : String.valueOf(f)) + "×";
            r.addView(chip(l, Math.abs(pl.speed - f) < 0.01f, v -> {
                pl.setSpeed(f);
                ViewGroup row = (ViewGroup) v.getParent();
                for (int i = 0; i < row.getChildCount(); i++) {
                    TextView c = (TextView) row.getChildAt(i);
                    boolean on = c == v;
                    c.setTextColor(on ? 0xFF0B0B12 : INK);
                    if (on) { GradientDrawable g = new GradientDrawable(); g.setColor(0xF2FFFFFF); g.setCornerRadius(dp(100)); c.setBackground(g); }
                    else c.setBackground(Glass.Bg.pill());
                }
            }));
        }
        h.addView(r);
        return h;
    }

    String sleepLabel() {
        if (pl.sleepEndOfTrack) return "Sleep timer: end of this song";
        if (pl.sleepAt > 0) return "Sleep timer: " + U.time(pl.sleepAt - System.currentTimeMillis()) + " left";
        return "Sleep timer";
    }

    void sleepSheet() {
        LinearLayout b = showSheet("Stop audio in");
        int[] mins = {5, 10, 15, 30, 45, 60};
        for (final int m : mins) item(b, Ic.TIMER, m == 60 ? "1 hour" : m + " minutes", () -> { pl.sleepIn(m); toast("Sleep timer set"); });
        item(b, Ic.NOTE, "End of this song", () -> { pl.sleepAtEnd(); toast("Stops after this song"); });
        if (pl.sleepAt > 0 || pl.sleepEndOfTrack) item(b, Ic.CLOSE, "Turn off timer", 0xFFFF8F9C, () -> { pl.sleepIn(0); pl.sleepEndOfTrack = false; pl.fire(); });
    }

    void queueSheet() {
        LinearLayout b = showSheet("Queue");
        final Song cur = pl.cur();
        if (cur == null) { note(b, "Nothing playing."); return; }
        TextView h = U.text(this, "Now playing", 14, DIM, U.MED);
        h.setPadding(dp(20), 0, dp(20), dp(4));
        b.addView(h);
        View now = queueRow(cur, pl.idx, false);
        b.addView(now);
        int ua = pl.userAdded;
        if (ua > 0) {
            TextView q = U.text(this, "Next in queue", 14, DIM, U.MED);
            q.setPadding(dp(20), dp(16), dp(20), dp(4));
            b.addView(q);
            for (int i = pl.idx + 1; i <= pl.idx + ua && i < pl.queue.size(); i++) b.addView(queueRow(pl.queue.get(i), i, true));
        }
        if (pl.idx + ua + 1 < pl.queue.size()) {
            LinearLayout hr = U.row(this);
            hr.setPadding(dp(20), dp(16), dp(12), dp(4));
            TextView q = U.line(this, "Next from: " + pl.from, 14, DIM, U.MED);
            hr.addView(q, U.lp(0, WC, 1));
            TextView clr = U.text(this, "Clear", 14, accent, U.MED);
            clr.setPadding(dp(8), dp(6), dp(8), dp(6));
            clr.setOnClickListener(v -> { pl.clearUpNext(); queueSheet(); });
            hr.addView(clr);
            b.addView(hr);
            int end = Math.min(pl.queue.size(), pl.idx + ua + 1 + 80);
            for (int i = pl.idx + ua + 1; i < end; i++) b.addView(queueRow(pl.queue.get(i), i, true));
        }
        LinearLayout tools = U.row(this);
        tools.setPadding(dp(20), dp(18), dp(20), 0);
        LinearLayout.LayoutParams p1 = U.lpm(0, dp(46), 0, 0, dp(6), 0); p1.weight = 1;
        LinearLayout.LayoutParams p2 = U.lpm(0, dp(46), dp(6), 0, 0, 0); p2.weight = 1;
        tools.addView(pill(pl.shuffle ? "Shuffle on" : "Shuffle", Ic.SHUF, pl.shuffle, v -> { pl.setShuffle(!pl.shuffle); queueSheet(); }), p1);
        tools.addView(pill(pl.repeat == 0 ? "Repeat" : pl.repeat == 1 ? "Repeat all" : "Repeat one", pl.repeat == 2 ? Ic.REP1 : Ic.REP,
                pl.repeat != 0, v -> { pl.cycleRepeat(); queueSheet(); }), p2);
        b.addView(tools);
    }

    View queueRow(final Song s, final int i, boolean removable) {
        LinearLayout r = U.row(this);
        r.setPadding(dp(20), dp(6), dp(8), dp(6));
        r.setBackground(ripple(0));
        ImageView iv = new ImageView(this);
        Art.into(iv, s, dp(44));
        U.round(iv, dp(6));
        r.addView(iv, U.lp(dp(44), dp(44)));
        LinearLayout c = U.col(this);
        c.setPadding(dp(12), 0, 0, 0);
        c.addView(U.line(this, s.title, 15, i == pl.idx ? accent : INK, U.MED));
        TextView a = U.line(this, s.artist, 13, DIM, U.REG);
        a.setPadding(0, dp(3), 0, 0);
        c.addView(a);
        r.addView(c, U.lp(0, WC, 1));
        if (removable) {
            ImageView x = U.icon(this, Ic.CLOSE, DIM, 40, 12);
            x.setOnClickListener(v -> { pl.removeAt(i); queueSheet(); });
            r.addView(x);
            r.setOnClickListener(v -> { pl.jump(i); queueSheet(); });
        }
        return r;
    }

    void like(Song s, boolean on) {
        lib.like(s, on);
        pl.fire();
        toast(on ? "Added to Liked Songs" : "Removed from Liked Songs");
    }

    // ================================================================== now playing

    FrameLayout np;
    boolean npOpen;
    ScrollView npScroll;
    LinearLayout npBlock, npLyrBox, npInfo;
    ImageView npBgArt, npArt, npPlay, npShuf, npRep, npHeart, npSleep;
    TextView npFrom, npTitle, npArtist, npPos, npDur, npSpeed, npSleepText;
    Views.Scrub npScrub;
    View npScrim;
    String npSong;
    Views.Lyrics npLyrics;
    final ArrayList<TextView> npLyrLines = new ArrayList<>();
    long dragPos = -1;

    class SquareImage extends ImageView {
        SquareImage() { super(MainActivity.this); }
        @Override protected void onMeasure(int w, int h) {
            int s = Math.min(MeasureSpec.getSize(w), MeasureSpec.getSize(h));
            setMeasuredDimension(s, s);
        }
    }

    void buildNp() {
        np = new FrameLayout(this);
        np.setBackgroundColor(0xFF0A0A10);
        np.setVisibility(View.GONE);
        np.setClickable(true);
        npBgArt = new ImageView(this);
        npBgArt.setScaleType(ImageView.ScaleType.CENTER_CROP);
        if (Build.VERSION.SDK_INT >= 31) npBgArt.setRenderEffect(RenderEffect.createBlurEffect(dp(70), dp(70), Shader.TileMode.CLAMP));
        npBgArt.setScaleX(1.3f);
        npBgArt.setScaleY(1.3f);
        np.addView(npBgArt, new FrameLayout.LayoutParams(MP, MP));
        npScrim = new View(this);
        npScrim.setBackground(new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,
                new int[]{Build.VERSION.SDK_INT >= 31 ? 0x59000000 : 0xB3000000, 0x80000000, 0xE6050508}));
        np.addView(npScrim, new FrameLayout.LayoutParams(MP, MP));
        if (!U.GLASS) { npBgArt.setVisibility(View.GONE); np.setBackgroundColor(U.CLASSIC_BG); }

        npScroll = new ScrollView(this);
        npScroll.setVerticalScrollBarEnabled(false);
        npScroll.setOverScrollMode(View.OVER_SCROLL_NEVER);
        LinearLayout all = U.col(this);
        npScroll.addView(all);
        np.addView(npScroll, new FrameLayout.LayoutParams(MP, MP));

        npBlock = U.col(this);
        all.addView(npBlock, U.lp(MP, dp(700)));

        // top bar
        LinearLayout bar = U.row(this);
        bar.setPadding(dp(12), 0, dp(12), 0);
        bar.addView(circle(Ic.DOWN, 42, 0, INK, v -> closeNp()));
        LinearLayout mid = U.col(this);
        mid.setGravity(Gravity.CENTER_HORIZONTAL);
        TextView pf = U.text(this, "PLAYING FROM", 10.5f, 0xB3FFFFFF, U.MED);
        pf.setLetterSpacing(0.08f);
        mid.addView(pf);
        npFrom = U.line(this, "", 14, INK, U.BOLD);
        npFrom.setPadding(dp(8), dp(4), dp(8), 0);
        mid.addView(npFrom);
        bar.addView(mid, U.lp(0, WC, 1));
        bar.addView(circle(Ic.MORE, 42, 0, INK, v -> { Song s = pl.cur(); if (s != null) songMenu(s, null, pl.queue); }));
        npBlock.addView(bar, U.lp(MP, dp(56)));

        FrameLayout artBox = new FrameLayout(this);
        artBox.setPadding(dp(26), dp(18), dp(26), dp(18));
        artBox.setClipToPadding(false);
        npArt = new SquareImage();
        npArt.setScaleType(ImageView.ScaleType.CENTER_CROP);
        npArt.setElevation(dp(24));
        U.round(npArt, dp(14));
        artBox.addView(npArt, U.flp(MP, MP, Gravity.CENTER));
        final GestureDetector gd = new GestureDetector(this, new GestureDetector.SimpleOnGestureListener() {
            @Override public boolean onDown(MotionEvent e) { return true; }
            @Override public boolean onFling(MotionEvent e1, MotionEvent e2, float vx, float vy) {
                if (Math.abs(vx) > Math.abs(vy) && Math.abs(vx) > 500) {
                    final boolean nxt = vx < 0;
                    npArt.animate().translationX(nxt ? -npArt.getWidth() : npArt.getWidth()).alpha(0f).setDuration(160).withEndAction(() -> {
                        if (nxt) pl.next(false); else pl.prev();
                        npArt.setTranslationX(nxt ? npArt.getWidth() * 0.6f : -npArt.getWidth() * 0.6f);
                        npArt.animate().translationX(0).alpha(1f).setDuration(220).setInterpolator(new DecelerateInterpolator()).start();
                    }).start();
                    return true;
                }
                if (vy > 900 && Math.abs(vy) > Math.abs(vx)) { closeNp(); return true; }
                return false;
            }
            @Override public boolean onDoubleTap(MotionEvent e) { Song s = pl.cur(); if (s != null && !s.liked) like(s, true); return true; }
        });
        artBox.setOnTouchListener((v, e) -> gd.onTouchEvent(e));
        npBlock.addView(artBox, U.lp(MP, 0, 1));

        LinearLayout tr = U.row(this);
        tr.setPadding(dp(26), 0, dp(18), 0);
        LinearLayout tc = U.col(this);
        npTitle = U.line(this, "", 23, INK, U.BOLD);
        npTitle.setEllipsize(android.text.TextUtils.TruncateAt.MARQUEE);
        npTitle.setMarqueeRepeatLimit(-1);
        npTitle.setSelected(true);
        tc.addView(npTitle);
        npArtist = U.line(this, "", 16, 0xCCFFFFFF, U.REG);
        npArtist.setPadding(0, dp(6), 0, 0);
        npArtist.setOnClickListener(v -> { Song s = pl.cur(); if (s != null) { closeNpQuiet(); open(new ListPage("artist:" + s.artists()[0])); } });
        tc.addView(npArtist);
        tr.addView(tc, U.lp(0, WC, 1));
        npHeart = U.icon(this, Ic.HEART, INK, 48, 11);
        npHeart.setOnClickListener(v -> {
            Song s = pl.cur();
            if (s == null) return;
            like(s, !s.liked);
            npHeart.animate().scaleX(1.3f).scaleY(1.3f).setDuration(120).withEndAction(() -> npHeart.animate().scaleX(1f).scaleY(1f).setDuration(200).start()).start();
        });
        tr.addView(npHeart);
        npBlock.addView(tr);

        npScrub = new Views.Scrub(this);
        npScrub.l = new Views.Scrub.L() {
            @Override public void seek(long ms) { dragPos = -1; pl.seek(ms); }
            @Override public void dragging(long ms) { dragPos = ms; npPos.setText(U.time(ms)); }
        };
        npBlock.addView(npScrub, U.lpm(MP, dp(36), dp(18), dp(14), dp(18), 0));
        LinearLayout times = U.row(this);
        times.setPadding(dp(26), 0, dp(26), 0);
        npPos = U.text(this, "0:00", 12.5f, 0xB3FFFFFF, U.REG);
        npDur = U.text(this, "0:00", 12.5f, 0xB3FFFFFF, U.REG);
        times.addView(npPos, U.lp(0, WC, 1));
        times.addView(npDur);
        npBlock.addView(times);

        LinearLayout ctl = U.row(this);
        ctl.setGravity(Gravity.CENTER);
        ctl.setPadding(dp(14), dp(14), dp(14), dp(6));
        npShuf = U.icon(this, Ic.SHUF, INK, 52, 13);
        npShuf.setOnClickListener(v -> pl.setShuffle(!pl.shuffle));
        ImageView prev = U.icon(this, Ic.PREV, INK, 60, 13);
        prev.setOnClickListener(v -> pl.prev());
        npPlay = new ImageView(this);
        npPlay.setImageDrawable(new Ic(Ic.PLAY, 0xFF0B0B12));
        npPlay.setPadding(dp(21), dp(21), dp(21), dp(21));
        GradientDrawable pg = new GradientDrawable(GradientDrawable.Orientation.TL_BR, new int[]{0xFFFFFFFF, 0xFFD9D6E6});
        pg.setShape(GradientDrawable.OVAL);
        npPlay.setBackground(pg);
        npPlay.setForeground(new Glass.Bg(100, 0x00FFFFFF, 1f));
        npPlay.setElevation(dp(10));
        npPlay.setOnClickListener(v -> pl.toggle());
        U.press(npPlay);
        ImageView next = U.icon(this, Ic.NEXT, INK, 60, 13);
        next.setOnClickListener(v -> pl.next(false));
        npRep = U.icon(this, Ic.REP, INK, 52, 13);
        npRep.setOnClickListener(v -> pl.cycleRepeat());
        ctl.addView(npShuf);
        ctl.addView(new View(this), U.lp(0, 1, 1));
        ctl.addView(prev);
        ctl.addView(npPlay, U.lpm(dp(74), dp(74), dp(14), 0, dp(14), 0));
        ctl.addView(next);
        ctl.addView(new View(this), U.lp(0, 1, 1));
        ctl.addView(npRep);
        npBlock.addView(ctl);

        LinearLayout tools = U.row(this);
        tools.setPadding(dp(16), dp(4), dp(16), 0);
        LinearLayout sl = U.row(this);
        npSleep = new ImageView(this);
        npSleep.setImageDrawable(new Ic(Ic.TIMER, INK));
        sl.addView(npSleep, U.lp(dp(22), dp(22)));
        npSleepText = U.text(this, "", 12.5f, accent, U.MED);
        npSleepText.setPadding(dp(6), 0, 0, 0);
        sl.addView(npSleepText);
        sl.setPadding(dp(10), dp(10), dp(10), dp(10));
        sl.setOnClickListener(v -> sleepSheet());
        U.press(sl);
        tools.addView(sl);
        npSpeed = U.text(this, "1×", 14, INK, U.BOLD);
        npSpeed.setPadding(dp(12), dp(10), dp(12), dp(10));
        npSpeed.setOnClickListener(v -> {
            LinearLayout b = showSheet("Playback speed");
            b.addView(speedChips());
        });
        U.press(npSpeed);
        tools.addView(npSpeed);
        tools.addView(new View(this), U.lp(0, 1, 1));
        ImageView ly = U.icon(this, Ic.LYR, INK, 44, 11);
        ly.setOnClickListener(v -> openLyrics());
        tools.addView(ly);
        ImageView q = U.icon(this, Ic.QUEUE, INK, 44, 11);
        q.setOnClickListener(v -> queueSheet());
        tools.addView(q);
        npBlock.addView(tools);
        View bottomSpace = new View(this);
        bottomSpace.setTag("npBottom");
        npBlock.addView(bottomSpace, U.lp(MP, dp(20)));

        npLyrBox = U.col(this);
        all.addView(npLyrBox, U.lpm(MP, WC, dp(14), 0, dp(14), dp(12)));
        npInfo = U.col(this);
        all.addView(npInfo, U.lpm(MP, WC, dp(14), 0, dp(14), dp(40)));

        root.addView(np, new FrameLayout.LayoutParams(MP, MP));
    }

    void layoutNp() {
        if (np == null || root.getHeight() == 0) return;
        ViewGroup.LayoutParams p = npBlock.getLayoutParams();
        p.height = root.getHeight();
        npBlock.setLayoutParams(p);
        npBlock.setPadding(0, topInset, 0, 0);
        View bs = npBlock.findViewWithTag("npBottom");
        if (bs != null) { ViewGroup.LayoutParams bp = bs.getLayoutParams(); bp.height = botInset + dp(26); bs.setLayoutParams(bp); }
        if (lyrOv != null) lyrOv.setPadding(0, topInset, 0, botInset);
    }

    void openNp() {
        if (pl.cur() == null || npOpen) return;
        npOpen = true;
        layoutNp();
        refreshNp();
        np.setVisibility(View.VISIBLE);
        npScroll.scrollTo(0, 0);
        np.setTranslationY(root.getHeight());
        np.animate().translationY(0).setDuration(380).setInterpolator(new PathInterpolator(0.2f, 0.9f, 0.25f, 1f))
                .withEndAction(() -> bg.setRunning(false)).start();
    }

    void closeNp() {
        if (!npOpen) return;
        npOpen = false;
        bg.setRunning(true);
        np.animate().translationY(root.getHeight()).setDuration(280).setInterpolator(new DecelerateInterpolator())
                .withEndAction(() -> { if (!npOpen) np.setVisibility(View.GONE); }).start();
    }

    void closeNpQuiet() {
        if (!npOpen) return;
        npOpen = false;
        bg.setRunning(true);
        np.setVisibility(View.GONE);
    }

    void refreshNp() {
        Song s = pl.cur();
        if (s == null) { if (npOpen) closeNp(); return; }
        npFrom.setText(pl.from == null || pl.from.isEmpty() ? "Your Library" : pl.from);
        if (!s.id.equals(npSong)) {
            npSong = s.id;
            Art.into(npArt, s, dp(900));
            if (U.GLASS) Art.into(npBgArt, s, dp(160));
            else Art.color(s, c -> npScrim.setBackground(new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,
                    new int[]{U.mix(c, 0xFF000000, 0.35f), U.mix(c, 0xFF000000, 0.72f), U.CLASSIC_BG})));
            npLyrics = null;
        }
        if (!npTitle.getText().toString().equals(s.title)) npTitle.setText(s.title);
        npArtist.setText(s.artist);
        npHeart.setImageDrawable(new Ic(s.liked ? Ic.HEART_F : Ic.HEART, s.liked ? accent : INK));
        boolean playing = pl.isPlaying() || (pl.wantPlay && !pl.prepared);
        npPlay.setImageDrawable(new Ic(playing ? Ic.PAUSE : Ic.PLAY, 0xFF0B0B12));
        npShuf.setImageDrawable(new Ic(Ic.SHUF, pl.shuffle ? accent : INK));
        npRep.setImageDrawable(new Ic(pl.repeat == 2 ? Ic.REP1 : Ic.REP, pl.repeat != 0 ? accent : INK));
        npSpeed.setText((pl.speed == (int) pl.speed ? String.valueOf((int) pl.speed) : String.valueOf(pl.speed)) + "×");
        npSpeed.setTextColor(pl.speed != 1f ? accent : INK);
        ((Ic) npSleep.getDrawable()).setColor(pl.sleepAt > 0 || pl.sleepEndOfTrack ? accent : INK);
        buildNpLyrics(s);
        buildNpInfo(s);
        tick();
    }

    void buildNpLyrics(final Song s) {
        String txt = lib.lyrics(s);
        Views.Lyrics l = Views.Lyrics.parse(txt);
        npLyrics = l;
        npLyrBox.removeAllViews();
        npLyrLines.clear();
        LinearLayout c = U.col(this);
        GradientDrawable g = new GradientDrawable(GradientDrawable.Orientation.TL_BR, new int[]{U.alpha(accent, 0x55), 0x22FFFFFF});
        g.setCornerRadius(dp(18));
        c.setBackground(g);
        c.setForeground(new Glass.Bg(18, 0x00FFFFFF, 0.9f));
        c.setPadding(dp(20), dp(18), dp(20), dp(18));
        LinearLayout hr = U.row(this);
        hr.addView(U.text(this, "Lyrics", 17, INK, U.BOLD), U.lp(0, WC, 1));
        if (!l.empty()) {
            TextView full = U.text(this, "Show all", 13.5f, INK, U.MED);
            full.setBackground(Glass.Bg.pill());
            full.setPadding(dp(14), dp(8), dp(14), dp(8));
            full.setOnClickListener(v -> openLyrics());
            hr.addView(full);
        }
        c.addView(hr);
        if (l.empty()) {
            TextView t = U.text(this, "No lyrics for this song yet. Add a .lrc file and they'll scroll in time with the music.", 15, 0xCCFFFFFF, U.REG);
            t.setLineSpacing(0, 1.3f);
            t.setPadding(0, dp(12), 0, dp(14));
            c.addView(t);
            View p = pill("Add lyrics", Ic.PLUS, false, v -> lyricsMenu(s));
            c.addView(p);
        } else {
            for (int i = 0; i < Math.min(l.lines.size(), 14); i++) {
                TextView t = U.text(this, l.lines.get(i).isEmpty() ? "♪" : l.lines.get(i), 19, l.synced ? 0x80FFFFFF : INK, U.BOLD);
                t.setPadding(0, dp(10), 0, 0);
                npLyrLines.add(t);
                c.addView(t);
            }
            if (l.lines.size() > 14) {
                TextView more = U.text(this, "…", 19, 0x80FFFFFF, U.BOLD);
                more.setPadding(0, dp(6), 0, 0);
                c.addView(more);
            }
            c.setOnClickListener(v -> openLyrics());
        }
        npLyrBox.addView(c);
    }

    void buildNpInfo(Song s) {
        npInfo.removeAllViews();
        LinearLayout c = U.col(this);
        c.setBackground(Glass.Bg.card());
        c.setPadding(dp(20), dp(18), dp(20), dp(10));
        c.addView(U.text(this, "About this song", 17, INK, U.BOLD));
        String[][] rows = {{"Album", s.album}, {"Artist", s.artist}, {"Year", s.year > 0 ? String.valueOf(s.year) : "—"},
                {"Genre", s.genre == null || s.genre.isEmpty() ? "—" : s.genre}, {"Plays", String.valueOf(s.plays)}, {"Source", s.originLabel()}};
        for (String[] r : rows) {
            LinearLayout row = U.row(this);
            row.setPadding(0, dp(10), 0, dp(4));
            row.addView(U.text(this, r[0], 14, DIM, U.REG), U.lp(dp(80), WC));
            row.addView(U.line(this, r[1], 14, INK, U.MED), U.lp(0, WC, 1));
            c.addView(row);
        }
        LinearLayout btns = U.row(this);
        btns.setPadding(0, dp(12), 0, dp(8));
        btns.addView(pill("Album", Ic.ALBUM, false, v -> { closeNpQuiet(); open(new ListPage("album:" + s.album)); }));
        View ar = pill("Artist", Ic.USER, false, v -> { closeNpQuiet(); open(new ListPage("artist:" + s.artists()[0])); });
        ((LinearLayout.LayoutParams) ar.getLayoutParams()).leftMargin = dp(10);
        btns.addView(ar);
        c.addView(btns);
        npInfo.addView(c);
    }

    // ---------------------------------------------------------------- full-screen lyrics

    FrameLayout lyrOv;
    boolean lyrOpen;
    ScrollView lyrScroll;
    LinearLayout lyrBody;
    final ArrayList<TextView> lyrLines = new ArrayList<>();
    ImageView lyrPlay;
    int lyrCur = -2;

    void buildLyrics() {
        lyrOv = new FrameLayout(this);
        lyrOv.setVisibility(View.GONE);
        lyrOv.setClickable(true);
        LinearLayout col = U.col(this);
        LinearLayout bar = U.row(this);
        bar.setPadding(dp(12), dp(6), dp(12), dp(6));
        bar.addView(circle(Ic.DOWN, 42, 0, INK, v -> closeLyrics()));
        LinearLayout mid = U.col(this);
        mid.setGravity(Gravity.CENTER_HORIZONTAL);
        mid.setTag("lyrHead");
        bar.addView(mid, U.lp(0, WC, 1));
        bar.addView(circle(Ic.EDIT, 42, 0, INK, v -> { Song s = pl.cur(); if (s != null) lyricsMenu(s); }));
        col.addView(bar);
        lyrScroll = new ScrollView(this);
        lyrScroll.setVerticalScrollBarEnabled(false);
        lyrBody = U.col(this);
        lyrBody.setPadding(dp(24), dp(20), dp(24), dp(200));
        lyrScroll.addView(lyrBody);
        col.addView(lyrScroll, U.lp(MP, 0, 1));
        LinearLayout ctl = U.row(this);
        ctl.setGravity(Gravity.CENTER);
        ctl.setPadding(0, dp(8), 0, dp(14));
        ImageView pv = U.icon(this, Ic.PREV, INK, 56, 14);
        pv.setOnClickListener(v -> pl.prev());
        lyrPlay = (ImageView) circle(Ic.PAUSE, 64, 0xFFFFFFFF, 0xFF0B0B12, v -> pl.toggle());
        ImageView nx = U.icon(this, Ic.NEXT, INK, 56, 14);
        nx.setOnClickListener(v -> pl.next(false));
        ctl.addView(pv);
        ctl.addView(lyrPlay, U.lpm(dp(64), dp(64), dp(20), 0, dp(20), 0));
        ctl.addView(nx);
        col.addView(ctl);
        lyrOv.addView(col, new FrameLayout.LayoutParams(MP, MP));
        root.addView(lyrOv, new FrameLayout.LayoutParams(MP, MP));
    }

    void openLyrics() {
        final Song s = pl.cur();
        if (s == null) return;
        Views.Lyrics l = Views.Lyrics.parse(lib.lyrics(s));
        if (l.empty()) { lyricsMenu(s); return; }
        npLyrics = l;
        lyrOpen = true;
        layoutNp();
        Art.color(s, c -> lyrOv.setBackground(new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,
                new int[]{U.mix(c, 0xFF000000, 0.35f), U.mix(c, 0xFF000000, 0.7f)})));
        LinearLayout head = (LinearLayout) lyrOv.findViewWithTag("lyrHead");
        head.removeAllViews();
        head.addView(U.line(this, s.title, 15, INK, U.BOLD));
        TextView a = U.line(this, s.artist, 13, 0xCCFFFFFF, U.REG);
        a.setPadding(0, dp(3), 0, 0);
        head.addView(a);
        lyrBody.removeAllViews();
        lyrLines.clear();
        for (int i = 0; i < l.lines.size(); i++) {
            final int k = i;
            TextView t = U.text(this, l.lines.get(i).isEmpty() ? "♪" : l.lines.get(i), 27, l.synced ? 0x73FFFFFF : INK, U.BOLD);
            t.setLineSpacing(0, 1.1f);
            t.setPadding(0, dp(12), 0, dp(12));
            if (l.synced) t.setOnClickListener(v -> pl.seek(npLyrics.times.get(k)));
            lyrLines.add(t);
            lyrBody.addView(t);
        }
        lyrCur = -2;
        lyrOv.setVisibility(View.VISIBLE);
        lyrOv.setAlpha(0f);
        lyrOv.setTranslationY(dp(40));
        lyrOv.animate().alpha(1f).translationY(0).setDuration(260).start();
        tick();
    }

    void closeLyrics() {
        lyrOpen = false;
        lyrOv.animate().alpha(0f).translationY(dp(40)).setDuration(200).withEndAction(() -> { if (!lyrOpen) lyrOv.setVisibility(View.GONE); }).start();
    }

    // ================================================================== player updates

    final Runnable onPlayer = () -> {
        Song s = pl.cur();
        for (Object[] o : titleViews) ((TextView) o[1]).setTextColor(o[0] == s ? accent : INK);
        updateMini();
        layoutChrome();
        if (npOpen) refreshNp();
        if (s != null) Art.color(s, c -> {
            bg.tint(c);
            setAccent(c);
            if (!U.GLASS && mini.flat instanceof GradientDrawable) { ((GradientDrawable) mini.flat).setColor(U.mix(c, 0xFF000000, 0.55f)); mini.invalidate(); }
        });
        if (lyrOpen && s != null && !s.id.equals(npSong)) { closeLyrics(); }
    };

    void setAccent(int c) {
        if (!U.GLASS) return;
        float[] hsv = new float[3];
        Color.colorToHSV(c, hsv);
        hsv[1] = Math.min(hsv[1], 0.55f);
        hsv[2] = 1f;
        int a = Color.HSVToColor(hsv);
        if (a == accent) return;
        accent = a;
        for (Object[] o : titleViews) if (o[0] == pl.cur()) ((TextView) o[1]).setTextColor(accent);
    }

    void updateMini() {
        Song s = pl.cur();
        if (s == null) return;
        if (!s.id.equals(miniArt.getTag(R.id.tag_song))) {
            miniArt.setTag(R.id.tag_song, s.id);
            Art.into(miniArt, s, dp(160));
        }
        miniTitle.setText(s.title);
        miniSub.setText(s.artist);
        boolean playing = pl.isPlaying() || (pl.wantPlay && !pl.prepared);
        miniPlay.setImageDrawable(new Ic(playing ? Ic.PAUSE : Ic.PLAY, INK));
        miniHeart.setImageDrawable(new Ic(s.liked ? Ic.HEART_F : Ic.HEART, s.liked ? accent : INK));
        if (npOpen) {
            npHeart.setImageDrawable(new Ic(s.liked ? Ic.HEART_F : Ic.HEART, s.liked ? accent : INK));
            npPlay.setImageDrawable(new Ic(playing ? Ic.PAUSE : Ic.PLAY, 0xFF0B0B12));
        }
        if (lyrOpen) lyrPlay.setImageDrawable(new Ic(playing ? Ic.PAUSE : Ic.PLAY, 0xFF0B0B12));
    }

    final Runnable ticker = new Runnable() {
        @Override public void run() {
            tick();
            if (dirtyAfterSheet && !sheetOpen) { dirtyAfterSheet = false; lib.changed(); }
            U.MAIN.postDelayed(this, 250);
        }
    };

    void tick() {
        if (pl.cur() == null) return;
        long pos = pl.position(), dur = pl.duration();
        miniLine.set(dur > 0 ? pos / (float) dur : 0);
        if (npOpen) {
            npScrub.set(pos, dur);
            if (dragPos < 0) npPos.setText(U.time(pos));
            npDur.setText("-" + U.time(Math.max(0, dur - pos)));
            if (pl.sleepAt > 0) npSleepText.setText(U.time(pl.sleepAt - System.currentTimeMillis()));
            else npSleepText.setText(pl.sleepEndOfTrack ? "End of song" : "");
            if (npLyrics != null && npLyrics.synced) {
                int at = npLyrics.at(pos);
                for (int i = 0; i < npLyrLines.size(); i++) npLyrLines.get(i).setTextColor(i == at ? INK : i < at ? 0xB3FFFFFF : 0x80FFFFFF);
            }
        }
        if (lyrOpen && npLyrics != null && npLyrics.synced) {
            int at = npLyrics.at(pos);
            if (at != lyrCur) {
                lyrCur = at;
                for (int i = 0; i < lyrLines.size(); i++) lyrLines.get(i).setTextColor(i == at ? INK : i < at ? 0xA6FFFFFF : 0x73FFFFFF);
                if (at >= 0 && at < lyrLines.size()) {
                    TextView t = lyrLines.get(at);
                    lyrScroll.smoothScrollTo(0, Math.max(0, t.getTop() - lyrScroll.getHeight() / 3));
                }
            }
        }
    }

    @Override public boolean onKeyDown(int code, KeyEvent e) {
        if (code == KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE || code == KeyEvent.KEYCODE_HEADSETHOOK) { pl.toggle(); return true; }
        return super.onKeyDown(code, e);
    }

    static <T> T unused(T t) { return t; }

    static ColorDrawable none() { return new ColorDrawable(0); }
}
