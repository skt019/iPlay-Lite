package com.buddyapps.iplaylite;

import android.content.ContentResolver;
import android.content.ContentUris;
import android.content.Context;
import android.content.SharedPreferences;
import android.database.Cursor;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.media.MediaMetadataRetriever;
import android.net.Uri;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.provider.MediaStore;
import android.util.LruCache;
import android.util.Size;
import android.widget.ImageView;
import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.util.Collections;
import java.util.HashSet;
import java.util.Set;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;

/**
 * Loads and caches video thumbnails and music album artwork asynchronously.
 */
public class ThumbnailLoader {
    private static final int MAX_CACHE_KB = Math.max(24 * 1024,
            Math.min(64 * 1024, (int) (Runtime.getRuntime().maxMemory() / 1024L / 6L)));
    private static final LruCache<String, Bitmap> CACHE = new LruCache<String, Bitmap>(MAX_CACHE_KB) {
        @Override
        protected int sizeOf(String key, Bitmap value) {
            return value.getByteCount() / 1024;
        }
    };
    private static final Set<String> NO_ART = Collections.synchronizedSet(new HashSet<String>());
    private static final Set<String> META_PROBED = Collections.synchronizedSet(new HashSet<String>());
    private static final Set<String> META_FAILED = Collections.synchronizedSet(new HashSet<String>());
    private static final String META_PREFS = "iplay_video_meta_cache";
    private static final ThreadPoolExecutor EXECUTOR = new ThreadPoolExecutor(
            3, 3, 10L, TimeUnit.SECONDS, new LinkedBlockingQueue<Runnable>());
    private static final ThreadPoolExecutor META_EXECUTOR = new ThreadPoolExecutor(
            1, 1, 10L, TimeUnit.SECONDS, new java.util.concurrent.LinkedBlockingDeque<Runnable>() {
                @Override public boolean offer(Runnable r) { return offerFirst(r); }
            });
    private static final ThreadPoolExecutor PREVIEW_FRAME_EXEC = new ThreadPoolExecutor(
            1, 1, 10L, TimeUnit.SECONDS, new LinkedBlockingQueue<Runnable>());
    private static final ThreadPoolExecutor COLLAGE_EXEC = new ThreadPoolExecutor(
            1, 1, 10L, TimeUnit.SECONDS, new LinkedBlockingQueue<Runnable>());
    private static final int PREVIEW_CACHE_KB = Math.max(4 * 1024,
            Math.min(10 * 1024, (int) (Runtime.getRuntime().maxMemory() / 1024L / 16L)));
    private static final int COLLAGE_CACHE_KB = Math.max(4 * 1024,
            Math.min(12 * 1024, (int) (Runtime.getRuntime().maxMemory() / 1024L / 14L)));
    private static final LruCache<String, Bitmap> COLLAGE_CACHE =
            new LruCache<String, Bitmap>(COLLAGE_CACHE_KB) {
                @Override
                protected int sizeOf(String key, Bitmap value) {
                    return Math.max(1, value.getByteCount() / 1024);
                }
            };
    private static final Set<String> NO_COLLAGE = Collections.synchronizedSet(new HashSet<String>());
    private static final LruCache<String, Bitmap[]> PREVIEW_FRAMES_CACHE =
            new LruCache<String, Bitmap[]>(PREVIEW_CACHE_KB) {
                @Override
                protected int sizeOf(String key, Bitmap[] frames) {
                    if (frames == null) return 1;
                    int kb = 0;
                    for (Bitmap b : frames) {
                        if (b != null && !b.isRecycled()) kb += Math.max(1, b.getByteCount() / 1024);
                    }
                    return Math.max(1, kb);
                }
            };
    private static final Set<String> NO_PREVIEW_FRAMES = Collections.synchronizedSet(new HashSet<String>());
    static {
        EXECUTOR.allowCoreThreadTimeOut(true);
        META_EXECUTOR.allowCoreThreadTimeOut(true);
        PREVIEW_FRAME_EXEC.allowCoreThreadTimeOut(true);
        COLLAGE_EXEC.allowCoreThreadTimeOut(true);
    }
    private static volatile boolean paused = false;
    private static volatile boolean flinging = false;
    private static final Handler MAIN = new Handler(Looper.getMainLooper());

    public static void setPaused(boolean p) {
        paused = p;
    }

    public static void setFlinging(boolean f) {
        flinging = f;
    }

    public static void load(final Context context, final VideoItem item, final ImageView target) {
        load(context, item, target, null);
    }

    public static void load(final Context context, final VideoItem item, final ImageView target,
                            final Runnable onMetaUpdated) {
        loadInternal(context, item, target, null, false, null);
        probeVideoMetaIfNeeded(context, item, onMetaUpdated);
    }

    public static void probeVideoMetaIfNeeded(final Context context, final VideoItem item,
                                              final Runnable onMetaUpdated) {
        if (item != null && !item.isAudio && (item.durationMs <= 0L || item.width <= 0 || item.height <= 0)) {
            probeVideoMetaAsync(context, item, onMetaUpdated);
        }
    }

    public static void applyCachedVideoMeta(Context context, VideoItem item) {
        if (context == null || item == null || item.isAudio || item.uriString == null) return;
        if (item.durationMs > 0L && item.width > 0 && item.height > 0) return;
        try {
            SharedPreferences sp = context.getApplicationContext()
                    .getSharedPreferences(META_PREFS, Context.MODE_PRIVATE);
            String cached = sp.getString(metaCacheKey(item), null);
            if (cached == null || cached.isEmpty()) return;
            String[] parts = cached.split("\\|");
            if (parts.length >= 3) {
                long dur = Long.parseLong(parts[0]);
                int w = Integer.parseInt(parts[1]);
                int h = Integer.parseInt(parts[2]);
                if (item.durationMs <= 0L && dur > 0L) item.durationMs = dur;
                if (item.width <= 0 && w > 0) item.width = w;
                if (item.height <= 0 && h > 0) item.height = h;
            }
        } catch (Throwable ignored) {}
    }

    private static String metaCacheKey(VideoItem item) {
        return item.uriString + "|" + item.sizeBytes;
    }

    private static void probeVideoMetaAsync(final Context context, final VideoItem item, final Runnable onMetaUpdated) {
        if (context == null || item == null || item.uriString == null) return;
        applyCachedVideoMeta(context, item);
        if (item.durationMs > 0L && item.width > 0 && item.height > 0) return;
        final String key = metaCacheKey(item);
        if (META_PROBED.contains(key) || META_FAILED.contains(key)) return;
        META_PROBED.add(key);
        final Context appCtx = context.getApplicationContext();
        META_EXECUTOR.execute(new Runnable() {
            @Override public void run() {
                if (paused || flinging) { META_PROBED.remove(key); return; }
                long dur = item.durationMs;
                int vw = item.width;
                int vh = item.height;
                MediaMetadataRetriever mmr = new MediaMetadataRetriever();
                try {
                    Uri uri = item.getUri();
                    if ("file".equalsIgnoreCase(uri.getScheme()) && item.path != null && !item.path.isEmpty()) {
                        mmr.setDataSource(item.path);
                    } else {
                        mmr.setDataSource(appCtx, uri);
                    }
                    if (dur <= 0L) {
                        String ds = mmr.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION);
                        if (ds != null) dur = Math.max(0L, Long.parseLong(ds.trim()));
                    }
                    if (vw <= 0) {
                        String ws = mmr.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH);
                        if (ws != null) vw = Math.max(0, Integer.parseInt(ws.trim()));
                    }
                    if (vh <= 0) {
                        String hs = mmr.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT);
                        if (hs != null) vh = Math.max(0, Integer.parseInt(hs.trim()));
                    }
                } catch (Throwable ignored) {
                } finally {
                    try { mmr.release(); } catch (Throwable ignored) {}
                }
                if (dur <= 0L || vw <= 0 || vh <= 0) {
                    if (paused || flinging) { META_PROBED.remove(key); return; }
                    int[] vlcMeta = UniversalPlayer.probeVideoMetadataWithVlc(appCtx, item.uriString);
                    if (vlcMeta != null) {
                        if (dur <= 0L && vlcMeta[0] > 0) dur = vlcMeta[0];
                        if (vw <= 0 && vlcMeta[1] > 0) vw = vlcMeta[1];
                        if (vh <= 0 && vlcMeta[2] > 0) vh = vlcMeta[2];
                    }
                }
                if (dur > 0L || (vw > 0 && vh > 0)) {
                    try {
                        appCtx.getSharedPreferences(META_PREFS, Context.MODE_PRIVATE)
                                .edit()
                                .putString(key, dur + "|" + vw + "|" + vh)
                                .apply();
                    } catch (Throwable ignored) {}
                    final long finalDur = dur;
                    final int finalW = vw;
                    final int finalH = vh;
                    MAIN.post(new Runnable() {
                        @Override public void run() {
                            boolean changed = false;
                            if (item.durationMs <= 0L && finalDur > 0L) { item.durationMs = finalDur; changed = true; }
                            if (item.width <= 0 && finalW > 0) { item.width = finalW; changed = true; }
                            if (item.height <= 0 && finalH > 0) { item.height = finalH; changed = true; }
                            if (changed && onMetaUpdated != null) onMetaUpdated.run();
                        }
                    });
                } else {
                    META_FAILED.add(key);
                }
            }
        });
    }

    public interface ArtLoadedCallback {
        void onArtLoaded(Bitmap bitmap);
    }

    public interface FolderCollageCallback {
        void onCollageResult(String collageKey, boolean hasCollage);
    }

    public static String buildFolderCollageKey(String folderKey, java.util.List<VideoItem> candidates) {
        StringBuilder sb = new StringBuilder();
        sb.append(folderKey != null ? folderKey : "folder");
        if (candidates != null) {
            int lim = Math.min(8, candidates.size());
            sb.append('#').append(lim);
            for (int i = 0; i < lim; i++) {
                VideoItem vi = candidates.get(i);
                sb.append(':').append(vi != null && vi.uriString != null ? vi.uriString.hashCode() : 0);
            }
        }
        return sb.toString();
    }

    public static void loadFolderCollage(
            final Context context,
            final String collageKey,
            final java.util.List<VideoItem> candidates,
            final ImageView target,
            final FolderCollageCallback callback) {
        if (target == null) return;
        target.setTag(collageKey);
        if (context == null || candidates == null || candidates.isEmpty() || NO_COLLAGE.contains(collageKey)) {
            target.setImageDrawable(null);
            if (callback != null) callback.onCollageResult(collageKey, false);
            return;
        }
        Bitmap cached = COLLAGE_CACHE.get(collageKey);
        if (cached != null && !cached.isRecycled()) {
            target.setImageBitmap(cached);
            if (callback != null) callback.onCollageResult(collageKey, true);
            return;
        }
        target.setImageDrawable(null);
        if (callback != null) callback.onCollageResult(collageKey, false);
        if (paused || flinging) return;

        final Context appCtx = context.getApplicationContext();
        final java.util.ArrayList<VideoItem> copy = new java.util.ArrayList<>(candidates);
        COLLAGE_EXEC.execute(new Runnable() {
            @Override public void run() {
                if (paused || flinging || !collageKey.equals(target.getTag())) return;
                java.util.ArrayList<Bitmap> tiles = new java.util.ArrayList<>(4);
                for (int i = 0; i < copy.size() && tiles.size() < 4; i++) {
                    if (paused || flinging || !collageKey.equals(target.getTag())) return;
                    VideoItem item = copy.get(i);
                    if (item == null || item.uriString == null) continue;
                    Bitmap b = CACHE.get(item.uriString);
                    if (b == null || b.isRecycled()) {
                        if (NO_ART.contains(item.uriString)) continue;
                        b = item.isAudio
                                ? fetchAlbumArt(appCtx, item, 180)
                                : fetchVideoBitmapTiny(appCtx, item);
                        if (b != null && !b.isRecycled()) {
                            CACHE.put(item.uriString, b);
                        } else {
                            if (NO_ART.size() > 500) NO_ART.clear();
                            NO_ART.add(item.uriString);
                        }
                    }
                    if (b != null && !b.isRecycled()) {
                        tiles.add(b);
                    }
                }
                if (paused || flinging || !collageKey.equals(target.getTag())) return;
                if (tiles.isEmpty()) {
                    if (NO_COLLAGE.size() > 400) NO_COLLAGE.clear();
                    NO_COLLAGE.add(collageKey);
                    MAIN.post(new Runnable() {
                        @Override public void run() {
                            if (collageKey.equals(target.getTag()) && callback != null) {
                                callback.onCollageResult(collageKey, false);
                            }
                        }
                    });
                    return;
                }
                final Bitmap collage = composeCollageBitmap(tiles);
                if (collage == null) return;
                COLLAGE_CACHE.put(collageKey, collage);
                MAIN.post(new Runnable() {
                    @Override public void run() {
                        if (!collage.isRecycled() && collageKey.equals(target.getTag())) {
                            target.setImageBitmap(collage);
                            if (callback != null) callback.onCollageResult(collageKey, true);
                        }
                    }
                });
            }
        });
    }

    private static Bitmap composeCollageBitmap(java.util.List<Bitmap> tiles) {
        if (tiles == null || tiles.isEmpty()) return null;
        final int w = 320;
        final int h = 200;
        final int gap = 3;
        try {
            Bitmap out = Bitmap.createBitmap(w, h, Bitmap.Config.RGB_565);
            android.graphics.Canvas canvas = new android.graphics.Canvas(out);
            canvas.drawColor(android.graphics.Color.parseColor("#111827"));
            int n = Math.min(4, tiles.size());
            if (n == 1) {
                drawCenterCropTile(canvas, tiles.get(0), 0, 0, w, h);
            } else if (n == 2) {
                int halfW = (w - gap) / 2;
                drawCenterCropTile(canvas, tiles.get(0), 0, 0, halfW, h);
                drawCenterCropTile(canvas, tiles.get(1), halfW + gap, 0, w, h);
            } else if (n == 3) {
                int halfW = (w - gap) / 2;
                int halfH = (h - gap) / 2;
                drawCenterCropTile(canvas, tiles.get(0), 0, 0, halfW, halfH);
                drawCenterCropTile(canvas, tiles.get(1), halfW + gap, 0, w, halfH);
                drawCenterCropTile(canvas, tiles.get(2), 0, halfH + gap, w, h);
            } else {
                int halfW = (w - gap) / 2;
                int halfH = (h - gap) / 2;
                drawCenterCropTile(canvas, tiles.get(0), 0, 0, halfW, halfH);
                drawCenterCropTile(canvas, tiles.get(1), halfW + gap, 0, w, halfH);
                drawCenterCropTile(canvas, tiles.get(2), 0, halfH + gap, halfW, h);
                drawCenterCropTile(canvas, tiles.get(3), halfW + gap, halfH + gap, w, h);
            }
            return out;
        } catch (Throwable ignored) {
            return null;
        }
    }

    private static void drawCenterCropTile(
            android.graphics.Canvas canvas, Bitmap bmp, int left, int top, int right, int bottom) {
        if (bmp == null || bmp.isRecycled()) return;
        int bw = bmp.getWidth();
        int bh = bmp.getHeight();
        int dw = Math.max(1, right - left);
        int dh = Math.max(1, bottom - top);
        if (bw <= 0 || bh <= 0) return;
        float srcRatio = bw / (float) bh;
        float dstRatio = dw / (float) dh;
        android.graphics.Rect src;
        if (srcRatio > dstRatio) {
            int cropW = Math.max(1, Math.round(bh * dstRatio));
            int x0 = Math.max(0, (bw - cropW) / 2);
            src = new android.graphics.Rect(x0, 0, Math.min(bw, x0 + cropW), bh);
        } else {
            int cropH = Math.max(1, Math.round(bw / dstRatio));
            int y0 = Math.max(0, (bh - cropH) / 2);
            src = new android.graphics.Rect(0, y0, bw, Math.min(bh, y0 + cropH));
        }
        android.graphics.Rect dst = new android.graphics.Rect(left, top, right, bottom);
        android.graphics.Paint paint = new android.graphics.Paint(
                android.graphics.Paint.ANTI_ALIAS_FLAG | android.graphics.Paint.FILTER_BITMAP_FLAG);
        canvas.drawBitmap(bmp, src, dst, paint);
    }

    @SuppressWarnings("deprecation")
    private static Bitmap fetchVideoBitmapTiny(Context context, VideoItem item) {
        Uri uri = item.getUri();
        boolean isFileUri = "file".equalsIgnoreCase(uri.getScheme());
        ContentResolver cr = context.getContentResolver();
        if (!isFileUri && Build.VERSION.SDK_INT >= 29) {
            try {
                Bitmap b = cr.loadThumbnail(uri, new Size(200, 140), null);
                if (b != null) return scaleBitmapDown(b, 200);
            } catch (Throwable ignored) {}
        }
        try {
            if (!isFileUri && item.id > 0) {
                Bitmap b = MediaStore.Video.Thumbnails.getThumbnail(
                        cr, item.id, MediaStore.Video.Thumbnails.MINI_KIND, null);
                if (b != null) return scaleBitmapDown(b, 200);
            }
        } catch (Throwable ignored) {}
        MediaMetadataRetriever mmr = new MediaMetadataRetriever();
        try {
            if (isFileUri && item.path != null && !item.path.isEmpty()) {
                mmr.setDataSource(item.path);
            } else {
                mmr.setDataSource(context, uri);
            }
            Bitmap raw;
            if (Build.VERSION.SDK_INT >= 27) {
                raw = mmr.getScaledFrameAtTime(
                        1_000_000L, MediaMetadataRetriever.OPTION_CLOSEST_SYNC, 200, 140);
            } else {
                raw = mmr.getFrameAtTime(1_000_000L, MediaMetadataRetriever.OPTION_CLOSEST_SYNC);
            }
            return scaleBitmapDown(raw, 200);
        } catch (Throwable ignored) {
            return null;
        } finally {
            try { mmr.release(); } catch (Throwable ignored) {}
        }
    }

    public interface PreviewFramesCallback {
        void onFramesReady(String uriString, Bitmap[] frames);
    }

    public static void loadPreviewFramesAsync(final Context context, final VideoItem item,
                                              final PreviewFramesCallback callback) {
        if (context == null || item == null || item.isAudio || item.uriString == null || callback == null) return;
        final String key = item.uriString;
        Bitmap[] cached = PREVIEW_FRAMES_CACHE.get(key);
        if (cached != null && cached.length >= 2) {
            boolean valid = true;
            for (Bitmap b : cached) {
                if (b == null || b.isRecycled()) { valid = false; break; }
            }
            if (valid) {
                callback.onFramesReady(key, cached);
                return;
            }
        }
        if (NO_PREVIEW_FRAMES.contains(key) || paused || flinging) {
            callback.onFramesReady(key, null);
            return;
        }
        final Context appCtx = context.getApplicationContext();
        PREVIEW_FRAME_EXEC.execute(new Runnable() {
            @Override public void run() {
                if (paused || flinging) {
                    MAIN.post(new Runnable() {
                        @Override public void run() { callback.onFramesReady(key, null); }
                    });
                    return;
                }
                Bitmap[] frames = extractSampledVideoFrames(appCtx, item);
                if (frames != null && frames.length >= 2) {
                    PREVIEW_FRAMES_CACHE.put(key, frames);
                } else {
                    if (NO_PREVIEW_FRAMES.size() > 400) NO_PREVIEW_FRAMES.clear();
                    NO_PREVIEW_FRAMES.add(key);
                    frames = null;
                }
                final Bitmap[] finalFrames = frames;
                MAIN.post(new Runnable() {
                    @Override public void run() { callback.onFramesReady(key, finalFrames); }
                });
            }
        });
    }

    private static Bitmap[] extractSampledVideoFrames(Context ctx, VideoItem item) {
        MediaMetadataRetriever mmr = new MediaMetadataRetriever();
        java.util.ArrayList<Bitmap> out = new java.util.ArrayList<>(5);
        try {
            Uri uri = item.getUri();
            if ("file".equalsIgnoreCase(uri.getScheme()) && item.path != null && !item.path.isEmpty()) {
                mmr.setDataSource(item.path);
            } else {
                mmr.setDataSource(ctx, uri);
            }
            long durMs = item.durationMs;
            if (durMs <= 0L) {
                String ds = mmr.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION);
                if (ds != null) durMs = Math.max(0L, Long.parseLong(ds.trim()));
            }
            if (durMs < 2000L) return null;
            float[] pcts = {0.10f, 0.28f, 0.48f, 0.68f, 0.86f};
            for (float p : pcts) {
                if (paused || flinging) break;
                long us = Math.max(500_000L, Math.round(durMs * 1000.0 * p));
                Bitmap raw = null;
                if (Build.VERSION.SDK_INT >= 27) {
                    raw = mmr.getScaledFrameAtTime(
                            us, MediaMetadataRetriever.OPTION_CLOSEST_SYNC, 240, 160);
                } else {
                    raw = mmr.getFrameAtTime(us, MediaMetadataRetriever.OPTION_CLOSEST_SYNC);
                }
                Bitmap scaled = scaleBitmapDown(raw, 220);
                if (scaled != null && !scaled.isRecycled()) {
                    out.add(scaled);
                }
            }
        } catch (Throwable ignored) {
        } finally {
            try { mmr.release(); } catch (Throwable ignored) {}
        }
        return out.size() >= 2 ? out.toArray(new Bitmap[0]) : null;
    }

    public static void loadFullArt(final Context context, final VideoItem item, final ImageView target) {
        loadInternal(context, item, target, null, true, null);
    }

    public static void loadFullArt(
            final Context context,
            final VideoItem item,
            final ImageView target,
            final ImageView secondaryTarget) {
        loadInternal(context, item, target, secondaryTarget, true, null);
    }

    public static void loadFullArt(
            final Context context,
            final VideoItem item,
            final ImageView target,
            final ImageView secondaryTarget,
            final ArtLoadedCallback callback) {
        loadInternal(context, item, target, secondaryTarget, true, callback);
    }

    private static void loadInternal(
            final Context context,
            final VideoItem item,
            final ImageView target,
            final ImageView secondaryTarget,
            final boolean fullRes) {
        loadInternal(context, item, target, secondaryTarget, fullRes, null);
    }

    private static void loadInternal(
            final Context context,
            final VideoItem item,
            final ImageView target,
            final ImageView secondaryTarget,
            final boolean fullRes,
            final ArtLoadedCallback callback) {
        final String key = (fullRes ? "full:" : "") + item.uriString;
        target.setTag(key);
        if (secondaryTarget != null) secondaryTarget.setTag(key);
        Bitmap cached = CACHE.get(key);
        if (cached != null && !cached.isRecycled()) {
            target.setImageBitmap(cached);
            if (secondaryTarget != null) secondaryTarget.setImageBitmap(cached);
            if (callback != null) callback.onArtLoaded(cached);
            return;
        }
        if (fullRes) {
            // Show fast list thumbnail immediately while full-res loads if available
            Bitmap small = CACHE.get(item.uriString);
            if (small != null && !small.isRecycled()) {
                target.setImageBitmap(small);
                if (secondaryTarget != null) secondaryTarget.setImageBitmap(small);
                if (callback != null) callback.onArtLoaded(small);
            } else {
                target.setImageDrawable(null);
                if (secondaryTarget != null) secondaryTarget.setImageDrawable(null);
                if (callback != null) callback.onArtLoaded(null);
            }
        } else {
            target.setImageDrawable(null);
            if (secondaryTarget != null) secondaryTarget.setImageDrawable(null);
        }
        if ((!fullRes && (paused || flinging)) || NO_ART.contains(key)) return;

        EXECUTOR.execute(new Runnable() {
            @Override
            public void run() {
                try {
                    if ((!fullRes && (paused || flinging)) || !key.equals(target.getTag())) return;
                    Bitmap bmp = item.isAudio
                            ? fetchAlbumArt(context.getApplicationContext(), item, fullRes ? 720 : 240)
                            : fetchVideoBitmap(context.getApplicationContext(), item);
                    if (bmp != null && !bmp.isRecycled()) {
                        CACHE.put(key, bmp);
                        final Bitmap finalBmp = bmp;
                        MAIN.post(new Runnable() {
                            @Override
                            public void run() {
                                if (!finalBmp.isRecycled()) {
                                    if (key.equals(target.getTag())) {
                                        target.setImageBitmap(finalBmp);
                                        if (callback != null) callback.onArtLoaded(finalBmp);
                                    }
                                    if (secondaryTarget != null && key.equals(secondaryTarget.getTag())) {
                                        secondaryTarget.setImageBitmap(finalBmp);
                                    }
                                }
                            }
                        });
                    } else if (!fullRes) {
                        if (NO_ART.size() > 500) NO_ART.clear();
                        NO_ART.add(key);
                    } else if (callback != null) {
                        MAIN.post(new Runnable() {
                            @Override public void run() {
                                if (key.equals(target.getTag())) callback.onArtLoaded(null);
                            }
                        });
                    }
                } catch (Throwable ignored) {}
            }
        });
    }

    private static int calcSampleSize(int width, int height, int maxDim) {
        int sample = 1;
        if (width <= 0 || height <= 0 || maxDim <= 0) return sample;
        while (width / (sample * 2) >= maxDim && height / (sample * 2) >= maxDim) {
            sample *= 2;
        }
        return sample;
    }

    private static Bitmap scaleBitmapDown(Bitmap src, int maxDim) {
        if (src == null) return null;
        int w = src.getWidth();
        int h = src.getHeight();
        if (w <= maxDim && h <= maxDim) return src;
        try {
            float scale = maxDim / (float) Math.max(w, h);
            Bitmap scaled = Bitmap.createScaledBitmap(
                    src,
                    Math.max(1, Math.round(w * scale)),
                    Math.max(1, Math.round(h * scale)),
                    true);
            if (scaled != src) src.recycle();
            return scaled;
        } catch (Throwable t) {
            return src;
        }
    }

    private static Bitmap decodeBoundedBytes(byte[] data, int maxDim) {
        if (data == null || data.length == 0) return null;
        try {
            BitmapFactory.Options bounds = new BitmapFactory.Options();
            bounds.inJustDecodeBounds = true;
            BitmapFactory.decodeByteArray(data, 0, data.length, bounds);
            BitmapFactory.Options opts = new BitmapFactory.Options();
            opts.inSampleSize = calcSampleSize(bounds.outWidth, bounds.outHeight, maxDim);
            opts.inPreferredConfig = maxDim <= 360 ? Bitmap.Config.RGB_565 : Bitmap.Config.ARGB_8888;
            return scaleBitmapDown(BitmapFactory.decodeByteArray(data, 0, data.length, opts), maxDim);
        } catch (Throwable ignored) {
            return null;
        }
    }

    private static Bitmap decodeBoundedUriStream(ContentResolver cr, Uri uri, int maxDim) {
        InputStream is = null;
        try {
            is = cr.openInputStream(uri);
            if (is == null) return null;
            ByteArrayOutputStream bos = new ByteArrayOutputStream(16384);
            byte[] buf = new byte[8192];
            int n;
            int total = 0;
            while ((n = is.read(buf)) > 0) {
                bos.write(buf, 0, n);
                total += n;
                if (total > 12 * 1024 * 1024) break;
            }
            return decodeBoundedBytes(bos.toByteArray(), maxDim);
        } catch (Throwable ignored) {
            return null;
        } finally {
            if (is != null) {
                try { is.close(); } catch (Throwable ignored) {}
            }
        }
    }

    private static Bitmap fetchAlbumArt(Context context, VideoItem item, int targetDim) {
        ContentResolver cr = context.getContentResolver();
        MediaMetadataRetriever mmr = new MediaMetadataRetriever();
        try {
            mmr.setDataSource(context, item.getUri());
            byte[] pic = mmr.getEmbeddedPicture();
            if (pic != null && pic.length > 0) {
                Bitmap b = decodeBoundedBytes(pic, targetDim);
                if (b != null) return b;
            }
        } catch (Throwable ignored) {
        } finally {
            try { mmr.release(); } catch (Throwable ignored) {}
        }

        if (Build.VERSION.SDK_INT >= 29) {
            try {
                Bitmap b = cr.loadThumbnail(item.getUri(), new Size(targetDim, targetDim), null);
                if (b != null) return scaleBitmapDown(b, targetDim);
            } catch (Throwable ignored) {}
        }

        long albumId = item.albumId;
        if (albumId <= 0) {
            Cursor c = null;
            try {
                c = cr.query(item.getUri(), new String[]{MediaStore.Audio.Media.ALBUM_ID}, null, null, null);
                if (c != null && c.moveToFirst()) {
                    albumId = c.getLong(0);
                }
            } catch (Throwable ignored) {
            } finally {
                if (c != null) try { c.close(); } catch (Throwable ignored) {}
            }
        }

        if (albumId > 0) {
            Uri albumArtUri = ContentUris.withAppendedId(
                    Uri.parse("content://media/external/audio/albumart"), albumId);
            if (Build.VERSION.SDK_INT >= 29) {
                try {
                    Bitmap b = cr.loadThumbnail(albumArtUri, new Size(targetDim, targetDim), null);
                    if (b != null) return scaleBitmapDown(b, targetDim);
                } catch (Throwable ignored) {}
            }
            Bitmap b = decodeBoundedUriStream(cr, albumArtUri, targetDim);
            if (b != null) return b;
        }
        return null;
    }

    @SuppressWarnings("deprecation")
    private static Bitmap fetchVideoBitmap(Context context, VideoItem item) {
        Uri uri = item.getUri();
        boolean isFileUri = "file".equalsIgnoreCase(uri.getScheme());
        ContentResolver cr = context.getContentResolver();
        if (!isFileUri && Build.VERSION.SDK_INT >= 29) {
            try {
                Bitmap b = cr.loadThumbnail(uri, new Size(360, 220), null);
                if (b != null) return scaleBitmapDown(b, 480);
            } catch (Throwable ignored) {}
        }
        try {
            if (!isFileUri && item.id > 0) {
                Bitmap b = MediaStore.Video.Thumbnails.getThumbnail(
                        cr, item.id, MediaStore.Video.Thumbnails.MINI_KIND, null);
                if (b != null) return scaleBitmapDown(b, 480);
            }
        } catch (Throwable ignored) {}
        MediaMetadataRetriever mmr = new MediaMetadataRetriever();
        try {
            if (isFileUri && item.path != null && !item.path.isEmpty()) {
                mmr.setDataSource(item.path);
            } else {
                mmr.setDataSource(context, uri);
            }
            Bitmap raw;
            if (Build.VERSION.SDK_INT >= 27) {
                raw = mmr.getScaledFrameAtTime(
                        1_000_000L, MediaMetadataRetriever.OPTION_CLOSEST_SYNC, 480, 320);
            } else {
                raw = mmr.getFrameAtTime(1_000_000L, MediaMetadataRetriever.OPTION_CLOSEST_SYNC);
            }
            return scaleBitmapDown(raw, 480);
        } catch (Throwable ignored) {
            return null;
        } finally {
            try { mmr.release(); } catch (Throwable ignored) {}
        }
    }
}
