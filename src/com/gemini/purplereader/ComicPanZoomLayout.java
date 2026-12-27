package com.gemini.purplereader;

import android.content.Context;
import android.view.GestureDetector;
import android.view.MotionEvent;
import android.view.ScaleGestureDetector;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.ScrollView;

/**
 * Gallery-style 2D pan & zoom container for comic reading.
 * - At 1.0x: passes single-finger vertical scroll normally to the inner ScrollView.
 * - Pinch (2 fingers) or double-tap: zooms smoothly (1.0x .. 4.0x) around the focal point.
 * - When zoomed > 1.0x: single finger pans freely left/right/up/down, clamped to bounds.
 */
final class ComicPanZoomLayout extends FrameLayout {
    private static final float MIN_SCALE = 1.0f;
    private static final float MAX_SCALE = 4.0f;

    private final ScrollView scrollView;
    private final ScaleGestureDetector scaleDetector;
    private final GestureDetector gestureDetector;

    private boolean zoomEnabled = false;
    private float scale = 1.0f;
    private float panX = 0f;
    private float panY = 0f;
    private float lastX = 0f;
    private float lastY = 0f;
    private boolean dragging = false;
    private boolean scaling = false;

    void setZoomEnabled(boolean enabled) {
        this.zoomEnabled = enabled;
        if (!enabled) resetZoom();
    }

    ComicPanZoomLayout(Context context, ScrollView scrollView) {
        super(context);
        this.scrollView = scrollView;
        setClipChildren(true);
        setClipToPadding(true);

        scaleDetector = new ScaleGestureDetector(context, new ScaleListener());
        gestureDetector = new GestureDetector(context, new DoubleTapListener());
    }

    void resetZoom() {
        scale = 1.0f;
        panX = 0f;
        panY = 0f;
        applyTransform();
    }

    private void applyTransform() {
        clampPan();
        scrollView.setPivotX(0f);
        scrollView.setPivotY(0f);
        scrollView.setScaleX(scale);
        scrollView.setScaleY(scale);
        scrollView.setTranslationX(panX);
        scrollView.setTranslationY(panY);
    }

    private void clampPan() {
        float vw = getWidth();
        float vh = getHeight();
        if (vw <= 0 || vh <= 0) return;

        float minX = Math.min(0f, vw - vw * scale);
        float maxX = 0f;
        if (panX < minX) panX = minX;
        if (panX > maxX) panX = maxX;

        // Allow vertical pan within the scaled viewport height
        float minY = Math.min(0f, vh - vh * scale);
        float maxY = 0f;
        if (panY < minY) panY = minY;
        if (panY > maxY) panY = maxY;
    }

    @Override
    public boolean onInterceptTouchEvent(MotionEvent ev) {
        if (!zoomEnabled) return false;
        if (ev.getPointerCount() >= 2) return true;
        if (scale > 1.02f) return true;
        gestureDetector.onTouchEvent(ev);
        return false;
    }

    @Override
    public boolean onTouchEvent(MotionEvent ev) {
        if (!zoomEnabled) return super.onTouchEvent(ev);
        scaleDetector.onTouchEvent(ev);
        gestureDetector.onTouchEvent(ev);

        int action = ev.getActionMasked();
        switch (action) {
            case MotionEvent.ACTION_DOWN:
                lastX = ev.getX();
                lastY = ev.getY();
                dragging = (scale > 1.02f);
                return true;

            case MotionEvent.ACTION_POINTER_DOWN:
                scaling = true;
                dragging = false;
                return true;

            case MotionEvent.ACTION_MOVE:
                if (!scaling && ev.getPointerCount() == 1 && scale > 1.02f) {
                    float dx = ev.getX() - lastX;
                    float dy = ev.getY() - lastY;
                    panX += dx;
                    // When hitting top/bottom pan edges, forward vertical delta into inner ScrollView
                    float vh = getHeight();
                    float minY = Math.min(0f, vh - vh * scale);
                    float targetY = panY + dy;
                    if (targetY > 0f) {
                        scrollView.scrollBy(0, (int) (-targetY / scale));
                        panY = 0f;
                    } else if (targetY < minY) {
                        scrollView.scrollBy(0, (int) ((minY - targetY) / scale));
                        panY = minY;
                    } else {
                        panY = targetY;
                    }
                    lastX = ev.getX();
                    lastY = ev.getY();
                    applyTransform();
                } else {
                    lastX = ev.getX();
                    lastY = ev.getY();
                }
                return true;

            case MotionEvent.ACTION_POINTER_UP:
                if (ev.getPointerCount() <= 2) {
                    scaling = false;
                    int remain = ev.getActionIndex() == 0 ? 1 : 0;
                    if (remain < ev.getPointerCount()) {
                        lastX = ev.getX(remain);
                        lastY = ev.getY(remain);
                    }
                }
                return true;

            case MotionEvent.ACTION_UP:
            case MotionEvent.ACTION_CANCEL:
                dragging = false;
                scaling = false;
                if (scale < 1.03f) resetZoom();
                return true;
        }
        return super.onTouchEvent(ev);
    }

    private final class ScaleListener extends ScaleGestureDetector.SimpleOnScaleGestureListener {
        @Override
        public boolean onScale(ScaleGestureDetector detector) {
            float prev = scale;
            scale = Math.max(MIN_SCALE, Math.min(MAX_SCALE, scale * detector.getScaleFactor()));
            float factor = scale / prev;
            float fx = detector.getFocusX();
            float fy = detector.getFocusY();
            panX = fx - (fx - panX) * factor;
            panY = fy - (fy - panY) * factor;
            applyTransform();
            return true;
        }
    }

    private final class DoubleTapListener extends GestureDetector.SimpleOnGestureListener {
        @Override
        public boolean onDoubleTap(MotionEvent e) {
            if (scale > 1.2f) {
                resetZoom();
            } else {
                float target = 2.2f;
                float fx = e.getX();
                float fy = e.getY();
                panX = fx - (fx - panX) * (target / scale);
                panY = fy - (fy - panY) * (target / scale);
                scale = target;
                applyTransform();
            }
            return true;
        }
    }
}
