package com.classiceditor.app;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.Typeface;
import android.text.Layout;
import android.text.StaticLayout;
import android.text.TextPaint;
import android.media.MediaMetadataRetriever;
import android.os.Handler;
import android.os.Looper;

import androidx.media3.common.Effect;
import androidx.media3.common.MediaItem;
import androidx.media3.common.MimeTypes;
import androidx.media3.common.audio.AudioProcessor;
import androidx.media3.effect.BitmapOverlay;
import androidx.media3.effect.FrameDropEffect;
import androidx.media3.effect.OverlayEffect;
import androidx.media3.effect.OverlaySettings;
import androidx.media3.effect.Presentation;
import androidx.media3.effect.ScaleAndRotateTransformation;
import androidx.media3.effect.TextureOverlay;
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
import com.google.common.collect.ImmutableList;

import java.io.File;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.TreeMap;
import java.util.List;

/**
 * Render: V1 clips, audio, music, overlays, transforms and selectable output frame rate.
 */
public class Exporter {

    public static class Config {
        public String name = "vidzok_001";   // output file ka naam (bina .mp4)
        public int height = 1080;            // 2160 (4K), 1440 (2K), 1080, 720, 480
        public int fps = 30;                 // output ka maximum target FPS (24/30/60)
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
    private boolean forceMedia3Once = false;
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

        // FFmpeg handles the multi-track video/image/audio graph. Text/effect
        // projects stay on the existing Media3 path until equivalent filters exist.
        boolean useMedia3 = forceMedia3Once;
        forceMedia3Once = false;
        if (!useMedia3 && FfmpegRenderer.canRender(p)) {
            running = true;
            FfmpegRenderer.start(ctx, p, cfg, out, new FfmpegRenderer.Callback() {
                @Override public void onProgress(int percent) {
                    cb.onProgress(percent);
                }
                @Override public void onDone(File file) {
                    running = false;
                    note = "Rendered with FFmpeg multi-track engine";
                    cb.onDone(file);
                }
                @Override public void onError(String message) {
                    running = false;
                    // Keep export usable on devices where the selected FFmpeg
                    // encoder/filter is unavailable: retry once with Media3.
                    forceMedia3Once = true;
                    start(ctx, p, cfg, out, cb);
                }
            });
            return;
        }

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
        boolean keepAudio = !p.v1Muted && p.v1Volume > 0.001f;          // V1 mute ho to video ki apni awaaz nahi jaati
        boolean[] checked = new boolean[p.sources.size()];
        for (ProjectData.VClip c : p.clips) {
            // Still images have no audio track; do not let them disable V1 audio.
            if (c.isImage) continue;
            int si = (c.srcIndex < 0 || c.srcIndex >= p.sources.size()) ? 0 : c.srcIndex;
            if (checked[si]) continue;
            checked[si] = true;
            if (keepAudio && !hasAudio(ctx, p.sources.get(si))) keepAudio = false;
        }
        if (p.v1Muted) note = "V1 ki awaaz band thi";
        else if (!keepAudio) note = "Kuch video me awaaz nahi thi, isliye awaaz band rakhi";

        List<EditedMediaItem> items = new ArrayList<EditedMediaItem>();
        for (ProjectData.VClip c : p.clips) {
            // Keep every V1 item in order. Media3 renders still images as timed video clips.
            int si = c.srcIndex;
            if (si < 0 || si >= p.sources.size()) si = 0;
            MediaItem.Builder mediaBuilder = new MediaItem.Builder().setUri(Uri.parse(p.sources.get(si)));
            if (c.isImage) {
                mediaBuilder.setImageDurationMs(Math.max(1, c.lengthMs()));
            } else {
                MediaItem.ClippingConfiguration cc = new MediaItem.ClippingConfiguration.Builder()
                        .setStartPositionMs(c.srcStartMs)
                        .setEndPositionMs(c.srcEndMs)
                        .build();
                mediaBuilder.setClippingConfiguration(cc);
            }
            MediaItem mi = mediaBuilder.build();
            List<AudioProcessor> noAudio = new ArrayList<AudioProcessor>();
            List<Effect> video = new ArrayList<Effect>();
            if (p.mainRot != 0f || p.mainFlipH) {                 // rotate / flip (Media3 ghadi ki ulti disha me ginta hai)
                video.add(new ScaleAndRotateTransformation.Builder()
                        .setScale(p.mainFlipH ? -1f : 1f, 1f)
                        .setRotationDegrees(-p.mainRot)
                        .build());
            }
            video.add(Presentation.createForWidthAndHeight(outW, outH, Presentation.LAYOUT_SCALE_TO_FIT));
            EditedMediaItem.Builder editedBuilder = new EditedMediaItem.Builder(mi)
                    .setRemoveAudio(c.isImage || !keepAudio)
                    .setEffects(new Effects(noAudio, video));
            if (c.isImage) editedBuilder.setFrameRate(30);
            items.add(editedBuilder.build());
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

        // ---- image aur text layers: bitmap ban kar poori video ke upar, sahi time par ----
        List<TextureOverlay> overlays = new ArrayList<TextureOverlay>();
        final List<MediaMetadataRetriever> videoRetrievers = new ArrayList<MediaMetadataRetriever>();
        int imageCount = 0, textCount = 0, videoLayerCount = 0;
        float cw = p.canvasW > 0 ? p.canvasW : outW;
        float ch = p.canvasH > 0 ? p.canvasH : outH;
        float f = outW / cw;                                   // preview ke pixel se export ke pixel
        List<ProjectData.Layer> ordered = new ArrayList<ProjectData.Layer>(p.layers);
        Collections.sort(ordered, new Comparator<ProjectData.Layer>() {
            @Override
            public int compare(ProjectData.Layer a, ProjectData.Layer b) {
                return a.seq < b.seq ? -1 : (a.seq > b.seq ? 1 : 0);   // jo baad me add hui wo upar
            }
        });
        for (ProjectData.Layer l : ordered) {
            if (l.startMs >= totalMs || l.durationMs <= 0) continue;
            Bitmap bmp = null;
            if ("OVERLAY".equals(l.type) && !l.isImage) {
                if (l.uri == null || l.uri.length() == 0) continue;
                final MediaMetadataRetriever retriever = new MediaMetadataRetriever();
                try {
                    retriever.setDataSource(ctx, Uri.parse(l.uri));
                } catch (Exception videoOpenError) {
                    try { retriever.release(); } catch (Exception ignored) { }
                    continue;
                }
                videoRetrievers.add(retriever);

                final long layerStartUs = l.startMs * 1000L;
                final long layerEndUs = l.endMs() * 1000L;
                final long sourceStartUs = l.trimInMs * 1000L;
                final float layerScale = l.scale;
                final float layerRotation = l.rotation;
                final float layerAlpha = Math.max(0f, Math.min(1f, l.alpha));
                final int targetW = Math.max(2, Math.round(cw * 0.5f * layerScale * f));
                final int targetH = Math.max(2, Math.round((cw * 0.5f / p.aspect) * layerScale * f));
                final float centerX = outW / 2f + l.offX * f;
                final float centerY = outH / 2f + l.offY * f;
                final float anchorX = (centerX / outW) * 2f - 1f;
                final float anchorY = 1f - (centerY / outH) * 2f;
                final OverlaySettings videoOn = new OverlaySettings.Builder()
                        .setOverlayFrameAnchor(0f, 0f)
                        .setBackgroundFrameAnchor(anchorX, anchorY)
                        .setAlphaScale(layerAlpha)
                        .build();
                final OverlaySettings videoOff = new OverlaySettings.Builder()
                        .setOverlayFrameAnchor(0f, 0f)
                        .setBackgroundFrameAnchor(anchorX, anchorY)
                        .setAlphaScale(0f)
                        .build();
                final Bitmap emptyFrame = Bitmap.createBitmap(2, 2, Bitmap.Config.ARGB_8888);
                // Keep only a tiny timestamp cache. Transformer may request the same frame
                // more than once; retaining every decoded frame would quickly exhaust RAM.
                final ArrayList<Long> cachedFrameTimes = new ArrayList<Long>();
                final ArrayList<Bitmap> cachedFrames = new ArrayList<Bitmap>();
                overlays.add(new BitmapOverlay() {
                    @Override
                    public Bitmap getBitmap(long presentationTimeUs) {
                        if (presentationTimeUs < layerStartUs || presentationTimeUs >= layerEndUs) {
                            return emptyFrame;
                        }
                        long sourceTimeUs = sourceStartUs + (presentationTimeUs - layerStartUs);
                        // Quantize to roughly one 30-fps frame so repeated requests reuse decoding.
                        long frameKey = sourceTimeUs / 33333L;
                        synchronized (cachedFrames) {
                            for (int i = 0; i < cachedFrameTimes.size(); i++) {
                                if (cachedFrameTimes.get(i) == frameKey) return cachedFrames.get(i);
                            }
                        }
                        Bitmap frame = null;
                        try {
                            frame = retriever.getFrameAtTime(sourceTimeUs,
                                    MediaMetadataRetriever.OPTION_CLOSEST);
                            if (frame == null) return emptyFrame;
                            Bitmap scaled = Bitmap.createScaledBitmap(frame, targetW, targetH, true);
                            if (scaled != frame) frame.recycle();
                            frame = scaled;
                            if (Math.abs(layerRotation) > 0.01f) {
                                Matrix matrix = new Matrix();
                                matrix.setRotate(layerRotation);
                                Bitmap rotated = Bitmap.createBitmap(frame, 0, 0,
                                        frame.getWidth(), frame.getHeight(), matrix, true);
                                if (rotated != frame) frame.recycle();
                                frame = rotated;
                            }
                            synchronized (cachedFrames) {
                                cachedFrameTimes.add(frameKey);
                                cachedFrames.add(frame);
                                while (cachedFrames.size() > 2) {
                                    Bitmap oldFrame = cachedFrames.remove(0);
                                    cachedFrameTimes.remove(0);
                                    if (oldFrame != null && !oldFrame.isRecycled()) oldFrame.recycle();
                                }
                            }
                            return frame;
                        } catch (Exception frameError) {
                            if (frame != null && !frame.isRecycled()) frame.recycle();
                            return emptyFrame;
                        }
                    }

                    @Override
                    public OverlaySettings getOverlaySettings(long presentationTimeUs) {
                        return (presentationTimeUs >= layerStartUs && presentationTimeUs < layerEndUs)
                                ? videoOn : videoOff;
                    }

                    @Override
                    public void release() {
                        synchronized (cachedFrames) {
                            for (Bitmap cached : cachedFrames) {
                                if (cached != null && !cached.isRecycled()) cached.recycle();
                            }
                            cachedFrames.clear();
                            cachedFrameTimes.clear();
                        }
                        if (!emptyFrame.isRecycled()) emptyFrame.recycle();
                    }
                });
                videoLayerCount++;
                continue;
            } else if ("OVERLAY".equals(l.type)) {
                int[] wh = imageSize(ctx, l.uri);
                if (wh == null) continue;
                float fit = Math.min(cw / wh[0], ch / wh[1]);      // ImageView FIT_CENTER jaisa
                int tw = Math.round(wh[0] * fit * l.scale * f);
                int th = Math.round(wh[1] * fit * l.scale * f);
                bmp = loadImage(ctx, l.uri, tw, th);
                if (bmp != null) imageCount++;
            } else if ("TEXT".equals(l.type) && l.text != null && l.text.length() > 0) {
                float textPx = p.textPx > 0 ? p.textPx : 0.05f * ch;
                bmp = makeTextBitmap(l.text, textPx, Math.round(cw), l.scale * f);
                if (bmp != null) textCount++;
            }
            if (bmp == null) continue;
            if (Math.abs(l.rotation) > 0.01f) {
                Matrix rotateMatrix = new Matrix();
                rotateMatrix.setRotate(l.rotation);
                Bitmap rotated = Bitmap.createBitmap(bmp, 0, 0, bmp.getWidth(), bmp.getHeight(),
                        rotateMatrix, true);
                if (rotated != bmp) bmp.recycle();
                bmp = rotated;
            }

            float cx = outW / 2f + l.offX * f;                     // layer ka center
            float cy = outH / 2f + l.offY * f;
            float ax = (cx / outW) * 2f - 1f;                      // -1..1, y upar ki taraf
            float ay = 1f - (cy / outH) * 2f;
            final float layerAlpha = Math.max(0f, Math.min(1f, l.alpha));
            final OverlaySettings on = new OverlaySettings.Builder()
                    .setOverlayFrameAnchor(0f, 0f)
                    .setBackgroundFrameAnchor(ax, ay)
                    .setAlphaScale(layerAlpha)
                    .build();
            final OverlaySettings off = new OverlaySettings.Builder()
                    .setOverlayFrameAnchor(0f, 0f)
                    .setBackgroundFrameAnchor(ax, ay)
                    .setAlphaScale(0f)
                    .build();
            final Bitmap fbmp = bmp;
            final long startUs = l.startMs * 1000L;
            final long endUs = l.endMs() * 1000L;
            overlays.add(new BitmapOverlay() {
                @Override
                public Bitmap getBitmap(long presentationTimeUs) {
                    return fbmp;
                }

                @Override
                public OverlaySettings getOverlaySettings(long presentationTimeUs) {
                    return (presentationTimeUs >= startUs && presentationTimeUs < endUs) ? on : off;
                }
            });
        }
        if (imageCount + textCount > 0) {
            note = (note.length() > 0 ? note + ". " : "") + imageCount + " image, " + textCount + " text judi";
        }
        if (videoLayerCount > 0) {
            note = (note.length() > 0 ? note + ". " : "") + videoLayerCount + " video layer judi";
        }

        Composition.Builder compBuilder = new Composition.Builder(sequences)
                .experimentalSetForceAudioTrack(forceAudio);

        // FPS selector ko final composed video par apply karo, taaki base clips aur
        // overlay composition dono selected maximum frame rate follow karein.
        List<AudioProcessor> noAudioFx = new ArrayList<AudioProcessor>();
        List<Effect> videoFx = new ArrayList<Effect>();
        int targetFps = (cfg.fps == 24 || cfg.fps == 30 || cfg.fps == 60) ? cfg.fps : 30;
        videoFx.add(FrameDropEffect.createDefaultFrameDropEffect((float) targetFps));
        if (!overlays.isEmpty()) {
            videoFx.add(new OverlayEffect(ImmutableList.copyOf(overlays)));
        }
        compBuilder.setEffects(new Effects(noAudioFx, videoFx));
        Composition composition = compBuilder.build();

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
                        for (MediaMetadataRetriever r : videoRetrievers) {
                            try { r.release(); } catch (Exception ignored) { }
                        }
                        cb.onDone(outFile);
                    }

                    @Override
                    public void onError(Composition composition, ExportResult exportResult,
                                        ExportException exportException) {
                        running = false;
                        handler.removeCallbacksAndMessages(null);
                        for (MediaMetadataRetriever r : videoRetrievers) {
                            try { r.release(); } catch (Exception ignored) { }
                        }
                        if (outFile != null && outFile.exists()) outFile.delete();
                        cb.onError("Export fail: " + exportException.getMessage());
                    }
                })
                .build();

        running = true;
        transformer.start(composition, out.getAbsolutePath());
        pollProgress(cb);
    }

    private static int[] imageSize(Context ctx, String uri) {
        try {
            BitmapFactory.Options o = new BitmapFactory.Options();
            o.inJustDecodeBounds = true;
            InputStream in = ctx.getContentResolver().openInputStream(Uri.parse(uri));
            if (in == null) return null;
            BitmapFactory.decodeStream(in, null, o);
            in.close();
            if (o.outWidth <= 0 || o.outHeight <= 0) return null;
            return new int[]{o.outWidth, o.outHeight};
        } catch (Exception e) {
            return null;
        }
    }

    private static Bitmap loadImage(Context ctx, String uri, int tw, int th) {
        try {
            if (tw < 2) tw = 2;
            if (th < 2) th = 2;
            if (tw > 4096 || th > 4096) {                       // bahut bada bitmap memory kha jata hai
                float k = 4096f / Math.max(tw, th);
                tw = Math.round(tw * k);
                th = Math.round(th * k);
            }
            int[] wh = imageSize(ctx, uri);
            if (wh == null) return null;
            int sample = 1;
            while (wh[0] / (sample * 2) >= tw && wh[1] / (sample * 2) >= th) sample *= 2;
            BitmapFactory.Options o = new BitmapFactory.Options();
            o.inSampleSize = sample;
            InputStream in = ctx.getContentResolver().openInputStream(Uri.parse(uri));
            if (in == null) return null;
            Bitmap raw = BitmapFactory.decodeStream(in, null, o);
            in.close();
            if (raw == null) return null;
            return Bitmap.createScaledBitmap(raw, tw, th, true);
        } catch (Exception e) {
            return null;
        }
    }

    // preview ke text jaisa: safed, bold, kala saaya; scale = layer ka scale x export ka factor
    private static Bitmap makeTextBitmap(String text, float textPx, int canvasW, float scale) {
        try {
            TextPaint tp = new TextPaint(Paint.ANTI_ALIAS_FLAG);
            tp.setColor(0xFFFFFFFF);
            tp.setTypeface(Typeface.DEFAULT_BOLD);
            tp.setTextSize(textPx);
            tp.setShadowLayer(4f, 0f, 0f, 0xFF000000);
            int avail = Math.max(50, canvasW);                  // preview me text canvas ki chaudai tak wrap hota hai
            int desired = (int) Math.ceil(StaticLayout.getDesiredWidth(text, tp));
            int w = Math.min(avail, Math.max(1, desired));
            StaticLayout layout = new StaticLayout(text, tp, w, Layout.Alignment.ALIGN_CENTER, 1f, 0f, false);
            int pad = 6;
            float s = scale;
            int bw = Math.round((layout.getWidth() + 2 * pad) * s);
            int bh = Math.round((layout.getHeight() + 2 * pad) * s);
            if (bw > 4096 || bh > 4096) {
                float k = 4096f / Math.max(bw, bh);
                s *= k;
                bw = Math.round((layout.getWidth() + 2 * pad) * s);
                bh = Math.round((layout.getHeight() + 2 * pad) * s);
            }
            if (bw < 2 || bh < 2) return null;
            Bitmap bmp = Bitmap.createBitmap(bw, bh, Bitmap.Config.ARGB_8888);
            Canvas c = new Canvas(bmp);
            c.scale(s, s);
            c.translate(pad, pad);
            layout.draw(c);
            return bmp;
        } catch (Exception e) {
            return null;
        }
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
