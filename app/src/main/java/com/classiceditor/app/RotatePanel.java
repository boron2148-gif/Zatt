package com.classiceditor.app;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.os.Handler;
import android.os.Looper;
import android.view.MotionEvent;
import android.view.View;

/**
 * Rotate panel (strip ka button 2): reset, left, right, flip, angle indicator, minus/plus aur slider.
 * Design: res/drawable/rotate_panel.png
 */
public class RotatePanel extends View {
  /** Panel ko editor se jodne wala: abhi ka angle batao aur naya angle lagao */
  public interface Host {
    float angle();                          // abhi ka rotation (degree)
    boolean flipped();                      // abhi left-right ulta hai ya nahi
    void apply(float degrees, boolean flip);
    void close();
  }

  private final Host host;
  private final Handler handler = new Handler(Looper.getMainLooper());
  private final Bitmap art;
  private final Paint pp = new Paint(Paint.ANTI_ALIAS_FLAG);
  private int holdDir = 0;
  private boolean dragging = false;
  private final Runnable repeatRun = new Runnable() {
    @Override
    public void run() {
      if (holdDir != 0) {
        step(holdDir);
        handler.postDelayed(this, 60);
      }
    }
  };

  public RotatePanel(Context c, Host h) {
    super(c);
    host = h;
    art = BitmapFactory.decodeResource(c.getResources(), R.drawable.rotate_panel);
  }

  private boolean in(float x, float y, float l, float t, float r, float b) {
    float fx = x / getWidth(), fy = y / getHeight();
    return fx >= l && fx <= r && fy >= t && fy <= b;
  }

  private void step(int d) {
    float a = Math.round(host.angle()) + d;
    if (a > 180f) a = 180f;
    if (a < -180f) a = -180f;
    host.apply(a, host.flipped());
    invalidate();
  }

  private void fromX(float x) {
    float t = (x / getWidth() - 0.196f) / (0.794f - 0.196f);
    t = Math.max(0f, Math.min(1f, t));
    host.apply(Math.round(t * 360f - 180f), host.flipped());
    invalidate();
  }

  @Override
  protected void onDraw(Canvas c) {
    float w = getWidth(), h = getHeight();
    if (art != null) c.drawBitmap(art, null, new RectF(0, 0, w, h), null);

    // angle ka number (indicator box me)
    pp.setStyle(Paint.Style.FILL);
    pp.setColor(0xFFFFFFFF);
    pp.setTextAlign(Paint.Align.CENTER);
    pp.setTextSize(h * 0.055f);
    c.drawText(String.valueOf(Math.round(host.angle())), w * 0.3085f, h * 0.705f + h * 0.02f, pp);

    // minus / plus
    float cy = h * 0.86f;
    float r = w * 0.055f;
    pp.setColor(0xFFBDBDBD);
    c.drawCircle(w * 0.124f, cy, r, pp);
    c.drawCircle(w * 0.876f, cy, r, pp);
    pp.setColor(0xFFFFFFFF);
    pp.setStrokeWidth(w * 0.016f);
    c.drawLine(w * 0.124f - r * 0.5f, cy, w * 0.124f + r * 0.5f, cy, pp);
    c.drawLine(w * 0.876f - r * 0.5f, cy, w * 0.876f + r * 0.5f, cy, pp);
    c.drawLine(w * 0.876f, cy - r * 0.5f, w * 0.876f, cy + r * 0.5f, pp);

    // slider
    float x0 = w * 0.196f, x1 = w * 0.794f;
    float tx = x0 + (Math.round(host.angle()) + 180f) / 360f * (x1 - x0);
    pp.setStrokeWidth(Math.max(2f, w * 0.005f));
    pp.setColor(0xFFDDDDDD);
    c.drawLine(x0, cy, x1, cy, pp);
    pp.setStrokeWidth(w * 0.018f);
    pp.setColor(0xFF1FA89A);
    c.drawLine(x0, cy, tx, cy, pp);
    c.drawCircle(tx, cy, w * 0.04f, pp);
  }

  @Override
  public boolean onTouchEvent(MotionEvent e) {
    float x = e.getX(), y = e.getY();
    int a = e.getActionMasked();
    if (a == MotionEvent.ACTION_DOWN) {
      if (in(x, y, 0.851f, 0.032f, 0.963f, 0.129f)) {                         // cancel / band
        host.close();
      } else if (in(x, y, 0.0654f, 0.0317f, 0.199f, 0.1493f)) {               // reset
        host.apply(0f, false);
        invalidate();
      } else if (in(x, y, 0.084f, 0.317f, 0.304f, 0.55f)) {                   // left
        host.apply(host.angle() - 90f, host.flipped());
        invalidate();
      } else if (in(x, y, 0.353f, 0.317f, 0.589f, 0.55f)) {                   // right
        host.apply(host.angle() + 90f, host.flipped());
        invalidate();
      } else if (in(x, y, 0.639f, 0.317f, 0.927f, 0.55f)) {                   // horizontal flip
        host.apply(host.angle(), !host.flipped());
        invalidate();
      } else if (in(x, y, 0.05f, 0.80f, 0.19f, 0.92f)) {                      // minus: 1 kam
        holdDir = -1;
        step(-1);
        handler.postDelayed(repeatRun, 400);
      } else if (in(x, y, 0.80f, 0.80f, 0.95f, 0.92f)) {                      // plus: 1 zyada
        holdDir = 1;
        step(1);
        handler.postDelayed(repeatRun, 400);
      } else if (in(x, y, 0.17f, 0.78f, 0.82f, 0.94f)) {                      // slider
        dragging = true;
        fromX(x);
      }
    } else if (a == MotionEvent.ACTION_MOVE) {
      if (dragging) fromX(x);
    } else if (a == MotionEvent.ACTION_UP || a == MotionEvent.ACTION_CANCEL) {
      holdDir = 0;
      dragging = false;
      handler.removeCallbacks(repeatRun);
    }
    return true;
  }
}
