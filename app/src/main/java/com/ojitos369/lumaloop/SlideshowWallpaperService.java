package com.ojitos369.lumaloop;

import android.app.WallpaperColors;
import android.content.SharedPreferences;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.service.wallpaper.WallpaperService;
import android.view.GestureDetector;
import android.view.MotionEvent;
import android.view.SurfaceHolder;
import android.util.Log;

import androidx.annotation.RequiresApi;
import androidx.preference.PreferenceManager;

import com.ojitos369.lumaloop.preferences.SharedPreferencesManager;
import com.ojitos369.lumaloop.utilities.CurrentMediaHandler;
import com.ojitos369.lumaloop.utilities.MediaInfo;

/**
 * Clean SlideshowWallpaperService implementation.
 * This file has been replaced to remove corrupted/duplicated fragments.
 */
public class SlideshowWallpaperService extends WallpaperService {
    @Override
    public Engine onCreateEngine() {
        return new SlideshowWallpaperEngine();
    }

    private class SlideshowWallpaperEngine extends Engine
            implements SharedPreferences.OnSharedPreferenceChangeListener {
        private static final String TAG = "SlideshowWallpaperEngine";
        private final Handler handler = new Handler(Looper.getMainLooper());
        private CurrentMediaHandler currentMediaHandler;
        private int width = 0;
        private int height = 0;
        private final SharedPreferencesManager manager;
        private final SharedPreferences sharedPrefs;
        private GestureDetector gestureDetector;
        private boolean surfaceReady = false;

        // Two-finger double-tap (toggles video sound)
        private static final long TWO_FINGER_TAP_TIMEOUT_MS = 250;
        private static final long TWO_FINGER_DOUBLE_TAP_WINDOW_MS = 400;
        private static final float TWO_FINGER_MOVE_SLOP_PX = 60f;
        private boolean twoFingerGesture = false;
        private boolean twoFingerMoved = false;
        private long twoFingerDownTime = 0;
        private long lastTwoFingerTapTime = 0;
        private float twoFingerStartX = 0f;
        private float twoFingerStartY = 0f;

        SlideshowWallpaperEngine() {
            // Use default SharedPreferences to match WallpaperPreferencesFragment
            sharedPrefs = PreferenceManager.getDefaultSharedPreferences(getApplicationContext());
            manager = new SharedPreferencesManager(sharedPrefs);
            initGestureDetector();
            // Register for preference changes
            sharedPrefs.registerOnSharedPreferenceChangeListener(this);
        }

        private void initGestureDetector() {
            gestureDetector = new GestureDetector(getApplicationContext(),
                    new GestureDetector.SimpleOnGestureListener() {
                        private static final int SWIPE_THRESHOLD_VELOCITY = 200;

                        @Override
                        public boolean onFling(MotionEvent e1, MotionEvent e2, float velocityX, float velocityY) {
                            if (manager.getSwipeToChange() && currentMediaHandler != null) {
                                if (e1.getX() - e2.getX() > 50 && Math.abs(velocityX) > SWIPE_THRESHOLD_VELOCITY) {
                                    currentMediaHandler.forceNextMedia(getApplicationContext());
                                    return true;
                                } else if (e2.getX() - e1.getX() > 50
                                        && Math.abs(velocityX) > SWIPE_THRESHOLD_VELOCITY) {
                                    currentMediaHandler.forcePreviousMedia(getApplicationContext());
                                    return true;
                                }
                            }
                            return super.onFling(e1, e2, velocityX, velocityY);
                        }

                        @Override
                        public boolean onDoubleTap(MotionEvent e) {
                            if (currentMediaHandler != null && currentMediaHandler.getCurrentMedia() != null
                                    && currentMediaHandler.getCurrentMedia().isVideo()) {
                                if (currentMediaHandler.isPaused())
                                    currentMediaHandler.resume(getApplicationContext());
                                else {
                                    try {
                                        currentMediaHandler.pause();
                                    } catch (Exception ex) {
                                        Log.e(TAG, "Error pausing video", ex);
                                    }
                                }
                                return true;
                            }
                            return super.onDoubleTap(e);
                        }
                    });
        }

        @Override
        public void onCreate(SurfaceHolder surfaceHolder) {
            super.onCreate(surfaceHolder);
            // Touch events are off by default for wallpapers: without this, swipe to
            // change, double tap (play/pause) and the two-finger mute gesture never arrive.
            setTouchEventsEnabled(true);
        }

        @Override
        public void onTouchEvent(MotionEvent event) {
            super.onTouchEvent(event);

            handleTwoFingerDoubleTap(event);

            if (gestureDetector != null) {
                if (event.getPointerCount() > 1) {
                    // Second finger landed: cancel the single-finger detector so a
                    // two-finger double tap never also fires onDoubleTap (play/pause)
                    MotionEvent cancel = MotionEvent.obtain(event);
                    cancel.setAction(MotionEvent.ACTION_CANCEL);
                    gestureDetector.onTouchEvent(cancel);
                    cancel.recycle();
                } else {
                    gestureDetector.onTouchEvent(event);
                }
            }
        }

        private void handleTwoFingerDoubleTap(MotionEvent event) {
            switch (event.getActionMasked()) {
                case MotionEvent.ACTION_DOWN:
                    twoFingerGesture = false;
                    twoFingerMoved = false;
                    break;
                case MotionEvent.ACTION_POINTER_DOWN:
                    if (event.getPointerCount() == 2) {
                        twoFingerGesture = true;
                        twoFingerMoved = false;
                        twoFingerDownTime = event.getEventTime();
                        twoFingerStartX = (event.getX(0) + event.getX(1)) / 2f;
                        twoFingerStartY = (event.getY(0) + event.getY(1)) / 2f;
                    } else {
                        // 3+ fingers: not our gesture
                        twoFingerGesture = false;
                    }
                    break;
                case MotionEvent.ACTION_MOVE:
                    if (twoFingerGesture && event.getPointerCount() >= 2) {
                        float cx = (event.getX(0) + event.getX(1)) / 2f;
                        float cy = (event.getY(0) + event.getY(1)) / 2f;
                        if (Math.hypot(cx - twoFingerStartX, cy - twoFingerStartY)
                                > TWO_FINGER_MOVE_SLOP_PX) {
                            twoFingerMoved = true;
                        }
                    }
                    break;
                case MotionEvent.ACTION_POINTER_UP:
                    if (twoFingerGesture && event.getPointerCount() == 2) {
                        long duration = event.getEventTime() - twoFingerDownTime;
                        if (!twoFingerMoved && duration < TWO_FINGER_TAP_TIMEOUT_MS) {
                            long now = event.getEventTime();
                            if (now - lastTwoFingerTapTime < TWO_FINGER_DOUBLE_TAP_WINDOW_MS) {
                                lastTwoFingerTapTime = 0;
                                toggleVideoSound();
                            } else {
                                lastTwoFingerTapTime = now;
                            }
                        }
                        twoFingerGesture = false;
                    }
                    break;
                case MotionEvent.ACTION_UP:
                case MotionEvent.ACTION_CANCEL:
                    twoFingerGesture = false;
                    break;
            }
        }

        private void toggleVideoSound() {
            if (currentMediaHandler == null || currentMediaHandler.getCurrentMedia() == null
                    || !currentMediaHandler.getCurrentMedia().isVideo()) {
                return;
            }
            boolean newMuted = !manager.getMuteVideos();
            // Persist so the Settings switch stays in sync
            sharedPrefs.edit().putBoolean("mute_videos", newMuted).apply();
            currentMediaHandler.applyMute(newMuted);
            Log.d(TAG, "Two-finger double tap: mute=" + newMuted);
        }

        @Override
        public void onSurfaceCreated(SurfaceHolder holder) {
            super.onSurfaceCreated(holder);
            Log.d(TAG, "onSurfaceCreated");
            surfaceReady = true;
            // The size is not known yet: onSurfaceChanged (always next) starts the handler,
            // or restarts it if onSurfaceDestroyed stopped it, and shows the current item.
        }

        @Override
        public void onSurfaceDestroyed(SurfaceHolder holder) {
            Log.d(TAG, "onSurfaceDestroyed");
            surfaceReady = false;
            // Free GL / ExoPlayer while the surface still exists (before super returns).
            if (currentMediaHandler != null)
                currentMediaHandler.stop();
            super.onSurfaceDestroyed(holder);
        }

        @Override
        public void onSurfaceChanged(SurfaceHolder holder, int format, int width, int height) {
            super.onSurfaceChanged(holder, format, width, height);
            Log.d(TAG, "onSurfaceChanged: " + width + "x" + height);
            this.width = width;
            this.height = height;
            if (currentMediaHandler == null) {
                currentMediaHandler = new CurrentMediaHandler(manager, width, height, getApplicationContext(),
                        holder);
                currentMediaHandler.addNextMediaListener(this::displayCurrentMedia);
                currentMediaHandler.updateAfter(getApplicationContext(), 0);
            } else if (!currentMediaHandler.isStarted()) {
                // Surface re-created on the same engine after onSurfaceDestroyed.
                currentMediaHandler.restart(holder, width, height, isVisible());
            } else {
                // Rotation / resize: redraw the current item, do not advance.
                currentMediaHandler.onSurfaceResized(holder, width, height);
            }
        }

        @Override
        public void onVisibilityChanged(boolean visible) {
            super.onVisibilityChanged(visible);
            Log.d(TAG, "onVisibilityChanged: " + visible);
            if (currentMediaHandler != null) {
                if (visible && surfaceReady)
                    currentMediaHandler.resume(getApplicationContext());
                else
                    currentMediaHandler.pause();
            }
        }

        /** A new item is on screen and its small color bitmap is ready. */
        private void displayCurrentMedia(MediaInfo media) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1) {
                notifyColorsChanged();
            }
        }

        @RequiresApi(api = Build.VERSION_CODES.O_MR1)
        @Override
        public WallpaperColors onComputeColors() {
            if (currentMediaHandler != null && currentMediaHandler.getCurrentMedia() != null) {
                Bitmap bitmap = currentMediaHandler.getCurrentMedia().getImage();
                if (bitmap != null) {
                    return WallpaperColors.fromBitmap(bitmap);
                }
            }
            return super.onComputeColors();
        }

        /** Debounced: bulk tag edits fire many preference changes in a row. */
        private final Runnable mediaListChanged = () -> {
            try {
                if (currentMediaHandler != null) {
                    currentMediaHandler.onMediaListChanged();
                }
            } catch (Exception e) {
                Log.e(TAG, "Error applying media list change", e);
            }
        };

        private boolean isMediaListKey(String key) {
            return "pick_images".equals(key)
                    || "active_tags".equals(key)
                    || "hidden_tags".equals(key)
                    || "tag_filter_mode".equals(key)
                    || "ignored_filter_tags".equals(key)
                    // per-item tags: may move the current item in or out of the filter
                    || key.startsWith("tags_");
        }

        @Override
        public void onSharedPreferenceChanged(SharedPreferences prefs, String key) {
            if (key == null) {
                return; // prefs cleared (API 30+); nothing specific to apply
            }
            Log.d(TAG, "Preference changed: " + key);
            if (currentMediaHandler == null) {
                return; // everything is read when the handler starts
            }
            try {
                if (isMediaListKey(key)) {
                    // Keeps the current item if it still passes the filter, advances if
                    // it was excluded, and retries if the list was empty before.
                    handler.removeCallbacks(mediaListChanged);
                    handler.postDelayed(mediaListChanged, 300);
                } else if ("seconds".equals(key)) {
                    // Only the countdown of the current image changes; nothing is skipped.
                    currentMediaHandler.onIntervalChanged();
                } else if ("ordering".equals(key)) {
                    // Read on every advance: applies from the next item, no interruption.
                    Log.d(TAG, "Ordering changed: applies from the next item");
                } else if ("too_wide_images_rule".equals(key)) {
                    // Redraw the current media with the new display mode, without advancing.
                    currentMediaHandler.applyDisplayMode();
                } else if ("mute_videos".equals(key)) {
                    currentMediaHandler.applyMute(manager.getMuteVideos());
                }
                // transition_duration and swipe are read each time they are used.
            } catch (Exception e) {
                Log.e(TAG, "Error handling preference change", e);
            }
        }

        @Override
        public void onDestroy() {
            super.onDestroy();
            // Unregister listener
            sharedPrefs.unregisterOnSharedPreferenceChangeListener(this);
            handler.removeCallbacks(mediaListChanged);
            if (currentMediaHandler != null) {
                currentMediaHandler.release();
                currentMediaHandler = null;
            }
        }

        @Override
        public void onOffsetsChanged(float xOffset, float yOffset, float xOffsetStep, float yOffsetStep,
                int xPixelOffset, int yPixelOffset) {
            // ExoPlayer handles all rendering - no scrolling offset needed
            // Images/videos are rendered by ExoPlayer which handles scaling automatically
        }
    }
}
