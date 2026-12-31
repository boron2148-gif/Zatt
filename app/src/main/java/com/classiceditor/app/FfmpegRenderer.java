package com.classiceditor.app;

import android.content.Context;
import android.media.MediaMetadataRetriever;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;

import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;

/**
 * FFmpeg multi-track renderer for projects containing video/image/audio layers.
 * Uses the FFmpegKit-compatible API reflectively so the editor remains compilable
 * if a distribution changes its Java package surface.
 */
final class FfmpegRenderer {
    interface Callback {
        void onProgress(int percent);
        void onDone(File file);
        void onError(String message);
    }

    private static final class Input {
        final String path;
        final String options;
        Input(String path, String options) { this.path = path; this.options = options; }
    }

    private static final Handler MAIN = new Handler(Looper.getMainLooper());

    private FfmpegRenderer() { }

    static boolean canRender(ProjectData p) {
        if (p == null || p.clips.isEmpty()) return false;

        // FFmpeg is the only export engine. Refuse unsupported text/effect
        // layers explicitly rather than silently switching to another renderer.
        for (ProjectData.Layer l : p.layers) {
            // Refuse layer types whose full visual/audio behavior is not rendered.
            // This avoids silently producing an incomplete export.
            if ("TEXT".equals(l.type) || "EFFECT".equals(l.type)
                    || ("OVERLAY".equals(l.type) && !l.isImage)) return false;
        }
        return true;
    }

    static void start(final Context context, final ProjectData project,
                      final Exporter.Config config, final File output,
                      final Callback callback) {
        new Thread(new Runnable() {
            @Override public void run() {
                File work = new File(context.getCacheDir(), "zatt_ffmpeg_" + System.currentTimeMillis());
                if (!work.exists()) work.mkdirs();
                try {
                    MAIN.post(new Runnable() { @Override public void run() { callback.onProgress(2); } });
                    String command = buildCommand(context, project, config, output, work);
                    MAIN.post(new Runnable() { @Override public void run() { callback.onProgress(5); } });
                    Object session = execute(command);
                    Object rc = session.getClass().getMethod("getReturnCode").invoke(session);
                    int value = ((Number) rc.getClass().getMethod("getValue").invoke(rc)).intValue();
                    if (value != 0 || !output.exists() || output.length() < 1024L) {
                        String logs = "";
                        try {
                            Object log = session.getClass().getMethod("getAllLogsAsString").invoke(session);
                            if (log != null) logs = String.valueOf(log);
                        } catch (Exception ignored) {
                            try {
                                Object log = session.getClass().getMethod("getFailStackTrace").invoke(session);
                                if (log != null) logs = String.valueOf(log);
                            } catch (Exception ignoredAgain) { }
                        }
                        throw new IllegalStateException("FFmpeg render failed (code " + value + "). " + logs);
                    }
                    MAIN.post(new Runnable() { @Override public void run() {
                        callback.onProgress(100);
                        callback.onDone(output);
                    }});
                } catch (Throwable e) {
                    if (output.exists()) output.delete();
                    String message = e.getMessage();
                    final String error = message == null || message.length() == 0
                            ? "FFmpeg export failed. Check the FFmpeg log and input media." : message;
                    MAIN.post(new Runnable() { @Override public void run() { callback.onError(error); } });
                } finally {
                    deleteTree(work);
                }
            }
        }, "Zatt-FFmpeg-Render").start();
    }

    private static String buildCommand(Context ctx, ProjectData p, Exporter.Config cfg,
                                       File out, File work) throws Exception {
        int w, h;
        float aspect = p.aspect > 0.05f ? p.aspect : 16f / 9f;
        if (aspect >= 1f) { h = cfg.height; w = Math.round(h * aspect); }
        else { w = cfg.height; h = Math.round(w / aspect); }
        w = Math.max(2, (w / 2) * 2);
        h = Math.max(2, (h / 2) * 2);
        int fps = cfg.fps == 24 || cfg.fps == 30 || cfg.fps == 60 ? cfg.fps : 30;

        List<Input> inputs = new ArrayList<Input>();
        List<String> videoParts = new ArrayList<String>();
        List<String> audioParts = new ArrayList<String>();
        List<Integer> silenceInputs = new ArrayList<Integer>();
        List<ProjectData.VClip> clips = p.clips;
        long totalMs = 0L;
        for (ProjectData.VClip c : clips) totalMs += Math.max(1, c.lengthMs());
        if (totalMs <= 0) throw new IllegalArgumentException("V1 timeline duration is invalid.");

        StringBuilder inputArgs = new StringBuilder();
        StringBuilder filters = new StringBuilder();
        int index = 0;
        int clipNo = 0;
        for (ProjectData.VClip c : clips) {
            int source = c.srcIndex < 0 || c.srcIndex >= p.sources.size() ? 0 : c.srcIndex;
            if (source >= p.sources.size()) throw new IllegalArgumentException("A V1 media source is missing.");
            String path = localPath(ctx, p.sources.get(source), work);
            long duration = Math.max(1, c.lengthMs());
            String opts = c.isImage
                    ? "-loop 1 -t " + sec(duration) + " "
                    : (c.srcStartMs > 0 ? "-ss " + sec(c.srcStartMs) + " " : "")
                      + "-t " + sec(duration) + " ";
            addInput(inputArgs, inputs, path, opts);
            int videoIndex = index++;
            String v = "[v" + clipNo + "]";
            filters.append("[").append(videoIndex).append(":v]").append("setsar=1");
            if (Math.abs(p.mainRot) > 0.01f) {
                filters.append(",rotate=").append(String.format(Locale.US, "%.6f", p.mainRot * Math.PI / 180.0))
                        .append(":ow=rotw(iw):oh=roth(ih):c=black");
            }
            if (p.mainFlipH) filters.append(",hflip");
            float mainScale = Math.max(0.25f, Math.min(3.5f, p.mainScale));
            int scaledW = Math.max(2, ((int) Math.round(w * mainScale) / 2) * 2);
            int scaledH = Math.max(2, ((int) Math.round(h * mainScale) / 2) * 2);
            float canvasW = p.canvasW > 0 ? p.canvasW : w;
            float offsetX = p.mainOffX * (w / canvasW);
            float offsetY = p.mainOffY * (w / canvasW);
            filters.append(",scale=").append(scaledW).append(":").append(scaledH)
                    .append(":force_original_aspect_ratio=decrease,")
                    .append("pad=").append(scaledW).append(":").append(scaledH)
                    .append(":(ow-iw)/2:(oh-ih)/2,");
            if (mainScale < 0.999f) {
                filters.append("pad=").append(w).append(":").append(h)
                        .append(":max(0\\,(ow-iw)/2+").append(String.format(Locale.US, "%.2f", offsetX))
                        .append("):max(0\\,(oh-ih)/2-").append(String.format(Locale.US, "%.2f", offsetY)).append("),");
            } else if (mainScale > 1.001f) {
                filters.append("crop=").append(w).append(":").append(h)
                        .append(":max(0\\,(iw-ow)/2-").append(String.format(Locale.US, "%.2f", offsetX))
                        .append("):max(0\\,(ih-oh)/2+").append(String.format(Locale.US, "%.2f", offsetY)).append("),");
            } else {
                filters.append("pad=").append(w).append(":").append(h)
                        .append(":max(0\\,(ow-iw)/2+").append(String.format(Locale.US, "%.2f", offsetX))
                        .append("):max(0\\,(oh-ih)/2-").append(String.format(Locale.US, "%.2f", offsetY)).append("),");
            }
            filters.append("fps=").append(fps).append(",format=yuv420p,")
                    .append("setpts=PTS-STARTPTS").append(v).append(";");
            videoParts.add(v);

            boolean hasAudio = !c.isImage && hasAudio(ctx, p.sources.get(source));
            if (hasAudio) {
                String a = "[a" + clipNo + "]";
                filters.append("[").append(videoIndex).append(":a]")
                        .append("atrim=duration=").append(sec(duration))
                        .append(",aresample=48000,aformat=sample_fmts=fltp:sample_rates=48000:channel_layouts=stereo")
                        .append(",asetpts=PTS-STARTPTS,volume=").append(String.format(Locale.US, "%.4f", p.v1Muted ? 0f : Math.max(0f, Math.min(1f, p.v1Volume)))).append(a).append(";");
                audioParts.add(a);
            } else {
                // Generate silence inside FFmpeg instead of writing large WAV files.
                addInput(inputArgs, inputs,
                        "anullsrc=channel_layout=stereo:sample_rate=48000",
                        "-f lavfi -t " + sec(duration) + " ");
                int silenceIndex = index++;
                String a = "[a" + clipNo + "]";
                filters.append("[").append(silenceIndex).append(":a]")
                        .append("atrim=duration=").append(sec(duration))
                        .append(",aresample=48000,aformat=sample_fmts=fltp:sample_rates=48000:channel_layouts=stereo")
                        .append(",asetpts=PTS-STARTPTS").append(a).append(";");
                audioParts.add(a);
                silenceInputs.add(silenceIndex);
            }
            clipNo++;
        }

        String currentVideo = "[vbase]";
        filters.append(join(videoParts)).append("concat=n=").append(videoParts.size())
                .append(":v=1:a=0").append(currentVideo).append(";");
        String currentAudio = "[abase]";
        filters.append(join(audioParts)).append("concat=n=").append(audioParts.size())
                .append(":v=0:a=1").append(currentAudio).append(";");

        List<ProjectData.Layer> ordered = new ArrayList<ProjectData.Layer>(p.layers);
        Collections.sort(ordered, new Comparator<ProjectData.Layer>() {
            @Override public int compare(ProjectData.Layer a, ProjectData.Layer b) {
                return a.seq < b.seq ? -1 : (a.seq > b.seq ? 1 : 0);
            }
        });
        float cw = p.canvasW > 0 ? p.canvasW : w;
        float f = w / cw;
        int overlayNo = 0;
        for (ProjectData.Layer layer : ordered) {
            if (!"OVERLAY".equals(layer.type) || layer.uri == null || layer.uri.length() == 0
                    || layer.durationMs <= 0 || layer.startMs >= totalMs) continue;
            long duration = Math.min(layer.durationMs, totalMs - layer.startMs);
            String path = localPath(ctx, layer.uri, work);
            String opts = layer.isImage
                    ? "-loop 1 -t " + sec(duration) + " "
                    : (layer.trimInMs > 0 ? "-ss " + sec(layer.trimInMs) + " " : "")
                      + "-t " + sec(duration) + " ";
            addInput(inputArgs, inputs, path, opts);
            int input = index++;
            float targetW = Math.max(2f, cw * 0.5f * Math.max(0.05f, layer.scale) * f);
            float alpha = Math.max(0f, Math.min(1f, layer.alpha));
            String overlay = "[ov" + overlayNo + "]";
            filters.append("[").append(input).append(":v]")
                    .append("setpts=PTS-STARTPTS+").append(sec(layer.startMs)).append("/TB,")
                    .append("scale=").append(Math.max(2, Math.round(targetW))).append(":-2,")
                    .append("format=rgba");
            if (Math.abs(layer.rotation) > 0.01f) {
                filters.append(",rotate=").append(String.format(Locale.US, "%.6f", layer.rotation * Math.PI / 180.0))
                        .append(":ow=rotw(iw):oh=roth(ih):c=none");
            }
            filters.append(",colorchannelmixer=aa=").append(String.format(Locale.US, "%.4f", alpha))
                    .append(overlay).append(";");
            String next = "[vcomp" + overlayNo + "]";
            float x = layer.offX * f;
            float y = -layer.offY * f;
            filters.append(currentVideo).append(overlay)
                    .append("overlay=x='(W-w)/2+").append(String.format(Locale.US, "%.2f", x))
                    .append("':y='(H-h)/2-").append(String.format(Locale.US, "%.2f", y))
                    .append("':enable='between(t\\,").append(sec(layer.startMs)).append("\\,")
                    .append(sec(layer.startMs + duration)).append(")':eof_action=pass")
                    .append(next).append(";");
            currentVideo = next;
            overlayNo++;
        }

        List<String> music = new ArrayList<String>();
        int audioNo = 0;
        for (ProjectData.Layer layer : p.layers) {
            if (!"AUDIO".equals(layer.type) || layer.uri == null || layer.uri.length() == 0
                    || layer.durationMs <= 0 || layer.startMs >= totalMs) continue;
            long duration = Math.min(layer.durationMs, totalMs - layer.startMs);
            long trim = Math.max(0L, layer.trimInMs);
            String path = localPath(ctx, layer.uri, work);
            String opts = (trim > 0 ? "-ss " + sec(trim) + " " : "") + "-t " + sec(duration) + " ";
            addInput(inputArgs, inputs, path, opts);
            int audioInput = index++;
            String a = "[music" + audioNo + "]";
            long delay = Math.max(0L, layer.startMs);
            filters.append("[").append(audioInput).append(":a]")
                    .append("atrim=duration=").append(sec(duration))
                    .append(",aresample=48000,aformat=sample_fmts=fltp:sample_rates=48000:channel_layouts=stereo")
                    .append(",asetpts=PTS-STARTPTS,volume=").append(String.format(Locale.US, "%.4f", layer.volume))
                    .append(",adelay=").append(delay).append("|").append(delay)
                    .append(a).append(";");
            music.add(a);
            audioNo++;
        }
        String finalAudio = "[aout]";
        if (!music.isEmpty()) {
            List<String> allAudio = new ArrayList<String>();
            allAudio.add(currentAudio);
            allAudio.addAll(music);
            filters.append(join(allAudio)).append("amix=inputs=").append(allAudio.size())
                    .append(":duration=first:dropout_transition=0,atrim=duration=")
                    .append(sec(totalMs)).append(finalAudio).append(";");
        } else {
            filters.append(currentAudio).append("anull").append(finalAudio).append(";");
        }

        String finalVideo = currentVideo;
        if (overlayNo == 0) finalVideo = currentVideo;
        String graph = filters.toString();
        if (graph.endsWith(";")) graph = graph.substring(0, graph.length() - 1);
        String outputPath = out.getAbsolutePath();
        StringBuilder cmd = new StringBuilder(inputArgs);
        cmd.append("-filter_complex ").append(quote(graph))
                .append(" -map ").append(finalVideo)
                .append(" -map ").append(finalAudio)
                .append(" -c:v h264_mediacodec -pix_fmt yuv420p")
                .append(" -r ").append(fps)
                .append(" -b:v ").append(Math.max(1, cfg.bitrateMbps)).append("M")
                .append(" -c:a aac -b:a 192k -movflags +faststart -shortest -y ")
                .append(quote(outputPath));
        return cmd.toString();
    }

    private static void addInput(StringBuilder args, List<Input> inputs, String path, String options) {
        inputs.add(new Input(path, options));
        args.append(options).append("-i ").append(quote(path)).append(" ");
    }

    private static Object execute(String command) throws Exception {
        Class<?> api = Class.forName("com.arthenica.ffmpegkit.FFmpegKit");
        Method method = api.getMethod("execute", String.class);
        return method.invoke(null, command);
    }

    static void cancel() {
        try {
            Class<?> api = Class.forName("com.arthenica.ffmpegkit.FFmpegKit");
            api.getMethod("cancel").invoke(null);
        } catch (Exception ignored) { }
    }

    private static String localPath(Context ctx, String uriText, File work) throws Exception {
        Uri uri = Uri.parse(uriText);
        if ("file".equalsIgnoreCase(uri.getScheme())) {
            String path = uri.getPath();
            if (path != null && new File(path).exists()) return path;
        }
        if (uri.getScheme() == null) {
            File f = new File(uriText);
            if (f.exists()) return f.getAbsolutePath();
        }
        String name = "media_" + Math.abs(uriText.hashCode()) + extension(uriText);
        File target = new File(work, name);
        InputStream in = ctx.getContentResolver().openInputStream(uri);
        if (in == null) throw new IllegalArgumentException("Cannot read media: " + uriText);
        FileOutputStream out = new FileOutputStream(target);
        byte[] buffer = new byte[64 * 1024];
        int n;
        try {
            while ((n = in.read(buffer)) > 0) out.write(buffer, 0, n);
        } finally {
            try { in.close(); } catch (Exception ignored) { }
            try { out.close(); } catch (Exception ignored) { }
        }
        return target.getAbsolutePath();
    }

    private static String extension(String value) {
        String path = value;
        int q = path.indexOf('?');
        if (q >= 0) path = path.substring(0, q);
        int dot = path.lastIndexOf('.');
        if (dot >= 0 && path.length() - dot <= 6) return path.substring(dot);
        return ".bin";
    }

    private static boolean hasAudio(Context ctx, String uri) {
        MediaMetadataRetriever r = new MediaMetadataRetriever();
        try {
            Uri u = Uri.parse(uri);
            if ("file".equalsIgnoreCase(u.getScheme())) r.setDataSource(u.getPath());
            else r.setDataSource(ctx, u);
            return "yes".equalsIgnoreCase(r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_HAS_AUDIO));
        } catch (Exception e) {
            return false;
        } finally {
            try { r.release(); } catch (Exception ignored) { }
        }
    }

    private static String sec(long ms) { return String.format(Locale.US, "%.3f", Math.max(0L, ms) / 1000.0); }
    private static String join(List<String> values) {
        StringBuilder b = new StringBuilder();
        for (String s : values) b.append(s);
        return b.toString();
    }
    private static String quote(String value) {
        return "\"" + value.replace("\\", "\\\\").replace("\"", "\\\"") + "\"";
    }
    private static void deleteTree(File f) {
        if (f == null || !f.exists()) return;
        File[] children = f.listFiles();
        if (children != null) for (File child : children) deleteTree(child);
        try { f.delete(); } catch (Exception ignored) { }
    }
}
