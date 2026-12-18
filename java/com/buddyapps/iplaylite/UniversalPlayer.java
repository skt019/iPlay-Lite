package com.buddyapps.iplaylite;

import android.content.Context;
import android.media.MediaExtractor;
import android.media.MediaFormat;
import android.media.MediaPlayer;
import android.media.PlaybackParams;
import android.net.Uri;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.os.PowerManager;
import android.view.Surface;
import java.io.File;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Lightweight Universal Media Player powered by Android native MediaPlayer,
 * MediaExtractor, PlaybackParams, and hardware AudioSession DSP.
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

    public static final int DECODER_AUTO = 0;
    public static final int DECODER_HW = 1;
    public static final int DECODER_HW_PLUS = 2;
    public static final int DECODER_SW = 3;

    public static synchronized boolean isVlcAvailable(Context ctx) {
        return false;
    }

    private final Context appCtx;
    private final boolean audioOnly;
    private final Handler mainHandler = new Handler(Looper.getMainLooper());
    private Callbacks callbacks;

    private MediaPlayer sysMp;
    private Surface boundSurface;
    private String currentUriStr = "";
    private int decoderMode = DECODER_AUTO;
    private int preferredQualityHeight = 0;
    private boolean prepared = false;
    private boolean released = false;
    private boolean keepWakeLock = false;
    private PowerManager.WakeLock wakeLock;
    private boolean suppressNextResumeRestore = false;

    private int cachedVideoW = 0;
    private int cachedVideoH = 0;
    private int cachedDuration = 0;
    private float currentSpeed = 1.0f;
    private float currentPitch = 1.0f;
    private float appliedSpeed = 1.0f;
    private float appliedPitch = 1.0f;
    private int pendingSeekMs = -1;
    private long subtitleDelayMs = 0L;
    private long audioDelayMs = 0L;
    private int softwareVolumePct = 100;

    public UniversalPlayer(Context ctx, boolean audioOnly) {
        this.appCtx = ctx.getApplicationContext();
        this.audioOnly = audioOnly;
    }

    public boolean consumeSuppressResumeRestore() {
        boolean v = suppressNextResumeRestore;
        suppressNextResumeRestore = false;
        return v;
    }

    public void setCallbacks(Callbacks cb) { this.callbacks = cb; }
    public void setBufferingListener(BufferingListener bl) {}
    public void setMetadataListener(MetadataListener ml) {}

    public void setWakeLockEnabled(boolean enabled) {
        this.keepWakeLock = enabled;
        if (!enabled) releaseWakeLock();
    }

    public boolean isUsingVlc() { return false; }
    public int getDecoderMode() { return decoderMode; }
    public String getShortEngineBadge() { return "HW"; }
    public String getEngineLabel() { return "Android MediaPlayer"; }

    public void switchDecoderMode(int mode) {
        this.decoderMode = Math.max(DECODER_AUTO, Math.min(DECODER_SW, mode));
    }

    public boolean isPrepared() { return prepared && !released; }

    public int getAudioSessionId() {
        if (prepared && sysMp != null) {
            try { return sysMp.getAudioSessionId(); } catch (Throwable ignored) {}
        }
        return 0;
    }

    public void setSurface(Surface surface) {
        setSurface(surface, null);
    }

    public void setSurface(Surface surface, final Runnable afterDetach) {
        this.boundSurface = surface;
        if (!audioOnly && sysMp != null) {
            try { sysMp.setSurface(surface); } catch (Throwable ignored) {}
        }
        if (surface == null && afterDetach != null) {
            mainHandler.post(afterDetach);
        }
    }

    public void setSurfaceContainerSize(int w, int h) {}
    public void setDisplayAspectMode(boolean stretchOrFixedRatio, int outW, int outH) {}

    public static boolean isHttpStream(String uri) {
        if (uri == null) return false;
        return uri.startsWith("http://") || uri.startsWith("https://")
                || uri.startsWith("rtsp://") || uri.startsWith("rtmp://")
                || uri.startsWith("udp://");
    }

    public String getMasterUriStr() { return currentUriStr; }
    public int getPreferredQualityHeight() { return preferredQualityHeight; }
    public void switchStreamQuality(int height, String variantUrl) {
        this.preferredQualityHeight = Math.max(0, height);
    }
    public void fetchHlsVariantsAsync(final VariantCallback cb) {
        if (cb != null) cb.onVariantsLoaded(new ArrayList<StreamVariant>());
    }

    public void openAndPrepareAsync(String uriStr) {
        if (released) return;
        currentUriStr = uriStr != null ? uriStr : "";
        cachedVideoW = 0;
        cachedVideoH = 0;
        cachedDuration = 0;
        if (isHttpStream(currentUriStr)) {
            if (callbacks != null) {
                callbacks.onError(this, "iPlay Lite plays offline local files");
            }
            return;
        }
        startSystem(currentUriStr);
    }

    private void startSystem(final String uriStr) {
        releaseInternalPlayers();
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
                    prepared = true;
                    cachedDuration = Math.max(0, mp.getDuration());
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
                    if (callbacks != null) {
                        callbacks.onError(UniversalPlayer.this, "Cannot play this file format in Lite edition");
                    }
                    return true;
                }
            });
            sysMp.prepareAsync();
        } catch (Throwable e) {
            if (callbacks != null) {
                callbacks.onError(this, "Error opening file: " + e.getMessage());
            }
        }
    }

    public void start() {
        if (released || !prepared) return;
        if (keepWakeLock) acquireWakeLock();
        try {
            if (sysMp != null) {
                sysMp.start();
                if (callbacks != null) callbacks.onPlayStateChanged(true);
            }
        } catch (Throwable ignored) {}
    }

    public void pause() {
        releaseWakeLock();
        if (released || !prepared) return;
        try {
            if (sysMp != null && sysMp.isPlaying()) {
                sysMp.pause();
                if (callbacks != null) callbacks.onPlayStateChanged(false);
            }
        } catch (Throwable ignored) {}
    }

    public void stop() {
        releaseWakeLock();
        if (released) return;
        try {
            if (sysMp != null) sysMp.stop();
        } catch (Throwable ignored) {}
    }

    public boolean isPlaying() {
        if (released || !prepared) return false;
        try {
            return sysMp != null && sysMp.isPlaying();
        } catch (Throwable ignored) {}
        return false;
    }

    public int getCurrentPosition() {
        if (released || !prepared) return 0;
        try {
            if (sysMp != null) return Math.max(0, sysMp.getCurrentPosition());
        } catch (Throwable ignored) {}
        return 0;
    }

    public int getDuration() {
        if (released || !prepared) return cachedDuration;
        try {
            if (sysMp != null) {
                int d = sysMp.getDuration();
                if (d > 0) cachedDuration = d;
            }
        } catch (Throwable ignored) {}
        return cachedDuration;
    }

    public int getVideoWidth() {
        if (sysMp != null) {
            try {
                int w = sysMp.getVideoWidth();
                if (w > 0) return w;
            } catch (Throwable ignored) {}
        }
        return cachedVideoW;
    }

    public int getVideoHeight() {
        if (sysMp != null) {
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
            if (sysMp != null) {
                if (Build.VERSION.SDK_INT >= 26) {
                    sysMp.seekTo((long) clamped, MediaPlayer.SEEK_CLOSEST);
                } else {
                    sysMp.seekTo(clamped);
                }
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
            if (sysMp != null) sysMp.setVolume(left, right);
        } catch (Throwable ignored) {}
    }

    public void setSpeedAndPitch(float speed, float pitch) {
        this.currentSpeed = Math.max(0.25f, Math.min(3.0f, speed));
        this.currentPitch = Math.max(0.5f, Math.min(2.0f, pitch));
        if (released || !prepared) return;
        if (Math.abs(this.currentSpeed - appliedSpeed) < 0.001f
                && Math.abs(this.currentPitch - appliedPitch) < 0.001f) {
            return;
        }
        try {
            if (Build.VERSION.SDK_INT >= 23 && sysMp != null) {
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
        eng.applyCurrentSettings();
    }

    public void applyDolbyToVlcIfNeeded(DolbyAudioEngine eng) {}

    public List<TrackOption> getAudioTracks() {
        List<TrackOption> out = new ArrayList<>();
        if (released || !prepared || sysMp == null) return out;
        try {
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
        } catch (Throwable ignored) {}
        return out;
    }

    public boolean selectAudioTrack(int id) {
        if (released || !prepared || sysMp == null) return false;
        try {
            sysMp.selectTrack(id);
            return true;
        } catch (Throwable ignored) {}
        return false;
    }

    public List<TrackOption> getSubtitleTracks() {
        List<TrackOption> out = new ArrayList<>();
        if (released || !prepared || sysMp == null) return out;
        try {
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
        } catch (Throwable ignored) {}
        return out;
    }

    public boolean selectSubtitleTrack(int id) {
        if (released || !prepared || sysMp == null) return false;
        try {
            if (id < 0) {
                for (TrackOption opt : getSubtitleTracks()) {
                    try { sysMp.deselectTrack(opt.id); } catch (Throwable ignored) {}
                }
            } else {
                sysMp.selectTrack(id);
            }
            return true;
        } catch (Throwable ignored) {}
        return false;
    }

    public void addExternalSubtitle(Uri subUri) {
        if (subUri == null || released || !prepared || sysMp == null) return;
        try {
            sysMp.addTimedTextSource(appCtx, subUri, MediaPlayer.MEDIA_MIMETYPE_TEXT_SUBRIP);
            List<TrackOption> subs = getSubtitleTracks();
            if (!subs.isEmpty()) {
                selectSubtitleTrack(subs.get(subs.size() - 1).id);
            }
        } catch (Throwable ignored) {}
    }

    public long getSubtitleDelayMs() { return subtitleDelayMs; }
    public void setSubtitleDelayMs(long ms) {
        this.subtitleDelayMs = Math.max(-10000L, Math.min(10000L, ms));
    }

    public long getAudioDelayMs() { return audioDelayMs; }
    public void setAudioDelayMs(long ms) {
        this.audioDelayMs = Math.max(-10000L, Math.min(10000L, ms));
    }

    public int getSoftwareVolumePercent() { return softwareVolumePct; }
    public void setSoftwareVolumePercent(int pct) {
        this.softwareVolumePct = Math.max(0, Math.min(200, pct));
    }

    public List<TrackOption> getChapters() {
        return new ArrayList<>();
    }

    public boolean jumpToChapter(int idx) {
        return false;
    }

    public String getCompactStreamTag() {
        String ext = MediaRepository.getExtensionLower(currentUriStr).replace(".", "").toUpperCase(Locale.US);
        return (ext.isEmpty() ? (audioOnly ? "AUDIO" : "VIDEO") : ext) + " · HW";
    }

    public String getDetailedCodecInfo() {
        StringBuilder sb = new StringBuilder("Engine: Android MediaPlayer");
        MediaExtractor mex = new MediaExtractor();
        try {
            if ("file".equalsIgnoreCase(Uri.parse(currentUriStr).getScheme())) {
                mex.setDataSource(Uri.parse(currentUriStr).getPath());
            } else if (!currentUriStr.contains("://") && new File(currentUriStr).exists()) {
                mex.setDataSource(currentUriStr);
            } else {
                mex.setDataSource(appCtx, Uri.parse(currentUriStr), null);
            }
            for (int i = 0; i < mex.getTrackCount(); i++) {
                MediaFormat fmt = mex.getTrackFormat(i);
                String mime = fmt.getString(MediaFormat.KEY_MIME);
                if (mime == null) continue;
                if (mime.startsWith("video/")) {
                    sb.append("\nVideo: ").append(mime.replace("video/", "").toUpperCase(Locale.US));
                    if (fmt.containsKey(MediaFormat.KEY_WIDTH) && fmt.containsKey(MediaFormat.KEY_HEIGHT)) {
                        sb.append(" • ").append(fmt.getInteger(MediaFormat.KEY_WIDTH))
                                .append("×").append(fmt.getInteger(MediaFormat.KEY_HEIGHT));
                    }
                } else if (mime.startsWith("audio/")) {
                    sb.append("\nAudio: ").append(mime.replace("audio/", "").toUpperCase(Locale.US));
                    if (fmt.containsKey(MediaFormat.KEY_SAMPLE_RATE)) {
                        sb.append(" • ").append(fmt.getInteger(MediaFormat.KEY_SAMPLE_RATE)).append(" Hz");
                    }
                    if (fmt.containsKey(MediaFormat.KEY_CHANNEL_COUNT)) {
                        sb.append(" • ").append(fmt.getInteger(MediaFormat.KEY_CHANNEL_COUNT)).append(" ch");
                    }
                }
            }
        } catch (Throwable ignored) {
        } finally {
            try { mex.release(); } catch (Throwable ignored) {}
        }
        return sb.toString();
    }

    private void acquireWakeLock() {
        try {
            if (wakeLock == null) {
                PowerManager pm = (PowerManager) appCtx.getSystemService(Context.POWER_SERVICE);
                if (pm != null) {
                    wakeLock = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "iPlayLite:Audio");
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
        prepared = false;
        if (sysMp != null) {
            try { sysMp.stop(); } catch (Throwable ignored) {}
            try { sysMp.reset(); } catch (Throwable ignored) {}
            try { sysMp.release(); } catch (Throwable ignored) {}
            sysMp = null;
        }
    }

    public void release() {
        if (released) return;
        released = true;
        mainHandler.removeCallbacksAndMessages(null);
        releaseWakeLock();
        releaseInternalPlayers();
        callbacks = null;
    }
}
