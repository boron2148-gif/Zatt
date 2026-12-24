package com.classiceditor.app;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;

/**
 * Preview ke left ki patti: 10 buttons, ek baar me 5 dikhte hain, upar-neeche scroll hoti hai.
 * Jis button ka icon diya ho wo icon dikhta hai, baaki par number likha aata hai.
 * Button dabane par Listener.onButton(index) chalta hai (index 0 se 9).
 */
public class ButtonStrip extends View {

    public interface Listener {
        void onButton(int index);
    }

    public static final int COUNT = 10;
    public static final int VISIBLE = 5;

    private final Paint sp = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Listener listener;
    private final Bitmap[] icons;       // icons[i] null ho to number likha aata hai
    private float scroll = 0f;
    private float downY, lastY;
    private boolean moved = false;
    private int pressed = -1;
    private final boolean[] buttonVisible = new boolean[COUNT];
    private final boolean[] buttonActive = new boolean[COUNT];

    public ButtonStrip(Context c, Listener l, Bitmap[] icons) {
        super(c);
        this.listener = l;
        this.icons = icons;
        for (int i = 0; i < COUNT; i++) buttonVisible[i] = true;
    }

    private float cellH() {
        return getHeight() / (float) VISIBLE;
    }

    private float maxScroll() {
        return Math.max(0f, cellH() * (COUNT - VISIBLE));
    }

    public void setButtonVisible(int index, boolean visible) {
        if (index < 0 || index >= COUNT || buttonVisible[index] == visible) return;
        buttonVisible[index] = visible;
        if (!visible && pressed == index) pressed = -1;
        invalidate();
    }

    public void setButtonActive(int index, boolean active) {
        if (index < 0 || index >= COUNT || buttonActive[index] == active) return;
        buttonActive[index] = active;
        invalidate();
    }

    private int indexAt(float y) {
        int i = (int) ((y + scroll) / cellH());
        return (i < 0 || i >= COUNT || !buttonVisible[i]) ? -1 : i;
    }

    @Override
    protected void onDraw(Canvas c) {
        float ch = cellH();
        float w = getWidth();
        sp.setTextAlign(Paint.Align.CENTER);
        sp.setTextSize(Math.min(w * 0.5f, ch * 0.45f));
        for (int i = 0; i < COUNT; i++) {
            float top = i * ch - scroll;
            if (top + ch < 0 || top > getHeight() || !buttonVisible[i]) continue;
            if (buttonActive[i]) {
                sp.setStyle(Paint.Style.FILL);
                sp.setColor(0x44FFFFFF);
                c.drawRoundRect(new RectF(3f, top + 3f, w - 3f, top + ch - 3f), 9f, 9f, sp);
                sp.setStyle(Paint.Style.STROKE);
                sp.setStrokeWidth(Math.max(1.5f, w * 0.035f));
                sp.setColor(0xCCFFFFFF);
                c.drawRoundRect(new RectF(3f, top + 3f, w - 3f, top + ch - 3f), 9f, 9f, sp);
            }
            if (i == pressed) {
                sp.setStyle(Paint.Style.FILL);
                sp.setColor(0x44FFFFFF);
                c.drawRect(0, top, w, top + ch, sp);
            }
            sp.setStyle(Paint.Style.FILL);
            sp.setColor(0xFFFFFFFF);
            Bitmap ib = (icons != null && i < icons.length) ? icons[i] : null;
            if (ib != null) {
                float sz = Math.min(w, ch) * 0.62f;
                RectF dst = new RectF(w / 2f - sz / 2f, top + ch / 2f - sz / 2f,
                        w / 2f + sz / 2f, top + ch / 2f + sz / 2f);
                Paint iconPaint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
                if (i == 4 && !buttonActive[i]) iconPaint.setAlpha(105);
                c.drawBitmap(ib, null, dst, iconPaint);
            } else {
                c.drawText(String.valueOf(i + 1), w / 2f, top + ch / 2f + sp.getTextSize() * 0.35f, sp);
            }
        }
        if (maxScroll() > 0f) {
            float barH = getHeight() * VISIBLE / (float) COUNT;
            float barY = (scroll / maxScroll()) * (getHeight() - barH);
            sp.setColor(0x88FFFFFF);
            c.drawRect(w - 3f, barY, w, barY + barH, sp);
        }
    }

    @Override
    public boolean onTouchEvent(MotionEvent e) {
        float y = e.getY();
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                downY = y;
                lastY = y;
                moved = false;
                pressed = indexAt(y);
                getParent().requestDisallowInterceptTouchEvent(true);
                invalidate();
                return true;
            case MotionEvent.ACTION_MOVE:
                if (Math.abs(y - downY) > ViewConfiguration.get(getContext()).getScaledTouchSlop()) {
                    moved = true;
                    pressed = -1;
                }
                if (moved) {
                    scroll -= (y - lastY);
                    if (scroll < 0f) scroll = 0f;
                    if (scroll > maxScroll()) scroll = maxScroll();
                }
                lastY = y;
                invalidate();
                return true;
            case MotionEvent.ACTION_UP:
                if (!moved && pressed >= 0 && listener != null) listener.onButton(pressed);
                pressed = -1;
                invalidate();
                return true;
            case MotionEvent.ACTION_CANCEL:
                pressed = -1;
                invalidate();
                return true;
            default:
                return true;
        }
    }
}
