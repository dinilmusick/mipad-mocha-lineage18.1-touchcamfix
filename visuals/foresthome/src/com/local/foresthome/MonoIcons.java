package com.local.foresthome;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.view.View;

public class MonoIcons {
    private static Paint strokePaint(float sw) {
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        p.setColor(Color.WHITE);
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth(sw);
        p.setStrokeCap(Paint.Cap.ROUND);
        p.setStrokeJoin(Paint.Join.ROUND);
        return p;
    }

    private static Paint fillPaint(int alpha) {
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        p.setColor(Color.argb(alpha, 255, 255, 255));
        p.setStyle(Paint.Style.FILL);
        return p;
    }

    // Bell icon with optional tiny white dot badge (pure monochrome white)
    public static class BellIcon extends View {
        public boolean hasNotif = false;
        public BellIcon(Context c) { super(c); }
        @Override protected void onDraw(Canvas cv) {
            float w = getWidth(), h = getHeight();
            float s = Math.min(w, h);
            float cx = w / 2f, cy = h / 2f;
            float sw = Math.max(1.4f, s * 0.085f);
            Paint p = strokePaint(sw);

            Path bell = new Path();
            bell.moveTo(cx - s * 0.28f, cy + s * 0.14f);
            bell.lineTo(cx - s * 0.20f, cy - s * 0.06f);
            bell.quadTo(cx - s * 0.20f, cy - s * 0.28f, cx, cy - s * 0.28f);
            bell.quadTo(cx + s * 0.20f, cy - s * 0.28f, cx + s * 0.20f, cy - s * 0.06f);
            bell.lineTo(cx + s * 0.28f, cy + s * 0.14f);
            bell.close();
            cv.drawPath(bell, p);

            cv.drawArc(new RectF(cx - s * 0.08f, cy + s * 0.12f, cx + s * 0.08f, cy + s * 0.26f),
                    0, 180, false, p);

            if (hasNotif) {
                cv.drawCircle(cx + s * 0.22f, cy - s * 0.24f, s * 0.10f, fillPaint(255));
            }
        }
    }

    // Pure white Wi-Fi arcs icon
    public static class WifiIcon extends View {
        public boolean connected = true;
        public WifiIcon(Context c) { super(c); }
        @Override protected void onDraw(Canvas cv) {
            float w = getWidth(), h = getHeight();
            float s = Math.min(w, h);
            float cx = w / 2f, baseY = h * 0.72f;
            int alpha = connected ? 255 : 95;
            Paint p = strokePaint(Math.max(1.4f, s * 0.085f));
            p.setColor(Color.argb(alpha, 255, 255, 255));

            float r1 = s * 0.20f, r2 = s * 0.36f, r3 = s * 0.52f;
            cv.drawArc(new RectF(cx - r3, baseY - r3, cx + r3, baseY + r3), 225, 90, false, p);
            cv.drawArc(new RectF(cx - r2, baseY - r2, cx + r2, baseY + r2), 225, 90, false, p);
            cv.drawArc(new RectF(cx - r1, baseY - r1, cx + r1, baseY + r1), 225, 90, false, p);
            cv.drawCircle(cx, baseY - s * 0.02f, s * 0.06f, fillPaint(alpha));
        }
    }

    // Pure white horizontal battery icon (filled proportionally, no text, no color)
    public static class BatteryIcon extends View {
        public int percent = 100;
        public boolean charging = false;
        public BatteryIcon(Context c) { super(c); }
        @Override protected void onDraw(Canvas cv) {
            float w = getWidth(), h = getHeight();
            float bh = h * 0.48f;
            float bw = w * 0.76f;
            float left = (w - bw - w * 0.08f) / 2f;
            float top = (h - bh) / 2f;
            float sw = Math.max(1.5f, h * 0.055f);

            Paint border = strokePaint(sw);
            RectF body = new RectF(left, top, left + bw, top + bh);
            cv.drawRoundRect(body, bh * 0.14f, bh * 0.14f, border);

            float nw = w * 0.08f, nh = bh * 0.42f;
            cv.drawRect(left + bw + sw * 0.5f, top + (bh - nh) / 2f,
                    left + bw + nw, top + (bh + nh) / 2f, fillPaint(255));

            float pad = sw * 1.35f;
            float frac = Math.max(0.05f, Math.min(1f, percent / 100f));
            RectF fill = new RectF(left + pad, top + pad,
                    left + pad + (bw - 2 * pad) * frac, top + bh - pad);
            cv.drawRect(fill, fillPaint(charging ? 255 : 230));
        }
    }

    // Pure white lightning bolt (shown only while charging)
    public static class BoltIcon extends View {
        public BoltIcon(Context c) { super(c); }
        @Override protected void onDraw(Canvas cv) {
            float w = getWidth(), h = getHeight();
            float s = Math.min(w, h);
            float cx = w / 2f, cy = h / 2f;
            Path path = new Path();
            path.moveTo(cx + s * 0.06f, cy - s * 0.34f);
            path.lineTo(cx - s * 0.20f, cy + s * 0.04f);
            path.lineTo(cx + s * 0.02f, cy + s * 0.04f);
            path.lineTo(cx - s * 0.06f, cy + s * 0.34f);
            path.lineTo(cx + s * 0.20f, cy - s * 0.04f);
            path.lineTo(cx - s * 0.02f, cy - s * 0.04f);
            path.close();
            cv.drawPath(path, fillPaint(255));
        }
    }

    // Pure white monochrome app-menu icon (3x3 rounded square grid when closed, crisp X when open)
    public static class MenuIcon extends View {
        public boolean open = false;
        public MenuIcon(Context c) { super(c); }
        @Override protected void onDraw(Canvas cv) {
            float w = getWidth(), h = getHeight();
            float s = Math.min(w, h);
            float cx = w / 2f, cy = h / 2f;

            if (open) {
                float r = s * 0.24f;
                Paint p = strokePaint(Math.max(1.8f, s * 0.095f));
                cv.drawLine(cx - r, cy - r, cx + r, cy + r, p);
                cv.drawLine(cx + r, cy - r, cx - r, cy + r, p);
            } else {
                Paint p = fillPaint(255);
                float cell = s * 0.145f;
                float gap = s * 0.115f;
                float step = cell + gap;
                float rad = cell * 0.22f;
                for (int row = -1; row <= 1; row++) {
                    for (int col = -1; col <= 1; col++) {
                        float left = cx + col * step - cell / 2f;
                        float top = cy + row * step - cell / 2f;
                        cv.drawRoundRect(new RectF(left, top, left + cell, top + cell),
                                rad, rad, p);
                    }
                }
            }
        }
    }

    // Pure white minimal trash/remove icon (for drag-to-remove bar and widget edit)
    public static class TrashIcon extends View {
        public TrashIcon(Context c) { super(c); }
        @Override protected void onDraw(Canvas cv) {
            float w = getWidth(), h = getHeight();
            float s = Math.min(w, h);
            float cx = w / 2f, cy = h / 2f;
            Paint p = strokePaint(Math.max(1.5f, s * 0.08f));
            // Lid
            cv.drawLine(cx - s * 0.28f, cy - s * 0.18f, cx + s * 0.28f, cy - s * 0.18f, p);
            cv.drawLine(cx - s * 0.10f, cy - s * 0.28f, cx + s * 0.10f, cy - s * 0.28f, p);
            // Body
            Path body = new Path();
            body.moveTo(cx - s * 0.22f, cy - s * 0.18f);
            body.lineTo(cx - s * 0.18f, cy + s * 0.28f);
            body.lineTo(cx + s * 0.18f, cy + s * 0.28f);
            body.lineTo(cx + s * 0.22f, cy - s * 0.18f);
            cv.drawPath(body, p);
            // Inner slats
            cv.drawLine(cx - s * 0.06f, cy - s * 0.06f, cx - s * 0.05f, cy + s * 0.18f, p);
            cv.drawLine(cx + s * 0.06f, cy - s * 0.06f, cx + s * 0.05f, cy + s * 0.18f, p);
        }
    }

    // Pure white minimal widget/blocks icon (for Add Widget menu item)
    public static class WidgetIcon extends View {
        public WidgetIcon(Context c) { super(c); }
        @Override protected void onDraw(Canvas cv) {
            float w = getWidth(), h = getHeight();
            float s = Math.min(w, h);
            float cx = w / 2f, cy = h / 2f;
            Paint p = strokePaint(Math.max(1.5f, s * 0.08f));
            float r = s * 0.06f;
            cv.drawRoundRect(new RectF(cx - s * 0.30f, cy - s * 0.30f, cx + s * 0.30f, cy - s * 0.04f), r, r, p);
            cv.drawRoundRect(new RectF(cx - s * 0.30f, cy + s * 0.06f, cx - s * 0.04f, cy + s * 0.30f), r, r, p);
            cv.drawRoundRect(new RectF(cx + s * 0.06f, cy + s * 0.06f, cx + s * 0.30f, cy + s * 0.30f), r, r, p);
        }
    }
}
