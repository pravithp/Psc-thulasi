package com.example.pscbrowser;

import android.annotation.SuppressLint;
import android.app.Activity;
import android.content.Context;
import android.content.SharedPreferences;
import android.content.res.ColorStateList;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PorterDuff;
import android.graphics.drawable.GradientDrawable;
import android.os.Build;
import android.os.Bundle;
import android.os.SystemClock;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputMethodManager;
import android.webkit.WebChromeClient;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ImageButton;
import android.widget.ImageView;
import android.widget.TextView;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.Toast;

public class MainActivity extends Activity {

    private static final String START_URL = "https://thulasi.psc.kerala.gov.in/thulasi/";
    private static final String DESKTOP_UA =
        "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/120.0.0.0 Safari/537.36";

    private WebView web;
    private EditText urlBox;
    private ProgressBar progress;
    private PointerLayer pointer;
    private LinearLayout column, bar;
    private LinearLayout navBack, navReload, navHome, navMode;
    private ImageView modeIcon;
    private TextView modeLabel;
    private boolean pointerOn = true;
    private SharedPreferences prefs;

    private int dp(int v) {
        return (int) (v * getResources().getDisplayMetrics().density);
    }

    private ImageButton iconButton(int res) {
        ImageButton b = new ImageButton(this);
        b.setImageResource(res);
        TypedValue tv = new TypedValue();
        getTheme().resolveAttribute(android.R.attr.selectableItemBackgroundBorderless, tv, true);
        b.setBackgroundResource(tv.resourceId);
        b.setScaleType(ImageButton.ScaleType.CENTER);
        b.setLayoutParams(new LinearLayout.LayoutParams(dp(42), dp(42)));
        return b;
    }

    private static final int NAV_IDLE = Color.parseColor("#B4C0BB");
    private static final int NAV_ACTIVE = Color.parseColor("#6FCF78");

    /** Bottom-bar item: icon above a small label. */
    private LinearLayout navItem(int icon, String label, ImageView[] iconOut, TextView[] labelOut) {
        LinearLayout item = new LinearLayout(this);
        item.setOrientation(LinearLayout.VERTICAL);
        item.setGravity(Gravity.CENTER);
        ImageView iv = new ImageView(this);
        iv.setImageResource(icon);
        iv.setColorFilter(NAV_IDLE, PorterDuff.Mode.SRC_IN);
        item.addView(iv, new LinearLayout.LayoutParams(dp(24), dp(24)));
        TextView tv = new TextView(this);
        tv.setText(label);
        tv.setTextSize(11);
        tv.setTextColor(NAV_IDLE);
        tv.setGravity(Gravity.CENTER);
        tv.setPadding(0, dp(2), 0, 0);
        item.addView(tv, new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        TypedValue tvv = new TypedValue();
        getTheme().resolveAttribute(android.R.attr.selectableItemBackgroundBorderless, tvv, true);
        item.setForeground(getDrawable(tvv.resourceId));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f);
        lp.setMargins(dp(3), dp(5), dp(3), dp(5));
        item.setLayoutParams(lp);
        if (iconOut != null) iconOut[0] = iv;
        if (labelOut != null) labelOut[0] = tv;
        return item;
    }

    private void setNavActive(LinearLayout item, ImageView iv, TextView tv, boolean on) {
        GradientDrawable g = new GradientDrawable();
        g.setCornerRadius(dp(26));
        g.setColor(on ? Color.parseColor("#2A5A30") : Color.TRANSPARENT);
        if (on) g.setStroke(dp(1), Color.parseColor("#3F7F47"));
        item.setBackground(g);
        iv.setColorFilter(on ? NAV_ACTIVE : NAV_IDLE, PorterDuff.Mode.SRC_IN);
        tv.setTextColor(on ? NAV_ACTIVE : NAV_IDLE);
    }

    private void go(String text) {
        String u = text.trim();
        if (u.isEmpty()) return;
        if (!u.contains("://")) u = "https://" + u;
        web.loadUrl(u);
        web.requestFocus();
        InputMethodManager imm = (InputMethodManager) getSystemService(Context.INPUT_METHOD_SERVICE);
        imm.hideSoftInputFromWindow(urlBox.getWindowToken(), 0);
    }

    @SuppressWarnings("deprecation")
    private void applyTheme() {
        final boolean dark = true;
        int bg = dark ? Color.parseColor("#0B0F0E") : Color.parseColor("#F4F7F6");
        int barBg = dark ? Color.parseColor("#141B19") : Color.WHITE;
        int pill = dark ? Color.parseColor("#222E2A") : Color.parseColor("#E8EFEC");
        int text = dark ? Color.parseColor("#E6EDEA") : Color.parseColor("#14201B");
        int hint = dark ? Color.parseColor("#8FA39B") : Color.parseColor("#5C6E67");
        int accent = dark ? Color.parseColor("#6FCF78") : Color.parseColor("#0E3B2E");

        column.setBackgroundColor(bg);
        bar.setBackgroundColor(barBg);
        GradientDrawable g = new GradientDrawable();
        g.setColor(pill);
        g.setCornerRadius(dp(20));
        urlBox.setBackground(g);
        urlBox.setTextColor(text);
        urlBox.setHintTextColor(hint);
        progress.setProgressTintList(ColorStateList.valueOf(accent));
        pointer.setDark(dark);

        getWindow().setStatusBarColor(barBg);
        getWindow().setNavigationBarColor(bg);
        int flags = 0;
        if (!dark) {
            flags |= View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR;
            if (Build.VERSION.SDK_INT >= 26) flags |= View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR;
        }
        getWindow().getDecorView().setSystemUiVisibility(flags);

        // Dark rendering for the website itself
        WebSettings s = web.getSettings();
        if (Build.VERSION.SDK_INT >= 33) {
            s.setAlgorithmicDarkeningAllowed(dark);
        } else if (Build.VERSION.SDK_INT >= 29) {
            s.setForceDark(dark ? WebSettings.FORCE_DARK_ON : WebSettings.FORCE_DARK_OFF);
        }
        web.setBackgroundColor(bg);
    }

    @SuppressLint("SetJavaScriptEnabled")
    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        prefs = getSharedPreferences("psc", MODE_PRIVATE);
        pointerOn = prefs.getBoolean("pointer", true);

        column = new LinearLayout(this);
        column.setOrientation(LinearLayout.VERTICAL);

        // Top bar
        bar = new LinearLayout(this);
        bar.setOrientation(LinearLayout.HORIZONTAL);
        bar.setGravity(Gravity.CENTER_VERTICAL);
        bar.setPadding(dp(6), dp(6), dp(6), dp(6));
        bar.setElevation(dp(4));

        urlBox = new EditText(this);
        urlBox.setSingleLine(true);
        urlBox.setTextSize(14);
        urlBox.setPadding(dp(14), 0, dp(14), 0);
        urlBox.setImeOptions(EditorInfo.IME_ACTION_GO);
        urlBox.setSelectAllOnFocus(true);
        urlBox.setHint("Search or type address");
        LinearLayout.LayoutParams ulp = new LinearLayout.LayoutParams(0, dp(40), 1f);
        ulp.setMargins(dp(4), 0, dp(4), 0);

        bar.addView(urlBox, ulp);
        column.addView(bar, new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, dp(54)));

        progress = new ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal);
        progress.setMax(100);
        progress.setVisibility(View.INVISIBLE);
        column.addView(progress, new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, dp(3)));

        FrameLayout area = new FrameLayout(this);
        column.addView(area, new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

        // Floating pill navigation at the bottom
        LinearLayout pill = new LinearLayout(this);
        pill.setOrientation(LinearLayout.HORIZONTAL);
        GradientDrawable pg = new GradientDrawable();
        pg.setColor(Color.parseColor("#1A2220"));
        pg.setCornerRadius(dp(34));
        pg.setStroke(dp(1), Color.parseColor("#3A4541"));
        pill.setBackground(pg);
        pill.setElevation(dp(8));
        pill.setPadding(dp(4), 0, dp(4), 0);
        ImageView[] io = new ImageView[1];
        TextView[] lo = new TextView[1];
        navBack = navItem(R.drawable.ic_back, "Back", null, null);
        navReload = navItem(R.drawable.ic_refresh, "Refresh", null, null);
        navHome = navItem(R.drawable.ic_home, "Home", null, null);
        navMode = navItem(R.drawable.ic_mouse, "Pointer", io, lo);
        modeIcon = io[0];
        modeLabel = lo[0];
        pill.addView(navBack);
        pill.addView(navReload);
        pill.addView(navHome);
        pill.addView(navMode);
        LinearLayout.LayoutParams plp = new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, dp(66));
        plp.setMargins(dp(16), dp(8), dp(16), dp(14));
        column.addView(pill, plp);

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
        web.setWebViewClient(new WebViewClient() {
            @Override
            public void onPageStarted(WebView v, String url, Bitmap icon) {
                progress.setVisibility(View.VISIBLE);
            }

            @Override
            public void onPageFinished(WebView v, String url) {
                progress.setVisibility(View.INVISIBLE);
                if (!urlBox.hasFocus()) urlBox.setText(url);
            }
        });
        web.setWebChromeClient(new WebChromeClient() {
            @Override
            public void onProgressChanged(WebView v, int p) {
                progress.setProgress(p);
            }
        });
        area.addView(web, new FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        pointer = new PointerLayer(this, web);
        area.addView(pointer, new FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        navBack.setOnClickListener(v -> { if (web.canGoBack()) web.goBack(); });
        navReload.setOnClickListener(v -> web.reload());
        navHome.setOnClickListener(v -> web.loadUrl(START_URL));
        navMode.setOnClickListener(v -> {
            pointerOn = !pointerOn;
            prefs.edit().putBoolean("pointer", pointerOn).apply();
            applyPointerMode();
        });
        urlBox.setOnEditorActionListener((v, id, ev) -> {
            go(urlBox.getText().toString());
            return true;
        });

        setContentView(column);
        applyTheme();
        applyPointerMode();
        web.loadUrl(START_URL);
    }

    /** Pointer on = touchpad-style desktop control. Pointer off = normal touch browsing. */
    private void applyPointerMode() {
        pointer.setVisibility(pointerOn ? View.VISIBLE : View.GONE);
        modeIcon.setImageResource(pointerOn ? R.drawable.ic_mouse : R.drawable.ic_touch);
        modeLabel.setText(pointerOn ? "Pointer" : "Touch");
        setNavActive(navMode, modeIcon, modeLabel, pointerOn);
        Toast.makeText(this, pointerOn ? "Pointer on" : "Pointer off: normal touch", Toast.LENGTH_SHORT).show();
    }

    @Override
    public void onBackPressed() {
        if (web.canGoBack()) web.goBack(); else super.onBackPressed();
    }

    /** Transparent layer: pointer teleports to the touch, tap clicks there, two fingers scroll. */
    static class PointerLayer extends View {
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
            float d = getResources().getDisplayMetrics().density;
            arrow.moveTo(0, 0);
            arrow.lineTo(0, 22 * d);
            arrow.lineTo(6 * d, 17 * d);
            arrow.lineTo(11 * d, 28 * d);
            arrow.lineTo(15 * d, 26 * d);
            arrow.lineTo(10 * d, 16 * d);
            arrow.lineTo(17 * d, 16 * d);
            arrow.close();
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
