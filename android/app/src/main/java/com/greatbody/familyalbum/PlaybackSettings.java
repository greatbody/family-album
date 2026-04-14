package com.greatbody.familyalbum;

public class PlaybackSettings {

    public static final int DEFAULT_DISPLAY_DURATION = 5000;
    public static final int DEFAULT_TRANSITION_DURATION = 1000;
    public static final int DEFAULT_AUTO_SYNC_INTERVAL = 30000;
    public static final String ORDER_SEQUENTIAL = "sequential";
    public static final String ORDER_RANDOM = "random";
    public static final String FIT_CONTAIN = "contain";
    public static final String FIT_COVER = "cover";
    public static final String FIT_WIDTH = "fit_width";

    public int displayDurationMs = DEFAULT_DISPLAY_DURATION;
    public int transitionDurationMs = DEFAULT_TRANSITION_DURATION;
    public int autoSyncIntervalMs = DEFAULT_AUTO_SYNC_INTERVAL;
    public String playOrder = ORDER_SEQUENTIAL;
    public String fitMode = FIT_CONTAIN;

    public PlaybackSettings copy() {
        PlaybackSettings settings = new PlaybackSettings();
        settings.displayDurationMs = displayDurationMs;
        settings.transitionDurationMs = transitionDurationMs;
        settings.autoSyncIntervalMs = autoSyncIntervalMs;
        settings.playOrder = playOrder;
        settings.fitMode = fitMode;
        return settings;
    }
}
