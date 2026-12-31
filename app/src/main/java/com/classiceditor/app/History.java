package com.classiceditor.app;

import java.util.ArrayList;

/**
 * Undo / Redo ka hisaab. Editor ka haal (state) yaad rakhta hai aur wapas lata hai.
 * Pehle ye MainActivity ke andar tha. MainActivity bas Host banke batata hai ki
 * state kaise lena (capture) aur wapas kaise lagana (restore) hai.
 */
public class History {

    /** Ek waqt ka poora haal: V1 clips, saari layers aur main video ka zoom/move/rotate */
    public static class State {
        public final ArrayList<int[]> clips = new ArrayList<int[]>();
        public final ArrayList<ArrayList<Project.Clip>> tracks = new ArrayList<ArrayList<Project.Clip>>();
        public float mainOffX, mainOffY, mainScale, mainRot;
        public boolean mainFlip;
    }

    /** MainActivity ye batati hai */
    public interface Host {
        State capture();           // abhi ka haal lo
        void restore(State s);     // ye haal wapas lagao
        boolean busy();            // ungli screen par hai (drag chal raha hai) to true
        boolean hasVideo();        // V1 me clips hain
        void say(String message);  // toast
    }

    private static final int MAX_STEPS = 50;

    private final Host host;
    private final ArrayList<State> undoStack = new ArrayList<State>();
    private final ArrayList<State> redoStack = new ArrayList<State>();
    private State last = null;
    private String lastKey = "";

    public History(Host host) {
        this.host = host;
    }

    public static Project.Clip copyClip(Project.Clip c) {
        Project.Clip n = new Project.Clip(c.name, c.uri, c.startMs, c.durationMs);
        n.seq = c.seq;
        n.lane = c.lane;
        n.trimInMs = c.trimInMs;
        n.sourceDurMs = c.sourceDurMs;
        n.isImage = c.isImage;
        n.text = c.text;
        n.effectName = c.effectName;
        n.offX = c.offX;
        n.offY = c.offY;
        n.scale = c.scale;
        n.rotation = c.rotation;
        n.alpha = c.alpha;
        n.volume = c.volume;
        return n;
    }

    // haal ko ek chhote text me badalta hai, taaki pata chale kuch badla ya nahi
    private static String keyOf(State s) {
        StringBuilder b = new StringBuilder();
        for (int[] a : s.clips) {
            b.append(a[0]).append(',').append(a[1]).append(',')
                    .append(a.length > 2 ? a[2] : 0).append(',')
                    .append(a.length > 3 ? a[3] : 0).append(';');
        }
        for (ArrayList<Project.Clip> l : s.tracks) {
            b.append('|');
            for (Project.Clip c : l) {
                b.append(c.name).append(',').append(c.uri).append(',')
                        .append(c.startMs).append(',').append(c.durationMs).append(',')
                        .append(c.trimInMs).append(',').append(c.isImage).append(',')
                        .append(c.text).append(',').append(c.effectName).append(',')
                        .append(c.offX).append(',').append(c.offY).append(',')
                        .append(c.scale).append(',').append(c.rotation).append(',')
                        .append(c.alpha).append(',').append(c.volume).append(',')
                        .append(c.lane).append(';');
            }
        }
        b.append('#').append(s.mainOffX).append(',').append(s.mainOffY)
                .append(',').append(s.mainScale).append(',').append(s.mainRot)
                .append(',').append(s.mainFlip);
        return b.toString();
    }

    /** Naya video chunne par purani history saaf */
    public void reset() {
        undoStack.clear();
        redoStack.clear();
        last = null;
        lastKey = "";
    }

    /** Badlav hua ho to ek undo step bana deta hai (ungli screen par ho to kuch nahi) */
    public void commit() {
        if (!host.hasVideo() && last == null) return;
        if (host.busy()) return;
        State now = host.capture();
        String key = keyOf(now);
        if (last == null) {
            last = now;
            lastKey = key;
            return;
        }
        if (key.equals(lastKey)) return;
        undoStack.add(last);
        if (undoStack.size() > MAX_STEPS) undoStack.remove(0);
        redoStack.clear();
        last = now;
        lastKey = key;
    }

    public void undo() {
        if (!host.hasVideo() && undoStack.isEmpty()) {
            host.say("Select a video first.");
            return;
        }
        commit();
        if (undoStack.isEmpty()) {
            host.say("Nothing to undo.");
            return;
        }
        State prev = undoStack.remove(undoStack.size() - 1);
        redoStack.add(host.capture());
        host.restore(prev);
        afterRestore();
        host.say("Undo");
    }

    public void redo() {
        if (!host.hasVideo() && redoStack.isEmpty()) {
            host.say("Select a video first.");
            return;
        }
        commit();
        if (redoStack.isEmpty()) {
            host.say("Nothing to redo.");
            return;
        }
        State next = redoStack.remove(redoStack.size() - 1);
        undoStack.add(host.capture());
        host.restore(next);
        afterRestore();
        host.say("Redo");
    }

    private void afterRestore() {
        last = host.capture();
        lastKey = keyOf(last);
    }
}
