package com.example.core.java;

/**
 * Estimates YouTube Data API v3 daily quota usage against the default 10,000 unit allocation.
 */
public final class YouTubeQuotaCalculator {

    public static final int DEFAULT_DAILY_LIMIT = 10_000;
    public static final int COST_VIDEO_UPLOAD = 1_600;
    public static final int COST_SEARCH_LIST = 100;
    public static final int COST_CHANNELS_LIST = 1;
    public static final int COST_VIDEOS_LIST = 1;

    private YouTubeQuotaCalculator() {}

    public static int estimateRemainingUploads(int usedUnitsToday) {
        int remaining = Math.max(0, DEFAULT_DAILY_LIMIT - Math.max(0, usedUnitsToday));
        return remaining / COST_VIDEO_UPLOAD;
    }

    public static int estimatePercentUsed(int usedUnitsToday) {
        int clamped = Math.max(0, Math.min(usedUnitsToday, DEFAULT_DAILY_LIMIT));
        return (int) Math.round((clamped * 100.0) / DEFAULT_DAILY_LIMIT);
    }
}
