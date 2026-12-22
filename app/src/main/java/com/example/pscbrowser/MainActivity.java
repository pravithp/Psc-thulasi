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

public class MainActivity extends Activity {

    private static final String START_URL = "file:///android_asset/home.html";
    private static final String DESKTOP_UA =
        "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/120.0.0.0 Safari/537.36";
    private static final int BG = Color.parseColor("#0B0F0E");
    private static final int NAV_IDLE = Color.parseColor("#B4C0BB");
    private static final int NAV_ACTIVE = Color.parseColor("#6FCF78");

    private WebView web;
    private ProgressBar progress;
    private PointerLayer pointer;
    private LinearLayout pill, navBack, navReload, navHome, navMode;
    private FrameLayout bubble;
    private LeafLoader loader;
    private ImageView modeIcon;
    private TextView modeLabel;
    private boolean pointerOn;
    private boolean collapsed;
    private SharedPreferences prefs;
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
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(dp(68), ViewGroup.LayoutParams.MATCH_PARENT);
        lp.setMargins(dp(2), dp(5), dp(2), dp(5));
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

    private GradientDrawable glass(int radiusDp) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(Color.parseColor("#EE1A2220"));
        g.setCornerRadius(dp(radiusDp));
        g.setStroke(dp(1), Color.parseColor("#3A4541"));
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
        web.setBackgroundColor(BG);
        pointer.setDark(true);
    }

    private void onUserScroll() {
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

    @SuppressLint("SetJavaScriptEnabled")
    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        prefs = getSharedPreferences("psc", MODE_PRIVATE);
        pointerOn = prefs.getBoolean("pointer_v2", false); // pointer is OFF by default

        FrameLayout root = new FrameLayout(this);
        root.setBackgroundColor(BG);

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
        root.addView(web, new FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        pointer = new PointerLayer(this, web);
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
        navReload = navItem(R.drawable.ic_refresh, "Refresh", null, null);
        navHome = navItem(R.drawable.ic_home, "Home", null, null);
        navMode = navItem(R.drawable.ic_mouse, "Pointer", io, lo);
        modeIcon = io[0];
        modeLabel = lo[0];
        pill.addView(navBack);
        pill.addView(navReload);
        pill.addView(navHome);
        pill.addView(navMode);
        FrameLayout.LayoutParams plp = new FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.WRAP_CONTENT, dp(66), Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL);
        plp.bottomMargin = dp(24);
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
        FrameLayout.LayoutParams blp = new FrameLayout.LayoutParams(dp(56), dp(56), Gravity.BOTTOM | Gravity.START);
        blp.leftMargin = dp(16);
        blp.bottomMargin = dp(29);
        root.addView(bubble, blp);

        web.setWebViewClient(new WebViewClient() {
            @Override
            public void onPageStarted(WebView v, String url, Bitmap icon) {
                progress.setVisibility(View.VISIBLE);
                if (!url.startsWith("file:")) loader.show();
            }

            @Override
            public void onPageFinished(WebView v, String url) {
                progress.setVisibility(View.INVISIBLE);
                loader.hide();
            }
        });
        web.setWebChromeClient(new WebChromeClient() {
            @Override
            public void onProgressChanged(WebView v, int p) {
                progress.setProgress(p);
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
        navReload.setOnClickListener(v -> web.reload());
        navHome.setOnClickListener(v -> web.loadUrl(START_URL));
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
        applyPointerMode();
        web.loadUrl(START_URL);
    }

    /** Pointer on = desktop-style pointer. Pointer off = normal touch browsing. */
    private void applyPointerMode() {
        pointer.setVisibility(pointerOn ? View.VISIBLE : View.GONE);
        modeIcon.setImageResource(pointerOn ? R.drawable.ic_mouse : R.drawable.ic_touch);
        modeLabel.setText(pointerOn ? "Pointer" : "Touch");
        setNavActive(navMode, modeIcon, modeLabel, pointerOn);
    }

    @Override
    public void onBackPressed() {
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
