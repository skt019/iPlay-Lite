package com.buddyapps.iplaylite;

import android.content.ContentResolver;
import android.content.ContentValues;
import android.content.Context;
import android.content.SharedPreferences;
import android.media.MediaMetadataRetriever;
import android.media.MediaScannerConnection;
import android.net.Uri;
import android.os.Build;
import android.os.Environment;
import android.provider.MediaStore;
import org.json.JSONArray;
import org.json.JSONObject;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * Encrypted-PIN private video vault stored strictly inside app-private filesDir
 * so hidden videos do not appear in phone Gallery, File Managers, MediaStore, or public tabs.
 */
public class PrivateVaultStore {
    private static final String PREFS = "iplay_private_vault";
    private static final String KEY_PIN_HASH = "pin_hash";
    private static final String KEY_PIN_SALT = "pin_salt";
    private static final String KEY_ITEMS = "vault_items_json";
    private static final String VAULT_DIR_NAME = "private_vault";

    private final Context appCtx;
    private final SharedPreferences prefs;

    public PrivateVaultStore(Context context) {
        this.appCtx = context.getApplicationContext();
        this.prefs = appCtx.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }

    public File getVaultDir() {
        File dir = new File(appCtx.getFilesDir(), VAULT_DIR_NAME);
        if (!dir.exists()) {
            dir.mkdirs();
        }
        File nomedia = new File(dir, ".nomedia");
        if (!nomedia.exists()) {
            try { nomedia.createNewFile(); } catch (Exception ignored) {}
        }
        return dir;
    }

    public static boolean isValidFourDigitPin(String pin) {
        if (pin == null || pin.length() != 4) return false;
        for (int i = 0; i < 4; i++) {
            char c = pin.charAt(i);
            if (c < '0' || c > '9') return false;
        }
        return true;
    }

    public boolean hasPin() {
        return !prefs.getString(KEY_PIN_HASH, "").isEmpty();
    }

    public boolean setPin(String fourDigits) {
        if (!isValidFourDigitPin(fourDigits)) return false;
        String salt = generateSaltHex();
        String hash = hashPin(salt, fourDigits);
        prefs.edit()
                .putString(KEY_PIN_SALT, salt)
                .putString(KEY_PIN_HASH, hash)
                .apply();
        return true;
    }

    public boolean verifyPin(String fourDigits) {
        if (!isValidFourDigitPin(fourDigits) || !hasPin()) return false;
        String salt = prefs.getString(KEY_PIN_SALT, "");
        String expected = prefs.getString(KEY_PIN_HASH, "");
        String actual = hashPin(salt, fourDigits);
        if (expected.length() != actual.length()) return false;
        int diff = 0;
        for (int i = 0; i < expected.length(); i++) {
            diff |= expected.charAt(i) ^ actual.charAt(i);
        }
        return diff == 0;
    }

    private static String generateSaltHex() {
        byte[] bytes = new byte[8];
        new SecureRandom().nextBytes(bytes);
        StringBuilder sb = new StringBuilder(16);
        for (byte b : bytes) {
            sb.append(String.format("%02x", b & 0xff));
        }
        return sb.toString();
    }

    private static String hashPin(String salt, String pin) {
        try {
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            byte[] dig = md.digest((salt + ":iplay:" + pin).getBytes(StandardCharsets.UTF_8));
            StringBuilder sb = new StringBuilder(dig.length * 2);
            for (byte b : dig) {
                sb.append(String.format("%02x", b & 0xff));
            }
            return sb.toString();
        } catch (Exception e) {
            return salt + ":" + pin;
        }
    }

    public synchronized List<VideoItem> getVaultItems() {
        List<VideoItem> list = new ArrayList<>();
        String raw = prefs.getString(KEY_ITEMS, "[]");
        boolean dirty = false;
        try {
            JSONArray arr = new JSONArray(raw);
            JSONArray kept = new JSONArray();
            for (int i = 0; i < arr.length(); i++) {
                JSONObject o = arr.optJSONObject(i);
                if (o == null) { dirty = true; continue; }
                String path = o.optString("vaultPath", "");
                File f = new File(path);
                if (path.isEmpty() || !f.exists() || f.length() <= 0) {
                    dirty = true;
                    continue;
                }
                kept.put(o);
                list.add(fromJson(o, f));
            }
            if (dirty) {
                prefs.edit().putString(KEY_ITEMS, kept.toString()).apply();
            }
        } catch (Exception ignored) {}
        return list;
    }

    public synchronized int getVaultCount() {
        return getVaultItems().size();
    }

    private VideoItem fromJson(JSONObject o, File file) {
        VideoItem v = new VideoItem();
        v.id = 0L;
        v.isAudio = false;
        v.bucketId = PlaylistStore.ID_PRIVATE;
        v.folderName = "Private";
        v.folderPath = file.getParent();
        v.path = file.getAbsolutePath();
        v.uriString = Uri.fromFile(file).toString();
        v.title = o.optString("title", "Private Video");
        v.displayName = o.optString("displayName", file.getName());
        v.durationMs = o.optLong("durationMs", 0L);
        v.sizeBytes = file.length();
        v.dateAddedSec = o.optLong("dateAddedSec", file.lastModified() / 1000L);
        v.dateModifiedSec = v.dateAddedSec;
        v.width = o.optInt("width", 0);
        v.height = o.optInt("height", 0);
        v.mimeType = o.optString("mimeType", "video/mp4");
        return v;
    }

    /**
     * Copies a public video into internal app-private storage (does NOT register in vault list until committed).
     * Returns null if copy fails.
     */
    public VideoItem prepareVaultCopy(VideoItem src) {
        if (src == null || src.isAudio) return null;
        String id = UUID.randomUUID().toString().replace("-", "");
        String ext = ".mp4";
        if (src.displayName != null) {
            int dot = src.displayName.lastIndexOf('.');
            if (dot >= 0 && dot < src.displayName.length() - 1) {
                String candidate = src.displayName.substring(dot).replaceAll("[^a-zA-Z0-9.]", "");
                if (candidate.length() >= 2 && candidate.length() <= 6) {
                    ext = candidate;
                }
            }
        }
        File dst = new File(getVaultDir(), id + ext);
        InputStream in = null;
        OutputStream out = null;
        try {
            try {
                in = appCtx.getContentResolver().openInputStream(src.getUri());
            } catch (Exception ignored) {}
            if (in == null && src.path != null && !src.path.isEmpty()) {
                File f = new File(src.path);
                if (f.exists()) in = new FileInputStream(f);
            }
            if (in == null) return null;

            out = new FileOutputStream(dst);
            byte[] buf = new byte[65536];
            int n;
            while ((n = in.read(buf)) != -1) {
                out.write(buf, 0, n);
            }
            out.flush();
            if (!dst.exists() || dst.length() <= 0) {
                dst.delete();
                return null;
            }
        } catch (Exception e) {
            if (dst.exists()) dst.delete();
            return null;
        } finally {
            try { if (in != null) in.close(); } catch (Exception ignored) {}
            try { if (out != null) out.close(); } catch (Exception ignored) {}
        }

        VideoItem vaultItem = new VideoItem();
        vaultItem.id = 0L;
        vaultItem.isAudio = false;
        vaultItem.uriString = Uri.fromFile(dst).toString();
        vaultItem.path = dst.getAbsolutePath();
        vaultItem.title = (src.title != null && !src.title.isEmpty()) ? src.title : "Private Video";
        vaultItem.displayName = (src.displayName != null && !src.displayName.isEmpty())
                ? src.displayName : (vaultItem.title + ext);
        vaultItem.folderName = "Private";
        vaultItem.folderPath = dst.getParent();
        vaultItem.bucketId = PlaylistStore.ID_PRIVATE;
        vaultItem.durationMs = src.durationMs;
        vaultItem.sizeBytes = dst.length();
        vaultItem.dateAddedSec = System.currentTimeMillis() / 1000L;
        vaultItem.dateModifiedSec = vaultItem.dateAddedSec;
        vaultItem.width = src.width;
        vaultItem.height = src.height;
        vaultItem.mimeType = (src.mimeType != null && !src.mimeType.isEmpty()) ? src.mimeType : "video/mp4";

        if (vaultItem.durationMs <= 0 || vaultItem.width <= 0) {
            MediaMetadataRetriever mmr = new MediaMetadataRetriever();
            try {
                mmr.setDataSource(dst.getAbsolutePath());
                String d = mmr.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION);
                if (d != null && vaultItem.durationMs <= 0) vaultItem.durationMs = Long.parseLong(d);
                String w = mmr.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH);
                String h = mmr.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT);
                if (w != null && h != null) {
                    vaultItem.width = Integer.parseInt(w);
                    vaultItem.height = Integer.parseInt(h);
                }
            } catch (Exception ignored) {
            } finally {
                try { mmr.release(); } catch (Exception ignored) {}
            }
        }
        return vaultItem;
    }

    public synchronized void commitVaultItems(List<VideoItem> items) {
        if (items == null || items.isEmpty()) return;
        try {
            JSONArray arr = new JSONArray(prefs.getString(KEY_ITEMS, "[]"));
            for (VideoItem item : items) {
                if (item == null || item.path == null) continue;
                JSONObject o = new JSONObject();
                o.put("vaultPath", item.path);
                o.put("title", item.title != null ? item.title : "Private Video");
                o.put("displayName", item.displayName != null ? item.displayName : "video.mp4");
                o.put("durationMs", item.durationMs);
                o.put("sizeBytes", item.sizeBytes);
                o.put("dateAddedSec", item.dateAddedSec);
                o.put("width", item.width);
                o.put("height", item.height);
                o.put("mimeType", item.mimeType != null ? item.mimeType : "video/mp4");
                arr.put(o);
            }
            prefs.edit().putString(KEY_ITEMS, arr.toString()).apply();
        } catch (Exception ignored) {}
    }

    public void discardUncommitted(List<VideoItem> items) {
        if (items == null) return;
        for (VideoItem v : items) {
            if (v != null && v.path != null) {
                File f = new File(v.path);
                if (f.exists()) f.delete();
            }
        }
    }

    public synchronized boolean deleteVaultItem(VideoItem item) {
        if (item == null || item.path == null) return false;
        File f = new File(item.path);
        if (f.exists()) f.delete();
        return removePathFromIndex(item.path);
    }

    private synchronized boolean removePathFromIndex(String targetPath) {
        try {
            JSONArray arr = new JSONArray(prefs.getString(KEY_ITEMS, "[]"));
            JSONArray out = new JSONArray();
            boolean removed = false;
            for (int i = 0; i < arr.length(); i++) {
                JSONObject o = arr.optJSONObject(i);
                if (o == null) continue;
                if (targetPath.equals(o.optString("vaultPath", ""))) {
                    removed = true;
                } else {
                    out.put(o);
                }
            }
            prefs.edit().putString(KEY_ITEMS, out.toString()).apply();
            return removed;
        } catch (Exception e) {
            return false;
        }
    }

    /**
     * Copies a private vault video back into Movies/iPlay on shared storage so it becomes visible again,
     * then removes the vault file and metadata entry.
     */
    @SuppressWarnings("deprecation")
    public boolean restoreToPhoneSync(VideoItem vaultItem) {
        if (vaultItem == null || vaultItem.path == null) return false;
        File src = new File(vaultItem.path);
        if (!src.exists() || src.length() <= 0) {
            removePathFromIndex(vaultItem.path);
            return false;
        }
        String fileName = (vaultItem.displayName != null && !vaultItem.displayName.isEmpty())
                ? vaultItem.displayName : src.getName();
        String mime = (vaultItem.mimeType != null && !vaultItem.mimeType.isEmpty())
                ? vaultItem.mimeType : "video/mp4";

        ContentResolver cr = appCtx.getContentResolver();
        if (Build.VERSION.SDK_INT >= 29) {
            ContentValues cv = new ContentValues();
            cv.put(MediaStore.Video.Media.DISPLAY_NAME, fileName);
            cv.put(MediaStore.Video.Media.MIME_TYPE, mime);
            cv.put(MediaStore.Video.Media.RELATIVE_PATH, Environment.DIRECTORY_MOVIES + "/iPlay Lite");
            cv.put(MediaStore.Video.Media.IS_PENDING, 1);
            Uri inserted = null;
            try {
                inserted = cr.insert(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, cv);
                if (inserted == null) return false;
                try (InputStream in = new FileInputStream(src);
                     OutputStream out = cr.openOutputStream(inserted)) {
                    if (out == null) throw new IllegalStateException("No output stream");
                    byte[] buf = new byte[65536];
                    int n;
                    while ((n = in.read(buf)) != -1) out.write(buf, 0, n);
                    out.flush();
                }
                ContentValues done = new ContentValues();
                done.put(MediaStore.Video.Media.IS_PENDING, 0);
                cr.update(inserted, done, null, null);
                deleteVaultItem(vaultItem);
                MediaRepository.markLibraryDirty();
                return true;
            } catch (Exception e) {
                if (inserted != null) {
                    try { cr.delete(inserted, null, null); } catch (Exception ignored) {}
                }
                return false;
            }
        } else {
            File moviesDir = new File(
                    Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_MOVIES),
                    "iPlay Lite");
            if (!moviesDir.exists()) moviesDir.mkdirs();
            File dst = new File(moviesDir, fileName);
            if (dst.exists()) {
                dst = new File(moviesDir, System.currentTimeMillis() + "_" + fileName);
            }
            try (InputStream in = new FileInputStream(src);
                 OutputStream out = new FileOutputStream(dst)) {
                byte[] buf = new byte[65536];
                int n;
                while ((n = in.read(buf)) != -1) out.write(buf, 0, n);
                out.flush();
                MediaScannerConnection.scanFile(
                        appCtx, new String[]{dst.getAbsolutePath()}, new String[]{mime}, null);
                deleteVaultItem(vaultItem);
                MediaRepository.markLibraryDirty();
                return true;
            } catch (Exception e) {
                if (dst.exists()) dst.delete();
                return false;
            }
        }
    }
}
