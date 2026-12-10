package com.classiceditor.app;

import android.content.Context;
import android.media.MediaMetadataRetriever;
import android.os.Handler;
import android.os.Looper;

import androidx.media3.common.Effect;
import androidx.media3.common.MediaItem;
import androidx.media3.common.MimeTypes;
import androidx.media3.common.audio.AudioProcessor;
import androidx.media3.effect.Presentation;
import androidx.media3.transformer.Composition;
import androidx.media3.transformer.DefaultEncoderFactory;
import androidx.media3.transformer.EditedMediaItem;
import androidx.media3.transformer.EditedMediaItemSequence;
import androidx.media3.transformer.Effects;
import androidx.media3.transformer.ExportException;
import androidx.media3.transformer.ExportResult;
import androidx.media3.transformer.ProgressHolder;
import androidx.media3.transformer.Transformer;
import androidx.media3.transformer.VideoEncoderSettings;

import android.content.ContentValues;
import android.net.Uri;
import android.os.Build;
import android.provider.MediaStore;

import java.io.FileInputStream;
import java.io.OutputStream;
import java.io.File;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.TreeMap;
import java.util.List;

/**
 * Render (Step 5): V1 ke clips + video ki apni awaaz + music (jahan shuru hota hai wahin se).
 * Layers, text, effects, fps, music ka volume aur zoom/move abhi nahi lagte (agle steps).
 */
public class Exporter {

    public static class Config {
        public String name = "vidzok_001";   // output file ka naam (bina .mp4)
        public int height = 1080;            // 2160 (4K), 1440 (2K), 1080, 720, 480
        public int fps = 30;                 // abhi lagta nahi (agle step me)
        public int bitrateMbps = 10;
    }

    public interface Callback {
        void onProgress(int percent);
        void onDone(File file);
        void onError(String message);
    }

    private Transformer transformer;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private boolean running = false;
    private File outFile;
    public String note = "";      // export ke baad dikhane layak baat (jaise awaaz band kyun hui)

    public static String describe(ProjectData p) {
        if (p == null) return "Project data nahi mila";
        return p.summary();
    }

    public boolean isRunning() {
        return running;
    }

    /** Main thread par hi chalana hai */
    public void start(Context ctx, ProjectData p, Config cfg, File out, final Callback cb) {
        if (running) return;
        if (p == null || p.clips.isEmpty()) {
            cb.onError("Export ke liye video nahi hai");
            return;
        }
        outFile = out;
        if (out.exists()) out.delete();

        // resolution: height "shorter side" maani jaati hai (portrait me width)
        int outW, outH;
        if (p.aspect >= 1f) {
            outH = cfg.height;
            outW = Math.round(cfg.height * p.aspect);
        } else {
            outW = cfg.height;
            outH = Math.round(cfg.height / p.aspect);
        }
        outW = (outW / 2) * 2;
        outH = (outH / 2) * 2;

        // awaaz: tabhi rakho jab V1 me use hone wali saari videos me awaaz ho
        note = "";
        boolean keepAudio = true;
        boolean[] checked = new boolean[p.sources.size()];
        for (ProjectData.VClip c : p.clips) {
            int si = (c.srcIndex < 0 || c.srcIndex >= p.sources.size()) ? 0 : c.srcIndex;
            if (checked[si]) continue;
            checked[si] = true;
            if (!hasAudio(ctx, p.sources.get(si))) keepAudio = false;
        }
        if (!keepAudio) note = "Kuch video me awaaz nahi thi, isliye awaaz band rakhi";

        List<EditedMediaItem> items = new ArrayList<EditedMediaItem>();
        for (ProjectData.VClip c : p.clips) {
            int si = c.srcIndex;
            if (si < 0 || si >= p.sources.size()) si = 0;
            MediaItem.ClippingConfiguration cc = new MediaItem.ClippingConfiguration.Builder()
                    .setStartPositionMs(c.srcStartMs)
                    .setEndPositionMs(c.srcEndMs)
                    .build();
            MediaItem mi = new MediaItem.Builder()
                    .setUri(Uri.parse(p.sources.get(si)))
                    .setClippingConfiguration(cc)
                    .build();
            List<AudioProcessor> noAudio = new ArrayList<AudioProcessor>();
            List<Effect> video = new ArrayList<Effect>();
            video.add(Presentation.createForWidthAndHeight(outW, outH, Presentation.LAYOUT_SCALE_TO_FIT));
            items.add(new EditedMediaItem.Builder(mi)
                    .setRemoveAudio(!keepAudio)
                    .setEffects(new Effects(noAudio, video))
                    .build());
        }

        EditedMediaItemSequence sequence = new EditedMediaItemSequence(items);
        List<EditedMediaItemSequence> sequences = new ArrayList<EditedMediaItemSequence>();
        sequences.add(sequence);

        // ---- music: har row (lane) ek alag audio sequence, shuru hone ke time tak khaali jagah (gap) ----
        long totalMs = 0;
        for (ProjectData.VClip c : p.clips) totalMs += c.lengthMs();
        TreeMap<Integer, List<ProjectData.Layer>> byLane = new TreeMap<Integer, List<ProjectData.Layer>>();
        for (ProjectData.Layer l : p.layers) {
            if (!"AUDIO".equals(l.type) || l.uri == null || l.uri.length() == 0) continue;
            List<ProjectData.Layer> list = byLane.get(l.lane);
            if (list == null) {
                list = new ArrayList<ProjectData.Layer>();
                byLane.put(l.lane, list);
            }
            list.add(l);
        }
        int musicCount = 0;
        boolean forceAudio = false;        // music shuru me khaali jagah ke baad aaye to zaruri
        for (List<ProjectData.Layer> lane : byLane.values()) {
            Collections.sort(lane, new Comparator<ProjectData.Layer>() {
                @Override
                public int compare(ProjectData.Layer a, ProjectData.Layer b) {
                    return a.startMs < b.startMs ? -1 : (a.startMs > b.startMs ? 1 : 0);
                }
            });
            EditedMediaItemSequence.Builder mb = new EditedMediaItemSequence.Builder(new EditedMediaItem[0]);
            long pos = 0;
            boolean any = false;
            for (ProjectData.Layer l : lane) {
                long start = Math.max(l.startMs, pos);
                long end = Math.min(l.startMs + l.durationMs, totalMs);
                if (end - start < 100) continue;
                long trimIn = l.trimInMs + (start - l.startMs);
                long trimOut = trimIn + (end - start);
                if (l.sourceDurMs > 0 && trimOut > l.sourceDurMs) {
                    trimOut = l.sourceDurMs;
                    end = start + (trimOut - trimIn);
                    if (end - start < 100) continue;
                }
                if (start > pos) {
                    mb.addGap((start - pos) * 1000L);              // microsecond
                    if (!any) forceAudio = true;
                }
                MediaItem.ClippingConfiguration mcc = new MediaItem.ClippingConfiguration.Builder()
                        .setStartPositionMs(trimIn)
                        .setEndPositionMs(trimOut)
                        .build();
                MediaItem mmi = new MediaItem.Builder()
                        .setUri(Uri.parse(l.uri))
                        .setClippingConfiguration(mcc)
                        .build();
                mb.addItem(new EditedMediaItem.Builder(mmi).build());
                pos = end;
                any = true;
                musicCount++;
            }
            if (any) sequences.add(mb.build());
        }
        if (musicCount > 0) {
            note = (note.length() > 0 ? note + ". " : "") + musicCount + " music judi";
        }

        Composition composition = new Composition.Builder(sequences)
                .experimentalSetForceAudioTrack(forceAudio)
                .build();

        VideoEncoderSettings enc = new VideoEncoderSettings.Builder()
                .setBitrate(cfg.bitrateMbps * 1000000)
                .build();

        transformer = new Transformer.Builder(ctx)
                .setVideoMimeType(MimeTypes.VIDEO_H264)
                .setEncoderFactory(new DefaultEncoderFactory.Builder(ctx)
                        .setRequestedVideoEncoderSettings(enc)
                        .build())
                .addListener(new Transformer.Listener() {
                    @Override
                    public void onCompleted(Composition composition, ExportResult exportResult) {
                        running = false;
                        handler.removeCallbacksAndMessages(null);
                        cb.onDone(outFile);
                    }

                    @Override
                    public void onError(Composition composition, ExportResult exportResult,
                                        ExportException exportException) {
                        running = false;
                        handler.removeCallbacksAndMessages(null);
                        if (outFile != null && outFile.exists()) outFile.delete();
                        cb.onError("Export fail: " + exportException.getMessage());
                    }
                })
                .build();

        running = true;
        transformer.start(composition, out.getAbsolutePath());
        pollProgress(cb);
    }

    private static boolean hasAudio(Context ctx, String uri) {
        MediaMetadataRetriever r = new MediaMetadataRetriever();
        try {
            r.setDataSource(ctx, Uri.parse(uri));
            return "yes".equals(r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_HAS_AUDIO));
        } catch (Exception e) {
            return false;
        } finally {
            try { r.release(); } catch (Exception ignored) { }
        }
    }

    private void pollProgress(final Callback cb) {
        handler.postDelayed(new Runnable() {
            @Override
            public void run() {
                if (!running || transformer == null) return;
                ProgressHolder holder = new ProgressHolder();
                int state = transformer.getProgress(holder);
                if (state == Transformer.PROGRESS_STATE_AVAILABLE) {
                    cb.onProgress(holder.progress);
                }
                pollProgress(cb);
            }
        }, 300);
    }

    public void cancel() {
        if (!running) return;
        running = false;
        handler.removeCallbacksAndMessages(null);
        if (transformer != null) transformer.cancel();
        if (outFile != null && outFile.exists()) outFile.delete();
    }

    /** Bani hui video ko gallery (Movies/ClassicEditor) me copy karta hai. Android 10+ par kaam karta hai. */
    public static boolean saveToGallery(Context ctx, File f) {
        if (f == null || !f.exists()) return false;
        if (Build.VERSION.SDK_INT < 29) return false;
        try {
            ContentValues v = new ContentValues();
            v.put(MediaStore.Video.Media.DISPLAY_NAME, f.getName());
            v.put(MediaStore.Video.Media.MIME_TYPE, "video/mp4");
            v.put(MediaStore.Video.Media.RELATIVE_PATH, "Movies/ClassicEditor");
            Uri dst = ctx.getContentResolver().insert(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, v);
            if (dst == null) return false;
            OutputStream os = ctx.getContentResolver().openOutputStream(dst);
            if (os == null) return false;
            FileInputStream in = new FileInputStream(f);
            byte[] buf = new byte[65536];
            int n;
            while ((n = in.read(buf)) > 0) os.write(buf, 0, n);
            in.close();
            os.close();
            return true;
        } catch (Exception e) {
            return false;
        }
    }
}
