package com.classiceditor.app;

import android.app.Activity;
import android.Manifest;
import android.content.ContentUris;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.database.Cursor;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.graphics.Typeface;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.provider.MediaStore;
import android.util.Size;
import android.view.Gravity;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.GridLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;

public class MediaPickerActivity extends Activity {
  public static final String EXTRA_FILTER = "media_filter";
  public static final String EXTRA_KIND = "media_kind";
  private static final int REQ_MEDIA = 801;
  private String filter = "all";
  private String tab = "all";
  private LinearLayout sidebar;
  private GridLayout grid;
  private final ArrayList<Item> items = new ArrayList<Item>();

  private static class Item {
    Uri uri;
    String kind;
    String name;
    long date;
  }

  @Override public void onCreate(Bundle state) {
    super.onCreate(state);
    filter = getIntent().getStringExtra(EXTRA_FILTER);
    if (filter == null) filter = "all";
    tab = filter.equals("video") ? "videos" : filter.equals("image") ? "images" : "all";
    getWindow().setStatusBarColor(Color.BLACK);
    getWindow().setNavigationBarColor(Color.BLACK);
    getWindow().getDecorView().setSystemUiVisibility(View.SYSTEM_UI_FLAG_FULLSCREEN
        | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION | View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY);
    buildUi();
    if (hasPermission()) loadItems(); else requestPermission();
  }

  private boolean hasPermission() {
    if (Build.VERSION.SDK_INT >= 33) {
      boolean v = filter.equals("image") || checkSelfPermission(Manifest.permission.READ_MEDIA_VIDEO) == PackageManager.PERMISSION_GRANTED;
      boolean i = filter.equals("video") || checkSelfPermission(Manifest.permission.READ_MEDIA_IMAGES) == PackageManager.PERMISSION_GRANTED;
      return v && i;
    }
    return Build.VERSION.SDK_INT < 23 || checkSelfPermission(Manifest.permission.READ_EXTERNAL_STORAGE) == PackageManager.PERMISSION_GRANTED;
  }

  private void requestPermission() {
    if (Build.VERSION.SDK_INT >= 33) {
      ArrayList<String> p = new ArrayList<String>();
      if (!filter.equals("image")) p.add(Manifest.permission.READ_MEDIA_VIDEO);
      if (!filter.equals("video")) p.add(Manifest.permission.READ_MEDIA_IMAGES);
      requestPermissions(p.toArray(new String[p.size()]), REQ_MEDIA);
    } else if (Build.VERSION.SDK_INT >= 23) {
      requestPermissions(new String[]{Manifest.permission.READ_EXTERNAL_STORAGE}, REQ_MEDIA);
    }
  }

  @Override public void onRequestPermissionsResult(int requestCode, String[] permissions, int[] results) {
    super.onRequestPermissionsResult(requestCode, permissions, results);
    if (requestCode == REQ_MEDIA) {
      if (hasPermission()) loadItems(); else showEmpty("Media permission required");
    }
  }

  private void buildUi() {
    FrameLayout root = new FrameLayout(this);
    root.setBackgroundColor(Color.BLACK);
    LinearLayout row = new LinearLayout(this);
    row.setOrientation(LinearLayout.HORIZONTAL);
    root.addView(row, new FrameLayout.LayoutParams(-1, -1));

    sidebar = new LinearLayout(this);
    sidebar.setOrientation(LinearLayout.VERTICAL);
    sidebar.setBackgroundColor(0xFF303030);
    row.addView(sidebar, new LinearLayout.LayoutParams(0, -1, 0.14f));
    addSideButton("Gallery", "all");
    addSideButton("All", "all");
    addSideButton("Videos", "videos");
    addSideButton("Images", "images");
    addSideButton("Bg", "bg");

    FrameLayout content = new FrameLayout(this);
    row.addView(content, new LinearLayout.LayoutParams(0, -1, 0.86f));
    ScrollView scroll = new ScrollView(this);
    scroll.setFillViewport(true);
    content.addView(scroll, new FrameLayout.LayoutParams(-1, -1));
    grid = new GridLayout(this);
    grid.setColumnCount(4);
    grid.setBackgroundColor(Color.BLACK);
    scroll.addView(grid, new ScrollView.LayoutParams(-1, -2));

    TextView close = new TextView(this);
    close.setText("×");
    close.setTextColor(Color.WHITE);
    close.setTextSize(46);
    close.setGravity(Gravity.CENTER);
    close.setBackground(round(0xFF303030, dp(12)));
    FrameLayout.LayoutParams cp = new FrameLayout.LayoutParams(dp(72), dp(58), Gravity.RIGHT | Gravity.TOP);
    cp.setMargins(0, dp(10), dp(10), 0);
    content.addView(close, cp);
    close.setOnClickListener(v -> finish());
    setContentView(root);
  }

  private void addSideButton(String label, final String value) {
    TextView b = new TextView(this);
    b.setText(label);
    b.setTextColor(Color.WHITE);
    b.setTextSize(16);
    b.setGravity(Gravity.CENTER);
    b.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
    b.setBackground(round(Color.BLACK, dp(2)));
    LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(-1, 0, 1f);
    p.setMargins(0, dp(1), dp(4), dp(8));
    sidebar.addView(b, p);
    b.setOnClickListener(v -> {
      tab = value;
      loadItems();
    });
  }

  private void loadItems() {
    items.clear();
    String selection = null;
    String[] args = null;
    if (tab.equals("videos") || (filter.equals("video"))) selection = MediaStore.Files.FileColumns.MEDIA_TYPE + "=?";
    else if (tab.equals("images") || tab.equals("bg") || filter.equals("image")) selection = MediaStore.Files.FileColumns.MEDIA_TYPE + "=?";
    else selection = MediaStore.Files.FileColumns.MEDIA_TYPE + " IN (?,?)";
    if (selection.endsWith("IN (?,?)")) args = new String[]{
        String.valueOf(MediaStore.Files.FileColumns.MEDIA_TYPE_IMAGE),
        String.valueOf(MediaStore.Files.FileColumns.MEDIA_TYPE_VIDEO)};
    else args = new String[]{String.valueOf((tab.equals("videos") || filter.equals("video"))
        ? MediaStore.Files.FileColumns.MEDIA_TYPE_VIDEO : MediaStore.Files.FileColumns.MEDIA_TYPE_IMAGE)};
    String[] projection = {MediaStore.Files.FileColumns._ID, MediaStore.Files.FileColumns.MEDIA_TYPE,
        MediaStore.Files.FileColumns.DISPLAY_NAME, MediaStore.Files.FileColumns.DATE_ADDED};
    Cursor c = null;
    try {
      c = getContentResolver().query(MediaStore.Files.getContentUri("external"), projection,
          selection, args, MediaStore.Files.FileColumns.DATE_ADDED + " DESC");
      if (c != null) while (c.moveToNext()) {
        long id = c.getLong(0);
        int type = c.getInt(1);
        Item item = new Item();
        item.kind = type == MediaStore.Files.FileColumns.MEDIA_TYPE_VIDEO ? "video" : "image";
        if (filter.equals("video") && !item.kind.equals("video")) continue;
        if (filter.equals("image") && !item.kind.equals("image")) continue;
        item.uri = ContentUris.withAppendedId(item.kind.equals("video")
            ? MediaStore.Video.Media.EXTERNAL_CONTENT_URI : MediaStore.Images.Media.EXTERNAL_CONTENT_URI, id);
        item.name = c.getString(2);
        item.date = c.getLong(3);
        items.add(item);
      }
    } catch (Exception ignored) {
    } finally { if (c != null) c.close(); }
    renderGrid();
  }

  private void renderGrid() {
    grid.removeAllViews();
    int width = getResources().getDisplayMetrics().widthPixels;
    int cell = Math.max(dp(110), (int)(width * .86f / 4f));
    for (final Item item : items) {
      FrameLayout tile = new FrameLayout(this);
      tile.setBackgroundColor(0xFF161616);
      GridLayout.LayoutParams lp = new GridLayout.LayoutParams();
      lp.width = cell;
      lp.height = (int)(cell * .72f);
      lp.setMargins(dp(1), dp(1), dp(1), dp(1));
      grid.addView(tile, lp);
      ImageView thumb = new ImageView(this);
      thumb.setScaleType(ImageView.ScaleType.CENTER_CROP);
      tile.addView(thumb, new FrameLayout.LayoutParams(-1, -1));
      try {
        if (Build.VERSION.SDK_INT >= 29) {
          Bitmap bm = getContentResolver().loadThumbnail(item.uri, new Size(cell, (int)(cell*.72f)), null);
          thumb.setImageBitmap(bm);
        } else {
          thumb.setImageURI(item.uri);
        }
      } catch (Exception ignored) { }
      if (item.kind.equals("video")) {
        TextView badge = new TextView(this);
        badge.setText("▶");
        badge.setTextColor(Color.WHITE);
        badge.setTextSize(15);
        badge.setGravity(Gravity.CENTER);
        badge.setBackgroundColor(0x99000000);
        FrameLayout.LayoutParams bp = new FrameLayout.LayoutParams(dp(34), dp(28), Gravity.BOTTOM | Gravity.RIGHT);
        tile.addView(badge, bp);
      }
      tile.setOnClickListener(v -> {
        Intent result = new Intent();
        result.setData(item.uri);
        result.putExtra(EXTRA_KIND, item.kind);
        result.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
        setResult(RESULT_OK, result);
        finish();
      });
    }
    if (items.isEmpty()) showEmpty("No media found");
  }

  private void showEmpty(String message) {
    grid.removeAllViews();
    TextView t = new TextView(this);
    t.setText(message);
    t.setTextColor(0xFFAAAAAA);
    t.setGravity(Gravity.CENTER);
    grid.addView(t, new GridLayout.LayoutParams());
  }

  private android.graphics.drawable.GradientDrawable round(int color, float radius) {
    android.graphics.drawable.GradientDrawable d = new android.graphics.drawable.GradientDrawable();
    d.setColor(color);
    d.setCornerRadius(radius);
    return d;
  }
  private int dp(float v) { return (int)(v * getResources().getDisplayMetrics().density + .5f); }
}
