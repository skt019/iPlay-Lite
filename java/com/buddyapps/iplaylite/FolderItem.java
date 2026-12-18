package com.buddyapps.iplaylite;

import java.util.ArrayList;
import java.util.List;

/**
 * Represents a folder on the phone containing video files.
 */
public class FolderItem {
    public String key;
    public String name;
    public String path;
    public long totalSizeBytes;
    public long latestDateSec;
    public int totalVideoCount;
    public int totalAudioCount;
    public boolean isTreeNode;
    public FolderItem parent;
    public final List<VideoItem> videos = new ArrayList<>();
    public final List<FolderItem> subfolders = new ArrayList<>();

    public FolderItem(String key, String name, String path) {
        this.key = key;
        this.name = name;
        this.path = path;
    }

    public void addVideo(VideoItem v) {
        videos.add(v);
        totalSizeBytes += Math.max(0L, v.sizeBytes);
        long t = Math.max(v.dateAddedSec, v.dateModifiedSec);
        if (t > latestDateSec) {
            latestDateSec = t;
        }
        if (v.isAudio) totalAudioCount++;
        else totalVideoCount++;
    }

    public int getTotalMediaCount() {
        return totalVideoCount + totalAudioCount;
    }

    public List<VideoItem> collectAllMediaRecursive() {
        List<VideoItem> out = new ArrayList<>(videos);
        for (FolderItem sub : subfolders) {
            out.addAll(sub.collectAllMediaRecursive());
        }
        return out;
    }
}
