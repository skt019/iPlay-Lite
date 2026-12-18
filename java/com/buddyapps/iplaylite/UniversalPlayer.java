package com.buddyapps.iplaylite;

import android.content.Context;
import android.content.res.AssetFileDescriptor;
import android.media.MediaExtractor;
import android.media.MediaFormat;
import android.media.MediaPlayer;
import android.media.PlaybackParams;
import android.net.Uri;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.os.ParcelFileDescriptor;
import android.os.PowerManager;
import android.view.Surface;
import org.videolan.libvlc.LibVLC;
import org.videolan.libvlc.Media;
import org.videolan.libvlc.interfaces.IMedia;
import org.videolan.libvlc.interfaces.IVLCVout;
import java.io.File;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Dual-engine Universal Media Player:
 *  - Uses hardware Android MediaPlayer for standard Android-supported streams (direct AudioSession DSP + Pitch).
 *  - Automatically uses or seamlessly falls back to bundled LibVLC (FFmpeg) for MKV, AVI, FLV, WMV,
 *    MOV, TS, M2TS, VOB, MPG, RMVB, DivX, AC3, E-AC3, DTS, TrueHD, ALAC, APE, WMA, WV, DSF, AIFF, etc.
 */
public class UniversalPlayer {

    public interface Callbacks {
        void onPrepared(UniversalPlayer p);
        void onVideoSizeChanged(UniversalPlayer p, int width, int height);
        void onCompletion(UniversalPlayer p);
        void onError(UniversalPlayer p, String message);
        default void onPlayStateChanged(boolean playing) {}
    }

    public static final class StreamVariant {
        public final String label;
        public final int height;
        public final int bandwidth;
        public final String url;

        public StreamVariant(String label, int height, int bandwidth, String url) {
            this.label = label;
            this.height = height;
            this.bandwidth = bandwidth;
            this.url = url;
        }
    }

    public interface VariantCallback {
        void onVariantsLoaded(List<StreamVariant> variants);
    }

    public interface BufferingListener {
        void onBuffering(boolean buffering);
    }

    public interface MetadataListener {
        void onStreamMetadata(String nowPlaying, String title, String artist, String artworkUrl);
    }

    public static final class TrackOption {
        public final int id;
        public final String label;
        public final String language;
        public final boolean selected;

        public TrackOption(int id, String label, String language, boolean selected) {
            this.id = id;
            this.label = label;
            this.language = language;
            this.selected = selected;
        }
    }

    private static final Set<String> FORCE_VLC_EXTS = new HashSet<>(Arrays.asList(
            ".avi", ".flv", ".f4v", ".wmv", ".asf", ".vob", ".mpg", ".mpeg",
            ".mpe", ".mpv", ".m2v", ".m2ts", ".mts", ".m2t", ".rmvb", ".rm",
            ".divx", ".xvid", ".ogv", ".mxf", ".dat", ".264", ".265", ".hevc",
            ".ivf", ".wtv", ".vro", ".wma", ".ac3", ".eac3", ".dts", ".truehd",
            ".thd", ".mlp", ".ape", ".wv", ".wvc", ".alac", ".aiff", ".aif",
            ".aifc", ".dsf", ".dff", ".mpc", ".spx", ".mka", ".mp2", ".mp1",
            ".caf", ".ra"
    ));

    private static final Set<String> PROBE_VLC_EXTS = new HashSet<>(Arrays.asList(
            ".mkv", ".mov", ".ts", ".mp4", ".m4v", ".webm"
    ));

    private static volatile LibVLC sharedLibVlc;
    private static volatile boolean vlcInitTried = false;
    /** Bounded off-UI executor so a hung network socket never blocks cleanup of the next channel. */
    private static final ExecutorService CLEANUP_EXEC = Executors.newFixedThreadPool(3);
    private static final ExecutorService PREFLIGHT_EXEC = Executors.newFixedThreadPool(4);

    public static synchronized boolean isVlcAvailable(Context ctx) {
        return getSharedLibVlc(ctx) != null;
    }

    private static synchronized LibVLC getSharedLibVlc(Context ctx) {
        if (sharedLibVlc != null) return sharedLibVlc;
        if (vlcInitTried) return null;
        vlcInitTried = true;
        try {
            ArrayList<String> opts = new ArrayList<>();
            opts.add("--aout=android_audiotrack");
            opts.add("--audio-time-stretch");
            opts.add("--no-stats");
            opts.add("--file-caching=1000");
            sharedLibVlc = new LibVLC(ctx.getApplicationContext(), opts);
        } catch (Throwable ignored) {
            sharedLibVlc = null;
        }
        return sharedLibVlc;
    }

    private final Context appCtx;
    private final boolean audioOnly;
    private final Handler mainHandler = new Handler(Looper.getMainLooper());
    private Callbacks callbacks;
    private BufferingListener bufferingListener;
    private MetadataListener metadataListener;

    private MediaPlayer sysMp;
    private org.videolan.libvlc.MediaPlayer vlcMp;
    private ParcelFileDescriptor vlcPfd;
    private AssetFileDescriptor vlcAfd;

    private Surface boundSurface;
    private int surfaceW = 0;
    private int surfaceH = 0;

    private String currentUriStr = "";
    private String masterUriStr = "";
    private String streamUserAgent = "";
    private String streamReferrer = "";
    private boolean usingVlc = false;
    private boolean fallbackTried = false;
    private boolean vlcSwTried = false;
    private boolean sysHttpTried = false;
    private int preferredQualityHeight = 0; // 0 = Auto
    private volatile int openGeneration = 0;
    private boolean prepared = false;
    private boolean released = false;
    private volatile boolean intendedPlaying = false;
    private boolean keepWakeLock = false;
    private PowerManager.WakeLock wakeLock;
    private org.videolan.libvlc.MediaPlayer.Equalizer currentVlcEq;
    private String activeVlcAudioFilterSig = "";
    private boolean suppressNextResumeRestore = false;
    private boolean hotSwapPausePending = false;
    private int liveReconnectCount = 0;
    private long liveStreamPreparedAtMs = 0L;
    private boolean vlcBufferingPending = false;
    private final Object vlcSurfaceLock = new Object();
    private final Object surfaceReleaseLock = new Object();
    private final ArrayList<Runnable> deferredSurfaceReleases = new ArrayList<>();
    private int pendingVlcCleanups = 0;

    public boolean consumeSuppressResumeRestore() {
        boolean v = suppressNextResumeRestore;
        suppressNextResumeRestore = false;
        return v;
    }
    private final Runnable vlcBufferingShowRunnable = new Runnable() {
        @Override public void run() {
            if (!released && usingVlc && bufferingListener != null && isHttpStream(currentUriStr)) {
                bufferingListener.onBuffering(true);
            }
        }
    };
    private final Runnable sysMidStallWatchdog = new Runnable() {
        @Override public void run() {
            if (!released && prepared && !usingVlc && isHttpStream(currentUriStr)) {
                if (!fallbackTried && isVlcAvailable(appCtx)) {
                    fallbackToVlc();
                }
            }
        }
    };
    private final Runnable vlcStallWatchdog = new Runnable() {
        @Override public void run() {
            if (!released && !prepared && usingVlc && isHttpStream(currentUriStr)) {
                handleStreamStageFailure("Stream timed out or offline");
            }
        }
    };
    private final Runnable sysStallWatchdog = new Runnable() {
        @Override public void run() {
            if (!released && !prepared && !usingVlc && isHttpStream(currentUriStr)) {
                if (!fallbackTried && isVlcAvailable(appCtx)) {
                    fallbackToVlc();
                } else {
                    handleStreamStageFailure("Stream timed out or offline");
                }
            }
        }
    };

    private int cachedVideoW = 0;
    private int cachedVideoH = 0;
    public static final int DECODER_AUTO = 0;
    public static final int DECODER_HW = 1;
    public static final int DECODER_HW_PLUS = 2;
    public static final int DECODER_SW = 3;

    private int cachedDuration = 0;
    private float currentSpeed = 1.0f;
    private float currentPitch = 1.0f;
    private float appliedSpeed = 1.0f;
    private float appliedPitch = 1.0f;
    private int decoderMode = DECODER_AUTO;
    private int pendingResumeMs = 0;
    private int pendingSeekMs = -1;
    private Uri pendingSubUri = null;
    private long subtitleDelayMs = 0L;
    private long audioDelayMs = 0L;
    private int softwareVolumePct = 100;

    public UniversalPlayer(Context ctx, boolean audioOnly) {
        this.appCtx = ctx.getApplicationContext();
        this.audioOnly = audioOnly;
    }

    public void setCallbacks(Callbacks cb) {
        this.callbacks = cb;
    }

    public void setBufferingListener(BufferingListener bl) {
        this.bufferingListener = bl;
    }

    public void setMetadataListener(MetadataListener ml) {
        this.metadataListener = ml;
    }

    public void setWakeLockEnabled(boolean enabled) {
        this.keepWakeLock = enabled;
        if (!enabled) releaseWakeLock();
    }

    public boolean isUsingVlc() {
        return usingVlc;
    }

    public int getDecoderMode() {
        return decoderMode;
    }

    public String getShortEngineBadge() {
        if (usingVlc) {
            boolean sw = decoderMode == DECODER_SW || vlcSwTried;
            return sw ? "SW" : "HW+";
        }
        return "HW";
    }

    public String getEngineLabel() {
        if (usingVlc) {
            boolean sw = decoderMode == DECODER_SW || vlcSwTried;
            return sw ? "Universal LibVLC SW" : "Universal LibVLC HW+";
        }
        return "Android HW MediaPlayer";
    }

    public void switchDecoderMode(int mode) {
        this.decoderMode = Math.max(DECODER_AUTO, Math.min(DECODER_SW, mode));
        this.vlcSwTried = (this.decoderMode == DECODER_SW);
        this.fallbackTried = false;
        if (currentUriStr == null || currentUriStr.isEmpty() || released) return;
        int curPos = getCurrentPosition();
        this.pendingResumeMs = curPos;
        if (isOggAudioSource(currentUriStr)
                || (this.decoderMode == DECODER_HW && !shouldStartWithVlc(currentUriStr) && pendingSubUri == null)) {
            startSystem(currentUriStr);
        } else if (isVlcAvailable(appCtx)) {
            startVlc(currentUriStr);
        } else {
            startSystem(currentUriStr);
        }
    }

    public boolean isPrepared() {
        return prepared && !released;
    }

    public int getAudioSessionId() {
        if (!usingVlc && prepared && sysMp != null) {
            try { return sysMp.getAudioSessionId(); } catch (Throwable ignored) {}
        }
        return 0;
    }

    public void setSurface(Surface surface) {
        setSurface(surface, null);
    }

    public void setSurface(Surface surface, final Runnable afterDetach) {
        this.boundSurface = surface;
        if (surface == null && afterDetach != null && vlcMp == null && hasPendingVlcCleanup()) {
            deferSurfaceRelease(afterDetach);
            return;
        }
        if (released || audioOnly) {
            if (surface == null && afterDetach != null) afterDetach.run();
            return;
        }
        if (!usingVlc && sysMp != null) {
            try { sysMp.setSurface(surface); } catch (Throwable ignored) {}
        } else if (usingVlc && vlcMp != null) {
            try {
                synchronized (vlcSurfaceLock) {
                    IVLCVout vout = vlcMp.getVLCVout();
                    if (surface == null) {
                        if (vout.areViewsAttached()) {
                            final AtomicBoolean completed = new AtomicBoolean(false);
                            final IVLCVout.Callback[] callbackRef = new IVLCVout.Callback[1];
                            if (afterDetach != null) deferSurfaceRelease(afterDetach);
                            callbackRef[0] = new IVLCVout.Callback() {
                                @Override public void onSurfacesCreated(IVLCVout output) {}
                                @Override public void onSurfacesDestroyed(final IVLCVout output) {
                                    if (!completed.compareAndSet(false, true)) return;
                                    mainHandler.post(new Runnable() {
                                        @Override public void run() {
                                            try { output.removeCallback(callbackRef[0]); } catch (Throwable ignored) {}
                                            flushSurfaceReleasesIfIdle();
                                        }
                                    });
                                }
                            };
                            vout.addCallback(callbackRef[0]);
                            try {
                                vout.detachViews();
                            } catch (Throwable t) {
                                try { vout.removeCallback(callbackRef[0]); } catch (Throwable ignored) {}
                                completed.compareAndSet(false, true);
                            }
                            return;
                        }
                    } else {
                        if (vout.areViewsAttached()) vout.detachViews();
                        vout.setVideoSurface(surface, null);
                        if (surfaceW > 0 && surfaceH > 0) vout.setWindowSize(surfaceW, surfaceH);
                        vout.attachViews(vlcLayoutListener);
                    }
                }
            } catch (Throwable ignored) {}
        }
        if (surface == null && afterDetach != null) afterDetach.run();
    }

    private boolean hasPendingVlcCleanup() {
        synchronized (surfaceReleaseLock) {
            return pendingVlcCleanups > 0;
        }
    }

    private void deferSurfaceRelease(Runnable release) {
        synchronized (surfaceReleaseLock) {
            deferredSurfaceReleases.add(release);
        }
    }

    private void flushSurfaceReleasesIfIdle() {
        ArrayList<Runnable> ready;
        synchronized (surfaceReleaseLock) {
            if (pendingVlcCleanups > 0 || deferredSurfaceReleases.isEmpty()) return;
            ready = new ArrayList<>(deferredSurfaceReleases);
            deferredSurfaceReleases.clear();
        }
        for (Runnable release : ready) release.run();
    }

    public void setSurfaceContainerSize(int w, int h) {
        this.surfaceW = Math.max(0, w);
        this.surfaceH = Math.max(0, h);
        if (usingVlc && vlcMp != null && surfaceW > 0 && surfaceH > 0) {
            try {
                synchronized (vlcSurfaceLock) {
                    IVLCVout vout = vlcMp.getVLCVout();
                    if (vout.areViewsAttached()) {
                        vout.setWindowSize(surfaceW, surfaceH);
                    }
                }
            } catch (Throwable ignored) {}
        }
    }

    /** Stretch LibVLC video output cleanly to target container aspect (no black bars, no cropping). */
    public void setDisplayAspectMode(boolean stretchOrFixedRatio, int outW, int outH) {
        if (usingVlc && vlcMp != null && !released) {
            try {
                vlcMp.setScale(0f);
                if (stretchOrFixedRatio && outW > 0 && outH > 0) {
                    vlcMp.setAspectRatio(outW + ":" + outH);
                } else {
                    vlcMp.setAspectRatio(null);
                }
            } catch (Throwable ignored) {}
        }
    }

    public void openAndPrepareAsync(String uriStr) {
        releaseInternalPlayers();
        final int gen = ++openGeneration;
        released = false;
        prepared = false;
        fallbackTried = false;
        vlcSwTried = false;
        sysHttpTried = false;
        liveReconnectCount = 0;
        liveStreamPreparedAtMs = 0L;
        preferredQualityHeight = 0;
        pendingResumeMs = 0;
        pendingSeekMs = -1;
        pendingSubUri = null;
        subtitleDelayMs = 0L;
        audioDelayMs = 0L;
        if (!audioOnly) {
            decoderMode = new SettingsStore(appCtx).getDefaultVideoDecoder();
        } else {
            decoderMode = DECODER_AUTO;
        }
        currentUriStr = uriStr != null ? uriStr : "";
        masterUriStr = currentUriStr;
        streamUserAgent = "";
        streamReferrer = "";
        cachedVideoW = 0;
        cachedVideoH = 0;
        cachedDuration = 0;

        if (isHttpStream(currentUriStr)) {
            if (callbacks != null) {
                callbacks.onError(this, "iPlay Lite is offline only");
            }
            return;
        }

        boolean useVlc = isVlcAvailable(appCtx) && !isOggAudioSource(currentUriStr)
                && (decoderMode == DECODER_SW || decoderMode == DECODER_HW_PLUS || shouldStartWithVlc(currentUriStr));
        if (useVlc) {
            startVlc(currentUriStr);
        } else {
            startSystem(currentUriStr);
        }
    }

    public static boolean isHttpStream(String uri) {
        if (uri == null) return false;
        return uri.startsWith("http://") || uri.startsWith("https://")
                || uri.startsWith("rtsp://") || uri.startsWith("rtmp://")
                || uri.startsWith("udp://");
    }

    public String getMasterUriStr() { return masterUriStr; }
    public int getPreferredQualityHeight() { return preferredQualityHeight; }

    public void switchStreamQuality(int height, String variantUrl) {
        this.preferredQualityHeight = Math.max(0, height);
    }

    public void fetchHlsVariantsAsync(final VariantCallback cb) {
        if (cb != null) {
            cb.onVariantsLoaded(new ArrayList<StreamVariant>());
        }
    }

    private boolean shouldStartWithVlc(String uriStr) {
        if (uriStr == null || uriStr.isEmpty()) return false;
        if (isOggAudioSource(uriStr)) return false;
        if (uriStr.startsWith("http://") || uriStr.startsWith("https://")
                || uriStr.startsWith("rtsp://") || uriStr.startsWith("rtmp://")
                || uriStr.startsWith("udp://")) {
            return true;
        }
        String ext = MediaRepository.getExtensionLower(uriStr);
        if (ext.isEmpty()) {
            String probed = queryDisplayNameExt(uriStr);
            if (!probed.isEmpty()) ext = probed;
        }
        if (FORCE_VLC_EXTS.contains(ext)) return true;
        SettingsStore st = new SettingsStore(appCtx);
        DolbyAudioEngine eng = new DolbyAudioEngine(appCtx);
        if ((audioOnly || Build.VERSION.SDK_INT >= 31) && eng.isAtmosEnabled()
                && !st.isSpatial8dEnabled()
                && Math.abs(st.getAudioPitch() - 1.0f) < 0.02f
                && !uriStr.startsWith(DolbyAudioEngine.ASSET_PREFIX)
                && isVlcAvailable(appCtx)) {
            return true;
        }
        if (PROBE_VLC_EXTS.contains(ext)) {
            return hasUnsupportedTrackInMediaExtractor(uriStr);
        }
        return false;
    }

    private boolean isLegacySoftwareVideo(String uriStr) {
        if (audioOnly || uriStr == null || uriStr.isEmpty()) return false;
        String ext = MediaRepository.getExtensionLower(uriStr);
        if (ext.isEmpty()) ext = queryDisplayNameExt(uriStr);
        return ".rmvb".equals(ext) || ".rm".equals(ext);
    }

    private boolean isOggAudioSource(String uriStr) {
        if (!audioOnly || uriStr == null || uriStr.isEmpty()) return false;
        String ext = MediaRepository.getExtensionLower(uriStr);
        if (ext.isEmpty()) ext = queryDisplayNameExt(uriStr);
        return ".ogg".equals(ext) || ".oga".equals(ext) || ".opus".equals(ext);
    }

    private String queryDisplayNameExt(String uriStr) {
        if (!uriStr.startsWith("content://")) return "";
        android.database.Cursor c = null;
        try {
            c = appCtx.getContentResolver().query(
                    Uri.parse(uriStr),
                    new String[]{android.provider.OpenableColumns.DISPLAY_NAME},
                    null, null, null);
            if (c != null && c.moveToFirst()) {
                return MediaRepository.getExtensionLower(c.getString(0));
            }
        } catch (Throwable ignored) {
        } finally {
            if (c != null) c.close();
        }
        return "";
    }

    private boolean hasUnsupportedTrackInMediaExtractor(String uriStr) {
        if (uriStr.startsWith(DolbyAudioEngine.ASSET_PREFIX)) return false;
        MediaExtractor mex = new MediaExtractor();
        try {
            mex.setDataSource(appCtx, Uri.parse(uriStr), null);
            int count = mex.getTrackCount();
            if (count == 0) return true;
            for (int i = 0; i < count; i++) {
                MediaFormat fmt = mex.getTrackFormat(i);
                String mime = fmt.getString(MediaFormat.KEY_MIME);
                if (mime == null) continue;
                String m = mime.toLowerCase(Locale.US);
                if (m.contains("ac3") || m.contains("eac3") || m.contains("dts")
                        || m.contains("truehd") || m.contains("mlp") || m.contains("alac")
                        || m.contains("wma") || m.contains("ape") || m.contains("mpeg2")
                        || m.contains("mp4v") || m.contains("divx") || m.contains("xvid")
                        || m.contains("wmv") || m.contains("vc1")) {
                    return true;
                }
            }
            return false;
        } catch (Throwable t) {
            return true;
        } finally {
            try { mex.release(); } catch (Throwable ignored) {}
        }
    }

    private boolean containerHasAudioTrack(String uriStr) {
        if (uriStr.startsWith(DolbyAudioEngine.ASSET_PREFIX)) return true;
        MediaExtractor mex = new MediaExtractor();
        try {
            mex.setDataSource(appCtx, Uri.parse(uriStr), null);
            for (int i = 0; i < mex.getTrackCount(); i++) {
                String mime = mex.getTrackFormat(i).getString(MediaFormat.KEY_MIME);
                if (mime != null && mime.startsWith("audio/")) return true;
            }
        } catch (Throwable ignored) {
        } finally {
            try { mex.release(); } catch (Throwable ignored) {}
        }
        return false;
    }

    private void startSystem(final String uriStr) {
        releaseInternalPlayers();
        usingVlc = false;
        prepared = false;
        appliedSpeed = 1.0f;
        appliedPitch = 1.0f;
        sysMp = new MediaPlayer();
        try {
            if (keepWakeLock) {
                sysMp.setWakeMode(appCtx, PowerManager.PARTIAL_WAKE_LOCK);
            }
            sysMp.setAudioAttributes(DolbyAudioEngine.buildMediaAudioAttributes(audioOnly));
            try { sysMp.setVolume(1.0f, 1.0f); } catch (Throwable ignored) {}
            if (!audioOnly && boundSurface != null) {
                sysMp.setSurface(boundSurface);
            }
            DolbyAudioEngine.setMediaDataSource(appCtx, sysMp, uriStr);
            sysMp.setOnPreparedListener(new MediaPlayer.OnPreparedListener() {
                @Override
                public void onPrepared(MediaPlayer mp) {
                    if (released || sysMp != mp) return;
                    mainHandler.removeCallbacks(sysStallWatchdog);
                    // Detect silent AC3/DTS track or blank video codec on Android MediaPlayer & seamlessly switch to LibVLC
                    if (!fallbackTried && isVlcAvailable(appCtx)) {
                        try {
                            if (!audioOnly && !isHttpStream(uriStr)
                                    && mp.getVideoWidth() <= 0
                                    && !MediaRepository.isKnownAudioExtension(uriStr)) {
                                fallbackToVlc();
                                return;
                            }
                            MediaPlayer.TrackInfo[] infos = mp.getTrackInfo();
                            int sysAudioCount = 0;
                            if (infos != null) {
                                for (MediaPlayer.TrackInfo ti : infos) {
                                    if (ti.getTrackType() == MediaPlayer.TrackInfo.MEDIA_TRACK_TYPE_AUDIO) {
                                        sysAudioCount++;
                                    }
                                }
                            }
                            if (sysAudioCount == 0
                                    && !isHttpStream(uriStr)
                                    && containerHasAudioTrack(uriStr)) {
                                fallbackToVlc();
                                return;
                            }
                        } catch (Throwable ignored) {}
                    }
                    prepared = true;
                    cachedDuration = Math.max(0, mp.getDuration());
                    if (pendingResumeMs > 0) {
                        seekTo(pendingResumeMs);
                        pendingResumeMs = 0;
                    }
                    applyPendingSeek();
                    if (!audioOnly) {
                        cachedVideoW = Math.max(0, mp.getVideoWidth());
                        cachedVideoH = Math.max(0, mp.getVideoHeight());
                    }
                    if (callbacks != null) callbacks.onPrepared(UniversalPlayer.this);
                }
            });
            sysMp.setOnVideoSizeChangedListener(new MediaPlayer.OnVideoSizeChangedListener() {
                @Override
                public void onVideoSizeChanged(MediaPlayer mp, int width, int height) {
                    if (released || sysMp != mp || audioOnly) return;
                    if (width > 0 && height > 0) {
                        cachedVideoW = width;
                        cachedVideoH = height;
                        if (callbacks != null) callbacks.onVideoSizeChanged(UniversalPlayer.this, width, height);
                    }
                }
            });
            sysMp.setOnCompletionListener(new MediaPlayer.OnCompletionListener() {
                @Override
                public void onCompletion(MediaPlayer mp) {
                    if (released || sysMp != mp) return;
                    if (callbacks != null) callbacks.onCompletion(UniversalPlayer.this);
                }
            });
            sysMp.setOnErrorListener(new MediaPlayer.OnErrorListener() {
                @Override
                public boolean onError(MediaPlayer mp, int what, int extra) {
                    if (released || sysMp != mp) return true;
                    mainHandler.removeCallbacks(sysStallWatchdog);
                    if (!fallbackTried && isVlcAvailable(appCtx)) {
                        fallbackToVlc();
                        return true;
                    }
                    if (callbacks != null) callbacks.onError(UniversalPlayer.this, "Cannot play this media format");
                    return true;
                }
            });
            if (isHttpStream(uriStr)) {
                sysMp.setOnInfoListener(new MediaPlayer.OnInfoListener() {
                    @Override public boolean onInfo(MediaPlayer mp, int what, int extra) {
                        if (released || sysMp != mp) return false;
                        if (what == MediaPlayer.MEDIA_INFO_BUFFERING_START) {
                            mainHandler.removeCallbacks(sysMidStallWatchdog);
                            mainHandler.postDelayed(sysMidStallWatchdog, 4500L);
                            if (bufferingListener != null) bufferingListener.onBuffering(true);
                        } else if (what == MediaPlayer.MEDIA_INFO_BUFFERING_END
                                || what == MediaPlayer.MEDIA_INFO_VIDEO_RENDERING_START) {
                            mainHandler.removeCallbacks(sysMidStallWatchdog);
                            if (bufferingListener != null) bufferingListener.onBuffering(false);
                        }
                        return false;
                    }
                });
                mainHandler.postDelayed(sysStallWatchdog, 6500L);
            }
            sysMp.prepareAsync();
        } catch (Throwable e) {
            if (!fallbackTried && isVlcAvailable(appCtx)) {
                fallbackToVlc();
            } else if (callbacks != null) {
                callbacks.onError(this, "Error opening file: " + e.getMessage());
            }
        }
    }

    private void fallbackToVlc() {
        fallbackTried = true;
        if (isOggAudioSource(currentUriStr)) {
            if (callbacks != null) callbacks.onError(this, "Cannot play this OGG audio file");
            return;
        }
        startVlc(currentUriStr);
    }

    private void startVlc(final String uriStr) {
        if (isOggAudioSource(uriStr)) {
            if (!prepared && callbacks != null) callbacks.onError(this, "OGG audio uses the Android audio decoder");
            return;
        }
        releaseInternalPlayers();
        LibVLC vlc = getSharedLibVlc(appCtx);
        if (vlc == null) {
            if (callbacks != null) callbacks.onError(this, "Universal decoder unavailable on this CPU");
            return;
        }
        usingVlc = true;
        prepared = false;
        appliedSpeed = 1.0f;
        appliedPitch = 1.0f;

        try {
            vlcMp = new org.videolan.libvlc.MediaPlayer(vlc);
            mainHandler.removeCallbacks(vlcStallWatchdog);
            try {
                if (!vlcMp.setAudioOutput("android_audiotrack")
                        && !vlcMp.setAudioOutput("opensles_android")) {
                    vlcMp.setAudioOutput("opensles");
                }
            } catch (Throwable ignored) {}
            if (!audioOnly && boundSurface != null) {
                synchronized (vlcSurfaceLock) {
                    IVLCVout vout = vlcMp.getVLCVout();
                    vout.setVideoSurface(boundSurface, null);
                    if (surfaceW > 0 && surfaceH > 0) vout.setWindowSize(surfaceW, surfaceH);
                    vout.attachViews(vlcLayoutListener);
                }
            }

            Media media = buildVlcMedia(vlc, uriStr);
            if (media == null) {
                if (callbacks != null) callbacks.onError(this, "Cannot open media source");
                return;
            }
            boolean legacySw = isLegacySoftwareVideo(uriStr);
            if (legacySw) {
                media.addOption(":file-caching=650");
                media.addOption(":clock-jitter=0");
                media.addOption(":clock-synchro=0");
            }
            if (audioOnly) {
                media.setHWDecoderEnabled(false, false);
                media.addOption(":no-video");
            } else if (decoderMode == DECODER_SW || vlcSwTried) {
                media.setHWDecoderEnabled(false, false);
            } else {
                media.setHWDecoderEnabled(true, false);
            }
            DolbyAudioEngine initEng = new DolbyAudioEngine(appCtx);
            DolbyAudioEngine.addVlcAudioFilterOptions(media, initEng);
            activeVlcAudioFilterSig = DolbyAudioEngine.getVlcFilterSignature(initEng);
            final Media vlcMediaRef = media;
            media.setEventListener(new IMedia.EventListener() {
                @Override
                public void onEvent(IMedia.Event event) {
                    if (released || metadataListener == null || vlcMp == null) return;
                    if (event.type == IMedia.Event.MetaChanged) {
                        final String np = vlcMediaRef.getMeta(IMedia.Meta.NowPlaying);
                        final String t = vlcMediaRef.getMeta(IMedia.Meta.Title);
                        final String a = vlcMediaRef.getMeta(IMedia.Meta.Artist);
                        final String art = vlcMediaRef.getMeta(IMedia.Meta.ArtworkURL);
                        mainHandler.post(new Runnable() {
                            @Override public void run() {
                                if (!released && metadataListener != null) {
                                    metadataListener.onStreamMetadata(np, t, a, art);
                                }
                            }
                        });
                    }
                }
            });
            vlcMp.setMedia(media);
            media.release();

            final int vlcGen = openGeneration;
            vlcMp.setEventListener(new org.videolan.libvlc.MediaPlayer.EventListener() {
                @Override
                public void onEvent(org.videolan.libvlc.MediaPlayer.Event event) {
                    if (released || vlcMp == null) return;
                    if (event.type == org.videolan.libvlc.MediaPlayer.Event.Playing) {
                        vlcBufferingPending = false;
                        mainHandler.removeCallbacks(vlcBufferingShowRunnable);
                        if (!prepared) {
                            mainHandler.post(new Runnable() {
                                @Override public void run() {
                                    if (released || vlcMp == null || prepared) return;
                                    mainHandler.removeCallbacks(vlcStallWatchdog);
                                    prepared = true;
                                    intendedPlaying = !hotSwapPausePending;
                                    if (isHttpStream(currentUriStr)) {
                                        liveStreamPreparedAtMs = System.currentTimeMillis();
                                    }
                                    if (bufferingListener != null) bufferingListener.onBuffering(false);
                                    cachedDuration = (int) Math.max(0L, vlcMp.getLength());
                                    if (pendingResumeMs > 800) {
                                        try { vlcMp.setTime(pendingResumeMs, false); } catch (Throwable ignored) {}
                                        pendingResumeMs = 0;
                                    }
                                    applyPendingSeek();
                                    if (!audioOnly && cachedVideoW <= 0) {
                                        try {
                                            IMedia.VideoTrack vt = vlcMp.getCurrentVideoTrack();
                                            if (vt != null && vt.width > 0 && vt.height > 0) {
                                                cachedVideoW = vt.width;
                                                cachedVideoH = vt.height;
                                            }
                                        } catch (Throwable ignored) {}
                                    }
                                    if (hotSwapPausePending) {
                                        hotSwapPausePending = false;
                                        try { vlcMp.pause(); } catch (Throwable ignored) {}
                                    }
                                    if (pendingSubUri != null) {
                                        try { vlcMp.addSlave(IMedia.Slave.Type.Subtitle, pendingSubUri, true); } catch (Throwable ignored) {}
                                        pendingSubUri = null;
                                    }
                                    if (subtitleDelayMs != 0) {
                                        try { vlcMp.setSpuDelay(subtitleDelayMs * 1000L); } catch (Throwable ignored) {}
                                    }
                                    if (audioDelayMs != 0) {
                                        try { vlcMp.setAudioDelay(audioDelayMs * 1000L); } catch (Throwable ignored) {}
                                    }
                                    try {
                                        if (vlcMp.getAudioTrack() < 0) {
                                            List<TrackOption> aTracks = getAudioTracks();
                                            if (!aTracks.isEmpty()) {
                                                vlcMp.setAudioTrack(aTracks.get(0).id);
                                            }
                                        }
                                    } catch (Throwable ignored) {}
                                    try {
                                        vlcMp.setVolume(Math.max(100, softwareVolumePct));
                                    } catch (Throwable ignored) {}
                                    applyDolbyToVlcIfNeeded(new DolbyAudioEngine(appCtx));
                                    if (keepWakeLock) acquireWakeLock();
                                    if (callbacks != null) callbacks.onPrepared(UniversalPlayer.this);
                                }
                            });
                        } else {
                            intendedPlaying = true;
                            mainHandler.post(new Runnable() {
                                @Override public void run() {
                                    if (released) return;
                                    if (bufferingListener != null) bufferingListener.onBuffering(false);
                                    if (callbacks != null) callbacks.onPlayStateChanged(true);
                                }
                            });
                        }
                    } else if (event.type == org.videolan.libvlc.MediaPlayer.Event.Paused) {
                        intendedPlaying = false;
                        mainHandler.post(new Runnable() {
                            @Override public void run() {
                                if (!released && callbacks != null) callbacks.onPlayStateChanged(false);
                            }
                        });
                    } else if (event.type == org.videolan.libvlc.MediaPlayer.Event.Buffering) {
                        if (isHttpStream(currentUriStr) && bufferingListener != null) {
                            float pct = event.getBuffering();
                            if (pct < 98f) {
                                if (!vlcBufferingPending) {
                                    vlcBufferingPending = true;
                                    mainHandler.postDelayed(vlcBufferingShowRunnable, 550L);
                                }
                            } else {
                                vlcBufferingPending = false;
                                mainHandler.removeCallbacks(vlcBufferingShowRunnable);
                                mainHandler.post(new Runnable() {
                                    @Override public void run() {
                                        if (!released && bufferingListener != null) bufferingListener.onBuffering(false);
                                    }
                                });
                            }
                        }
                    } else if (event.type == org.videolan.libvlc.MediaPlayer.Event.TimeChanged) {
                        if (liveStreamPreparedAtMs > 0L
                                && (System.currentTimeMillis() - liveStreamPreparedAtMs) > 15000L) {
                            liveReconnectCount = 0;
                        }
                    } else if (event.type == org.videolan.libvlc.MediaPlayer.Event.LengthChanged) {
                        final int len = (int) Math.max(0L, event.getLengthChanged());
                        if (len > 0) cachedDuration = len;
                    } else if (event.type == org.videolan.libvlc.MediaPlayer.Event.EndReached) {
                        mainHandler.post(new Runnable() {
                            @Override public void run() {
                                if (released || vlcMp == null || vlcGen != openGeneration) return;
                                if (!audioOnly && isHttpStream(currentUriStr) && prepared && liveReconnectCount < 2) {
                                    liveReconnectCount++;
                                    if (bufferingListener != null) bufferingListener.onBuffering(true);
                                    mainHandler.postDelayed(new Runnable() {
                                        @Override public void run() {
                                            if (!released && vlcGen == openGeneration) startVlc(currentUriStr);
                                        }
                                    }, 450L);
                                    return;
                                }
                                releaseWakeLock();
                                if (callbacks != null) callbacks.onCompletion(UniversalPlayer.this);
                            }
                        });
                    } else if (event.type == org.videolan.libvlc.MediaPlayer.Event.EncounteredError) {
                        mainHandler.post(new Runnable() {
                            @Override public void run() {
                                if (released || vlcGen != openGeneration) return;
                                mainHandler.removeCallbacks(vlcStallWatchdog);
                                releaseWakeLock();
                                if (!audioOnly && isHttpStream(currentUriStr) && prepared && liveReconnectCount < 2) {
                                    liveReconnectCount++;
                                    if (bufferingListener != null) bufferingListener.onBuffering(true);
                                    mainHandler.postDelayed(new Runnable() {
                                        @Override public void run() {
                                            if (!released && vlcGen == openGeneration) startVlc(currentUriStr);
                                        }
                                    }, 500L);
                                    return;
                                }
                                if (!isHttpStream(currentUriStr) && !prepared && !vlcSwTried
                                        && !audioOnly && decoderMode == DECODER_AUTO) {
                                    vlcSwTried = true;
                                    startVlc(currentUriStr);
                                    return;
                                }
                                handleStreamStageFailure(isHttpStream(currentUriStr)
                                        ? "Cannot play this channel/stream"
                                        : "Cannot decode this video file");
                            }
                        });
                    }
                }
            });

            if (keepWakeLock) acquireWakeLock();
            if (isHttpStream(uriStr)) {
                mainHandler.postDelayed(vlcStallWatchdog, 6000L);
            }
            try {
                vlcMp.setVolume(Math.max(100, softwareVolumePct));
            } catch (Throwable ignored) {}
            vlcMp.play();
        } catch (Throwable t) {
            mainHandler.removeCallbacks(vlcStallWatchdog);
            releaseWakeLock();
            if (!isHttpStream(currentUriStr) && !prepared && !vlcSwTried
                    && !audioOnly && decoderMode == DECODER_AUTO) {
                vlcSwTried = true;
                startVlc(currentUriStr);
                return;
            }
            handleStreamStageFailure("Error opening media: " + t.getMessage());
        }
    }

    private void handleStreamStageFailure(String msg) {
        if (released) return;
        // If VLC ran first, try Android MediaPlayer HTTP stack once; otherwise fail cleanly in ~5-8s.
        if (isHttpStream(currentUriStr) && !prepared && usingVlc && !sysHttpTried) {
            sysHttpTried = true;
            fallbackTried = true;
            startSystem(currentUriStr);
            return;
        }
        if (callbacks != null) {
            callbacks.onError(UniversalPlayer.this, msg);
        }
    }

    private Media buildVlcMedia(LibVLC vlc, String uriStr) {
        try {
            if (uriStr.startsWith(DolbyAudioEngine.ASSET_PREFIX)) {
                String assetPath = uriStr.substring(DolbyAudioEngine.ASSET_PREFIX.length());
                vlcAfd = appCtx.getAssets().openFd(assetPath);
                return new Media(vlc, vlcAfd);
            }
            if (uriStr.startsWith("/")) {
                return new Media(vlc, uriStr);
            }
            if (uriStr.startsWith("file://")) {
                String p = Uri.parse(uriStr).getPath();
                if (p != null) return new Media(vlc, p);
            }
            if (uriStr.startsWith("content://")) {
                try {
                    vlcPfd = appCtx.getContentResolver().openFileDescriptor(Uri.parse(uriStr), "r");
                    if (vlcPfd != null) {
                        return new Media(vlc, vlcPfd.getFileDescriptor());
                    }
                } catch (Throwable ignored) {}
            }
            return new Media(vlc, Uri.parse(uriStr));
        } catch (Throwable ignored) {
            return null;
        }
    }

    private final IVLCVout.OnNewVideoLayoutListener vlcLayoutListener = new IVLCVout.OnNewVideoLayoutListener() {
        @Override
        public void onNewVideoLayout(IVLCVout vlcVout, int width, int height,
                                       int visibleWidth, int visibleHeight, int sarNum, int sarDen) {
            int vw = visibleWidth > 0 ? visibleWidth : width;
            int vh = visibleHeight > 0 ? visibleHeight : height;
            if (sarDen > 0 && sarNum > 0 && sarNum != sarDen) {
                vw = Math.round(vw * (sarNum / (float) sarDen));
            }
            if (vw > 0 && vh > 0) {
                cachedVideoW = vw;
                cachedVideoH = vh;
                mainHandler.post(new Runnable() {
                    @Override public void run() {
                        if (!released && callbacks != null && !audioOnly) {
                            callbacks.onVideoSizeChanged(UniversalPlayer.this, cachedVideoW, cachedVideoH);
                        }
                    }
                });
            }
        }
    };

    public void start() {
        if (released || !prepared) return;
        try {
            intendedPlaying = true;
            if (usingVlc && vlcMp != null) {
                if (!vlcMp.isPlaying()) {
                    if (keepWakeLock) acquireWakeLock();
                    vlcMp.play();
                }
            } else if (sysMp != null && !sysMp.isPlaying()) {
                sysMp.start();
            }
            if (callbacks != null) callbacks.onPlayStateChanged(true);
        } catch (Throwable ignored) {}
    }

    public void pause() {
        if (released || !prepared) return;
        try {
            intendedPlaying = false;
            if (usingVlc && vlcMp != null) {
                if (vlcMp.isPlaying()) {
                    vlcMp.pause();
                }
                releaseWakeLock();
            } else if (sysMp != null && sysMp.isPlaying()) {
                sysMp.pause();
            }
            if (callbacks != null) callbacks.onPlayStateChanged(false);
        } catch (Throwable ignored) {}
    }

    public void stop() {
        try {
            intendedPlaying = false;
            if (usingVlc && vlcMp != null) {
                vlcMp.stop();
                releaseWakeLock();
            } else if (sysMp != null && sysMp.isPlaying()) {
                sysMp.stop();
            }
            if (callbacks != null) callbacks.onPlayStateChanged(false);
        } catch (Throwable ignored) {}
    }

    public boolean isPlaying() {
        if (released || !prepared) return false;
        try {
            if (usingVlc && vlcMp != null) return intendedPlaying;
            if (sysMp != null) return sysMp.isPlaying();
        } catch (Throwable ignored) {}
        return false;
    }

    public int getCurrentPosition() {
        if (released || !prepared) return 0;
        try {
            if (usingVlc && vlcMp != null) {
                long t = vlcMp.getTime();
                return t > 0 ? (int) t : 0;
            }
            if (sysMp != null) return Math.max(0, sysMp.getCurrentPosition());
        } catch (Throwable ignored) {}
        return 0;
    }

    public int getDuration() {
        if (released || !prepared) return 0;
        try {
            if (usingVlc && vlcMp != null) {
                long len = vlcMp.getLength();
                if (len > 0) cachedDuration = (int) len;
                return Math.max(0, cachedDuration);
            }
            if (sysMp != null) {
                int d = Math.max(0, sysMp.getDuration());
                if (d > 0) cachedDuration = d;
                return d;
            }
        } catch (Throwable ignored) {}
        return Math.max(0, cachedDuration);
    }

    public int getVideoWidth() {
        if (!usingVlc && sysMp != null) {
            try {
                int w = sysMp.getVideoWidth();
                if (w > 0) return w;
            } catch (Throwable ignored) {}
        }
        return cachedVideoW;
    }

    public int getVideoHeight() {
        if (!usingVlc && sysMp != null) {
            try {
                int h = sysMp.getVideoHeight();
                if (h > 0) return h;
            } catch (Throwable ignored) {}
        }
        return cachedVideoH;
    }

    public void seekTo(int ms) {
        if (released) return;
        int requested = Math.max(0, ms);
        if (!prepared) {
            pendingSeekMs = requested;
            return;
        }
        try {
            int dur = getDuration();
            int clamped = dur > 0 ? Math.min(dur, requested) : requested;
            if (usingVlc && vlcMp != null) {
                vlcMp.setTime(clamped, false);
            } else if (sysMp != null) {
                sysMp.seekTo((long) clamped, MediaPlayer.SEEK_CLOSEST);
            }
        } catch (Throwable ignored) {}
    }

    private void applyPendingSeek() {
        if (pendingSeekMs < 0) return;
        int requested = pendingSeekMs;
        pendingSeekMs = -1;
        seekTo(requested);
    }

    public void setVolume(float left, float right) {
        if (released) return;
        try {
            if (usingVlc && vlcMp != null) {
                int base = Math.max(100, softwareVolumePct);
                int pct = Math.max(0, Math.min(200, Math.round(Math.max(left, right) * base)));
                vlcMp.setVolume(pct);
            } else if (sysMp != null) {
                sysMp.setVolume(left, right);
            }
        } catch (Throwable ignored) {}
    }

    public void setSpeedAndPitch(float speed, float pitch) {
        this.currentSpeed = Math.max(0.25f, Math.min(3.0f, speed));
        this.currentPitch = Math.max(0.5f, Math.min(2.0f, pitch));
        if (released || !prepared) return;
        // Never reconfigure an already-correct pipeline: setPlaybackParams() at 1.0x on many
        // devices restarts the audio sink and causes a visible start-up stall.
        if (Math.abs(this.currentSpeed - appliedSpeed) < 0.001f
                && Math.abs(this.currentPitch - appliedPitch) < 0.001f) {
            return;
        }
        try {
            if (usingVlc && vlcMp != null) {
                vlcMp.setRate(this.currentSpeed);
            } else if (Build.VERSION.SDK_INT >= 23 && sysMp != null) {
                boolean wasPlaying = sysMp.isPlaying();
                PlaybackParams params = sysMp.getPlaybackParams();
                params.setSpeed(this.currentSpeed);
                params.setPitch(this.currentPitch);
                sysMp.setPlaybackParams(params);
                if (!wasPlaying) sysMp.pause();
            }
            appliedSpeed = this.currentSpeed;
            appliedPitch = this.currentPitch;
        } catch (Throwable ignored) {}
    }

    public void ensureSoundLabDspActive(DolbyAudioEngine eng) {
        ensureSoundLabDspActive(eng, true);
    }

    public void ensureSoundLabDspActive(DolbyAudioEngine eng, boolean allowHotSwap) {
        if (released || eng == null) return;
        if (usingVlc) {
            applyDolbyToVlcIfNeeded(eng);
            String targetSig = DolbyAudioEngine.getVlcFilterSignature(eng);
            if (allowHotSwap && !isHttpStream(currentUriStr) && prepared && !targetSig.equals(activeVlcAudioFilterSig)) {
                boolean wasPlaying = isPlaying();
                int curPos = getCurrentPosition();
                this.pendingResumeMs = Math.max(0, curPos);
                this.suppressNextResumeRestore = true;
                this.hotSwapPausePending = !wasPlaying;
                startVlc(currentUriStr);
            }
            return;
        }
        if (allowHotSwap && !isOggAudioSource(currentUriStr)
                && (audioOnly || Build.VERSION.SDK_INT >= 31) && eng.isAtmosEnabled()
                && !eng.isSpatial8dMode() && Math.abs(currentPitch - 1.0f) < 0.02f
                && !isHttpStream(currentUriStr) && isVlcAvailable(appCtx)) {
            boolean wasPlaying = isPlaying();
            int curPos = getCurrentPosition();
            this.pendingResumeMs = Math.max(0, curPos);
            this.suppressNextResumeRestore = true;
            this.hotSwapPausePending = !wasPlaying;
            startVlc(currentUriStr);
        }
    }

    /** Sync distinct 10-band Sound Lab Engine + Tuning Mode EQ + user sliders + preamp into LibVLC's Equalizer. */
    public void applyDolbyToVlcIfNeeded(DolbyAudioEngine eng) {
        if (!usingVlc || vlcMp == null || eng == null || released) return;
        try {
            if (!eng.isAtmosEnabled()) {
                currentVlcEq = null;
                vlcMp.setEqualizer(null);
                return;
            }
            org.videolan.libvlc.MediaPlayer.Equalizer eq = org.videolan.libvlc.MediaPlayer.Equalizer.create();
            if (eq == null) return;
            DolbyAudioEngine.OutputRouteInfo route = eng.getActiveOutputRoute();
            boolean isBt = route.isBluetooth;
            boolean btTune = isBt && eng.isBluetoothAtmosBoostEnabled();
            float btScale = isBt ? (btTune ? 0.90f : 0.74f) : 1.0f;

            String prof = eng.getProfile();
            String soundEngine = eng.getSoundEngine();
            float[] baseCurve = DolbyAudioEngine.getEngine10BandCurveDb(soundEngine);
            float[] modeDelta = eng.getSelectedMode10BandDeltaDb();
            boolean atmos71 = eng.isAtmos71Enabled();
            float lfeScale = eng.getEffectiveLfeScale();
            float centerScale = eng.getEffectiveCenterScale();
            float surroundScale = eng.getEffectiveSurroundScale();

            // Relative user slider deltas around nominal defaults so each Sound Lab engine retains its true signature
            float bassDelta = ((eng.getBassStrength() - 550) / 1000f) * 8.5f * btScale;
            float midDelta = ((eng.getDialogueBoost() - 550) / 1000f) * 7.5f * btScale;
            float highDelta = ((eng.getCrystalClarity() - 650) / 1000f) * 8.0f * btScale;
            float lfeDeltaDb = (lfeScale - 0.85f) * 8.0f * btScale;
            float centerDeltaDb = (centerScale - 0.85f) * 7.0f * btScale;
            float heightScale = eng.getHeightElevation() / 1000f;
            float widthScale = eng.getStageWidth() / 1000f;
            float surroundAirDeltaDb = ((surroundScale - 0.80f) * 5.0f
                    + (heightScale - 0.70f) * 4.2f
                    + (atmos71 ? 1.2f : -1.4f)) * btScale;
            boolean night = eng.isNightMode();
            int volBoost = eng.getVolumeBoostPct();
            float preampDb = Math.max(-4f, Math.min(9f,
                    (volBoost - 100) * 0.14f + (night ? 2.5f : 0f)
                            + (widthScale - 0.75f) * 1.6f + eng.getEnginePreampOffsetDb()));
            eq.setPreAmp(preampDb);

            int bands = org.videolan.libvlc.MediaPlayer.Equalizer.getBandCount();
            for (int b = 0; b < bands; b++) {
                float hz = org.videolan.libvlc.MediaPlayer.Equalizer.getBandFrequency(b);
                float db;
                if (DolbyAudioEngine.PROFILE_CUSTOM.equals(prof)) {
                    int idx = Math.min(4, (b * 5) / Math.max(1, bands));
                    db = (eng.getCustomBandLevel(idx) / 100f) + (lfeDeltaDb * (hz <= 190f ? 0.5f : 0f));
                } else {
                    float engineBase = (baseCurve[Math.min(b, baseCurve.length - 1)]
                            + modeDelta[Math.min(b, modeDelta.length - 1)]) * btScale;
                    float modeTint = 0f;
                    if (DolbyAudioEngine.PROFILE_VOICE.equals(prof)) {
                        modeTint = (hz <= 200f) ? -5.0f : (hz <= 3500f ? 3.8f : 0.8f);
                    } else if (DolbyAudioEngine.PROFILE_CONCERT.equals(prof)) {
                        modeTint = (hz >= 500f && hz <= 2500f) ? 2.2f : (hz > 4000f ? 2.6f : -0.6f);
                    } else if (DolbyAudioEngine.PROFILE_GAMING.equals(prof)) {
                        modeTint = (hz >= 1000f && hz <= 6000f) ? 2.8f : (hz <= 180f ? 1.2f : 0f);
                    } else if (DolbyAudioEngine.PROFILE_CINEMA71.equals(prof)) {
                        modeTint = (hz <= 180f) ? 2.4f : (hz >= 3500f ? 2.2f : 0.4f);
                    } else if (DolbyAudioEngine.PROFILE_MUSIC.equals(prof)) {
                        modeTint = (hz <= 180f) ? 1.8f : (hz >= 4000f ? 2.0f : -0.6f);
                    } else if (DolbyAudioEngine.PROFILE_MOVIE.equals(prof)) {
                        modeTint = (hz <= 180f) ? 1.5f : ((hz >= 800f && hz <= 3000f) ? 1.4f : 1.0f);
                    } else if (DolbyAudioEngine.PROFILE_DYNAMIC.equals(prof)) {
                        modeTint = (hz <= 180f || hz >= 6000f) ? 1.2f : 0.6f;
                    }
                    db = engineBase + modeTint;
                    if (hz <= 190f) db += bassDelta + lfeDeltaDb;
                    else if (hz <= 3800f) db += midDelta + centerDeltaDb;
                    else db += highDelta + surroundAirDeltaDb;
                }
                if (night) {
                    if (hz <= 190f) db -= 4.5f;
                    else if (hz >= 600f && hz <= 3500f) db += 2.5f;
                }
                eq.setAmp(b, Math.max(-14f, Math.min(14f, db)));
            }
            this.currentVlcEq = eq;
            vlcMp.setEqualizer(eq);
        } catch (Throwable ignored) {}
    }

    public List<TrackOption> getAudioTracks() {
        List<TrackOption> out = new ArrayList<>();
        if (released || !prepared) return out;
        try {
            if (usingVlc && vlcMp != null) {
                int sel = vlcMp.getAudioTrack();
                org.videolan.libvlc.MediaPlayer.TrackDescription[] descs = vlcMp.getAudioTracks();
                if (descs != null) {
                    for (org.videolan.libvlc.MediaPlayer.TrackDescription td : descs) {
                        if (td.id < 0) continue; // Disable pseudo-track
                        String name = td.name != null && !td.name.isEmpty() ? td.name : ("Track " + (out.size() + 1));
                        out.add(new TrackOption(td.id, name, "", td.id == sel));
                    }
                }
            } else if (sysMp != null) {
                MediaPlayer.TrackInfo[] tracks = sysMp.getTrackInfo();
                int sel = -1;
                try { sel = sysMp.getSelectedTrack(MediaPlayer.TrackInfo.MEDIA_TRACK_TYPE_AUDIO); } catch (Throwable ignored) {}
                int num = 1;
                for (int i = 0; i < tracks.length; i++) {
                    if (tracks[i].getTrackType() == MediaPlayer.TrackInfo.MEDIA_TRACK_TYPE_AUDIO) {
                        String lang = tracks[i].getLanguage();
                        String lbl = (lang == null || lang.isEmpty() || "und".equalsIgnoreCase(lang))
                                ? "Audio Track " + num : "Track " + num + " • " + lang.toUpperCase(Locale.US);
                        out.add(new TrackOption(i, lbl, lang != null ? lang : "", i == sel));
                        num++;
                    }
                }
            }
        } catch (Throwable ignored) {}
        return out;
    }

    public boolean selectAudioTrack(int id) {
        if (released || !prepared) return false;
        try {
            if (usingVlc && vlcMp != null) {
                return vlcMp.setAudioTrack(id);
            } else if (sysMp != null) {
                sysMp.selectTrack(id);
                return true;
            }
        } catch (Throwable ignored) {}
        return false;
    }

    public List<TrackOption> getSubtitleTracks() {
        List<TrackOption> out = new ArrayList<>();
        if (released || !prepared) return out;
        try {
            if (usingVlc && vlcMp != null) {
                int sel = vlcMp.getSpuTrack();
                org.videolan.libvlc.MediaPlayer.TrackDescription[] descs = vlcMp.getSpuTracks();
                if (descs != null) {
                    for (org.videolan.libvlc.MediaPlayer.TrackDescription td : descs) {
                        if (td.id < 0) continue;
                        String name = td.name != null && !td.name.isEmpty() ? td.name : ("Subtitle " + (out.size() + 1));
                        out.add(new TrackOption(td.id, name, "", td.id == sel));
                    }
                }
            } else if (sysMp != null) {
                MediaPlayer.TrackInfo[] tracks = sysMp.getTrackInfo();
                int sel = -1;
                try { sel = sysMp.getSelectedTrack(MediaPlayer.TrackInfo.MEDIA_TRACK_TYPE_TIMEDTEXT); } catch (Throwable ignored) {}
                int num = 1;
                for (int i = 0; i < tracks.length; i++) {
                    int t = tracks[i].getTrackType();
                    if (t == MediaPlayer.TrackInfo.MEDIA_TRACK_TYPE_TIMEDTEXT
                            || t == MediaPlayer.TrackInfo.MEDIA_TRACK_TYPE_SUBTITLE) {
                        String lang = tracks[i].getLanguage();
                        String lbl = (lang == null || lang.isEmpty() || "und".equalsIgnoreCase(lang))
                                ? "Subtitle " + num : "Subtitle " + num + " • " + lang.toUpperCase(Locale.US);
                        out.add(new TrackOption(i, lbl, lang != null ? lang : "", i == sel));
                        num++;
                    }
                }
            }
        } catch (Throwable ignored) {}
        return out;
    }

    public boolean selectSubtitleTrack(int id) {
        if (released || !prepared) return false;
        try {
            if (usingVlc && vlcMp != null) {
                return vlcMp.setSpuTrack(id);
            } else if (sysMp != null) {
                if (id < 0) {
                    for (TrackOption opt : getSubtitleTracks()) {
                        try { sysMp.deselectTrack(opt.id); } catch (Throwable ignored) {}
                    }
                } else {
                    sysMp.selectTrack(id);
                }
                return true;
            }
        } catch (Throwable ignored) {}
        return false;
    }

    public void addExternalSubtitle(Uri subUri) {
        if (subUri == null) return;
        this.pendingSubUri = subUri;
        if (usingVlc && vlcMp != null && prepared) {
            try {
                vlcMp.addSlave(IMedia.Slave.Type.Subtitle, subUri, true);
                this.pendingSubUri = null;
            } catch (Throwable ignored) {}
        } else if (!usingVlc && !isOggAudioSource(currentUriStr) && isVlcAvailable(appCtx)) {
            this.decoderMode = DECODER_AUTO;
            this.pendingResumeMs = getCurrentPosition();
            startVlc(currentUriStr);
        }
    }

    public long getSubtitleDelayMs() { return subtitleDelayMs; }

    public void setSubtitleDelayMs(long ms) {
        this.subtitleDelayMs = Math.max(-10000L, Math.min(10000L, ms));
        if (usingVlc && vlcMp != null && prepared) {
            try { vlcMp.setSpuDelay(this.subtitleDelayMs * 1000L); } catch (Throwable ignored) {}
        } else if (!usingVlc && ms != 0 && !isOggAudioSource(currentUriStr) && isVlcAvailable(appCtx)) {
            this.pendingResumeMs = getCurrentPosition();
            startVlc(currentUriStr);
        }
    }

    public long getAudioDelayMs() { return audioDelayMs; }

    public void setAudioDelayMs(long ms) {
        this.audioDelayMs = Math.max(-10000L, Math.min(10000L, ms));
        if (usingVlc && vlcMp != null && prepared) {
            try { vlcMp.setAudioDelay(this.audioDelayMs * 1000L); } catch (Throwable ignored) {}
        } else if (!usingVlc && ms != 0 && !isOggAudioSource(currentUriStr) && isVlcAvailable(appCtx)) {
            this.pendingResumeMs = getCurrentPosition();
            startVlc(currentUriStr);
        }
    }

    public int getSoftwareVolumePercent() { return softwareVolumePct; }

    public void setSoftwareVolumePercent(int pct) {
        this.softwareVolumePct = Math.max(0, Math.min(200, pct));
        if (usingVlc && vlcMp != null) {
            try { vlcMp.setVolume(this.softwareVolumePct); } catch (Throwable ignored) {}
        }
    }

    public List<TrackOption> getChapters() {
        List<TrackOption> out = new ArrayList<>();
        if (released || !prepared || !usingVlc || vlcMp == null) return out;
        try {
            int cur = vlcMp.getChapter();
            org.videolan.libvlc.MediaPlayer.Chapter[] chaps = vlcMp.getChapters(-1);
            if (chaps != null) {
                for (int i = 0; i < chaps.length; i++) {
                    org.videolan.libvlc.MediaPlayer.Chapter cd = chaps[i];
                    String nm = (cd != null && cd.name != null && !cd.name.isEmpty())
                            ? cd.name : ("Chapter " + (i + 1));
                    out.add(new TrackOption(i, nm + " (" + VideoItem.formatDuration(cd != null ? cd.timeOffset : 0) + ")", "", i == cur));
                }
            }
        } catch (Throwable ignored) {}
        return out;
    }

    public boolean jumpToChapter(int idx) {
        if (released || !prepared || !usingVlc || vlcMp == null || idx < 0) return false;
        try {
            vlcMp.setChapter(idx);
            return true;
        } catch (Throwable ignored) {}
        return false;
    }

    public String getCompactStreamTag() {
        if (usingVlc && vlcMp != null) {
            try {
                IMedia m = vlcMp.getMedia();
                if (m != null) {
                    for (int i = 0; i < m.getTrackCount(); i++) {
                        IMedia.Track t = m.getTrack(i);
                        if (t instanceof IMedia.AudioTrack && audioOnly) {
                            IMedia.AudioTrack at = (IMedia.AudioTrack) t;
                            String c = at.codec != null ? at.codec.toUpperCase(Locale.US) : "AUDIO";
                            return c + (at.rate > 0 ? " · " + (at.rate / 1000) + "kHz" : "");
                        }
                    }
                }
            } catch (Throwable ignored) {}
            return getShortEngineBadge();
        }
        String ext = MediaRepository.getExtensionLower(currentUriStr).replace(".", "").toUpperCase(Locale.US);
        return (ext.isEmpty() ? (audioOnly ? "AUDIO" : "VIDEO") : ext) + " · " + getShortEngineBadge();
    }

    public String getDetailedCodecInfo() {
        StringBuilder sb = new StringBuilder();
        sb.append("Engine: ").append(getEngineLabel());
        if (usingVlc && vlcMp != null) {
            try {
                IMedia.VideoTrack vt = vlcMp.getCurrentVideoTrack();
                if (vt != null) {
                    sb.append("\nVideo: ").append(vt.codec != null ? vt.codec.toUpperCase(Locale.US) : "Video")
                            .append("  •  ").append(vt.width).append("×").append(vt.height);
                }
                org.videolan.libvlc.MediaPlayer.TrackDescription[] aTracks = vlcMp.getAudioTracks();
                int aSel = vlcMp.getAudioTrack();
                IMedia media = vlcMp.getMedia();
                if (media != null) {
                    int tc = media.getTrackCount();
                    for (int i = 0; i < tc; i++) {
                        IMedia.Track t = media.getTrack(i);
                        if (t instanceof IMedia.AudioTrack && (aSel < 0 || t.id == aSel)) {
                            IMedia.AudioTrack at = (IMedia.AudioTrack) t;
                            sb.append("\nAudio: ").append(at.codec != null ? at.codec.toUpperCase(Locale.US) : "Audio")
                                    .append("  •  ").append(at.rate).append(" Hz")
                                    .append("  •  ").append(at.channels).append(" ch");
                            if (at.bitrate > 0) sb.append("  •  ").append(at.bitrate / 1000).append(" kbps");
                            break;
                        }
                    }
                } else if (aTracks != null && aTracks.length > 0) {
                    sb.append("\nAudio Tracks: ").append(aTracks.length);
                }
            } catch (Throwable ignored) {}
        }
        return sb.toString();
    }

    private void acquireWakeLock() {
        try {
            if (wakeLock == null) {
                PowerManager pm = (PowerManager) appCtx.getSystemService(Context.POWER_SERVICE);
                if (pm != null) {
                    wakeLock = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "iPlay:UniversalAudio");
                }
            }
            if (wakeLock != null && !wakeLock.isHeld()) {
                wakeLock.acquire(4 * 60 * 60 * 1000L);
            }
        } catch (Throwable ignored) {}
    }

    private void releaseWakeLock() {
        try {
            if (wakeLock != null && wakeLock.isHeld()) wakeLock.release();
        } catch (Throwable ignored) {}
    }

    private void releaseInternalPlayers() {
        mainHandler.removeCallbacks(vlcStallWatchdog);
        mainHandler.removeCallbacks(sysStallWatchdog);
        mainHandler.removeCallbacks(sysMidStallWatchdog);
        mainHandler.removeCallbacks(vlcBufferingShowRunnable);
        vlcBufferingPending = false;
        final MediaPlayer oldSys = sysMp;
        sysMp = null;
        final org.videolan.libvlc.MediaPlayer oldVlc = vlcMp;
        vlcMp = null;
        final ParcelFileDescriptor oldPfd = vlcPfd;
        vlcPfd = null;
        final AssetFileDescriptor oldAfd = vlcAfd;
        vlcAfd = null;
        prepared = false;

        if (oldVlc != null) {
            synchronized (surfaceReleaseLock) {
                pendingVlcCleanups++;
            }
            try { oldVlc.setEventListener(null); } catch (Throwable ignored) {}
        }
        if (oldSys != null || oldVlc != null || oldPfd != null || oldAfd != null) {
            CLEANUP_EXEC.execute(new Runnable() {
                @Override public void run() {
                    if (oldSys != null) {
                        try { if (oldSys.isPlaying()) oldSys.stop(); } catch (Throwable ignored) {}
                        try { oldSys.setSurface(null); } catch (Throwable ignored) {}
                        try { oldSys.release(); } catch (Throwable ignored) {}
                    }
                    if (oldVlc != null) {
                        try {
                            try { oldVlc.stop(); } catch (Throwable ignored) {}
                            try {
                                synchronized (vlcSurfaceLock) {
                                    IVLCVout vout = oldVlc.getVLCVout();
                                    if (vout.areViewsAttached()) vout.detachViews();
                                }
                            } catch (Throwable ignored) {}
                            try { oldVlc.release(); } catch (Throwable ignored) {}
                        } finally {
                            synchronized (surfaceReleaseLock) {
                                pendingVlcCleanups = Math.max(0, pendingVlcCleanups - 1);
                            }
                            flushSurfaceReleasesIfIdle();
                        }
                    }
                    if (oldPfd != null) {
                        try { oldPfd.close(); } catch (Throwable ignored) {}
                    }
                    if (oldAfd != null) {
                        try { oldAfd.close(); } catch (Throwable ignored) {}
                    }
                }
            });
        }
    }

    public static int[] probeVideoMetadataWithVlc(Context ctx, String uriStr) {
        if (ctx == null || uriStr == null || uriStr.isEmpty() || isHttpStream(uriStr)) return null;
        LibVLC vlc = getSharedLibVlc(ctx);
        if (vlc == null) return null;
        ParcelFileDescriptor pfd = null;
        Media media = null;
        try {
            if (uriStr.startsWith("/")) {
                media = new Media(vlc, uriStr);
            } else if (uriStr.startsWith("file://")) {
                String p = Uri.parse(uriStr).getPath();
                if (p != null) media = new Media(vlc, p);
            } else if (uriStr.startsWith("content://")) {
                pfd = ctx.getApplicationContext().getContentResolver().openFileDescriptor(Uri.parse(uriStr), "r");
                if (pfd != null) media = new Media(vlc, pfd.getFileDescriptor());
            }
            if (media == null) return null;
            media.parse(Media.Parse.ParseLocal);
            long dur = Math.max(0L, media.getDuration());
            int vw = 0, vh = 0;
            int tc = media.getTrackCount();
            for (int i = 0; i < tc; i++) {
                IMedia.Track t = media.getTrack(i);
                if (t instanceof IMedia.VideoTrack) {
                    IMedia.VideoTrack vt = (IMedia.VideoTrack) t;
                    if (vt.width > 0 && vt.height > 0) {
                        vw = vt.width;
                        vh = vt.height;
                        break;
                    }
                }
            }
            if (dur > 0 || (vw > 0 && vh > 0)) {
                return new int[]{(int) Math.min(Integer.MAX_VALUE, dur), vw, vh};
            }
        } catch (Throwable ignored) {
        } finally {
            if (media != null) try { media.release(); } catch (Throwable ignored) {}
            if (pfd != null) try { pfd.close(); } catch (Throwable ignored) {}
        }
        return null;
    }

    public void release() {
        released = true;
        mainHandler.removeCallbacksAndMessages(null);
        releaseWakeLock();
        releaseInternalPlayers();
    }
}
