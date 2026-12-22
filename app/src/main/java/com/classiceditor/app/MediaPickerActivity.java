package com.classiceditor.app;

import android.app.Activity;
import android.Manifest;
import android.content.ContentUris;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.database.Cursor;
import android.graphics.Color;
import android.graphics.Typeface;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.provider.MediaStore;
import android.view.Gravity;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.GridLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.util.ArrayList;

public class MediaPickerActivity extends Activity {
  public static final String EXTRA_FILTER = "media_filter";
  public static final String EXTRA_KIND = "media_kind";
  private static final int REQ_MEDIA = 801;

  private String filter = "all";
  private String tab = "all";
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
    String requested = getIntent().getStringExtra(EXTRA_FILTER);
    filter = requested == null ? "all" : requested;
    tab = "video".equals(filter) ? "videos" : "image".equals(filter) ? "images" : "all";

    getWindow().setStatusBarColor(Color.BLACK);
    getWindow().setNavigationBarColor(Color.BLACK);
    getWindow().getDecorView().setSystemUiVisibility(View.SYSTEM_UI_FLAG_FULLSCREEN
        | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION | View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY);
    buildUi();
    if (hasPermissionForTab()) loadItems();
    else requestMediaPermission();
  }

  private boolean hasPermissionForTab() {
    if (Build.VERSION.SDK_INT < 23) return true;
    if (Build.VERSION.SDK_INT <= 32)
      return checkSelfPermission(Manifest.permission.READ_EXTERNAL_STORAGE) == PackageManager.PERMISSION_GRANTED;

    boolean needImages = !"videos".equals(tab);
    boolean needVideos = !"images".equals(tab);
    boolean images = !needImages || checkSelfPermission(Manifest.permission.READ_MEDIA_IMAGES) == PackageManager.PERMISSION_GRANTED;
    boolean videos = !needVideos || checkSelfPermission(Manifest.permission.READ_MEDIA_VIDEO) == PackageManager.PERMISSION_GRANTED;

    if (Build.VERSION.SDK_INT >= 34) {
      boolean selected = checkSelfPermission("android.permission.READ_MEDIA_VISUAL_USER_SELECTED") == PackageManager.PERMISSION_GRANTED;
      return (images && videos) || selected;
    }
    return images && videos;
  }

  private void requestMediaPermission() {
    if (Build.VERSION.SDK_INT >= 34) {
      ArrayList<String> permissions = new ArrayList<String>();
      if (!"videos".equals(tab)) permissions.add(Manifest.permission.READ_MEDIA_IMAGES);
      if (!"images".equals(tab)) permissions.add(Manifest.permission.READ_MEDIA_VIDEO);
      permissions.add("android.permission.READ_MEDIA_VISUAL_USER_SELECTED");
      requestPermissions(permissions.toArray(new String[permissions.size()]), REQ_MEDIA);
    } else if (Build.VERSION.SDK_INT >= 33) {
      ArrayList<String> permissions = new ArrayList<String>();
      if (!"videos".equals(tab)) permissions.add(Manifest.permission.READ_MEDIA_IMAGES);
      if (!"images".equals(tab)) permissions.add(Manifest.permission.READ_MEDIA_VIDEO);
      requestPermissions(permissions.toArray(new String[permissions.size()]), REQ_MEDIA);
    } else if (Build.VERSION.SDK_INT >= 23) {
      requestPermissions(new String[]{Manifest.permission.READ_EXTERNAL_STORAGE}, REQ_MEDIA);
    }
  }

  @Override public void onRequestPermissionsResult(int requestCode, String[] permissions, int[] results) {
    super.onRequestPermissionsResult(requestCode, permissions, results);
    if (requestCode == REQ_MEDIA) {
      if (hasPermissionForTab()) loadItems();
      else showEmpty("Media permission required. Allow Gallery access.");
    }
  }

  private void buildUi() {
    FrameLayout root = new FrameLayout(this);
    root.setBackgroundColor(Color.BLACK);
    LinearLayout row = new LinearLayout(this);
    row.setOrientation(LinearLayout.HORIZONTAL);
    root.addView(row, new FrameLayout.LayoutParams(-1, -1));

    LinearLayout sidebar = new LinearLayout(this);
    sidebar.setOrientation(LinearLayout.VERTICAL);
    sidebar.setBackgroundColor(0xFF303030);
    row.addView(sidebar, new LinearLayout.LayoutParams(0, -1, 0.14f));
    addSideButton(sidebar, "Gallery", "all");
    addSideButton(sidebar, "All", "all");
    addSideButton(sidebar, "Videos", "videos");
    addSideButton(sidebar, "Images", "images");
    addSideButton(sidebar, "Bg", "bg");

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

  private void addSideButton(LinearLayout sidebar, String label, final String value) {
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
      if ("bg".equals(tab)) tab = "images";
      if (hasPermissionForTab()) loadItems();
      else requestMediaPermission();
    });
  }

  private void loadItems() {
    items.clear();
    if (!"videos".equals(tab)) queryCollection(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, "image");
    if (!"images".equals(tab) && !"bg".equals(tab)) queryCollection(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, "video");
    java.util.Collections.sort(items, (a, b) -> Long.compare(b.date, a.date));
    renderGrid();
  }

  private void queryCollection(Uri collection, String kind) {
    String[] projection = {
        MediaStore.MediaColumns._ID,
        MediaStore.MediaColumns.DISPLAY_NAME,
        MediaStore.MediaColumns.DATE_ADDED
    };
    Cursor cursor = null;
    try {
      cursor = getContentResolver().query(collection, projection, null, null,
          MediaStore.MediaColumns.DATE_ADDED + " DESC");
      if (cursor == null) return;
      int idCol = cursor.getColumnIndexOrThrow(MediaStore.MediaColumns._ID);
      int nameCol = cursor.getColumnIndex(MediaStore.MediaColumns.DISPLAY_NAME);
      int dateCol = cursor.getColumnIndex(MediaStore.MediaColumns.DATE_ADDED);
      while (cursor.moveToNext()) {
        Item item = new Item();
        item.kind = kind;
        item.uri = ContentUris.withAppendedId(collection, cursor.getLong(idCol));
        item.name = nameCol >= 0 ? cursor.getString(nameCol) : "";
        item.date = dateCol >= 0 ? cursor.getLong(dateCol) : 0L;
        items.add(item);
      }
    } catch (SecurityException denied) {
      // Android 14+ may grant access only to user-selected media.
    } catch (Exception ignored) {
      // Keep the picker open if a provider returns an unsupported column.
    } finally {
      if (cursor != null) cursor.close();
    }
  }

  private void renderGrid() {
    grid.removeAllViews();
    int screenWidth = getResources().getDisplayMetrics().widthPixels;
    int cell = Math.max(dp(88), (int)(screenWidth * 0.86f / 4f));
    for (final Item item : items) {
      FrameLayout tile = new FrameLayout(this);
      tile.setBackgroundColor(0xFF161616);
      GridLayout.LayoutParams lp = new GridLayout.LayoutParams();
      lp.width = cell;
      lp.height = (int)(cell * 0.72f);
      lp.setMargins(dp(1), dp(1), dp(1), dp(1));
      grid.addView(tile, lp);

      ImageView thumb = new ImageView(this);
      thumb.setScaleType(ImageView.ScaleType.CENTER_CROP);
      tile.addView(thumb, new FrameLayout.LayoutParams(-1, -1));
      try {
        if (Build.VERSION.SDK_INT >= 29) {
          thumb.setImageBitmap(getContentResolver().loadThumbnail(item.uri,
              new android.util.Size(Math.max(1, cell), Math.max(1, (int)(cell * .72f))), null));
        } else {
          thumb.setImageURI(item.uri);
        }
      } catch (Exception ignored) {
        thumb.setBackgroundColor(0xFF252525);
      }

      if ("video".equals(item.kind)) {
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
    GridLayout.LayoutParams p = new GridLayout.LayoutParams();
    p.width = getResources().getDisplayMetrics().widthPixels;
    p.height = dp(120);
    grid.addView(t, p);
  }

  private android.graphics.drawable.GradientDrawable round(int color, float radius) {
    android.graphics.drawable.GradientDrawable d = new android.graphics.drawable.GradientDrawable();
    d.setColor(color);
    d.setCornerRadius(radius);
    return d;
  }

  private int dp(float value) {
    return (int)(value * getResources().getDisplayMetrics().density + .5f);
  }
}
