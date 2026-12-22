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
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.webkit.WebChromeClient;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.FrameLayout;

public class MainActivity extends Activity {

    private static final String START_URL = "https://thulasi.psc.kerala.gov.in/thulasi/";
    private static final String DESKTOP_UA =
        "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/120.0.0.0 Safari/537.36";

    private WebView web;
    private PointerLayer pointer;

    @SuppressLint("SetJavaScriptEnabled")
    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        FrameLayout root = new FrameLayout(this);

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
        web.setWebViewClient(new WebViewClient());
        web.setWebChromeClient(new WebChromeClient());
        root.addView(web, new FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        pointer = new PointerLayer(this, web);
        root.addView(pointer, new FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        setContentView(root);
        web.loadUrl(START_URL);
    }

    @Override
    public void onBackPressed() {
        if (web.canGoBack()) web.goBack(); else super.onBackPressed();
    }

    static class PointerLayer extends View {
        private final WebView web;
        private float px = 200, py = 300;
        private float lastX, lastY;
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
                    lastX = downX = e.getX();
                    lastY = downY = e.getY();
                    downTime = e.getEventTime();
                    moved = false;
                    twoFinger = false;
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
                        float dx = e.getX() - lastX;
                        float dy = e.getY() - lastY;
                        if (Math.abs(e.getX() - downX) > 12 || Math.abs(e.getY() - downY) > 12) moved = true;
                        px = Math.max(0, Math.min(getWidth(), px + dx));
                        py = Math.max(0, Math.min(getHeight(), py + dy));
                        lastX = e.getX();
                        lastY = e.getY();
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
