package com.buddyapps.iplaylite;

import android.app.Activity;
import android.app.PendingIntent;
import android.app.RecoverableSecurityException;
import android.content.ContentResolver;
import android.content.ContentUris;
import android.content.Context;
import android.content.IntentSender;
import android.database.Cursor;
import android.media.MediaScannerConnection;
import android.net.Uri;
import android.os.Build;
import android.os.Environment;
import android.provider.DocumentsContract;
import android.provider.MediaStore;
import android.provider.OpenableColumns;
import java.io.File;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * Loads device videos, music/audio tracks, and folders from MediaStore.
 */
public class MediaRepository {
    private static volatile boolean libraryDirty = false;

    public static void markLibraryDirty() {
        libraryDirty = true;
    }

    public static boolean consumeLibraryDirty() {
        boolean d = libraryDirty;
        libraryDirty = false;
        return d;
    }

    public static class LibraryData {
        public final List<VideoItem> allVideos = new ArrayList<>();
        public final List<VideoItem> recentVideos = new ArrayList<>();
        public final List<VideoItem> recentDownloads = new ArrayList<>();
        public final List<FolderItem> folders = new ArrayList<>();

        public final List<VideoItem> allMusic = new ArrayList<>();
        public final List<VideoItem> recentMusic = new ArrayList<>();
        public final List<VideoItem> musicDownloads = new ArrayList<>();
        public final List<FolderItem> musicFolders = new ArrayList<>();
        public final List<FolderItem> allMusicFoldersUnfiltered = new ArrayList<>();
        public final List<FolderItem> allMediaFolders = new ArrayList<>();

        public final Map<String, VideoItem> byUri = new HashMap<>();
    }

    public static final Set<String> VIDEO_EXTS = new HashSet<>(Arrays.asList(
            ".mp4", ".m4v", ".mkv", ".webm", ".mov", ".avi", ".flv", ".f4v",
            ".wmv", ".asf", ".3gp", ".3g2", ".ts", ".m2ts", ".mts", ".m2t",
            ".vob", ".mpg", ".mpeg", ".mpe", ".mpv", ".m2v", ".ogv", ".rmvb",
            ".rm", ".divx", ".xvid", ".mxf", ".dat", ".264", ".265", ".hevc",
            ".ivf", ".wtv", ".vro"
    ));

    public static final Set<String> AUDIO_EXTS = new HashSet<>(Arrays.asList(
            ".mp3", ".m4a", ".m4b", ".aac", ".flac", ".alac", ".wav", ".wave",
            ".ogg", ".oga", ".opus", ".wma", ".ac3", ".eac3", ".dts", ".truehd",
            ".thd", ".mlp", ".ape", ".wv", ".wvc", ".aiff", ".aif", ".aifc",
            ".amr", ".awb", ".dsf", ".dff", ".mpc", ".spx", ".mka", ".mp2",
            ".mp1", ".caf", ".au", ".snd", ".ra", ".mid", ".midi"
    ));

    public static String getExtensionLower(String nameOrUri) {
        if (nameOrUri == null) return "";
        String s = nameOrUri;
        int q = s.indexOf('?');
        if (q >= 0) s = s.substring(0, q);
        int dot = s.lastIndexOf('.');
        if (dot < 0 || dot >= s.length() - 1) return "";
        String ext = s.substring(dot).toLowerCase(Locale.US);
        return ext.length() <= 8 ? ext : "";
    }

    public static boolean isKnownVideoExtension(String nameOrUri) {
        return VIDEO_EXTS.contains(getExtensionLower(nameOrUri));
    }

    public static boolean isKnownAudioExtension(String nameOrUri) {
        return AUDIO_EXTS.contains(getExtensionLower(nameOrUri));
    }

    public static boolean hasAllFilesAccess(Context context) {
        if (Build.VERSION.SDK_INT >= 30) {
            return Environment.isExternalStorageManager();
        }
        return true;
    }

    public static LibraryData loadLibrary(Context context, boolean showShortClips) {
        LibraryData data = new LibraryData();
        Set<String> seenPaths = new HashSet<>();
        Set<String> seenUris = new HashSet<>();
        loadVideos(context, data, showShortClips, seenPaths);
        loadMusic(context, data, showShortClips, seenPaths);
        loadAdditionalMediaFormats(context, data, showShortClips, seenPaths);
        if (hasAllFilesAccess(context)) {
            scanDirectStorageExoticMedia(data, seenPaths);
        }
        for (VideoItem item : data.allVideos) {
            if (item.uriString != null) seenUris.add(item.uriString);
        }
        for (VideoItem item : data.allMusic) {
            if (item.uriString != null) seenUris.add(item.uriString);
        }
        loadSafFoldersAndPickedFiles(context, data, seenUris);
        finalizeLibraryLists(context, data);
        return data;
    }

    private static void loadVideos(Context context, LibraryData data, boolean showShortClips, Set<String> seenPaths) {
        ContentResolver cr = context.getContentResolver();
        List<String> projectionList = new ArrayList<>();
        projectionList.add(MediaStore.Video.Media._ID);
        projectionList.add(MediaStore.Video.Media.TITLE);
        projectionList.add(MediaStore.Video.Media.DISPLAY_NAME);
        projectionList.add(MediaStore.Video.Media.DURATION);
        projectionList.add(MediaStore.Video.Media.SIZE);
        projectionList.add(MediaStore.Video.Media.DATE_ADDED);
        projectionList.add(MediaStore.Video.Media.DATE_MODIFIED);
        projectionList.add(MediaStore.Video.Media.WIDTH);
        projectionList.add(MediaStore.Video.Media.HEIGHT);
        projectionList.add(MediaStore.Video.Media.MIME_TYPE);
        projectionList.add(MediaStore.Video.Media.BUCKET_ID);
        projectionList.add(MediaStore.Video.Media.BUCKET_DISPLAY_NAME);
        projectionList.add(MediaStore.Video.Media.DATA);
        if (Build.VERSION.SDK_INT >= 29) {
            projectionList.add(MediaStore.Video.Media.RELATIVE_PATH);
        }

        String[] projection = projectionList.toArray(new String[0]);
        String sortOrder = MediaStore.Video.Media.DATE_ADDED + " DESC, "
                + MediaStore.Video.Media.DATE_MODIFIED + " DESC";

        Cursor cursor = null;
        try {
            cursor = cr.query(
                    MediaStore.Video.Media.EXTERNAL_CONTENT_URI,
                    projection, null, null, sortOrder);
            if (cursor != null) {
                int idxId = cursor.getColumnIndexOrThrow(MediaStore.Video.Media._ID);
                int idxTitle = cursor.getColumnIndex(MediaStore.Video.Media.TITLE);
                int idxName = cursor.getColumnIndex(MediaStore.Video.Media.DISPLAY_NAME);
                int idxDur = cursor.getColumnIndex(MediaStore.Video.Media.DURATION);
                int idxSize = cursor.getColumnIndex(MediaStore.Video.Media.SIZE);
                int idxAdded = cursor.getColumnIndex(MediaStore.Video.Media.DATE_ADDED);
                int idxMod = cursor.getColumnIndex(MediaStore.Video.Media.DATE_MODIFIED);
                int idxW = cursor.getColumnIndex(MediaStore.Video.Media.WIDTH);
                int idxH = cursor.getColumnIndex(MediaStore.Video.Media.HEIGHT);
                int idxMime = cursor.getColumnIndex(MediaStore.Video.Media.MIME_TYPE);
                int idxBucketId = cursor.getColumnIndex(MediaStore.Video.Media.BUCKET_ID);
                int idxBucketName = cursor.getColumnIndex(MediaStore.Video.Media.BUCKET_DISPLAY_NAME);
                int idxData = cursor.getColumnIndex(MediaStore.Video.Media.DATA);
                int idxRelPath = Build.VERSION.SDK_INT >= 29
                        ? cursor.getColumnIndex(MediaStore.Video.Media.RELATIVE_PATH) : -1;

                while (cursor.moveToNext()) {
                    long id = cursor.getLong(idxId);
                    String displayName = idxName >= 0 ? cursor.getString(idxName) : null;
                    String title = idxTitle >= 0 ? cursor.getString(idxTitle) : null;
                    String path = idxData >= 0 ? cursor.getString(idxData) : null;
                    String relPath = idxRelPath >= 0 ? cursor.getString(idxRelPath) : null;

                    if (displayName != null && displayName.startsWith(".trashed")) continue;
                    if (path != null && path.contains("/.trashed")) continue;
                    long size = idxSize >= 0 ? cursor.getLong(idxSize) : 0L;
                    if (size <= 0L) continue;
                    long dur = idxDur >= 0 ? cursor.getLong(idxDur) : 0L;
                    if (!showShortClips && dur > 0 && dur < 5000L) continue;

                    VideoItem item = new VideoItem();
                    item.id = id;
                    item.isAudio = false;
                    item.uriString = ContentUris.withAppendedId(
                            MediaStore.Video.Media.EXTERNAL_CONTENT_URI, id).toString();
                    item.displayName = displayName != null && !displayName.isEmpty()
                            ? displayName : (title != null ? title : "Video " + id);
                    item.title = (title != null && !title.isEmpty())
                            ? title : stripExtension(item.displayName);
                    item.durationMs = dur;
                    item.sizeBytes = size;
                    item.dateAddedSec = idxAdded >= 0 ? cursor.getLong(idxAdded) : 0L;
                    item.dateModifiedSec = idxMod >= 0 ? cursor.getLong(idxMod) : 0L;
                    item.width = idxW >= 0 ? cursor.getInt(idxW) : 0;
                    item.height = idxH >= 0 ? cursor.getInt(idxH) : 0;
                    item.mimeType = idxMime >= 0 ? cursor.getString(idxMime) : "video/*";
                    item.path = path != null ? path : (relPath != null ? relPath + item.displayName : "");

                    String bucketName = idxBucketName >= 0 ? cursor.getString(idxBucketName) : null;
                    String bucketId = idxBucketId >= 0 ? cursor.getString(idxBucketId) : null;
                    String folderPath = deriveFolderPath(path, relPath);
                    if (bucketName == null || bucketName.trim().isEmpty()) {
                        bucketName = deriveFolderName(folderPath);
                    }
                    item.folderName = bucketName;
                    item.folderPath = folderPath;
                    item.bucketId = (bucketId != null && !bucketId.isEmpty()) ? bucketId : folderPath;

                    data.allVideos.add(item);
                    data.byUri.put(item.uriString, item);
                    if (path != null && !path.isEmpty()) seenPaths.add(path);
                }
            }
        } catch (SecurityException ignored) {
        } finally {
            if (cursor != null) cursor.close();
        }
    }

    private static void loadMusic(Context context, LibraryData data, boolean showShortClips, Set<String> seenPaths) {
        ContentResolver cr = context.getContentResolver();
        List<String> projectionList = new ArrayList<>();
        projectionList.add(MediaStore.Audio.Media._ID);
        projectionList.add(MediaStore.Audio.Media.TITLE);
        projectionList.add(MediaStore.Audio.Media.DISPLAY_NAME);
        projectionList.add(MediaStore.Audio.Media.ARTIST);
        projectionList.add(MediaStore.Audio.Media.ALBUM);
        projectionList.add(MediaStore.Audio.Media.ALBUM_ID);
        projectionList.add(MediaStore.Audio.Media.DURATION);
        projectionList.add(MediaStore.Audio.Media.SIZE);
        projectionList.add(MediaStore.Audio.Media.DATE_ADDED);
        projectionList.add(MediaStore.Audio.Media.DATE_MODIFIED);
        projectionList.add(MediaStore.Audio.Media.MIME_TYPE);
        projectionList.add(MediaStore.Audio.Media.DATA);
        if (Build.VERSION.SDK_INT >= 29) {
            projectionList.add(MediaStore.Audio.Media.BUCKET_ID);
            projectionList.add(MediaStore.Audio.Media.BUCKET_DISPLAY_NAME);
            projectionList.add(MediaStore.Audio.Media.RELATIVE_PATH);
        }

        String[] projection = projectionList.toArray(new String[0]);
        String sortOrder = MediaStore.Audio.Media.DATE_ADDED + " DESC, "
                + MediaStore.Audio.Media.DATE_MODIFIED + " DESC";

        Cursor cursor = null;
        try {
            cursor = cr.query(
                    MediaStore.Audio.Media.EXTERNAL_CONTENT_URI,
                    projection, null, null, sortOrder);
            if (cursor != null) {
                int idxId = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media._ID);
                int idxTitle = cursor.getColumnIndex(MediaStore.Audio.Media.TITLE);
                int idxName = cursor.getColumnIndex(MediaStore.Audio.Media.DISPLAY_NAME);
                int idxArtist = cursor.getColumnIndex(MediaStore.Audio.Media.ARTIST);
                int idxAlbum = cursor.getColumnIndex(MediaStore.Audio.Media.ALBUM);
                int idxAlbumId = cursor.getColumnIndex(MediaStore.Audio.Media.ALBUM_ID);
                int idxDur = cursor.getColumnIndex(MediaStore.Audio.Media.DURATION);
                int idxSize = cursor.getColumnIndex(MediaStore.Audio.Media.SIZE);
                int idxAdded = cursor.getColumnIndex(MediaStore.Audio.Media.DATE_ADDED);
                int idxMod = cursor.getColumnIndex(MediaStore.Audio.Media.DATE_MODIFIED);
                int idxMime = cursor.getColumnIndex(MediaStore.Audio.Media.MIME_TYPE);
                int idxData = cursor.getColumnIndex(MediaStore.Audio.Media.DATA);
                int idxBucketId = Build.VERSION.SDK_INT >= 29
                        ? cursor.getColumnIndex(MediaStore.Audio.Media.BUCKET_ID) : -1;
                int idxBucketName = Build.VERSION.SDK_INT >= 29
                        ? cursor.getColumnIndex(MediaStore.Audio.Media.BUCKET_DISPLAY_NAME) : -1;
                int idxRelPath = Build.VERSION.SDK_INT >= 29
                        ? cursor.getColumnIndex(MediaStore.Audio.Media.RELATIVE_PATH) : -1;

                while (cursor.moveToNext()) {
                    long id = cursor.getLong(idxId);
                    String displayName = idxName >= 0 ? cursor.getString(idxName) : null;
                    String title = idxTitle >= 0 ? cursor.getString(idxTitle) : null;
                    String path = idxData >= 0 ? cursor.getString(idxData) : null;
                    String relPath = idxRelPath >= 0 ? cursor.getString(idxRelPath) : null;

                    if (displayName != null && displayName.startsWith(".trashed")) continue;
                    if (path != null && (path.contains("/.trashed") || path.contains("/Notifications/")
                            || path.contains("/Ringtones/") || path.contains("/Alarms/"))) continue;
                    long size = idxSize >= 0 ? cursor.getLong(idxSize) : 0L;
                    if (size <= 0L) continue;
                    long dur = idxDur >= 0 ? cursor.getLong(idxDur) : 0L;
                    if (!showShortClips && dur > 0 && dur < 5000L) continue;

                    VideoItem item = new VideoItem();
                    item.id = id;
                    item.isAudio = true;
                    item.uriString = ContentUris.withAppendedId(
                            MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, id).toString();
                    item.displayName = displayName != null && !displayName.isEmpty()
                            ? displayName : (title != null ? title : "Audio " + id);
                    item.title = (title != null && !title.isEmpty())
                            ? title : stripExtension(item.displayName);
                    String artist = idxArtist >= 0 ? cursor.getString(idxArtist) : null;
                    item.artist = (artist == null || artist.equals("<unknown>") || artist.trim().isEmpty())
                            ? "Unknown Artist" : artist;
                    String album = idxAlbum >= 0 ? cursor.getString(idxAlbum) : null;
                    item.album = (album == null || album.trim().isEmpty()) ? "Music" : album;
                    item.albumId = idxAlbumId >= 0 ? cursor.getLong(idxAlbumId) : 0L;
                    item.durationMs = dur;
                    item.sizeBytes = size;
                    item.dateAddedSec = idxAdded >= 0 ? cursor.getLong(idxAdded) : 0L;
                    item.dateModifiedSec = idxMod >= 0 ? cursor.getLong(idxMod) : 0L;
                    item.mimeType = idxMime >= 0 ? cursor.getString(idxMime) : "audio/*";
                    item.path = path != null ? path : (relPath != null ? relPath + item.displayName : "");

                    String bucketName = idxBucketName >= 0 ? cursor.getString(idxBucketName) : null;
                    String bucketId = idxBucketId >= 0 ? cursor.getString(idxBucketId) : null;
                    String folderPath = deriveFolderPath(path, relPath);
                    if (bucketName == null || bucketName.trim().isEmpty()) {
                        bucketName = deriveFolderName(folderPath);
                    }
                    item.folderName = bucketName;
                    item.folderPath = folderPath;
                    item.bucketId = (bucketId != null && !bucketId.isEmpty()) ? bucketId : folderPath;

                    data.allMusic.add(item);
                    data.byUri.put(item.uriString, item);
                    if (path != null && !path.isEmpty()) seenPaths.add(path);
                }
            }
        } catch (SecurityException ignored) {
        } finally {
            if (cursor != null) cursor.close();
        }
    }

    /** Pick up exotic video/audio containers Android skips from Video/Audio tables (.flv, .vob, .rmvb, .wma, .ac3, .dts, .ape, .alac, .dsf, etc.). */
    private static void loadAdditionalMediaFormats(
            Context context, LibraryData data, boolean showShortClips, Set<String> seenPaths) {
        ContentResolver cr = context.getContentResolver();
        List<String> cols = new ArrayList<>();
        cols.add(MediaStore.Files.FileColumns._ID);
        cols.add(MediaStore.Files.FileColumns.DISPLAY_NAME);
        cols.add(MediaStore.Files.FileColumns.TITLE);
        cols.add(MediaStore.Files.FileColumns.SIZE);
        cols.add(MediaStore.Files.FileColumns.DATE_ADDED);
        cols.add(MediaStore.Files.FileColumns.DATE_MODIFIED);
        cols.add(MediaStore.Files.FileColumns.MIME_TYPE);
        cols.add(MediaStore.Files.FileColumns.DATA);
        if (Build.VERSION.SDK_INT >= 29) {
            cols.add(MediaStore.Files.FileColumns.RELATIVE_PATH);
        }
        Cursor cursor = null;
        try {
            Uri filesUri = MediaStore.Files.getContentUri("external");
            cursor = cr.query(filesUri, cols.toArray(new String[0]),
                    MediaStore.Files.FileColumns.SIZE + " > 0", null,
                    MediaStore.Files.FileColumns.DATE_ADDED + " DESC");
            if (cursor != null) {
                int idxId = cursor.getColumnIndexOrThrow(MediaStore.Files.FileColumns._ID);
                int idxName = cursor.getColumnIndex(MediaStore.Files.FileColumns.DISPLAY_NAME);
                int idxTitle = cursor.getColumnIndex(MediaStore.Files.FileColumns.TITLE);
                int idxSize = cursor.getColumnIndex(MediaStore.Files.FileColumns.SIZE);
                int idxAdded = cursor.getColumnIndex(MediaStore.Files.FileColumns.DATE_ADDED);
                int idxMod = cursor.getColumnIndex(MediaStore.Files.FileColumns.DATE_MODIFIED);
                int idxMime = cursor.getColumnIndex(MediaStore.Files.FileColumns.MIME_TYPE);
                int idxData = cursor.getColumnIndex(MediaStore.Files.FileColumns.DATA);
                int idxRelPath = Build.VERSION.SDK_INT >= 29
                        ? cursor.getColumnIndex(MediaStore.Files.FileColumns.RELATIVE_PATH) : -1;

                while (cursor.moveToNext()) {
                    String path = idxData >= 0 ? cursor.getString(idxData) : null;
                    String displayName = idxName >= 0 ? cursor.getString(idxName) : null;
                    String probeName = (displayName != null && !displayName.isEmpty())
                            ? displayName : (path != null ? new File(path).getName() : null);
                    if (probeName == null || probeName.startsWith(".")) continue;
                    if (path != null && (path.contains("/.trashed") || path.contains("/Android/data/")
                            || path.contains("/Notifications/") || path.contains("/Ringtones/") || path.contains("/Alarms/"))) {
                        continue;
                    }
                    if (path != null && seenPaths.contains(path)) continue;

                    boolean isVid = isKnownVideoExtension(probeName);
                    boolean isAud = !isVid && isKnownAudioExtension(probeName);
                    if (!isVid && !isAud) continue;

                    long id = cursor.getLong(idxId);
                    long size = idxSize >= 0 ? cursor.getLong(idxSize) : 0L;
                    if (size <= 0L) continue;
                    String title = idxTitle >= 0 ? cursor.getString(idxTitle) : null;
                    String relPath = idxRelPath >= 0 ? cursor.getString(idxRelPath) : null;

                    VideoItem item = new VideoItem();
                    item.id = id;
                    item.isAudio = isAud;
                    item.uriString = (path != null && !path.isEmpty() && new File(path).canRead())
                            ? Uri.fromFile(new File(path)).toString()
                            : ContentUris.withAppendedId(filesUri, id).toString();
                    item.displayName = probeName;
                    item.title = (title != null && !title.isEmpty()) ? title : stripExtension(probeName);
                    if (isAud) {
                        item.artist = "Audio Track";
                        item.album = deriveFolderName(deriveFolderPath(path, relPath));
                    }
                    item.durationMs = 0L;
                    item.sizeBytes = size;
                    item.dateAddedSec = idxAdded >= 0 ? cursor.getLong(idxAdded) : 0L;
                    item.dateModifiedSec = idxMod >= 0 ? cursor.getLong(idxMod) : 0L;
                    String mime = idxMime >= 0 ? cursor.getString(idxMime) : null;
                    item.mimeType = (mime != null && !mime.isEmpty()) ? mime : (isAud ? "audio/*" : "video/*");
                    item.path = path != null ? path : (relPath != null ? relPath + probeName : "");

                    String folderPath = deriveFolderPath(path, relPath);
                    item.folderPath = folderPath;
                    item.folderName = deriveFolderName(folderPath);
                    item.bucketId = folderPath;

                    if (isAud) {
                        data.allMusic.add(item);
                    } else {
                        data.allVideos.add(item);
                    }
                    data.byUri.put(item.uriString, item);
                    if (path != null && !path.isEmpty()) seenPaths.add(path);
                }
            }
        } catch (Throwable ignored) {
        } finally {
            if (cursor != null) cursor.close();
        }
    }

    /** Direct filesystem walk (when All-Files Access or legacy storage is available) for .rmvb, .rm, .vob, etc. skipped by MediaStore. */
    private static void scanDirectStorageExoticMedia(LibraryData data, Set<String> seenPaths) {
        Set<File> roots = new LinkedHashSet<>();
        File primary = Environment.getExternalStorageDirectory();
        if (primary != null && primary.exists() && primary.isDirectory()) {
            roots.add(primary);
        }
        File storageDir = new File("/storage");
        File[] volumes = storageDir.listFiles();
        if (volumes != null) {
            for (File vol : volumes) {
                if (vol == null || !vol.isDirectory()) continue;
                String n = vol.getName();
                if ("emulated".equalsIgnoreCase(n) || "self".equalsIgnoreCase(n) || n.startsWith(".")) continue;
                if (vol.canRead()) roots.add(vol);
            }
        }
        for (File root : roots) {
            walkExoticMediaDir(root, data, seenPaths, 0);
        }
    }

    private static void walkExoticMediaDir(File dir, LibraryData data, Set<String> seenPaths, int depth) {
        if (dir == null || depth > 6 || data.allVideos.size() + data.allMusic.size() > 8000) return;
        File[] children = dir.listFiles();
        if (children == null) return;
        for (File f : children) {
            if (f == null) continue;
            String name = f.getName();
            if (name == null || name.isEmpty() || name.startsWith(".")) continue;
            if (f.isDirectory()) {
                String path = f.getAbsolutePath();
                if (path.endsWith("/Android") || path.contains("/Android/data") || path.contains("/Android/obb")) {
                    continue;
                }
                walkExoticMediaDir(f, data, seenPaths, depth + 1);
                continue;
            }
            if (!f.isFile() || !f.canRead()) continue;
            long size = f.length();
            if (size <= 0L) continue;
            String absPath = f.getAbsolutePath();
            if (seenPaths.contains(absPath)) continue;
            if (absPath.contains("/.trashed") || absPath.contains("/Notifications/")
                    || absPath.contains("/Ringtones/") || absPath.contains("/Alarms/")) {
                continue;
            }
            boolean isVid = isKnownVideoExtension(name);
            boolean isAud = !isVid && isKnownAudioExtension(name);
            if (!isVid && !isAud) continue;

            VideoItem item = new VideoItem();
            item.id = 0L;
            item.isAudio = isAud;
            item.uriString = Uri.fromFile(f).toString();
            item.displayName = name;
            item.title = stripExtension(name);
            if (isAud) {
                item.artist = "Audio Track";
                item.album = deriveFolderName(deriveFolderPath(absPath, null));
            }
            item.durationMs = 0L;
            item.sizeBytes = size;
            long modSec = f.lastModified() / 1000L;
            item.dateAddedSec = modSec;
            item.dateModifiedSec = modSec;
            item.mimeType = isAud ? "audio/*" : "video/*";
            item.path = absPath;

            String folderPath = deriveFolderPath(absPath, null);
            item.folderPath = folderPath;
            item.folderName = deriveFolderName(folderPath);
            item.bucketId = folderPath;

            if (isAud) {
                data.allMusic.add(item);
            } else {
                data.allVideos.add(item);
            }
            data.byUri.put(item.uriString, item);
            seenPaths.add(absPath);
        }
    }

    /** Loads any persisted SAF folders and manually picked files (works on Android 11+ even without All-Files Access). */
    private static void loadSafFoldersAndPickedFiles(Context context, LibraryData data, Set<String> seenUris) {
        SettingsStore st = new SettingsStore(context);
        ContentResolver cr = context.getContentResolver();
        for (String treeStr : st.getSafFolderUris()) {
            try {
                Uri treeUri = Uri.parse(treeStr);
                String rootDocId = DocumentsContract.getTreeDocumentId(treeUri);
                String folderName = deriveSafFolderName(rootDocId);
                walkSafTree(cr, treeUri, rootDocId, folderName, "SAF:/" + folderName, data, seenUris, 0);
            } catch (Throwable ignored) {}
        }
        for (String docStr : st.getPickedMediaUris()) {
            if (seenUris.contains(docStr)) continue;
            try {
                Uri docUri = Uri.parse(docStr);
                String[] meta = queryOpenableMeta(cr, docUri);
                String name = meta[0];
                if (name == null || name.isEmpty()) name = docUri.getLastPathSegment();
                if (name == null || name.isEmpty()) continue;
                boolean isVid = isKnownVideoExtension(name);
                boolean isAud = !isVid && isKnownAudioExtension(name);
                if (!isVid && !isAud) continue;
                long size = 0L;
                try { size = Long.parseLong(meta[1]); } catch (Throwable ignored) {}
                VideoItem item = new VideoItem();
                item.id = 0L;
                item.isAudio = isAud;
                item.uriString = docStr;
                item.displayName = name;
                item.title = stripExtension(name);
                item.sizeBytes = size;
                item.mimeType = isAud ? "audio/*" : "video/*";
                item.path = name;
                item.folderPath = "Picked Files";
                item.folderName = "Picked Files";
                item.bucketId = "saf_picked_files";
                if (isAud) {
                    item.artist = "Audio Track";
                    item.album = "Picked Files";
                    data.allMusic.add(item);
                } else {
                    data.allVideos.add(item);
                }
                data.byUri.put(item.uriString, item);
                seenUris.add(docStr);
            } catch (Throwable ignored) {}
        }
    }

    private static void walkSafTree(
            ContentResolver cr, Uri treeUri, String parentDocId,
            String folderName, String folderBucket,
            LibraryData data, Set<String> seenUris, int depth) {
        if (depth > 3 || data.allVideos.size() + data.allMusic.size() > 8000) return;
        Uri childrenUri = DocumentsContract.buildChildDocumentsUriUsingTree(treeUri, parentDocId);
        String[] cols = {
                DocumentsContract.Document.COLUMN_DOCUMENT_ID,
                DocumentsContract.Document.COLUMN_DISPLAY_NAME,
                DocumentsContract.Document.COLUMN_MIME_TYPE,
                DocumentsContract.Document.COLUMN_SIZE,
                DocumentsContract.Document.COLUMN_LAST_MODIFIED
        };
        Cursor c = null;
        try {
            c = cr.query(childrenUri, cols, null, null, null);
            if (c == null) return;
            int iId = c.getColumnIndex(DocumentsContract.Document.COLUMN_DOCUMENT_ID);
            int iName = c.getColumnIndex(DocumentsContract.Document.COLUMN_DISPLAY_NAME);
            int iMime = c.getColumnIndex(DocumentsContract.Document.COLUMN_MIME_TYPE);
            int iSize = c.getColumnIndex(DocumentsContract.Document.COLUMN_SIZE);
            int iMod = c.getColumnIndex(DocumentsContract.Document.COLUMN_LAST_MODIFIED);
            while (c.moveToNext()) {
                String docId = iId >= 0 ? c.getString(iId) : null;
                String name = iName >= 0 ? c.getString(iName) : null;
                String mime = iMime >= 0 ? c.getString(iMime) : null;
                if (docId == null || name == null || name.startsWith(".")) continue;
                if (DocumentsContract.Document.MIME_TYPE_DIR.equals(mime)) {
                    walkSafTree(cr, treeUri, docId, name, folderBucket + "/" + name, data, seenUris, depth + 1);
                    continue;
                }
                boolean isVid = isKnownVideoExtension(name);
                boolean isAud = !isVid && isKnownAudioExtension(name);
                if (!isVid && !isAud) continue;
                Uri docUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, docId);
                String uriStr = docUri.toString();
                if (seenUris.contains(uriStr)) continue;
                long size = iSize >= 0 ? c.getLong(iSize) : 0L;
                long modSec = iMod >= 0 ? (c.getLong(iMod) / 1000L) : 0L;

                VideoItem item = new VideoItem();
                item.id = 0L;
                item.isAudio = isAud;
                item.uriString = uriStr;
                item.displayName = name;
                item.title = stripExtension(name);
                item.sizeBytes = size;
                item.dateAddedSec = modSec;
                item.dateModifiedSec = modSec;
                item.mimeType = (mime != null && !mime.isEmpty()) ? mime : (isAud ? "audio/*" : "video/*");
                item.path = folderName + "/" + name;
                item.folderPath = folderBucket;
                item.folderName = folderName;
                item.bucketId = folderBucket;
                if (isAud) {
                    item.artist = "Audio Track";
                    item.album = folderName;
                    data.allMusic.add(item);
                } else {
                    data.allVideos.add(item);
                }
                data.byUri.put(uriStr, item);
                seenUris.add(uriStr);
            }
        } catch (Throwable ignored) {
        } finally {
            if (c != null) try { c.close(); } catch (Throwable ignored) {}
        }
    }

    private static String deriveSafFolderName(String docId) {
        if (docId == null || docId.isEmpty()) return "Added Folder";
        int colon = docId.lastIndexOf(':');
        String tail = colon >= 0 ? docId.substring(colon + 1) : docId;
        int slash = tail.lastIndexOf('/');
        String name = (slash >= 0 && slash < tail.length() - 1) ? tail.substring(slash + 1) : tail;
        return name.isEmpty() ? "Added Folder" : name;
    }

    private static String[] queryOpenableMeta(ContentResolver cr, Uri uri) {
        String name = "";
        String size = "0";
        Cursor c = null;
        try {
            c = cr.query(uri, new String[]{OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE}, null, null, null);
            if (c != null && c.moveToFirst()) {
                int in = c.getColumnIndex(OpenableColumns.DISPLAY_NAME);
                int is = c.getColumnIndex(OpenableColumns.SIZE);
                if (in >= 0 && c.getString(in) != null) name = c.getString(in);
                if (is >= 0) size = String.valueOf(c.getLong(is));
            }
        } catch (Throwable ignored) {
        } finally {
            if (c != null) try { c.close(); } catch (Throwable ignored) {}
        }
        return new String[]{name, size};
    }

    private static void finalizeLibraryLists(Context context, LibraryData data) {
        Map<String, FolderItem> videoFolders = new LinkedHashMap<>();
        for (VideoItem item : data.allVideos) {
            ThumbnailLoader.applyCachedVideoMeta(context, item);
            String key = (item.folderPath != null && !item.folderPath.isEmpty()) ? item.folderPath : item.bucketId;
            FolderItem f = videoFolders.get(key);
            if (f == null) {
                f = new FolderItem(key, item.folderName, item.folderPath);
                videoFolders.put(key, f);
            }
            f.addVideo(item);
        }
        data.recentVideos.addAll(data.allVideos);
        sortByRecent(data.recentVideos);
        for (VideoItem v : data.recentVideos) {
            if (v.isDownload()) data.recentDownloads.add(v);
        }
        data.folders.addAll(videoFolders.values());
        sortFoldersByRecent(data.folders);

        SettingsStore settings = new SettingsStore(context);
        List<String> excludedMusic = settings.getExcludedMusicFolders();
        Map<String, FolderItem> unfilteredMusicFolders = new LinkedHashMap<>();
        List<VideoItem> keptMusic = new ArrayList<>();
        for (VideoItem item : data.allMusic) {
            String key = (item.folderPath != null && !item.folderPath.isEmpty()) ? item.folderPath : item.bucketId;
            FolderItem uf = unfilteredMusicFolders.get(key);
            if (uf == null) {
                uf = new FolderItem(key, item.folderName, item.folderPath);
                unfilteredMusicFolders.put(key, uf);
            }
            uf.addVideo(item);

            boolean excluded = false;
            if (!excludedMusic.isEmpty()) {
                String fp = item.folderPath != null ? item.folderPath : "";
                for (String ex : excludedMusic) {
                    if (ex.equalsIgnoreCase(fp) || ex.equalsIgnoreCase(key)) {
                        excluded = true;
                        break;
                    }
                }
            }
            if (!excluded) {
                keptMusic.add(item);
            } else {
                data.byUri.remove(item.uriString);
            }
        }
        data.allMusicFoldersUnfiltered.addAll(unfilteredMusicFolders.values());
        sortFoldersByRecent(data.allMusicFoldersUnfiltered);

        data.allMusic.clear();
        data.allMusic.addAll(keptMusic);

        Map<String, FolderItem> musicFolders = new LinkedHashMap<>();
        for (VideoItem item : data.allMusic) {
            String key = (item.folderPath != null && !item.folderPath.isEmpty()) ? item.folderPath : item.bucketId;
            FolderItem f = musicFolders.get(key);
            if (f == null) {
                f = new FolderItem(key, item.folderName, item.folderPath);
                musicFolders.put(key, f);
            }
            f.addVideo(item);
        }
        data.recentMusic.addAll(data.allMusic);
        sortByRecent(data.recentMusic);
        for (VideoItem m : data.recentMusic) {
            if (m.isDownload()) data.musicDownloads.add(m);
        }
        data.musicFolders.addAll(musicFolders.values());
        sortFoldersByRecent(data.musicFolders);

        Map<String, FolderItem> combinedFolders = new LinkedHashMap<>();
        for (VideoItem item : data.allVideos) {
            String key = (item.folderPath != null && !item.folderPath.isEmpty()) ? item.folderPath : item.bucketId;
            FolderItem f = combinedFolders.get(key);
            if (f == null) {
                f = new FolderItem(key, item.folderName, item.folderPath);
                combinedFolders.put(key, f);
            }
            f.addVideo(item);
        }
        for (VideoItem item : data.allMusic) {
            String key = (item.folderPath != null && !item.folderPath.isEmpty()) ? item.folderPath : item.bucketId;
            FolderItem f = combinedFolders.get(key);
            if (f == null) {
                f = new FolderItem(key, item.folderName, item.folderPath);
                combinedFolders.put(key, f);
            }
            f.addVideo(item);
        }
        data.allMediaFolders.addAll(combinedFolders.values());
        sortFoldersByRecent(data.allMediaFolders);
    }

    /**
     * Builds a nested directory tree (starting at top-level user folders like Download, Movies, Music,
     * SD card volumes, or added SAF folders) containing both video and audio items.
     */
    public static FolderItem buildFolderTree(LibraryData data, int mediaFilter) {
        FolderItem root = new FolderItem("tree:/", "Internal Storage", "");
        root.isTreeNode = true;
        if (data == null) return root;

        List<VideoItem> items = new ArrayList<>();
        if (mediaFilter != 2) items.addAll(data.allVideos);
        if (mediaFilter != 1) items.addAll(data.allMusic);

        for (VideoItem item : items) {
            List<String> segs = extractFolderSegments(item);
            FolderItem cur = root;
            StringBuilder accPath = new StringBuilder();
            for (String seg : segs) {
                if (seg == null || seg.isEmpty()) continue;
                if (accPath.length() > 0) accPath.append('/');
                accPath.append(seg);
                String childKey = "tree:/" + accPath.toString();
                FolderItem child = null;
                for (FolderItem existing : cur.subfolders) {
                    if (childKey.equals(existing.key)) {
                        child = existing;
                        break;
                    }
                }
                if (child == null) {
                    String displayPath = seg.startsWith("SD Card (") || seg.startsWith("SAF:")
                            ? accPath.toString()
                            : "/storage/emulated/0/" + accPath.toString();
                    child = new FolderItem(childKey, seg, displayPath);
                    child.isTreeNode = true;
                    child.parent = cur;
                    cur.subfolders.add(child);
                }
                cur = child;
            }
            cur.videos.add(item);
        }
        propagateTreeStats(root);
        return root;
    }

    public static FolderItem findFolderNodeByKey(FolderItem root, String key) {
        if (root == null || key == null) return null;
        if (key.equals(root.key)) return root;
        for (FolderItem sub : root.subfolders) {
            FolderItem found = findFolderNodeByKey(sub, key);
            if (found != null) return found;
        }
        return null;
    }

    private static void propagateTreeStats(FolderItem node) {
        int vidCount = 0;
        int audCount = 0;
        long bytes = 0L;
        long latest = 0L;
        for (VideoItem v : node.videos) {
            if (v.isAudio) audCount++;
            else vidCount++;
            bytes += Math.max(0L, v.sizeBytes);
            long t = Math.max(v.dateAddedSec, v.dateModifiedSec);
            if (t > latest) latest = t;
        }
        for (FolderItem sub : node.subfolders) {
            propagateTreeStats(sub);
            vidCount += sub.totalVideoCount;
            audCount += sub.totalAudioCount;
            bytes += sub.totalSizeBytes;
            if (sub.latestDateSec > latest) latest = sub.latestDateSec;
        }
        node.totalVideoCount = vidCount;
        node.totalAudioCount = audCount;
        node.totalSizeBytes = bytes;
        node.latestDateSec = latest;
    }

    private static List<String> extractFolderSegments(VideoItem item) {
        List<String> out = new ArrayList<>();
        if (item == null) return out;
        String fp = item.folderPath != null ? item.folderPath.trim() : "";
        if (fp.startsWith("SAF:/")) {
            String rest = fp.substring(5);
            String[] parts = rest.split("/");
            for (int i = 0; i < parts.length; i++) {
                String p = parts[i].trim();
                if (!p.isEmpty()) out.add(i == 0 ? ("📂 " + p) : p);
            }
            return out;
        }
        if ("Picked Files".equals(fp)) {
            out.add("Picked Files");
            return out;
        }
        String norm = fp.replace('\\', '/');
        while (norm.endsWith("/") && norm.length() > 1) {
            norm = norm.substring(0, norm.length() - 1);
        }
        if (norm.equals("/storage/emulated/0") || norm.equals("/sdcard") || norm.equals("Internal Storage") || norm.isEmpty()) {
            return out;
        }
        if (norm.startsWith("/storage/emulated/0/")) {
            norm = norm.substring("/storage/emulated/0/".length());
        } else if (norm.startsWith("/sdcard/")) {
            norm = norm.substring("/sdcard/".length());
        } else if (norm.startsWith("/storage/")) {
            String rem = norm.substring("/storage/".length());
            int slash = rem.indexOf('/');
            if (slash > 0) {
                String vol = rem.substring(0, slash);
                out.add("SD Card (" + vol + ")");
                norm = rem.substring(slash + 1);
            } else if (!rem.isEmpty()) {
                out.add("SD Card (" + rem + ")");
                return out;
            }
        } else if (norm.startsWith("/")) {
            norm = norm.substring(1);
        }
        for (String p : norm.split("/")) {
            String clean = p.trim();
            if (!clean.isEmpty()) out.add(clean);
        }
        if (out.isEmpty() && item.folderName != null && !item.folderName.trim().isEmpty()
                && !"Internal Storage".equals(item.folderName)) {
            out.add(item.folderName.trim());
        }
        return out;
    }

    private static void sortByRecent(List<VideoItem> list) {
        Collections.sort(list, new Comparator<VideoItem>() {
            @Override
            public int compare(VideoItem a, VideoItem b) {
                long ta = Math.max(a.dateAddedSec, a.dateModifiedSec);
                long tb = Math.max(b.dateAddedSec, b.dateModifiedSec);
                return Long.compare(tb, ta);
            }
        });
    }

    private static void sortFoldersByRecent(List<FolderItem> list) {
        Collections.sort(list, new Comparator<FolderItem>() {
            @Override
            public int compare(FolderItem a, FolderItem b) {
                return Long.compare(b.latestDateSec, a.latestDateSec);
            }
        });
    }

    public static void scanCommonFolders(Context context, final Runnable onDone) {
        List<String> paths = new ArrayList<>();
        File ext = Environment.getExternalStorageDirectory();
        if (ext != null && ext.exists()) {
            String[] dirs = {"Download", "Movies", "Music", "DCIM", "Pictures", "Documents", "Recordings"};
            for (String d : dirs) {
                File f = new File(ext, d);
                if (f.exists() && f.isDirectory()) {
                    collectMediaPaths(f, paths, 0);
                }
            }
        }
        if (paths.isEmpty()) {
            if (onDone != null) onDone.run();
            return;
        }
        MediaScannerConnection.scanFile(
                context.getApplicationContext(),
                paths.toArray(new String[0]),
                null,
                new MediaScannerConnection.OnScanCompletedListener() {
                    int remaining = paths.size();
                    @Override
                    public synchronized void onScanCompleted(String path, Uri uri) {
                        remaining--;
                        if (remaining <= 0 && onDone != null) {
                            onDone.run();
                        }
                    }
                }
        );
    }

    private static void collectMediaPaths(File dir, List<String> out, int depth) {
        if (depth > 3 || out.size() > 350) return;
        File[] files = dir.listFiles();
        if (files == null) return;
        for (File f : files) {
            String name = f.getName();
            if (name.startsWith(".")) continue;
            if (f.isDirectory()) {
                collectMediaPaths(f, out, depth + 1);
            } else if (isMediaFileName(name)) {
                out.add(f.getAbsolutePath());
            }
        }
    }

    private static boolean isMediaFileName(String name) {
        return isKnownVideoExtension(name) || isKnownAudioExtension(name);
    }

    private static String stripExtension(String name) {
        int dot = name.lastIndexOf('.');
        return (dot > 0) ? name.substring(0, dot) : name;
    }

    private static String deriveFolderPath(String dataPath, String relPath) {
        if (dataPath != null && !dataPath.isEmpty()) {
            File parent = new File(dataPath).getParentFile();
            if (parent != null) return parent.getAbsolutePath();
        }
        if (relPath != null && !relPath.isEmpty()) {
            String trimmed = relPath.endsWith("/") ? relPath.substring(0, relPath.length() - 1) : relPath;
            return "/storage/emulated/0/" + trimmed;
        }
        return "Internal Storage";
    }

    private static String deriveFolderName(String folderPath) {
        if (folderPath == null || folderPath.isEmpty()) return "Internal Storage";
        int idx = folderPath.lastIndexOf('/');
        if (idx >= 0 && idx < folderPath.length() - 1) {
            return folderPath.substring(idx + 1);
        }
        return folderPath;
    }

    public static String formatRelativeTime(long epochSec) {
        if (epochSec <= 0) return "";
        long nowSec = System.currentTimeMillis() / 1000L;
        long diff = Math.max(0L, nowSec - epochSec);
        if (diff < 60) return "Just now";
        if (diff < 3600) return (diff / 60) + "m ago";
        if (diff < 86400) return (diff / 3600) + "h ago";
        long days = diff / 86400;
        if (days == 1) return "Yesterday";
        if (days < 7) return days + "d ago";
        if (days < 30) return (days / 7) + "w ago";
        return (days / 30) + "mo ago";
    }

    public interface DeleteCallback {
        void onComplete(int deletedCount);
    }

    public static void requestDeleteMedia(
            Activity activity,
            List<VideoItem> items,
            int requestCode,
            DeleteCallback onImmediateDone) {
        if (activity == null || activity.isFinishing()
                || (Build.VERSION.SDK_INT >= 17 && activity.isDestroyed())
                || items == null || items.isEmpty()) {
            if (onImmediateDone != null) onImmediateDone.onComplete(0);
            return;
        }
        ContentResolver cr = activity.getContentResolver();
        List<VideoItem> immediateDeleted = new ArrayList<>();
        List<Uri> mediaStoreUris = new ArrayList<>();
        List<VideoItem> mediaStoreItems = new ArrayList<>();

        for (VideoItem item : items) {
            if (item == null || item.uriString == null || item.uriString.isEmpty()) continue;
            Uri uri;
            try {
                uri = item.getUri();
            } catch (Throwable ignored) {
                continue;
            }
            if (uri == null) continue;
            String scheme = uri.getScheme();
            String auth = uri.getAuthority();
            if ("content".equalsIgnoreCase(scheme) && "media".equalsIgnoreCase(auth)) {
                mediaStoreUris.add(uri);
                mediaStoreItems.add(item);
            } else {
                if (deleteDirectOrSafItem(activity, cr, item, uri)) {
                    immediateDeleted.add(item);
                }
            }
        }

        if (!immediateDeleted.isEmpty()) {
            purgeItemsFromPlaylists(activity, immediateDeleted);
        }

        if (mediaStoreUris.isEmpty()) {
            if (onImmediateDone != null) onImmediateDone.onComplete(immediateDeleted.size());
            return;
        }

        if (Build.VERSION.SDK_INT >= 30) {
            try {
                PendingIntent pi = MediaStore.createDeleteRequest(cr, mediaStoreUris);
                activity.startIntentSenderForResult(
                        pi.getIntentSender(), requestCode, null, 0, 0, 0);
                return;
            } catch (Throwable ignored) {
                // Fall back to direct / MediaStore delete (e.g. if a URI is invalid or All-Files access is granted)
            }
        }

        int fallbackDeleted = 0;
        List<VideoItem> fallbackGone = new ArrayList<>();
        for (VideoItem item : mediaStoreItems) {
            try {
                Uri uri = item.getUri();
                int rows = cr.delete(uri, null, null);
                if (rows > 0) {
                    fallbackDeleted++;
                    fallbackGone.add(item);
                } else if (deleteFileIfPossible(item)) {
                    fallbackDeleted++;
                    fallbackGone.add(item);
                }
            } catch (SecurityException sec) {
                if (Build.VERSION.SDK_INT >= 29 && sec instanceof RecoverableSecurityException) {
                    try {
                        RecoverableSecurityException rse = (RecoverableSecurityException) sec;
                        activity.startIntentSenderForResult(
                                rse.getUserAction().getActionIntent().getIntentSender(),
                                requestCode, null, 0, 0, 0);
                        if (!fallbackGone.isEmpty()) purgeItemsFromPlaylists(activity, fallbackGone);
                        return;
                    } catch (Throwable ignored) {}
                } else if (deleteFileIfPossible(item)) {
                    fallbackDeleted++;
                    fallbackGone.add(item);
                }
            } catch (Throwable ignored) {
                if (deleteFileIfPossible(item)) {
                    fallbackDeleted++;
                    fallbackGone.add(item);
                }
            }
        }
        if (!fallbackGone.isEmpty()) {
            purgeItemsFromPlaylists(activity, fallbackGone);
        }
        if (onImmediateDone != null) {
            onImmediateDone.onComplete(immediateDeleted.size() + fallbackDeleted);
        }
    }

    private static boolean deleteDirectOrSafItem(Context ctx, ContentResolver cr, VideoItem item, Uri uri) {
        try {
            if ("content".equalsIgnoreCase(uri.getScheme())) {
                if (DocumentsContract.isDocumentUri(ctx, uri)) {
                    try {
                        if (DocumentsContract.deleteDocument(cr, uri)) return true;
                    } catch (Throwable ignored) {}
                }
                try {
                    if (cr.delete(uri, null, null) > 0) return true;
                } catch (Throwable ignored) {}
            }
        } catch (Throwable ignored) {}
        return deleteFileIfPossible(item);
    }

    private static boolean deleteFileIfPossible(VideoItem item) {
        if (item == null) return false;
        String targetPath = item.path;
        if ((targetPath == null || targetPath.isEmpty()) && item.uriString != null
                && item.uriString.startsWith("file://")) {
            try { targetPath = Uri.parse(item.uriString).getPath(); } catch (Throwable ignored) {}
        }
        if (targetPath == null || targetPath.isEmpty()) return false;
        try {
            File f = new File(targetPath);
            return !f.exists() || f.delete();
        } catch (Throwable ignored) {
            return false;
        }
    }

    public static void purgeItemsFromPlaylists(Context ctx, List<VideoItem> items) {
        markLibraryDirty();
        if (items == null || items.isEmpty()) return;
        List<String> uriStrs = new ArrayList<>();
        for (VideoItem v : items) {
            if (v != null && v.uriString != null) uriStrs.add(v.uriString);
        }
        new PlaylistStore(ctx).removeUrisFromAllPlaylists(uriStrs);
    }
}
