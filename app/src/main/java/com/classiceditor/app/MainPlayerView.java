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
        player.setPlayWhenReady(false);
        player.setMediaItem(MediaItem.fromUri(uri));
        player.prepare();
    }

    // V1 ke clips ki playlist. clip = {srcStart, srcEnd, srcIndex, transition}
    public void setClips(ArrayList<int[]> clips, ArrayList<Uri> srcUris, int index, long offsetMs) {
        ArrayList<MediaItem> items = new ArrayList<MediaItem>();
        for (int[] c : clips) {
            int s = c.length > 2 ? c[2] : 0;
            if (s < 0 || s >= srcUris.size()) s = 0;
            MediaItem.ClippingConfiguration cc = new MediaItem.ClippingConfiguration.Builder()
                    .setStartPositionMs(c[0])
                    .setEndPositionMs(c[1])
                    .build();
            items.add(new MediaItem.Builder()
                    .setUri(srcUris.get(s))
                    .setClippingConfiguration(cc)
                    .build());
        }
        if (items.isEmpty()) return;
        if (index < 0) index = 0;
        if (index >= items.size()) index = items.size() - 1;
        if (offsetMs < 0) offsetMs = 0;
        player.setMediaItems(items, index, offsetMs);
        player.prepare();
    }

    public void seekClip(int index, long offsetMs) {
        if (player.getMediaItemCount() == 0) return;
        if (index < 0) index = 0;
        if (index >= player.getMediaItemCount()) index = player.getMediaItemCount() - 1;
        if (offsetMs < 0) offsetMs = 0;
        player.seekTo(index, offsetMs);
    }

    public int clipIndex() {
        return player.getCurrentMediaItemIndex();
    }

    public long clipPos() {
        return Math.max(0L, player.getCurrentPosition());
    }

    public boolean isEnded() {
        return player.getPlaybackState() == Player.STATE_ENDED;
    }

    // "chal rahi hai" = chalane ka irada hai aur video khatam/band nahi hui
    public boolean isPlaying() {
        int st = player.getPlaybackState();
        return player.getPlayWhenReady() && st != Player.STATE_ENDED && st != Player.STATE_IDLE;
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
