package com.example.core.java;

import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.Locale;
import java.util.Set;

/**
 * Validates video files against YouTube Shorts technical requirements before AI analysis or upload.
 */
public final class MediaFormatValidator {

    public static final int MAX_SHORTS_DURATION_SECONDS = 180;
    public static final long MAX_RECOMMENDED_SIZE_BYTES = 256L * 1024L * 1024L;

    private static final Set<String> SUPPORTED_MIME_TYPES = Collections.unmodifiableSet(
        new HashSet<>(Arrays.asList(
            "video/mp4",
            "video/quicktime",
            "video/webm",
            "video/x-m4v",
            "video/3gpp"
        ))
    );

    private MediaFormatValidator() {}

    public static ValidationResult validate(
            String mimeType,
            long sizeBytes,
            int durationSeconds,
            int widthPx,
            int heightPx
    ) {
        String normalizedMime = mimeType == null ? "" : mimeType.trim().toLowerCase(Locale.ROOT);
        if (!normalizedMime.isEmpty() && !SUPPORTED_MIME_TYPES.contains(normalizedMime)) {
            return ValidationResult.error("Unsupported video format: " + normalizedMime + ". Use MP4, MOV, or WebM.");
        }
        if (sizeBytes > MAX_RECOMMENDED_SIZE_BYTES) {
            return ValidationResult.error("File exceeds 256 MB mobile upload safety limit.");
        }
        if (durationSeconds > MAX_SHORTS_DURATION_SECONDS) {
            return ValidationResult.warning("Duration (" + durationSeconds + "s) exceeds 3-minute YouTube Shorts limit.");
        }
        if (widthPx > 0 && heightPx > 0 && widthPx > heightPx) {
            return ValidationResult.warning("Landscape video detected (" + widthPx + "x" + heightPx + "). Vertical 9:16 is recommended for Shorts.");
        }
        return ValidationResult.valid();
    }

    public static String sanitizeFilename(String rawName) {
        if (rawName == null || rawName.trim().isEmpty()) {
            return "reelsflow_video.mp4";
        }
        String cleaned = rawName.trim().replaceAll("[^a-zA-Z0-9._\\-]", "_");
        return cleaned.length() > 80 ? cleaned.substring(0, 80) : cleaned;
    }

    public static final class ValidationResult {
        public final boolean isAcceptable;
        public final boolean hasWarning;
        public final String message;

        private ValidationResult(boolean isAcceptable, boolean hasWarning, String message) {
            this.isAcceptable = isAcceptable;
            this.hasWarning = hasWarning;
            this.message = message;
        }

        public static ValidationResult valid() {
            return new ValidationResult(true, false, "Format eligible for YouTube Shorts.");
        }

        public static ValidationResult warning(String message) {
            return new ValidationResult(true, true, message);
        }

        public static ValidationResult error(String message) {
            return new ValidationResult(false, false, message);
        }
    }
}
