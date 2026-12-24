package com.classiceditor.app;

import android.app.Activity;
import android.content.Context;
import android.content.pm.ActivityInfo;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.os.Bundle;
import android.os.Environment;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.widget.FrameLayout;
import android.widget.Toast;

import java.io.File;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.Locale;

/**
 * Export screen. Background = res/drawable/export_ui.png, everything else is drawn here.
 * Editor starts it with: intent.putExtra("durationMs", <timeline length in ms>)
 *
 * NOTE: the EXPORT button only collects settings and picks the next file name for now.
 * The actual rendering (Media3 Transformer) still has to be connected in startRender().
 */
public class ExportActivity extends Activity {

    private static final String[] RES_NAMES = {"4K", "2K", "1080p", "720p", "480p"};
    private static final int[] FPS_VALUES = {60, 30, 24};
    private static final int[] RES_HEIGHTS = {2160, 1440, 1080, 720, 480};
    private static final int MIN_MBPS = 1, MAX_MBPS = 60;

    private int resIndex = 2;      // Fast default: 1080p
    private int fpsIndex = 1;      // Fast default: 30 FPS
    private int mbps = 8;
    private long totalMs = 0;
    private int listOffset = 0;
    private final ArrayList<File> exported = new ArrayList<File>();

    private ExportView view;
    private ProjectData data;
    private final Exporter exporter = new Exporter();
    private boolean exporting = false;
    private int exportPercent = 0;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setRequestedOrientation(ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE);
        totalMs = getIntent().getLongExtra("durationMs", getIntent().getLongExtra("totalMs", 0L));
        data = ProjectData.load(this);
        if (totalMs <= 0 && data != null) totalMs = data.totalMs;
        view = new ExportView(this);
        FrameLayout root = new FrameLayout(this);
        root.setBackgroundColor(Color.BLACK);
        root.addView(view, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        setContentView(root);
    }

    @Override
    protected void onResume() {
        super.onResume();
        reloadExported();
        if (view != null) view.invalidate();
    }

    // ---------------- exported files ----------------
    private File exportDir() {
        File d = getExternalFilesDir(Environment.DIRECTORY_MOVIES);
        if (d == null) d = getFilesDir();
        File sub = new File(d, "ClassicEditor");
        if (!sub.exists()) sub.mkdirs();
        return sub;
    }

    private void reloadExported() {
        exported.clear();
        File[] fs = exportDir().listFiles();
        if (fs != null) {
            for (File f : fs) {
                if (f.getName().startsWith("vidzok_") && f.getName().endsWith(".mp4")) exported.add(f);
            }
        }
        Collections.sort(exported, new Comparator<File>() {
            @Override
            public int compare(File a, File b) { return b.getName().compareTo(a.getName()); } // newest first
        });
        listOffset = 0;
    }

    private String nextName() {
        int max = 0;
        File[] fs = exportDir().listFiles();
        if (fs != null) {
            for (File f : fs) {
                String n = f.getName();
                if (n.startsWith("vidzok_") && n.length() >= 10) {
                    try {
                        int v = Integer.parseInt(n.substring(7, 10));
                        if (v > max) max = v;
                    } catch (NumberFormatException ignored) { }
                }
            }
        }
        return String.format(Locale.US, "vidzok_%03d", max + 1);
    }

    // estimated size in MB for the current settings
    private double estimateMb() {
        double seconds = totalMs / 1000.0;
        double videoMbit = mbps * seconds;
        double audioMbit = 0.128 * seconds;
        return (videoMbit + audioMbit) / 8.0;
    }

    private String sizeText() {
        if (totalMs <= 0) return "--";
        double mb = estimateMb();
        if (mb >= 1024) return String.format(Locale.US, "%.2f GB", mb / 1024.0);
        return String.format(Locale.US, "%.1f MB", mb);
    }

    private void onExportClicked() {
        if (exporting) {                       // chalte export par dobara dabane se cancel
            exporter.cancel();
            exporting = false;
            getWindow().clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
            Toast.makeText(this, "Export cancelled.", Toast.LENGTH_SHORT).show();
            view.invalidate();
            return;
        }
        if (data == null || data.clips.isEmpty()) {
            Toast.makeText(this, "Choose a video in the editor first.", Toast.LENGTH_SHORT).show();
            return;
        }
        final String name = nextName();
        final File out = new File(exportDir(), name + ".mp4");
        Exporter.Config cfg = new Exporter.Config();
        cfg.name = name;
        cfg.height = RES_HEIGHTS[resIndex];
        cfg.fps = FPS_VALUES[fpsIndex];
        cfg.bitrateMbps = mbps;

        exporting = true;
        exportPercent = 0;
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        view.invalidate();
        final Context ctx = this;
        exporter.start(this, data, cfg, out, new Exporter.Callback() {
            @Override
            public void onProgress(int percent) {
                exportPercent = percent;
                view.invalidate();
            }

            @Override
            public void onDone(final File f) {
                exporting = false;
                getWindow().clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
                reloadExported();
                view.invalidate();
                Toast.makeText(ctx, "Export complete: " + f.getName()
                        + (exporter.note.length() > 0 ? "\n" + exporter.note : ""), Toast.LENGTH_LONG).show();
                new Thread(new Runnable() {
                    @Override
                    public void run() {
                        final boolean ok = Exporter.saveToGallery(ctx, f);
                        runOnUiThread(new Runnable() {
                            @Override
                            public void run() {
                                Toast.makeText(ctx, ok ? "Saved to gallery: Movies/ClassicEditor"
                                        : "Gallery me copy nahi hui (app ke folder me hai)",
                                        Toast.LENGTH_LONG).show();
                            }
                        });
                    }
                }).start();
            }

            @Override
            public void onError(String message) {
                exporting = false;
                getWindow().clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
                view.invalidate();
                Toast.makeText(ctx, message, Toast.LENGTH_LONG).show();
            }
        });
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        if (exporting) exporter.cancel();
    }

    // ---------------- the screen ----------------
    private class ExportView extends View {
        private final Bitmap bg;
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Path tri = new Path();
        private final RectF rect = new RectF();

        private float downX, downY, lastY;
        private int zone = 0;          // 1 res, 2 fps, 3 slider, 4 list
        private float acc = 0f;
        private boolean moved = false;

        ExportView(Context c) {
            super(c);
            bg = BitmapFactory.decodeResource(c.getResources(), R.drawable.export_ui);
            p.setTypeface(Typeface.DEFAULT);
        }

        // slider geometry (fractions)
        private float slL() { return 0.476f * getWidth(); }
        private float slR() { return 0.925f * getWidth(); }
        private float slY() { return 0.235f * getHeight(); }

        private void text(Canvas c, String s, float x, float cy, float size, int color, int alpha,
                          Paint.Align align, boolean bold) {
            p.setColor(color);
            p.setAlpha(alpha);
            p.setTextSize(size);
            p.setTextAlign(align);
            p.setTypeface(bold ? Typeface.DEFAULT_BOLD : Typeface.DEFAULT);
            c.drawText(s, x, cy + size * 0.35f, p);
            p.setAlpha(255);
        }

        @Override
        protected void onDraw(Canvas c) {
            float W = getWidth(), H = getHeight();
            if (bg != null) {
                rect.set(0, 0, W, H);
                c.drawBitmap(bg, null, rect, p);
            }

            // ---- resolution wheel (above the red line) ----
            float x = 0.09f * W;
            text(c, RES_NAMES[resIndex], x, 0.265f * H, 0.115f * H, Color.WHITE, 255, Paint.Align.LEFT, false);
            if (resIndex - 1 >= 0)
                text(c, RES_NAMES[resIndex - 1], x, 0.150f * H, 0.07f * H, Color.WHITE, 120, Paint.Align.LEFT, false);
            if (resIndex - 2 >= 0)
                text(c, RES_NAMES[resIndex - 2], x, 0.060f * H, 0.05f * H, Color.WHITE, 60, Paint.Align.LEFT, false);

            // ---- fps wheel (below the red line) ----
            text(c, String.valueOf(FPS_VALUES[fpsIndex]), x, 0.465f * H, 0.115f * H, Color.WHITE, 255, Paint.Align.LEFT, false);
            text(c, "Fps", 0.20f * W, 0.475f * H, 0.040f * H, Color.WHITE, 220, Paint.Align.LEFT, false);
            if (fpsIndex + 1 < FPS_VALUES.length)
                text(c, String.valueOf(FPS_VALUES[fpsIndex + 1]), x, 0.585f * H, 0.07f * H, Color.WHITE, 120, Paint.Align.LEFT, false);
            if (fpsIndex + 2 < FPS_VALUES.length)
                text(c, String.valueOf(FPS_VALUES[fpsIndex + 2]), x, 0.675f * H, 0.05f * H, Color.WHITE, 60, Paint.Align.LEFT, false);

            // ---- EXPORT button label ----
            text(c, exporting ? ("CANCEL " + exportPercent + "%") : "EXPORT",
                    (0.259f + 0.384f) / 2f * W, 0.765f * H, exporting ? 0.038f * H : 0.055f * H,
                    Color.WHITE, 255, Paint.Align.CENTER, false);

            // ---- Bit Rate label + pill ----
            text(c, "Bit Rate", (0.474f + 0.627f) / 2f * W, 0.113f * H, 0.07f * H, 0xFF222222, 255, Paint.Align.CENTER, false);
            text(c, mbps + " Mbps", (0.671f + 0.805f) / 2f * W, 0.126f * H, 0.045f * H, 0xFF2B8FB0, 255, Paint.Align.CENTER, false);

            // ---- slider thumb (red triangle) ----
            float t = (mbps - MIN_MBPS) / (float) (MAX_MBPS - MIN_MBPS);
            float tx = slL() + t * (slR() - slL());
            float ty = slY();
            float th = 0.052f * H, tw = 0.017f * W;
            tri.reset();
            tri.moveTo(tx - tw / 2f, ty - th / 2f);
            tri.lineTo(tx + tw / 2f, ty);
            tri.lineTo(tx - tw / 2f, ty + th / 2f);
            tri.close();
            p.setColor(0xFFF03C32);
            p.setStyle(Paint.Style.FILL);
            c.drawPath(tri, p);

            // ---- video size ----
            text(c, sizeText(), 0.585f * W, 0.378f * H, 0.045f * H, Color.WHITE, 255, Paint.Align.LEFT, true);
            text(c, Exporter.describe(data), 0.488f * W, 0.465f * H, 0.028f * H, Color.WHITE, 170, Paint.Align.LEFT, false);

            // ---- exported list (3 gray bars) ----
            float[] barTop = {0.581f, 0.720f, 0.857f};
            if (exported.isEmpty()) {
                text(c, "Abhi koi exported video nahi", 0.495f * W, (barTop[0] + 0.035f) * H,
                        0.032f * H, Color.WHITE, 150, Paint.Align.LEFT, false);
            } else {
                for (int i = 0; i < 3; i++) {
                    int idx = listOffset + i;
                    if (idx >= exported.size()) break;
                    File f = exported.get(idx);
                    String sz = String.format(Locale.US, "%.1f MB", f.length() / (1024.0 * 1024.0));
                    float cy = (barTop[i] + 0.035f) * H;
                    text(c, f.getName().replace(".mp4", ""), 0.495f * W, cy, 0.034f * H, Color.WHITE, 255, Paint.Align.LEFT, false);
                    text(c, sz, 0.738f * W, cy, 0.030f * H, Color.WHITE, 200, Paint.Align.RIGHT, false);
                }
                if (exported.size() > 3) {
                    text(c, (listOffset + 1) + "-" + Math.min(listOffset + 3, exported.size()) + " / " + exported.size(),
                            0.755f * W, 0.60f * H, 0.028f * H, Color.WHITE, 150, Paint.Align.LEFT, false);
                }
            }
        }

        private int zoneAt(float x, float y) {
            float W = getWidth(), H = getHeight();
            float fx = x / W, fy = y / H;
            if (fx < 0.40f) {
                if (fy < 0.358f) return 1;
                if (fy < 0.70f) return 2;
                return 0;
            }
            if (fx >= 0.46f && fy >= 0.17f && fy <= 0.30f) return 3;
            if (fx >= 0.483f && fx <= 0.75f && fy >= 0.56f && fy <= 0.95f) return 4;
            return 0;
        }

        private void setSlider(float x) {
            float t = (x - slL()) / (slR() - slL());
            t = Math.max(0f, Math.min(1f, t));
            mbps = MIN_MBPS + Math.round(t * (MAX_MBPS - MIN_MBPS));
            invalidate();
        }

        @Override
        public boolean onTouchEvent(MotionEvent e) {
            float x = e.getX(), y = e.getY();
            float H = getHeight(), W = getWidth();
            switch (e.getActionMasked()) {
                case MotionEvent.ACTION_DOWN:
                    downX = x;
                    downY = y;
                    lastY = y;
                    acc = 0f;
                    moved = false;
                    zone = zoneAt(x, y);
                    if (zone == 3) setSlider(x);
                    return true;
                case MotionEvent.ACTION_MOVE:
                    if (Math.abs(y - downY) > 0.02f * H || Math.abs(x - downX) > 0.02f * H) moved = true;
                    if (zone == 3) {
                        setSlider(x);
                    } else if (zone == 1 || zone == 2 || zone == 4) {
                        acc += y - lastY;
                        lastY = y;
                        float step = (zone == 4 ? 0.07f : 0.09f) * H;
                        while (acc <= -step) {         // swipe up -> next item
                            acc += step;
                            stepList(zone, +1);
                        }
                        while (acc >= step) {          // swipe down -> previous item
                            acc -= step;
                            stepList(zone, -1);
                        }
                    }
                    return true;
                case MotionEvent.ACTION_UP:
                    if (!moved) tap(x, y);
                    return true;
                default:
                    return true;
            }
        }

        private void stepList(int z, int d) {
            if (z == 1) resIndex = Math.max(0, Math.min(RES_NAMES.length - 1, resIndex + d));
            else if (z == 2) fpsIndex = Math.max(0, Math.min(FPS_VALUES.length - 1, fpsIndex + d));
            else if (z == 4) listOffset = Math.max(0, Math.min(Math.max(0, exported.size() - 3), listOffset + d));
            invalidate();
        }

        private void tap(float x, float y) {
            float W = getWidth(), H = getHeight();
            float fx = x / W, fy = y / H;
            // EXPORT button
            if (fx >= 0.259f && fx <= 0.384f && fy >= 0.72f && fy <= 0.81f) {
                onExportClicked();
                return;
            }
            // tap on the dim neighbours of the wheels
            if (zone == 1) {
                if (fy > 0.10f && fy < 0.21f && resIndex - 1 >= 0) resIndex -= 1;
                else if (fy > 0.0f && fy <= 0.10f && resIndex - 2 >= 0) resIndex -= 2;
                invalidate();
            } else if (zone == 2) {
                if (fy > 0.53f && fy < 0.63f && fpsIndex + 1 < FPS_VALUES.length) fpsIndex += 1;
                else if (fy >= 0.63f && fy < 0.72f && fpsIndex + 2 < FPS_VALUES.length) fpsIndex += 2;
                invalidate();
            }
        }
    }
}
