package com.example.pscbrowser;

import android.annotation.SuppressLint;
import android.app.Activity;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Path;
import android.os.Bundle;
import android.os.SystemClock;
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
import android.widget.Button;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.LinearLayout;

public class MainActivity extends Activity {

    private static final String START_URL = "https://thulasi.psc.kerala.gov.in/thulasi/";
    private static final String DESKTOP_UA =
        "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/120.0.0.0 Safari/537.36";

    private WebView web;
    private EditText urlBox;

    private int dp(int v) {
        return (int) (v * getResources().getDisplayMetrics().density);
    }

    private Button barButton(String text) {
        Button b = new Button(this);
        b.setText(text);
        b.setAllCaps(false);
        b.setMinWidth(0);
        b.setMinimumWidth(0);
        b.setPadding(dp(10), 0, dp(10), 0);
        b.setLayoutParams(new LinearLayout.LayoutParams(dp(46), ViewGroup.LayoutParams.MATCH_PARENT));
        return b;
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

    @SuppressLint("SetJavaScriptEnabled")
    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);

        LinearLayout column = new LinearLayout(this);
        column.setOrientation(LinearLayout.VERTICAL);

        // Slim toolbar: back, reload, home, address box
        LinearLayout bar = new LinearLayout(this);
        bar.setOrientation(LinearLayout.HORIZONTAL);
        bar.setGravity(Gravity.CENTER_VERTICAL);
        bar.setBackgroundColor(Color.rgb(14, 59, 46));
        Button back = barButton("<");
        Button reload = barButton("R");
        Button home = barButton("H");
        urlBox = new EditText(this);
        urlBox.setSingleLine(true);
        urlBox.setTextSize(13);
        urlBox.setTextColor(Color.BLACK);
        urlBox.setBackgroundColor(Color.WHITE);
        urlBox.setPadding(dp(8), 0, dp(8), 0);
        urlBox.setImeOptions(EditorInfo.IME_ACTION_GO);
        urlBox.setSelectAllOnFocus(true);
        LinearLayout.LayoutParams ulp = new LinearLayout.LayoutParams(0, dp(38), 1f);
        ulp.setMargins(dp(4), 0, dp(4), 0);
        bar.addView(back);
        bar.addView(reload);
        bar.addView(home);
        bar.addView(urlBox, ulp);
        column.addView(bar, new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, dp(46)));

        FrameLayout area = new FrameLayout(this);
        column.addView(area, new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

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
            public void onPageFinished(WebView v, String url) {
                if (!urlBox.hasFocus()) urlBox.setText(url);
            }
        });
        web.setWebChromeClient(new WebChromeClient());
        area.addView(web, new FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        PointerLayer pointer = new PointerLayer(this, web);
        area.addView(pointer, new FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        back.setOnClickListener(v -> { if (web.canGoBack()) web.goBack(); });
        reload.setOnClickListener(v -> web.reload());
        home.setOnClickListener(v -> web.loadUrl(START_URL));
        urlBox.setOnEditorActionListener((v, id, ev) -> {
            go(urlBox.getText().toString());
            return true;
        });

        setContentView(column);
        web.loadUrl(START_URL);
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
            fill.setColor(Color.BLACK);
            fill.setStyle(Paint.Style.FILL);
            line.setColor(Color.WHITE);
            line.setStyle(Paint.Style.STROKE);
            line.setStrokeWidth(3f);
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
                    // teleport pointer to the touch point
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
                        // pointer follows the finger
                        if (Math.abs(e.getX() - downX) > 12 || Math.abs(e.getY() - downY) > 12) moved = true;
                        px = e.getX();
                        py = e.getY();
                        invalidate();
                    }
                    return true;

                case MotionEvent.ACTION_POINTER_UP:
                    return true;

                case MotionEvent.ACTION_UP:
                    // quick touch without dragging = click where the pointer landed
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
