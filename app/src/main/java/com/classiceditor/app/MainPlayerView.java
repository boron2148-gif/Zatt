package com.classiceditor.app;

import android.content.Context;
import android.net.Uri;
import android.view.TextureView;

import androidx.media3.common.MediaItem;
import androidx.media3.common.Player;
import androidx.media3.common.VideoSize;
import androidx.media3.exoplayer.ExoPlayer;

import java.util.ArrayList;

/**
 * V1 ka main video player (ExoPlayer). Har V1 clip playlist ka ek item hai,
 * isliye agli clip pehle se taiyar rehti hai aur jod par atakna nahi hota.
 * Position hamesha (clip number, clip ke andar ms) me hoti hai.
 */
public class MainPlayerView extends TextureView {

    public interface Listener {
        void onFirstReady(long durationMs, int width, int height);
    }

    private final ExoPlayer player;
    private Listener listener;
    private boolean waitingFirst = false;
    private int videoW = 0, videoH = 0;
    private float pixelRatio = 1f;

    public MainPlayerView(Context c) {
        super(c);
        player = new ExoPlayer.Builder(c).build();
        player.setVideoTextureView(this);
        player.addListener(new Player.Listener() {
            @Override
            public void onVideoSizeChanged(VideoSize size) {
                videoW = size.width;
                videoH = size.height;
                pixelRatio = size.pixelWidthHeightRatio > 0f ? size.pixelWidthHeightRatio : 1f;
                requestLayout();
            }

            @Override
            public void onPlaybackStateChanged(int state) {
                if (state == Player.STATE_READY && waitingFirst) {
                    waitingFirst = false;
                    if (listener != null) {
                        listener.onFirstReady(player.getDuration(), videoW, videoH);
                    }
                }
            }
        });
    }

    public void setListener(Listener l) {
        listener = l;
    }

    // Pehli video chuni gayi: poori video ek item ki tarah, ruki hui
    public void loadSingle(Uri uri) {
        waitingFirst = true;
        clipGroup = new int[0];
        clipOff = new long[0];
        clipLen = new long[0];
        player.setPlayWhenReady(false);
        player.setMediaItem(MediaItem.fromUri(uri));
        player.prepare();
    }

    // clip number -> playlist ka item, aur clip item ke andar kitni door se shuru hota hai
    private int[] clipGroup = new int[0];
    private long[] clipOff = new long[0];
    private long[] clipLen = new long[0];

    // V1 ke clips ki playlist. clip = {srcStart, srcEnd, srcIndex, transition}
    // Jude hue clips (split ke baad: agla clip wahin se shuru jahan pichla khatam) ek hi item
    // ban jaate hain, taaki split ke jod par decoder dobara na chalana pade (wahi atakna tha).
    public void setClips(ArrayList<int[]> clips, ArrayList<Uri> srcUris, int index, long offsetMs) {
        int n = clips.size();
        if (n == 0) return;
        int[] cg = new int[n];
        long[] co = new long[n];
        long[] cl = new long[n];
        int[] gStart = new int[n];
        int[] gEnd = new int[n];
        int[] gSrc = new int[n];
        int g = -1;
        int prevSrc = -1;
        int prevEnd = -1;
        long accum = 0;
        for (int i = 0; i < n; i++) {
            int[] c = clips.get(i);
            int s = c.length > 2 ? c[2] : 0;
            if (s < 0 || s >= srcUris.size()) s = 0;
            boolean merge = g >= 0 && s == prevSrc && c[0] == prevEnd;
            if (!merge) {
                g++;
                gStart[g] = c[0];
                gSrc[g] = s;
                accum = 0;
            }
            gEnd[g] = c[1];
            cg[i] = g;
            co[i] = accum;
            cl[i] = c[1] - c[0];
            accum += c[1] - c[0];
            prevSrc = s;
            prevEnd = c[1];
        }
        ArrayList<MediaItem> items = new ArrayList<MediaItem>();
        for (int k = 0; k <= g; k++) {
            MediaItem.ClippingConfiguration cc = new MediaItem.ClippingConfiguration.Builder()
                    .setStartPositionMs(gStart[k])
                    .setEndPositionMs(gEnd[k])
                    .build();
            MediaItem.Builder mediaBuilder = new MediaItem.Builder().setUri(srcUris.get(gSrc[k]));
            boolean imageClip = false;
            for (int i = 0; i < n; i++) {
                if (cg[i] == k && clips.get(i).length > 4 && clips.get(i)[4] == 1) {
                    imageClip = true;
                    break;
                }
            }
            if (imageClip) {
                mediaBuilder.setImageDurationMs(Math.max(1L, gEnd[k] - gStart[k]));
            } else {
                mediaBuilder.setClippingConfiguration(cc);
            }
            items.add(mediaBuilder.build());
        }
        clipGroup = cg;
        clipOff = co;
        clipLen = cl;
        if (index < 0) index = 0;
        if (index >= n) index = n - 1;
        if (offsetMs < 0) offsetMs = 0;
        player.setMediaItems(items, cg[index], co[index] + offsetMs);
        player.prepare();
    }

    public void seekClip(int index, long offsetMs) {
        if (player.getMediaItemCount() == 0) return;
        if (offsetMs < 0) offsetMs = 0;
        if (clipGroup.length == 0) {
            player.seekTo(0, offsetMs);
            return;
        }
        if (index < 0) index = 0;
        if (index >= clipGroup.length) index = clipGroup.length - 1;
        player.seekTo(clipGroup[index], clipOff[index] + offsetMs);
    }

    public int clipIndex() {
        if (clipGroup.length == 0) return 0;
        int item = player.getCurrentMediaItemIndex();
        long pos = Math.max(0L, player.getCurrentPosition());
        int best = 0;
        for (int i = 0; i < clipGroup.length; i++) {
            if (clipGroup[i] != item) continue;
            best = i;
            if (pos < clipOff[i] + clipLen[i]) return i;
        }
        return best;
    }

    public long clipPos() {
        long pos = Math.max(0L, player.getCurrentPosition());
        if (clipGroup.length == 0) return pos;
        int i = clipIndex();
        long p = pos - clipOff[i];
        if (p < 0) p = 0;
        if (p > clipLen[i]) p = clipLen[i];
        return p;
    }

    public boolean isEnded() {
        return player.getPlaybackState() == Player.STATE_ENDED;
    }

    // saari clips hata di gayi: player khaali
    public void clear() {
        player.setPlayWhenReady(false);
        player.clearMediaItems();
        clipGroup = new int[0];
        clipOff = new long[0];
        clipLen = new long[0];
    }

    // "chal rahi hai" = chalane ka irada hai aur video khatam/band nahi hui
    public boolean isPlaying() {
        int st = player.getPlaybackState();
        return player.getPlayWhenReady() && st != Player.STATE_ENDED && st != Player.STATE_IDLE;
    }

    public void setVolume(float v) {
        player.setVolume(v);
    }

    public void play() {
        player.setPlayWhenReady(true);
    }

    public void pause() {
        player.setPlayWhenReady(false);
    }

    public void release() {
        player.release();
    }

    // video apne aspect ratio me (letterbox), canvas ke andar bich me
    @Override
    protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
        int maxW = MeasureSpec.getSize(widthMeasureSpec);
        int maxH = MeasureSpec.getSize(heightMeasureSpec);
        if (videoW <= 0 || videoH <= 0) {
            setMeasuredDimension(maxW, maxH);
            return;
        }
        float va = (videoW * pixelRatio) / (float) videoH;
        int w = maxW;
        int h = Math.round(w / va);
        if (h > maxH) {
            h = maxH;
            w = Math.round(h * va);
        }
        setMeasuredDimension(w, h);
    }
}
