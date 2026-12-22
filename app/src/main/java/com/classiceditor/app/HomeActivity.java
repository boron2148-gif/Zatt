package com.classiceditor.app;

import android.app.Activity;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.Typeface;
import android.media.MediaMetadataRetriever;
import android.net.Uri;
import android.os.Bundle;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

public class HomeActivity extends Activity {

    private static final int GRAY = 0xFF676A64;

    private FrameLayout overlay;
    private int W, H;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_home);
        overlay = (FrameLayout) findViewById(R.id.overlay);
        overlay.post(new Runnable() {
            @Override
            public void run() {
                W = overlay.getWidth();
                H = overlay.getHeight();
                build();
            }
        });
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (overlay != null && W > 0 && H > 0) build();
    }

    private void build() {
        overlay.removeAllViews();

        TextView zatt = label("ZATT", 0.14f, Gravity.CENTER_VERTICAL | Gravity.LEFT);
        place(zatt, 0.030f, 0.010f, 0.420f, 0.180f);

        TextView projects = label("Projects", 0.040f, Gravity.CENTER_VERTICAL | Gravity.LEFT);
        projects.setPadding((int) (0.015f * W), 0, 0, 0);
        place(projects, 0.4078f, 0.3400f, 0.6406f, 0.4165f);

        TextView start = label("Start", 0.045f, Gravity.CENTER);
        start.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                startActivity(new Intent(HomeActivity.this, MainActivity.class));
            }
        });
        place(start, 0.1445f, 0.3217f, 0.2457f, 0.4539f);

        ScrollView sv = new ScrollView(this);
        sv.setBackgroundColor(0xFF000000);
        sv.setVerticalScrollBarEnabled(false);

        LinearLayout list = new LinearLayout(this);
        list.setOrientation(LinearLayout.VERTICAL);
        sv.addView(list, new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.WRAP_CONTENT));

        ProjectData project = ProjectData.load(this);
        if (project == null || project.sources.isEmpty()
                || project.sources.get(0) == null || project.sources.get(0).trim().isEmpty()) {
            TextView empty = label("No saved project yet", 0.026f,
                    Gravity.CENTER);
            empty.setBackgroundColor(GRAY);
            list.addView(empty, new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT, (int) (0.10f * H)));
        } else {
            addProjectRow(list, project);
        }

        place(sv, 0.7059f, 0.3500f, 0.9547f, 0.9400f);
    }

    private void addProjectRow(LinearLayout list, final ProjectData project) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(dp(6), dp(5), dp(5), dp(5));
        row.setBackgroundColor(GRAY);

        ImageView cover = new ImageView(this);
        cover.setScaleType(ImageView.ScaleType.CENTER_CROP);
        int coverW = Math.max(dp(58), (int) (0.075f * W));
        int coverH = Math.max(dp(44), (int) (0.070f * H));
        LinearLayout.LayoutParams imageLp = new LinearLayout.LayoutParams(coverW, coverH);
        row.addView(cover, imageLp);
        loadVideoCover(project.sources.get(0), cover);

        LinearLayout details = new LinearLayout(this);
        details.setOrientation(LinearLayout.VERTICAL);
        details.setGravity(Gravity.CENTER_VERTICAL);
        details.setPadding(dp(7), 0, 0, 0);

        TextView name = label("Saved Project", 0.028f, Gravity.CENTER_VERTICAL | Gravity.LEFT);
        TextView info = label(project.clips.size() + " clips  •  "
                + project.sources.size() + " videos", 0.018f,
                Gravity.CENTER_VERTICAL | Gravity.LEFT);
        details.addView(name);
        details.addView(info);
        row.addView(details, new LinearLayout.LayoutParams(
                0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));

        row.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                Toast.makeText(HomeActivity.this,
                        "Project details shown. Full resume needs editor loading support.",
                        Toast.LENGTH_LONG).show();
            }
        });

        LinearLayout.LayoutParams rowLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, (int) (0.105f * H));
        list.addView(row, rowLp);
    }

    private void loadVideoCover(String source, ImageView target) {
        MediaMetadataRetriever retriever = new MediaMetadataRetriever();
        try {
            retriever.setDataSource(this, Uri.parse(source));
            Bitmap frame = retriever.getFrameAtTime(1000000,
                    MediaMetadataRetriever.OPTION_CLOSEST_SYNC);
            if (frame == null) frame = retriever.getFrameAtTime();
            if (frame != null) target.setImageBitmap(frame);
            else target.setImageResource(android.R.drawable.ic_menu_report_image);
        } catch (Exception e) {
            target.setImageResource(android.R.drawable.ic_menu_report_image);
        } finally {
            try { retriever.release(); } catch (Exception ignored) { }
        }
    }

    private int dp(float value) {
        return (int) (value * getResources().getDisplayMetrics().density + 0.5f);
    }

    private TextView label(String text, float sizeFracOfH, int gravity) {
        TextView t = new TextView(this);
        t.setText(text);
        t.setTextColor(0xFFFFFFFF);
        t.setTypeface(Typeface.DEFAULT_BOLD);
        t.setSingleLine(true);
        t.setGravity(gravity);
        t.setTextSize(TypedValue.COMPLEX_UNIT_PX, sizeFracOfH * H);
        return t;
    }

    private void place(View v, float l, float t, float r, float b) {
        FrameLayout.LayoutParams p = new FrameLayout.LayoutParams(
                (int) ((r - l) * W), (int) ((b - t) * H));
        p.leftMargin = (int) (l * W);
        p.topMargin = (int) (t * H);
        overlay.addView(v, p);
    }
}
