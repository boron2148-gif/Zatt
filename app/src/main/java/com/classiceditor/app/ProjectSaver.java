package com.classiceditor.app;

import android.content.Context;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.File;
import java.io.FileOutputStream;
import java.util.ArrayList;
import java.util.List;

/**
 * Project ko app ki private file (project.json) me likhta hai.
 * Padhne ka kaam ProjectData.load() karta hai (dono ki keys same hain).
 */
public class ProjectSaver {

    /** Editor se aane wala poora data (MainActivity ise bharta hai) */
    public static class Data {
        public String videoUri = "";
        public final List<String> sources = new ArrayList<String>();   // V1 me use hui saari videos
        public float aspect = 16f / 9f;
        public int canvasW, canvasH;                                   // preview canvas ka size (pixel)
        public long totalMs;
        public long playheadMs;
        public boolean v1Muted;
        public float v1Volume = 1f;
        public float textPx;
        public float mainOffX, mainOffY, mainScale = 1f, mainRot;
        public boolean mainFlip;
        public final List<int[]> clips = new ArrayList<int[]>();      // {srcStart, srcEnd, srcIndex, transition}
        public Project project;
    }

    public static boolean save(Context ctx, Data d) {
        try {
            JSONObject o = new JSONObject();
            o.put("videoUri", d.videoUri == null ? "" : d.videoUri);
            JSONArray sa = new JSONArray();
            for (String s : d.sources) sa.put(s);
            o.put("sources", sa);
            o.put("aspect", d.aspect);
            o.put("canvasW", d.canvasW);
            o.put("canvasH", d.canvasH);
            o.put("totalMs", d.totalMs);
            o.put("playheadMs", d.playheadMs);
            o.put("v1Muted", d.v1Muted);
            o.put("v1Volume", d.v1Volume);
            o.put("textPx", d.textPx);
            o.put("mainOffX", d.mainOffX);
            o.put("mainOffY", d.mainOffY);
            o.put("mainScale", d.mainScale);
            o.put("mainRot", d.mainRot);
            o.put("mainFlipH", d.mainFlip);

            JSONArray ca = new JSONArray();
            for (int[] c : d.clips) {
                JSONArray a = new JSONArray();
                a.put(c[0]);
                a.put(c[1]);
                a.put(c[2]);
                a.put(c[3]);
                a.put(c.length > 4 ? c[4] : 0);
                ca.put(a);
            }
            o.put("clips", ca);

            JSONArray ta = new JSONArray();
            if (d.project != null) {
                for (Project.Track t : d.project.tracks) {
                    JSONObject to = new JSONObject();
                    to.put("name", t.name);
                    to.put("type", t.type.name());
                    JSONArray kc = new JSONArray();
                    for (Project.Clip k : t.clips) {
                        JSONObject ko = new JSONObject();
                        ko.put("name", k.name == null ? "" : k.name);
                        ko.put("uri", k.uri == null ? "" : k.uri);
                        ko.put("startMs", k.startMs);
                        ko.put("durationMs", k.durationMs);
                        ko.put("trimInMs", k.trimInMs);
                        ko.put("sourceDurMs", k.sourceDurMs);
                        ko.put("isImage", k.isImage);
                        ko.put("text", k.text == null ? "" : k.text);
                        ko.put("effectName", k.effectName == null ? "" : k.effectName);
                        ko.put("offX", k.offX);
                        ko.put("offY", k.offY);
                        ko.put("scale", k.scale);
                        ko.put("rotation", k.rotation);
                        ko.put("alpha", k.alpha);
                        ko.put("volume", k.volume);
                        ko.put("seq", k.seq);
                        ko.put("lane", k.lane);
                        kc.put(ko);
                    }
                    to.put("clips", kc);
                    ta.put(to);
                }
            }
            o.put("tracks", ta);

            FileOutputStream os = new FileOutputStream(new File(ctx.getFilesDir(), "project.json"));
            os.write(o.toString().getBytes("UTF-8"));
            os.close();
            return true;
        } catch (Exception e) {
            return false;
        }
    }
}
