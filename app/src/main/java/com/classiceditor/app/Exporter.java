package com.classiceditor.app;

import android.content.ContentValues;
import android.content.Context;
import android.net.Uri;
import android.os.Build;
import android.provider.MediaStore;

import java.io.File;
import java.io.OutputStream;

/** FFmpeg-only export coordinator. Media3 is not used for rendering. */
public class Exporter {
    public static class Config {
        public String name = "vidzok_001";
        public int height = 1080;
        public int fps = 30;
        public int bitrateMbps = 10;
    }

    public interface Callback {
        void onProgress(int percent);
        void onDone(File file);
        void onError(String message);
    }

    private volatile boolean running = false;
    private volatile boolean cancelled = false;
    private File outFile;
    public String note = "";

    public static String describe(ProjectData p) {
        return p == null ? "Project data nahi mila" : p.summary();
    }

    public boolean isRunning() { return running; }

    public void start(final Context ctx, final ProjectData p, final Config cfg,
                      final File out, final Callback cb) {
        if (running) return;
        if (p == null || p.clips.isEmpty()) {
            cb.onError("Export ke liye video nahi hai");
            return;
        }
        if (!FfmpegRenderer.canRender(p)) {
            cb.onError("This project contains text/effects that the FFmpeg renderer does not support yet.");
            return;
        }
        outFile = out;
        if (out.exists()) out.delete();
        cancelled = false;
        running = true;
        note = "Rendered with FFmpeg";
        FfmpegRenderer.start(ctx, p, cfg, out, new FfmpegRenderer.Callback() {
            @Override public void onProgress(int percent) {
                if (!cancelled) cb.onProgress(percent);
            }
            @Override public void onDone(File file) {
                running = false;
                if (!cancelled) cb.onDone(file);
            }
            @Override public void onError(String message) {
                running = false;
                if (!cancelled) cb.onError(message);
            }
        });
    }

    public void cancel() {
        // FFmpegKit cancellation is wired in FfmpegRenderer; this flag prevents
        // late callbacks from updating the export UI.
        cancelled = true;
        running = false;
        FfmpegRenderer.cancel();
        if (outFile != null && outFile.exists()) outFile.delete();
    }

    public static boolean saveToGallery(Context ctx, File f) {
        if (f == null || !f.exists() || Build.VERSION.SDK_INT < 29) return false;
        try {
            ContentValues v = new ContentValues();
            v.put(MediaStore.Video.Media.DISPLAY_NAME, f.getName());
            v.put(MediaStore.Video.Media.MIME_TYPE, "video/mp4");
            v.put(MediaStore.Video.Media.RELATIVE_PATH, "Movies/ClassicEditor");
            Uri dst = ctx.getContentResolver().insert(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, v);
            if (dst == null) return false;
            boolean complete = false;
            try (OutputStream os = ctx.getContentResolver().openOutputStream(dst);
                 java.io.FileInputStream in = new java.io.FileInputStream(f)) {
                if (os == null) throw new java.io.IOException("Gallery output stream unavailable");
                byte[] buffer = new byte[64 * 1024];
                int n;
                while ((n = in.read(buffer)) > 0) os.write(buffer, 0, n);
                os.flush();
                complete = true;
            } finally {
                // Do not leave an empty/corrupt MediaStore entry after a failed copy.
                if (!complete) {
                    try { ctx.getContentResolver().delete(dst, null, null); }
                    catch (Exception ignored) { }
                }
            }
            return true;
        } catch (Exception e) {
            return false;
        }
    }
}
