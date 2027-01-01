package com.example.core.java;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * Sanitizes YouTube Shorts titles, descriptions, and hashtags to prevent spam or truncation.
 */
public final class HashtagSanitizer {

    public static final int MAX_YOUTUBE_TITLE_LENGTH = 100;
    public static final int MAX_YOUTUBE_HASHTAGS = 12;

    private HashtagSanitizer() {}

    public static String sanitizeTitle(String rawTitle) {
        if (rawTitle == null) {
            return "";
        }
        String cleaned = rawTitle.replaceAll("[\\r\\n\\t]+", " ").replaceAll("\\s{2,}", " ").trim();
        if (cleaned.length() > MAX_YOUTUBE_TITLE_LENGTH) {
            cleaned = cleaned.substring(0, MAX_YOUTUBE_TITLE_LENGTH - 1).trim();
        }
        return cleaned;
    }

    public static String sanitizeHashtags(String rawHashtags) {
        if (rawHashtags == null || rawHashtags.trim().isEmpty()) {
            return "#Shorts";
        }
        String[] tokens = rawHashtags.split("[\\s,;]+");
        Set<String> uniqueTags = new LinkedHashSet<>();
        uniqueTags.add("#Shorts");
        for (String token : tokens) {
            if (uniqueTags.size() >= MAX_YOUTUBE_HASHTAGS) {
                break;
            }
            String stripped = token.replaceAll("[^a-zA-Z0-9_\\p{L}]", "");
            if (stripped.length() >= 2 && stripped.length() <= 35) {
                String tag = "#" + stripped;
                if (!containsIgnoreCase(uniqueTags, tag)) {
                    uniqueTags.add(tag);
                }
            }
        }
        List<String> result = new ArrayList<>(uniqueTags);
        return String.join(" ", result);
    }

    private static boolean containsIgnoreCase(Set<String> tags, String candidate) {
        String lower = candidate.toLowerCase(Locale.ROOT);
        for (String existing : tags) {
            if (existing.toLowerCase(Locale.ROOT).equals(lower)) {
                return true;
            }
        }
        return false;
    }
}
