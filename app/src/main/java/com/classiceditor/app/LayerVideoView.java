package com.classiceditor.app;

import android.content.Context;
import android.media.AudioManager;
import android.media.MediaPlayer;
import android.net.Uri;
import android.graphics.SurfaceTexture;
import android.view.Surface;
import android.view.TextureView;

/** TextureView-backed video layer so View rotation transforms the video pixels. */
public class LayerVideoView extends TextureView implements TextureView.SurfaceTextureListener {
    private Uri videoUri;
    private MediaPlayer player;
    private Surface surface;
    private MediaPlayer.OnPreparedListener preparedListener;
    private boolean prepared;
    private int pendingSeekMs;

    public LayerVideoView(Context context) {
        super(context);
        setSurfaceTextureListener(this);
        setOpaque(false);
    }

    public void setOnPreparedListener(MediaPlayer.OnPreparedListener listener) {
        preparedListener = listener;
    }

    public void setVideoURI(Uri uri) {
        videoUri = uri;
        pendingSeekMs = 0;
        prepareIfReady();
    }

    private void prepareIfReady() {
        if (videoUri == null || !isAvailable() || player != null) return;
        try {
            player = new MediaPlayer();
            player.setAudioStreamType(AudioManager.STREAM_MUSIC);
            surface = new Surface(getSurfaceTexture());
            player.setSurface(surface);
            player.setDataSource(getContext(), videoUri);
            player.setOnPreparedListener(mp -> {
                prepared = true;
                if (pendingSeekMs > 0) {
                    try {
                        if (android.os.Build.VERSION.SDK_INT >= 26)
                            mp.seekTo(pendingSeekMs, MediaPlayer.SEEK_CLOSEST);
                        else mp.seekTo(pendingSeekMs);
                    } catch (Exception ignored) { }
                }
                if (preparedListener != null) preparedListener.onPrepared(mp);
            });
            player.setOnErrorListener((mp, what, extra) -> true);
            player.prepareAsync();
        } catch (Exception e) {
            releasePlayer();
        }
    }

    public boolean isPlaying() {
        try { return prepared && player != null && player.isPlaying(); }
        catch (Exception e) { return false; }
    }

    public void start() {
        try { if (prepared && player != null && !player.isPlaying()) player.start(); }
        catch (Exception ignored) { }
    }

    public void pause() {
        try { if (prepared && player != null && player.isPlaying()) player.pause(); }
        catch (Exception ignored) { }
    }

    public int getCurrentPosition() {
        try { return prepared && player != null ? player.getCurrentPosition() : 0; }
        catch (Exception e) { return 0; }
    }

    public void seekTo(int positionMs) {
        pendingSeekMs = Math.max(0, positionMs);
        try {
            if (prepared && player != null) {
                if (android.os.Build.VERSION.SDK_INT >= 26)
                    player.seekTo(pendingSeekMs, MediaPlayer.SEEK_CLOSEST);
                else player.seekTo(pendingSeekMs);
            }
        } catch (Exception ignored) { }
    }

    public void stopPlayback() {
        videoUri = null;
        releasePlayer();
    }

    private void releasePlayer() {
        prepared = false;
        if (player != null) {
            try { player.setOnPreparedListener(null); } catch (Exception ignored) { }
            try { player.stop(); } catch (Exception ignored) { }
            try { player.reset(); } catch (Exception ignored) { }
            try { player.release(); } catch (Exception ignored) { }
            player = null;
        }
        if (surface != null) {
            try { surface.release(); } catch (Exception ignored) { }
            surface = null;
        }
    }

    @Override public void onSurfaceTextureAvailable(SurfaceTexture texture, int width, int height) {
        prepareIfReady();
    }

    @Override public void onSurfaceTextureSizeChanged(SurfaceTexture texture, int width, int height) { }

    @Override public boolean onSurfaceTextureDestroyed(SurfaceTexture texture) {
        releasePlayer();
        return true;
    }

    @Override public void onSurfaceTextureUpdated(SurfaceTexture texture) { }
}
