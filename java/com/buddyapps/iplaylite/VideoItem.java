package com.buddyapps.iplaylite;

import android.net.Uri;
import java.io.Serializable;

/**
 * Represents a video or audio/music media item discovered on the device.
 */
public class VideoItem implements Serializable {
    public long id;
    public boolean isAudio;
    public String uriString;
    public String title;
    public String displayName;
    public String artist;
    public String album;
    public long albumId;
    public String path;
    public String folderName;
    public String folderPath;
    public String bucketId;
    public long durationMs;
    public long sizeBytes;
    public long dateAddedSec;
    public long dateModifiedSec;
    public int width;
    public int height;
    public String mimeType;
    public String artUrl;

    public Uri getUri() {
        return Uri.parse(uriString);
    }

    public boolean isDownload() {
        String p = (path != null ? path : "").toLowerCase();
        String f = (folderName != null ? folderName : "").toLowerCase();
        return p.contains("/download") || f.equals("download") || f.equals("downloads")
                || p.contains("/telegram") || p.contains("/whatsapp");
    }

    public boolean isInDownloadFolder() {
        String p = (path != null ? path : "").toLowerCase();
        String f = (folderName != null ? folderName : "").toLowerCase();
        return p.contains("/download/") || p.contains("/downloads/")
                || f.equals("download") || f.equals("downloads");
    }

    public String getResolutionLabel() {
        if (isAudio) return "AUDIO";
        int maxDim = Math.max(width, height);
        int minDim = Math.min(width, height);
        if (minDim >= 2160 || maxDim >= 3840) return "4K";
        if (minDim >= 1080 || maxDim >= 1920) return "1080p";
        if (minDim >= 720 || maxDim >= 1280) return "720p";
        if (minDim >= 480) return "480p";
        if (minDim > 0) return minDim + "p";
        return getFormatBadge();
    }

    public String getFormatBadge() {
        String ext = MediaRepository.getExtensionLower(
                (displayName != null && !displayName.isEmpty()) ? displayName : uriString);
        if (ext.startsWith(".")) ext = ext.substring(1);
        return ext.isEmpty() ? "" : ext.toUpperCase(java.util.Locale.US);
    }

    public static String formatDuration(long ms) {
        if (ms <= 0) return "0:00";
        long totalSec = ms / 1000L;
        long sec = totalSec % 60L;
        long min = (totalSec / 60L) % 60L;
        long hr = totalSec / 3600L;
        if (hr > 0) {
            return String.format("%d:%02d:%02d", hr, min, sec);
        }
        return String.format("%d:%02d", min, sec);
    }

    public static String formatSize(long bytes) {
        if (bytes <= 0) return "0 B";
        if (bytes < 1024L) return bytes + " B";
        double kb = bytes / 1024.0;
        if (kb < 1024.0) return String.format("%.0f KB", kb);
        double mb = kb / 1024.0;
        if (mb < 1024.0) return String.format("%.1f MB", mb);
        double gb = mb / 1024.0;
        return String.format("%.2f GB", gb);
    }
}
