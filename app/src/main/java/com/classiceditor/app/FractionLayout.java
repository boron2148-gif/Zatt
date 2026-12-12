package com.classiceditor.app;

import android.content.Context;
import android.util.AttributeSet;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;

/**
 * Har child ko screen ke hisse (fraction) me rakhta hai.
 * Child ke android:tag me likho: "left,top,right,bottom" (0 se 1 tak, poori screen ke hisaab se).
 * Jaise android:tag="0.02,0.02,0.08,0.13"
 */
public class FractionLayout extends FrameLayout {

    public FractionLayout(Context c) {
        super(c);
    }

    public FractionLayout(Context c, AttributeSet a) {
        super(c, a);
    }

    private static float[] rect(View v) {
        Object t = v.getTag();
        if (!(t instanceof String)) return null;
        String[] p = ((String) t).split(",");
        if (p.length != 4) return null;
        try {
            return new float[]{Float.parseFloat(p[0].trim()), Float.parseFloat(p[1].trim()),
                    Float.parseFloat(p[2].trim()), Float.parseFloat(p[3].trim())};
        } catch (NumberFormatException e) {
            return null;
        }
    }

    @Override
    protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
        int w = MeasureSpec.getSize(widthMeasureSpec);
        int h = MeasureSpec.getSize(heightMeasureSpec);
        setMeasuredDimension(w, h);
        for (int i = 0; i < getChildCount(); i++) {
            View v = getChildAt(i);
            if (v.getVisibility() == GONE) continue;
            float[] f = rect(v);
            int cw = f == null ? w : Math.max(1, Math.round((f[2] - f[0]) * w));
            int ch = f == null ? h : Math.max(1, Math.round((f[3] - f[1]) * h));
            v.measure(MeasureSpec.makeMeasureSpec(cw, MeasureSpec.EXACTLY),
                    MeasureSpec.makeMeasureSpec(ch, MeasureSpec.EXACTLY));
        }
    }

    @Override
    protected void onLayout(boolean changed, int l, int t, int r, int b) {
        int w = r - l, h = b - t;
        for (int i = 0; i < getChildCount(); i++) {
            View v = getChildAt(i);
            if (v.getVisibility() == GONE) continue;
            float[] f = rect(v);
            if (f == null) {
                v.layout(0, 0, w, h);
            } else {
                v.layout(Math.round(f[0] * w), Math.round(f[1] * h),
                        Math.round(f[2] * w), Math.round(f[3] * h));
            }
        }
    }
}
