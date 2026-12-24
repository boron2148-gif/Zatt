package com.classiceditor.app;

import android.content.Context;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.util.ArrayList;
import java.util.List;

/**
 * Editor ka project (project.json) ko padhne wala saaf dhancha.
 * Export / render yahi data use karega. MainActivity ke private hisse se alag hai.
 */
public class ProjectData {

    /** V1 ka ek clip: kis video ka kaun sa hissa */
    public static class VClip {
        public int srcStartMs;
        public int srcEndMs;
        public int srcIndex;      // sources list me kaun si video
        public int transition;    // is clip ke baad wala transition (0 = koi nahi)
        public boolean isImage;   // V1 still-image clip

        public int lengthMs() {
            return srcEndMs - srcStartMs;
        }
    }

    /** V1 ke upar/neeche ki koi bhi layer: video layer, image, text, music, effect */
    public static class Layer {
        public String type;       // OVERLAY, AUDIO, TEXT, EFFECT
        public String name = "";
        public String uri = "";
        public String text = "";
        public String effectName = "";
        public long startMs;
        public long durationMs;
        public long trimInMs;
        public long sourceDurMs;
        public long seq;          // jo baad me add hui wo upar
        public int lane;
        public boolean isImage;
        public float offX, offY, scale = 1f;   // offX/offY canvas ke pixel me
        public float rotation;                 // layer rotation in degrees
        public float alpha = 1f;                // opacity 0..1
        public float volume = 1f;              // audio volume 0..1

        public long endMs() {
            return startMs + durationMs;
        }
    }

    public float aspect = 16f / 9f;
    public float mainRot;                      // V1 ka rotation (degree)
    public boolean mainFlipH;                  // V1 left-right ulta
    public boolean v1Muted;                    // V1 ki awaaz band hai
    public float v1Volume = 1f;
    public float textPx;                       // preview me text ka size (pixel)
    public int canvasW, canvasH;               // preview canvas ka size (offX/offY isi ke hisaab se)
    public float mainOffX, mainOffY, mainScale = 1f;
    public long totalMs;
    public long playheadMs;
    public final List<String> sources = new ArrayList<String>();
    public final List<VClip> clips = new ArrayList<VClip>();
    public final List<Layer> layers = new ArrayList<Layer>();

    public int countType(String type) {
        int n = 0;
        for (Layer l : layers) if (type.equals(l.type)) n++;
        return n;
    }

    /** Overlay me video layers aur images alag ginte hain */
    public int countVideoLayers() {
        int n = 0;
        for (Layer l : layers) if ("OVERLAY".equals(l.type) && !l.isImage) n++;
        return n;
    }

    public int countImageLayers() {
        int n = 0;
        for (Layer l : layers) if ("OVERLAY".equals(l.type) && l.isImage) n++;
        return n;
    }

    public String summary() {
        return clips.size() + " clip, " + sources.size() + " video, "
                + countVideoLayers() + " video layer, " + countImageLayers() + " image, "
                + countType("TEXT") + " text, " + countType("AUDIO") + " music, "
                + countType("EFFECT") + " effect";
    }

    /** app ki private file project.json se padhta hai; na mile to null */
    public static ProjectData load(Context ctx) {
        try {
            File f = new File(ctx.getFilesDir(), "project.json");
            if (!f.exists()) return null;
            FileInputStream in = new FileInputStream(f);
            ByteArrayOutputStream bos = new ByteArrayOutputStream();
            byte[] buf = new byte[8192];
            int n;
            while ((n = in.read(buf)) > 0) bos.write(buf, 0, n);
            in.close();
            return parse(new String(bos.toByteArray(), "UTF-8"));
        } catch (Exception e) {
            return null;
        }
    }

    public static ProjectData parse(String json) {
        try {
            JSONObject o = new JSONObject(json);
            ProjectData p = new ProjectData();
            p.aspect = (float) o.optDouble("aspect", 16.0 / 9.0);
            p.canvasW = o.optInt("canvasW", 0);
            p.canvasH = o.optInt("canvasH", 0);
            p.textPx = (float) o.optDouble("textPx", 0);
            p.v1Muted = o.optBoolean("v1Muted", false);
            p.v1Volume = (float) o.optDouble("v1Volume", p.v1Muted ? 0 : 1);
            p.mainRot = (float) o.optDouble("mainRot", 0);
            p.mainFlipH = o.optBoolean("mainFlipH", false);
            p.mainOffX = (float) o.optDouble("mainOffX", 0);
            p.mainOffY = (float) o.optDouble("mainOffY", 0);
            p.mainScale = (float) o.optDouble("mainScale", 1);
            p.totalMs = o.optLong("totalMs", 0L);
            p.playheadMs = o.optLong("playheadMs", 0L);

            JSONArray sa = o.optJSONArray("sources");
            if (sa != null) {
                for (int i = 0; i < sa.length(); i++) p.sources.add(sa.optString(i, ""));
            }
            if (p.sources.isEmpty()) p.sources.add(o.optString("videoUri", ""));

            JSONArray ca = o.optJSONArray("clips");
            if (ca != null) {
                for (int i = 0; i < ca.length(); i++) {
                    JSONArray a = ca.optJSONArray(i);
                    if (a == null) continue;
                    VClip c = new VClip();
                    c.srcStartMs = a.optInt(0);
                    c.srcEndMs = a.optInt(1);
                    c.srcIndex = a.optInt(2, 0);
                    c.transition = a.optInt(3, 0);
                    c.isImage = a.optInt(4, 0) == 1;
                    p.clips.add(c);
                }
            }

            JSONArray ta = o.optJSONArray("tracks");
            if (ta != null) {
                for (int i = 0; i < ta.length(); i++) {
                    JSONObject to = ta.optJSONObject(i);
                    if (to == null) continue;
                    String type = to.optString("type", "");
                    if ("VIDEO".equals(type)) continue;    // V1 clips upar alag se hain
                    JSONArray kc = to.optJSONArray("clips");
                    if (kc == null) continue;
                    for (int k = 0; k < kc.length(); k++) {
                        JSONObject ko = kc.optJSONObject(k);
                        if (ko == null) continue;
                        Layer l = new Layer();
                        l.type = type;
                        l.name = ko.optString("name", "");
                        l.uri = ko.optString("uri", "");
                        l.text = ko.optString("text", "");
                        l.effectName = ko.optString("effectName", "");
                        l.startMs = ko.optLong("startMs", 0L);
                        l.durationMs = ko.optLong("durationMs", 0L);
                        l.trimInMs = ko.optLong("trimInMs", 0L);
                        l.sourceDurMs = ko.optLong("sourceDurMs", 0L);
                        l.seq = ko.optLong("seq", 0L);
                        l.lane = ko.optInt("lane", 0);
                        l.isImage = ko.optBoolean("isImage", false);
                        l.offX = (float) ko.optDouble("offX", 0);
                        l.offY = (float) ko.optDouble("offY", 0);
                        l.scale = (float) ko.optDouble("scale", 1);
                        l.rotation = (float) ko.optDouble("rotation", 0);
                        l.alpha = (float) ko.optDouble("alpha", 1);
                        l.volume = (float) ko.optDouble("volume", 1);
                        p.layers.add(l);
                    }
                }
            }
            return p;
        } catch (Exception e) {
            return null;
        }
    }
}
