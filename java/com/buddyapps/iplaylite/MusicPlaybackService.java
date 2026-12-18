package com.buddyapps.iplaylite;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.BroadcastReceiver;
import android.content.ContentUris;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.pm.ServiceInfo;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.drawable.Icon;
import android.media.AudioDeviceCallback;
import android.media.AudioDeviceInfo;
import android.media.AudioFocusRequest;
import android.media.AudioManager;
import android.media.MediaMetadata;
import android.media.MediaMetadataRetriever;
import android.media.session.MediaSession;
import android.media.session.PlaybackState;
import android.net.Uri;
import android.os.Build;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Foreground media playback service for background audio/music playback
 * with Dolby Atmos audio engine, MediaSession lock-screen controls,
 * notification playback actions, and sleep timer support.
 */
public class MusicPlaybackService extends Service {
    public static final String CHANNEL_ID = "atmos_music_playback";
    public static final int NOTIF_ID = 7101;

    public static final String ACTION_PLAY_PENDING = "com.buddyapps.iplay.ACTION_PLAY_PENDING";
    public static final String ACTION_TOGGLE = "com.buddyapps.iplay.ACTION_TOGGLE";
    public static final String ACTION_NEXT = "com.buddyapps.iplay.ACTION_NEXT";
    public static final String ACTION_PREV = "com.buddyapps.iplay.ACTION_PREV";
    public static final String ACTION_STOP = "com.buddyapps.iplay.ACTION_STOP";
    public static final String ACTION_SYNC_FG = "com.buddyapps.iplay.ACTION_SYNC_FG";

    public interface Listener {
        void onTrackChanged(int index);
        void onPrepared(int durationMs);
        void onPlayStateChanged(boolean playing);
        void onMetadataChanged(String title, String artist, String artUrl, Bitmap artBitmap);
        void onAudioRouteChanged();
        void onSleepTimerExpired();
        void onSwitchToVideo(int index);
        void onServiceStopped();
        void onError(String message);
    }

    private static MusicPlaybackService instance;
    private static Listener uiListener;
    private static Runnable miniBarListener;

    // Staging queue passed before service start
    private static final List<String> pendingUris = new ArrayList<>();
    private static final List<String> pendingTitles = new ArrayList<>();
    private static final List<String> pendingArtists = new ArrayList<>();
    private static final List<Boolean> pendingIsAudio = new ArrayList<>();
    private static final List<Long> pendingAlbumIds = new ArrayList<>();
    private static final List<String> pendingArtUrls = new ArrayList<>();
    private static int pendingStartIndex = 0;
    private static float pendingSpeed = 1.0f;
    private static int pendingStartPosMs = -1;
    private static boolean pendingAutoPlay = true;

    public static MusicPlaybackService getInstance() {
        return instance;
    }

    public static void setListener(Listener l) {
        uiListener = l;
    }

    public static void setMiniBarListener(Runnable cb) {
        miniBarListener = cb;
    }

    public static void playQueue(
            Context ctx,
            List<String> uris,
            List<String> titles,
            List<String> artists,
            List<Boolean> isAudioFlags,
            List<Long> albumIds,
            int startIndex,
            float speed) {
        playQueue(ctx, uris, titles, artists, isAudioFlags, albumIds, null, startIndex, speed, -1, true);
    }

    public static void playQueue(
            Context ctx,
            List<String> uris,
            List<String> titles,
            List<String> artists,
            List<Boolean> isAudioFlags,
            List<Long> albumIds,
            List<String> artUrls,
            int startIndex,
            float speed) {
        playQueue(ctx, uris, titles, artists, isAudioFlags, albumIds, artUrls, startIndex, speed, -1, true);
    }

    public static void playQueue(
            Context ctx,
            List<String> uris,
            List<String> titles,
            List<String> artists,
            List<Boolean> isAudioFlags,
            List<Long> albumIds,
            List<String> artUrls,
            int startIndex,
            float speed,
            int resumePosMs,
            boolean autoPlay) {
        PlayerActivity.dismissPipIfActive();
        synchronized (pendingUris) {
            pendingUris.clear();
            pendingTitles.clear();
            pendingArtists.clear();
            pendingIsAudio.clear();
            pendingAlbumIds.clear();
            pendingArtUrls.clear();
            if (uris != null) pendingUris.addAll(uris);
            if (titles != null) pendingTitles.addAll(titles);
            if (artists != null) pendingArtists.addAll(artists);
            if (isAudioFlags != null) pendingIsAudio.addAll(isAudioFlags);
            if (albumIds != null) pendingAlbumIds.addAll(albumIds);
            if (artUrls != null) pendingArtUrls.addAll(artUrls);
            pendingStartIndex = startIndex;
            pendingSpeed = speed;
            pendingStartPosMs = resumePosMs;
            pendingAutoPlay = autoPlay;
        }
        SettingsStore st = new SettingsStore(ctx);
        Intent intent = new Intent(ctx, MusicPlaybackService.class);
        intent.setAction(ACTION_PLAY_PENDING);
        startAppropriate(ctx, intent, isBgAllowed(st));
    }

    public static void syncBackgroundPlaySetting(Context ctx) {
        MusicPlaybackService svc = instance;
        if (svc == null) return;
        SettingsStore st = new SettingsStore(ctx);
        if (isBgAllowed(st)) {
            Intent intent = new Intent(ctx, MusicPlaybackService.class);
            intent.setAction(ACTION_SYNC_FG);
            startAppropriate(ctx, intent, true);
        } else {
            svc.demoteFromForeground();
        }
    }

    public static void sendAction(Context ctx, String action) {
        if (instance == null && ACTION_STOP.equals(action)) return;
        Intent intent = new Intent(ctx, MusicPlaybackService.class);
        intent.setAction(action);
        SettingsStore st = new SettingsStore(ctx);
        boolean asFg = !ACTION_STOP.equals(action) && isBgAllowed(st);
        if (ACTION_STOP.equals(action) && instance != null && instance.isForegroundStarted) {
            // Normal startService when stopping from foreground UI or use foreground if needed
            try {
                ctx.startService(intent);
            } catch (Throwable ignored) {
                startAppropriate(ctx, intent, true);
            }
        } else {
            startAppropriate(ctx, intent, asFg);
        }
    }

    public static void stopPlayback(Context ctx) {
        if (instance == null) return;
        instance.stopSelfCleanly();
    }

    private static boolean isBgAllowed(SettingsStore st) {
        return st != null && st.isBackgroundAudio() && !st.isZeroBackgroundBattery();
    }

    private static void startAppropriate(Context ctx, Intent intent, boolean foreground) {
        if (foreground && Build.VERSION.SDK_INT >= 26) {
            try {
                ctx.startForegroundService(intent);
            } catch (Throwable ignored) {
                try {
                    ctx.startService(intent);
                } catch (Throwable ignored2) {}
            }
        } else {
            try {
                ctx.startService(intent);
            } catch (Throwable ignored) {}
        }
    }

    private final List<String> queueUris = new ArrayList<>();
    private final List<String> queueTitles = new ArrayList<>();
    private final List<String> queueArtists = new ArrayList<>();
    private final List<Boolean> queueIsAudio = new ArrayList<>();
    private final List<Long> queueAlbumIds = new ArrayList<>();
    private final List<String> queueArtUrls = new ArrayList<>();
    private int currentIndex = 0;
    private boolean explicitStopRequested = false;

    private String liveTrackTitle = "";
    private String liveTrackArtist = "";
    private String liveTrackArtUrl = "";
    private String lastRawStreamMeta = "";
    private Bitmap stationFallbackArt = null;
    private int radioMetaGen = 0;

    private SettingsStore settings;
    private DolbyAudioEngine atmosEngine;
    private AudioManager audioManager;
    private AudioFocusRequest audioFocusRequest;
    private UniversalPlayer mediaPlayer;
    private boolean isPrepared = false;
    private int pendingSeekMs = -1;
    private float speed = 1.0f;
    private float pitch = 1.0f;
    private boolean stopAfterTrack = false;
    private boolean pausedByAudioFocus = false;
    private boolean isForegroundStarted = false;
    private int sleepMinutes = 0;
    private float spatial8dPhase = 0f;

    private final Runnable spatial8dRunnable = new Runnable() {
        @Override
        public void run() {
            if (settings == null || !settings.isSpatial8dEnabled() || atmosEngine == null) return;
            if (isPrepared && mediaPlayer != null) {
                try {
                    if (mediaPlayer.isPlaying()) {
                        spatial8dPhase = (spatial8dPhase + 0.115f) % 628.318f;
                        float s = 0.5f + 0.5f * (float) Math.sin(spatial8dPhase);
                        float depth = 0.74f + 0.26f * (float) Math.cos(spatial8dPhase);
                        float panL = Math.max(0.02f, Math.min(1.0f, (float) Math.pow(s, 1.45) * depth));
                        float panR = Math.max(0.02f, Math.min(1.0f, (float) Math.pow(1.0f - s, 1.45) * depth));
                        atmosEngine.setSpatialPan(panL, panR);
                        atmosEngine.applyPanBalanceOnly(mediaPlayer);
                    }
                } catch (Throwable ignored) {}
            }
            handler.postDelayed(this, 60);
        }
    };

    private MediaSession mediaSession;
    private NotificationManager notifManager;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final Random random = new Random();
    private final ExecutorService artExecutor = Executors.newSingleThreadExecutor();
    private final ExecutorService metaExecutor = Executors.newSingleThreadExecutor();
    private int cachedArtIndex = -1;
    private String cachedArtUri = "";
    private Bitmap cachedArtBitmap = null;
    private boolean noisyRegistered = false;
    private boolean deviceCbRegistered = false;

    private final Runnable routeReattachRunnable = new Runnable() {
        @Override
        public void run() {
            if (isPrepared && mediaPlayer != null && atmosEngine != null) {
                atmosEngine.reattachSession();
                atmosEngine.applySpeakerBalance(mediaPlayer);
                updateNotificationAndSession();
            }
            if (uiListener != null) {
                uiListener.onAudioRouteChanged();
            }
        }
    };

    private final BroadcastReceiver noisyReceiver = new BroadcastReceiver() {
        @Override
        public void onReceive(Context context, Intent intent) {
            if (intent == null || !AudioManager.ACTION_AUDIO_BECOMING_NOISY.equals(intent.getAction())) return;
            if (settings != null && settings.isPauseOnBluetoothDisconnect()
                    && isPrepared && mediaPlayer != null) {
                try {
                    if (mediaPlayer.isPlaying()) {
                        mediaPlayer.pause();
                        saveCurrentPosition();
                        updateNotificationAndSession();
                        notifyPlayState(false);
                    }
                } catch (Throwable ignored) {}
            }
        }
    };

    private final AudioDeviceCallback audioDeviceCallback = new AudioDeviceCallback() {
        @Override
        public void onAudioDevicesAdded(AudioDeviceInfo[] addedDevices) {
            if (containsRouteDevice(addedDevices)) {
                handler.removeCallbacks(routeReattachRunnable);
                handler.postDelayed(routeReattachRunnable, 280);
            }
        }

        @Override
        public void onAudioDevicesRemoved(AudioDeviceInfo[] removedDevices) {
            if (containsRouteDevice(removedDevices)) {
                handler.removeCallbacks(routeReattachRunnable);
                handler.postDelayed(routeReattachRunnable, 280);
            }
        }
    };

    private static boolean containsRouteDevice(AudioDeviceInfo[] devs) {
        if (devs == null) return false;
        for (AudioDeviceInfo d : devs) {
            if (d == null || !d.isSink()) continue;
            int t = d.getType();
            if (t == AudioDeviceInfo.TYPE_BLUETOOTH_A2DP
                    || t == 26
                    || t == 27
                    || t == AudioDeviceInfo.TYPE_HEARING_AID
                    || t == AudioDeviceInfo.TYPE_WIRED_HEADSET
                    || t == AudioDeviceInfo.TYPE_WIRED_HEADPHONES
                    || t == AudioDeviceInfo.TYPE_USB_HEADSET) {
                return true;
            }
        }
        return false;
    }

    private final Runnable sleepStopRunnable = new Runnable() {
        @Override
        public void run() {
            sleepMinutes = 0;
            if (isPrepared && mediaPlayer != null) {
                try {
                    if (mediaPlayer.isPlaying()) {
                        mediaPlayer.pause();
                    }
                } catch (Exception ignored) {}
            }
            updateNotificationAndSession();
            notifyMiniBar();
            if (uiListener != null) {
                uiListener.onPlayStateChanged(false);
                uiListener.onSleepTimerExpired();
            }
        }
    };

    private final AudioManager.OnAudioFocusChangeListener focusListener =
            new AudioManager.OnAudioFocusChangeListener() {
                @Override
                public void onAudioFocusChange(int focusChange) {
                    if (mediaPlayer == null || !isPrepared) return;
                    try {
                        if (focusChange == AudioManager.AUDIOFOCUS_LOSS
                                || focusChange == AudioManager.AUDIOFOCUS_LOSS_TRANSIENT) {
                            if (mediaPlayer.isPlaying()) {
                                pausedByAudioFocus = (focusChange == AudioManager.AUDIOFOCUS_LOSS_TRANSIENT);
                                mediaPlayer.pause();
                                saveCurrentPosition();
                                updateNotificationAndSession();
                                notifyPlayState(false);
                            }
                        } else if (focusChange == AudioManager.AUDIOFOCUS_LOSS_TRANSIENT_CAN_DUCK) {
                            mediaPlayer.setVolume(0.25f, 0.25f);
                        } else if (focusChange == AudioManager.AUDIOFOCUS_GAIN) {
                            atmosEngine.applySpeakerBalance(mediaPlayer);
                            if (pausedByAudioFocus && !mediaPlayer.isPlaying()) {
                                pausedByAudioFocus = false;
                                mediaPlayer.start();
                                updateNotificationAndSession();
                                notifyPlayState(true);
                            }
                        }
                    } catch (Throwable ignored) {}
                }
            };

    @Override
    public void onCreate() {
        super.onCreate();
        instance = this;
        settings = new SettingsStore(this);
        atmosEngine = new DolbyAudioEngine(this);
        audioManager = (AudioManager) getSystemService(Context.AUDIO_SERVICE);
        notifManager = (NotificationManager) getSystemService(Context.NOTIFICATION_SERVICE);
        ensureNotificationChannel();
        initMediaSession();
        registerBluetoothAndAudioHooks();
    }

    private void registerBluetoothAndAudioHooks() {
        try {
            IntentFilter f = new IntentFilter(AudioManager.ACTION_AUDIO_BECOMING_NOISY);
            if (Build.VERSION.SDK_INT >= 33) {
                registerReceiver(noisyReceiver, f, Context.RECEIVER_EXPORTED);
            } else {
                registerReceiver(noisyReceiver, f);
            }
            noisyRegistered = true;
        } catch (Throwable ignored) {}
        if (audioManager != null) {
            try {
                audioManager.registerAudioDeviceCallback(audioDeviceCallback, handler);
                deviceCbRegistered = true;
            } catch (Throwable ignored) {}
        }
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        String action = intent != null ? intent.getAction() : null;

        // Guarantee foreground start within system timeout when started via startForegroundService
        if (isBgAllowed(settings) || ACTION_SYNC_FG.equals(action)) {
            promoteToForeground();
        }

        if (ACTION_STOP.equals(action)) {
            stopSelfCleanly();
            return START_NOT_STICKY;
        } else if (ACTION_PLAY_PENDING.equals(action)) {
            loadPendingAndPlay();
        } else if (ACTION_TOGGLE.equals(action)) {
            togglePlayPause();
        } else if (ACTION_NEXT.equals(action)) {
            playNext(true);
        } else if (ACTION_PREV.equals(action)) {
            playPrev();
        } else if (ACTION_SYNC_FG.equals(action)) {
            updateNotificationAndSession();
        }
        return START_STICKY;
    }

    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }

    @Override
    public void onTaskRemoved(Intent rootIntent) {
        persistSessionState(getCurrentPosition());
        boolean playing = false;
        try {
            playing = isPrepared && mediaPlayer != null && mediaPlayer.isPlaying();
        } catch (Throwable ignored) {}
        if (!playing || !isBgAllowed(settings)) {
            stopSelfCleanly(false);
        }
        super.onTaskRemoved(rootIntent);
    }

    @Override
    public void onDestroy() {
        if (!explicitStopRequested && hasQueue()) {
            persistSessionState(getCurrentPosition());
        }
        handler.removeCallbacksAndMessages(null);
        if (noisyRegistered) {
            try { unregisterReceiver(noisyReceiver); } catch (Throwable ignored) {}
            noisyRegistered = false;
        }
        if (deviceCbRegistered && audioManager != null) {
            try { audioManager.unregisterAudioDeviceCallback(audioDeviceCallback); } catch (Throwable ignored) {}
            deviceCbRegistered = false;
        }
        releaseMedia();
        if (mediaSession != null) {
            try {
                mediaSession.setActive(false);
                mediaSession.release();
            } catch (Throwable ignored) {}
            mediaSession = null;
        }
        artExecutor.shutdownNow();
        metaExecutor.shutdownNow();
        handler.removeCallbacks(spatial8dRunnable);
        if (atmosEngine != null) atmosEngine.setSpatial8dMode(false);
        instance = null;
        notifyMiniBar();
        super.onDestroy();
    }

    private void ensureNotificationChannel() {
        if (Build.VERSION.SDK_INT >= 26 && notifManager != null) {
            NotificationChannel ch = new NotificationChannel(
                    CHANNEL_ID,
                    "Background Music Playback",
                    NotificationManager.IMPORTANCE_LOW);
            ch.setDescription("Controls for music playing in the background");
            ch.setShowBadge(false);
            notifManager.createNotificationChannel(ch);
        }
    }

    private void initMediaSession() {
        mediaSession = new MediaSession(this, "iPlayMusic");
        try {
            mediaSession.setPlaybackToLocal(DolbyAudioEngine.buildMediaAudioAttributes(true));
        } catch (Throwable ignored) {}
        mediaSession.setCallback(new MediaSession.Callback() {
            @Override
            public void onPlay() {
                if (!isPlaying()) togglePlayPause();
            }

            @Override
            public void onPause() {
                if (isPlaying()) togglePlayPause();
            }

            @Override
            public void onSkipToNext() {
                playNext(true);
            }

            @Override
            public void onSkipToPrevious() {
                playPrev();
            }

            @Override
            public void onSeekTo(long pos) {
                seekTo((int) pos);
            }

            @Override
            public void onFastForward() {
                seekTo(getCurrentPosition() + 10_000);
            }

            @Override
            public void onRewind() {
                seekTo(getCurrentPosition() - 10_000);
            }

            @Override
            public void onStop() {
                stopSelfCleanly();
            }
        });
        mediaSession.setActive(true);
    }

    private boolean pendingAutoPlayNext = true;

    private void loadPendingAndPlay() {
        synchronized (pendingUris) {
            if (pendingUris.isEmpty()) return;
            queueUris.clear();
            queueTitles.clear();
            queueArtists.clear();
            queueIsAudio.clear();
            queueAlbumIds.clear();
            queueArtUrls.clear();
            queueUris.addAll(pendingUris);
            queueTitles.addAll(pendingTitles);
            queueArtists.addAll(pendingArtists);
            queueIsAudio.addAll(pendingIsAudio);
            queueAlbumIds.addAll(pendingAlbumIds);
            queueArtUrls.addAll(pendingArtUrls);
            while (queueArtUrls.size() < queueUris.size()) queueArtUrls.add("");
            currentIndex = Math.max(0, Math.min(queueUris.size() - 1, pendingStartIndex));
            speed = pendingSpeed;
            pendingAutoPlayNext = pendingAutoPlay;
            explicitStopRequested = false;
            cachedArtIndex = -1;
            cachedArtUri = "";
            cachedArtBitmap = null;
            stationFallbackArt = null;
        }
        int reqSeek = -1;
        synchronized (pendingUris) {
            reqSeek = pendingStartPosMs;
            pendingStartPosMs = -1;
        }
        playAtIndex(currentIndex);
        if (reqSeek > 0) pendingSeekMs = reqSeek;
    }

    public boolean hasQueue() {
        return !queueUris.isEmpty() && currentIndex >= 0 && currentIndex < queueUris.size();
    }

    public List<String> getQueueUris() { return new ArrayList<>(queueUris); }
    public List<String> getQueueTitles() { return new ArrayList<>(queueTitles); }
    public List<String> getQueueArtists() { return new ArrayList<>(queueArtists); }
    public List<Boolean> getQueueIsAudio() { return new ArrayList<>(queueIsAudio); }
    public List<Long> getQueueAlbumIds() { return new ArrayList<>(queueAlbumIds); }
    public List<String> getQueueArtUrls() { return new ArrayList<>(queueArtUrls); }
    public int getCurrentIndex() { return currentIndex; }
    public float getSpeed() { return speed; }
    public float getPitch() { return pitch; }
    public boolean isStopAfterTrack() { return stopAfterTrack; }
    public int getSleepMinutes() { return sleepMinutes; }
    public boolean isPrepared() { return isPrepared; }
    public UniversalPlayer getMediaPlayer() { return mediaPlayer; }
    public DolbyAudioEngine getAtmosEngine() { return atmosEngine; }

    public int getAudioSessionId() {
        return (isPrepared && mediaPlayer != null) ? mediaPlayer.getAudioSessionId() : 0;
    }

    public String getCurrentTitle() {
        if (!liveTrackTitle.isEmpty()) return liveTrackTitle;
        return (currentIndex >= 0 && currentIndex < queueTitles.size())
                ? queueTitles.get(currentIndex) : "Music";
    }

    public String getCurrentArtist() {
        if (!liveTrackArtist.isEmpty()) return liveTrackArtist;
        return (currentIndex >= 0 && currentIndex < queueArtists.size())
                ? queueArtists.get(currentIndex) : "iPlay";
    }

    public String getCurrentStationTitle() {
        return (currentIndex >= 0 && currentIndex < queueTitles.size())
                ? queueTitles.get(currentIndex) : "Music";
    }

    public String getCurrentArtUrl() {
        if (!liveTrackArtUrl.isEmpty()) return liveTrackArtUrl;
        return (currentIndex >= 0 && currentIndex < queueArtUrls.size())
                ? queueArtUrls.get(currentIndex) : "";
    }

    public String getCurrentTrackUri() {
        return (currentIndex >= 0 && currentIndex < queueUris.size())
                ? queueUris.get(currentIndex) : "";
    }

    public long getCurrentAlbumId() {
        return (currentIndex >= 0 && currentIndex < queueAlbumIds.size())
                ? queueAlbumIds.get(currentIndex) : 0L;
    }

    public Bitmap getCachedArtBitmap() {
        return cachedArtBitmap != null && !cachedArtBitmap.isRecycled() ? cachedArtBitmap : stationFallbackArt;
    }

    public boolean isPlaying() {
        try {
            return isPrepared && mediaPlayer != null && mediaPlayer.isPlaying();
        } catch (Throwable ignored) {
            return false;
        }
    }

    public void setVolumeBoostPercent(int pct) {
        if (atmosEngine != null) atmosEngine.setVolumeBoostPct(pct);
        if (mediaPlayer != null) {
            mediaPlayer.setSoftwareVolumePercent(pct);
        }
    }

    public int getDuration() {
        try {
            return (isPrepared && mediaPlayer != null) ? Math.max(0, mediaPlayer.getDuration()) : 0;
        } catch (Throwable ignored) {
            return 0;
        }
    }

    public int getCurrentPosition() {
        try {
            return (isPrepared && mediaPlayer != null) ? Math.max(0, mediaPlayer.getCurrentPosition()) : 0;
        } catch (Throwable ignored) {
            return 0;
        }
    }

    public void seekTo(int ms) {
        if (!isPrepared || mediaPlayer == null) {
            pendingSeekMs = Math.max(0, ms);
            return;
        }
        try {
            int dur = getDuration();
            int clamped = dur > 0 ? Math.max(0, Math.min(dur, ms)) : Math.max(0, ms);
            mediaPlayer.seekTo(clamped);
            updateNotificationAndSession();
        } catch (Throwable ignored) {}
    }

    public void setPlaybackSpeed(float newSpeed) {
        speed = Math.max(0.25f, Math.min(4.0f, newSpeed));
        applySpeed();
    }

    public void setPlaybackPitch(float newPitch) {
        pitch = Math.max(0.5f, Math.min(2.0f, newPitch));
        if (settings != null) settings.setAudioPitch(pitch);
        applySpeed();
    }

    public void setStopAfterTrack(boolean stop) {
        this.stopAfterTrack = stop;
    }

    public synchronized boolean moveQueueItemToNext(int fromIdx) {
        if (fromIdx < 0 || fromIdx >= queueUris.size() || fromIdx == currentIndex) return false;
        String u = queueUris.remove(fromIdx);
        String t = queueTitles.remove(fromIdx);
        String a = queueArtists.remove(fromIdx);
        boolean ia = fromIdx < queueIsAudio.size() ? queueIsAudio.remove(fromIdx) : true;
        long aid = fromIdx < queueAlbumIds.size() ? queueAlbumIds.remove(fromIdx) : 0L;
        String art = fromIdx < queueArtUrls.size() ? queueArtUrls.remove(fromIdx) : "";
        if (fromIdx < currentIndex) currentIndex--;
        int insertAt = Math.min(queueUris.size(), currentIndex + 1);
        queueUris.add(insertAt, u);
        queueTitles.add(insertAt, t);
        queueArtists.add(insertAt, a);
        queueIsAudio.add(insertAt, ia);
        queueAlbumIds.add(insertAt, aid);
        queueArtUrls.add(insertAt, art);
        persistSessionState(getCurrentPosition());
        return true;
    }

    public synchronized boolean removeQueueItem(int idx) {
        if (queueUris.size() <= 1 || idx < 0 || idx >= queueUris.size() || idx == currentIndex) return false;
        queueUris.remove(idx);
        queueTitles.remove(idx);
        queueArtists.remove(idx);
        if (idx < queueIsAudio.size()) queueIsAudio.remove(idx);
        if (idx < queueAlbumIds.size()) queueAlbumIds.remove(idx);
        if (idx < queueArtUrls.size()) queueArtUrls.remove(idx);
        if (idx < currentIndex) currentIndex--;
        persistSessionState(getCurrentPosition());
        return true;
    }

    public void setSleepTimerMinutes(int mins) {
        handler.removeCallbacks(sleepStopRunnable);
        sleepMinutes = mins;
        if (sleepMinutes > 0) {
            handler.postDelayed(sleepStopRunnable, sleepMinutes * 60L * 1000L);
        }
    }

    public void playAtIndex(int index) {
        if (queueUris.isEmpty()) return;
        saveCurrentPosition();
        currentIndex = (index + queueUris.size()) % queueUris.size();

        boolean audio = currentIndex < queueIsAudio.size() && queueIsAudio.get(currentIndex);
        if (!audio) {
            if (uiListener != null) {
                int targetIdx = currentIndex;
                stopSelfCleanly(true);
                uiListener.onSwitchToVideo(targetIdx);
                return;
            }
            // In background: skip video items in mixed queue and find next audio
            int audioIdx = findNextAudioIndex(currentIndex);
            if (audioIdx < 0) {
                stopSelfCleanly(true);
                return;
            }
            currentIndex = audioIdx;
        }

        final String uriStr = queueUris.get(currentIndex);
        liveTrackTitle = "";
        liveTrackArtist = "";
        liveTrackArtUrl = "";
        lastRawStreamMeta = "";
        stationFallbackArt = null;
        radioMetaGen++;
        if (!uriStr.equals(cachedArtUri)) {
            cachedArtIndex = -1;
            cachedArtUri = "";
            cachedArtBitmap = null;
        }

        if (uiListener != null) uiListener.onTrackChanged(currentIndex);
        loadAlbumArtAsync(currentIndex);
        persistSessionState(0);

        pendingSeekMs = -1;
        releaseMedia();
        isPrepared = false;

        mediaPlayer = new UniversalPlayer(this, true);
        mediaPlayer.setWakeLockEnabled(true);
        mediaPlayer.setCallbacks(new UniversalPlayer.Callbacks() {
            @Override
            public void onPrepared(UniversalPlayer p) {
                if (mediaPlayer != p) return;
                isPrepared = true;
                int dur = Math.max(0, p.getDuration());
                if (!p.consumeSuppressResumeRestore() && pendingSeekMs < 0) {
                    int saved = settings.getSavedPosition(uriStr);
                    if (saved > 2000 && saved < dur - 3000) {
                        p.seekTo(saved);
                    }
                }
                if (pendingSeekMs >= 0) {
                    int requestedSeekMs = pendingSeekMs;
                    pendingSeekMs = -1;
                    int seekDuration = p.getDuration();
                    p.seekTo(seekDuration > 0
                            ? Math.min(requestedSeekMs, seekDuration)
                            : requestedSeekMs);
                }
                int sid = p.getAudioSessionId();
                if (atmosEngine != null) {
                    if (sid > 0) atmosEngine.attachToSession(sid);
                    atmosEngine.setSpatial8dMode(settings != null && settings.isSpatial8dEnabled());
                    atmosEngine.applySpeakerBalance(p);
                    p.setSoftwareVolumePercent(atmosEngine.getVolumeBoostPct());
                }
                updateSpatial8dLoop();
                applySpeed();
                boolean shouldStart = pendingAutoPlayNext;
                pendingAutoPlayNext = true;
                if (shouldStart) {
                    requestAudioFocus();
                    p.start();
                }
                handler.removeCallbacks(routeReattachRunnable);
                handler.postDelayed(new Runnable() {
                    @Override public void run() {
                        try {
                            if (isPrepared && mediaPlayer != null && atmosEngine != null) {
                                if (atmosEngine.getActiveOutputRoute().isBluetooth) {
                                    atmosEngine.reattachSession();
                                } else {
                                    atmosEngine.applyCurrentSettings();
                                }
                                atmosEngine.applySpeakerBalance(mediaPlayer);
                            }
                        } catch (Throwable ignored) {}
                    }
                }, 240);
                if (isBgAllowed(settings)) {
                    promoteToForeground();
                }
                updateNotificationAndSession();
                notifyMiniBar();
                if (uiListener != null) {
                    uiListener.onPrepared(dur);
                    uiListener.onPlayStateChanged(shouldStart);
                }
            }

            @Override
            public void onPlayStateChanged(boolean playing) {
                updateNotificationAndSession();
                notifyMiniBar();
                if (uiListener != null) uiListener.onPlayStateChanged(playing);
            }

            @Override
            public void onVideoSizeChanged(UniversalPlayer p, int width, int height) {}

            @Override
            public void onCompletion(UniversalPlayer p) {
                if (mediaPlayer != p) return;
                settings.savePosition(uriStr, p.getDuration(), p.getDuration());
                String rep = settings.getRepeatMode();
                if (stopAfterTrack) {
                    stopAfterTrack = false;
                    updateNotificationAndSession();
                    notifyPlayState(false);
                    if (uiListener != null) uiListener.onSleepTimerExpired();
                } else if (SettingsStore.REPEAT_ONE.equals(rep)) {
                    playAtIndex(currentIndex);
                } else if (settings.isAutoPlayNext()) {
                    if (SettingsStore.REPEAT_ALL.equals(rep)
                            || currentIndex < queueUris.size() - 1
                            || settings.isShuffle()) {
                        playNext(false);
                    } else {
                        updateNotificationAndSession();
                        notifyPlayState(false);
                    }
                } else {
                    updateNotificationAndSession();
                    notifyPlayState(false);
                }
            }

            @Override
            public void onError(UniversalPlayer p, String message) {
                if (uiListener != null) uiListener.onError(message);
            }
        });
        mediaPlayer.openAndPrepareAsync(uriStr);
        updateNotificationAndSession();
        notifyMiniBar();
    }

    private int findNextAudioIndex(int fromIndex) {
        for (int offset = 0; offset < queueUris.size(); offset++) {
            int idx = (fromIndex + offset) % queueUris.size();
            if (idx < queueIsAudio.size() && queueIsAudio.get(idx)) {
                return idx;
            }
        }
        return -1;
    }

    public void togglePlayPause() {
        if (!isPrepared || mediaPlayer == null) return;
        try {
            if (mediaPlayer.isPlaying()) {
                mediaPlayer.pause();
                saveCurrentPosition();
                updateNotificationAndSession();
                notifyPlayState(false);
                notifyMiniBar();
            } else {
                int dur = getDuration();
                if (dur > 1000 && mediaPlayer.getCurrentPosition() >= dur - 800) {
                    mediaPlayer.seekTo(0);
                }
                requestAudioFocus();
                mediaPlayer.start();
                updateSpatial8dLoop();
                if (isBgAllowed(settings)) {
                    promoteToForeground();
                }
                updateNotificationAndSession();
                notifyPlayState(true);
                notifyMiniBar();
            }
        } catch (Throwable ignored) {}
    }

    public void playNext(boolean userInitiated) {
        if (queueUris.isEmpty()) return;
        if (queueUris.size() == 1) {
            if (!userInitiated && SettingsStore.REPEAT_ALL.equals(settings.getRepeatMode())) {
                playAtIndex(currentIndex);
            }
            return;
        }
        if (settings.isShuffle()) {
            int next = currentIndex;
            int guard = 0;
            while (next == currentIndex && guard < 12) {
                next = random.nextInt(queueUris.size());
                guard++;
            }
            playAtIndex(next);
        } else {
            playAtIndex(currentIndex + 1);
        }
    }

    public void playPrev() {
        if (queueUris.isEmpty()) return;
        if (getCurrentPosition() > 4000) {
            seekTo(0);
            return;
        }
        if (queueUris.size() == 1) {
            seekTo(0);
            return;
        }
        playAtIndex(currentIndex - 1);
    }

    public void saveCurrentPosition() {
        if (isPrepared && mediaPlayer != null && currentIndex >= 0 && currentIndex < queueUris.size()) {
            try {
                int pos = mediaPlayer.getCurrentPosition();
                settings.savePosition(
                        queueUris.get(currentIndex),
                        pos,
                        mediaPlayer.getDuration());
                persistSessionState(pos);
            } catch (Exception ignored) {}
        }
    }

    private void persistSessionState(int posMs) {
        if (settings == null || queueUris.isEmpty()) return;
        settings.saveAudioSession(
                queueUris, queueTitles, queueArtists, queueIsAudio, queueAlbumIds, queueArtUrls,
                currentIndex, posMs);
    }

    public void stopSelfCleanly() {
        stopSelfCleanly(true);
    }

    public void stopSelfCleanly(boolean explicitStop) {
        explicitStopRequested = explicitStop;
        if (explicitStop) {
            if (settings != null) settings.clearAudioSession();
        } else {
            persistSessionState(getCurrentPosition());
        }
        saveCurrentPosition();
        handler.removeCallbacks(sleepStopRunnable);
        sleepMinutes = 0;
        releaseMedia();
        demoteFromForeground();
        if (uiListener != null) uiListener.onServiceStopped();
        notifyMiniBar();
        stopSelf();
    }

    private void applySpeed() {
        if (isPrepared && mediaPlayer != null) {
            mediaPlayer.setSpeedAndPitch(speed, pitch);
        }
    }

    private void requestAudioFocus() {
        if (audioManager == null) return;
        try {
            if (Build.VERSION.SDK_INT >= 26) {
                if (audioFocusRequest == null) {
                    audioFocusRequest = new AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN)
                            .setAudioAttributes(DolbyAudioEngine.buildMediaAudioAttributes(true))
                            .setOnAudioFocusChangeListener(focusListener)
                            .build();
                }
                audioManager.requestAudioFocus(audioFocusRequest);
            } else {
                audioManager.requestAudioFocus(focusListener, AudioManager.STREAM_MUSIC, AudioManager.AUDIOFOCUS_GAIN);
            }
        } catch (Throwable ignored) {}
    }

    private void abandonAudioFocus() {
        if (audioManager == null) return;
        try {
            if (Build.VERSION.SDK_INT >= 26 && audioFocusRequest != null) {
                audioManager.abandonAudioFocusRequest(audioFocusRequest);
            } else {
                audioManager.abandonAudioFocus(focusListener);
            }
        } catch (Throwable ignored) {}
    }

    private void releaseMedia() {
        abandonAudioFocus();
        if (mediaPlayer != null) {
            mediaPlayer.release();
            mediaPlayer = null;
        }
        isPrepared = false;
        atmosEngine.releaseEffects();
    }

    private void promoteToForeground() {
        try {
            Notification notif = buildNotification();
            if (Build.VERSION.SDK_INT >= 29) {
                startForeground(NOTIF_ID, notif, ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK);
            } else {
                startForeground(NOTIF_ID, notif);
            }
            isForegroundStarted = true;
        } catch (Throwable t) {
            isForegroundStarted = false;
        }
    }

    private void demoteFromForeground() {
        if (isForegroundStarted) {
            try {
                stopForeground(STOP_FOREGROUND_REMOVE);
            } catch (Throwable ignored) {}
            isForegroundStarted = false;
        } else if (notifManager != null) {
            try {
                notifManager.cancel(NOTIF_ID);
            } catch (Throwable ignored) {}
        }
    }

    public void refreshNotification() {
        updateNotificationAndSession();
    }

    public void setSpatial8dEnabled(boolean on) {
        if (settings != null) settings.setSpatial8dEnabled(on);
        if (atmosEngine != null) {
            atmosEngine.setSpatial8dMode(on);
            if (isPrepared && mediaPlayer != null) {
                atmosEngine.applySpeakerBalance(mediaPlayer);
            }
        }
        updateSpatial8dLoop();
    }

    public boolean isSpatial8dEnabled() {
        return settings != null && settings.isSpatial8dEnabled();
    }

    private void updateSpatial8dLoop() {
        handler.removeCallbacks(spatial8dRunnable);
        if (settings != null && settings.isSpatial8dEnabled()) {
            handler.post(spatial8dRunnable);
        }
    }

    public void refreshDolbyEffects() {
        if (atmosEngine != null) {
            atmosEngine.applyCurrentSettings();
            if (isPrepared && mediaPlayer != null) {
                mediaPlayer.ensureSoundLabDspActive(atmosEngine);
                atmosEngine.applySpeakerBalance(mediaPlayer);
            }
        }
        updateNotificationAndSession();
    }

    public void reapplySpeakerBalance() {
        if (atmosEngine != null && isPrepared && mediaPlayer != null) {
            atmosEngine.applySpeakerBalance(mediaPlayer);
        }
    }

    private void updateNotificationAndSession() {
        boolean playing = isPlaying();
        if (mediaSession != null) {
            try {
                long actions = PlaybackState.ACTION_PLAY
                        | PlaybackState.ACTION_PAUSE
                        | PlaybackState.ACTION_PLAY_PAUSE
                        | PlaybackState.ACTION_SKIP_TO_NEXT
                        | PlaybackState.ACTION_SKIP_TO_PREVIOUS
                        | PlaybackState.ACTION_FAST_FORWARD
                        | PlaybackState.ACTION_REWIND
                        | PlaybackState.ACTION_SEEK_TO
                        | PlaybackState.ACTION_STOP;
                int state = playing ? PlaybackState.STATE_PLAYING : PlaybackState.STATE_PAUSED;
                PlaybackState pb = new PlaybackState.Builder()
                        .setActions(actions)
                        .setState(state, getCurrentPosition(), playing ? speed : 0f)
                        .build();
                mediaSession.setPlaybackState(pb);

                String curUri = (currentIndex >= 0 && currentIndex < queueUris.size()) ? queueUris.get(currentIndex) : "";
                boolean hasArt = cachedArtIndex == currentIndex && curUri.equals(cachedArtUri)
                        && cachedArtBitmap != null && !cachedArtBitmap.isRecycled();
                MediaMetadata.Builder mb = new MediaMetadata.Builder()
                        .putString(MediaMetadata.METADATA_KEY_TITLE, getCurrentTitle())
                        .putString(MediaMetadata.METADATA_KEY_ARTIST, getCurrentArtist())
                        .putString(MediaMetadata.METADATA_KEY_ALBUM, "iPlay Lite Equalizer & 3D")
                        .putLong(MediaMetadata.METADATA_KEY_DURATION, getDuration());
                if (hasArt) {
                    mb.putBitmap(MediaMetadata.METADATA_KEY_ALBUM_ART, cachedArtBitmap);
                }
                mediaSession.setMetadata(mb.build());
            } catch (Throwable ignored) {}
        }

        if (isForegroundStarted && notifManager != null) {
            try {
                notifManager.notify(NOTIF_ID, buildNotification());
            } catch (Throwable ignored) {}
        }
    }

    private Notification buildNotification() {
        boolean playing = isPlaying();
        Intent openIntent = new Intent(this, PlayerActivity.class);
        openIntent.putExtra(PlayerActivity.EXTRA_RECONNECT_SERVICE, true);
        openIntent.addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP | Intent.FLAG_ACTIVITY_CLEAR_TOP);
        PendingIntent contentPi = PendingIntent.getActivity(
                this, 100, openIntent,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);

        Notification.Action prevAction = new Notification.Action.Builder(
                Icon.createWithResource(this, android.R.drawable.ic_media_previous),
                "Previous",
                serviceActionPi(ACTION_PREV, 101)).build();
        Notification.Action playAction = new Notification.Action.Builder(
                Icon.createWithResource(this, playing
                        ? android.R.drawable.ic_media_pause
                        : android.R.drawable.ic_media_play),
                playing ? "Pause" : "Play",
                serviceActionPi(ACTION_TOGGLE, 102)).build();
        Notification.Action nextAction = new Notification.Action.Builder(
                Icon.createWithResource(this, android.R.drawable.ic_media_next),
                "Next",
                serviceActionPi(ACTION_NEXT, 103)).build();
        Notification.Action stopAction = new Notification.Action.Builder(
                Icon.createWithResource(this, android.R.drawable.ic_menu_close_clear_cancel),
                "Close",
                serviceActionPi(ACTION_STOP, 104)).build();

        String sub = getCurrentArtist();
        if (atmosEngine != null) {
            DolbyAudioEngine.OutputRouteInfo route = atmosEngine.getActiveOutputRoute();
            if (route.isBluetooth) sub = sub + " • 🎧 " + route.deviceName;
            if (atmosEngine.isAtmosEnabled()) sub = sub + " • 3D Surround";
        }

        Notification.Builder nb = Build.VERSION.SDK_INT >= 26
                ? new Notification.Builder(this, CHANNEL_ID)
                : new Notification.Builder(this);
        nb.setSmallIcon(playing ? android.R.drawable.ic_media_play : android.R.drawable.ic_media_pause)
                .setContentTitle(getCurrentTitle())
                .setContentText(sub)
                .setContentIntent(contentPi)
                .setOngoing(playing)
                .setOnlyAlertOnce(true)
                .setVisibility(Notification.VISIBILITY_PUBLIC)
                .addAction(prevAction)
                .addAction(playAction)
                .addAction(nextAction)
                .addAction(stopAction);

        String curUri = (currentIndex >= 0 && currentIndex < queueUris.size()) ? queueUris.get(currentIndex) : "";
        boolean hasArt = cachedArtIndex == currentIndex && curUri.equals(cachedArtUri)
                && cachedArtBitmap != null && !cachedArtBitmap.isRecycled();
        if (hasArt) {
            nb.setLargeIcon(cachedArtBitmap);
        } else {
            try {
                Bitmap logo = BitmapFactory.decodeResource(getResources(), R.drawable.ic_brand_logo);
                if (logo != null) nb.setLargeIcon(logo);
            } catch (Throwable ignored) {}
        }
        if (mediaSession != null) {
            nb.setStyle(new Notification.MediaStyle()
                    .setMediaSession(mediaSession.getSessionToken())
                    .setShowActionsInCompactView(0, 1, 2));
        }
        return nb.build();
    }

    private PendingIntent serviceActionPi(String action, int reqCode) {
        Intent i = new Intent(this, MusicPlaybackService.class);
        i.setAction(action);
        int flags = PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE;
        if (Build.VERSION.SDK_INT >= 26) {
            return PendingIntent.getForegroundService(this, reqCode, i, flags);
        }
        return PendingIntent.getService(this, reqCode, i, flags);
    }

    private void notifyPlayState(boolean playing) {
        notifyMiniBar();
        if (uiListener != null) uiListener.onPlayStateChanged(playing);
    }

    private void notifyMiniBar() {
        if (miniBarListener != null) {
            handler.post(miniBarListener);
        }
    }

    private void loadAlbumArtAsync(final int idx) {
        if (idx < 0 || idx >= queueUris.size()) return;
        final String uriStr = queueUris.get(idx);
        final long albumId = idx < queueAlbumIds.size() ? queueAlbumIds.get(idx) : 0L;
        final String artUrl = idx < queueArtUrls.size() ? queueArtUrls.get(idx) : "";
        if (UniversalPlayer.isHttpStream(uriStr)) {
            return;
        }
        artExecutor.execute(new Runnable() {
            @Override
            public void run() {
                try {
                    Bitmap bmp = null;
                    Uri parsed = Uri.parse(uriStr);
                    boolean isFile = "file".equalsIgnoreCase(parsed.getScheme());

                    // 1. Always prefer the track's own embedded artwork first (matches in-player UI)
                    MediaMetadataRetriever mmr = new MediaMetadataRetriever();
                    try {
                        if (isFile && parsed.getPath() != null) {
                            mmr.setDataSource(parsed.getPath());
                        } else {
                            mmr.setDataSource(MusicPlaybackService.this, parsed);
                        }
                        byte[] data = mmr.getEmbeddedPicture();
                        if (data != null && data.length > 0) {
                            bmp = decodeBoundedBytes(data, 256);
                        }
                    } catch (Throwable ignored) {
                    } finally {
                        try { mmr.release(); } catch (Throwable ignored) {}
                    }

                    // 2. Fall back to MediaStore content thumbnail (API 29+)
                    if (bmp == null && !isFile && Build.VERSION.SDK_INT >= 29) {
                        try {
                            Bitmap t = getContentResolver().loadThumbnail(
                                    parsed, new android.util.Size(256, 256), null);
                            if (t != null) bmp = t;
                        } catch (Throwable ignored) {}
                    }

                    // 3. Last fallback: album-level art when track has no embedded image
                    if (bmp == null && albumId > 0) {
                        InputStream is = null;
                        try {
                            Uri artUri = ContentUris.withAppendedId(
                                    Uri.parse("content://media/external/audio/albumart"), albumId);
                            is = getContentResolver().openInputStream(artUri);
                            if (is != null) {
                                bmp = decodeBounded(is, 256);
                            }
                        } catch (Throwable ignored) {
                        } finally {
                            if (is != null) try { is.close(); } catch (Throwable ignored) {}
                        }
                    }

                    final Bitmap finalBmp = bmp;
                    handler.post(new Runnable() {
                        @Override
                        public void run() {
                            if (idx == currentIndex && currentIndex >= 0 && currentIndex < queueUris.size()
                                    && uriStr.equals(queueUris.get(currentIndex))
                                    && (finalBmp == null || !finalBmp.isRecycled())) {
                                cachedArtIndex = idx;
                                cachedArtUri = uriStr;
                                cachedArtBitmap = finalBmp;
                                updateNotificationAndSession();
                            }
                        }
                    });
                } catch (Throwable ignored) {}
            }
        });
    }

    private static int calcArtSampleSize(int width, int height, int maxPx) {
        int sample = 1;
        if (width <= 0 || height <= 0 || maxPx <= 0) return sample;
        while (width / (sample * 2) >= maxPx && height / (sample * 2) >= maxPx) {
            sample *= 2;
        }
        return sample;
    }

    private static Bitmap decodeBoundedBytes(byte[] data, int maxPx) {
        if (data == null || data.length == 0) return null;
        try {
            BitmapFactory.Options bounds = new BitmapFactory.Options();
            bounds.inJustDecodeBounds = true;
            BitmapFactory.decodeByteArray(data, 0, data.length, bounds);
            BitmapFactory.Options o = new BitmapFactory.Options();
            o.inSampleSize = calcArtSampleSize(bounds.outWidth, bounds.outHeight, maxPx);
            o.inPreferredConfig = Bitmap.Config.RGB_565;
            Bitmap raw = BitmapFactory.decodeByteArray(data, 0, data.length, o);
            if (raw == null) return null;
            int w = raw.getWidth();
            int h = raw.getHeight();
            if (w <= maxPx && h <= maxPx) return raw;
            float s = maxPx / (float) Math.max(w, h);
            Bitmap scaled = Bitmap.createScaledBitmap(raw, Math.max(1, Math.round(w * s)),
                    Math.max(1, Math.round(h * s)), true);
            if (scaled != raw) raw.recycle();
            return scaled;
        } catch (Throwable ignored) {
            return null;
        }
    }

    private static Bitmap decodeBounded(InputStream is, int maxPx) {
        try {
            java.io.ByteArrayOutputStream bos = new java.io.ByteArrayOutputStream(16384);
            byte[] buf = new byte[8192];
            int n;
            int total = 0;
            while ((n = is.read(buf)) > 0) {
                bos.write(buf, 0, n);
                total += n;
                if (total > 12 * 1024 * 1024) break;
            }
            return decodeBoundedBytes(bos.toByteArray(), maxPx);
        } catch (Throwable ignored) {
            return null;
        }
    }
}
