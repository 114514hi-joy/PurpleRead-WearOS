package com.gemini.purplereader;

import android.content.res.ColorStateList;
import android.graphics.*;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.RippleDrawable;
import android.view.*;
import android.view.animation.DecelerateInterpolator;
import android.view.animation.OvershootInterpolator;
import android.widget.LinearLayout;
import android.widget.ScrollView;

/**
 * Lightweight native-View adaptation inspired by Mochi Compose & Material 3 Expressive:
 * - G2-like continuous squircle corners with subtle liquid-glass specular rim
 * - Tonal surface gradients tuned for pure #000000 AMOLED Wear OS screens
 * - iOS/Mochi spring press feedback with gentle haptic tick
 * - Fast entrance stagger & Wear OS rotary crown scrolling
 * Zero extra dependencies, zero Kotlin/Compose runtime memory overhead.
 */
final class MochiUi {

    static final int GLASS_CARD_TOP = 0xFF2B2533;
    static final int GLASS_CARD_BOT = 0xFF1E1A24;
    static final int GLASS_ACTIVE_TOP = 0xFF473566;
    static final int GLASS_ACTIVE_BOT = 0xFF2F2344;
    static final int GLASS_PRIMARY_TOP = 0xFFEDE1FF;
    static final int GLASS_PRIMARY_BOT = 0xFFCDB4F7;

    static final int RIM_DARK_TOP = 0x38FFFFFF;
    static final int RIM_DARK_BOT = 0x08FFFFFF;
    static final int RIM_ACTIVE_TOP = 0x80E4D4FF;
    static final int RIM_ACTIVE_BOT = 0x24BFA3EE;
    static final int RIM_PRIMARY_TOP = 0xAAFFFFFF;
    static final int RIM_PRIMARY_BOT = 0x44A882E6;

    private static final DecelerateInterpolator DECEL = new DecelerateInterpolator(2.0f);
    private static final OvershootInterpolator SPRING = new OvershootInterpolator(2.1f);

    static Drawable glassSurface(int topColor, int botColor, int rimTop, int rimBot, float radiusPx, float strokePx) {
        return new SquircleDrawable(topColor, botColor, rimTop, rimBot, radiusPx, strokePx);
    }

    static RippleDrawable glassRipple(int baseColor, int rippleColor, float radiusPx, float density, boolean isPrimary, boolean isActive) {
        int top, bot, rTop, rBot;
        if (isPrimary) {
            top = GLASS_PRIMARY_TOP;
            bot = GLASS_PRIMARY_BOT;
            rTop = RIM_PRIMARY_TOP;
            rBot = RIM_PRIMARY_BOT;
        } else if (isActive) {
            top = GLASS_ACTIVE_TOP;
            bot = GLASS_ACTIVE_BOT;
            rTop = RIM_ACTIVE_TOP;
            rBot = RIM_ACTIVE_BOT;
        } else if (baseColor == 0xFF2B2731 || baseColor == GLASS_CARD_TOP) {
            top = GLASS_CARD_TOP;
            bot = GLASS_CARD_BOT;
            rTop = RIM_DARK_TOP;
            rBot = RIM_DARK_BOT;
        } else {
            top = adjustBrightness(baseColor, 1.12f);
            bot = adjustBrightness(baseColor, 0.90f);
            rTop = RIM_DARK_TOP;
            rBot = RIM_DARK_BOT;
        }
        Drawable content = new SquircleDrawable(top, bot, rTop, rBot, radiusPx, Math.max(1f, density * 0.9f));
        Drawable mask = new SquircleDrawable(0xFFFFFFFF, 0xFFFFFFFF, 0, 0, radiusPx, 0f);
        return new RippleDrawable(ColorStateList.valueOf(rippleColor), content, mask);
    }

    static void attachSpringPress(View v) {
        if (v == null) return;
        v.setOnTouchListener((view, ev) -> {
            int action = ev.getActionMasked();
            if (action == MotionEvent.ACTION_DOWN) {
                view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK,
                    HapticFeedbackConstants.FLAG_IGNORE_GLOBAL_SETTING);
                view.animate().cancel();
                view.animate()
                    .scaleX(0.945f)
                    .scaleY(0.945f)
                    .alpha(0.90f)
                    .setDuration(85)
                    .setInterpolator(DECEL)
                    .start();
            } else if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) {
                view.animate().cancel();
                view.animate()
                    .scaleX(1.0f)
                    .scaleY(1.0f)
                    .alpha(1.0f)
                    .setDuration(260)
                    .setInterpolator(SPRING)
                    .start();
            }
            return false; // never block click / long-click / scroll
        });
    }

    static void playEntrance(LinearLayout body, float density) {
        if (body == null) return;
        int n = Math.min(6, body.getChildCount());
        float shift = 11f * density;
        for (int i = 0; i < n; i++) {
            View child = body.getChildAt(i);
            child.animate().cancel();
            child.setAlpha(0.32f);
            child.setTranslationY(shift);
            child.animate()
                .alpha(1f)
                .translationY(0f)
                .setStartDelay(i * 22L)
                .setDuration(220)
                .setInterpolator(DECEL)
                .start();
        }
    }

    static void enableRotaryScroll(ScrollView scroll, float density) {
        if (scroll == null) return;
        scroll.setFocusable(true);
        scroll.setFocusableInTouchMode(true);
        scroll.requestFocus();
        scroll.setOnGenericMotionListener((v, ev) -> {
            if (ev.getAction() == MotionEvent.ACTION_SCROLL
                && ev.isFromSource(InputDevice.SOURCE_ROTARY_ENCODER)) {
                float delta = -ev.getAxisValue(MotionEvent.AXIS_SCROLL) * 64f * density;
                scroll.smoothScrollBy(0, Math.round(delta));
                return true;
            }
            return false;
        });
    }

    private static int adjustBrightness(int color, float factor) {
        int a = Color.alpha(color);
        int r = Math.min(255, Math.max(0, Math.round(Color.red(color) * factor)));
        int g = Math.min(255, Math.max(0, Math.round(Color.green(color) * factor)));
        int b = Math.min(255, Math.max(0, Math.round(Color.blue(color) * factor)));
        return Color.argb(a, r, g, b);
    }

    /**
     * Smooth G2-inspired continuous rounded rectangle with vertical tonal fill
     * and subtle top-lit liquid-glass rim stroke.
     */
    static final class SquircleDrawable extends Drawable {
        private final int topColor, botColor, rimTop, rimBot;
        private final float radius, stroke;
        private final Paint fillPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint rimPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Path path = new Path();
        private final RectF rect = new RectF();
        private int lastW = -1, lastH = -1;

        SquircleDrawable(int topColor, int botColor, int rimTop, int rimBot, float radius, float stroke) {
            this.topColor = topColor;
            this.botColor = botColor;
            this.rimTop = rimTop;
            this.rimBot = rimBot;
            this.radius = radius;
            this.stroke = stroke;
            rimPaint.setStyle(Paint.Style.STROKE);
            rimPaint.setStrokeWidth(stroke);
        }

        private void rebuild(Rect bounds) {
            int w = bounds.width();
            int h = bounds.height();
            if (w <= 0 || h <= 0) return;
            float inset = stroke * 0.5f;
            rect.set(bounds.left + inset, bounds.top + inset, bounds.right - inset, bounds.bottom - inset);
            float maxR = Math.min(rect.width(), rect.height()) * 0.5f;
            float r = Math.min(radius, maxR);
            buildSmoothRect(path, rect, r);
            fillPaint.setShader(new LinearGradient(
                0, rect.top, 0, rect.bottom, topColor, botColor, Shader.TileMode.CLAMP));
            if (stroke > 0f && (rimTop != 0 || rimBot != 0)) {
                rimPaint.setShader(new LinearGradient(
                    0, rect.top, 0, rect.bottom, rimTop, rimBot, Shader.TileMode.CLAMP));
            }
            lastW = w;
            lastH = h;
        }

        /**
         * Cubic-Bezier G2 continuous corner approximation (smoother tangent transition
         * than circular arc corners — inspired by Apple/Mochi continuous rounded shapes).
         */
        private static void buildSmoothRect(Path p, RectF b, float r) {
            p.reset();
            if (r <= 0.5f) {
                p.addRect(b, Path.Direction.CW);
                return;
            }
            // Control handle factor for G2-like curvature continuity
            float c = r * 0.58f;
            float l = b.left, t = b.top, ri = b.right, bo = b.bottom;
            float ext = Math.min(r * 1.18f, Math.min(b.width(), b.height()) * 0.5f);

            p.moveTo(l + ext, t);
            p.lineTo(ri - ext, t);
            p.cubicTo(ri - ext + c, t, ri, t + ext - c, ri, t + ext);
            p.lineTo(ri, bo - ext);
            p.cubicTo(ri, bo - ext + c, ri - ext + c, bo, ri - ext, bo);
            p.lineTo(l + ext, bo);
            p.cubicTo(l + ext - c, bo, l, bo - ext + c, l, bo - ext);
            p.lineTo(l, t + ext);
            p.cubicTo(l, t + ext - c, l + ext - c, t, l + ext, t);
            p.close();
        }

        @Override
        public void draw(Canvas canvas) {
            Rect bounds = getBounds();
            if (bounds.width() != lastW || bounds.height() != lastH) rebuild(bounds);
            if (path.isEmpty()) return;
            canvas.drawPath(path, fillPaint);
            if (stroke > 0f && (rimTop != 0 || rimBot != 0)) {
                canvas.drawPath(path, rimPaint);
            }
        }

        @Override
        public void getOutline(Outline outline) {
            Rect b = getBounds();
            if (b.isEmpty()) return;
            float maxR = Math.min(b.width(), b.height()) * 0.5f;
            outline.setRoundRect(b, Math.min(radius, maxR));
        }

        @Override
        public void setAlpha(int alpha) {
            fillPaint.setAlpha(alpha);
            rimPaint.setAlpha(alpha);
            invalidateSelf();
        }

        @Override
        public void setColorFilter(ColorFilter colorFilter) {
            fillPaint.setColorFilter(colorFilter);
            invalidateSelf();
        }

        @Override
        public int getOpacity() {
            return PixelFormat.TRANSLUCENT;
        }
    }
}
