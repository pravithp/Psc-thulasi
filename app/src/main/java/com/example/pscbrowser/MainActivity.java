package com.example.pscbrowser;

import android.annotation.SuppressLint;
import android.app.Activity;
import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PorterDuff;
import android.graphics.drawable.GradientDrawable;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.webkit.WebChromeClient;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.TextView;
import android.widget.Toast;
import androidx.swiperefreshlayout.widget.SwipeRefreshLayout;

public class MainActivity extends Activity {

    private static final String START_URL = "file:///android_asset/home.html";
    private static final String DESKTOP_UA =
        "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/120.0.0.0 Safari/537.36";
    private int bgColor() {
        String t = getSharedPreferences("psc", MODE_PRIVATE).getString("theme", "");
        boolean dark = "dark".equals(t) || ("".equals(t)
                && (getResources().getConfiguration().uiMode & android.content.res.Configuration.UI_MODE_NIGHT_MASK)
                == android.content.res.Configuration.UI_MODE_NIGHT_YES);
        return dark ? Color.parseColor("#0F1512") : Color.parseColor("#F4F7F5");
    }

    private void applyThemeBg() {
        int c = bgColor();
        if (web != null) web.setBackgroundColor(c);
        if (root != null) root.setBackgroundColor(c);
        if (settingsView != null) settingsView.setBackgroundColor(c);
    }

    private static final int NAV_IDLE = Color.parseColor("#C1C9BE");
    private static final int NAV_ACTIVE = Color.parseColor("#8AD98F");

    private WebView web;
    private ProgressBar progress;
    private PointerLayer pointer;
    private LinearLayout pill, navBack, navHome, navMode, navStar;
    private ImageView starIcon;
    private SwipeRefreshLayout swipe;
    private WebView settingsView;
    private FrameLayout root;
    private ImageView gear;
    private volatile boolean onHome = true;
    private volatile String curUrl;
    private volatile boolean adsOn = true;
    private String pendingApply;
    private Boolean chromeHome;
    private boolean pulling;
    private FrameLayout bubble;
    private LeafLoader loader;
    private ImageView modeIcon;
    private TextView modeLabel;
    private boolean pointerOn;
    private boolean collapsed;
    private SharedPreferences prefs;
    private SecureStore store;
    private LinearLayout navSettings;
    private android.webkit.ValueCallback<android.net.Uri[]> fileCb;
    private final java.util.Set<String> asked = new java.util.HashSet<>();
    private boolean saveDialogOpen;
    private static final int REQ_FILE = 77;
    private static final float[] POINTER_SCALES = {0.8f, 1.0f, 1.4f};
    private boolean zoomRestoring;
    private static final long COOKIE_DAYS = 30L * 24 * 3600;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final Runnable expandRun = () -> setCollapsed(false);

    private int dp(int v) {
        return (int) (v * getResources().getDisplayMetrics().density);
    }

    /** Bottom-bar item: icon above a small label. */
    private LinearLayout navItem(int icon, String label, ImageView[] iconOut, TextView[] labelOut) {
        LinearLayout item = new LinearLayout(this);
        item.setOrientation(LinearLayout.VERTICAL);
        item.setGravity(Gravity.CENTER);
        item.setContentDescription(label);
        item.setClickable(true);
        ImageView iv = new ImageView(this);
        iv.setImageResource(icon);
        iv.setColorFilter(NAV_IDLE, PorterDuff.Mode.SRC_IN);
        item.addView(iv, new LinearLayout.LayoutParams(dp(24), dp(24)));
        TextView tv = new TextView(this);
        tv.setText(label);
        tv.setVisibility(View.GONE);
        tv.setTextSize(11);
        tv.setTextColor(NAV_IDLE);
        tv.setGravity(Gravity.CENTER);
        tv.setPadding(0, dp(2), 0, 0);
        item.addView(tv, new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        TypedValue tvv = new TypedValue();
        getTheme().resolveAttribute(android.R.attr.selectableItemBackgroundBorderless, tvv, true);
        item.setForeground(getDrawable(tvv.resourceId));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(dp(48), ViewGroup.LayoutParams.MATCH_PARENT);
        lp.setMargins(dp(2), dp(4), dp(2), dp(4));
        item.setLayoutParams(lp);
        if (iconOut != null) iconOut[0] = iv;
        if (labelOut != null) labelOut[0] = tv;
        return item;
    }

    private void setNavActive(LinearLayout item, ImageView iv, TextView tv, boolean on) {
        GradientDrawable g = new GradientDrawable();
        g.setCornerRadius(dp(26));
        g.setColor(on ? Color.parseColor("#3C4B3C") : Color.TRANSPARENT);
        item.setBackground(g);
        iv.setColorFilter(on ? Color.parseColor("#D6E8D3") : NAV_IDLE, PorterDuff.Mode.SRC_IN);
        tv.setTextColor(on ? Color.parseColor("#D6E8D3") : NAV_IDLE);
    }

    private GradientDrawable glass(int radiusDp) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(Color.parseColor("#F01C211D"));
        g.setCornerRadius(dp(radiusDp));
        g.setStroke(dp(1), Color.parseColor("#2D332E"));
        return g;
    }

    @SuppressWarnings("deprecation")
    private void goFullscreen() {
        getWindow().getDecorView().setSystemUiVisibility(
            View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY
                | View.SYSTEM_UI_FLAG_FULLSCREEN
                | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION
                | View.SYSTEM_UI_FLAG_LAYOUT_STABLE
                | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN
                | View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION);
    }

    @Override
    public void onWindowFocusChanged(boolean hasFocus) {
        super.onWindowFocusChanged(hasFocus);
        if (hasFocus) goFullscreen();
    }

    @SuppressWarnings("deprecation")
    private void applyWebDark() {
        WebSettings s = web.getSettings();
        if (Build.VERSION.SDK_INT >= 33) {
            s.setAlgorithmicDarkeningAllowed(true);
        } else if (Build.VERSION.SDK_INT >= 29) {
            s.setForceDark(WebSettings.FORCE_DARK_ON);
        }
        web.setBackgroundColor(bgColor());
        pointer.setDark(true);
    }

    private void onUserScroll() {
        if (onHome) return;
        setCollapsed(true);
        handler.removeCallbacks(expandRun);
        handler.postDelayed(expandRun, 700);
    }

    /** Scrolling: pill shrinks into a small round Back button on the left. Stops: it grows back. */
    private void setCollapsed(boolean c) {
        if (c == collapsed) return;
        collapsed = c;
        pill.animate().cancel();
        bubble.animate().cancel();
        if (c) {
            pill.setPivotX(0);
            pill.setPivotY(pill.getHeight() / 2f);
            float shift = -(pill.getLeft() - dp(16));
            pill.animate().alpha(0f).scaleX(0.2f).scaleY(0.8f).translationX(shift)
                .setDuration(220).withEndAction(() -> { if (collapsed) pill.setVisibility(View.INVISIBLE); }).start();
            bubble.setVisibility(View.VISIBLE);
            bubble.setScaleX(0.5f);
            bubble.setScaleY(0.5f);
            bubble.animate().alpha(1f).scaleX(1f).scaleY(1f).setDuration(220).start();
        } else {
            pill.setVisibility(View.VISIBLE);
            pill.animate().alpha(1f).scaleX(1f).scaleY(1f).translationX(0f).setDuration(260).start();
            bubble.animate().alpha(0f).scaleX(0.5f).scaleY(0.5f).setDuration(180)
                .withEndAction(() -> { if (!collapsed) bubble.setVisibility(View.INVISIBLE); }).start();
        }
    }

    /** Home shows only the settings icon. Sites show the floating bar and allow pull-to-refresh. */
    private void updateChrome(String url) {
        curUrl = url;
        boolean home = url == null || url.startsWith("file:");
        if (chromeHome != null && chromeHome == home) return;
        chromeHome = home;
        onHome = home;
        handler.removeCallbacks(expandRun);
        collapsed = false;
        pill.animate().cancel();
        bubble.animate().cancel();
        swipe.setEnabled(!home);
        gear.setVisibility(View.GONE);
        bubble.setAlpha(0f);
        bubble.setVisibility(View.INVISIBLE);
        if (home) {
            pill.setVisibility(View.GONE);
        } else {
            pill.setAlpha(1f);
            pill.setScaleX(1f);
            pill.setScaleY(1f);
            pill.setTranslationX(0f);
            pill.setVisibility(View.VISIBLE);
        }
        applyPointerMode();
    }

    @SuppressLint("SetJavaScriptEnabled")
    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        prefs = getSharedPreferences("psc", MODE_PRIVATE);
        store = new SecureStore(this);
        pointerOn = prefs.getBoolean("pointer_v2", false); // pointer is OFF by default
        adsOn = prefs.getBoolean("block_ads", true);

        root = new FrameLayout(this);
        root.setBackgroundColor(bgColor());

        web = new WebView(this);
        WebSettings s = web.getSettings();
        s.setJavaScriptEnabled(true);
        s.setDomStorageEnabled(true);
        s.setUseWideViewPort(true);
        s.setLoadWithOverviewMode(true);
        s.setBuiltInZoomControls(true);
        s.setDisplayZoomControls(false);
        s.setSupportZoom(true);
        s.setUserAgentString(DESKTOP_UA);
        // Keep logins: accept cookies, and restore saved ones (WebView drops session cookies on restart)
        android.webkit.CookieManager cm = android.webkit.CookieManager.getInstance();
        cm.setAcceptCookie(true);
        cm.setAcceptThirdPartyCookies(web, true);
        restoreCookies();
        web.addJavascriptInterface(new Bridge(), "PscApp");
        web.setDownloadListener(this::startDownload);
        swipe = new SwipeRefreshLayout(this);
        swipe.setColorSchemeColors(NAV_ACTIVE);
        swipe.setProgressBackgroundColorSchemeColor(Color.parseColor("#1A2220"));
        swipe.setProgressViewOffset(false, dp(36), dp(96));
        swipe.setOnChildScrollUpCallback((parent, child) -> web.getScrollY() > 0);
        swipe.setOnRefreshListener(() -> {
            pulling = true;
            web.reload();
            handler.postDelayed(() -> swipe.setRefreshing(false), 8000);
        });
        swipe.addView(web, new ViewGroup.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        root.addView(swipe, new FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        pointer = new PointerLayer(this, web);
        pointer.setSizeScale(POINTER_SCALES[prefs.getInt("pointer_size", 1)]);
        root.addView(pointer, new FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        progress = new ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal);
        progress.setMax(100);
        progress.setVisibility(View.INVISIBLE);
        progress.setProgressTintList(android.content.res.ColorStateList.valueOf(NAV_ACTIVE));
        FrameLayout.LayoutParams pgp = new FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, dp(3), Gravity.TOP);
        root.addView(progress, pgp);

        // Loading animation: the logo leaf, breathing inside a turning ring
        loader = new LeafLoader(this);
        loader.setAlpha(0f);
        loader.setVisibility(View.GONE);
        root.addView(loader, new FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        // Floating pill
        pill = new LinearLayout(this);
        pill.setOrientation(LinearLayout.HORIZONTAL);
        pill.setBackground(glass(34));
        pill.setElevation(dp(10));
        pill.setPadding(dp(4), 0, dp(4), 0);
        ImageView[] io = new ImageView[1];
        TextView[] lo = new TextView[1];
        navBack = navItem(R.drawable.ic_back, "Back", null, null);
        navHome = navItem(R.drawable.ic_home, "Home", null, null);
        navSettings = navItem(R.drawable.ic_settings, "Settings", null, null);
        ImageView[] so = new ImageView[1];
        navStar = navItem(R.drawable.ic_star, "Save", so, null);
        starIcon = so[0];
        navMode = navItem(R.drawable.ic_mouse, "Pointer", io, lo);
        modeIcon = io[0];
        modeLabel = lo[0];
        pill.addView(navBack);
        pill.addView(navHome);
        pill.addView(navStar);
        pill.addView(navSettings);
        pill.addView(navMode);
        FrameLayout.LayoutParams plp = new FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.WRAP_CONTENT, dp(58), Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL);
        plp.bottomMargin = dp(22);
        root.addView(pill, plp);

        // Small round Back button, shown while scrolling
        bubble = new FrameLayout(this);
        bubble.setBackground(glass(28));
        bubble.setElevation(dp(10));
        ImageView bi = new ImageView(this);
        bi.setImageResource(R.drawable.ic_back);
        bi.setColorFilter(NAV_ACTIVE, PorterDuff.Mode.SRC_IN);
        bubble.addView(bi, new FrameLayout.LayoutParams(dp(24), dp(24), Gravity.CENTER));
        bubble.setAlpha(0f);
        bubble.setVisibility(View.INVISIBLE);
        FrameLayout.LayoutParams blp = new FrameLayout.LayoutParams(dp(52), dp(52), Gravity.BOTTOM | Gravity.START);
        blp.leftMargin = dp(16);
        blp.bottomMargin = dp(26);
        root.addView(bubble, blp);

        // Home page: one settings icon at the top
        gear = new ImageView(this);
        gear.setImageResource(R.drawable.ic_settings);
        gear.setContentDescription("Settings");
        gear.setColorFilter(NAV_IDLE, PorterDuff.Mode.SRC_IN);
        gear.setPadding(dp(11), dp(11), dp(11), dp(11));
        gear.setBackground(glass(22));
        gear.setElevation(dp(6));
        FrameLayout.LayoutParams glp = new FrameLayout.LayoutParams(dp(44), dp(44), Gravity.TOP | Gravity.END);
        glp.topMargin = dp(50);
        glp.rightMargin = dp(16);
        root.addView(gear, glp);

        // Full-screen settings page (a local page above everything)
        settingsView = new WebView(this);
        settingsView.setBackgroundColor(bgColor());
        settingsView.getSettings().setJavaScriptEnabled(true);
        settingsView.getSettings().setTextZoom(100);
        settingsView.addJavascriptInterface(new SettingsBridge(), "PscSettings");
        settingsView.setWebViewClient(new WebViewClient() {
            @Override
            public boolean shouldOverrideUrlLoading(WebView v, android.webkit.WebResourceRequest r) {
                return true; // this page never navigates anywhere
            }
        });
        settingsView.loadUrl("file:///android_asset/settings.html");
        settingsView.setVisibility(View.GONE);
        root.addView(settingsView, new FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        web.setWebViewClient(new WebViewClient() {
            @Override
            public void onPageStarted(WebView v, String url, Bitmap icon) {
                updateChrome(url);
                progress.setVisibility(View.VISIBLE);
                if (!url.startsWith("file:") && !pulling) loader.show();
            }

            @Override
            public android.webkit.WebResourceResponse shouldInterceptRequest(WebView v,
                                                                              android.webkit.WebResourceRequest r) {
                if (adsOn && isAdHost(r.getUrl().getHost())) {
                    return new android.webkit.WebResourceResponse("text/plain", "UTF-8",
                        new java.io.ByteArrayInputStream(new byte[0]));
                }
                return null;
            }

            @Override
            public void doUpdateVisitedHistory(WebView v, String url, boolean isReload) {
                updateChrome(url);
                updateStar();
            }

            @Override
            public void onReceivedError(WebView v, android.webkit.WebResourceRequest r,
                                        android.webkit.WebResourceError e) {
                if (!r.isForMainFrame()) return;
                String why = String.valueOf(e.getDescription()).replace("<", "&lt;");
                String html = "<html><head><meta name='viewport' content='width=device-width,initial-scale=1'>"
                    + "<style>body{margin:0;background:#0b0f0e;color:#e6edea;font-family:sans-serif;display:flex;"
                    + "min-height:100vh;align-items:center;justify-content:center;text-align:center;padding:24px;box-sizing:border-box}"
                    + "h1{font-size:22px;margin:12px 0 6px}p{color:#8fa39b;font-size:14px}"
                    + "button{margin-top:18px;background:#6fcf78;color:#0b0f0e;border:0;border-radius:999px;"
                    + "padding:14px 28px;font-weight:700;font-size:16px}</style></head><body><div>"
                    + "<div style='font-size:56px'>&#127811;</div><h1>Can't open this page</h1><p>" + why
                    + "</p><button onclick='location.reload()'>Try again</button></div></body></html>";
                String u = r.getUrl().toString();
                v.loadDataWithBaseURL(u, html, "text/html", "UTF-8", u);
            }

            @Override
            public void onScaleChanged(WebView v, float oldScale, float newScale) {
                if (zoomRestoring || !prefs.getBoolean("remember_zoom", true)) return;
                String h = hostOf(v.getUrl());
                if (h != null) prefs.edit().putFloat("zoom_" + h, newScale).apply();
            }

            @Override
            public void onPageFinished(WebView v, String url) {
                restoreZoom(url);
                progress.setVisibility(View.INVISIBLE);
                loader.hide();
                pulling = false;
                swipe.setRefreshing(false);
                saveCookies(url);
                recordRecent(url, v.getTitle());
                if (pendingApply != null && url != null && url.replaceAll("[#?].*$", "").replaceAll("/+$", "")
                        .equals(pendingApply.replaceAll("[#?].*$", "").replaceAll("/+$", ""))) {
                    pendingApply = null;
                    v.evaluateJavascript(APPLY_JS, r -> {
                        if (r != null && r.contains("none"))
                            Toast.makeText(MainActivity.this, "Apply link not found. Use the Apply button on the page.",
                                Toast.LENGTH_LONG).show();
                    });
                }
                if (adsOn) v.evaluateJavascript(ADS_JS, null);
                v.evaluateJavascript(HOOK_JS, null);
            }
        });
        web.setWebChromeClient(new WebChromeClient() {
            @Override
            public void onProgressChanged(WebView v, int p) {
                progress.setProgress(p);
            }

            @Override
            public boolean onShowFileChooser(WebView w, android.webkit.ValueCallback<android.net.Uri[]> cb,
                                             FileChooserParams params) {
                if (fileCb != null) fileCb.onReceiveValue(null);
                fileCb = cb;
                try {
                    startActivityForResult(params.createIntent(), REQ_FILE);
                } catch (Exception e) {
                    fileCb = null;
                    Toast.makeText(MainActivity.this, "Cannot open file picker", Toast.LENGTH_SHORT).show();
                    return false;
                }
                return true;
            }
        });
        web.setOnScrollChangeListener((v, x, y, ox, oy) -> {
            if (Math.abs(y - oy) + Math.abs(x - ox) < 2) return;
            onUserScroll();
        });
        // Also react to finger drags, for pages that scroll inside their own boxes
        final float[] down = new float[2];
        web.setOnTouchListener((v, e) -> {
            switch (e.getActionMasked()) {
                case MotionEvent.ACTION_DOWN:
                    down[0] = e.getX();
                    down[1] = e.getY();
                    break;
                case MotionEvent.ACTION_MOVE:
                    if (Math.abs(e.getY() - down[1]) > dp(10) || Math.abs(e.getX() - down[0]) > dp(10)) onUserScroll();
                    break;
                case MotionEvent.ACTION_UP:
                case MotionEvent.ACTION_CANCEL:
                    if (collapsed) {
                        handler.removeCallbacks(expandRun);
                        handler.postDelayed(expandRun, 700);
                    }
                    break;
            }
            return false;
        });
        pointer.onScroll = this::onUserScroll;

        navBack.setOnClickListener(v -> { if (web.canGoBack()) web.goBack(); });
        bubble.setOnClickListener(v -> { if (web.canGoBack()) web.goBack(); });
        gear.setOnClickListener(v -> showSettings());
        navHome.setOnClickListener(v -> web.loadUrl(START_URL));
        navSettings.setOnClickListener(v -> showSettings());
        navStar.setOnClickListener(v -> toggleBookmark());
        navMode.setOnClickListener(v -> {
            pointerOn = !pointerOn;
            prefs.edit().putBoolean("pointer_v2", pointerOn).apply();
            applyPointerMode();
            Toast.makeText(this, pointerOn ? "Pointer on" : "Pointer off: normal touch",
                Toast.LENGTH_SHORT).show();
        });

        if (Build.VERSION.SDK_INT >= 28) {
            android.view.WindowManager.LayoutParams wl = getWindow().getAttributes();
            wl.layoutInDisplayCutoutMode = Build.VERSION.SDK_INT >= 30
                ? android.view.WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS
                : android.view.WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES;
            getWindow().setAttributes(wl);
        }
        getWindow().setStatusBarColor(Color.TRANSPARENT);
        getWindow().setNavigationBarColor(Color.TRANSPARENT);
        setContentView(root);
        goFullscreen();
        applyWebDark();
        String openUrl = getIntent() == null ? null : getIntent().getStringExtra("open_url");
        updateChrome(openUrl != null ? openUrl : START_URL);
        web.loadUrl(openUrl != null ? openUrl : START_URL);
        if (!prefs.getBoolean("alerts_off", false)) { // job alerts are switched off for now
            JobAlerts.cancel(this);
            prefs.edit().putBoolean("alerts_off", true).apply();
        }
        maybeCheckUpdateOnStart();
        // Fetch the job list in the background so it is ready when Latest jobs is opened
        new Thread(() -> {
            try {
                prefs.edit().putString("jobs_cache", Jobs.fetch().toString()).apply();
            } catch (Exception ignored) {
            }
        }).start();
    }

    // ---------- file upload ----------
    @Override
    protected void onActivityResult(int req, int res, android.content.Intent data) {
        if (req == REQ_FILE) {
            if (fileCb != null) {
                fileCb.onReceiveValue(WebChromeClient.FileChooserParams.parseResult(res, data));
                fileCb = null;
            }
            return;
        }
        super.onActivityResult(req, res, data);
    }

    // ---------- downloads ----------
    private void startDownload(String url, String ua, String cd, String mime, long len) {
        if (url.startsWith("blob:") || url.startsWith("data:")) {
            Toast.makeText(this, "This kind of download is not supported yet", Toast.LENGTH_LONG).show();
            return;
        }
        try {
            String name = android.webkit.URLUtil.guessFileName(url, cd, mime);
            android.app.DownloadManager.Request r = new android.app.DownloadManager.Request(android.net.Uri.parse(url));
            r.setMimeType(mime);
            String ck = android.webkit.CookieManager.getInstance().getCookie(url);
            if (ck != null) r.addRequestHeader("Cookie", ck);
            r.addRequestHeader("User-Agent", ua);
            r.setTitle(name);
            r.setNotificationVisibility(android.app.DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED);
            r.setDestinationInExternalPublicDir(android.os.Environment.DIRECTORY_DOWNLOADS, name);
            ((android.app.DownloadManager) getSystemService(Context.DOWNLOAD_SERVICE)).enqueue(r);
            Toast.makeText(this, "Downloading " + name + " (see Downloads)", Toast.LENGTH_LONG).show();
        } catch (Exception e) {
            Toast.makeText(this, "Download failed", Toast.LENGTH_LONG).show();
        }
    }

    // ---------- keep login (cookies) ----------
    private static String origin(String url) {
        try {
            android.net.Uri u = android.net.Uri.parse(url);
            if (u.getHost() == null || !"https".equals(u.getScheme()) && !"http".equals(u.getScheme())) return null;
            return u.getScheme() + "://" + u.getHost();
        } catch (Exception e) {
            return null;
        }
    }

    private void saveCookies(String url) {
        String o = origin(url);
        if (o == null) return;
        try {
            String ck = android.webkit.CookieManager.getInstance().getCookie(url);
            org.json.JSONObject all = store.getJson("cookies");
            if (ck == null || ck.isEmpty()) all.remove(o); else all.put(o, ck);
            store.putJson("cookies", all);
        } catch (Exception ignored) {
        }
    }

    private void restoreCookies() {
        try {
            android.webkit.CookieManager cm = android.webkit.CookieManager.getInstance();
            org.json.JSONObject all = store.getJson("cookies");
            java.util.Iterator<String> it = all.keys();
            while (it.hasNext()) {
                String o = it.next();
                for (String pair : all.getString(o).split(";\\s*")) {
                    if (pair.contains("=")) cm.setCookie(o + "/", pair + "; Max-Age=" + COOKIE_DAYS + "; Path=/");
                }
            }
            cm.flush();
        } catch (Exception ignored) {
        }
    }

    @Override
    protected void onPause() {
        super.onPause();
        saveCookies(web.getUrl() == null ? "" : web.getUrl());
        android.webkit.CookieManager.getInstance().flush();
    }

    // ---------- open from notification ----------
    @Override
    protected void onNewIntent(android.content.Intent intent) {
        super.onNewIntent(intent);
        setIntent(intent);
        String u = intent.getStringExtra("open_url");
        if (u != null) web.loadUrl(u);
    }

    // ---------- settings ----------
    private static String hostOf(String url) {
        if (url == null || url.startsWith("file:")) return null;
        try { return android.net.Uri.parse(url).getHost(); } catch (Exception e) { return null; }
    }

    @SuppressWarnings("deprecation")
    private void restoreZoom(String url) {
        String h = hostOf(url);
        if (h == null || !prefs.getBoolean("remember_zoom", true)) return;
        final float saved = prefs.getFloat("zoom_" + h, 0f);
        if (saved <= 0f) return;
        handler.postDelayed(() -> {
            float cur = web.getScale();
            if (cur > 0 && Math.abs(saved - cur) / cur > 0.03f) {
                zoomRestoring = true;
                web.zoomBy(Math.max(0.01f, Math.min(100f, saved / cur)));
                handler.postDelayed(() -> zoomRestoring = false, 600);
            }
        }, 400);
    }

    private android.app.AlertDialog.Builder dlg(String title) {
        return new android.app.AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert).setTitle(title);
    }

    private boolean settingsOpen() {
        return settingsView.getVisibility() == View.VISIBLE;
    }

    private void showSettings() {
        if (settingsOpen()) return;
        settingsView.evaluateJavascript("if(window.load)load()", null);
        settingsView.setAlpha(0f);
        settingsView.setTranslationY(dp(28));
        settingsView.setVisibility(View.VISIBLE);
        settingsView.animate().alpha(1f).translationY(0f).setDuration(220).start();
    }

    private void hideSettings() {
        settingsView.animate().cancel();
        settingsView.animate().alpha(0f).translationY(dp(28)).setDuration(180)
            .withEndAction(() -> settingsView.setVisibility(View.GONE)).start();
    }

    /** Called only by our own local settings page. */
    private class SettingsBridge {
        @android.webkit.JavascriptInterface
        public String getTheme() { return getSharedPreferences("psc", MODE_PRIVATE).getString("theme", ""); }

        @android.webkit.JavascriptInterface
        public void setTheme(String t) {
            if (!"dark".equals(t) && !"light".equals(t)) t = "";
            getSharedPreferences("psc", MODE_PRIVATE).edit().putString("theme", t).apply();
            runOnUiThread(() -> applyThemeBg());
        }

        @android.webkit.JavascriptInterface
        public String state() {
            try {
                String u = curUrl;
                org.json.JSONObject o = new org.json.JSONObject();
                o.put("home", onHome);
                o.put("host", onHome || hostOf(u) == null ? "" : hostOf(u));
                o.put("ps", prefs.getInt("pointer_size", 1));
                o.put("zoom", prefs.getBoolean("remember_zoom", true));
                o.put("ads", adsOn);
                o.put("pw", store.getJson("creds").length());
                o.put("bm", bookmarks().length());
                o.put("ver", "1." + currentBuild());
                return o.toString();
            } catch (Exception e) {
                return "{}";
            }
        }

        @android.webkit.JavascriptInterface
        public String passwords() {
            org.json.JSONArray out = new org.json.JSONArray();
            try {
                org.json.JSONObject c = store.getJson("creds");
                java.util.Iterator<String> it = c.keys();
                while (it.hasNext()) {
                    String h = it.next();
                    out.put(new org.json.JSONObject().put("h", h).put("u", c.getJSONObject(h).optString("u")));
                }
            } catch (Exception ignored) {
            }
            return out.toString();
        }

        @android.webkit.JavascriptInterface
        public String bookmarkList() {
            return bookmarks().toString();
        }

        @android.webkit.JavascriptInterface
        public void delPassword(String host) {
            org.json.JSONObject c = store.getJson("creds");
            c.remove(host);
            store.putJson("creds", c);
        }

        @android.webkit.JavascriptInterface
        public void delBookmark(int i) {
            org.json.JSONArray a = bookmarks();
            org.json.JSONArray out = new org.json.JSONArray();
            for (int k = 0; k < a.length(); k++) if (k != i) out.put(a.opt(k));
            prefs.edit().putString("bookmarks", out.toString()).apply();
        }

        @android.webkit.JavascriptInterface
        public void setPointer(int n) {
            if (n < 0 || n > 2) return;
            prefs.edit().putInt("pointer_size", n).apply();
            runOnUiThread(() -> pointer.setSizeScale(POINTER_SCALES[n]));
        }

        @android.webkit.JavascriptInterface
        public void setZoom(boolean on) {
            prefs.edit().putBoolean("remember_zoom", on).apply();
        }

        @android.webkit.JavascriptInterface
        public void setAds(boolean on) {
            adsOn = on;
            prefs.edit().putBoolean("block_ads", on).apply();
        }

        @android.webkit.JavascriptInterface
        public void close() {
            runOnUiThread(MainActivity.this::hideSettings);
        }

        @android.webkit.JavascriptInterface
        public void act(String a) {
            runOnUiThread(() -> {
                switch (a) {
                    case "autofill":
                        if (onHome) return;
                        hideSettings();
                        autofill();
                        break;
                    case "bookmark":
                        if (onHome) return;
                        addBookmark();
                        settingsView.evaluateJavascript("load()", null);
                        break;
                    case "update":
                        checkUpdate(true);
                        break;
                    default:
                }
            });
        }
    }

    private void recordRecent(String url, String title) {
        String h = hostOf(url);
        if (h == null || url == null || !url.startsWith("http")) return;
        try {
            org.json.JSONArray old = new org.json.JSONArray(prefs.getString("recent", "[]"));
            org.json.JSONArray out = new org.json.JSONArray();
            out.put(new org.json.JSONObject().put("t", title == null || title.isEmpty() ? h : title).put("u", url));
            for (int i = 0; i < old.length() && out.length() < 6; i++) {
                if (!h.equals(hostOf(old.getJSONObject(i).optString("u")))) out.put(old.get(i));
            }
            prefs.edit().putString("recent", out.toString()).apply();
        } catch (Exception ignored) {
        }
    }

    private org.json.JSONArray bookmarks() {
        try { return new org.json.JSONArray(prefs.getString("bookmarks", "[]")); }
        catch (Exception e) { return new org.json.JSONArray(); }
    }

    private int bookmarkIndex(String u) {
        org.json.JSONArray a = bookmarks();
        for (int i = 0; i < a.length(); i++) if (u.equals(a.optJSONObject(i).optString("u"))) return i;
        return -1;
    }

    private void updateStar() {
        String u = web.getUrl();
        boolean on = u != null && !u.startsWith("file:") && bookmarkIndex(u) >= 0;
        starIcon.setImageResource(on ? R.drawable.ic_star_filled : R.drawable.ic_star);
        starIcon.setColorFilter(on ? Color.parseColor("#FFC857") : NAV_IDLE, PorterDuff.Mode.SRC_IN);
        navStar.setContentDescription(on ? "Remove bookmark" : "Bookmark this page");
    }

    private void toggleBookmark() {
        String u = web.getUrl();
        if (onHome || u == null || u.startsWith("data:")) return;
        int idx = bookmarkIndex(u);
        if (idx >= 0) {
            org.json.JSONArray a = bookmarks();
            org.json.JSONArray out = new org.json.JSONArray();
            for (int k = 0; k < a.length(); k++) if (k != idx) out.put(a.opt(k));
            prefs.edit().putString("bookmarks", out.toString()).apply();
            Toast.makeText(this, "Bookmark removed", Toast.LENGTH_SHORT).show();
        } else {
            addBookmark();
        }
        updateStar();
    }

    private void addBookmark() {
        String u = web.getUrl();
        if (u == null || u.startsWith("file:") || u.startsWith("data:")) {
            Toast.makeText(this, "Open a website first, then bookmark it", Toast.LENGTH_LONG).show();
            return;
        }
        try {
            org.json.JSONArray a = bookmarks();
            for (int i = 0; i < a.length(); i++) {
                if (u.equals(a.getJSONObject(i).optString("u"))) {
                    Toast.makeText(this, "Already bookmarked", Toast.LENGTH_SHORT).show();
                    return;
                }
            }
            String t = web.getTitle();
            a.put(new org.json.JSONObject().put("t", t == null || t.isEmpty() ? u : t).put("u", u));
            prefs.edit().putString("bookmarks", a.toString()).apply();
            Toast.makeText(this, "Bookmarked", Toast.LENGTH_SHORT).show();
            updateStar();
        } catch (Exception ignored) {
        }
    }

    // ---------- app update ----------
    private int currentBuild() {
        try {
            String v = getPackageManager().getPackageInfo(getPackageName(), 0).versionName;
            return Integer.parseInt(v.substring(v.lastIndexOf('.') + 1));
        } catch (Exception e) {
            return 0;
        }
    }

    private void maybeCheckUpdateOnStart() {
        long last = prefs.getLong("update_checked", 0);
        if (System.currentTimeMillis() - last < 20L * 3600 * 1000) return;
        prefs.edit().putLong("update_checked", System.currentTimeMillis()).apply();
        checkUpdate(false);
    }

    private void checkUpdate(final boolean manual) {
        final String token = store.get("gh_token");
        if (manual) Toast.makeText(this, "Checking for update...", Toast.LENGTH_SHORT).show();
        new Thread(() -> {
            try {
                final UpdateChecker.Info info = UpdateChecker.latest(token);
                runOnUiThread(() -> {
                    if (info.number > currentBuild()) promptUpdate(info, token);
                    else if (manual) Toast.makeText(this, "You have the latest version (1." + currentBuild() + ")",
                        Toast.LENGTH_LONG).show();
                });
            } catch (UpdateChecker.AuthException e) {
                if (manual) runOnUiThread(this::askToken);
            } catch (Exception e) {
                if (manual) runOnUiThread(() -> Toast.makeText(this, "Update check failed: " + e.getMessage(),
                    Toast.LENGTH_LONG).show());
            }
        }).start();
    }

    private void askToken() {
        final android.widget.EditText in = new android.widget.EditText(this);
        in.setSingleLine(true);
        in.setHint("GitHub token");
        FrameLayout box = new FrameLayout(this);
        box.setPadding(dp(20), dp(8), dp(20), 0);
        box.addView(in, new FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        new android.app.AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert)
            .setTitle("GitHub token needed")
            .setMessage("The app's GitHub repository is private. Paste a read-only token for it "
                + "(GitHub > Settings > Developer settings > Fine-grained tokens > only this repo > Contents: Read-only). "
                + "It is stored encrypted on this phone.")
            .setView(box)
            .setPositiveButton("Save", (d, w) -> {
                String t = in.getText().toString().trim();
                if (t.isEmpty()) return;
                store.put("gh_token", t);
                checkUpdate(true);
            })
            .setNegativeButton("Cancel", null)
            .show();
    }

    private TextView label(String t, int sp, String color, boolean bold) {
        TextView v = new TextView(this);
        v.setText(t);
        v.setTextSize(sp);
        v.setTextColor(Color.parseColor(color));
        if (bold) v.setTypeface(android.graphics.Typeface.DEFAULT_BOLD);
        return v;
    }

    private TextView pillButton(String t, boolean filled) {
        TextView b = label(t, 15, filled ? "#003918" : "#8AD98F", true);
        b.setGravity(Gravity.CENTER);
        b.setPadding(dp(22), dp(12), dp(22), dp(12));
        GradientDrawable g = new GradientDrawable();
        g.setCornerRadius(dp(24));
        g.setColor(filled ? Color.parseColor("#8AD98F") : Color.TRANSPARENT);
        b.setBackground(g);
        return b;
    }

    private void promptUpdate(final UpdateChecker.Info info, final String token) {
        final android.app.Dialog d = new android.app.Dialog(this);
        d.requestWindowFeature(android.view.Window.FEATURE_NO_TITLE);
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setPadding(dp(24), dp(24), dp(24), dp(16));
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(Color.parseColor("#1C211D"));
        bg.setCornerRadius(dp(28));
        card.setBackground(bg);

        ImageView ic = new ImageView(this);
        ic.setImageResource(R.drawable.ic_refresh);
        ic.setColorFilter(Color.parseColor("#D6E8D3"), PorterDuff.Mode.SRC_IN);
        ic.setPadding(dp(14), dp(14), dp(14), dp(14));
        GradientDrawable icbg = new GradientDrawable();
        icbg.setShape(GradientDrawable.OVAL);
        icbg.setColor(Color.parseColor("#3C4B3C"));
        ic.setBackground(icbg);
        card.addView(ic, new LinearLayout.LayoutParams(dp(56), dp(56)));

        TextView title = label("Update available", 22, "#E0E4DE", true);
        title.setPadding(0, dp(16), 0, 0);
        card.addView(title);
        String mb = info.size > 0 ? String.format(java.util.Locale.US, "  \u00B7  %.1f MB", info.size / 1048576.0) : "";
        TextView ver = label("Version 1." + currentBuild() + "  \u2192  " + info.tag.replaceFirst("^v", "") + mb,
            14, "#8AD98F", false);
        ver.setPadding(0, dp(4), 0, dp(14));
        card.addView(ver);

        if (!info.notes.isEmpty()) {
            card.addView(label("What's new", 12, "#A7B0A5", true));
            TextView nt = label(info.notes, 14, "#C1C9BE", false);
            nt.setPadding(0, dp(6), 0, dp(6));
            android.widget.ScrollView sv = new android.widget.ScrollView(this);
            sv.addView(nt);
            card.addView(sv, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(120)));
        }

        final ProgressBar pb = new ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal);
        pb.setMax(100);
        pb.setProgressTintList(android.content.res.ColorStateList.valueOf(NAV_ACTIVE));
        pb.setVisibility(View.GONE);
        LinearLayout.LayoutParams pbp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(6));
        pbp.topMargin = dp(12);
        card.addView(pb, pbp);
        final TextView status = label("", 13, "#A7B0A5", false);
        status.setPadding(0, dp(6), 0, 0);
        card.addView(status);

        LinearLayout row = new LinearLayout(this);
        row.setGravity(Gravity.END);
        row.setPadding(0, dp(12), 0, 0);
        final TextView later = pillButton("Later", false);
        final TextView go = pillButton("Update", true);
        row.addView(later);
        row.addView(go);
        card.addView(row);
        later.setOnClickListener(v -> d.dismiss());
        go.setOnClickListener(v -> {
            go.setEnabled(false);
            later.setEnabled(false);
            go.setAlpha(0.5f);
            d.setCancelable(false);
            pb.setVisibility(View.VISIBLE);
            status.setText("Downloading...");
            new Thread(() -> {
                try {
                    final java.io.File f = UpdateChecker.download(getApplicationContext(), info, token, pc ->
                        runOnUiThread(() -> { pb.setProgress(pc); status.setText("Downloading " + pc + "%"); }));
                    runOnUiThread(() -> { d.dismiss(); installApk(f); });
                } catch (Exception e) {
                    runOnUiThread(() -> {
                        status.setText("Download failed: " + e.getMessage());
                        go.setEnabled(true);
                        later.setEnabled(true);
                        go.setAlpha(1f);
                        go.setText("Try again");
                        d.setCancelable(true);
                    });
                }
            }).start();
        });
        d.setContentView(card);
        d.getWindow().setBackgroundDrawable(new android.graphics.drawable.ColorDrawable(Color.TRANSPARENT));
        d.getWindow().setLayout((int) (getResources().getDisplayMetrics().widthPixels * 0.9f),
            ViewGroup.LayoutParams.WRAP_CONTENT);
        d.show();
    }

    private void installApk(java.io.File f) {
        if (Build.VERSION.SDK_INT >= 26 && !getPackageManager().canRequestPackageInstalls()) {
            Toast.makeText(this, "Allow installs from this app, then check for update again", Toast.LENGTH_LONG).show();
            startActivity(new android.content.Intent(android.provider.Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                android.net.Uri.parse("package:" + getPackageName())));
            return;
        }
        android.net.Uri uri = androidx.core.content.FileProvider.getUriForFile(this,
            getPackageName() + ".fileprovider", f);
        startActivity(new android.content.Intent(android.content.Intent.ACTION_VIEW)
            .setDataAndType(uri, "application/vnd.android.package-archive")
            .addFlags(android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION));
    }

    /** Finds the "Apply Now" link on a job post and goes straight to it. */
    private static final String APPLY_JS =
        "(function(){var a=[].slice.call(document.querySelectorAll('a[href]')).filter(function(x){"
        + "return /apply\\s*(now|online|here)|^apply$/i.test((x.innerText||'').trim())&&/^https?:/i.test(x.href)"
        + "&&x.href.split('#')[0]!==location.href.split('#')[0];});"
        + "if(a.length){location.href=a[0].href;return 'ok';}return 'none';})();";

    // ---------- ad blocker ----------
    private static final String[] AD_HOSTS = {
        "doubleclick.net", "googlesyndication.com", "googleadservices.com", "adservice.google.com",
        "googletagservices.com", "2mdn.net", "adsystem.com", "amazon-adsystem.com", "taboola.com",
        "outbrain.com", "adnxs.com", "criteo.com", "criteo.net", "popads.net", "propellerads.com",
        "adsterra.com", "exoclick.com", "mgid.com", "revcontent.com", "pubmatic.com",
        "rubiconproject.com", "openx.net", "moatads.com", "adsafeprotected.com", "smartadserver.com",
        "adform.net", "media.net", "onesignal.com", "popcash.net", "hilltopads.net"};

    private static boolean isAdHost(String host) {
        if (host == null) return false;
        for (String d : AD_HOSTS) if (host.equals(d) || host.endsWith("." + d)) return true;
        return false;
    }

    /** Hides leftover ad boxes. Skipped on government sites so nothing real is hidden. */
    private static final String ADS_JS =
        "(function(){var h=location.hostname;if(/\\.(gov|nic)\\.in$/.test(h)||location.protocol==='file:')return;"
        + "if(document.getElementById('__pscads'))return;var s=document.createElement('style');s.id='__pscads';"
        + "s.textContent='ins.adsbygoogle,.adsbygoogle,iframe[src*=doubleclick],iframe[src*=googlesyndication],"
        + "iframe[src*=adservice],iframe[id^=google_ads],div[id^=google_ads],[id^=div-gpt-ad],[class*=adsbygoogle],"
        + "[aria-label=Advertisement],.advertisement,.ad-container,.ad-slot,.ad-banner,.sticky-ad,[id^=taboola],"
        + "[class*=taboola],[id^=outbrain]{display:none!important}';(document.head||document.documentElement).appendChild(s);})();";

    // ---------- saved passwords ----------
    private static final String HOOK_JS =
        "(function(){if(window.__pscHook)return;window.__pscHook=true;"
        + "function grab(){var pw=document.querySelector('input[type=password]');if(!pw||!pw.value)return;"
        + "var ins=[].slice.call(document.querySelectorAll('input'));var ix=ins.indexOf(pw);var u='';"
        + "for(var i=ix-1;i>=0;i--){var t=(ins[i].type||'text').toLowerCase();"
        + "if(['text','email','tel','number'].indexOf(t)>=0&&ins[i].value){u=ins[i].value;break;}}"
        + "try{PscApp.onLogin(location.hostname,u,pw.value);}catch(e){}}"
        + "document.addEventListener('submit',grab,true);"
        + "document.addEventListener('click',function(e){var b=e.target.closest&&e.target.closest('button,input[type=submit],input[type=button],a');"
        + "if(!b)return;var tx=(b.innerText||b.value||'');if(b.type==='submit'||/log\\s*in|sign\\s*in|submit|login/i.test(tx))grab();},true);"
        + "document.addEventListener('keydown',function(e){if(e.key==='Enter')grab();},true);})();";

    private class Bridge {
        @android.webkit.JavascriptInterface
        public String getTheme() { return getSharedPreferences("psc", MODE_PRIVATE).getString("theme", ""); }

        @android.webkit.JavascriptInterface
        public void setTheme(String t) {
            if (!"dark".equals(t) && !"light".equals(t)) t = "";
            getSharedPreferences("psc", MODE_PRIVATE).edit().putString("theme", t).apply();
            runOnUiThread(() -> applyThemeBg());
        }

        @android.webkit.JavascriptInterface
        public void action(String a) {
            runOnUiThread(() -> {
                String u = web.getUrl();
                if (u == null || !u.startsWith("file:")) return; // only our own home page may do this
                if ("settings".equals(a)) showSettings();
                else if ("update".equals(a)) checkUpdate(true);
            });
        }

        @android.webkit.JavascriptInterface
        public void applyJob(String url) {
            if (!onHome || url == null || !url.startsWith("http")) return;
            runOnUiThread(() -> {
                pendingApply = url;
                web.loadUrl(url);
                handler.postDelayed(() -> pendingApply = null, 25000);
            });
        }

        @android.webkit.JavascriptInterface
        public void removeItem(String list, int i) {
            if (!onHome) return;
            String key = "bookmarks".equals(list) ? "bookmarks" : "recent";
            try {
                org.json.JSONArray a = new org.json.JSONArray(prefs.getString(key, "[]"));
                org.json.JSONArray out = new org.json.JSONArray();
                for (int k = 0; k < a.length(); k++) if (k != i) out.put(a.get(k));
                prefs.edit().putString(key, out.toString()).apply();
            } catch (Exception ignored) {
            }
        }

        @android.webkit.JavascriptInterface
        public void clearList(String list) {
            if (!onHome) return;
            prefs.edit().putString("bookmarks".equals(list) ? "bookmarks" : "recent", "[]").apply();
        }

        @android.webkit.JavascriptInterface
        public String getQuestions() {
            if (!onHome) return "[]";
            String c = prefs.getString("quiz_cache", null);
            if (c != null) return c;
            try (java.io.InputStream in = getAssets().open("questions.json")) {
                java.io.ByteArrayOutputStream o = new java.io.ByteArrayOutputStream();
                byte[] b = new byte[8192];
                int n;
                while ((n = in.read(b)) > 0) o.write(b, 0, n);
                return o.toString("UTF-8");
            } catch (Exception e) {
                return "[]";
            }
        }

        @android.webkit.JavascriptInterface
        public void fetchQuestions() {
            if (!onHome) return;
            new Thread(() -> {
                try {
                    java.net.HttpURLConnection c = (java.net.HttpURLConnection) new java.net.URL(
                        "https://raw.githubusercontent.com/pravithp/Psc-question/main/questions.json").openConnection();
                    c.setConnectTimeout(8000);
                    c.setReadTimeout(10000);
                    if (c.getResponseCode() != 200) return;
                    java.io.ByteArrayOutputStream o = new java.io.ByteArrayOutputStream();
                    try (java.io.InputStream in = c.getInputStream()) {
                        byte[] b = new byte[8192];
                        int n;
                        while ((n = in.read(b)) > 0) o.write(b, 0, n);
                    }
                    final String text = o.toString("UTF-8");
                    if (new org.json.JSONArray(text).length() == 0) return;
                    prefs.edit().putString("quiz_cache", text).apply();
                    runOnUiThread(() -> { if (onHome) web.evaluateJavascript("window.onQuestions&&window.onQuestions(" + text + ")", null); });
                } catch (Exception ignored) {
                }
            }).start();
        }

        @android.webkit.JavascriptInterface
        public String getJobsCache() {
            if (!onHome) return "[]";
            return prefs.getString("jobs_cache", "[]");
        }

        @android.webkit.JavascriptInterface
        public void fetchJobs() {
            if (!onHome) return;
            new Thread(() -> {
                String js;
                try {
                    org.json.JSONArray arr = Jobs.fetch();
                    prefs.edit().putString("jobs_cache", arr.toString()).apply();
                    js = "window.onJobs(" + arr.toString() + ",'')";
                } catch (Exception e) {
                    js = "window.onJobs(null," + org.json.JSONObject.quote(String.valueOf(e.getMessage())) + ")";
                }
                final String run = js;
                runOnUiThread(() -> {
                    if (onHome) web.evaluateJavascript(run, null);
                });
            }).start();
        }

        @android.webkit.JavascriptInterface
        public String getRecent() {
            if (!onHome) return "[]";
            return prefs.getString("recent", "[]");
        }

        @android.webkit.JavascriptInterface
        public String getBookmarks() {
            if (!onHome) return "[]";
            return prefs.getString("bookmarks", "[]");
        }

        @android.webkit.JavascriptInterface
        public void onLogin(String host, String user, String pass) {
            runOnUiThread(() -> offerSave(host, user, pass));
        }
    }

    private void offerSave(String host, String user, String pass) {
        if (saveDialogOpen || host == null || pass == null || pass.isEmpty()) return;
        try {
            org.json.JSONObject creds = store.getJson("creds");
            org.json.JSONObject old = creds.optJSONObject(host);
            if (old != null && pass.equals(old.optString("p")) && user.equals(old.optString("u"))) return;
            String key = host + "|" + user + "|" + pass.hashCode();
            if (!asked.add(key)) return;
            saveDialogOpen = true;
            new android.app.AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert)
                .setTitle("Save password?")
                .setMessage(host + "\n" + (user.isEmpty() ? "(no username)" : user))
                .setPositiveButton("Save", (d, w) -> {
                    try {
                        org.json.JSONObject c = store.getJson("creds");
                        c.put(host, new org.json.JSONObject().put("u", user).put("p", pass));
                        store.putJson("creds", c);
                        Toast.makeText(this, "Saved. Use Autofill on the login page.", Toast.LENGTH_SHORT).show();
                    } catch (Exception ignored) {
                    }
                })
                .setNegativeButton("Not now", null)
                .setOnDismissListener(d -> saveDialogOpen = false)
                .show();
        } catch (Exception ignored) {
        }
    }

    private void autofill() {
        String url = web.getUrl();
        String o = url == null ? null : origin(url);
        String host = o == null ? null : android.net.Uri.parse(url).getHost();
        org.json.JSONObject c = host == null ? null : store.getJson("creds").optJSONObject(host);
        if (c == null) {
            Toast.makeText(this, "No saved password for this site yet. Log in once and tap Save.", Toast.LENGTH_LONG).show();
            return;
        }
        String js = "(function(u,p){function set(el,v){var s=Object.getOwnPropertyDescriptor(HTMLInputElement.prototype,'value').set;"
            + "s.call(el,v);el.dispatchEvent(new Event('input',{bubbles:true}));el.dispatchEvent(new Event('change',{bubbles:true}));}"
            + "var pw=document.querySelector('input[type=password]');if(!pw)return 'nofield';"
            + "var ins=[].slice.call(document.querySelectorAll('input'));var ix=ins.indexOf(pw);var us=null;"
            + "for(var i=ix-1;i>=0;i--){var t=(ins[i].type||'text').toLowerCase();"
            + "if(['text','email','tel','number'].indexOf(t)>=0&&ins[i].offsetParent!==null){us=ins[i];break;}}"
            + "if(us)set(us,u);set(pw,p);return 'ok';})("
            + org.json.JSONObject.quote(c.optString("u")) + "," + org.json.JSONObject.quote(c.optString("p")) + ");";
        web.evaluateJavascript(js, r -> {
            if (r != null && r.contains("nofield"))
                Toast.makeText(this, "No password box on this page", Toast.LENGTH_SHORT).show();
            else Toast.makeText(this, "Filled", Toast.LENGTH_SHORT).show();
        });
    }

    /** Pointer on = desktop-style pointer. Pointer off = normal touch browsing. */
    private void applyPointerMode() {
        pointer.setVisibility(pointerOn && !onHome ? View.VISIBLE : View.GONE);
        modeIcon.setImageResource(pointerOn ? R.drawable.ic_mouse : R.drawable.ic_touch);
        modeLabel.setText(pointerOn ? "Pointer" : "Touch");
        navMode.setContentDescription(pointerOn ? "Pointer on. Tap to turn off" : "Pointer off. Tap to turn on");
        setNavActive(navMode, modeIcon, modeLabel, pointerOn);
    }

    @Override
    public void onBackPressed() {
        if (settingsOpen()) {
            settingsView.evaluateJavascript("psBack()", r -> {
                if (!"true".equals(r)) hideSettings();
            });
            return;
        }
        if (web.canGoBack()) web.goBack(); else super.onBackPressed();
    }

    /** Loader: a leaf (like the leaf-in-wind emoji) swaying and tumbling, with wind lines blowing past. */
    static class LeafLoader extends View {
        private final Paint leaf = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint vein = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint wind = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint scrim = new Paint();
        private final Path leafPath = new Path();
        private final Path windPath = new Path();
        private final android.animation.ValueAnimator anim = android.animation.ValueAnimator.ofFloat(0f, 1f);
        private float t;

        LeafLoader(Context c) {
            super(c);
            leaf.setColor(Color.parseColor("#6FCF78"));
            vein.setColor(Color.parseColor("#0E3B2E"));
            vein.setStyle(Paint.Style.STROKE);
            vein.setStrokeCap(Paint.Cap.ROUND);
            wind.setColor(Color.parseColor("#6FCF78"));
            wind.setStyle(Paint.Style.STROKE);
            wind.setStrokeCap(Paint.Cap.ROUND);
            scrim.setColor(Color.parseColor("#D90B0F0E"));
            anim.setDuration(2200);
            anim.setRepeatCount(android.animation.ValueAnimator.INFINITE);
            anim.setInterpolator(new android.view.animation.LinearInterpolator());
            anim.addUpdateListener(a -> { t = (float) a.getAnimatedValue(); invalidate(); });
            // pointed leaf, unit size, centred on 0,0
            leafPath.moveTo(0f, -0.5f);
            leafPath.cubicTo(0.48f, -0.3f, 0.48f, 0.25f, 0f, 0.5f);
            leafPath.cubicTo(-0.48f, 0.25f, -0.48f, -0.3f, 0f, -0.5f);
            leafPath.close();
            // one wind swoosh, drawn from x=0 to x=1 (unit width)
            windPath.moveTo(0f, 0f);
            windPath.cubicTo(0.3f, -0.35f, 0.6f, 0.35f, 0.85f, 0f);
            windPath.cubicTo(0.95f, -0.12f, 1f, -0.02f, 0.97f, 0.06f);
        }

        void show() {
            setVisibility(View.VISIBLE);
            animate().cancel();
            animate().alpha(1f).setDuration(150).start();
            if (!anim.isRunning()) anim.start();
        }

        void hide() {
            animate().cancel();
            animate().alpha(0f).setDuration(250).withEndAction(() -> {
                setVisibility(View.GONE);
                anim.cancel();
            }).start();
        }

        @Override
        protected void onDraw(Canvas c) {
            c.drawRect(0, 0, getWidth(), getHeight(), scrim);
            float cx = getWidth() / 2f, cy = getHeight() / 2f;
            float d = getResources().getDisplayMetrics().density;
            float tau = (float) (2 * Math.PI);

            // wind lines sliding left to right, fading in and out
            wind.setStrokeWidth(3 * d);
            float[] ys = {-46f, -8f, 34f};
            float[] ph = {0f, 0.33f, 0.66f};
            float[] len = {90f, 120f, 80f};
            for (int k = 0; k < 3; k++) {
                float p = (t * 1.0f + ph[k]) % 1f;
                float x0 = cx - 120 * d + p * 150 * d;
                float a = (float) Math.sin(Math.PI * p);
                wind.setAlpha((int) (200 * a));
                Path w = new Path();
                windPath.transform(scaleMatrix(len[k] * d, 14 * d, x0, cy + ys[k] * d), w);
                wind.setStrokeWidth(3 * d);
                c.drawPath(w, wind);
            }

            // leaf: sways, bobs and tumbles
            float sway = (float) Math.sin(t * tau);
            float bob = (float) Math.sin(t * tau * 2);
            float angle = -35f + 22f * sway;
            float size = 78 * d;
            c.save();
            c.translate(cx + 20 * d * sway, cy + 7 * d * bob);
            c.rotate(angle);
            c.scale(size * 0.62f, size);
            c.drawPath(leafPath, leaf);
            c.restore();

            c.save();
            c.translate(cx + 20 * d * sway, cy + 7 * d * bob);
            c.rotate(angle);
            vein.setStrokeWidth(2.5f * d);
            c.drawLine(0, -0.44f * size, 0, 0.4f * size, vein);
            vein.setStrokeWidth(1.8f * d);
            for (float k : new float[]{-0.22f, -0.02f, 0.18f}) {
                c.drawLine(0, (k + 0.14f) * size, 0.13f * size, k * size, vein);
                c.drawLine(0, (k + 0.14f) * size, -0.13f * size, k * size, vein);
            }
            c.restore();
        }

        private static android.graphics.Matrix scaleMatrix(float sx, float sy, float tx, float ty) {
            android.graphics.Matrix m = new android.graphics.Matrix();
            m.setScale(sx, sy);
            m.postTranslate(tx, ty);
            return m;
        }
    }

    /** Transparent layer: pointer teleports to the touch, tap clicks there, two fingers scroll. */
    static class PointerLayer extends View {
        Runnable onScroll;
        private final WebView web;
        private float px = -100, py = -100;
        private float downX, downY;
        private long downTime;
        private boolean moved;
        private boolean twoFinger;
        private float lastMidY;
        private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint line = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Path arrow = new Path();

        PointerLayer(Context c, WebView w) {
            super(c);
            web = w;
            fill.setStyle(Paint.Style.FILL);
            line.setStyle(Paint.Style.STROKE);
            line.setStrokeWidth(3f);
            line.setStrokeJoin(Paint.Join.ROUND);
            setDark(false);
            setSizeScale(1f);
        }

        void setSizeScale(float f) {
            float d = getResources().getDisplayMetrics().density * f;
            arrow.reset();
            arrow.moveTo(0, 0);
            arrow.lineTo(0, 22 * d);
            arrow.lineTo(6 * d, 17 * d);
            arrow.lineTo(11 * d, 28 * d);
            arrow.lineTo(15 * d, 26 * d);
            arrow.lineTo(10 * d, 16 * d);
            arrow.lineTo(17 * d, 16 * d);
            arrow.close();
            invalidate();
        }

        void setDark(boolean dark) {
            fill.setColor(dark ? Color.WHITE : Color.BLACK);
            line.setColor(dark ? Color.BLACK : Color.WHITE);
            invalidate();
        }

        @Override
        protected void onDraw(Canvas c) {
            c.save();
            c.translate(px, py);
            c.drawPath(arrow, fill);
            c.drawPath(arrow, line);
            c.restore();
        }

        private void sendClick(float x, float y) {
            long t = SystemClock.uptimeMillis();
            MotionEvent down = MotionEvent.obtain(t, t, MotionEvent.ACTION_DOWN, x, y, 0);
            MotionEvent up = MotionEvent.obtain(t, t + 40, MotionEvent.ACTION_UP, x, y, 0);
            web.dispatchTouchEvent(down);
            web.dispatchTouchEvent(up);
            down.recycle();
            up.recycle();
        }

        @Override
        public boolean onTouchEvent(MotionEvent e) {
            switch (e.getActionMasked()) {
                case MotionEvent.ACTION_DOWN:
                    px = downX = e.getX();
                    py = downY = e.getY();
                    downTime = e.getEventTime();
                    moved = false;
                    twoFinger = false;
                    invalidate();
                    return true;

                case MotionEvent.ACTION_POINTER_DOWN:
                    twoFinger = true;
                    lastMidY = (e.getY(0) + e.getY(1)) / 2f;
                    return true;

                case MotionEvent.ACTION_MOVE:
                    if (twoFinger && e.getPointerCount() >= 2) {
                        float midY = (e.getY(0) + e.getY(1)) / 2f;
                        web.scrollBy(0, (int) (lastMidY - midY));
                        if (onScroll != null) onScroll.run();
                        lastMidY = midY;
                    } else if (!twoFinger) {
                        if (Math.abs(e.getX() - downX) > 12 || Math.abs(e.getY() - downY) > 12) moved = true;
                        px = e.getX();
                        py = e.getY();
                        invalidate();
                    }
                    return true;

                case MotionEvent.ACTION_POINTER_UP:
                    return true;

                case MotionEvent.ACTION_UP:
                    if (!twoFinger && !moved && (e.getEventTime() - downTime) < 400) {
                        sendClick(px, py);
                    }
                    twoFinger = false;
                    return true;
            }
            return true;
        }
    }
}
