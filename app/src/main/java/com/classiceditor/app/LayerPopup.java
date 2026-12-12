package com.classiceditor.app;

import android.content.Context;
import android.graphics.Color;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.TextView;
import android.widget.Toast;

public class LayerPopup {

    public interface Listener {
        void onVideoLayer();
        void onImageLayer();
    }

    private static final String TAG = "layer_popup";
    private static final String SCRIM_TAG = "layer_popup_scrim";

    private final Context context;
    private final FrameLayout overlay;
    private final int W, H;
    private final Listener listener;

    public LayerPopup(Context context, FrameLayout overlay, int W, int H, Listener listener) {
        this.context = context;
        this.overlay = overlay;
        this.W = W;
        this.H = H;
        this.listener = listener;
    }

    // Layer button dobara dabane par popup band ho jata hai
    public void show() {
        if (overlay.findViewWithTag(TAG) != null) {
            dismiss();
            return;
        }

        // Transparent scrim: popup ke bahar kahin bhi tap karo to popup band ho jaye
        View scrim = new View(context);
        scrim.setTag(SCRIM_TAG);
        scrim.setClickable(true);
        scrim.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { dismiss(); }
        });
        overlay.addView(scrim, new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT));

        final int pw = (int) (0.086f * W);
        final int ph = (int) (0.56f * H);

        final FrameLayout root = new FrameLayout(context);
        root.setTag(TAG);
        root.setClickable(true); // frame par tap peeche ke buttons tak na jaye

        ImageView frame = new ImageView(context);
        frame.setImageResource(R.drawable.layer_popup_bg);
        frame.setScaleType(ImageView.ScaleType.FIT_XY);
        frame.setScaleX(-1f);   // tail ab left (Layers button) ki taraf
        root.addView(frame, new FrameLayout.LayoutParams(pw, ph));

        root.addView(slot("Video", 0.135f, 1f, pw, ph, new Runnable() {
            public void run() { dismiss(); listener.onVideoLayer(); }
        }));
        root.addView(slot("Image", 0.395f, 1f, pw, ph, new Runnable() {
            public void run() { dismiss(); listener.onImageLayer(); }
        }));
        root.addView(slot("Soon", 0.656f, 0.4f, pw, ph, new Runnable() {
            public void run() {
                Toast.makeText(context, "Coming soon", Toast.LENGTH_SHORT).show();
            }
        }));

        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(pw, ph);
        lp.leftMargin = (int) (0.212f * W);
        lp.topMargin = 0;
        overlay.addView(root, lp);
        root.bringToFront();
    }

    private void dismiss() {
        View a = overlay.findViewWithTag(TAG);
        if (a != null) overlay.removeView(a);
        View b = overlay.findViewWithTag(SCRIM_TAG);
        if (b != null) overlay.removeView(b);
    }

    private TextView slot(String text, float centerY, float alpha, int pw, int ph, final Runnable click) {
        TextView t = new TextView(context);
        t.setText(text);
        t.setTextColor(Color.WHITE);
        t.setAlpha(alpha);
        t.setGravity(Gravity.CENTER);
        t.setTextSize(TypedValue.COMPLEX_UNIT_PX, 0.2f * pw);
        t.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { click.run(); }
        });
        int sh = (int) (0.2f * ph);
        int sw = (int) (0.7f * pw);
        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(sw, sh);
        lp.leftMargin = (int) (0.574f * pw - sw / 2f);
        lp.topMargin = (int) (centerY * ph - sh / 2f);
        t.setLayoutParams(lp);
        return t;
    }
}
