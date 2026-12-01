/*
 * Slideshow Wallpaper: An Android live wallpaper displaying custom images and videos.
 * Copyright (C) 2022  Doubi88 <tobis_mail@yahoo.de>
 *
 * Slideshow Wallpaper is free software: you can redistribute it and/or modify
 * it under the terms of the GNU General Public License as published by
 * the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 *
 * Slideshow Wallpaper is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with this program.  If not, see <https://www.gnu.org/licenses/>.
 *
 */
package com.ojitos369.lumaloop.utilities;

import android.content.Context;
import android.content.res.Resources;
import android.graphics.Bitmap;
import android.graphics.SurfaceTexture;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;
import android.view.Surface;
import android.view.SurfaceHolder;

import androidx.media3.common.MediaItem;
import androidx.media3.common.PlaybackException;
import androidx.media3.common.Player;
import androidx.media3.common.Tracks;
import androidx.media3.common.VideoSize;
import androidx.media3.exoplayer.ExoPlayer;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

import com.ojitos369.lumaloop.preferences.SharedPreferencesManager;

/**
 * Drives the slideshow. All state is touched on the main thread (public entry points
 * are called from the wallpaper engine on the main looper and internal work is posted
 * to {@link #mainHandler}); only decoding (images and the video color thumbnail) runs on
 * {@link #imageExecutor}, and its results are published back on the main thread and dropped
 * if {@link #loadGeneration} changed meanwhile.
 *
 * Lifecycle: {@link #stop()} (surface destroyed) frees GL, ExoPlayer and the surfaces but
 * keeps the current item; {@link #restart} (surface created again) shows it again;
 * {@link #release()} (engine destroyed) also shuts the executor down.
 */
public class CurrentMediaHandler {
    private static final String TAG = "CurrentMediaHandler";

    /** Preference key of the display mode (see GLWallpaperRenderer.displayModeFromPreference). */
    public static final String PREF_DISPLAY_MODE = "too_wide_images_rule";

    /** Upper bound for a decoded bitmap side; safe for GL_MAX_TEXTURE_SIZE on common GPUs. */
    private static final int MAX_TEXTURE_SIDE = 4096;
    /** Minimum time an image stays on screen after its fade, whatever the preference says. */
    private static final long MIN_IMAGE_DURATION_MS = 1000;

    private int currentIndex;
    private MediaInfo currentMedia;

    private SharedPreferencesManager manager;
    private int width;
    private int height;
    private Context context;
    private android.view.SurfaceHolder surfaceHolder;
    private final Object lock = new Object();
    private Handler mainHandler;

    private boolean runnable;
    private boolean isPaused = false;

    private ArrayList<NextMediaListener> nextMediaListeners;

    private boolean isVideoPlaying = false;
    private ExoPlayer exoPlayer;
    private GLWallpaperRenderer glRenderer;
    private SurfaceTexture videoSurfaceTexture;
    private Surface videoSurface;
    private final float[] videoTransform = new float[16];
    private ExecutorService imageExecutor = Executors.newSingleThreadExecutor();
    private Runnable imageTimerRunnable;
    private boolean imageTimerPending = false;
    private boolean imageLoadPending = false;
    /** Incremented on every prepareMedia/stop: stale async results are dropped. */
    private int loadGeneration = 0;

    /** Decode parameters of the image on screen, to know if a bigger surface needs a re-decode. */
    private Uri decodedUri;
    private int decodedW;
    private int decodedH;
    private int decodedSample;

    /** Video interrupted by stop(): resumed from this position when it is shown again. */
    private Uri resumeVideoUri;
    private long resumeVideoPositionMs = 0;

    /** Consecutive items that failed to load; reset on the first success. */
    private int consecutiveFailures = 0;
    /** True when nothing could be loaded (empty filtered list or every item failed). */
    private boolean waitingForMedia = false;
    /** The media list changed while paused; re-check it on resume. */
    private boolean listDirty = false;

    public interface NextMediaListener {
        void nextMedia(MediaInfo media);
    }

    public CurrentMediaHandler(SharedPreferencesManager manager, int width, int height, Context context,
            android.view.SurfaceHolder surfaceHolder) {
        this.manager = manager;
        this.width = width;
        this.height = height;
        this.context = context;
        this.surfaceHolder = surfaceHolder;
        this.mainHandler = new Handler(Looper.getMainLooper());
        this.runnable = true;
        this.isPaused = false;
        nextMediaListeners = new ArrayList<>(1);
    }

    private void initializeExoPlayer() {
        if (exoPlayer == null) {
            // Configure LoadControl for optimized video playback with large files
            // Lower buffer sizes for faster startup, reduces memory usage
            androidx.media3.exoplayer.DefaultLoadControl loadControl = new androidx.media3.exoplayer.DefaultLoadControl.Builder()
                    .setBufferDurationsMs(
                            2500, // Min buffer: 2.5s for fast startup
                            10000, // Max buffer: 10s to limit memory usage
                            1500, // Buffer for playback: 1.5s
                            2000 // Buffer for re-buffer: 2s
                    )
                    .setPrioritizeTimeOverSizeThresholds(true)
                    .build();

            // Build ExoPlayer with optimized settings
            exoPlayer = new ExoPlayer.Builder(context)
                    .setLoadControl(loadControl)
                    .build();

            Log.d(TAG, "ExoPlayer created with optimized buffer settings for large videos");

            exoPlayer.addListener(new Player.Listener() {
                @Override
                public void onPlaybackStateChanged(int playbackState) {
                    if (playbackState == Player.STATE_ENDED) {
                        Log.d(TAG, "Media playback completed (video or image)");
                        forceNextMedia(context);
                    } else if (playbackState == Player.STATE_BUFFERING) {
                        Log.d(TAG, "Buffering video...");
                    } else if (playbackState == Player.STATE_READY) {
                        Log.d(TAG, "Video ready to play");
                        if (isVideoPlaying) {
                            consecutiveFailures = 0;
                        }
                    }
                }

                @Override
                public void onVideoSizeChanged(VideoSize videoSize) {
                    if (glRenderer == null || videoSize.width <= 0 || videoSize.height <= 0) {
                        return;
                    }
                    int w = Math.round(videoSize.width * videoSize.pixelWidthHeightRatio);
                    int h = videoSize.height;
                    if (videoSize.unappliedRotationDegrees == 90 || videoSize.unappliedRotationDegrees == 270) {
                        int t = w;
                        w = h;
                        h = t;
                    }
                    glRenderer.setVideoSize(w, h);
                    if (isVideoPlaying && glRenderer.hasVideoFrame()) {
                        glRenderer.drawVideo();
                    }
                }

                @Override
                public void onTracksChanged(Tracks tracks) {
                    Log.d(TAG, "Tracks changed: " + tracks);
                }

                @Override
                public void onPlayerError(PlaybackException error) {
                    onMediaFailed("ExoPlayer error", error);
                }
            });
        }
    }

    private long transitionDurationMs = 1000;
    private android.animation.ValueAnimator transitionAnimator;

    private void updateTransitionDuration() {
        transitionDurationMs = manager.getTransitionDuration();
    }

    private int readDisplayMode() {
        String value = null;
        try {
            value = manager.getPreferences().getString(PREF_DISPLAY_MODE, null);
        } catch (ClassCastException e) {
            Log.w(TAG, "Invalid display mode preference", e);
        }
        return GLWallpaperRenderer.displayModeFromPreference(value);
    }

    /**
     * Prepare media - Videos and Images use ExoPlayer.
     */
    private void prepareMedia(Uri uri, boolean isVideo) {
        Log.d(TAG, "prepareMedia: " + uri + " (isVideo=" + isVideo + ")");
        if (!runnable) {
            return;
        }
        final int generation = ++loadGeneration;

        try {
            initializeExoPlayer();

            // Initialize GL renderer if needed
            boolean rendererCreated = false;
            if (glRenderer == null && surfaceHolder != null) {
                GLWallpaperRenderer renderer = new GLWallpaperRenderer(context);
                try {
                    renderer.setSurface(surfaceHolder);
                } catch (RuntimeException e) {
                    renderer.release();
                    throw e;
                }
                glRenderer = renderer;
                rendererCreated = true;
            }
            if (glRenderer == null) {
                throw new IllegalStateException("No surface to render on");
            }
            glRenderer.setDisplayMode(readDisplayMode());

            if (isVideo) {
                // For video: Create fresh SurfaceTexture every time to avoid stale frames
                isVideoPlaying = true;
                imageLoadPending = false;
                cancelImageTimer();
                if (transitionAnimator != null) {
                    transitionAnimator.cancel();
                }

                if (videoSurfaceTexture != null) {
                    glRenderer.makeCurrent(); // detach from our own context, not another engine's
                    videoSurfaceTexture.release();
                    videoSurfaceTexture = null;
                }
                if (videoSurface != null) {
                    videoSurface.release();
                    videoSurface = null;
                }
                glRenderer.resetVideo();

                // Create new SurfaceTexture for this video
                final SurfaceTexture texture = new SurfaceTexture(glRenderer.getVideoTextureId());
                videoSurfaceTexture = texture;
                texture.setOnFrameAvailableListener(surfaceTexture -> {
                    if (surfaceTexture != videoSurfaceTexture || glRenderer == null) {
                        return; // released or replaced
                    }
                    try {
                        // Another engine (preview / home) may have left its context current.
                        if (!glRenderer.makeCurrent()) {
                            return;
                        }
                        surfaceTexture.updateTexImage();
                        surfaceTexture.getTransformMatrix(videoTransform);
                        glRenderer.setVideoTransform(videoTransform);
                        glRenderer.drawVideo();
                    } catch (Exception e) {
                        Log.e(TAG, "Error rendering video frame", e);
                    }
                });
                videoSurface = new Surface(texture);

                exoPlayer.setVideoSurface(videoSurface);

                MediaItem mediaItem = MediaItem.fromUri(uri);
                exoPlayer.setVolume(manager.getMuteVideos() ? 0f : 1f);
                exoPlayer.setMediaItem(mediaItem);
                exoPlayer.prepare();
                if (uri.equals(resumeVideoUri) && resumeVideoPositionMs > 0) {
                    // Surface re-created after stop(): continue where it was.
                    exoPlayer.seekTo(resumeVideoPositionMs);
                }
                resumeVideoUri = null;
                resumeVideoPositionMs = 0;
                if (!isPaused) {
                    exoPlayer.play();
                }
                Log.d(TAG, "Video playback started");
                loadVideoColors(uri, generation);
            } else {
                // For images:
                // No fade from a video or from a renderer that was just (re)created (empty texture).
                final boolean directUpload = isVideoPlaying || rendererCreated;
                isVideoPlaying = false;
                resumeVideoUri = null;
                exoPlayer.stop();
                exoPlayer.clearMediaItems();
                cancelImageTimer();
                imageLoadPending = true;

                final int reqW = width;
                final int reqH = height;
                final boolean centerMode = readDisplayMode() == GLWallpaperRenderer.MODE_CENTER;
                final MediaInfo media = currentMedia;
                imageExecutor.execute(() -> {
                    MediaLoader.DecodedImage decoded;
                    try {
                        decoded = MediaLoader.decodeImage(context, uri, reqW, reqH, centerMode, MAX_TEXTURE_SIDE);
                    } catch (Exception | OutOfMemoryError e) {
                        mainHandler.post(() -> {
                            if (generation == loadGeneration) {
                                imageLoadPending = false;
                                onMediaFailed("Error loading image " + uri, e);
                            }
                        });
                        return;
                    }
                    final MediaLoader.DecodedImage image = decoded;
                    mainHandler.post(() -> {
                        if (generation != loadGeneration || isVideoPlaying || glRenderer == null) {
                            image.bitmap.recycle(); // stale result
                            return;
                        }
                        imageLoadPending = false;
                        consecutiveFailures = 0;
                        rememberDecode(uri, image);
                        publishColors(media, image.colorBitmap);
                        if (directUpload) {
                            glRenderer.uploadImage(image.bitmap, image.width, image.height);
                            image.bitmap.recycle();
                            glRenderer.drawImage();
                            scheduleNextMedia();
                        } else {
                            // Transition from image to image: Cross-fade
                            startImageTransition(image);
                        }
                    });
                });
            }
        } catch (Exception e) {
            Log.e(TAG, "Error preparing media: " + e.getMessage(), e);
            onMediaFailed("Error preparing media " + uri, e);
        }
    }

    private void rememberDecode(Uri uri, MediaLoader.DecodedImage image) {
        decodedUri = uri;
        decodedW = image.width;
        decodedH = image.height;
        decodedSample = image.sample;
    }

    /** Sets the color bitmap of {@code media} (if still current) and notifies the listeners. */
    private void publishColors(MediaInfo media, Bitmap colors) {
        if (media == null || media != currentMedia) {
            return;
        }
        if (colors != null) {
            media.setImage(colors);
        }
        notifyNextMediaListeners(media);
    }

    /** Reads a small video frame off the main thread, only for WallpaperColors. */
    private void loadVideoColors(Uri uri, int generation) {
        final MediaInfo media = currentMedia;
        if (media == null) {
            return;
        }
        if (media.getImage() != null) {
            notifyNextMediaListeners(media); // already known (shown again after stop)
            return;
        }
        imageExecutor.execute(() -> {
            Bitmap colors = MediaLoader.loadVideoColorBitmap(context, uri);
            mainHandler.post(() -> {
                if (generation == loadGeneration) {
                    publishColors(media, colors);
                }
            });
        });
    }

    /**
     * The surface grew (or the display mode changed) and the image on screen was decoded
     * with a coarser inSampleSize than the new size needs: decode it again and replace the
     * texture in place, without advancing or touching the countdown.
     */
    private void redecodeCurrentImageIfNeeded() {
        if (!runnable || isVideoPlaying || imageLoadPending || glRenderer == null || currentMedia == null
                || decodedSample <= 1 || !currentMedia.getUri().equals(decodedUri)) {
            return;
        }
        final boolean centerMode = readDisplayMode() == GLWallpaperRenderer.MODE_CENTER;
        int needed = MediaGeometry.sampleSize(decodedW, decodedH, width, height, centerMode, MAX_TEXTURE_SIDE);
        if (needed >= decodedSample) {
            return; // current texture already has enough detail
        }
        Log.d(TAG, "Re-decoding current image: sample " + decodedSample + " -> " + needed);
        final int generation = loadGeneration; // not incremented: a new item cancels this
        final Uri uri = decodedUri;
        final int reqW = width;
        final int reqH = height;
        imageExecutor.execute(() -> {
            MediaLoader.DecodedImage image;
            try {
                image = MediaLoader.decodeImage(context, uri, reqW, reqH, centerMode, MAX_TEXTURE_SIDE);
            } catch (Exception | OutOfMemoryError e) {
                Log.w(TAG, "Re-decode failed, keeping the current texture", e);
                return;
            }
            mainHandler.post(() -> {
                if (generation != loadGeneration || isVideoPlaying || glRenderer == null
                        || isTransitionRunning() || currentMedia == null || !uri.equals(currentMedia.getUri())) {
                    image.bitmap.recycle();
                    return;
                }
                glRenderer.uploadImage(image.bitmap, image.width, image.height);
                image.bitmap.recycle();
                rememberDecode(uri, image);
                glRenderer.drawImage();
            });
        });
    }

    private void startImageTransition(MediaLoader.DecodedImage image) {
        if (glRenderer == null) {
            image.bitmap.recycle();
            return;
        }

        updateTransitionDuration();

        if (transitionAnimator != null) {
            transitionAnimator.cancel();
        }

        glRenderer.uploadNextImage(image.bitmap, image.width, image.height);
        image.bitmap.recycle();

        final android.animation.ValueAnimator animator = android.animation.ValueAnimator.ofFloat(0f, 1f);
        transitionAnimator = animator;
        animator.setDuration(Math.max(0, transitionDurationMs));
        animator.addUpdateListener(animation -> {
            float progress = (float) animation.getAnimatedValue();
            if (glRenderer != null && !isVideoPlaying) {
                glRenderer.drawImageTransition(progress);
            }
        });
        animator.addListener(new android.animation.AnimatorListenerAdapter() {
            private boolean cancelled = false;

            @Override
            public void onAnimationCancel(android.animation.Animator animation) {
                cancelled = true;
            }

            @Override
            public void onAnimationEnd(android.animation.Animator animation) {
                if (cancelled || transitionAnimator != animator) {
                    return; // superseded by another media or stopped
                }
                if (glRenderer != null && !isVideoPlaying) {
                    glRenderer.swapTextures();
                    glRenderer.drawImage(); // Draw final state
                    scheduleNextMedia();
                }
            }
        });
        animator.start();
    }

    private boolean isTransitionRunning() {
        return transitionAnimator != null && transitionAnimator.isRunning();
    }

    private void cancelImageTimer() {
        if (imageTimerRunnable != null) {
            mainHandler.removeCallbacks(imageTimerRunnable);
        }
        imageTimerPending = false;
    }

    /**
     * Starts the countdown of the image on screen. It is called once the fade has
     * finished, so the image is fully visible for the whole interval.
     */
    private void scheduleNextMedia() {
        long durationMs = getImageDurationMs();

        cancelImageTimer();

        imageTimerRunnable = () -> {
            imageTimerPending = false;
            if (!isVideoPlaying && !isPaused) {
                forceNextMedia(context);
            }
            // If paused, resume() reschedules the timer.
        };

        imageTimerPending = true;
        mainHandler.postDelayed(imageTimerRunnable, durationMs);
    }

    /**
     * Get image display duration in milliseconds from preferences.
     */
    private long getImageDurationMs() {
        int seconds = 5; // default
        try {
            seconds = manager.getSecondsBetweenImages();
        } catch (Exception e) {
            Log.e(TAG, "Error getting image duration, using default", e);
        }
        return Math.max(MIN_IMAGE_DURATION_MS, seconds * 1000L);
    }

    public void updateSurface(SurfaceHolder holder) {
        this.surfaceHolder = holder;
        // The renderer is bound to the old surface: drop it, prepareMedia recreates it.
        if (glRenderer != null) {
            glRenderer.release();
            glRenderer = null;
        }
    }

    /**
     * The surface changed size (rotation, resize): redraws the current item at the new
     * size without advancing. Re-decodes the image only if its sample is now too coarse.
     */
    public void onSurfaceResized(SurfaceHolder holder, int width, int height) {
        boolean sizeChanged = width != this.width || height != this.height;
        this.width = width;
        this.height = height;
        this.surfaceHolder = holder;
        if (!runnable) {
            return;
        }
        if (glRenderer == null) {
            // Renderer was dropped (new surface): show the current item again.
            if (currentMedia != null && !imageLoadPending) {
                prepareMedia(currentMedia.getUri(), currentMedia.isVideo());
            }
            return;
        }
        try {
            glRenderer.resizeSurface(holder);
        } catch (RuntimeException e) {
            Log.e(TAG, "Cannot resize EGL surface: recreating the renderer", e);
            updateSurface(holder);
            if (currentMedia != null) {
                prepareMedia(currentMedia.getUri(), currentMedia.isVideo());
            }
            return;
        }
        redrawCurrent();
        if (sizeChanged) {
            redecodeCurrentImageIfNeeded();
        }
    }

    /**
     * The surface was created again after {@link #stop()} (same engine): restarts the
     * handler and shows the current item (a video continues where it was). If the handler
     * is still running it is just a resize.
     */
    public void restart(SurfaceHolder holder, int width, int height, boolean visible) {
        if (runnable) {
            onSurfaceResized(holder, width, height);
            return;
        }
        Log.d(TAG, "restart(): surface re-created");
        this.surfaceHolder = holder;
        this.width = width;
        this.height = height;
        runnable = true;
        isPaused = !visible;
        consecutiveFailures = 0;
        if (imageExecutor.isShutdown()) {
            imageExecutor = Executors.newSingleThreadExecutor();
        }
        if (currentMedia != null) {
            prepareMedia(currentMedia.getUri(), currentMedia.isVideo());
        } else {
            forceNextMedia(context);
        }
    }

    public void addNextMediaListener(NextMediaListener l) {
        this.nextMediaListeners.add(l);
    }

    public void removeNextMediaListener(NextMediaListener l) {
        this.nextMediaListeners.remove(l);
    }

    private void notifyNextMediaListeners(MediaInfo media) {
        for (NextMediaListener l : nextMediaListeners) {
            l.nextMedia(media);
        }
    }

    public MediaInfo getCurrentMedia() {
        return currentMedia;
    }

    public int getCurrentIndex() {
        return currentIndex;
    }

    public void setDimensions(int width, int height, Context context) {
        onSurfaceResized(surfaceHolder, width, height);
    }

    public void startTimer(Context context) {
        runnable = true;
        isPaused = false;
        startPlayback();
    }

    public void pause() {
        isPaused = true;
        cancelImageTimer();
        if (exoPlayer != null && exoPlayer.isPlaying()) {
            exoPlayer.pause();
        }
    }

    public void resume(Context context) {
        isPaused = false;
        if (!runnable) {
            return;
        }
        if (listDirty) {
            listDirty = false;
            onMediaListChanged();
        }
        if (isVideoPlaying) {
            startPlayback();
        }
        if (waitingForMedia) {
            // Nothing could be shown before: try again (bounded by the failure counter).
            consecutiveFailures = 0;
            forceNextMedia(context);
            return;
        }
        if (!isVideoPlaying && currentMedia != null && !imageTimerPending && !imageLoadPending
                && !isTransitionRunning()) {
            // pause() cancelled the image timer (or it fired while paused / the fade
            // ended while paused): start the countdown again so the slideshow continues.
            scheduleNextMedia();
        }
    }

    /**
     * Applies mute state to the active player immediately (normally the
     * mute preference is only read when a new media item is loaded).
     */
    public void applyMute(boolean muted) {
        if (exoPlayer != null) {
            exoPlayer.setVolume(muted ? 0f : 1f);
        }
    }

    /** Re-reads the display mode and redraws the current media without advancing. */
    public void applyDisplayMode() {
        if (glRenderer == null) {
            return; // read again when the renderer is created
        }
        glRenderer.setDisplayMode(readDisplayMode());
        redrawCurrent();
        // Center shows the picture 1:1: it may need more detail than Fill/Fit did.
        redecodeCurrentImageIfNeeded();
    }

    /** Draws the current media again (new size or mode); during a fade the next frame does it. */
    private void redrawCurrent() {
        if (glRenderer == null) {
            return;
        }
        try {
            if (isVideoPlaying) {
                if (glRenderer.hasVideoFrame()) {
                    glRenderer.drawVideo();
                }
            } else if (currentMedia != null && !imageLoadPending && !isTransitionRunning()) {
                glRenderer.drawImage();
            }
        } catch (Exception e) {
            Log.e(TAG, "Error redrawing current media", e);
        }
    }

    /** The interval preference changed: restart the countdown of the current image. */
    public void onIntervalChanged() {
        if (runnable && !isPaused && !isVideoPlaying && imageTimerPending) {
            scheduleNextMedia();
        }
        // Videos play to the end; a running fade schedules with the new value when it ends.
    }

    /**
     * The media list or the tag filter changed. Keeps the current item if it is still
     * in the filtered list (re-syncing the index so the order continues from it);
     * advances if it was excluded; retries if nothing was available before.
     */
    public void onMediaListChanged() {
        if (!runnable) {
            return;
        }
        if (isPaused) {
            listDirty = true;
            return;
        }
        List<Uri> list;
        try {
            list = manager.getFilteredImageUris();
        } catch (Exception e) {
            Log.e(TAG, "Error reading media list", e);
            return;
        }
        if (list.isEmpty()) {
            Log.d(TAG, "Filtered media list is empty: keeping the current media");
            waitingForMedia = true;
            return;
        }
        if (waitingForMedia || currentMedia == null) {
            consecutiveFailures = 0;
            waitingForMedia = false;
            forceNextMedia(context);
            return;
        }
        int pos = list.indexOf(currentMedia.getUri());
        if (pos < 0) {
            Log.d(TAG, "Current media no longer in the filtered list: advancing");
            consecutiveFailures = 0;
            forceNextMedia(context);
        } else {
            currentIndex = pos;
            manager.setCurrentIndex(pos);
        }
    }

    private void startPlayback() {
        if (exoPlayer != null && !exoPlayer.isPlaying()) {
            exoPlayer.play();
        }
    }

    public void updateAfter(Context context, long delay) {
        // Deprecated: Timer logic removed.
        // This method is kept if needed for interface compatibility but should trigger
        // next media.
        if (runnable && !isPaused) {
            forceNextMedia(context);
        }
    }

    /**
     * The surface is going away: frees ExoPlayer, the video surfaces and GL (in that order,
     * while the surface still exists) and drops pending work. Keeps the current item so
     * {@link #restart} can show it again.
     */
    public void stop() {
        Log.d(TAG, "stop() called");
        runnable = false;
        loadGeneration++;
        imageLoadPending = false;
        cancelImageTimer();
        mainHandler.removeCallbacksAndMessages(null); // queued loads, timers and stale results
        if (transitionAnimator != null) {
            transitionAnimator.cancel();
            transitionAnimator = null;
        }
        if (exoPlayer != null) {
            try {
                if (isVideoPlaying && currentMedia != null) {
                    resumeVideoUri = currentMedia.getUri();
                    resumeVideoPositionMs = Math.max(0, exoPlayer.getCurrentPosition());
                }
                Log.d(TAG, "Stopping and releasing ExoPlayer");
                exoPlayer.stop();
                exoPlayer.clearVideoSurface();
                exoPlayer.release();
                Log.d(TAG, "ExoPlayer released");
            } catch (Exception e) {
                Log.e(TAG, "Error stopping ExoPlayer", e);
            }
            exoPlayer = null;
        }
        if (videoSurface != null) {
            videoSurface.release();
            videoSurface = null;
        }
        if (videoSurfaceTexture != null) {
            if (glRenderer != null) {
                glRenderer.makeCurrent();
            }
            videoSurfaceTexture.release();
            videoSurfaceTexture = null;
        }
        if (glRenderer != null) {
            try {
                glRenderer.release();
            } catch (Exception e) {
                Log.e(TAG, "Error releasing GL renderer", e);
            }
            glRenderer = null;
        }
        decodedUri = null;
        decodedSample = 0;
        isVideoPlaying = false;
    }

    /** The engine is destroyed: stop() plus the executor, listeners and the current item. */
    public void release() {
        stop();
        imageExecutor.shutdownNow();
        nextMediaListeners.clear();
        currentMedia = null;
        resumeVideoUri = null;
    }

    public boolean isStarted() {
        return runnable;
    }

    public boolean isPaused() {
        return isPaused;
    }

    public boolean isVideoPlaying() {
        return isVideoPlaying;
    }

    /**
     * An item could not be loaded or played. Skips to the next one, but at most as
     * many times in a row as there are items, so a list where everything fails does
     * not spin forever. Must run on the main thread.
     */
    private void onMediaFailed(String what, Throwable error) {
        Log.e(TAG, what, error);
        if (!runnable) {
            return;
        }
        consecutiveFailures++;
        int limit = 1;
        try {
            limit = Math.max(1, manager.getImageUrisCount());
        } catch (Exception e) {
            Log.e(TAG, "Error counting media", e);
        }
        if (consecutiveFailures < limit) {
            forceNextMedia(context);
        } else {
            Log.w(TAG, "All " + limit + " media items failed in a row: waiting for a list change");
            waitingForMedia = true;
            cancelImageTimer();
        }
    }

    /** The filtered list is empty: keep what is on screen and wait for a list change. */
    private void onNoMediaAvailable() {
        Log.w(TAG, "No media available (empty or fully filtered list): keeping the current one");
        waitingForMedia = true;
        cancelImageTimer();
        // A video that just ended would freeze on its last frame: loop it instead.
        if (isVideoPlaying && exoPlayer != null
                && exoPlayer.getPlaybackState() == Player.STATE_ENDED) {
            exoPlayer.seekTo(0);
            if (!isPaused) {
                exoPlayer.play();
            }
        }
    }

    public void forceNextMedia(Context context) {
        loadOnMainThread(context, Direction.NEXT);
    }

    public void forcePreviousMedia(Context context) {
        loadOnMainThread(context, Direction.PREVIOUS);
    }

    private void loadOnMainThread(Context context, Direction direction) {
        synchronized (lock) {
            if (runnable) {
                // Cancel pending timer to prevent accumulation
                if (imageTimerRunnable != null) {
                    mainHandler.removeCallbacks(imageTimerRunnable);
                }
                // Use a Handler to avoid Thread issues if called from background
                mainHandler.post(() -> {
                    imageTimerPending = false;
                    try {
                        loadNewMedia(context, direction);
                    } catch (Exception e) {
                        onMediaFailed("Error loading " + direction + " media", e);
                    }
                });
            }
        }
    }

    private enum Direction {
        NEXT, PREVIOUS
    }

    private boolean loadNewMedia(Context context, Direction direction) {
        synchronized (lock) {
            if (!runnable) {
                return false;
            }
            Uri uri = getNextUri(context, direction);
            if (uri == null) {
                onNoMediaAvailable();
                return false;
            }
            waitingForMedia = false;

            // Only the MIME type is read here; decoding runs on imageExecutor (prepareMedia)
            // and the listeners are notified once the colors of the new item are known.
            MediaInfo.MediaType type;
            try {
                type = MediaInfo.determineType(context, uri);
            } catch (Exception e) {
                onMediaFailed("Cannot open media " + uri, e);
                return false;
            }
            String name = uri.getLastPathSegment();
            MediaInfo media = new MediaInfo(uri, name != null ? name : "Unknown", 0, null, type);

            currentMedia = media;
            boolean isVideo = media.isVideo();
            Log.d(TAG, "Loading " + (isVideo ? "video" : "image") + ": " + uri);

            prepareMedia(uri, isVideo);
            return true;
        }
    }

    private Uri getNextUri(Context context, Direction direction) {
        Uri result = null;
        Resources resources = context.getResources();
        SharedPreferencesManager.Ordering ordering = manager.getCurrentOrdering(resources);
        int countUris = manager.getImageUrisCount();

        if (countUris > 0) {
            int nextIndex;
            if (ordering == SharedPreferencesManager.Ordering.RANDOM) {
                // For Random: pick a truly random index
                if (countUris > 1) {
                    int currentIndexVal = manager.getCurrentIndex();
                    java.util.Random random = new java.util.Random();
                    do {
                        nextIndex = random.nextInt(countUris);
                    } while (nextIndex == currentIndexVal);
                } else {
                    nextIndex = 0;
                }
            } else {
                // For Selection: pick next/previous sequentially
                nextIndex = manager.getCurrentIndex();
                if (direction == Direction.PREVIOUS) {
                    nextIndex--;
                    if (nextIndex < 0 || nextIndex >= countUris) {
                        nextIndex = countUris - 1;
                    }
                } else {
                    nextIndex++;
                    if (nextIndex >= countUris) {
                        nextIndex = 0;
                    }
                }
            }

            manager.setCurrentIndex(nextIndex);
            manager.setLastUpdate(System.currentTimeMillis());

            result = manager.getImageUri(nextIndex);
            currentIndex = nextIndex;
        }

        return result;
    }
}
