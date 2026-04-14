package com.greatbody.familyalbum;

import android.animation.Animator;
import android.animation.AnimatorListenerAdapter;
import android.animation.ObjectAnimator;
import android.app.Activity;
import android.content.Intent;
import android.graphics.Bitmap;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.TextUtils;
import android.util.DisplayMetrics;
import android.view.View;
import android.view.WindowManager;
import android.widget.ImageView;
import android.widget.Toast;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public class SlideshowActivity extends Activity {

    private final Handler mainHandler = new Handler(Looper.getMainLooper());
    private final ApiClient apiClient = new ApiClient();
    private final ExecutorService syncExecutor = Executors.newSingleThreadExecutor();
    private final List<PhotoItem> photos = new ArrayList<PhotoItem>();
    private final List<Integer> playQueue = new ArrayList<Integer>();
    private final PlaybackSettings playbackSettings = new PlaybackSettings();

    private ImageLoader imageLoader;
    private ImageView frontImageView;
    private ImageView backImageView;
    private int screenWidth;
    private int screenHeight;
    private boolean showingFront = true;
    private boolean syncInProgress = false;
    private boolean slideshowStarted = false;
    private int queuePosition = 0;
    private int transitionGeneration = 0;
    private String lastRequestedUrl;
    private ObjectAnimator currentFadeInAnimator;
    private ObjectAnimator currentFadeOutAnimator;

    private final Runnable slideshowRunnable = new Runnable() {
        @Override
        public void run() {
            showNextPhoto(true);
        }
    };

    private final Runnable syncRunnable = new Runnable() {
        @Override
        public void run() {
            syncFromServer();
        }
    };

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        if (!AppPreferences.hasServerUrl(this)) {
            launchSettings();
            return;
        }

        setContentView(R.layout.slideshow_activity);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        frontImageView = (ImageView) findViewById(R.id.front_image);
        backImageView = (ImageView) findViewById(R.id.back_image);

        DisplayMetrics metrics = new DisplayMetrics();
        getWindowManager().getDefaultDisplay().getMetrics(metrics);
        screenWidth = Math.max(1, metrics.widthPixels);
        screenHeight = Math.max(1, metrics.heightPixels);

        imageLoader = new ImageLoader(getCacheDir());
        applyFitMode(playbackSettings.fitMode);
        applyFullscreenFlags();
    }

    @Override
    protected void onStart() {
        super.onStart();
        if (!AppPreferences.hasServerUrl(this)) {
            launchSettings();
            return;
        }
        mainHandler.removeCallbacksAndMessages(null);
        syncFromServer();
    }

    @Override
    protected void onResume() {
        super.onResume();
        applyFullscreenFlags();
    }

    @Override
    protected void onStop() {
        super.onStop();
        mainHandler.removeCallbacksAndMessages(null);
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        mainHandler.removeCallbacksAndMessages(null);
        cancelActiveTransitions();
        syncExecutor.shutdownNow();
        if (imageLoader != null) {
            imageLoader.shutdown();
        }
    }

    @Override
    public void onWindowFocusChanged(boolean hasFocus) {
        super.onWindowFocusChanged(hasFocus);
        if (hasFocus) {
            applyFullscreenFlags();
        }
    }

    private void syncFromServer() {
        if (syncInProgress || isFinishing()) {
            return;
        }
        final String serverUrl = AppPreferences.getServerUrl(this);
        if (TextUtils.isEmpty(serverUrl)) {
            launchSettings();
            return;
        }

        syncInProgress = true;
        syncExecutor.execute(new Runnable() {
            @Override
            public void run() {
                try {
                    final PlaybackSettings latestSettings = apiClient.fetchSettings(serverUrl);
                    final List<PhotoItem> latestPhotos = apiClient.fetchPhotos(serverUrl);

                    mainHandler.post(new Runnable() {
                        @Override
                        public void run() {
                            syncInProgress = false;
                            if (isFinishing()) {
                                return;
                            }
                            updateSettings(latestSettings);
                            updatePhotos(latestPhotos);
                            if (!slideshowStarted && !photos.isEmpty()) {
                                slideshowStarted = true;
                                showNextPhoto(false);
                            }
                            scheduleNextSync();
                        }
                    });
                } catch (final Exception exception) {
                    mainHandler.post(new Runnable() {
                        @Override
                        public void run() {
                            syncInProgress = false;
                            if (!isFinishing()) {
                                Toast.makeText(SlideshowActivity.this, R.string.sync_failed, Toast.LENGTH_SHORT).show();
                                scheduleNextSync();
                            }
                        }
                    });
                }
            }
        });
    }

    private void updateSettings(PlaybackSettings latestSettings) {
        boolean playOrderChanged = !playbackSettings.playOrder.equals(latestSettings.playOrder);
        playbackSettings.displayDurationMs = latestSettings.displayDurationMs;
        playbackSettings.transitionDurationMs = latestSettings.transitionDurationMs;
        playbackSettings.autoSyncIntervalMs = latestSettings.autoSyncIntervalMs;
        playbackSettings.playOrder = latestSettings.playOrder;
        playbackSettings.fitMode = latestSettings.fitMode;
        applyFitMode(playbackSettings.fitMode);
        if (playOrderChanged && !photos.isEmpty()) {
            rebuildPlayQueue();
        }
    }

    private void updatePhotos(List<PhotoItem> latestPhotos) {
        boolean changed = photos.size() != latestPhotos.size();
        if (!changed) {
            for (int index = 0; index < latestPhotos.size(); index++) {
                if (!latestPhotos.get(index).getUrl().equals(photos.get(index).getUrl())) {
                    changed = true;
                    break;
                }
            }
        }

        photos.clear();
        photos.addAll(latestPhotos);

        if (changed || playQueue.isEmpty()) {
            rebuildPlayQueue();
        }
    }

    private void rebuildPlayQueue() {
        playQueue.clear();
        for (int index = 0; index < photos.size(); index++) {
            playQueue.add(index);
        }
        if (PlaybackSettings.ORDER_RANDOM.equalsIgnoreCase(playbackSettings.playOrder)) {
            Collections.shuffle(playQueue);
        }
        queuePosition = 0;
    }

    private void showNextPhoto(final boolean animated) {
        mainHandler.removeCallbacks(slideshowRunnable);
        if (photos.isEmpty()) {
            slideshowStarted = false;
            frontImageView.setImageBitmap(null);
            backImageView.setImageBitmap(null);
            return;
        }

        final PhotoItem nextPhoto = getNextPhoto();
        if (nextPhoto == null) {
            return;
        }

        lastRequestedUrl = nextPhoto.getUrl();
        imageLoader.load(nextPhoto.getUrl(), screenWidth, screenHeight, new ImageLoader.Callback() {
            @Override
            public void onLoaded(String url, Bitmap bitmap) {
                if (isFinishing() || !url.equals(lastRequestedUrl)) {
                    return;
                }
                displayBitmap(url, bitmap, animated);
            }

            @Override
            public void onError(String url, Exception exception) {
                if (isFinishing() || !url.equals(lastRequestedUrl)) {
                    return;
                }
                Toast.makeText(SlideshowActivity.this, R.string.image_load_failed, Toast.LENGTH_SHORT).show();
                mainHandler.postDelayed(slideshowRunnable, 2000L);
            }
        });
    }

    private PhotoItem getNextPhoto() {
        if (photos.isEmpty()) {
            return null;
        }
        if (playQueue.isEmpty() || queuePosition >= playQueue.size()) {
            rebuildPlayQueue();
        }
        if (playQueue.isEmpty()) {
            return null;
        }
        int photoIndex = playQueue.get(queuePosition);
        queuePosition++;
        if (queuePosition >= playQueue.size() && PlaybackSettings.ORDER_RANDOM.equalsIgnoreCase(playbackSettings.playOrder)) {
            rebuildPlayQueue();
        }
        return photos.get(photoIndex);
    }

    private void displayBitmap(String url, Bitmap bitmap, boolean animated) {
        final int generation = ++transitionGeneration;
        cancelActiveTransitions();

        final ImageView incomingView = showingFront ? backImageView : frontImageView;
        final ImageView outgoingView = showingFront ? frontImageView : backImageView;

        incomingView.setImageBitmap(bitmap);
        incomingView.setAlpha(animated ? 0f : 1f);
        incomingView.setVisibility(View.VISIBLE);

        if (animated && outgoingView.getDrawable() != null) {
            currentFadeInAnimator = ObjectAnimator.ofFloat(incomingView, "alpha", 0f, 1f);
            currentFadeOutAnimator = ObjectAnimator.ofFloat(outgoingView, "alpha", 1f, 0f);
            currentFadeInAnimator.setDuration(playbackSettings.transitionDurationMs);
            currentFadeOutAnimator.setDuration(playbackSettings.transitionDurationMs);
            currentFadeOutAnimator.addListener(new AnimatorListenerAdapter() {
                @Override
                public void onAnimationEnd(Animator animation) {
                    if (generation != transitionGeneration) {
                        return;
                    }
                    outgoingView.setImageBitmap(null);
                    outgoingView.setAlpha(0f);
                    currentFadeInAnimator = null;
                    currentFadeOutAnimator = null;
                }

                @Override
                public void onAnimationCancel(Animator animation) {
                    if (generation != transitionGeneration) {
                        return;
                    }
                    currentFadeInAnimator = null;
                    currentFadeOutAnimator = null;
                }
            });
            currentFadeInAnimator.start();
            currentFadeOutAnimator.start();
        } else {
            outgoingView.setImageBitmap(null);
            outgoingView.setAlpha(0f);
            incomingView.setAlpha(1f);
            currentFadeInAnimator = null;
            currentFadeOutAnimator = null;
        }

        showingFront = !showingFront;
        slideshowStarted = true;
        mainHandler.postDelayed(slideshowRunnable, playbackSettings.displayDurationMs);
    }

    private void cancelActiveTransitions() {
        if (currentFadeInAnimator != null) {
            currentFadeInAnimator.cancel();
            currentFadeInAnimator = null;
        }
        if (currentFadeOutAnimator != null) {
            currentFadeOutAnimator.cancel();
            currentFadeOutAnimator = null;
        }
    }

    private void scheduleNextSync() {
        mainHandler.removeCallbacks(syncRunnable);
        mainHandler.postDelayed(syncRunnable, playbackSettings.autoSyncIntervalMs);
    }

    private void applyFitMode(String fitMode) {
        ImageView.ScaleType scaleType = ImageView.ScaleType.CENTER_INSIDE;
        if (PlaybackSettings.FIT_COVER.equalsIgnoreCase(fitMode)) {
            scaleType = ImageView.ScaleType.CENTER_CROP;
        } else if (PlaybackSettings.FIT_WIDTH.equalsIgnoreCase(fitMode)) {
            scaleType = ImageView.ScaleType.FIT_CENTER;
        }

        if (frontImageView != null) {
            frontImageView.setScaleType(scaleType);
        }
        if (backImageView != null) {
            backImageView.setScaleType(scaleType);
        }
    }

    private void applyFullscreenFlags() {
        View decorView = getWindow().getDecorView();
        decorView.setSystemUiVisibility(
                View.SYSTEM_UI_FLAG_LAYOUT_STABLE
                        | View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION
                        | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN
                        | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION
                        | View.SYSTEM_UI_FLAG_FULLSCREEN
                        | View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY);
    }

    private void launchSettings() {
        Intent intent = new Intent(this, SettingsActivity.class);
        startActivity(intent);
        finish();
    }
}
