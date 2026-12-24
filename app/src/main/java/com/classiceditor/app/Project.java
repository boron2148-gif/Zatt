package com.classiceditor.app;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;

/**
 * Editor ke project ka data: tracks (video layer, music, text, effect) aur unke clips.
 * Pehle ye MainActivity ke andar thi, ab alag file me.
 * Naam waise hi hain: Project.Clip, Project.Track, Project.TrackType.
 */
public class Project {

  public enum TrackType { VIDEO, OVERLAY, AUDIO, TEXT, EFFECT }

  public static class Clip {
    public String name;
    public String uri;
    private static long SEQ_COUNTER = 0L;
    public long seq;                 // jis layer ko baad me add kiya wo upar (aage) rehti hai
    public int lane = -1;            // kaun si row (-1 = abhi tay nahi)
    public long startMs;
    public long durationMs;
    public long trimInMs;
    public long sourceDurMs;
    public boolean isImage;
    public String text;
    public String effectName;

    public float offX = 0f;
    public float offY = 0f;
    public float scale = 1f;
    public float rotation = 0f;
    public float alpha = 1f;
    public float volume = 1f;

    public Clip(String name, String uri, long startMs, long durationMs) {
      this.name = name;
      this.uri = uri;
      this.startMs = startMs;
      this.durationMs = durationMs;
      this.seq = ++SEQ_COUNTER;
    }

    public long endMs() { return startMs + durationMs; }
  }

  public static class Track {
    public String name;
    public TrackType type;
    public final List<Clip> clips = new ArrayList<Clip>();

    public Track(String name, TrackType type) {
      this.name = name;
      this.type = type;
    }

    public Clip addClip(Clip c) {
      clips.add(c);
      sortClips();
      return c;
    }

    public void sortClips() {
      Collections.sort(clips, new Comparator<Clip>() {
        @Override
        public int compare(Clip a, Clip b) {
          return a.startMs < b.startMs ? -1 : (a.startMs > b.startMs ? 1 : 0);
        }
      });
    }

    public long endMs() {
      long end = 0;
      for (Clip c : clips) end = Math.max(end, c.endMs());
      return end;
    }
  }

  public String name = "Project";
  public final List<Track> tracks = new ArrayList<Track>();

  public Track addTrack(String name, TrackType type) {
    Track t = new Track(name, type);
    tracks.add(t);
    return t;
  }

  public Track getTrack(TrackType type) {
    for (Track t : tracks) if (t.type == type) return t;
    return null;
  }

  public long durationMs() {
    long end = 0;
    for (Track t : tracks) end = Math.max(end, t.endMs());
    return end;
  }
}
