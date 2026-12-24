package com.classiceditor.app;

import android.app.Activity;
import android.Manifest;
import android.content.pm.PackageManager;
import android.app.AlertDialog;
import android.content.Context;
import android.content.DialogInterface;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.media.MediaMetadataRetriever;
import android.media.MediaPlayer;
import android.media.MediaRecorder;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.ScaleGestureDetector;
import android.view.View;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.TextView;
import android.widget.Toast;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

public class MainActivity extends Activity {

  private static final long HOLD_MS = 500L;   // layer move karne ke liye kitni der dabana hai (ms)
  private static final int PICK_APPEND_VIDEO = 14;
  private static final int PICK_VIDEO = 10;
  private static final int PICK_AUDIO = 11;
  private static final int PICK_IMAGE = 12;
  private static final int PICK_LAYER_VIDEO = 13;

  private static final float PH = 0.4555f;     // playhead x
  private static final float VX0 = 0.0742f;    // timeline left edge
  private static final float TOP = 0.652f;     // ruler top
  private static final float RULER_B = 0.700f; // ruler bottom
  private static final float V1_T = 0.710f, V1_B = 0.825f;
  private static final float A1_T = 0.860f, A1_B = 0.925f;
  private static final float T1_T = 0.935f, T1_B = 0.995f;

  private FrameLayout overlay;
  private FrameLayout box;
  private FrameLayout canvas;      // 16:9 / 9:16 frame, always centered in box
  private MainPlayerView videoView;
  private String playlistKey = "";
  private ImageView delBtn;
  private ImageView micDeleteButton;
  private View volumePanel;
  private ImageView volumeSpeakerButton;
  private View volumeCloseButton;
  private TextView volumePercentText;
  private VolumeSliderView volumeSlider;
  private float v1Volume = 1f;
  private int delState = -1;

  // select kiya ho to Delete jalta hai (laal), warna bujha hua
  private void updateDeleteBtn() {
    if (delBtn == null) return;
    boolean on = !clips.isEmpty() && (selOverlay != null || sel >= 0);
    int st = on ? 1 : 0;
    if (st == delState) return;
    delState = st;
    delBtn.setImageResource(on ? R.drawable.delete_on : R.drawable.delete_off);
    if (micDeleteButton != null) micDeleteButton.setImageResource(on ? R.drawable.delete_on : R.drawable.delete_off);
  }

  private boolean v1Muted = false;          // V1 (main video) ki awaaz band hai ya nahi
  private Bitmap spkOnBmp, spkOffBmp;

  private Bitmap speakerBitmap(boolean off) {
    if (spkOnBmp == null) {
      spkOnBmp = android.graphics.BitmapFactory.decodeResource(getResources(), R.drawable.speaker_icon);
      spkOffBmp = android.graphics.BitmapFactory.decodeResource(getResources(), R.drawable.speaker_off_icon);
    }
    return off ? spkOffBmp : spkOnBmp;
  }

  private void toggleV1Mute() {
    v1Muted = !v1Muted;
    if (videoView != null) videoView.setVolume(v1Muted ? 0f : v1Volume);
    updateVolumePopup();
    toast(v1Muted ? "V1 audio muted" : "V1 audio unmuted");
    if (tv != null) tv.invalidate();
  }

  private void buildVolumePopup() {
    android.graphics.drawable.GradientDrawable bg = new android.graphics.drawable.GradientDrawable();
    bg.setColor(0xFF000000);
    bg.setCornerRadius(0.035f * H);
    volumePanel = new View(this);
    volumePanel.setBackground(bg);
    volumePanel.setClickable(true);
    volumePanel.setFocusable(true);
    volumePanel.setOnTouchListener(new View.OnTouchListener() {
      @Override public boolean onTouch(View v, android.view.MotionEvent e) { return true; }
    });
    placeMic(volumePanel, 0.695f, 0.010f, 0.995f, 0.600f);
    volumePanel.setVisibility(View.GONE);

    volumeSpeakerButton = new ImageView(this);
    volumeSpeakerButton.setScaleType(ImageView.ScaleType.FIT_CENTER);
    volumeSpeakerButton.setBackgroundColor(0x00000000);
    volumeSpeakerButton.setVisibility(View.GONE);
    placeMic(volumeSpeakerButton, 0.716f, 0.095f, 0.765f, 0.205f);
    volumeSpeakerButton.setOnClickListener(new View.OnClickListener() {
      @Override public void onClick(View v) { applySelectedVolume(currentSelectedVolume() > 0.001f ? 0f : 1f); updateVolumePopup(); }
    });

    TextView close = new TextView(this);
    volumeCloseButton = close;
    close.setText("×");
    close.setTextColor(0xFFFFFFFF);
    close.setTextSize(TypedValue.COMPLEX_UNIT_PX, 0.075f * H);
    close.setGravity(Gravity.CENTER);
    close.setVisibility(View.GONE);
    close.setBackground(circleBg(0xFF777777));
    placeMic(close, 0.935f, 0.025f, 0.985f, 0.125f);
    if (android.os.Build.VERSION.SDK_INT >= 21) close.setElevation(dpx(16));
    close.setOnClickListener(new View.OnClickListener() {
      @Override public void onClick(View v) { hideVolumePopup(); }
    });

    volumeSlider = new VolumeSliderView(this);
    // Shorter slider with clear space above the percentage label.
    placeMic(volumeSlider, 0.785f, 0.125f, 0.895f, 0.505f);
    volumeSlider.setValue(currentSelectedVolume());
    volumeSlider.setVisibility(View.GONE);
    volumeSlider.setOnVolumeChanged(new VolumeSliderView.Listener() {
      @Override public void onChanged(float value) {
        applySelectedVolume(value);
        updateVolumePopup();
      }
    });

    volumePercentText = new TextView(this);
    volumePercentText.setTextColor(0xFFFFFFFF);
    volumePercentText.setTextSize(TypedValue.COMPLEX_UNIT_PX, 0.050f * H);
    volumePercentText.setGravity(Gravity.CENTER);
    volumePercentText.setVisibility(View.GONE);
    volumePercentText.setBackgroundColor(0x66777777);
    placeMic(volumePercentText, 0.725f, 0.465f, 0.805f, 0.535f);
    updateVolumePopup();
  }

  private void showVolumePopup() {
    if (!hasTimelineSelection() || !hasAudioVolumeTarget()) return;
    if (volumePanel == null) buildVolumePopup();
    setMicPanelVisible(false);
    volumePanel.setVisibility(View.VISIBLE);
    volumeSpeakerButton.setVisibility(View.VISIBLE);
    volumeCloseButton.setVisibility(View.VISIBLE);
    volumeSlider.setVisibility(View.VISIBLE);
    volumePercentText.setVisibility(View.VISIBLE);
    volumePanel.bringToFront();
    volumeSpeakerButton.bringToFront();
    volumeSlider.bringToFront();
    volumePercentText.bringToFront();
    // The popup background was added after this control; raise Close last so it
    // cannot be covered by the panel and remains easy to tap.
    volumeCloseButton.bringToFront();
    updateVolumePopup();
  }

  private void hideVolumePopup() {
    if (volumePanel != null) volumePanel.setVisibility(View.GONE);
    if (volumeSpeakerButton != null) volumeSpeakerButton.setVisibility(View.GONE);
    if (volumeCloseButton != null) volumeCloseButton.setVisibility(View.GONE);
    if (volumeSlider != null) volumeSlider.setVisibility(View.GONE);
    if (volumePercentText != null) volumePercentText.setVisibility(View.GONE);
  }

  private Project.Clip selectedVolumeClip() {
    if (selOverlay == null) return null;
    Project.TrackType type = findTrackOf(selOverlay);
    if (type == Project.TrackType.AUDIO || (type == Project.TrackType.OVERLAY && !selOverlay.isImage))
      return selOverlay;
    return null;
  }
  private boolean hasAudioVolumeTarget() {
    return (sel >= 0 && sel < clips.size()) || selectedVolumeClip() != null;
  }
  private float currentSelectedVolume() {
    Project.Clip clip = selectedVolumeClip();
    if (clip != null) return Math.max(0f, Math.min(1f, clip.volume));
    return v1Muted ? 0f : Math.max(0f, Math.min(1f, v1Volume));
  }
  private void applySelectedVolume(float value) {
    float v = Math.max(0f, Math.min(1f, value));
    Project.Clip clip = selectedVolumeClip();
    if (clip != null) {
      clip.volume = v;
      if (clip.name != null && clip.name.startsWith("Voice") && voicePlayer != null) {
        try { voicePlayer.setVolume(v, v); } catch (Exception ignored) { }
      } else if (clip.uri != null && clip.uri.equals(audioUri == null ? "" : audioUri.toString())
          && musicPlayer != null) {
        try { musicPlayer.setVolume(v, v); } catch (Exception ignored) { }
      } else {
        MediaPlayer player = layerMp.get(tagOf(clip));
        if (player != null) try { player.setVolume(v, v); } catch (Exception ignored) { }
      }
    } else {
      v1Volume = v;
      v1Muted = v <= 0.001f;
      if (videoView != null) videoView.setVolume(v1Muted ? 0f : v1Volume);
    }
    saveProject();
  }

  private void updateVolumePopup() {
    // The popup speaker belongs to the currently selected clip, not global V1 mute.
    if (volumeSpeakerButton != null)
      volumeSpeakerButton.setImageResource(currentSelectedVolume() <= 0.001f
          ? R.drawable.speaker_off_icon : R.drawable.speaker_icon);
    if (volumePercentText != null)
      volumePercentText.setText(Math.round(currentSelectedVolume() * 100f) + "%");
    if (volumeSlider != null) volumeSlider.setValue(currentSelectedVolume());
  }

  private static class VolumeSliderView extends View {
    interface Listener { void onChanged(float value); }
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private float value = 1f;
    private Listener listener;
    VolumeSliderView(Context context) { super(context); setLayerType(View.LAYER_TYPE_SOFTWARE, null); }
    void setOnVolumeChanged(Listener l) { listener = l; }
    void setValue(float v) { value = Math.max(0f, Math.min(1f, v)); invalidate(); }
    @Override protected void onDraw(Canvas canvas) {
      super.onDraw(canvas);
      float cx = getWidth() * 0.5f, top = getHeight() * 0.06f, bottom = getHeight() * 0.94f;
      paint.setStrokeWidth(Math.max(4f, getWidth() * 0.045f));
      paint.setStrokeCap(Paint.Cap.ROUND);
      paint.setColor(0xFF777777);
      canvas.drawLine(cx, top, cx, bottom, paint);
      float knobY = bottom - value * (bottom - top);
      paint.setColor(0xFF00BFA5);
      canvas.drawLine(cx, knobY, cx, bottom, paint);
      // Smaller thumb only; keep the slider track comfortably tall.
      canvas.drawCircle(cx, knobY, Math.max(7f, getWidth() * 0.105f), paint);
    }
    @Override public boolean onTouchEvent(android.view.MotionEvent e) {
      if (e.getAction() == android.view.MotionEvent.ACTION_DOWN ||
          e.getAction() == android.view.MotionEvent.ACTION_MOVE ||
          e.getAction() == android.view.MotionEvent.ACTION_UP) {
        float top = getHeight() * 0.06f, bottom = getHeight() * 0.94f;
        setValue(1f - Math.max(0f, Math.min(1f, (e.getY() - top) / (bottom - top))));
        if (listener != null) listener.onChanged(value);
        return true;
      }
      return true;
    }
  }
  private boolean wasPlaying = false;

  private final List<LayerVideoView> layerVideos = new ArrayList<>();
  private final Map<String, Boolean> layerReadyMap = new HashMap<>();

  private ImageView imageLayer;
  private ImageView v1ImageLayer;
  private String activeV1ImageUri = null;
  private final java.util.HashMap<String, Bitmap> v1ImageCache = new java.util.HashMap<String, Bitmap>();
  private PreviewTouchOverlay previewOverlay;
  private TextView textOverlay;

  private String activeImageUri = null;

  private float mainOffX = 0f, mainOffY = 0f, mainScale = 1f;
  private float mainRot = 0f;            // V1 video ka rotation (degree, -180 se 180)
  private boolean mainFlip = false;       // V1 video left-right ulta

  private int lastSeekTarget = -1;
  private long lastSeekTimeMs = 0L;
  private int switchingToClip = -1;

  private float aspect = 16f / 9f;
  private TextView aspectBtn;
  private ImageView playIcon;
  private boolean lastPlaying = false;
  private Uri audioUri;
  private Uri videoUri;
  // Har clip: {start, end, source index, transition id}
  private final ArrayList<Uri> srcUris = new ArrayList<Uri>();
  private final ArrayList<Integer> srcDurs = new ArrayList<Integer>();
  private final java.util.HashMap<Integer, ArrayList<Bitmap>> extraFrames =
      new java.util.HashMap<Integer, ArrayList<Bitmap>>();
  private final java.util.HashMap<Integer, ArrayList<Integer>> extraTimes =
      new java.util.HashMap<Integer, ArrayList<Integer>>();
  private int loadedSrc = 0;
  private boolean switchingSrc = false;
  private int pendingSeekMs = 0;
  private boolean pendingPlay = false;

  private final Project project = new Project();
  private ProjectData restoreData;
  private MediaPlayer musicPlayer;
  private boolean musicReady = false;
  private MediaPlayer voicePlayer;
  private boolean voiceReady = false;
  private Project.Clip voicePlayerClip;
  private int W, H;

  private final ArrayList<int[]> clips = new ArrayList<int[]>();
  private int cur = 0;       // V1 clip under playhead
  private int sel = -1;      // selected V1 clip (yellow handles)
  private Project.Clip selOverlay = null; // selected V2 / Audio / Text / Effect clip

  private int durationMs = 0;
  private int tlTime = 0; // playhead position on timeline (ms)
  private float ppm;      // pixels per millisecond

  private final ArrayList<Bitmap> frames = new ArrayList<Bitmap>();
  private final ArrayList<Integer> frameTimes = new ArrayList<Integer>();
  private final ArrayList<View> allBtns = new ArrayList<View>();
  private TimelineView tv;
  private TextView timeText, endText;

  private final Handler handler = new Handler(Looper.getMainLooper());
  private final Runnable ticker = new Runnable() {
    @Override
    public void run() {
      updateTimeline();
      handler.postDelayed(this, 60);
    }
  };

  @Override
  protected void onCreate(Bundle savedInstanceState) {
    super.onCreate(savedInstanceState);

    project.addTrack("Video Track", Project.TrackType.VIDEO);
    project.addTrack("Overlay Track", Project.TrackType.OVERLAY);
    project.addTrack("Audio Track", Project.TrackType.AUDIO);
    project.addTrack("Text Layer", Project.TrackType.TEXT);
    project.addTrack("Effect Layer", Project.TrackType.EFFECT);

    if (getIntent().getBooleanExtra("restore_saved_project", false)) {
      restoreData = ProjectData.load(this);
      if (restoreData != null && !restoreData.sources.isEmpty()
          && restoreData.sources.get(0) != null && restoreData.sources.get(0).length() > 0) {
        try { videoUri = Uri.parse(restoreData.sources.get(0)); }
        catch (Exception ignored) { restoreData = null; }
      } else {
        restoreData = null;
      }
    }

    setContentView(R.layout.activity_editor);
    overlay = (FrameLayout) findViewById(R.id.overlay);
    overlay.post(new Runnable() {
      public void run() {
        W = overlay.getWidth();
        H = overlay.getHeight();
        build();
      }
    });
  }

  @Override
  protected void onDestroy() {
    super.onDestroy();
    if (musicPlayer != null) {
      musicPlayer.release();
      musicPlayer = null;
    }
    if (voicePlayer != null) {
      voicePlayer.release();
      voicePlayer = null;
    }
    handler.removeCallbacks(ticker);
    micHandler.removeCallbacksAndMessages(null);
    releaseMicRecorder(false);
    if (videoView != null) videoView.release();
  }

  @Override
  protected void onPause() {
    super.onPause();
    if (videoView != null) videoView.pause();
  }

  private void build() {
    ppm = 0.09f * W / 1000f;

    box = new FrameLayout(this);
    place(box, 0.2172f, 0.0052f, 0.6781f, 0.5843f);
    box.setBackgroundColor(0xFF000000);

    canvas = new FrameLayout(this);
    canvas.setBackgroundColor(0xFF000000);
    canvas.setClipChildren(true);
    box.addView(canvas, new FrameLayout.LayoutParams(1, 1, Gravity.CENTER));
    box.addOnLayoutChangeListener(new View.OnLayoutChangeListener() {
      @Override
      public void onLayoutChange(View v, int l, int t, int r, int b,
                   int ol, int ot, int or, int ob) {
        if ((r - l) != (or - ol) || (b - t) != (ob - ot)) applyCanvas();
      }
    });

    videoView = new MainPlayerView(this);
    canvas.addView(videoView, new FrameLayout.LayoutParams(
        FrameLayout.LayoutParams.MATCH_PARENT,
        FrameLayout.LayoutParams.MATCH_PARENT,
        Gravity.CENTER));

    videoView.setListener(new MainPlayerView.Listener() {
      @Override
      public void onFirstReady(long dMs, int vw, int vh) {
        durationMs = (int) dMs;
        if (durationMs <= 0 && videoUri != null) durationMs = (int) getMediaDurationMs(videoUri);
        if (restoreData != null) {
          ProjectData saved = restoreData;
          restoreData = null;
          restoreSavedProject(saved, dMs, vw, vh);
          return;
        }
        if (vw > 0 && vh > 0) setAspect(vh > vw ? 9f / 16f : 16f / 9f);
        clips.clear();
        clips.add(new int[]{0, durationMs, 0, 0});
        srcUris.clear();
        srcDurs.clear();
        srcUris.add(videoUri);
        srcDurs.add(durationMs);
        loadedSrc = 0;
        cur = 0;
        sel = 0;
        selOverlay = null;
        tlTime = 0;
        lastSeekTarget = -1;
        switchingToClip = -1;
        mainOffX = 0f;
        mainOffY = 0f;
        mainScale = 1f;
        mainRot = 0f;
        mainFlip = false;
        playlistKey = clipsSignature();
        v1Muted = false;
        videoView.setVolume(1f);
        applyTransforms();
        tv.invalidate();
      }
    });

    v1ImageLayer = new ImageView(this);
    v1ImageLayer.setScaleType(ImageView.ScaleType.FIT_CENTER);
    v1ImageLayer.setVisibility(View.GONE);
    canvas.addView(v1ImageLayer, new FrameLayout.LayoutParams(
        FrameLayout.LayoutParams.MATCH_PARENT,
        FrameLayout.LayoutParams.MATCH_PARENT,
        Gravity.CENTER));

    imageLayer = new ImageView(this);
    imageLayer.setScaleType(ImageView.ScaleType.FIT_CENTER);
    imageLayer.setVisibility(View.GONE);
    canvas.addView(imageLayer, new FrameLayout.LayoutParams(
        FrameLayout.LayoutParams.MATCH_PARENT,
        FrameLayout.LayoutParams.MATCH_PARENT,
        Gravity.CENTER));

    textOverlay = new TextView(this);
    textOverlay.setTextColor(0xFFFFFFFF);
    textOverlay.setShadowLayer(4f, 0f, 0f, 0xFF000000);
    textOverlay.setGravity(Gravity.CENTER);
    textOverlay.setTypeface(Typeface.DEFAULT_BOLD);
    textOverlay.setTextSize(TypedValue.COMPLEX_UNIT_PX, 0.05f * H);
    textOverlay.setVisibility(View.GONE);
    canvas.addView(textOverlay, new FrameLayout.LayoutParams(
        FrameLayout.LayoutParams.WRAP_CONTENT,
        FrameLayout.LayoutParams.WRAP_CONTENT,
        Gravity.CENTER));

    previewOverlay = new PreviewTouchOverlay(this);
    canvas.addView(previewOverlay, new FrameLayout.LayoutParams(
        FrameLayout.LayoutParams.MATCH_PARENT,
        FrameLayout.LayoutParams.MATCH_PARENT));

    applyCanvas();

    tv = new TimelineView(this);
    overlay.addView(tv, new FrameLayout.LayoutParams(
        FrameLayout.LayoutParams.MATCH_PARENT,
        FrameLayout.LayoutParams.MATCH_PARENT));

    timeText = makeText(0xFFB71C1C, 0xFFFFFFFF, 0.612f, 0.646f);
    roundPill(timeText, 0xFFB71C1C);
    place(timeText, 0.410f, 0.612f, 0.500f, 0.646f);
    timeText.setText(fmt(0));

    endText = makeText(0xFF696C66, 0xFFFFFFFF, 0.604f, 0.638f);
    roundPill(endText, 0xFF696C66);
    place(endText, 0.890f, 0.604f, 0.978f, 0.638f);
    endText.setText(fmt(0));

    playIcon = (ImageView) findViewById(R.id.btnPlay);

    int[] ids = {
        R.id.btnHome, R.id.btnUndo, R.id.btnRedo, R.id.btnKeyframe,
        R.id.btnScreenshot, R.id.btnExpand, R.id.btnTrim, R.id.btnMedia,
        R.id.btnExport, R.id.btnMusic, R.id.btnFx, R.id.btnMic,
        R.id.btnText, R.id.btnPencil, R.id.btnLayer, R.id.btnLayer2,
        R.id.btnPlay
    };
    for (int i = 0; i < ids.length; i++) {
      View v = findViewById(ids[i]);
      if (v != null) allBtns.add(v);
    }

    findViewById(R.id.btnHome).setOnClickListener(new View.OnClickListener() {
      @Override
      public void onClick(View v) { goHome(); }
    });


    aspectBtn = makeText(0xAA000000, 0xFFFFFFFF, 0.01f, 0.06f);
    place(aspectBtn, 0.222f, 0.012f, 0.282f, 0.062f);
    aspectBtn.setText("16:9");
    aspectBtn.setOnClickListener(new View.OnClickListener() {
      @Override
      public void onClick(View v) { setAspect(aspect > 1f ? 9f / 16f : 16f / 9f); }
    });
    delBtn = (ImageView) findViewById(R.id.btnDelete);
    delBtn.setOnClickListener(new View.OnClickListener() {
      @Override
      public void onClick(View v) {
        if (clips.isEmpty()) {
          toast("Select a video from Media first.");
        } else if (selOverlay == null && sel < 0) {
          toast("Select a clip or layer first.");
        } else {
          deleteClip();
        }
      }
    });
    updateDeleteBtn();
    Bitmap[] stripIcons = new Bitmap[ButtonStrip.COUNT];
    stripIcons[0] = android.graphics.BitmapFactory.decodeResource(getResources(), R.drawable.layer_icon);
    stripIcons[1] = android.graphics.BitmapFactory.decodeResource(getResources(), R.drawable.rotate_icon);
    stripIcons[2] = makeOpacityIcon();
    stripIcons[3] = makeDuplicateIcon();
    stripIcons[4] = android.graphics.BitmapFactory.decodeResource(getResources(), R.drawable.speaker_icon);
    leftToolStrip = new ButtonStrip(this, new ButtonStrip.Listener() {
      @Override
      public void onButton(int index) {
        onStripButton(index);
      }
    }, stripIcons);
    leftToolStrip.setButtonVisible(2, false);
    leftToolStrip.setButtonVisible(3, false);
    leftToolStrip.setButtonVisible(4, true);
    updateVolumeToolState();
    place(leftToolStrip, 0.1495f, 0.052f, 0.2055f, 0.602f);
    findViewById(R.id.btnUndo).setOnClickListener(new View.OnClickListener() {
      @Override
      public void onClick(View v) { undo(); }
    });
    findViewById(R.id.btnRedo).setOnClickListener(new View.OnClickListener() {
      @Override
      public void onClick(View v) { redo(); }
    });
    msg(R.id.btnKeyframe, "Key frame");
    msg(R.id.btnScreenshot, "Screenshot");
    findViewById(R.id.btnExport).setOnClickListener(new View.OnClickListener() {
      @Override
      public void onClick(View v) {
        if (clips.isEmpty()) {
          toast("Select a video from Media first.");
          return;
        }
        saveProject();
        Intent i = new Intent(MainActivity.this, ExportActivity.class);
        i.putExtra("durationMs", (long) totalMs());
        i.putExtra("aspect", aspect);
        startActivity(i);
      }
    });
    buildMicRecorderPanel();
    buildVolumePopup();
    findViewById(R.id.btnMic).setOnClickListener(new View.OnClickListener() {
      @Override public void onClick(View v) {
        if (clips == null || clips.isEmpty()) {
          toast("Add a video to V1 first.");
          return;
        }
        setMicPanelVisible(true);
        refreshMicPanel();
      }
    });
    msg(R.id.btnPencil, "Pencil");

    findViewById(R.id.btnExpand).setOnClickListener(new View.OnClickListener() {
      @Override
      public void onClick(View v) { toggleExpand(true); }
    });
    stripBtn(R.id.btnTrimLeft, new Runnable() {
      public void run() { trimStart(); }
    });
    stripBtn(R.id.btnTrimRight, new Runnable() {
      public void run() { trimEnd(); }
    });
    stripBtn(R.id.btnSplit, new Runnable() {
      public void run() { splitClip(); }
    });
    stripBtn(R.id.btnFreeze, new Runnable() {
      public void run() { freezeFrame(); }
    });
    trimPlateBackground = findViewById(R.id.trimPlateBackground);
    trimLeftButton = findViewById(R.id.btnTrimLeft);
    trimRightButton = findViewById(R.id.btnTrimRight);
    splitButton = findViewById(R.id.btnSplit);
    freezeButton = findViewById(R.id.btnFreeze);
    setTrimPlateVisible(false);
    trimIdleButton = new ImageView(this);
    trimIdleButton.setScaleType(ImageView.ScaleType.FIT_CENTER);
    trimIdleButton.setImageResource(R.drawable.trim_scissors_off);
    place(trimIdleButton, 0.0900f, 0.1690f, 0.1290f, 0.2500f);
    trimIdleButton.setVisibility(View.VISIBLE);
    trimIdleButton.setClickable(false);

    trimModeButton = new ImageView(this);
    trimModeButton.setScaleType(ImageView.ScaleType.FIT_CENTER);
    trimModeButton.setImageResource(R.drawable.trim_scissors_on);
    place(trimModeButton, 0.0900f, 0.1690f, 0.1290f, 0.2500f);
    trimModeButton.setVisibility(View.GONE);
    trimModeButton.setOnClickListener(new View.OnClickListener() {
      @Override public void onClick(View v) {
        if (!hasTimelineSelection()) return;
        setTrimPlateVisible(!trimPlateOpen);
      }
    });
    findViewById(R.id.btnMedia).setOnClickListener(new View.OnClickListener() {
      @Override
      public void onClick(View v) { pickFile("video/*", PICK_VIDEO); }
    });
    findViewById(R.id.btnMusic).setOnClickListener(new View.OnClickListener() {
      @Override
      public void onClick(View v) { pickFile("audio/*", PICK_AUDIO); }
    });
    findViewById(R.id.btnFx).setOnClickListener(new View.OnClickListener() {
      @Override
      public void onClick(View v) { showEffectDialog(); }
    });
    findViewById(R.id.btnText).setOnClickListener(new View.OnClickListener() {
      @Override
      public void onClick(View v) { showTextDialog(); }
    });

    View.OnClickListener layerClick = new View.OnClickListener() {
      @Override
      public void onClick(View v) {
        openLayerPopup();
      }
    };
    findViewById(R.id.btnLayer).setOnClickListener(layerClick);
    findViewById(R.id.btnLayer2).setOnClickListener(layerClick);

    findViewById(R.id.btnPlay).setOnClickListener(new View.OnClickListener() {
      @Override
      public void onClick(View v) { togglePlay(); }
    });

    handler.post(ticker);
    if (restoreData != null && videoUri != null) {
      if (isImageSource(videoUri)) {
        ProjectData saved = restoreData;
        restoreData = null;
        restoreSavedProject(saved, 10000L, 0, 0);
      } else {
        videoView.loadSingle(videoUri);
      }
    }
  }

  private void restoreSavedProject(ProjectData saved, long firstDurationMs, int vw, int vh) {
    try {
      srcUris.clear();
      srcDurs.clear();
      clips.clear();
      for (String source : saved.sources) {
        if (source == null || source.trim().isEmpty()) continue;
        Uri uri = Uri.parse(source);
        srcUris.add(uri);
        srcDurs.add(isImageSource(uri) ? 10000 : (int) getMediaDurationMs(uri));
      }
      if (srcUris.isEmpty()) throw new IllegalStateException("No video source");
      videoUri = srcUris.get(0);
      if (srcDurs.get(0) <= 0) srcDurs.set(0, (int) firstDurationMs);

      for (ProjectData.VClip c : saved.clips) {
        if (c.srcIndex < 0 || c.srcIndex >= srcUris.size()) continue;
        if (c.srcEndMs <= c.srcStartMs) continue;
        clips.add(new int[]{c.srcStartMs, c.srcEndMs, c.srcIndex, c.transition, c.isImage ? 1 : 0});
      }
      if (clips.isEmpty()) {
        int d = srcDurs.get(0) > 0 ? srcDurs.get(0) : (int) firstDurationMs;
        clips.add(new int[]{0, d, 0, 0});
      }

      for (Project.Track track : project.tracks) track.clips.clear();
      for (ProjectData.Layer layer : saved.layers) {
        try {
          Project.TrackType type = Project.TrackType.valueOf(layer.type);
          if (type == Project.TrackType.VIDEO) continue;
          Project.Track track = project.getTrack(type);
          if (track == null) continue;
          Project.Clip clip = new Project.Clip(layer.name, layer.uri, layer.startMs, layer.durationMs);
          clip.text = layer.text;
          clip.effectName = layer.effectName;
          clip.trimInMs = layer.trimInMs;
          clip.sourceDurMs = layer.sourceDurMs;
          clip.seq = layer.seq;
          clip.lane = layer.lane;
          clip.isImage = layer.isImage;
          clip.offX = layer.offX;
          clip.offY = layer.offY;
          clip.scale = layer.scale;
          clip.rotation = layer.rotation;
          clip.alpha = layer.alpha;
          clip.volume = layer.volume;
          track.addClip(clip);
        } catch (Exception ignored) { }
      }

      aspect = saved.aspect > 0f ? saved.aspect : 16f / 9f;
      if (aspectBtn != null) aspectBtn.setText(aspect > 1f ? "16:9" : "9:16");
      mainOffX = saved.mainOffX;
      mainOffY = saved.mainOffY;
      mainScale = saved.mainScale;
      mainRot = saved.mainRot;
      mainFlip = saved.mainFlipH;
      v1Muted = saved.v1Muted;
      v1Volume = saved.v1Volume;
      durationMs = srcDurs.get(0) > 0 ? srcDurs.get(0) : (int) firstDurationMs;
      cur = 0;
      sel = clips.isEmpty() ? -1 : 0;
      selOverlay = null;
      tlTime = (int) Math.max(0L, Math.min(saved.playheadMs, totalMs()));
      loadedSrc = 0;
      switchingSrc = false;
      switchingToClip = -1;
      lastSeekTarget = -1;
      playlistKey = "";
      videoView.setClips(clips, srcUris, 0, 0);
      playlistKey = clipsSignature();
      setTimeline(tlTime);
      videoView.setVolume(v1Muted ? 0f : v1Volume);
      setAspect(aspect);
      for (int i = 0; i < srcUris.size(); i++) loadThumbs(srcUris.get(i), i);
      applyTransforms();
      updateOverlays();
      updateDeleteBtn();
      if (tv != null) tv.invalidate();
      toast("Saved project opened.");
    } catch (Exception e) {
      toast("Could not load project. Check video permissions.");
    }
  }

  private View getActivePreviewTarget() {
    if (selOverlay != null) {
      Project.TrackType st = findTrackOf(selOverlay);
      if (st == Project.TrackType.OVERLAY) {
        if (selOverlay.isImage && imageLayer != null && imageLayer.getVisibility() == View.VISIBLE) {
          return imageLayer;
        }
        if (!selOverlay.isImage) {
          for (LayerVideoView vv : layerVideos) {
            if (tagOf(selOverlay).equals(vv.getTag()) && vv.getVisibility() == View.VISIBLE) {
              return vv;
            }
          }
        }
      } else if (st == Project.TrackType.TEXT && textOverlay != null && textOverlay.getVisibility() == View.VISIBLE) {
        return textOverlay;
      }
    }
    if (!clips.isEmpty() && videoView != null) {
      return videoView;
    }
    return null;
  }

  private void applyTransforms() {
    if (videoView != null) {
      videoView.setTranslationX(mainOffX);
      videoView.setTranslationY(mainOffY);
      videoView.setRotation(mainRot);
      videoView.setScaleX(mainScale * (mainFlip ? -1f : 1f));
      videoView.setScaleY(mainScale);
    }

    for (Project.Track track : project.tracks) {
      if (track.type == Project.TrackType.OVERLAY) {
        for (Project.Clip k : track.clips) {
          if (tlTime >= k.startMs && tlTime < k.endMs()) {
            if (k.isImage && imageLayer != null) {
              imageLayer.setTranslationX(k.offX);
              imageLayer.setTranslationY(k.offY);
              imageLayer.setScaleX(k.scale);
              imageLayer.setScaleY(k.scale);
              imageLayer.setRotation(k.rotation);
              imageLayer.setAlpha(k.alpha);
            } else if (!k.isImage) {
              for (LayerVideoView vv : layerVideos) {
                if (tagOf(k).equals(vv.getTag())) {
                  vv.setTranslationX(k.offX);
                  vv.setTranslationY(k.offY);
                  vv.setScaleX(k.scale);
                  vv.setScaleY(k.scale);
                  vv.setRotation(k.rotation);
                  vv.setAlpha(k.alpha);
                  break;
                }
              }
            }
          }
        }
      }
    }

    Project.Track tt = project.getTrack(Project.TrackType.TEXT);
    if (tt != null && textOverlay != null) {
      for (Project.Clip k : tt.clips) {
        if (tlTime >= k.startMs && tlTime < k.endMs()) {
          textOverlay.setTranslationX(k.offX);
          textOverlay.setTranslationY(k.offY);
          textOverlay.setScaleX(k.scale);
          textOverlay.setScaleY(k.scale);
          textOverlay.setRotation(k.rotation);
          textOverlay.setAlpha(k.alpha);
        }
      }
    }

    if (previewOverlay != null) previewOverlay.invalidate();
  }

  private void saveTransformForTarget(View target, float ox, float oy, float sc) {
    if (sc < 0.25f) sc = 0.25f;
    if (sc > 3.5f) sc = 3.5f;

    if (target == videoView) {
      mainOffX = ox;
      mainOffY = oy;
      mainScale = sc;
    } else if (selOverlay != null) {
      selOverlay.offX = ox;
      selOverlay.offY = oy;
      selOverlay.scale = sc;
    }
    applyTransforms();
  }

  private class PreviewTouchOverlay extends View {
    private final Paint boxPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint handlePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint iconPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF targetBounds = new RectF();
    private final ScaleGestureDetector scaleDetector;

    private float lastX, lastY;
    private float startDist = 1f, startScale = 1f;
    private int touchMode = 0; // 0 none, 1 drag, 2 resize

    PreviewTouchOverlay(Context c) {
      super(c);
      boxPaint.setStyle(Paint.Style.STROKE);
      boxPaint.setStrokeWidth(3f);
      boxPaint.setColor(0xFFFF3D00);

      handlePaint.setStyle(Paint.Style.FILL);
      handlePaint.setColor(0xFFFFFFFF);

      iconPaint.setStyle(Paint.Style.STROKE);
      iconPaint.setStrokeWidth(3f);
      iconPaint.setColor(0xFFFF3D00);

      scaleDetector = new ScaleGestureDetector(c,
          new ScaleGestureDetector.SimpleOnScaleGestureListener() {
            @Override
            public boolean onScale(ScaleGestureDetector d) {
              View target = getActivePreviewTarget();
              if (target == null) return false;
              float curScale = (target == videoView) ? mainScale :
                  (selOverlay != null ? selOverlay.scale : 1f);
              float curOx = (target == videoView) ? mainOffX :
                  (selOverlay != null ? selOverlay.offX : 0f);
              float curOy = (target == videoView) ? mainOffY :
                  (selOverlay != null ? selOverlay.offY : 0f);
              saveTransformForTarget(target, curOx, curOy, curScale * d.getScaleFactor());
              return true;
            }
          });
    }

    private boolean computeTargetRect(View target, RectF out) {
      if (target == null || target.getVisibility() != View.VISIBLE) return false;
      float w = target.getWidth() * Math.abs(target.getScaleX());
      float h = target.getHeight() * Math.abs(target.getScaleY());
      if (w <= 0 || h <= 0) return false;
      double rad = Math.toRadians(target.getRotation());
      float bw = (float) (Math.abs(w * Math.cos(rad)) + Math.abs(h * Math.sin(rad)));
      float bh = (float) (Math.abs(w * Math.sin(rad)) + Math.abs(h * Math.cos(rad)));
      float cx = target.getLeft() + target.getWidth() / 2f + target.getTranslationX();
      float cy = target.getTop() + target.getHeight() / 2f + target.getTranslationY();
      out.set(cx - bw / 2f, cy - bh / 2f, cx + bw / 2f, cy + bh / 2f);
      return true;
    }

    @Override
    protected void onDraw(Canvas c) {
      View target = getActivePreviewTarget();
      boolean showBox = (selOverlay != null && target != null && target != videoView)
          || (target == videoView && (Math.abs(mainOffX) > 2f || Math.abs(mainOffY) > 2f || Math.abs(mainScale - 1f) > 0.02f));
      if (!showBox) return;
      if (!computeTargetRect(target, targetBounds)) return;

      float l = Math.max(4f, targetBounds.left);
      float t = Math.max(4f, targetBounds.top);
      float r = Math.min(getWidth() - 4f, targetBounds.right);
      float b = Math.min(getHeight() - 4f, targetBounds.bottom);

      c.drawRect(l, t, r, b, boxPaint);

      float hr = 18f;
      c.drawCircle(r, b, hr, handlePaint);
      c.drawCircle(r, b, hr, boxPaint);
      c.drawLine(r - 7f, b - 7f, r + 7f, b + 7f, iconPaint);

      c.drawCircle(l, t, hr, handlePaint);
      c.drawCircle(l, t, hr, boxPaint);
      c.drawLine(l - 6f, t - 6f, l + 6f, t + 6f, iconPaint);
      c.drawLine(l + 6f, t - 6f, l - 6f, t + 6f, iconPaint);
    }

    @Override
    public boolean onTouchEvent(MotionEvent e) {
      if (clips.isEmpty()) return false;
      scaleDetector.onTouchEvent(e);
      if (scaleDetector.isInProgress()) {
        touchMode = 0;
        return true;
      }

      View target = getActivePreviewTarget();
      if (target == null) return false;

      float x = e.getX();
      float y = e.getY();
      int action = e.getActionMasked();

      if (action == MotionEvent.ACTION_DOWN) {
        lastX = x;
        lastY = y;
        touchMode = 1;

        if (computeTargetRect(target, targetBounds)) {
          float l = Math.max(4f, targetBounds.left);
          float t = Math.max(4f, targetBounds.top);
          float r = Math.min(getWidth() - 4f, targetBounds.right);
          float b = Math.min(getHeight() - 4f, targetBounds.bottom);

          if (Math.hypot(x - l, y - t) < 38f) {
            saveTransformForTarget(target, 0f, 0f, 1f);
            toast("Position and size reset.");
            touchMode = 0;
            return true;
          }

          if (Math.hypot(x - r, y - b) < 42f) {
            touchMode = 2;
            float cx = targetBounds.centerX();
            float cy = targetBounds.centerY();
            startDist = Math.max(20f, (float) Math.hypot(x - cx, y - cy));
            startScale = (target == videoView) ? mainScale :
                (selOverlay != null ? selOverlay.scale : 1f);
            return true;
          }

          if (target == videoView) {
            Project.Clip tapped = hitTestVisibleLayerAt(x, y);
            if (tapped != null) {
              sel = -1;
              selOverlay = tapped;
              if (tv != null) tv.invalidate();
              invalidate();
              return true;
            }
          }
        }
        return true;

      } else if (action == MotionEvent.ACTION_MOVE) {
        if (e.getPointerCount() > 1) return true;
        float curOx = (target == videoView) ? mainOffX :
            (selOverlay != null ? selOverlay.offX : 0f);
        float curOy = (target == videoView) ? mainOffY :
            (selOverlay != null ? selOverlay.offY : 0f);
        float curSc = (target == videoView) ? mainScale :
            (selOverlay != null ? selOverlay.scale : 1f);

        if (touchMode == 1) {
          float dx = x - lastX;
          float dy = y - lastY;
          lastX = x;
          lastY = y;
          saveTransformForTarget(target, curOx + dx, curOy + dy, curSc);
        } else if (touchMode == 2 && computeTargetRect(target, targetBounds)) {
          float cx = targetBounds.centerX();
          float cy = targetBounds.centerY();
          float dist = Math.max(20f, (float) Math.hypot(x - cx, y - cy));
          float newScale = startScale * (dist / startDist);
          saveTransformForTarget(target, curOx, curOy, newScale);
        }
        return true;

      } else if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) {
        touchMode = 0;
        invalidate();
        return true;
      }
      return true;
    }

    private Project.Clip hitTestVisibleLayerAt(float x, float y) {
      RectF r = new RectF();
      for (Project.Track track : project.tracks) {
        if (track.type == Project.TrackType.OVERLAY) {
          for (int i = track.clips.size() - 1; i >= 0; i--) {
            Project.Clip k = track.clips.get(i);
            if (tlTime >= k.startMs && tlTime < k.endMs()) {
              if (k.isImage) {
                if (computeTargetRect(imageLayer, r) && r.contains(x, y)) return k;
              } else {
                for (LayerVideoView vv : layerVideos) {
                  if (tagOf(k).equals(vv.getTag()) && computeTargetRect(vv, r) && r.contains(x, y)) return k;
                }
              }
            }
          }
        } else if (track.type == Project.TrackType.TEXT) {
          for (int i = track.clips.size() - 1; i >= 0; i--) {
            Project.Clip k = track.clips.get(i);
            if (tlTime >= k.startMs && tlTime < k.endMs()) {
              if (computeTargetRect(textOverlay, r) && r.contains(x, y)) return k;
            }
          }
        }
      }
      return null;
    }
  }

  private void toggleExpand(final boolean e) {
    handler.post(new Runnable() {
      @Override
      public void run() {
        if (e == tv.expanded) return;
        tv.expanded = e;
        tv.scrollY = 0;

        FrameLayout.LayoutParams lp = (FrameLayout.LayoutParams) box.getLayoutParams();
        lp.height = (int) ((e ? 0.42f : 0.5791f) * H);
        box.setLayoutParams(lp);

        int[] o = new int[2];
        overlay.getLocationInWindow(o);
        for (View v : allBtns) {
          if (v == null) continue;
          int[] loc = new int[2];
          v.getLocationInWindow(loc);
          float bottom = loc[1] - o[1] + v.getHeight();
          if (bottom > 0.42f * H) {
            v.setVisibility(e ? View.INVISIBLE : View.VISIBLE);
          }
        }

        if (e) {
          tv.bringToFront();
        } else {
          overlay.removeView(tv);
          overlay.addView(tv, 1, new FrameLayout.LayoutParams(
              FrameLayout.LayoutParams.MATCH_PARENT,
              FrameLayout.LayoutParams.MATCH_PARENT));
        }
        tv.invalidate();
      }
    });
  }

  private class TimelineView extends View {
    private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Rect src = new Rect();
    private final RectF dst = new RectF();
    private final RectF badgeRect = new RectF();
    private final Path phHead = new Path();
    private final ScaleGestureDetector sgd;

    private float downX, lastX, downY, lastY;
    private boolean moved;
    private int mode;
    private boolean holdArmed = false;
    private final Runnable holdRun = new Runnable() {
      @Override
      public void run() {
        if (mode == 6) {
          holdArmed = true;
          performHapticFeedback(android.view.HapticFeedbackConstants.LONG_PRESS);
          toast("You can now move the layer.");
          invalidate();
        }
      }
    };
    boolean expanded = false;
    float scrollY = 0;
    float rowScale = 1f;

    TimelineView(Context c) {
      super(c);
      sgd = new ScaleGestureDetector(c,
          new ScaleGestureDetector.SimpleOnScaleGestureListener() {
            @Override
            public boolean onScale(ScaleGestureDetector d) {
              if (expanded && d.getCurrentSpanY() > d.getCurrentSpanX() * 1.3f) {
                rowScale *= d.getScaleFactor();
                if (rowScale < 0.6f) rowScale = 0.6f;
                if (rowScale > 2.2f) rowScale = 2.2f;
                clampScroll();
              } else {
                ppm *= d.getScaleFactor();
                // zoom out itna ki poora project screen me aa jaye (pehle sirf ~100 sec tak jaata tha)
                float fit = 0.85f * W / Math.max(3000, totalMs());
                float mn = Math.min(0.01f * W / 1000f, fit);
                if (mn < 0.0003f * W / 1000f) mn = 0.0003f * W / 1000f;
                float mx = 0.5f * W / 1000f;
                if (ppm < mn) ppm = mn;
                if (ppm > mx) ppm = mx;
              }
              invalidate();
              return true;
            }
          });
    }

    private float panelTop() { return 0.42f * H; }
    private float toolbarB() { return 0.50f * H; }
    private float rulerTopPx() { return expanded ? toolbarB() : TOP * H; }
    private float rulerBotPx() { return expanded ? 0.56f * H : RULER_B * H; }
    private float tracksTopPx() { return expanded ? 0.56f * H : 0.705f * H; }
    private int rowCount() { return 1 + rowsNow().size(); }

    private float lowRowH() { return (A1_B - A1_T) * H; }   // collapsed: layer row ki height

    // collapsed me neeche ki rows upar scroll hone par V1 thoda chota hota hai
    private float shrinkK() {
      if (expanded) return 0f;
      float step = lowRowH() + 0.01f * H;
      return Math.max(0f, Math.min(1f, scrollY / step));
    }

    private float rowHPx() {
      return expanded ? 0.12f * H * rowScale : (V1_B - V1_T) * H;
    }

    private float rowH(int i) {
      return rowHPx() * ((expanded && i == 0) ? 1.5f : 1f);
    }

    private float rowTopPx(int i) {
      if (!expanded) {
        if (i == 0) return V1_T * H;
        float vpTop = rowBotPx(0) + 0.01f * H;
        return vpTop + (i - 1) * (lowRowH() + 0.01f * H) - scrollY;
      }
      if (i == 0) return 0.56f * H + 0.01f * H;
      float y = 0.56f * H + 0.01f * H - scrollY;
      for (int k = 0; k < i; k++) y += rowH(k) + 0.01f * H;
      return y;
    }

    private float rowBotPx(int i) {
      if (!expanded) {
        if (i == 0) return (V1_B - 0.05f * shrinkK()) * H;
        return rowTopPx(i) + lowRowH();
      }
      return rowTopPx(i) + rowH(i);
    }

    private void clampScroll() {
      if (!expanded) {
        float step = lowRowH() + 0.01f * H;
        int n = rowsNow().size();
        float base = V1_B * H + 0.01f * H + (n - 1) * step + lowRowH() - T1_B * H;
        float s0 = base / (1f + 0.05f * H / step);
        float mx = (s0 <= step) ? s0 : (base - 0.05f * H);
        if (mx < 0) mx = 0;
        if (scrollY > mx) scrollY = mx;
        if (scrollY < 0) scrollY = 0;
        return;
      }
      float tot = 0.01f * H;
      for (int k = 0; k < rowCount(); k++) tot += rowH(k) + 0.01f * H;
      float mx = tot - (H - 0.56f * H);
      if (mx < 0) mx = 0;
      if (scrollY > mx) scrollY = mx;
      if (scrollY < 0) scrollY = 0;
    }

    private int rowBgOf(RowInfo r, int i) {
      if (i == 0) return 0xFF23272F;
      if (r == null || r.type == null) return 0xFF1B1F26;
      if (r.type == Project.TrackType.OVERLAY) return 0xFF20242B;
      if (r.type == Project.TrackType.AUDIO) return 0xFF1E232A;
      if (r.type == Project.TrackType.TEXT) return 0xFF1E2128;
      return 0xFF1B1E24;
    }

    private int badgeColorOf(RowInfo r, int i) {
      if (i == 0) return 0xFF00ACC1;
      if (r == null || r.type == null) return 0xFF455A64;
      if (r.type == Project.TrackType.OVERLAY) return 0xFF00897B;
      if (r.type == Project.TrackType.AUDIO) return 0xFFD81B60;
      if (r.type == Project.TrackType.TEXT) return 0xFF7CB342;
      return 0xFF8E24AA;
    }

    private RectF spkRect() {
      float sz = 0.020f * W;
      float l = VX0 * W + 0.006f * W;
      float b = rowBotPx(0) - 0.012f * H;
      return new RectF(l, b - sz, l + sz, b);
    }

    private void drawRowLabel(Canvas c, float vx0, int i, RowInfo ri) {
      float top = rowTopPx(i), bot = rowBotPx(i);
      if (bot < tracksTopPx() || top > H) return;
      String nm = (i == 0) ? "V1" : ri.name;
      if (nm == null || nm.length() == 0) return;
      p.setStyle(Paint.Style.FILL);
      p.setTypeface(Typeface.DEFAULT_BOLD);
      p.setTextSize(0.022f * H);
      float tw = p.measureText(nm);
      float bh = Math.min(0.032f * H, (bot - top) * 0.45f);
      badgeRect.set(vx0 + 0.004f * W, top + 0.006f * H,
          vx0 + 0.016f * W + tw, top + 0.006f * H + bh);
      p.setColor(badgeColorOf(ri, i));
      c.drawRoundRect(badgeRect, 0.006f * H, 0.006f * H, p);
      p.setColor(0xFFFFFFFF);
      c.drawText(nm, vx0 + 0.010f * W, top + 0.006f * H + bh * 0.76f, p);
      p.setTypeface(Typeface.DEFAULT);
    }

    // V1 me: do clips ke beech transition "+" aur aakhir me peela "+" (nayi video)
    private void drawPlusBox(Canvas c, float cx, float cy, float s, int bg, int plus) {
      p.setStyle(Paint.Style.FILL);
      p.setColor(bg);
      badgeRect.set(cx - s / 2f, cy - s / 2f, cx + s / 2f, cy + s / 2f);
      c.drawRoundRect(badgeRect, s * 0.15f, s * 0.15f, p);
      p.setColor(plus);
      float th = s * 0.16f;
      float arm = s * 0.28f;
      c.drawRect(cx - arm, cy - th / 2f, cx + arm, cy + th / 2f, p);
      c.drawRect(cx - th / 2f, cy - arm, cx + th / 2f, cy + arm, p);
    }

    private void drawV1Plus(Canvas c, float t, float b) {
      if (clips.isEmpty()) return;
      float s = Math.min(0.036f * W, (b - t) * 0.5f);
      float cy = (t + b) / 2f;
      float vxl = VX0 * W;
      int start = 0;
      for (int i = 0; i < clips.size(); i++) {
        int[] cl = clips.get(i);
        start += cl[1] - cl[0];
        float x = tx(start);
        if (i < clips.size() - 1) {
          if (x < vxl || x > W) continue;
          drawPlusBox(c, x, cy, s, 0xFFEEEEEE, transOf(cl) != 0 ? 0xFF2E7D32 : 0xFFE91E63);
        } else {
          float px = x + s * 0.8f;
          if (px < vxl || px > W) continue;
          drawPlusBox(c, px, cy, s, 0xFFBDBDBD, 0xFFFFC107);
        }
      }
    }

    // -1 = kuch nahi, -2 = peela plus, 0.. = us clip ke baad ka transition plus
    private int plusHit(float x, float y) {
      if (clips.isEmpty()) return -1;
      float t = rowTopPx(0), b = rowBotPx(0);
      if (y < t - 0.01f * H || y > b + 0.01f * H) return -1;
      float s = Math.min(0.036f * W, (b - t) * 0.5f);
      int start = 0;
      for (int i = 0; i < clips.size(); i++) {
        int[] cl = clips.get(i);
        start += cl[1] - cl[0];
        float cx = (i < clips.size() - 1) ? tx(start) : tx(start) + s * 0.8f;
        if (Math.abs(x - cx) <= s * 0.65f) return (i < clips.size() - 1) ? i : -2;
      }
      return -1;
    }

    @Override
    protected void onDraw(Canvas c) {
      if (W == 0 || H == 0) return;
      float phx = PH * W;
      float vx0 = VX0 * W;

      if (expanded) {
        p.setStyle(Paint.Style.FILL);
        p.setColor(0xFF181A1F);
        c.drawRect(0, panelTop(), W, H, p);

        p.setColor(0xFF101216);
        c.drawRect(0, panelTop(), W, toolbarB(), p);

        p.setColor(0xFFFFFFFF);
        p.setTextSize(0.045f * H);
        String playGlyph = videoView.isPlaying() ? "II" : "▶";
        float playWidth = p.measureText(playGlyph);
        c.drawText(playGlyph, 0.94f * W - playWidth / 2f,
            toolbarB() - 0.020f * H, p);

        p.setTextSize(0.036f * H);
        String counter = fmt(tlTime) + " / " + fmt(totalMs());
        float counterWidth = p.measureText(counter);
        c.drawText(counter, PH * W - counterWidth / 2f,
            toolbarB() - 0.022f * H, p);

        if (selOverlay != null) {
          p.setColor(0xFFD32F2F);
          badgeRect.set(0.76f * W, panelTop() + 0.012f * H,
              0.88f * W, toolbarB() - 0.012f * H);
          c.drawRoundRect(badgeRect, 0.01f * H, 0.01f * H, p);
          p.setColor(0xFFFFFFFF);
          p.setTextSize(0.030f * H);
          c.drawText("Delete", 0.785f * W, toolbarB() - 0.024f * H, p);
        }

        p.setColor(0xFFFFFFFF);
        p.setTextSize(0.045f * H);
        String collapseGlyph = "▼";
        float collapseWidth = p.measureText(collapseGlyph);
        c.drawText(collapseGlyph, 0.02f * W - collapseWidth / 2f,
            toolbarB() - 0.020f * H, p);
      }

      float rl = expanded ? 0 : vx0;
      c.save();
      c.clipRect(rl, rulerTopPx(), W, rulerBotPx());
      p.setStyle(Paint.Style.FILL);
      p.setColor(expanded ? 0xFF252A34 : 0xFF1B1D22);
      c.drawRect(rl, rulerTopPx(), W, rulerBotPx(), p);

      long left = (long) (tlTime - phx / ppm);
      long right = (long) (tlTime + (W - phx) / ppm);
      long step = pickStep();
      long subStep = Math.max(250L, step / 4L);
      long t0 = Math.max(0L, (left / subStep) * subStep);

      p.setStrokeWidth(0.0015f * W);
      for (long t = t0; t <= right; t += subStep) {
        float x = tx(t);
        boolean major = (t % step == 0);
        float tickH = major ? 0.024f * H : 0.012f * H;
        p.setColor(major ? 0xFFFFFFFF : 0x66FFFFFF);
        c.drawLine(x, rulerBotPx() - tickH, x, rulerBotPx(), p);
      }

      p.setColor(0xFFE0E0E0);
      p.setTextSize(0.026f * H);
      long tMajor0 = Math.max(0L, (left / step) * step);
      for (long t = tMajor0; t <= right; t += step) {
        float x = tx(t);
        c.drawText(fmtShort(t), x + 0.004f * W, rulerTopPx() + 0.030f * H, p);
      }
      c.restore();

      c.save();
      c.clipRect(vx0, tracksTopPx(), W, H);

      final ArrayList<RowInfo> rowsD = rowsNow();
      final int rc = 1 + rowsD.size();
      for (int i = 0; i < rc; i++) {
        float top = rowTopPx(i);
        float bot = rowBotPx(i);
        if (bot < tracksTopPx() || top > H) continue;
        p.setStyle(Paint.Style.FILL);
        p.setColor(rowBgOf(i == 0 ? null : rowsD.get(i - 1), i));
        c.drawRect(vx0, top, W, bot, p);
        p.setColor(0xFF121418);
        c.drawLine(vx0, bot - 1, W, bot - 1, p);
      }

      float rowT = rowTopPx(0), rowB = rowBotPx(0);
      int start = 0;
      for (int i = 0; i < clips.size(); i++) {
        int[] cl = clips.get(i);
        int len = cl[1] - cl[0];
        float x0 = tx(start);
        float x1 = tx(start + len);
        if (x1 > vx0 && x0 < W) drawClip(c, cl, x0, x1, rowT, rowB);
        start += len;
      }

      drawBars(c, Project.TrackType.OVERLAY, 0xFF00897B);
      drawBars(c, Project.TrackType.AUDIO, 0xFFC2185B);
      drawBars(c, Project.TrackType.TEXT, 0xFF558B2F);
      drawBars(c, Project.TrackType.EFFECT, 0xFF7B1FA2);

      drawV1Plus(c, rowT, rowB);
      for (int i = 0; i < rc; i++) drawRowLabel(c, vx0, i, i == 0 ? null : rowsD.get(i - 1));

      if (sel >= 0 && sel < clips.size()) {
        float[] xs = clipX(sel);
        drawSelectionHandles(c, xs[0], rowT, xs[1], rowB);
      }

      if (selOverlay != null) {
        Project.TrackType st = findTrackOf(selOverlay);
        int r = rowOfClip(selOverlay);
        if (r >= 0) {
          float rt = rowTopPx(r), rb = rowBotPx(r);
          float pad = 0.08f * (rb - rt);
          drawSelectionHandles(c, tx(selOverlay.startMs), rt + pad,
              tx(selOverlay.endMs()), rb - pad);
        }
      }

      if (scrollY > 0.5f) {
        float pt0 = rowTopPx(0), pb0 = rowBotPx(0);
        p.setStyle(Paint.Style.FILL);
        p.setColor(expanded ? 0xFF181A1F : 0xFF000000);
        c.drawRect(vx0, tracksTopPx(), W, pt0, p);
        p.setColor(0xFF23272F);
        c.drawRect(vx0, pt0, W, pb0, p);
        int st0 = 0;
        for (int i = 0; i < clips.size(); i++) {
          int[] cl = clips.get(i);
          int len = cl[1] - cl[0];
          float x0 = tx(st0);
          float x1 = tx(st0 + len);
          if (x1 > vx0 && x0 < W) drawClip(c, cl, x0, x1, pt0, pb0);
          st0 += len;
        }
        drawV1Plus(c, pt0, pb0);
        if (sel >= 0 && sel < clips.size()) {
          float[] xs0 = clipX(sel);
          drawSelectionHandles(c, xs0[0], pt0, xs0[1], pb0);
        }
        drawRowLabel(c, vx0, 0, null);
      }

      if (!clips.isEmpty()) {
        // Reflect the selected clip's mute state; each layer keeps its own volume.
        Bitmap sb = speakerBitmap(currentSelectedVolume() <= 0.001f);
        if (sb != null) {
          RectF sr = spkRect();
          boolean layerSelected = selOverlay != null || sel >= 0;
          p.setStyle(Paint.Style.FILL);
          p.setColor(layerSelected ? 0xAA20242B : 0xCC111111);
          c.drawCircle(sr.centerX(), sr.centerY(), sr.width() * 0.78f, p);
          Paint speakerPaint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
          // Dark/inactive until a timeline clip or layer is selected.
          speakerPaint.setAlpha(layerSelected ? 255 : 105);
          c.drawBitmap(sb, null, sr, speakerPaint);
        }
      }

      c.restore();

      p.setStyle(Paint.Style.FILL);
      p.setColor(0xFFE53935);
      float pt = expanded ? toolbarB() : 0.653f * H;
      c.drawRect(phx - 0.0016f * W, pt, phx + 0.0016f * W, H, p);

      float capW = 0.011f * W;
      float capH = 0.016f * H;
      phHead.reset();
      phHead.moveTo(phx - capW, pt);
      phHead.lineTo(phx + capW, pt);
      phHead.lineTo(phx + capW, pt + capH * 0.6f);
      phHead.lineTo(phx, pt + capH);
      phHead.lineTo(phx - capW, pt + capH * 0.6f);
      phHead.close();
      c.drawPath(phHead, p);
    }

    private void drawSelectionHandles(Canvas c, float x0, float t, float x1, float b) {
      p.setStyle(Paint.Style.STROKE);
      p.setStrokeWidth(0.0035f * W);
      p.setColor(0xFFFFD54F);
      c.drawRect(x0, t, x1, b, p);

      p.setStyle(Paint.Style.FILL);
      p.setColor(0xFFFFC107);
      float hw = Math.min(0.013f * W, (x1 - x0) * 0.35f);
      c.drawRect(x0, t, x0 + hw, b, p);
      c.drawRect(x1 - hw, t, x1, b, p);

      p.setColor(0xFF212121);
      float midY = (t + b) / 2f;
      c.drawCircle(x0 + hw / 2f, midY - 0.006f * H, 0.0018f * W, p);
      c.drawCircle(x0 + hw / 2f, midY + 0.006f * H, 0.0018f * W, p);
      c.drawCircle(x1 - hw / 2f, midY - 0.006f * H, 0.0018f * W, p);
      c.drawCircle(x1 - hw / 2f, midY + 0.006f * H, 0.0018f * W, p);
    }

    private void drawClip(Canvas c, int[] cl, float x0, float x1, float t, float b) {
      int len = cl[1] - cl[0];
      float gap = 0.0015f * W;
      c.save();
      c.clipRect(x0 + gap, t, x1 - gap, b);
      p.setStyle(Paint.Style.FILL);
      p.setColor(0xFF17DCD3);
      c.drawRect(x0, t, x1, b, p);

      if (hasFrames(srcOf(cl))) {
        float tw = (b - t) * 1.78f;
        int n = (int) Math.ceil((x1 - x0) / tw);
        if (n < 1) n = 1;
        float w = (x1 - x0) / n;
        for (int j = 0; j < n; j++) {
          float dl = x0 + j * w;
          if (dl + w < 0 || dl > W) continue;
          int ts = cl[0] + (int) ((j + 0.5f) * len / n);
          Bitmap bm = nearest(ts, srcOf(cl));
          if (bm == null) continue;
          float da = w / (b - t);
          float ba = bm.getWidth() / (float) bm.getHeight();
          int sw = bm.getWidth();
          int sh = bm.getHeight();
          int sx = 0;
          int sy = 0;
          if (ba > da) {
            sw = (int) (sh * da);
            sx = (bm.getWidth() - sw) / 2;
          } else {
            sh = (int) (sw / da);
            sy = (bm.getHeight() - sh) / 2;
          }
          src.set(sx, sy, sx + sw, sy + sh);
          dst.set(dl, t, dl + w, b);
          c.drawBitmap(bm, src, dst, null);
        }
      }
      c.restore();
    }

    private void drawBars(Canvas c, Project.TrackType type, int color) {
      for (Project.Track tr : project.tracks) {
        if (tr.type != type) continue;
        for (Project.Clip k : tr.clips) {
          int row = rowOfClip(k);
          if (row < 0) continue;
          float t = rowTopPx(row), b = rowBotPx(row);
          float pad = 0.08f * (b - t);
          float x0 = tx(k.startMs);
          float x1 = tx(k.endMs());
          if (x1 < 0 || x0 > W) continue;

          p.setStyle(Paint.Style.FILL);
          p.setColor(k.isImage ? 0xFFF57C00 : color);
          badgeRect.set(x0, t + pad, x1, b - pad);
          c.drawRoundRect(badgeRect, 0.006f * H, 0.006f * H, p);

          String label = k.name;
          if (type == Project.TrackType.TEXT && k.text != null) label = k.text;
          if (type == Project.TrackType.EFFECT && k.effectName != null) label = k.effectName;

          c.save();
          c.clipRect(x0, t, x1, b);
          p.setColor(0xFFFFFFFF);
          p.setTextSize(0.024f * H);
          c.drawText(label, x0 + 0.008f * W, (t + b) / 2f + 0.008f * H, p);
          c.restore();
        }
      }
    }

    private Project.Clip findOverlayAt(float x, float y) {
      Project.Clip best = null;
      for (Project.Track tr : project.tracks) {
        if (tr.type == Project.TrackType.VIDEO) continue;
        for (Project.Clip k : tr.clips) {
          int r = rowOfClip(k);
          if (r < 0) continue;
          float rt = rowTopPx(r), rb = rowBotPx(r);
          if (y >= rt && y <= rb && y >= tracksTopPx() && y >= rowBotPx(0)
              && x >= tx(k.startMs) && x <= tx(k.endMs())) {
            if (best == null || k.seq > best.seq) best = k;
          }
        }
      }
      return best;
    }

    private void tapAt(float x, float y) {
      int ph = plusHit(x, y);
      if (ph == -2) {
        pauseMain();
        pickFile("video/*", PICK_APPEND_VIDEO);
        return;
      }
      if (ph >= 0) {
        showTransitionDialog(ph);
        return;
      }
      Project.Clip hitOverlay = findOverlayAt(x, y);
      if (hitOverlay != null) {
        sel = -1;
        selOverlay = hitOverlay;
        updateTrimToolState();
        if (previewOverlay != null) previewOverlay.invalidate();
        return;
      }

      int newSel = -1;
      float rt = rowTopPx(0);
      float rb = rowBotPx(0);
      if (y >= rt - 0.015f * H && y <= rb + 0.015f * H && y >= tracksTopPx()) {
        for (int i = 0; i < clips.size(); i++) {
          float[] xs = clipX(i);
          if (x >= xs[0] && x <= xs[1]) {
            newSel = i;
            break;
          }
        }
      }
      sel = newSel;
      selOverlay = null;
      updateTrimToolState();
      updateVolumeToolState();
      if (!hasAudioVolumeTarget()) hideVolumePopup();
      else if (volumePanel != null && volumePanel.getVisibility() == View.VISIBLE) updateVolumePopup();
      if (previewOverlay != null) previewOverlay.invalidate();
    }

    @Override
    public boolean onTouchEvent(MotionEvent e) {
      sgd.onTouchEvent(e);
      if (sgd.isInProgress()) {
        mode = 0;
        return true;
      }

      int a = e.getActionMasked();
      float x = e.getX();
      float y = e.getY();

      if (a == MotionEvent.ACTION_DOWN) {
        if (!clips.isEmpty()) {
          RectF sr = spkRect();
          if (x >= sr.left - 0.01f * W && x <= sr.right + 0.01f * W
              && y >= sr.top - 0.01f * H && y <= sr.bottom + 0.01f * H) {
            mode = 0;
            showVolumePopup();
            return true;
          }
        }
        if (expanded) {
          if (y < panelTop()) return false;
          if (y < toolbarB()) {
            mode = 0;
            if (x < 0.10f * W) {
              toggleExpand(false);
            } else if (selOverlay != null && x >= 0.76f * W && x <= 0.88f * W) {
              deleteSelectedOverlay();
            } else if (x > 0.90f * W) {
              togglePlay();
            }
            invalidate();
            return true;
          }
          if (clips.isEmpty()) {
            mode = 0;
            return true;
          }
          downX = x;
          lastX = x;
          downY = y;
          lastY = y;
          moved = false;
          mode = 4;
        } else {
          if (y < TOP * H || x < VX0 * W || clips.isEmpty()) return false;
          downX = x;
          lastX = x;
          downY = y;
          lastY = y;
          moved = false;
          mode = (y > rowBotPx(0) && rowsNow().size() > 2) ? 4 : 1;
        }

        float hit = 0.045f * W;
        boolean onPlus = plusHit(downX, downY) != -1;

        if (!onPlus && sel >= 0 && sel < clips.size()
            && y >= rowTopPx(0) - 0.02f * H && y <= rowBotPx(0) + 0.02f * H
            && y >= tracksTopPx()) {
          float[] xs = clipX(sel);
          if (Math.abs(downX - xs[0]) < hit) mode = 2;
          else if (Math.abs(downX - xs[1]) < hit) mode = 3;
        }

        if (selOverlay != null) {
          Project.TrackType st = findTrackOf(selOverlay);
          int r = rowOfClip(selOverlay);
          if (r >= 0 && y >= rowTopPx(r) && y <= rowBotPx(r) && y >= tracksTopPx()
              && (y >= rowBotPx(0))) {
            float ox0 = tx(selOverlay.startMs);
            float ox1 = tx(selOverlay.endMs());
            if (Math.abs(downX - ox0) < hit) mode = 7;
            else if (Math.abs(downX - ox1) < hit) mode = 8;
            else if (downX > ox0 && downX < ox1) mode = 6;
          }
        }

        holdArmed = false;
        removeCallbacks(holdRun);
        if (mode == 6) {
          if (HOLD_MS <= 100L) holdArmed = true;
          else postDelayed(holdRun, HOLD_MS);
        }

        if ((mode == 1 || mode == 4 || mode == 2 || mode == 3) && videoView.isPlaying()) videoView.pause();
        return true;

      } else if (a == MotionEvent.ACTION_MOVE) {
        if (e.getPointerCount() > 1) return true;
        if (mode == 4) {
          float adx = Math.abs(x - downX);
          float ady = Math.abs(y - downY);
          if (Math.max(adx, ady) > 0.012f * W) {
            moved = true;
            mode = (ady > adx) ? 5 : 1;
          }
        }
        if (Math.abs(x - downX) > 0.01f * W) moved = true;

        if (mode == 1) {
          float dx = x - lastX;
          lastX = x;
          setTimeline(tlTime - Math.round(dx / ppm));
        } else if (mode == 5) {
          float dy = y - lastY;
          lastY = y;
          scrollY -= dy;
          clampScroll();
        } else if (mode == 2 || mode == 3) {
          float dx = x - lastX;
          lastX = x;
          trimBy(mode, Math.round(dx / ppm));
        } else if (mode == 6 && !holdArmed) {
          float adx = Math.abs(x - downX);
          float ady = Math.abs(y - downY);
          if (Math.max(adx, ady) > 0.012f * W) {
            removeCallbacks(holdRun);
            mode = (expanded && ady > adx) ? 5 : 1;
            lastX = x;
            lastY = y;
          }
        } else if (mode == 6 || mode == 7 || mode == 8) {
          float dx = x - lastX;
          lastX = x;
          editOverlayBy(mode, Math.round(dx / ppm));
        }
        invalidate();
        return true;

      } else if (a == MotionEvent.ACTION_UP) {
        removeCallbacks(holdRun);
        if ((mode == 1 || mode == 4 || mode == 6) && !moved) tapAt(x, y);
        if (mode == 2 || mode == 3) {
          forceSeekMainVideo(srcPosAtPlayhead());
        }
        holdArmed = false;
        mode = 0;
        invalidate();
        return true;
      } else if (a == MotionEvent.ACTION_CANCEL) {
        removeCallbacks(holdRun);
        holdArmed = false;
        mode = 0;
        invalidate();
        return true;
      }
      return true;
    }
  }

  private int srcOf(int[] c) {
    return c.length > 2 ? c[2] : 0;
  }

  private boolean isImageSource(Uri uri) {
    if (uri == null) return false;
    try {
      String mime = getContentResolver().getType(uri);
      if (mime != null && mime.startsWith("image/")) return true;
    } catch (Exception ignored) { }
    String path = uri.getLastPathSegment();
    if (path == null) path = uri.toString();
    path = path.toLowerCase(Locale.US);
    return path.endsWith(".jpg") || path.endsWith(".jpeg") || path.endsWith(".png")
        || path.endsWith(".webp") || path.endsWith(".gif") || path.endsWith(".bmp");
  }

  private int transOf(int[] c) {
    return c.length > 3 ? c[3] : 0;
  }

  private int srcDurOf(int src) {
    return (src >= 0 && src < srcDurs.size()) ? srcDurs.get(src) : durationMs;
  }

  private Uri currentSourceUri() {
    int s = 0;
    if (!clips.isEmpty() && cur >= 0 && cur < clips.size()) s = srcOf(clips.get(cur));
    return (s < srcUris.size()) ? srcUris.get(s) : videoUri;
  }

  private void safeSeekMainVideo(int targetMs, boolean force) {
    if (videoView == null) return;
    if (targetMs < 0) targetMs = 0;
    ensurePlaylist();
    if (clips.isEmpty()) return;
    int sd = srcDurOf(srcOf(clips.get(Math.max(0, Math.min(cur, clips.size() - 1)))));
    if (sd > 0 && targetMs > sd) targetMs = sd;

    long now = SystemClock.uptimeMillis();
    if (!force) {
      if (Math.abs(targetMs - lastSeekTarget) < 35 && (now - lastSeekTimeMs) < 90) {
        return;
      }
    }
    lastSeekTarget = targetMs;
    lastSeekTimeMs = now;
    mainSeek(targetMs);
  }

  private void forceSeekMainVideo(int targetMs) {
    safeSeekMainVideo(targetMs, true);
  }

  private float tx(long tl) {
    return PH * W + (tl - tlTime) * ppm;
  }

  private float[] clipX(int idx) {
    int start = clipStartTl(idx);
    int[] cl = clips.get(idx);
    return new float[]{tx(start), tx(start + (cl[1] - cl[0]))};
  }

  private int clipStartTl(int idx) {
    int t = 0;
    for (int i = 0; i < idx && i < clips.size(); i++) {
      t += clips.get(i)[1] - clips.get(i)[0];
    }
    return t;
  }

  private int totalMs() {
    int t = 0;
    for (int[] c : clips) t += c[1] - c[0];
    return t;
  }

  private int timelineMs(int pos) {
    int[] c = clips.get(cur);
    int off = pos - c[0];
    if (off < 0) off = 0;
    if (off > c[1] - c[0]) off = c[1] - c[0];
    return clipStartTl(cur) + off;
  }

  private int srcPosAtPlayhead() {
    if (clips.isEmpty()) return 0;
    if (cur < 0) cur = 0;
    if (cur >= clips.size()) cur = clips.size() - 1;
    return clips.get(cur)[0] + (tlTime - clipStartTl(cur));
  }

  private boolean hasFrames(int src) {
    if (src == 0) return !frames.isEmpty();
    ArrayList<Bitmap> l = extraFrames.get(src);
    return l != null && !l.isEmpty();
  }

  private Bitmap nearest(int ts, int src) {
    ArrayList<Bitmap> fl = (src == 0) ? frames : extraFrames.get(src);
    ArrayList<Integer> tl = (src == 0) ? frameTimes : extraTimes.get(src);
    if (fl == null || tl == null) return null;
    int best = -1;
    int bestD = Integer.MAX_VALUE;
    for (int k = 0; k < fl.size() && k < tl.size(); k++) {
      int d = Math.abs(tl.get(k) - ts);
      if (d < bestD) {
        bestD = d;
        best = k;
      }
    }
    return best < 0 ? null : fl.get(best);
  }

  private long pickStep() {
    long[] s = {1000, 2000, 5000, 10000, 15000, 30000, 60000, 120000, 300000, 600000, 1200000, 3600000};
    float minPx = 0.07f * W;
    for (long v : s) {
      if (v * ppm >= minPx) return v;
    }
    return 3600000;
  }

  private String fmtShort(long ms) {
    long s = ms / 1000;
    return String.format(Locale.US, "%d:%02d", s / 60, s % 60);
  }

  private void syncV1ImagePreview() {
    if (v1ImageLayer == null || videoView == null) return;
    boolean show = !clips.isEmpty() && cur >= 0 && cur < clips.size()
        && clips.get(cur).length > 4 && clips.get(cur)[4] == 1;
    if (show) {
      int src = srcOf(clips.get(cur));
      if (src >= 0 && src < srcUris.size()) {
        String uri = srcUris.get(src).toString();
        if (!uri.equals(activeV1ImageUri)) {
          activeV1ImageUri = uri;
          Bitmap cached = v1ImageCache.get(uri);
          if (cached != null) {
            v1ImageLayer.setImageBitmap(cached);
          } else {
            final Uri imageUri = srcUris.get(src);
            final String imageKey = uri;
            v1ImageLayer.setImageDrawable(null);
            new Thread(new Runnable() {
              @Override public void run() {
                Bitmap decoded = null;
                try {
                  android.graphics.BitmapFactory.Options bounds = new android.graphics.BitmapFactory.Options();
                  bounds.inJustDecodeBounds = true;
                  java.io.InputStream first = getContentResolver().openInputStream(imageUri);
                  android.graphics.BitmapFactory.decodeStream(first, null, bounds);
                  if (first != null) first.close();
                  int targetW = Math.max(1, canvas.getWidth());
                  int targetH = Math.max(1, canvas.getHeight());
                  int sample = 1;
                  while (bounds.outWidth / (sample * 2) >= targetW
                      && bounds.outHeight / (sample * 2) >= targetH) sample *= 2;
                  android.graphics.BitmapFactory.Options opts = new android.graphics.BitmapFactory.Options();
                  opts.inSampleSize = sample;
                  java.io.InputStream second = getContentResolver().openInputStream(imageUri);
                  decoded = android.graphics.BitmapFactory.decodeStream(second, null, opts);
                  if (second != null) second.close();
                } catch (Exception ignored) { }
                final Bitmap result = decoded;
                runOnUiThread(new Runnable() {
                  @Override public void run() {
                    if (result != null) {
                      v1ImageCache.put(imageKey, result);
                      if (imageKey.equals(activeV1ImageUri) && v1ImageLayer != null) {
                        v1ImageLayer.setImageBitmap(result);
                      }
                    }
                  }
                });
              }
            }).start();
          }
        }
        v1ImageLayer.setVisibility(View.VISIBLE);
        videoView.setVisibility(View.INVISIBLE);
      }
    } else {
      v1ImageLayer.setVisibility(View.GONE);
      videoView.setVisibility(View.VISIBLE);
    }
  }

  private void setTimeline(int t) {
    if (clips.isEmpty()) return;
    int total = totalMs();
    if (t < 0) t = 0;
    if (t > total) t = total;
    int acc = 0;
    for (int i = 0; i < clips.size(); i++) {
      int len = clips.get(i)[1] - clips.get(i)[0];
      if (t < acc + len || i == clips.size() - 1) {
        cur = i;
        int off = t - acc;
        if (off > len) off = len;
        safeSeekMainVideo(clips.get(i)[0] + off, false);
        break;
      }
      acc += len;
    }
    tlTime = t;
    switchingToClip = -1;
    syncV1ImagePreview();
    updateOverlays();
  }

  // ---- Left strip: 10 scrollable buttons (kaam baad me tay hoga) ----
  private static final long LANE_HOLD_MS = 2000L;   // neeche ki row me jaane ke liye kitni der rukna hai
  private long blockedSince = 0L;


  // Yahan har button ka kaam likhna hai (index 0 se 9)
  // ================= Rotate panel (button 2) =================
  private RotatePanel rotatePanel;
  private OpacityPanel opacityPanel;
  private ButtonStrip leftToolStrip;
  private boolean layerToolsVisible = false;
  private ImageView trimModeButton, trimIdleButton;
  private View trimPlateBackground, trimLeftButton, trimRightButton, splitButton, freezeButton;
  private boolean trimPlateOpen = false;
  private View micPanel, micCloseButton;
  private ImageView micRecordButton;
  private ImageView micTimerToggle;
  private TextView micCountdownText, micElapsedText, micStatusText;
  private AudioLevelMeter micMeter;
  private MediaRecorder micRecorder;
  private Project.Clip micTimelineClip;
  private boolean micPreviousV1Muted = false;
  private boolean micTimerEnabled = true, micRecording = false, micCountdownRunning = false;
  private int micCountdownValue = 3;
  private long micRecordingStartedAt = 0L;
  private String micOutputPath = null;
  private final Handler micHandler = new Handler(Looper.getMainLooper());
  private final Runnable micCountdownTick = new Runnable() {
    @Override public void run() {
      if (!micCountdownRunning) return;
      if (micCountdownValue > 1) {
        micCountdownValue--;
        micCountdownText.setText(String.valueOf(micCountdownValue));
        micHandler.postDelayed(this, 1000L);
      } else {
        micCountdownRunning = false;
        micCountdownText.setText("REC");
        startMicRecordingNow();
      }
    }
  };
  private final Runnable micLevelTick = new Runnable() {
    @Override public void run() {
      if (!micRecording || micRecorder == null) return;
      try { micMeter.setLevel(Math.min(1f, micRecorder.getMaxAmplitude() / 18000f)); } catch (Exception ignored) { }
      long ms = SystemClock.elapsedRealtime() - micRecordingStartedAt;
      micElapsedText.setText(String.format(Locale.US, "%02d:%02d", ms / 60000, (ms / 1000) % 60));
      if (micTimelineClip != null) {
        micTimelineClip.durationMs = Math.max(1L, ms);
        if (tv != null) tv.invalidate();
      }
      micHandler.postDelayed(this, 50L);
    }
  };
  private boolean trimSelectionState = false;
  private Bitmap trimScissorOn, trimScissorOff;

  private float selectedRotation() {
    return selOverlay != null ? selOverlay.rotation : mainRot;
  }

  private boolean selectedFlip() {
    return selOverlay == null && mainFlip;
  }

  private void setSelectedRotation(float deg, boolean flip) {
    while (deg > 180f) deg -= 360f;
    while (deg < -180f) deg += 360f;
    if (selOverlay != null) {
      selOverlay.rotation = deg;
    } else {
      mainRot = deg;
      mainFlip = flip;
    }
    applyTransforms();
    if (tv != null) tv.invalidate();
  }

  private void openRotatePanel() {
    if (clips.isEmpty()) {
      toast("Select a video from Media first.");
      return;
    }
    if (selOverlay != null && findTrackOf(selOverlay) == null) selOverlay = null;
    if (rotatePanel != null) return;
    FrameLayout host = (FrameLayout) findViewById(android.R.id.content);
    rotatePanel = new RotatePanel(this, new RotatePanel.Host() {
      @Override public float angle() { return selectedRotation(); }
      @Override public boolean flipped() { return selectedFlip(); }
      @Override public void apply(float degrees, boolean flip) { setSelectedRotation(degrees, flip); }
      @Override public void close() { closeRotatePanel(); }
    });
    FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(
        (int) (0.2235f * W), (int) (0.579f * H));
    lp.leftMargin = (int) (0.7523f * W);
    lp.topMargin = (int) (0.0209f * H);
    host.addView(rotatePanel, lp);
  }

  private void closeRotatePanel() {
    if (rotatePanel == null) return;
    ((FrameLayout) rotatePanel.getParent()).removeView(rotatePanel);
    rotatePanel = null;
  }

  private void openOpacityPanel() {
    if (selOverlay == null || findTrackOf(selOverlay) == null) {
      toast("Select a layer on the timeline first.");
      return;
    }
    if (opacityPanel != null) return;
    FrameLayout host = (FrameLayout) findViewById(android.R.id.content);
    opacityPanel = new OpacityPanel(this, new OpacityPanel.Host() {
      @Override public float opacity() { return selOverlay == null ? 1f : selOverlay.alpha; }
      @Override public void apply(float value) {
        if (selOverlay == null) return;
        selOverlay.alpha = Math.max(0f, Math.min(1f, value));
        applyTransforms();
        if (tv != null) tv.invalidate();
      }
      @Override public void close() { closeOpacityPanel(); }
    });
    FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(
        (int) (0.2235f * W), (int) (0.579f * H));
    lp.leftMargin = (int) (0.7523f * W);
    lp.topMargin = (int) (0.0209f * H);
    host.addView(opacityPanel, lp);
  }

  private void closeOpacityPanel() {
    if (opacityPanel == null) return;
    ((FrameLayout) opacityPanel.getParent()).removeView(opacityPanel);
    opacityPanel = null;
  }

  private Bitmap makeOpacityIcon() {
    int n = 128;
    Bitmap b = Bitmap.createBitmap(n, n, Bitmap.Config.ARGB_8888);
    Canvas c = new Canvas(b);
    Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
    p.setColor(0xFFFFFFFF); c.drawCircle(64, 64, 59, p);
    p.setColor(0xFF111111); c.drawCircle(64, 64, 52, p);
    Path clip = new Path(); clip.addCircle(64, 64, 45, Path.Direction.CW);
    c.save(); c.clipPath(clip);
    int cell=18;
    for(int y=19;y<110;y+=cell) for(int x=19;x<110;x+=cell){
      p.setColor((((x-19)/cell+(y-19)/cell)&1)==0?0xFFFFFFFF:0xFF888888);
      c.drawRect(x,y,x+cell,y+cell,p);
    }
    c.restore();
    p.setColor(0xFF000000); c.drawCircle(91, 91, 29, p);
    p.setColor(0xFFFFFFFF); p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(4); c.drawCircle(91,91,29,p);
    p.setStyle(Paint.Style.FILL); p.setTextAlign(Paint.Align.CENTER); p.setTextSize(30); p.setTypeface(Typeface.DEFAULT_BOLD);
    c.drawText("%",91,102,p);
    return b;
  }

  private void openLayerPopup() {
    new LayerPopup(MainActivity.this, (FrameLayout) findViewById(android.R.id.content), W, H, new LayerPopup.Listener() {
      @Override public void onVideoLayer() { pickLayer("video/*", PICK_LAYER_VIDEO); }
      @Override public void onImageLayer() { pickLayer("image/*", PICK_IMAGE); }
    }).show();
  }


  private Bitmap makeDuplicateIcon() {
    int n = 128;
    Bitmap b = Bitmap.createBitmap(n, n, Bitmap.Config.ARGB_8888);
    Canvas c = new Canvas(b);
    Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
    p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(10f); p.setColor(0xFFFFFFFF);
    c.drawRoundRect(new RectF(16, 12, 82, 78), 14, 14, p);
    c.drawRoundRect(new RectF(46, 48, 112, 114), 14, 14, p);
    return b;
  }

  private void updateLayerToolVisibility() {
    boolean show = selOverlay != null && findTrackOf(selOverlay) != null;
    if (show == layerToolsVisible) return;
    layerToolsVisible = show;
    if (leftToolStrip != null) {
      leftToolStrip.setButtonVisible(2, show);
      leftToolStrip.setButtonVisible(3, show);
    }
    if (!show && opacityPanel != null) closeOpacityPanel();
  }

  private void duplicateSelectedLayer() {
    if (selOverlay == null) { toast("Select a layer first."); return; }
    Project.TrackType type = findTrackOf(selOverlay);
    Project.Track track = type == null ? null : project.getTrack(type);
    if (track == null) { toast("Selected layer was not found."); return; }
    Project.Clip source = selOverlay;
    Project.Clip copy = new Project.Clip(
        (source.name == null ? "Layer" : source.name) + " Copy",
        source.uri, source.startMs, source.durationMs);
    copy.text = source.text;
    copy.effectName = source.effectName;
    copy.trimInMs = source.trimInMs;
    copy.sourceDurMs = source.sourceDurMs;
    copy.isImage = source.isImage;
    copy.offX = source.offX + dpToolOffset();
    copy.offY = source.offY + dpToolOffset();
    copy.scale = source.scale;
    copy.rotation = source.rotation;
    copy.alpha = source.alpha;
    copy.lane = -1;
    track.addClip(copy);
    sel = -1;
    selOverlay = copy;
    updateOverlays();
    updateLayerToolVisibility();
    if (tv != null) tv.invalidate();
    toast("Layer duplicated.");
  }

  private float dpToolOffset() {
    return 18f * getResources().getDisplayMetrics().density;
  }

  private boolean hasTimelineSelection() {
    return (sel >= 0 && sel < clips.size())
        || (selOverlay != null && findTrackOf(selOverlay) != null);
  }

  private void setTrimPlateVisible(boolean visible) {
    trimPlateOpen = visible;
    int state = visible ? View.VISIBLE : View.GONE;
    if (trimPlateBackground != null) trimPlateBackground.setVisibility(state);
    if (trimLeftButton != null) trimLeftButton.setVisibility(state);
    if (trimRightButton != null) trimRightButton.setVisibility(state);
    if (splitButton != null) splitButton.setVisibility(state);
    if (freezeButton != null) freezeButton.setVisibility(state);
  }

  private void updateTrimToolState() {
    boolean selected = hasTimelineSelection();
    if (trimModeButton != null && selected != trimSelectionState) {
      trimSelectionState = selected;
      trimModeButton.setVisibility(selected ? View.VISIBLE : View.GONE);
      // White PNG appears only while a timeline clip/layer is selected.
      // Grey PNG remains visible underneath at all times.
    }
    if (!selected && trimPlateOpen) setTrimPlateVisible(false);
  }


  private void onStripButton(int index) {
    if (index == 0) {          // button 1 = Layers
      openLayerPopup();
      return;
    }
    if (index == 1) {          // button 2 = Rotate
      openRotatePanel();
      return;
    }
    if (index == 2) {          // button 3 = Opacity
      if (selOverlay == null) { toast("Select a layer first."); return; }
      openOpacityPanel();
      return;
    }
    if (index == 3) {          // button 4 = Duplicate / Copy
      duplicateSelectedLayer();
      return;
    }
    if (index == 4) {          // button 5 = Volume
      if (!hasAudioVolumeTarget()) {
        toast("Select an audio or video clip first.");
        return;
      }
      showVolumePopup();
      return;
    }
    toast("Button " + (index + 1) + " (not assigned yet)");
  }

  private void relocateCur() {
    int acc = 0;
    for (int i = 0; i < clips.size(); i++) {
      int len = clips.get(i)[1] - clips.get(i)[0];
      if (tlTime < acc + len || i == clips.size() - 1) {
        cur = i;
        return;
      }
      acc += len;
    }
  }

  // Kinare se trim: kinara ungli ke saath slide hota hai, lal line chhalang nahi lagati
  // aur drag ke dauran video seek nahi hoti (seek sirf ungli uthane par).
  private void trimBy(int mode, int dMs) {
    if (sel < 0 || sel >= clips.size()) return;
    int[] c = clips.get(sel);
    if (mode == 2) {
      int v = c[0] + dMs;
      if (v < 0) v = 0;
      if (v > c[1] - 300) v = c[1] - 300;
      int applied = v - c[0];
      c[0] = v;
      tlTime = Math.max(0, Math.min(totalMs(), tlTime - applied));
    } else {
      int v = c[1] + dMs;
      int sdur = srcDurOf(srcOf(c));
      if (!(c.length > 4 && c[4] == 1) && sdur > 0 && v > sdur) v = sdur;
      if (v < c[0] + 300) v = c[0] + 300;
      c[1] = v;
      tlTime = Math.min(totalMs(), tlTime);
    }
    relocateCur();
    switchingToClip = -1;
    updateOverlays();
  }

  private void editOverlayBy(int mode, int dMs) {
    if (selOverlay == null) return;
    long total = totalMs();
    if (mode == 6) {
      long ns = selOverlay.startMs + dMs;
      if (ns < 0) ns = 0;
      if (ns + selOverlay.durationMs > total) {
        ns = Math.max(0, total - selOverlay.durationMs);
      }
      long[] lb = laneBounds(selOverlay);
      boolean blocked = false;
      if (ns < lb[0]) {
        ns = lb[0];
        blocked = true;
      }
      if (lb[1] != Long.MAX_VALUE && ns + selOverlay.durationMs > lb[1]) {
        ns = lb[1] - selOverlay.durationMs;
        blocked = true;
      }
      if (blocked) {
        if (blockedSince == 0L) blockedSince = SystemClock.uptimeMillis();
      } else {
        blockedSince = 0L;
      }
      selOverlay.startMs = ns;
    } else if (mode == 7) {
      long maxStart = selOverlay.endMs() - 300L;
      long ns = selOverlay.startMs + dMs;
      if (ns < 0) ns = 0;
      if (ns > maxStart) ns = maxStart;
      long[] lb7 = laneBounds(selOverlay);
      if (ns < lb7[0]) ns = lb7[0];
      long delta = ns - selOverlay.startMs;
      if (selOverlay.sourceDurMs > 0 && selOverlay.trimInMs + delta < 0) {
        delta = -selOverlay.trimInMs;
        ns = selOverlay.startMs + delta;
      }
      selOverlay.startMs = ns;
      selOverlay.durationMs -= delta;
      if (selOverlay.sourceDurMs > 0) selOverlay.trimInMs += delta;
    } else if (mode == 8) {
      long nd = selOverlay.durationMs + dMs;
      if (nd < 300L) nd = 300L;
      if (selOverlay.startMs + nd > total) nd = total - selOverlay.startMs;
      long[] lb8 = laneBounds(selOverlay);
      if (lb8[1] != Long.MAX_VALUE && selOverlay.startMs + nd > lb8[1]) nd = lb8[1] - selOverlay.startMs;
      if (selOverlay.sourceDurMs > 0 && selOverlay.trimInMs + nd > selOverlay.sourceDurMs) {
        nd = selOverlay.sourceDurMs - selOverlay.trimInMs;
      }
      selOverlay.durationMs = Math.max(300L, nd);
    }
    Project.TrackType st = findTrackOf(selOverlay);
    if (st != null) project.getTrack(st).sortClips();
    updateOverlays();
  }

  private void deleteSelectedOverlay() {
    if (selOverlay == null) return;
    Project.TrackType st = findTrackOf(selOverlay);
    if (st != null) {
      project.getTrack(st).clips.remove(selOverlay);
    }
    selOverlay = null;
    updateOverlays();
    toast("Layer deleted.");
  }

  private void updateVolumeToolState() {
    if (leftToolStrip == null) return;
    leftToolStrip.setButtonVisible(4, true);
    leftToolStrip.setButtonActive(4, hasAudioVolumeTarget());
  }

  private void updatePlayIcon() {
    if (playIcon == null || videoView == null) return;
    boolean pl = videoView.isPlaying();
    if (pl != lastPlaying) {
      lastPlaying = pl;
      playIcon.setImageResource(pl ? R.drawable.pause_icon : R.drawable.play_icon);
    }
  }

  private void updateTimeline() {
    updateLayerToolVisibility();
    updateTrimToolState();
    updateDeleteBtn();
    updateVolumeToolState();
    updatePlayIcon();
    if (videoView == null || clips.isEmpty()) return;
    if ((++histTick & 3) == 0) commitHistory();
    if (tv != null && tv.mode == 6 && selOverlay != null && blockedSince != 0L) {
      if (SystemClock.uptimeMillis() - blockedSince >= LANE_HOLD_MS) {
        blockedSince = 0L;
        moveSelectedDownLane();
      }
    } else if (tv == null || tv.mode != 6) {
      blockedSince = 0L;
    }
    if (cur < 0) cur = 0;
    if (cur >= clips.size()) cur = clips.size() - 1;

    if (videoView.isPlaying()) {
      wasPlaying = true;
      int idx = videoView.clipIndex();
      int pos = (int) videoView.clipPos();
      if (idx >= 0 && idx < clips.size()) {
        cur = idx;
        int[] c = clips.get(cur);
        int len = c[1] - c[0];
        if (pos < 0) pos = 0;
        if (pos > len) pos = len;
        tlTime = clipStartTl(cur) + pos;
      }
    } else if (wasPlaying && videoView.isEnded()) {
      // video chalte-chalte khatam hui: sirf tab aakhir par jao (pehle har baar tlTime aakhir par kheench leta tha)
      wasPlaying = false;
      cur = clips.size() - 1;
      tlTime = totalMs();
      videoView.pause();
    } else {
      wasPlaying = false;
      ensurePlaylist();
    }

    syncMusic(videoView.isPlaying());
    syncVoicePlayback(videoView.isPlaying());
    syncV1ImagePreview();
    updateOverlays();
    timeText.setText(fmt(tlTime));
    endText.setText(fmt(totalMs()));
    tv.invalidate();
  }

  private void loadThumbs(final Uri uri, final int srcIdx) {
    new Thread(new Runnable() {
      @Override
      public void run() {
        final ArrayList<Bitmap> fl = new ArrayList<Bitmap>();
        final ArrayList<Integer> tl = new ArrayList<Integer>();
        try {
          if (isImageSource(uri)) {
            java.io.InputStream imageStream = getContentResolver().openInputStream(uri);
            Bitmap imageBitmap = android.graphics.BitmapFactory.decodeStream(imageStream);
            if (imageStream != null) imageStream.close();
            if (imageBitmap != null) {
              fl.add(imageBitmap);
              tl.add(0);
            }
          } else {
          MediaMetadataRetriever r = new MediaMetadataRetriever();
          r.setDataSource(MainActivity.this, uri);
          String d = r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION);
          long dur = Long.parseLong(d);
          for (int i = 0; i < 20; i++) {
            long ms = dur * i / 20L;
            Bitmap bm = r.getFrameAtTime(ms * 1000L,
                MediaMetadataRetriever.OPTION_CLOSEST_SYNC);
            if (bm != null) {
              fl.add(bm);
              tl.add((int) ms);
            }
          }
          r.release();
          }
        } catch (Exception e) {
        }
        runOnUiThread(new Runnable() {
          @Override
          public void run() {
            if (srcIdx == 0) {
              frames.clear();
              frameTimes.clear();
              frames.addAll(fl);
              frameTimes.addAll(tl);
            } else {
              extraFrames.put(srcIdx, fl);
              extraTimes.put(srcIdx, tl);
            }
            tv.invalidate();
          }
        });
      }
    }).start();
  }

  private java.util.HashMap<Project.Clip, Integer> computeLanes() {
    ArrayList<Project.Clip> all = new ArrayList<Project.Clip>();
    for (Project.Track tr : project.tracks) {
      if (tr.type != Project.TrackType.VIDEO) all.addAll(tr.clips);
    }
    Collections.sort(all, new Comparator<Project.Clip>() {
      @Override
      public int compare(Project.Clip a, Project.Clip b) {
        return a.seq < b.seq ? -1 : (a.seq > b.seq ? 1 : 0);
      }
    });
    java.util.HashMap<Project.Clip, Integer> lane = new java.util.HashMap<Project.Clip, Integer>();
    ArrayList<Project.Clip> placed = new ArrayList<Project.Clip>();
    for (Project.Clip k : all) {
      Project.TrackType kt = findTrackOf(k);
      if (k.lane < 0) {
        int l = 0;
        while (true) {
          boolean clash = false;
          for (Project.Clip o : placed) {
            if (findTrackOf(o) == kt && o.lane == l
                && k.startMs < o.endMs() && o.startMs < k.endMs()) {
              clash = true;
              break;
            }
          }
          if (!clash) break;
          l++;
        }
        k.lane = l;
      }
      lane.put(k, k.lane);
      placed.add(k);
    }
    return lane;
  }

  // ek hi row (type + lane) ke dusre clips ki seema: {left, right}
  private long[] laneBounds(Project.Clip k) {
    Project.TrackType t = findTrackOf(k);
    long left = 0L, right = Long.MAX_VALUE;
    for (Project.Track tr : project.tracks) {
      if (tr.type != t) continue;
      for (Project.Clip o : tr.clips) {
        if (o == k || o.lane != k.lane) continue;
        if (o.endMs() <= k.startMs) left = Math.max(left, o.endMs());
        else if (o.startMs >= k.endMs()) right = Math.min(right, o.startMs);
      }
    }
    return new long[]{left, right};
  }

  private boolean laneClash(Project.Clip k, int lane) {
    Project.TrackType t = findTrackOf(k);
    for (Project.Track tr : project.tracks) {
      if (tr.type != t) continue;
      for (Project.Clip o : tr.clips) {
        if (o == k || o.lane != lane) continue;
        if (k.startMs < o.endMs() && o.startMs < k.endMs()) return true;
      }
    }
    return false;
  }

  // 2 sec dabaye rakhne par layer neeche ki row me chali jaati hai
  private void moveSelectedDownLane() {
    Project.Clip k = selOverlay;
    if (k == null) return;
    int nl = k.lane + 1;
    while (laneClash(k, nl)) nl++;
    k.lane = nl;
    rowsStamp = 0L;
    if (tv != null) tv.performHapticFeedback(android.view.HapticFeedbackConstants.LONG_PRESS);
    toast("Layer moved to the row below.");
    updateOverlays();
    if (tv != null) tv.invalidate();
  }

  private int overlayLanes() {
    int max = 0;
    for (Integer v : computeLanes().values()) if (v + 1 > max) max = v + 1;
    return Math.max(1, max);
  }

  private static class RowInfo {
    Project.TrackType type;   // null = khaali jagah
    int lane;
    String name = "";
    long seq = Long.MAX_VALUE;
  }

  private ArrayList<RowInfo> rowsCache = new ArrayList<RowInfo>();
  private long rowsStamp = 0L;

  // Timeline ki rows: jo layer pehle add hui wo pehle, naam layer ka (A1/T1 nahi)
  private ArrayList<RowInfo> rowsNow() {
    long now = SystemClock.uptimeMillis();
    if (now - rowsStamp < 15L && !rowsCache.isEmpty()) return rowsCache;
    rowsStamp = now;
    ArrayList<RowInfo> out = new ArrayList<RowInfo>();
    java.util.HashMap<Project.Clip, Integer> lanes = computeLanes();
    Project.TrackType[] kinds = {Project.TrackType.OVERLAY, Project.TrackType.AUDIO,
        Project.TrackType.TEXT, Project.TrackType.EFFECT};
    for (Project.TrackType ty : kinds) {
      int maxLane = -1;
      for (Project.Track tr : project.tracks) {
        if (tr.type != ty) continue;
        for (Project.Clip k : tr.clips) {
          Integer lv = lanes.get(k);
          if (lv != null && lv > maxLane) maxLane = lv;
        }
      }
      for (int l = 0; l <= maxLane; l++) {
        RowInfo r = null;
        for (Project.Track tr : project.tracks) {
          if (tr.type != ty) continue;
          for (Project.Clip k : tr.clips) {
            Integer lv = lanes.get(k);
            if (lv == null || lv != l) continue;
            if (r == null) {
              r = new RowInfo();
              r.type = ty;
              r.lane = l;
            }
            if (k.seq < r.seq) {
              r.seq = k.seq;
              if (ty == Project.TrackType.AUDIO) r.name = "Music";
              else if (ty == Project.TrackType.TEXT) r.name = "Text";
              else if (ty == Project.TrackType.EFFECT) r.name = (k.effectName == null
                  || k.effectName.length() == 0) ? "Effect" : k.effectName;
              else r.name = (k.name == null || k.name.length() == 0) ? "Layer" : k.name;
            }
          }
        }
        if (r != null) out.add(r);
      }
    }
    Collections.sort(out, new Comparator<RowInfo>() {
      @Override
      public int compare(RowInfo a, RowInfo b) {
        return a.seq < b.seq ? -1 : (a.seq > b.seq ? 1 : 0);
      }
    });
    while (out.size() < 2) out.add(new RowInfo());
    rowsCache = out;
    return out;
  }

  private int rowOfClip(Project.Clip k) {
    Project.TrackType t = findTrackOf(k);
    if (t == null) return -1;
    if (t == Project.TrackType.VIDEO) return 0;
    ArrayList<RowInfo> rows = rowsNow();
    Integer l = computeLanes().get(k);
    int lane = (l == null) ? 0 : l;
    for (int i = 0; i < rows.size(); i++) {
      if (rows.get(i).type == t && rows.get(i).lane == lane) return i + 1;
    }
    return -1;
  }

  private int trackRow(Project.TrackType t) {
    if (t == null) return -1;
    if (t == Project.TrackType.VIDEO) return 0;
    ArrayList<RowInfo> rows = rowsNow();
    for (int i = 0; i < rows.size(); i++) {
      if (rows.get(i).type == t) return i + 1;
    }
    return -1;
  }

  private int trackRow(Project.TrackType t, Project.Track tr) {
    return trackRow(t);
  }

  private Project.TrackType findTrackOf(Project.Clip target) {
    for (Project.Track tr : project.tracks) {
      if (tr.clips.contains(target)) return tr.type;
    }
    return null;
  }

  private void syncVideoTrack() {
    Project.Track vt = project.getTrack(Project.TrackType.VIDEO);
    if (vt == null) return;
    vt.clips.clear();
    int s = 0;
    for (int i = 0; i < clips.size(); i++) {
      int[] c = clips.get(i);
      int len = c[1] - c[0];
      Project.Clip k = new Project.Clip("Clip " + (i + 1),
          videoUri == null ? null : videoUri.toString(), s, len);
      k.trimInMs = c[0];
      vt.clips.add(k);
      s += len;
    }
  }

  private Project.Clip musicClip() {
    Project.Track a = project.getTrack(Project.TrackType.AUDIO);
    return (a == null || a.clips.isEmpty()) ? null : a.clips.get(0);
  }

  private long getMediaDurationMs(Uri uri) {
    try {
      MediaMetadataRetriever r = new MediaMetadataRetriever();
      r.setDataSource(this, uri);
      String d = r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION);
      r.release();
      return d == null ? 0 : Long.parseLong(d);
    } catch (Exception e) {
      return 0;
    }
  }

  private void addMusic(Uri uri) {
    long dur = getMediaDurationMs(uri);
    if (dur <= 0) {
      toast("Could not read the audio file.");
      return;
    }
    audioUri = uri;
    long tlDur = clips.isEmpty() ? dur : Math.min(dur, totalMs());
    if (musicPlayer != null) {
      musicPlayer.release();
      musicPlayer = null;
    }
    musicReady = false;
    Project.Track a = project.getTrack(Project.TrackType.AUDIO);
    a.clips.clear();
    Project.Clip mc = new Project.Clip("Music", uri.toString(), 0, tlDur);
    mc.sourceDurMs = dur;
    a.addClip(mc);

    try {
      musicPlayer = new MediaPlayer();
      musicPlayer.setDataSource(this, uri);
      musicPlayer.setOnPreparedListener(new MediaPlayer.OnPreparedListener() {
        @Override
        public void onPrepared(MediaPlayer mp) {
          musicReady = true;
        }
      });
      musicPlayer.prepareAsync();
    } catch (Exception e) {
      if (musicPlayer != null) {
        musicPlayer.release();
        musicPlayer = null;
      }
    }
    toast("Music added.");
    if (tv != null) tv.invalidate();
  }

  private void syncMusic(boolean playing) {
    if (musicPlayer == null || !musicReady) return;
    Project.Clip m = musicClip();
    try {
      long off = (m == null) ? -1 : tlTime - m.startMs;
      boolean inside = m != null && off >= 0 && off < m.durationMs;
      if (micRecording || !playing || !inside) {
        if (musicPlayer.isPlaying()) musicPlayer.pause();
        return;
      }
      musicPlayer.setVolume(m.volume, m.volume);
      if (!musicPlayer.isPlaying()) {
        musicPlayer.seekTo((int) (off + m.trimInMs));
        musicPlayer.start();
      }
    } catch (IllegalStateException e) {
    }
  }

  private void updateOverlays() {
    syncVideoTrack();
    boolean mainPlaying = videoView != null && videoView.isPlaying();

    List<Project.Clip> activeClips = new ArrayList<>();
    for (Project.Track track : project.tracks) {
      if (track.type == Project.TrackType.OVERLAY) {
        for (Project.Clip k : track.clips) {
          if (tlTime >= k.startMs && tlTime < k.endMs()) {
            activeClips.add(k);
          }
        }
      }
    }

    Collections.sort(activeClips, new Comparator<Project.Clip>() {
      @Override
      public int compare(Project.Clip a, Project.Clip b) {
        return a.seq < b.seq ? -1 : (a.seq > b.seq ? 1 : 0);
      }
    });

    for (int i = layerVideos.size() - 1; i >= 0; i--) {
      LayerVideoView vv = layerVideos.get(i);
      boolean isStillActive = false;
      for (Project.Clip k : activeClips) {
        if (!k.isImage && tagOf(k).equals(vv.getTag())) {
          isStillActive = true;
          break;
        }
      }
      if (!isStillActive) {
        if (vv.isPlaying()) vv.pause();
        canvas.removeView(vv);
        layerVideos.remove(i);
        layerReadyMap.remove(vv.getTag());
        layerMp.remove(String.valueOf(vv.getTag()));
      }
    }

    for (int i = 0; i < activeClips.size(); i++) {
      Project.Clip k = activeClips.get(i);
      if (!k.isImage && k.uri != null) {
        LayerVideoView vv = null;
        for (LayerVideoView v : layerVideos) {
          if (tagOf(k).equals(v.getTag())) {
            vv = v;
            break;
          }
        }

        if (vv == null) {
          vv = new LayerVideoView(this);
          vv.setTag(tagOf(k));
          

          int pw = 200;
          int ph = 200;
          if (canvas.getWidth() > 0) {
            pw = Math.round(canvas.getWidth() * 0.5f);
            ph = Math.round(pw / aspect);
          } else {
            pw = Math.round(box.getWidth() * 0.5f);
            ph = Math.round(pw / aspect);
          }

          FrameLayout.LayoutParams pp = new FrameLayout.LayoutParams(pw, ph, Gravity.CENTER);
          canvas.addView(vv, pp);

          final String uriTag = tagOf(k);
          final LayerVideoView finalVv = vv;
          vv.setOnPreparedListener(new MediaPlayer.OnPreparedListener() {
            @Override
            public void onPrepared(MediaPlayer mp) {
              mp.setLooping(true);
              mp.setVolume(k.volume, k.volume);
              layerReadyMap.put(uriTag, true);
              layerMp.put(uriTag, mp);
              if (finalVv != null) finalVv.seekTo(1);
            }
          });
          vv.setVideoURI(Uri.parse(k.uri));
          vv.setVisibility(View.VISIBLE);
          layerVideos.add(vv);
          layerReadyMap.put(tagOf(k), false);
        }

        if (layerReadyMap.containsKey(tagOf(k)) && layerReadyMap.get(tagOf(k))) {
          int targetPos = (int) ((tlTime - k.startMs) + k.trimInMs);
          if (mainPlaying) {
            if (!vv.isPlaying()) {
              layerSeek(vv, targetPos);
              vv.start();
            } else if (Math.abs(vv.getCurrentPosition() - targetPos) > 250) {
              layerSeek(vv, targetPos);
            }
          } else {
            if (vv.isPlaying()) vv.pause();
            if (Math.abs(vv.getCurrentPosition() - targetPos) > 60) {
              layerSeek(vv, targetPos);
            }
          }
        }
      }
    }

    Project.Clip activeImgClip = null;
    for (Project.Clip k : activeClips) {
      if (k.isImage) activeImgClip = k;
    }

    if (imageLayer != null) {
      if (activeImgClip != null && activeImgClip.uri != null) {
        if (!activeImgClip.uri.equals(activeImageUri)) {
          activeImageUri = activeImgClip.uri;
          imageLayer.setImageURI(Uri.parse(activeImageUri));
        }
        imageLayer.setVisibility(View.VISIBLE);
      } else {
        imageLayer.setVisibility(View.GONE);
      }
    }

    StringBuilder zk = new StringBuilder();
    for (Project.Clip k : activeClips) {
      if (k.isImage) {
        if (k == activeImgClip) zk.append("I;");
      } else {
        zk.append(tagOf(k)).append(';');
      }
    }
    String zKey = zk.toString();
    if (!zKey.equals(lastZKey)) {
      lastZKey = zKey;
      for (Project.Clip k : activeClips) {
        if (k.isImage) {
          if (k == activeImgClip && imageLayer != null
              && imageLayer.getVisibility() == View.VISIBLE) imageLayer.bringToFront();
        } else {
          for (LayerVideoView vv2 : layerVideos) {
            if (k.uri != null && tagOf(k).equals(vv2.getTag())) vv2.bringToFront();
          }
        }
      }
      if (textOverlay != null && textOverlay.getParent() == canvas) textOverlay.bringToFront();
    }

    if (textOverlay != null) {
      Project.Track tt = project.getTrack(Project.TrackType.TEXT);
      String s = null;
      if (tt != null) {
        for (Project.Clip k : tt.clips) {
          if (tlTime >= k.startMs && tlTime < k.endMs()) s = k.text;
        }
      }
      if (s == null) {
        textOverlay.setVisibility(View.GONE);
      } else {
        textOverlay.setText(s);
        textOverlay.setVisibility(View.VISIBLE);
      }
    }

    applyTransforms();
  }

  private final java.util.HashMap<String, MediaPlayer> layerMp = new java.util.HashMap<String, MediaPlayer>();
  private MediaPlayer mainMp;
  private long switchSince = 0L;

  // har layer clip ki apni pehchan (ek hi video 3 baar add ho to bhi 3 alag view)
  private String tagOf(Project.Clip k) {
    return String.valueOf(k.uri) + "#" + k.seq;
  }

  // exact frame par seek (pehle keyframe par jaata tha, isliye 1-2 sec atakta tha)
  private void mainSeek(int ms) {
    if (clips.isEmpty()) return;
    int idx = Math.max(0, Math.min(cur, clips.size() - 1));
    videoView.seekClip(idx, ms - clips.get(idx)[0]);
  }

  // clips badalne par playlist dobara banti hai (drag ke dauran nahi)
  private String clipsSignature() {
    StringBuilder b = new StringBuilder();
    for (int[] c : clips) {
      b.append(c[0]).append(',').append(c[1]).append(',').append(srcOf(c)).append(';');
    }
    for (int[] c : clips) b.append(c.length > 4 ? c[4] : 0).append(',');
    b.append('#').append(srcUris.size());
    return b.toString();
  }

  private void ensurePlaylist() {
    if (clips.isEmpty() || srcUris.isEmpty() || videoView == null) return;
    if (tv != null && tv.mode != 0) return;
    String key = clipsSignature();
    if (key.equals(playlistKey)) return;
    int idx = Math.max(0, Math.min(cur, clips.size() - 1));
    int[] c = clips.get(idx);
    int len = c[1] - c[0];
    long off = Math.max(0, Math.min(tlTime - clipStartTl(idx), Math.max(0, len - 1)));
    videoView.setClips(clips, srcUris, idx, off);
    playlistKey = key;
  }

  private String lastZKey = "";
  private final java.util.HashMap<String, Long> layerSeekAt = new java.util.HashMap<String, Long>();

  private void layerSeek(LayerVideoView vv, int pos) {
    String key = String.valueOf(vv.getTag());
    long now = SystemClock.uptimeMillis();
    Long last = layerSeekAt.get(key);
    if (last != null && now - last < 250L) return;
    layerSeekAt.put(key, now);
    try {
      MediaPlayer lm = layerMp.get(key);
      if (lm != null && android.os.Build.VERSION.SDK_INT >= 26) {
        lm.seekTo(pos, MediaPlayer.SEEK_CLOSEST);
        return;
      }
    } catch (Exception ignored) { }
    vv.seekTo(pos);
  }

  private long layerLen() {
    long left = totalMs() - tlTime;
    return Math.max(500L, Math.min(3000L, left));
  }

  private void showTextDialog() {
    if (clips.isEmpty()) {
      toast("Add a main video from Media first.");
      return;
    }
    final EditText et = new EditText(this);
    et.setSingleLine(true);
    new AlertDialog.Builder(this)
        .setTitle("Text")
        .setView(et)
        .setPositiveButton("Add", new DialogInterface.OnClickListener() {
          @Override
          public void onClick(DialogInterface d, int which) {
            String s = et.getText().toString().trim();
            if (s.length() == 0) return;
            Project.Clip k = new Project.Clip("Text", null, tlTime, layerLen());
            k.text = s;
            project.getTrack(Project.TrackType.TEXT).addClip(k);
            sel = -1;
            selOverlay = k;
            updateOverlays();
            toast("Text added. Drag or resize it on the preview.");
            tv.invalidate();
          }
        })
        .setNegativeButton("Cancel", null)
        .show();
  }

  private void showEffectDialog() {
    if (clips.isEmpty()) {
      toast("Add a main video from Media first.");
      return;
    }
    final String[] items = {"Blur", "Black & White", "Vignette", "Glitch"};
    new AlertDialog.Builder(this)
        .setTitle("Effect")
        .setItems(items, new DialogInterface.OnClickListener() {
          @Override
          public void onClick(DialogInterface d, int which) {
            Project.Clip k = new Project.Clip("Effect", null, tlTime, layerLen());
            k.effectName = items[which];
            project.getTrack(Project.TrackType.EFFECT).addClip(k);
            sel = -1;
            selOverlay = k;
            toast("Effect added. Expand the timeline to view it.");
            tv.invalidate();
          }
        })
        .show();
  }

  private int histTick = 0;

  // Undo/Redo ka hisaab History.java me hai; yahan sirf state lena aur wapas lagana hai
  private final History history = new History(new History.Host() {
    @Override
    public History.State capture() {
      return captureState();
    }

    @Override
    public void restore(History.State s) {
      restoreState(s);
    }

    @Override
    public boolean busy() {
      return (tv != null && tv.mode != 0)
          || (previewOverlay != null && previewOverlay.touchMode != 0);
    }

    @Override
    public boolean hasVideo() {
      return !clips.isEmpty();
    }

    @Override
    public void say(String message) {
      toast(message);
    }
  });

  private History.State captureState() {
    History.State s = new History.State();
    for (int[] a : clips) s.clips.add(a.clone());
    for (Project.Track t : project.tracks) {
      ArrayList<Project.Clip> l = new ArrayList<Project.Clip>();
      for (Project.Clip c : t.clips) l.add(History.copyClip(c));
      s.tracks.add(l);
    }
    s.mainOffX = mainOffX;
    s.mainOffY = mainOffY;
    s.mainScale = mainScale;
    s.mainRot = mainRot;
    s.mainFlip = mainFlip;
    return s;
  }

  private void commitHistory() {
    history.commit();
  }

  private void restoreState(History.State s) {
    clips.clear();
    for (int[] a : s.clips) clips.add(a.clone());
    for (int i = 0; i < project.tracks.size() && i < s.tracks.size(); i++) {
      Project.Track t = project.tracks.get(i);
      t.clips.clear();
      for (Project.Clip c : s.tracks.get(i)) t.clips.add(History.copyClip(c));
    }
    mainOffX = s.mainOffX;
    mainOffY = s.mainOffY;
    mainScale = s.mainScale;
    mainRot = s.mainRot;
    mainFlip = s.mainFlip;
    sel = -1;
    selOverlay = null;
    switchingToClip = -1;
    pauseMain();
    if (!clips.isEmpty()) {
      setTimeline(Math.min(tlTime, totalMs()));
      forceSeekMainVideo(srcPosAtPlayhead());
    }
    applyTransforms();
    updateOverlays();
    if (tv != null) tv.invalidate();
  }

  private void undo() {
    history.undo();
  }

  private void redo() {
    history.redo();
  }

  private void showTransitionDialog(final int idx) {
    if (idx < 0 || idx >= clips.size()) return;
    final String[] names = {"Koi nahi", "Fade", "Slide", "Zoom", "Wipe"};
    new android.app.AlertDialog.Builder(this)
        .setTitle("Transition")
        .setItems(names, new DialogInterface.OnClickListener() {
          @Override
          public void onClick(DialogInterface d, int which) {
            int[] c = clips.get(idx);
            if (c.length > 3) c[3] = which;
            if (tv != null) tv.invalidate();
            toast(which == 0 ? "Transition removed."
                : names[which] + " set (preview and export support is not available yet)");
          }
        })
        .show();
  }

  private void pauseMain() {
    if (videoView != null && videoView.isPlaying()) videoView.pause();
  }

  private Project.Track trackOf(Project.Clip k) {
    for (Project.Track t : project.tracks) {
      if (t.clips.contains(k)) return t;
    }
    return null;
  }

  private boolean layerInside(Project.Clip k) {
    return tlTime > k.startMs + 100 && tlTime < k.endMs() - 100;
  }

  private void layerEdited(Project.Clip k) {
    Project.Track tr = trackOf(k);
    if (tr != null) tr.sortClips();
    updateOverlays();
    if (tv != null) tv.invalidate();
  }

  private void layerTrimLeft() {
    Project.Clip k = selOverlay;
    if (!layerInside(k)) {
      toast("Move the playhead inside the layer.");
      return;
    }
    long cut = tlTime - k.startMs;
    k.startMs = tlTime;
    k.durationMs -= cut;
    k.trimInMs += cut;
    layerEdited(k);
    toast("Layer start set.");
  }

  private void layerTrimRight() {
    Project.Clip k = selOverlay;
    if (!layerInside(k)) {
      toast("Move the playhead inside the layer.");
      return;
    }
    k.durationMs = tlTime - k.startMs;
    layerEdited(k);
    toast("Layer end set.");
  }

  private void layerSplit() {
    Project.Clip k = selOverlay;
    if (!layerInside(k)) {
      toast("Move the playhead inside the layer.");
      return;
    }
    Project.Track tr = trackOf(k);
    if (tr == null) return;
    long cut = tlTime - k.startMs;
    long rest = k.durationMs - cut;
    Project.Clip n = new Project.Clip(k.name, k.uri, tlTime, rest);
    n.trimInMs = k.trimInMs + cut;
    n.sourceDurMs = k.sourceDurMs;
    n.isImage = k.isImage;
    n.text = k.text;
    n.effectName = k.effectName;
    n.offX = k.offX;
    n.offY = k.offY;
    n.scale = k.scale;
    n.lane = k.lane;
    k.durationMs = cut;
    tr.addClip(n);
    selOverlay = n;
    layerEdited(n);
    toast("Layer split.");
  }

  private void trimStart() {
    pauseMain();
    if (selOverlay != null) { layerTrimLeft(); return; }
    int pos = srcPosAtPlayhead();
    int[] c = clips.get(cur);
    if (pos >= c[0] && pos < c[1] - 200) {
      c[0] = pos;
      sel = cur;
      selOverlay = null;
      setTimeline(clipStartTl(cur));
      forceSeekMainVideo(c[0]);
      toast("Start set.");
    } else {
      toast("Move the playhead inside the clip.");
    }
  }

  private void trimEnd() {
    pauseMain();
    if (selOverlay != null) { layerTrimRight(); return; }
    int pos = srcPosAtPlayhead();
    int[] c = clips.get(cur);
    if (pos > c[0] + 200 && pos <= c[1]) {
      c[1] = pos;
      sel = cur;
      selOverlay = null;
      int back = Math.min(500, (c[1] - c[0]) / 2);
      setTimeline(clipStartTl(cur) + (c[1] - c[0]) - back);
      forceSeekMainVideo(srcPosAtPlayhead());
      toast("End set.");
    } else {
      toast("Move the playhead inside the clip.");
    }
  }

  private void splitClip() {
    pauseMain();
    if (selOverlay != null) { layerSplit(); return; }
    int pos = srcPosAtPlayhead();
    int[] c = clips.get(cur);
    if (pos > c[0] + 200 && pos < c[1] - 200) {
      clips.add(cur + 1, new int[]{pos, c[1], srcOf(c), transOf(c)});
      if (c.length > 3) c[3] = 0;
      c[1] = pos;
      cur = cur + 1;
      sel = cur;
      selOverlay = null;
      switchingToClip = -1;
      forceSeekMainVideo(clips.get(cur)[0]);
      toast("Clip split.");
    } else {
      toast("Move the playhead between the clip edges.");
    }
  }

  private void deleteClip() {
    if (selOverlay != null) {
      deleteSelectedOverlay();
      return;
    }
    if (clips.size() <= 1) {
      // aakhri clip bhi delete: poora V1 khaali (undo se wapas aa sakta hai)
      pauseMain();
      clips.clear();
      sel = -1;
      cur = 0;
      tlTime = 0;
      switchingToClip = -1;
      playlistKey = "";
      videoView.clear();
      timeText.setText(fmt(0));
      endText.setText(fmt(0));
      commitHistory();
      updateOverlays();
      if (tv != null) tv.invalidate();
      toast("V1 deleted. Choose a new video from Media.");
      return;
    }
    int idx = (sel >= 0 && sel < clips.size()) ? sel : cur;
    int startTl = clipStartTl(idx);
    clips.remove(idx);
    sel = -1;
    switchingToClip = -1;
    setTimeline(startTl);
    forceSeekMainVideo(srcPosAtPlayhead());
    toast("Clip deleted.");
  }

  private void applyCanvas() {
    box.post(new Runnable() {
      @Override
      public void run() {
        int aw = box.getWidth(), ah = box.getHeight();
        if (aw == 0 || ah == 0) return;
        int w = aw;
        int h = Math.round(w / aspect);
        if (h > ah) {
          h = ah;
          w = Math.round(h * aspect);
        }
        canvas.setLayoutParams(new FrameLayout.LayoutParams(w, h, Gravity.CENTER));
        applyTransforms();
      }
    });
  }

  private void setAspect(float ratio) {
    aspect = ratio;
    if (aspectBtn != null) aspectBtn.setText(ratio > 1f ? "16:9" : "9:16");
    applyCanvas();
  }

  private void addIcon(int res, float cx, float cy) {
    ImageView iv = new ImageView(this);
    iv.setImageResource(res);
    iv.setScaleType(ImageView.ScaleType.FIT_CENTER);
    int sz = (int) (0.024f * W);
    FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(sz, sz);
    lp.leftMargin = (int) (cx * W - sz / 2f);
    lp.topMargin = (int) (cy * H - sz / 2f);
    overlay.addView(iv, lp);
  }

  private int dpx(int v) {
    return Math.round(v * getResources().getDisplayMetrics().density);
  }

  private TextView dialogBtn(String text, int bg, int fg) {
    TextView b = new TextView(this);
    b.setText(text);
    b.setTextColor(fg);
    b.setTypeface(Typeface.DEFAULT_BOLD);
    b.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
    b.setGravity(Gravity.CENTER);
    b.setPadding(dpx(8), dpx(10), dpx(8), dpx(10));
    android.graphics.drawable.GradientDrawable g = new android.graphics.drawable.GradientDrawable();
    g.setColor(bg);
    g.setCornerRadius(dpx(8));
    b.setBackground(g);
    b.setClickable(true);
    return b;
  }

  private void goHome() {
    if (clips.isEmpty()) { openHome(); return; }
    final android.app.Dialog d = new android.app.Dialog(this);
    d.requestWindowFeature(android.view.Window.FEATURE_NO_TITLE);

    android.widget.LinearLayout root = new android.widget.LinearLayout(this);
    root.setOrientation(android.widget.LinearLayout.VERTICAL);
    root.setPadding(dpx(20), dpx(16), dpx(20), dpx(16));
    android.graphics.drawable.GradientDrawable bg = new android.graphics.drawable.GradientDrawable();
    bg.setColor(0xFF6B6E68);            // tile ka gray rang
    bg.setCornerRadius(dpx(14));
    bg.setStroke(dpx(2), 0xFFC3C3C3);
    root.setBackground(bg);

    TextView title = new TextView(this);
    title.setText("Home par jao?");
    title.setTextColor(0xFFFFFFFF);
    title.setTypeface(Typeface.DEFAULT_BOLD);
    title.setTextSize(TypedValue.COMPLEX_UNIT_SP, 18);
    root.addView(title);

    TextView msgView = new TextView(this);
    msgView.setText("Project save karna hai?");
    msgView.setTextColor(0xFFE6E6E6);
    msgView.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
    msgView.setPadding(0, dpx(6), 0, dpx(14));
    root.addView(msgView);

    android.widget.LinearLayout row = new android.widget.LinearLayout(this);
    row.setOrientation(android.widget.LinearLayout.HORIZONTAL);
    TextView cancel = dialogBtn("Cancel", 0xFF000000, 0xFFFFFFFF);
    TextView save = dialogBtn("Save", 0xFFC3C3C3, 0xFF000000);
    android.widget.LinearLayout.LayoutParams lp1 =
        new android.widget.LinearLayout.LayoutParams(0, android.view.ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
    lp1.rightMargin = dpx(6);
    android.widget.LinearLayout.LayoutParams lp2 =
        new android.widget.LinearLayout.LayoutParams(0, android.view.ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
    lp2.leftMargin = dpx(6);
    row.addView(cancel, lp1);
    row.addView(save, lp2);
    root.addView(row);

    cancel.setOnClickListener(new View.OnClickListener() {
      @Override
      public void onClick(View v) { d.dismiss(); }
    });
    save.setOnClickListener(new View.OnClickListener() {
      @Override
      public void onClick(View v) {
        if (saveProject()) {
          d.dismiss();
          toast("Project saved.");
          openHome();
        } else {
          toast("Could not save the project.");
        }
      }
    });

    d.setContentView(root);
    d.show();
    if (d.getWindow() != null) {
      d.getWindow().setBackgroundDrawable(new android.graphics.drawable.ColorDrawable(0));
      d.getWindow().setLayout((int) (0.40f * W), android.view.ViewGroup.LayoutParams.WRAP_CONTENT);
    }
  }

  private boolean saveProject() {
    ProjectSaver.Data d = new ProjectSaver.Data();
    d.videoUri = videoUri == null ? "" : videoUri.toString();
    for (Uri su : srcUris) d.sources.add(su.toString());
    d.aspect = aspect;
    d.canvasW = canvas != null ? canvas.getWidth() : 0;
    d.canvasH = canvas != null ? canvas.getHeight() : 0;
    d.totalMs = totalMs();
    d.playheadMs = tlTime;
    d.v1Muted = v1Muted;
    d.v1Volume = v1Volume;
    d.textPx = textOverlay != null ? textOverlay.getTextSize() : 0.05f * H;
    d.mainOffX = mainOffX;
    d.mainOffY = mainOffY;
    d.mainScale = mainScale;
    d.mainRot = mainRot;
    d.mainFlip = mainFlip;
    for (int[] c : clips) d.clips.add(new int[]{c[0], c[1], srcOf(c), transOf(c), c.length > 4 ? c[4] : 0});
    d.project = project;
    return ProjectSaver.save(this, d);
  }

  private void openHome() {
    handler.removeCallbacks(ticker);
    if (videoView != null) videoView.pause();
    for (LayerVideoView vv : layerVideos) vv.stopPlayback();
    Intent i = new Intent(this, HomeActivity.class);
    i.addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_SINGLE_TOP);
    startActivity(i);
    finish();
  }

  @Override
  public void onBackPressed() {
    if (trimPlateOpen) { setTrimPlateVisible(false); return; }
    if (opacityPanel != null) {
      closeOpacityPanel();
      return;
    }
    if (rotatePanel != null) {
      closeRotatePanel();
      return;
    }
    goHome();
  }

  private void pickLayer(String type, int code) {
    if (clips.isEmpty()) {
      toast("Add a main video from Media first.");
      return;
    }
    pickFile(type, code);
  }

  private void pickFile(String type, int code) {
    if ("audio/*".equals(type)) {
      Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT);
      i.addCategory(Intent.CATEGORY_OPENABLE);
      i.setType(type);
      i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION);
      startActivityForResult(i, code);
      return;
    }
    Intent picker = new Intent(this, MediaPickerActivity.class);
    picker.putExtra(MediaPickerActivity.EXTRA_FILTER,
        code == PICK_LAYER_VIDEO ? "video" : code == PICK_IMAGE ? "image" : "all");
    startActivityForResult(picker, code);
  }

  private void togglePlay() {
    if (clips.isEmpty()) {
      toast("Select a video from Media first.");
      return;
    }
    if (videoView.isPlaying()) {
      videoView.pause();
    } else {
      ensurePlaylist();
      if (tlTime >= totalMs() - 50) tlTime = 0;
      setTimeline(tlTime);
      long off = tlTime - clipStartTl(cur);
      if (videoView.clipIndex() != cur || Math.abs(videoView.clipPos() - off) > 200) {
        videoView.seekClip(cur, off);
      }
      switchingToClip = -1;
      videoView.play();
    }
  }

  @Override
  protected void onActivityResult(int requestCode, int resultCode, Intent data) {
    super.onActivityResult(requestCode, resultCode, data);
    if (resultCode != RESULT_OK || data == null || data.getData() == null) return;
    try {
      int grantFlags = data.getFlags() & Intent.FLAG_GRANT_READ_URI_PERMISSION;
      if (grantFlags != 0) getContentResolver().takePersistableUriPermission(data.getData(), grantFlags);
    } catch (Exception ignored) { }

    String pickedKind = data.getStringExtra(MediaPickerActivity.EXTRA_KIND);
    boolean pickedImage = (requestCode == PICK_VIDEO || requestCode == PICK_APPEND_VIDEO)
        && ("image".equals(pickedKind) || isImageSource(data.getData()));
    if (pickedImage) {
      addImageToV1Sequence(data.getData());
      return;
    }

    if (requestCode == PICK_VIDEO) {
      imageLayer.setVisibility(View.GONE);
      for (LayerVideoView vv : layerVideos) {
        vv.stopPlayback();
        canvas.removeView(vv);
      }
      layerVideos.clear();
      layerReadyMap.clear();
      layerMp.clear();
      activeImageUri = null;
      for (Project.Track track : project.tracks) {
        if (track.type == Project.TrackType.OVERLAY) {
          track.clips.clear();
        }
      }

      history.reset();
      switchingSrc = false;
      loadedSrc = 0;
      srcUris.clear();
      srcDurs.clear();
      extraFrames.clear();
      extraTimes.clear();
      clips.clear();
      frames.clear();
      frameTimes.clear();
      cur = 0;
      sel = -1;
      selOverlay = null;
      tlTime = 0;
      durationMs = 0;
      lastSeekTarget = -1;
      switchingToClip = -1;
      mainOffX = 0f;
      mainOffY = 0f;
      mainScale = 1f;
      mainRot = 0f;
      mainFlip = false;

      videoUri = data.getData();
      playlistKey = "";
      videoView.loadSingle(data.getData());
      loadThumbs(data.getData(), 0);
      toast("Video added.");

    } else if (requestCode == PICK_APPEND_VIDEO) {
      if (clips.isEmpty()) {
        toast("Select a video from Media first.");
        return;
      }
      Uri nu = data.getData();
      int ndur = (int) getMediaDurationMs(nu);
      if (ndur <= 0) {
        toast("Could not read this video.");
        return;
      }
      pauseMain();
      srcUris.add(nu);
      srcDurs.add(ndur);
      int nIdx = srcUris.size() - 1;
      int afterVideo = sel >= 0 && sel < clips.size() ? sel : Math.max(0, Math.min(cur, clips.size() - 1));
      int insertVideoAt = afterVideo + 1;
      clips.add(insertVideoAt, new int[]{0, ndur, nIdx, 0});
      loadThumbs(nu, nIdx);
      sel = insertVideoAt;
      cur = insertVideoAt;
      selOverlay = null;
      playlistKey = "";
      setTimeline(clipStartTl(insertVideoAt));
      if (tv != null) tv.invalidate();
      toast("Video added to V1.");

    } else if (requestCode == PICK_LAYER_VIDEO) {
      Uri u = data.getData();
      long srcDur = getMediaDurationMs(u);
      long left = Math.max(500L, totalMs() - tlTime);
      long dur = (srcDur > 0) ? Math.min(srcDur, left) : layerLen();

      Project.Clip k = new Project.Clip("Video Layer", u.toString(), tlTime, dur);
      k.sourceDurMs = srcDur;
      k.isImage = false;
      int nExisting = 0;
      for (Project.Track tr0 : project.tracks) {
        if (tr0.type == Project.TrackType.OVERLAY) nExisting += tr0.clips.size();
      }
      float cw = canvas.getWidth(), ch = canvas.getHeight();
      k.offX = ((nExisting % 3) - 1) * 0.30f * cw;
      k.offY = (((nExisting / 3) % 2 == 0) ? -0.22f : 0.22f) * ch;
      k.scale = 0.5f;

      Project.Track ot = project.getTrack(Project.TrackType.OVERLAY);
      if (ot != null) {
        ot.addClip(k);
        sel = -1;
        selOverlay = k;
        updateOverlays();
        if (tv != null) tv.invalidate();
        toast("Video layer added. Drag or resize it on the preview.");
      } else {
        toast("Overlay track not found.");
      }

    } else if (requestCode == PICK_IMAGE) {
      addImageLayer(data.getData());

    } else if (requestCode == PICK_AUDIO) {
      addMusic(data.getData());

    }
  }

  private void addImageLayer(Uri uri) {
    if (uri == null || clips.isEmpty()) {
      toast("Add a main video before adding an image layer.");
      return;
    }
    long total = totalMs();
    if (total < 500L) {
      toast("The V1 timeline is too short for an image layer.");
      return;
    }
    long start = Math.min((long) tlTime, Math.max(0L, total - 500L));
    long duration = Math.min(3000L, total - start);
    Project.Clip k = new Project.Clip("Image Layer", uri.toString(), start, duration);
    k.isImage = true;
    k.sourceDurMs = 0L;

    int existing = 0;
    for (Project.Track track : project.tracks) {
      if (track.type == Project.TrackType.OVERLAY) existing += track.clips.size();
    }
    float cw = canvas.getWidth(), ch = canvas.getHeight();
    k.offX = ((existing % 3) - 1) * 0.30f * cw;
    k.offY = (((existing / 3) % 2 == 0) ? -0.22f : 0.22f) * ch;
    k.scale = 0.5f;

    Project.Track overlayTrack = project.getTrack(Project.TrackType.OVERLAY);
    if (overlayTrack == null) {
      toast("Overlay track not found.");
      return;
    }
    overlayTrack.addClip(k);
    sel = -1;
    selOverlay = k;
    activeImageUri = null;
    updateOverlays();
    updateLayerToolVisibility();
    if (tv != null) tv.invalidate();
    toast("Image layer added. Drag or resize it on the preview.");
  }

  private void addImageToV1Sequence(Uri uri) {
    if (uri == null) return;
    pauseMain();
    final int imageDuration = 10000;
    int sourceIndex = srcUris.size();
    srcUris.add(uri);
    srcDurs.add(imageDuration);

    int insertAt;
    if (clips.isEmpty()) {
      insertAt = 0;
      clips.add(new int[]{0, imageDuration, sourceIndex, 0, 1});
      durationMs = imageDuration;
      cur = 0;
      sel = 0;
      tlTime = 0;
    } else {
      int after = sel >= 0 && sel < clips.size() ? sel : Math.max(0, Math.min(cur, clips.size() - 1));
      insertAt = after + 1;
      clips.add(insertAt, new int[]{0, imageDuration, sourceIndex, 0, 1});
      sel = insertAt;
      cur = insertAt;
      tlTime = clipStartTl(insertAt);
    }

    selOverlay = null;
    playlistKey = "";
    activeV1ImageUri = null;
    ensurePlaylist();
    setTimeline(tlTime);
    loadThumbs(uri, sourceIndex);
    saveProject();
    if (tv != null) tv.invalidate();
    toast("10-second image added after the selected V1 clip.");
  }

  private void roundPill(TextView t, int color) {
    android.graphics.drawable.GradientDrawable g = new android.graphics.drawable.GradientDrawable();
    g.setColor(color);
    g.setCornerRadius(0.02f * H);
    t.setBackground(g);
  }

  private TextView makeText(int bg, int fg, float top, float bottom) {
    TextView t = new TextView(this);
    t.setBackgroundColor(bg);
    t.setTextColor(fg);
    t.setGravity(Gravity.CENTER);
    t.setTypeface(Typeface.DEFAULT_BOLD);
    t.setSingleLine(true);
    t.setTextSize(TypedValue.COMPLEX_UNIT_PX, (bottom - top) * H * 0.55f);
    return t;
  }

  private void place(View v, float l, float t, float r, float b) {
    FrameLayout.LayoutParams p = new FrameLayout.LayoutParams(
        (int) ((r - l) * W), (int) ((b - t) * H));
    p.leftMargin = (int) (l * W);
    p.topMargin = (int) (t * H);
    overlay.addView(v, p);
  }

  private void stripBtn(int id, final Runnable action) {
    View v = findViewById(id);
    if (v == null) return;
    v.setOnClickListener(new View.OnClickListener() {
      @Override
      public void onClick(View view) {
        if (clips.isEmpty()) {
          toast("Select a video from Media first.");
          return;
        }
        if (sel < 0 && selOverlay == null) {
          toast("Select a clip or layer on the timeline first.");
          return;
        }
        action.run();
      }
    });
  }

  private void freezeFrame() {
    final Uri freezeUri = currentSourceUri();
    if (freezeUri == null) {
      toast("Select a video from Media first.");
      return;
    }
    final int posMs = srcPosAtPlayhead();
    final int atTl = tlTime;
    final long len = Math.max(500L, Math.min(2000L, (long) (totalMs() - tlTime)));
    toast("Creating freeze frame...");
    new Thread(new Runnable() {
      @Override
      public void run() {
        String path = null;
        MediaMetadataRetriever r = new MediaMetadataRetriever();
        try {
          r.setDataSource(MainActivity.this, freezeUri);
          Bitmap bm = r.getFrameAtTime(posMs * 1000L,
              MediaMetadataRetriever.OPTION_CLOSEST);
          if (bm != null) {
            java.io.File f = new java.io.File(getCacheDir(),
                "freeze_" + System.currentTimeMillis() + ".jpg");
            java.io.FileOutputStream os = new java.io.FileOutputStream(f);
            bm.compress(Bitmap.CompressFormat.JPEG, 92, os);
            os.close();
            path = f.getAbsolutePath();
          }
        } catch (Exception e) {
          path = null;
        } finally {
          try { r.release(); } catch (Exception ignored) { }
        }
        final String result = path;
        runOnUiThread(new Runnable() {
          @Override
          public void run() {
            if (result == null) {
              toast("Could not create freeze frame.");
              return;
            }
            Project.Clip k = new Project.Clip("Freeze",
                Uri.fromFile(new java.io.File(result)).toString(), atTl, len);
            k.isImage = true;
            k.scale = 1f;
            Project.Track ot = project.getTrack(Project.TrackType.OVERLAY);
            if (ot == null) return;
            ot.addClip(k);
            sel = -1;
            selOverlay = k;
            updateOverlays();
            if (tv != null) tv.invalidate();
            toast("Freeze frame added.");
          }
        });
      }
    }).start();
  }

  // Keep the recorder overlay above the editor while leaving the bottom toolbar in its own position.
  private void setMicPanelVisible(boolean visible) {
    int state = visible ? View.VISIBLE : View.GONE;
    if (micPanel != null) micPanel.setVisibility(state);
    if (micTimerToggle != null) micTimerToggle.setVisibility(state);
    if (micCloseButton != null) micCloseButton.setVisibility(state);
    if (micDeleteButton != null) micDeleteButton.setVisibility(state);
    if (micMeter != null) micMeter.setVisibility(state);
    if (micCountdownText != null) micCountdownText.setVisibility(state);
    if (micElapsedText != null) micElapsedText.setVisibility(state);
    if (micRecordButton != null) micRecordButton.setVisibility(state);
    if (micStatusText != null) micStatusText.setVisibility(state);
    // Keep the mic popup above the editor controls, as in the earlier layout.
    if (visible) {
      if (micPanel != null) micPanel.bringToFront();
      if (micTimerToggle != null) micTimerToggle.bringToFront();
      if (micCloseButton != null) micCloseButton.bringToFront();
      if (micDeleteButton != null) micDeleteButton.bringToFront();
      if (micMeter != null) micMeter.bringToFront();
      if (micCountdownText != null) micCountdownText.bringToFront();
      if (micElapsedText != null) micElapsedText.bringToFront();
      if (micRecordButton != null) micRecordButton.bringToFront();
      if (micStatusText != null) micStatusText.bringToFront();
      // Ensure the timer icon is the topmost visible control in the popup header.
      if (micTimerToggle != null) micTimerToggle.bringToFront();
    }
  }

  private void buildMicRecorderPanel() {
    android.content.SharedPreferences micPrefs = getPreferences(MODE_PRIVATE);
    // One-time migration: show the supplied blue Timer ON PNG after this UI update,
    // even if an older app version had previously saved Timer OFF.
    if (!micPrefs.getBoolean("mic_timer_png_migration_v1", false)) {
      micPrefs.edit()
          .putBoolean("mic_timer_enabled", true)
          .putBoolean("mic_timer_png_migration_v1", true)
          .apply();
    }
    micTimerEnabled = micPrefs.getBoolean("mic_timer_enabled", true);
    android.graphics.drawable.GradientDrawable panelBg = new android.graphics.drawable.GradientDrawable();
    panelBg.setColor(0xFF050505);
    panelBg.setCornerRadius(0.035f * H);
    micPanel = new View(this);
    micPanel.setBackground(panelBg);
    // Consume touches inside the popup so covered editor buttons cannot receive clicks.
    micPanel.setClickable(true);
    micPanel.setFocusable(true);
    micPanel.setOnTouchListener(new View.OnTouchListener() {
      @Override public boolean onTouch(View v, android.view.MotionEvent event) {
        return true;
      }
    });
    placeMic(micPanel, 0.695f, 0.010f, 0.995f, 0.600f);
    micPanel.setVisibility(View.GONE);

    micTimerToggle = new ImageView(this);
    micTimerToggle.setScaleType(ImageView.ScaleType.FIT_CENTER);
    micTimerToggle.setImageResource(micTimerEnabled ? R.drawable.mic_timer_on : R.drawable.mic_timer_off);
    // Use the supplied PNG exactly as provided: no added background, tint or padding.
    micTimerToggle.setBackgroundColor(0x00000000);
    micTimerToggle.setPadding(0, 0, 0, 0);
    micTimerToggle.setContentDescription("Microphone timer on/off");
    if (android.os.Build.VERSION.SDK_INT >= 21) micTimerToggle.setElevation(dpx(12));
    // Match the reference popup header: timer at far left, Delete beside it.
    placeMic(micTimerToggle, 0.710f, 0.028f, 0.751f, 0.118f);
    micTimerToggle.setOnClickListener(new View.OnClickListener() {
      @Override public void onClick(View v) {
        micTimerEnabled = !micTimerEnabled;
        getPreferences(MODE_PRIVATE).edit().putBoolean("mic_timer_enabled", micTimerEnabled).apply();
        refreshMicPanel();
      }
    });

    micCloseButton = new TextView(this);
    ((TextView) micCloseButton).setText("×");
    ((TextView) micCloseButton).setTextColor(0xFFFFFFFF);
    ((TextView) micCloseButton).setTextSize(TypedValue.COMPLEX_UNIT_PX, 0.075f * H);
    ((TextView) micCloseButton).setGravity(Gravity.CENTER);
    ((TextView) micCloseButton).setBackground(circleBg(0xFF303030));
    placeMic(micCloseButton, 0.939f, 0.028f, 0.979f, 0.112f);
    micCloseButton.setOnClickListener(new View.OnClickListener() {
      @Override public void onClick(View v) { setMicPanelVisible(false); }
    });

    // Duplicate the existing Delete control inside the microphone popup.
    // The original editor Delete button remains in its original position.
    micDeleteButton = new ImageView(this);
    micDeleteButton.setScaleType(ImageView.ScaleType.FIT_CENTER);
    micDeleteButton.setImageResource(R.drawable.delete_off);
    micDeleteButton.setBackgroundColor(0x00000000);
    placeMic(micDeleteButton, 0.765f, 0.028f, 0.806f, 0.118f);
    micDeleteButton.setOnClickListener(new View.OnClickListener() {
      @Override public void onClick(View v) {
        if (delBtn != null) delBtn.performClick();
        updateDeleteBtn();
      }
    });

    micMeter = new AudioLevelMeter(this);
    placeMic(micMeter, 0.724f, 0.155f, 0.795f, 0.492f);

    micCountdownText = new TextView(this);
    micCountdownText.setText("3");
    micCountdownText.setTextColor(0xFFFFFFFF);
    micCountdownText.setTextSize(TypedValue.COMPLEX_UNIT_PX, 0.115f * H);
    micCountdownText.setGravity(Gravity.CENTER);
    placeMic(micCountdownText, 0.845f, 0.185f, 0.935f, 0.325f);

    micElapsedText = new TextView(this);
    micElapsedText.setText("00:00");
    micElapsedText.setTextColor(0xFFFFFFFF);
    micElapsedText.setTextSize(TypedValue.COMPLEX_UNIT_PX, 0.035f * H);
    micElapsedText.setGravity(Gravity.CENTER);
    placeMic(micElapsedText, 0.795f, 0.445f, 0.862f, 0.515f);

    micRecordButton = new ImageView(this);
    micRecordButton.setScaleType(ImageView.ScaleType.FIT_CENTER);
    micRecordButton.setBackgroundColor(0x00000000);
    micRecordButton.setImageResource(R.drawable.mic_record_button);
    placeMic(micRecordButton, 0.875f, 0.380f, 0.944f, 0.525f);
    micRecordButton.setOnClickListener(new View.OnClickListener() {
      @Override public void onClick(View v) { onMicRecordPressed(); }
    });

    micStatusText = new TextView(this);
    micStatusText.setTextColor(0xFFBDBDBD);
    micStatusText.setTextSize(TypedValue.COMPLEX_UNIT_PX, 0.020f * H);
    micStatusText.setGravity(Gravity.CENTER);
    placeMic(micStatusText, 0.795f, 0.525f, 0.944f, 0.580f);
    refreshMicPanel();
    setMicPanelVisible(false);
  }

  private void placeMic(View v, float l, float t, float r, float b) {
    FrameLayout host = (FrameLayout) findViewById(android.R.id.content);
    FrameLayout.LayoutParams p = new FrameLayout.LayoutParams(
        (int) ((r - l) * W), (int) ((b - t) * H));
    p.leftMargin = (int) (l * W);
    p.topMargin = (int) (t * H);
    host.addView(v, p);
  }

  private android.graphics.drawable.GradientDrawable circleBg(int color) {
    android.graphics.drawable.GradientDrawable d = new android.graphics.drawable.GradientDrawable();
    d.setShape(android.graphics.drawable.GradientDrawable.OVAL);
    d.setColor(color);
    return d;
  }

  private android.graphics.drawable.GradientDrawable recordButtonBg(boolean recording) {
    android.graphics.drawable.GradientDrawable d = new android.graphics.drawable.GradientDrawable();
    d.setShape(android.graphics.drawable.GradientDrawable.OVAL);
    d.setColor(recording ? 0xFFB71C1C : 0xFFEF382B);
    d.setStroke(Math.max(3, dpx(3)), 0xFFFFFFFF);
    return d;
  }

  private void refreshMicPanel() {
    if (micTimerToggle != null) {
      micTimerToggle.setImageResource(micTimerEnabled ? R.drawable.mic_timer_on : R.drawable.mic_timer_off);
      micTimerToggle.setBackgroundColor(0x00000000);
      micTimerToggle.setVisibility(micPanel != null && micPanel.getVisibility() == View.VISIBLE ? View.VISIBLE : View.GONE);
    }
    if (micRecordButton != null) micRecordButton.setImageResource(
        micRecording ? R.drawable.mic_stop_button : R.drawable.mic_record_button);
    if (micCountdownText != null && !micCountdownRunning) micCountdownText.setText(micRecording ? "REC" : (micTimerEnabled ? "3" : "●"));
    if (micStatusText != null) {
      micStatusText.setText(micRecording ? "● Recording" : (micTimerEnabled ? "Timer ON • Ready" : "Timer OFF • Ready"));
      micStatusText.setTextColor(micRecording ? 0xFFFF5252 : 0xFFBDBDBD);
    }
  }

  private void onMicRecordPressed() {
    if (!micRecording && (clips == null || clips.isEmpty())) {
      toast("Add a video to V1 first.");
      return;
    }
    if (micRecording || micCountdownRunning) {
      micCountdownRunning = false;
      micHandler.removeCallbacks(micCountdownTick);
      stopMicRecording();
      return;
    }
    if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
      requestPermissions(new String[]{Manifest.permission.RECORD_AUDIO}, 71);
      return;
    }
    if (micTimerEnabled) {
      micCountdownRunning = true;
      micCountdownValue = 3;
      micCountdownText.setText("3");
      micStatusText.setText("Starting in 3...");
      micHandler.postDelayed(micCountdownTick, 1000L);
    } else {
      startMicRecordingNow();
    }
  }

  @Override
  public void onRequestPermissionsResult(int requestCode, String[] permissions, int[] grantResults) {
    super.onRequestPermissionsResult(requestCode, permissions, grantResults);
    if (requestCode == 71 && grantResults.length > 0 && grantResults[0] == PackageManager.PERMISSION_GRANTED) {
      onMicRecordPressed();
    } else if (requestCode == 71) {
      toast("Please allow microphone permission.");
    }
  }

  private void startMicRecordingNow() {
    if (micRecording) return;
    if (clips == null || clips.isEmpty()) {
      micCountdownRunning = false;
      micHandler.removeCallbacks(micCountdownTick);
      toast("Add a video to V1 first.");
      refreshMicPanel();
      return;
    }
    java.io.File folder = getExternalFilesDir(android.os.Environment.DIRECTORY_MUSIC);
    if (folder == null) folder = getFilesDir();
    if (!folder.exists()) folder.mkdirs();
    java.io.File output = new java.io.File(folder, "Zatt_Voice_" + System.currentTimeMillis() + ".m4a");
    try {
      if (android.os.Build.VERSION.SDK_INT >= 31) micRecorder = new MediaRecorder(this);
      else micRecorder = new MediaRecorder();
      micRecorder.setAudioSource(MediaRecorder.AudioSource.MIC);
      micRecorder.setOutputFormat(MediaRecorder.OutputFormat.MPEG_4);
      micRecorder.setAudioEncoder(MediaRecorder.AudioEncoder.AAC);
      micRecorder.setAudioSamplingRate(44100);
      micRecorder.setAudioEncodingBitRate(128000);
      micRecorder.setOutputFile(output.getAbsolutePath());
      micRecorder.prepare();
      micRecorder.start();
      micOutputPath = output.getAbsolutePath();
      micPreviousV1Muted = v1Muted;
      micRecording = true;
      micRecordingStartedAt = SystemClock.elapsedRealtime();
      addLiveVoiceLayer(output);
      // Lock preview to the playhead and silence every editor playback source while recording.
      if (videoView != null && !clips.isEmpty()) {
        ensurePlaylist();
        setTimeline(tlTime);
        long offset = tlTime - clipStartTl(cur);
        if (videoView.clipIndex() != cur || Math.abs(videoView.clipPos() - offset) > 80L) {
          videoView.seekClip(cur, offset);
        }
        videoView.setVolume(0f);
        if (musicPlayer != null) {
          try {
            if (musicPlayer.isPlaying()) musicPlayer.pause();
            musicPlayer.setVolume(0f, 0f);
          } catch (Exception ignored) { }
        }
        videoView.play();
      }
      micElapsedText.setText("00:00");
      micCountdownText.setText("REC");
      micMeter.setLevel(0.08f);
      refreshMicPanel();
      micHandler.post(micLevelTick);
      toast("Recording started.");
    } catch (Exception e) {
      releaseMicRecorder(false);
      toast("Recording could not start. Check the microphone.");
    }
  }

  private void addLiveVoiceLayer(java.io.File output) {
    Project.Track audioTrack = project.getTrack(Project.TrackType.AUDIO);
    if (audioTrack == null) return;
    micTimelineClip = new Project.Clip("Voice", Uri.fromFile(output).toString(), tlTime, 100L);
    micTimelineClip.sourceDurMs = 0L;
    audioTrack.addClip(micTimelineClip);
    if (tv != null) tv.invalidate();
  }

  private void finishLiveVoiceLayer(Uri uri) {
    long duration = getMediaDurationMs(uri);
    if (micTimelineClip != null) {
      if (duration > 0) micTimelineClip.durationMs = duration;
      micTimelineClip.sourceDurMs = Math.max(0L, micTimelineClip.durationMs);
      micTimelineClip.uri = uri.toString();
      micTimelineClip = null;
    }
    // Prepare the recorded voice separately from the optional background-music player.
    if (voicePlayer != null) {
      try { voicePlayer.release(); } catch (Exception ignored) { }
      voicePlayer = null;
    }
    voiceReady = false;
    voicePlayerClip = null;
    try {
      final Project.Clip recordedClip = latestVoiceClip();
      if (recordedClip != null) {
        voicePlayer = new MediaPlayer();
        voicePlayer.setDataSource(this, uri);
        voicePlayer.setOnPreparedListener(new MediaPlayer.OnPreparedListener() {
          @Override public void onPrepared(MediaPlayer mp) {
            voicePlayerClip = recordedClip;
            voiceReady = true;
          }
        });
        voicePlayer.setOnErrorListener(new MediaPlayer.OnErrorListener() {
          @Override public boolean onError(MediaPlayer mp, int what, int extra) {
            voiceReady = false;
            return true;
          }
        });
        voicePlayer.prepareAsync();
      }
    } catch (Exception e) {
      if (voicePlayer != null) {
        try { voicePlayer.release(); } catch (Exception ignored) { }
        voicePlayer = null;
      }
      voiceReady = false;
    }
    if (tv != null) tv.invalidate();
    saveProject();
    toast("Voice layer added to the timeline.");
  }

  private Project.Clip latestVoiceClip() {
    Project.Track track = project.getTrack(Project.TrackType.AUDIO);
    if (track == null) return null;
    for (int i = track.clips.size() - 1; i >= 0; i--) {
      Project.Clip clip = track.clips.get(i);
      if (clip.name != null && clip.name.startsWith("Voice")) return clip;
    }
    return null;
  }

  private void syncVoicePlayback(boolean playing) {
    if (voicePlayer == null || !voiceReady || voicePlayerClip == null) return;
    try {
      long offset = tlTime - voicePlayerClip.startMs;
      boolean inside = offset >= 0 && offset < voicePlayerClip.durationMs;
      if (micRecording || !playing || !inside) {
        if (voicePlayer.isPlaying()) voicePlayer.pause();
        return;
      }
      int target = (int) (offset + voicePlayerClip.trimInMs);
      voicePlayer.setVolume(voicePlayerClip.volume, voicePlayerClip.volume);
      if (!voicePlayer.isPlaying()) {
        voicePlayer.seekTo(Math.max(0, target));
        voicePlayer.start();
      } else if (Math.abs(voicePlayer.getCurrentPosition() - target) > 250) {
        voicePlayer.seekTo(Math.max(0, target));
      }
    } catch (IllegalStateException ignored) { }
  }

  private void stopMicRecording() {
    if (micRecording) {
      try { micRecorder.stop(); } catch (Exception ignored) { }
      micRecording = false;
      micHandler.removeCallbacks(micLevelTick);
      // Stop preview at the captured endpoint; the playhead must not keep moving.
      pauseMain();
      wasPlaying = false;
      for (LayerVideoView layerVideo : layerVideos) {
        try { if (layerVideo.isPlaying()) layerVideo.pause(); } catch (Exception ignored) { }
      }
      if (musicPlayer != null) {
        try {
          if (musicPlayer.isPlaying()) musicPlayer.pause();
          Project.Clip activeMusic = musicClip();
          float restoreMusicVolume = activeMusic == null ? 1f : activeMusic.volume;
          musicPlayer.setVolume(restoreMusicVolume, restoreMusicVolume);
        } catch (Exception ignored) { }
      }
      if (videoView != null) videoView.setVolume(micPreviousV1Muted ? 0f : 1f);
      releaseMicRecorder(true);
      if (micMeter != null) micMeter.setLevel(0f);
      refreshMicPanel();
      updateOverlays();
      if (micOutputPath != null) {
        finishLiveVoiceLayer(Uri.fromFile(new java.io.File(micOutputPath)));
        micOutputPath = null;
      }
    } else {
      releaseMicRecorder(false);
      refreshMicPanel();
    }
  }

  private void releaseMicRecorder(boolean keepFile) {
    if (micRecorder != null) {
      try { micRecorder.reset(); } catch (Exception ignored) { }
      try { micRecorder.release(); } catch (Exception ignored) { }
      micRecorder = null;
    }
    if (!keepFile && micOutputPath != null) {
      try { new java.io.File(micOutputPath).delete(); } catch (Exception ignored) { }
      micOutputPath = null;
    }
  }

  private static class AudioLevelMeter extends View {
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private float level = 0f;
    AudioLevelMeter(Context context) { super(context); }
    void setLevel(float value) { level = Math.max(0f, Math.min(1f, value)); invalidate(); }
    @Override protected void onDraw(Canvas canvas) {
      super.onDraw(canvas);
      int bars = 36;
      float colW = getWidth() * 0.28f;
      float gap = getWidth() * 0.20f;
      float barH = getHeight() / (bars * 1.55f);
      for (int col = 0; col < 2; col++) {
        for (int i = 0; i < bars; i++) {
          float strength = (float) i / (bars - 1);
          boolean lit = strength <= level * 1.18f;
          paint.setColor(!lit ? 0xFF252525 : (strength > 0.78f ? 0xFFFF2424 : strength > 0.55f ? 0xFFFFD52A : 0xFF18E64B));
          float left = col * (colW + gap);
          float top = getHeight() - (i + 1) * (barH * 1.55f);
          canvas.drawRoundRect(left, top, left + colW, top + barH, 3f, 3f, paint);
        }
      }
    }
  }

  private void msg(int id, final String text) {
    View v = findViewById(id);
    if (v == null) return;
    v.setOnClickListener(new View.OnClickListener() {
      @Override
      public void onClick(View view) { toast(text); }
    });
  }

  private void toast(String s) {
    Toast.makeText(this, s, Toast.LENGTH_SHORT).show();
  }

  private String fmt(int ms) {
    if (ms < 0) ms = 0;
    return String.format(Locale.US, "%02d.%02d.%02d",
        ms / 60000, (ms / 1000) % 60, (ms % 1000) / 10);
  }
}

// END OF FILE
