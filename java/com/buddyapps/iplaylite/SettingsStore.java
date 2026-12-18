package com.buddyapps.iplaylite;

import android.content.Context;
import android.content.SharedPreferences;
import org.json.JSONException;
import org.json.JSONObject;

/**
 * Central settings store for video, audio, Dolby Atmos, gesture, and theme preferences.
 */
public class SettingsStore {
    private static final String PREFS = "atmos_settings_prefs";
    private static final String POS_PREFS = "atmos_resume_positions";

    public static final String THEME_MIDNIGHT = "Midnight Dark";
    public static final String THEME_OBSIDIAN_GOLD = "Obsidian Gold";
    public static final String THEME_GLASS = "Glass Look";
    public static final String THEME_DARK_BLACK_AMOLED = "Dark Black AMOLED";
    public static final String THEME_AMOLED = "AMOLED Black";
    public static final String THEME_OCEAN = "Ocean Blue";
    public static final String THEME_PURPLE = "Royal Purple";
    public static final String THEME_CRIMSON = "Crimson Cinema";
    public static final String THEME_EMERALD = "Emerald Studio";
    public static final String THEME_AMBER = "Sunset Amber";
    public static final String THEME_CYBER = "Cyber Neon";
    public static final String THEME_COBALT = "Dolby Cobalt";
    public static final String THEME_ROSEGOLD = "Rose Gold";
    public static final String THEME_LIGHT = "Light Clean";
    public static final String THEME_LAVENDER = "Soft Lavender";
    public static final String[] THEMES = {
            THEME_MIDNIGHT, THEME_DARK_BLACK_AMOLED, THEME_OBSIDIAN_GOLD, THEME_GLASS, THEME_OCEAN, THEME_PURPLE,
            THEME_CRIMSON, THEME_EMERALD, THEME_AMBER, THEME_CYBER,
            THEME_COBALT, THEME_ROSEGOLD, THEME_LIGHT, THEME_LAVENDER
    };

    public static final String[] TIMELINE_STYLES = {
            "Wavy Bars", "Squiggly", "Slim", "Precision Ring", "Segmented", "Laser Filament", "Hero Capsule"
    };

    public static final String ENH_STANDARD = "Standard";
    public static final String ENH_HD_VIVID = "HD Vivid";
    public static final String ENH_HDR_BOOST = "HDR Boost";
    public static final String ENH_CINEMA = "Cinema Pro";
    public static final String ENH_SPORTS = "Sports Crisp";
    public static final String ENH_EYE_CARE = "Eye Care";
    public static final String ENH_CUSTOM = "Custom";
    public static final String[] VIDEO_ENHANCE_PRESETS = {
            ENH_STANDARD, ENH_HD_VIVID, ENH_HDR_BOOST, ENH_CINEMA,
            ENH_SPORTS, ENH_EYE_CARE, ENH_CUSTOM
    };

    public static final String ROTATE_AUTO_SENSOR = "Auto (Sensor)";
    public static final String ROTATE_MATCH_VIDEO = "Match Video";
    public static final String ROTATE_LANDSCAPE = "Landscape Lock";
    public static final String ROTATE_PORTRAIT = "Portrait Lock";
    public static final String[] ROTATE_MODES = {
            ROTATE_AUTO_SENSOR, ROTATE_MATCH_VIDEO, ROTATE_LANDSCAPE, ROTATE_PORTRAIT
    };

    public static final String REPEAT_OFF = "Off";

    public static final String[] LANG_CODES = {
            "en", "hi", "bn", "mr", "ta", "te", "es", "ar"
    };
    public static final String[] LANG_LABELS = {
            "English",
            "हिन्दी (Hindi)",
            "বাংলা (Bengali)",
            "मराठी (Marathi)",
            "தமிழ் (Tamil)",
            "తెలుగు (Telugu)",
            "Español (Spanish)",
            "العربية (Arabic)"
    };
    public static final String REPEAT_ALL = "Repeat All";
    public static final String REPEAT_ONE = "Repeat One";
    public static final String[] REPEAT_MODES = {REPEAT_OFF, REPEAT_ALL, REPEAT_ONE};

    public static final String AUDIO_LANG_AUTO = "Auto";
    public static final String AUDIO_LANG_HINDI = "Hindi (hi)";
    public static final String AUDIO_LANG_ENGLISH = "English (en)";
    public static final String[] AUDIO_LANGS = {AUDIO_LANG_AUTO, AUDIO_LANG_HINDI, AUDIO_LANG_ENGLISH};

    public static final String[] STUDIO_COVERS = {
            "studio_music_cover.jpg",
            "covers/cover_liquid_glass.jpg",
            "covers/cover_aurora_vinyl.jpg",
            "covers/cover_cyber_wave.jpg",
            "covers/cover_crimson_cinema.jpg",
            "covers/cover_emerald_zen.jpg",
            "covers/cover_cosmic_nebula.jpg",
            "covers/cover_obsidian_gold.jpg",
            "covers/cover_sunset_synth.jpg",
            "covers/cover_midnight_sapphire.jpg",
            "covers/cover_violet_prism.jpg",
            "covers/cover_neon_tokyo.jpg",
            "covers/cover_solar_flare.jpg",
            "covers/cover_arctic_crystal.jpg",
            "covers/cover_ruby_velvet.jpg",
            "covers/cover_jade_lotus.jpg",
            "covers/cover_cobalt_atmos.jpg",
            "covers/cover_rose_quartz.jpg",
            "covers/cover_eclipse_halo.jpg",
            "covers/cover_electric_lime.jpg",
            "covers/cover_amber_lounge.jpg",
            "covers/cover_deep_ocean.jpg",
            "covers/cover_platinum_frost.jpg",
            "covers/cover_midnight_bloom.jpg",
            "covers/cover_velvet_indigo.jpg"
    };

    private final SharedPreferences prefs;
    private final SharedPreferences posPrefs;
    private final java.util.concurrent.ConcurrentHashMap<String, Integer> posCache =
            new java.util.concurrent.ConcurrentHashMap<>();

    public SettingsStore(Context ctx) {
        Context app = ctx.getApplicationContext();
        this.prefs = app.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
        this.posPrefs = app.getSharedPreferences(POS_PREFS, Context.MODE_PRIVATE);
    }

    public String getTheme() { return prefs.getString("theme", THEME_MIDNIGHT); }
    public void setTheme(String t) {
        if (t != null && !THEME_DARK_BLACK_AMOLED.equals(t) && !THEME_AMOLED.equals(t)) {
            prefs.edit().putString("last_non_amoled_theme", t).apply();
        }
        prefs.edit().putString("theme", t).apply();
    }
    public String getLastNonAmoledTheme() {
        return prefs.getString("last_non_amoled_theme", THEME_MIDNIGHT);
    }

    public String getRotateMode() { return prefs.getString("rotate_mode", ROTATE_AUTO_SENSOR); }
    public void setRotateMode(String m) { prefs.edit().putString("rotate_mode", m).apply(); }

    public boolean isResumeEnabled() { return prefs.getBoolean("resume_playback", true); }
    public void setResumeEnabled(boolean b) { prefs.edit().putBoolean("resume_playback", b).apply(); }

    public boolean isAutoPlayNext() { return prefs.getBoolean("autoplay_next", true); }
    public void setAutoPlayNext(boolean b) { prefs.edit().putBoolean("autoplay_next", b).apply(); }

    public boolean isBackgroundAudio() { return prefs.getBoolean("background_audio", true); }
    public void setBackgroundAudio(boolean b) {
        prefs.edit().putBoolean("background_audio", b).apply();
        if (b) prefs.edit().putBoolean("zero_bg_battery", false).apply();
    }

    public boolean isPauseOnBluetoothDisconnect() { return prefs.getBoolean("pause_bt_disconnect", true); }
    public void setPauseOnBluetoothDisconnect(boolean b) {
        prefs.edit().putBoolean("pause_bt_disconnect", b).apply();
    }

    public boolean isZeroBackgroundBattery() { return prefs.getBoolean("zero_bg_battery", false); }
    public void setZeroBackgroundBattery(boolean b) {
        prefs.edit().putBoolean("zero_bg_battery", b).apply();
        if (b) prefs.edit().putBoolean("background_audio", false).apply();
    }

    public boolean isSwipeGestures() { return prefs.getBoolean("swipe_gestures", true); }
    public void setSwipeGestures(boolean b) { prefs.edit().putBoolean("swipe_gestures", b).apply(); }

    public boolean isVideoPreviewEnabled() { return prefs.getBoolean("video_preview_enabled", true); }
    public void setVideoPreviewEnabled(boolean b) { prefs.edit().putBoolean("video_preview_enabled", b).apply(); }

    public boolean isFolderCollageEnabled() { return prefs.getBoolean("folder_collage_preview", true); }
    public void setFolderCollageEnabled(boolean b) { prefs.edit().putBoolean("folder_collage_preview", b).apply(); }

    public int getDefaultFolderSort() { return Math.max(0, Math.min(2, prefs.getInt("default_folder_sort", 0))); }
    public void setDefaultFolderSort(int s) { prefs.edit().putInt("default_folder_sort", Math.max(0, Math.min(2, s))).apply(); }

    public int getDefaultAllVideoSort() { return Math.max(0, Math.min(3, prefs.getInt("default_all_video_sort", 0))); }
    public void setDefaultAllVideoSort(int s) { prefs.edit().putInt("default_all_video_sort", Math.max(0, Math.min(3, s))).apply(); }

    public boolean isAutoSubtitleEnabled() { return prefs.getBoolean("auto_subtitle_enabled", false); }
    public void setAutoSubtitleEnabled(boolean b) { prefs.edit().putBoolean("auto_subtitle_enabled", b).apply(); }

    public String getPreferredSubtitleLang() { return prefs.getString("pref_subtitle_lang", ""); }
    public void setPreferredSubtitleLang(String lang) {
        prefs.edit().putString("pref_subtitle_lang", lang != null ? lang : "").apply();
    }

    public boolean isAudioRotateWithSensor() { return prefs.getBoolean("audio_rotate_with_sensor", false); }
    public void setAudioRotateWithSensor(boolean b) { prefs.edit().putBoolean("audio_rotate_with_sensor", b).apply(); }

    public boolean isCompactQuickBarExpanded() { return prefs.getBoolean("compact_quick_bar_expanded", true); }
    public void setCompactQuickBarExpanded(boolean b) { prefs.edit().putBoolean("compact_quick_bar_expanded", b).apply(); }

    public boolean isAutoBrightnessEnabled() { return prefs.getBoolean("auto_brightness_video", true); }
    public void setAutoBrightnessEnabled(boolean b) { prefs.edit().putBoolean("auto_brightness_video", b).apply(); }

    public boolean isDoubleTapSeek() { return prefs.getBoolean("double_tap_seek", true); }
    public void setDoubleTapSeek(boolean b) { prefs.edit().putBoolean("double_tap_seek", b).apply(); }

    public boolean isShowClockBattery() { return prefs.getBoolean("show_clock_battery", true); }
    public void setShowClockBattery(boolean b) { prefs.edit().putBoolean("show_clock_battery", b).apply(); }

    public int getSeekStepSec() { return prefs.getInt("seek_step_sec", 10); }
    public void setSeekStepSec(int sec) { prefs.edit().putInt("seek_step_sec", sec).apply(); }

    public int getControlsHideSec() { return prefs.getInt("controls_hide_sec", 4); }
    public void setControlsHideSec(int sec) { prefs.edit().putInt("controls_hide_sec", sec).apply(); }

    public float getDefaultSpeed() { return prefs.getFloat("default_speed", 1.0f); }
    public void setDefaultSpeed(float s) { prefs.edit().putFloat("default_speed", s).apply(); }

    public int getDefaultAspect() { return prefs.getInt("default_aspect", 0); }
    public void setDefaultAspect(int a) { prefs.edit().putInt("default_aspect", a).apply(); }

    public String getPreferredAudioLang() { return prefs.getString("pref_audio_lang", AUDIO_LANG_AUTO); }
    public void setPreferredAudioLang(String l) { prefs.edit().putString("pref_audio_lang", l).apply(); }

    public String getRepeatMode() { return prefs.getString("repeat_mode", REPEAT_OFF); }
    public void setRepeatMode(String r) { prefs.edit().putString("repeat_mode", r).apply(); }

    public boolean isShuffle() { return prefs.getBoolean("shuffle_mode", false); }
    public void setShuffle(boolean b) { prefs.edit().putBoolean("shuffle_mode", b).apply(); }

    public boolean isShowShortClips() { return prefs.getBoolean("show_short_clips", true); }
    public void setShowShortClips(boolean b) { prefs.edit().putBoolean("show_short_clips", b).apply(); }

    public boolean isAllowMediaDelete() { return prefs.getBoolean("allow_media_delete", true); }
    public void setAllowMediaDelete(boolean b) { prefs.edit().putBoolean("allow_media_delete", b).apply(); }

    public boolean isAutoUpdateEnabled() { return prefs.getBoolean("auto_update_enabled", true); }
    public void setAutoUpdateEnabled(boolean b) { prefs.edit().putBoolean("auto_update_enabled", b).apply(); }

    public String getAppLanguage() { return prefs.getString("app_language", "en"); }
    public void setAppLanguage(String code) {
        prefs.edit().putString("app_language", (code == null || code.isEmpty()) ? "en" : code).apply();
    }
    public String getAppLanguageLabel() {
        String code = getAppLanguage();
        for (int i = 0; i < LANG_CODES.length; i++) {
            if (LANG_CODES[i].equals(code)) return LANG_LABELS[i];
        }
        return LANG_LABELS[0];
    }

    public long getFirstLaunchTimestamp(long now) {
        long ts = prefs.getLong("first_launch_ts", 0L);
        if (ts <= 0L) {
            prefs.edit().putLong("first_launch_ts", now).apply();
            return now;
        }
        return ts;
    }

    public long getLastAutoUpdateCheckMs() { return prefs.getLong("last_auto_update_check_ms", 0L); }
    public void setLastAutoUpdateCheckMs(long ts) { prefs.edit().putLong("last_auto_update_check_ms", ts).apply(); }

    public boolean isPipEnabled() { return prefs.getBoolean("pip_popup_video", true); }
    public void setPipEnabled(boolean b) { prefs.edit().putBoolean("pip_popup_video", b).apply(); }

    public int getLastSeenVersionCode() { return prefs.getInt("last_seen_version_code", 0); }
    public void setLastSeenVersionCode(int code) { prefs.edit().putInt("last_seen_version_code", code).apply(); }

    public int getTabViewColumns(int tabIndex, int defaultCols) {
        return getTabViewColumns(tabIndex, defaultCols, false);
    }

    public int getTabViewColumns(int tabIndex, int defaultCols, boolean wideScreen) {
        String key = wideScreen ? ("tab_view_cols_w_" + tabIndex) : ("tab_view_cols_" + tabIndex);
        int val = prefs.getInt(key, defaultCols);
        return Math.max(1, Math.min(4, val));
    }

    public void setTabViewColumns(int tabIndex, int cols) {
        setTabViewColumns(tabIndex, cols, false);
    }

    public void setTabViewColumns(int tabIndex, int cols, boolean wideScreen) {
        int clamped = Math.max(1, Math.min(4, cols));
        String key = wideScreen ? ("tab_view_cols_w_" + tabIndex) : ("tab_view_cols_" + tabIndex);
        prefs.edit().putInt(key, clamped).apply();
    }

    public int getStudioCoverIndex() { return prefs.getInt("studio_cover_idx", 0); }
    public void setStudioCoverIndex(int idx) {
        int safe = ((idx % STUDIO_COVERS.length) + STUDIO_COVERS.length) % STUDIO_COVERS.length;
        prefs.edit().putInt("studio_cover_idx", safe).apply();
    }

    public int getMusicVisStyle() { return prefs.getInt("music_vis_style", 0); }
    public void setMusicVisStyle(int style) {
        prefs.edit().putInt("music_vis_style", ((style % 9) + 9) % 9).apply();
    }

    public int getMusicVisColorTheme() { return prefs.getInt("music_vis_color", 0); }
    public void setMusicVisColorTheme(int idx) {
        prefs.edit().putInt("music_vis_color", ((idx % 6) + 6) % 6).apply();
    }

    public int getMusicVisIntensity() { return prefs.getInt("music_vis_intensity", 100); }
    public void setMusicVisIntensity(int pct) {
        prefs.edit().putInt("music_vis_intensity", Math.max(50, Math.min(160, pct))).apply();
    }

    public boolean isSmoothFadeEnabled() { return prefs.getBoolean("music_smooth_fade", true); }
    public void setSmoothFadeEnabled(boolean on) {
        prefs.edit().putBoolean("music_smooth_fade", on).apply();
    }

    public boolean isMusicSwipeTrackEnabled() { return prefs.getBoolean("music_swipe_track", true); }
    public void setMusicSwipeTrackEnabled(boolean on) {
        prefs.edit().putBoolean("music_swipe_track", on).apply();
    }

    public int getTimelineStyle() {
        int val = prefs.getInt("player_timeline_style_v2", 6);
        return ((val % TIMELINE_STYLES.length) + TIMELINE_STYLES.length) % TIMELINE_STYLES.length;
    }
    public void setTimelineStyle(int idx) {
        int clean = ((idx % TIMELINE_STYLES.length) + TIMELINE_STYLES.length) % TIMELINE_STYLES.length;
        prefs.edit().putInt("player_timeline_style_v2", clean).putInt("player_timeline_style", clean).apply();
    }

    public boolean isMusicVisualizerOverlayEnabled() {
        return prefs.getBoolean("music_vis_overlay_on", false);
    }
    public void setMusicVisualizerOverlayEnabled(boolean on) {
        prefs.edit().putBoolean("music_vis_overlay_on", on).apply();
    }

    public boolean isSpatial8dEnabled() { return prefs.getBoolean("spatial_8d_orbit", false); }
    public void setSpatial8dEnabled(boolean on) {
        prefs.edit().putBoolean("spatial_8d_orbit", on).apply();
    }

    public float getAudioPitch() { return prefs.getFloat("audio_pitch", 1.0f); }
    public void setAudioPitch(float p) {
        prefs.edit().putFloat("audio_pitch", Math.max(0.5f, Math.min(2.0f, p))).apply();
    }

    public boolean isHold2xSpeedEnabled() { return prefs.getBoolean("hold_2x_speed", true); }
    public void setHold2xSpeedEnabled(boolean b) { prefs.edit().putBoolean("hold_2x_speed", b).apply(); }

    public boolean isPinchZoomEnabled() { return prefs.getBoolean("pinch_zoom_enabled", true); }
    public void setPinchZoomEnabled(boolean b) { prefs.edit().putBoolean("pinch_zoom_enabled", b).apply(); }

    public boolean isKeepScreenAwakeInMusic() { return prefs.getBoolean("keep_screen_music", false); }
    public void setKeepScreenAwakeInMusic(boolean b) { prefs.edit().putBoolean("keep_screen_music", b).apply(); }

    public int getDefaultStartupTab() {
        int t = prefs.getInt("default_startup_tab", 0);
        return (t >= 0 && t <= 4) ? t : 0;
    }
    public void setDefaultStartupTab(int tabIdx) {
        prefs.edit().putInt("default_startup_tab", Math.max(0, Math.min(4, tabIdx))).apply();
    }

    public java.util.List<String> getBottomNavOrder() {
        java.util.List<String> order = readStringList("bottom_nav_order");
        String[] defaults = {"Recent", "Folders", "Music", "Playlists", "All"};
        java.util.LinkedHashSet<String> clean = new java.util.LinkedHashSet<>();
        if (order != null) {
            for (String s : order) {
                if (s == null) continue;
                String t = s.trim();
                if (!t.isEmpty() && !"IPTV".equals(t) && !"Radio".equals(t)) {
                    clean.add(t);
                }
            }
        }
        for (String s : defaults) clean.add(s);
        return new java.util.ArrayList<>(clean);
    }

    public void setBottomNavOrder(java.util.List<String> order) {
        writeStringList("bottom_nav_order", order != null ? order : new java.util.ArrayList<String>());
    }

    public void resetBottomNav() {
        prefs.edit().remove("bottom_nav_order").apply();
    }

    public int getAutoRewindOnResumeSec() { return prefs.getInt("auto_rewind_resume_sec", 0); }
    public void setAutoRewindOnResumeSec(int sec) {
        prefs.edit().putInt("auto_rewind_resume_sec", Math.max(0, Math.min(10, sec))).apply();
    }

    public java.util.List<String> getVideoBookmarks(String uri) {
        java.util.List<String> out = new java.util.ArrayList<>();
        if (uri == null) return out;
        String raw = posPrefs.getString("bm_" + uri.hashCode(), "[]");
        try {
            org.json.JSONArray arr = new org.json.JSONArray(raw);
            for (int i = 0; i < arr.length(); i++) {
                out.add(arr.getString(i));
            }
        } catch (Exception ignored) {}
        return out;
    }

    public void addVideoBookmark(String uri, int posMs, String label) {
        if (uri == null) return;
        java.util.List<String> cur = getVideoBookmarks(uri);
        cur.add(posMs + "|" + (label != null ? label : "Bookmark"));
        org.json.JSONArray arr = new org.json.JSONArray();
        for (String s : cur) arr.put(s);
        posPrefs.edit().putString("bm_" + uri.hashCode(), arr.toString()).apply();
    }

    public void clearVideoBookmarks(String uri) {
        if (uri == null) return;
        posPrefs.edit().remove("bm_" + uri.hashCode()).apply();
    }

    public String getVideoEnhancePreset() { return prefs.getString("vid_enh_preset", ENH_STANDARD); }
    public void setVideoEnhancePreset(String p) {
        SharedPreferences.Editor ed = prefs.edit().putString("vid_enh_preset", p);
        if (ENH_STANDARD.equals(p)) {
            ed.putInt("vid_bright", 0).putInt("vid_contrast", 100).putInt("vid_sat", 100).putInt("vid_warmth", 0);
        } else if (ENH_HD_VIVID.equals(p)) {
            ed.putInt("vid_bright", 8).putInt("vid_contrast", 118).putInt("vid_sat", 125).putInt("vid_warmth", 0);
        } else if (ENH_HDR_BOOST.equals(p)) {
            ed.putInt("vid_bright", 10).putInt("vid_contrast", 128).putInt("vid_sat", 132).putInt("vid_warmth", 4);
        } else if (ENH_CINEMA.equals(p)) {
            ed.putInt("vid_bright", -4).putInt("vid_contrast", 120).putInt("vid_sat", 112).putInt("vid_warmth", 10);
        } else if (ENH_SPORTS.equals(p)) {
            ed.putInt("vid_bright", 12).putInt("vid_contrast", 115).putInt("vid_sat", 120).putInt("vid_warmth", -4);
        } else if (ENH_EYE_CARE.equals(p)) {
            ed.putInt("vid_bright", -6).putInt("vid_contrast", 96).putInt("vid_sat", 92).putInt("vid_warmth", 22);
        }
        ed.apply();
    }

    public int getVideoBrightness() { return prefs.getInt("vid_bright", 0); } // -40 .. +40
    public int getVideoContrastPct() { return prefs.getInt("vid_contrast", 100); } // 75 .. 145
    public int getVideoSaturationPct() { return prefs.getInt("vid_sat", 100); } // 60 .. 160
    public int getVideoWarmth() { return prefs.getInt("vid_warmth", 0); } // -25 .. +25

    public void setCustomVideoEnhance(int bright, int contrastPct, int satPct, int warmth) {
        prefs.edit()
                .putString("vid_enh_preset", ENH_CUSTOM)
                .putInt("vid_bright", Math.max(-40, Math.min(40, bright)))
                .putInt("vid_contrast", Math.max(75, Math.min(145, contrastPct)))
                .putInt("vid_sat", Math.max(60, Math.min(160, satPct)))
                .putInt("vid_warmth", Math.max(-25, Math.min(25, warmth)))
                .apply();
    }

    public void savePosition(String uri, int posMs, int durMs) {
        if (uri == null || durMs <= 0) return;
        if (posMs >= durMs - 3000) {
            posCache.put(uri, 0);
            posPrefs.edit().remove(uri).apply();
        } else if (posMs > 2000) {
            posCache.put(uri, posMs);
            try {
                JSONObject o = new JSONObject();
                o.put("pos", posMs);
                o.put("dur", durMs);
                posPrefs.edit().putString(uri, o.toString()).apply();
            } catch (JSONException ignored) {}
        }
    }

    public int getSavedPosition(String uri) {
        if (uri == null || !isResumeEnabled()) return 0;
        Integer cached = posCache.get(uri);
        if (cached != null) return cached;
        int parsed = 0;
        String raw = posPrefs.getString(uri, null);
        if (raw != null) {
            try {
                parsed = new JSONObject(raw).optInt("pos", 0);
            } catch (JSONException ignored) {}
        }
        posCache.put(uri, parsed);
        return parsed;
    }

    public static final class AudioSessionState {
        public final java.util.List<String> uris = new java.util.ArrayList<>();
        public final java.util.List<String> titles = new java.util.ArrayList<>();
        public final java.util.List<String> artists = new java.util.ArrayList<>();
        public final java.util.List<Boolean> isAudio = new java.util.ArrayList<>();
        public final java.util.List<Long> albumIds = new java.util.ArrayList<>();
        public final java.util.List<String> artUrls = new java.util.ArrayList<>();
        public int currentIndex = 0;
        public int positionMs = 0;
    }

    public void saveAudioSession(
            java.util.List<String> uris,
            java.util.List<String> titles,
            java.util.List<String> artists,
            java.util.List<Boolean> isAudioFlags,
            java.util.List<Long> albumIds,
            java.util.List<String> artUrls,
            int currentIndex,
            int positionMs) {
        if (uris == null || uris.isEmpty()) return;
        try {
            int maxItems = Math.min(uris.size(), 150);
            int safeIdx = Math.max(0, Math.min(maxItems - 1, currentIndex));
            org.json.JSONArray arr = new org.json.JSONArray();
            for (int i = 0; i < maxItems; i++) {
                org.json.JSONObject item = new org.json.JSONObject();
                item.put("u", uris.get(i));
                item.put("t", (titles != null && i < titles.size()) ? titles.get(i) : "Audio");
                item.put("a", (artists != null && i < artists.size()) ? artists.get(i) : "iPlay");
                item.put("aud", (isAudioFlags != null && i < isAudioFlags.size()) ? isAudioFlags.get(i) : true);
                item.put("alb", (albumIds != null && i < albumIds.size()) ? albumIds.get(i) : 0L);
                item.put("art", (artUrls != null && i < artUrls.size() && artUrls.get(i) != null) ? artUrls.get(i) : "");
                arr.put(item);
            }
            JSONObject root = new JSONObject();
            root.put("idx", safeIdx);
            root.put("pos", Math.max(0, positionMs));
            root.put("items", arr);
            prefs.edit().putString("last_audio_session_json", root.toString()).apply();
        } catch (Throwable ignored) {}
    }

    public AudioSessionState getSavedAudioSession() {
        String raw = prefs.getString("last_audio_session_json", null);
        if (raw == null || raw.isEmpty()) return null;
        try {
            JSONObject root = new JSONObject(raw);
            org.json.JSONArray arr = root.optJSONArray("items");
            if (arr == null || arr.length() == 0) return null;
            AudioSessionState st = new AudioSessionState();
            for (int i = 0; i < arr.length(); i++) {
                JSONObject o = arr.optJSONObject(i);
                if (o == null) continue;
                String u = o.optString("u", "");
                if (u.isEmpty()) continue;
                st.uris.add(u);
                st.titles.add(o.optString("t", "Audio"));
                st.artists.add(o.optString("a", "iPlay"));
                st.isAudio.add(o.optBoolean("aud", true));
                st.albumIds.add(o.optLong("alb", 0L));
                st.artUrls.add(o.optString("art", ""));
            }
            if (st.uris.isEmpty()) return null;
            st.currentIndex = Math.max(0, Math.min(st.uris.size() - 1, root.optInt("idx", 0)));
            st.positionMs = Math.max(0, root.optInt("pos", 0));
            return st;
        } catch (Throwable ignored) {
            return null;
        }
    }

    public void clearAudioSession() {
        prefs.edit().remove("last_audio_session_json").apply();
    }

    public void clearSavedPositions() {
        posCache.clear();
        posPrefs.edit().clear().apply();
    }

    public boolean isFolderHierarchyEnabled() {
        return prefs.getBoolean("folder_hierarchy_mode", true);
    }

    public void setFolderHierarchyEnabled(boolean on) {
        prefs.edit().putBoolean("folder_hierarchy_mode", on).apply();
    }

    public int getFolderMediaFilter() {
        int f = prefs.getInt("folder_media_filter", 0);
        return (f >= 0 && f <= 2) ? f : 0; // 0=All, 1=Videos, 2=Audio
    }

    public void setFolderMediaFilter(int filter) {
        prefs.edit().putInt("folder_media_filter", Math.max(0, Math.min(2, filter))).apply();
    }

    public int getDefaultVideoDecoder() {
        int d = prefs.getInt("default_video_decoder", 0);
        return (d >= 0 && d <= 3) ? d : 0; // 0=Auto, 1=HW, 2=HW+, 3=SW
    }

    public void setDefaultVideoDecoder(int mode) {
        prefs.edit().putInt("default_video_decoder", Math.max(0, Math.min(3, mode))).apply();
    }

    public java.util.List<String> getExcludedMusicFolders() {
        return readStringList("excluded_music_folders");
    }

    public void setExcludedMusicFolders(java.util.List<String> folders) {
        writeStringList("excluded_music_folders",
                folders != null ? folders : new java.util.ArrayList<String>());
    }

    public boolean isMusicFolderExcluded(String folderPath) {
        if (folderPath == null || folderPath.isEmpty()) return false;
        java.util.List<String> ex = getExcludedMusicFolders();
        for (String p : ex) {
            if (p.equalsIgnoreCase(folderPath)) return true;
        }
        return false;
    }

    public java.util.List<String> getSafFolderUris() {
        return readStringList("saf_folder_uris");
    }

    public void addSafFolderUri(String uri) {
        addUniqueToStringList("saf_folder_uris", uri);
    }

    public void removeSafFolderUri(String uri) {
        if (uri == null) return;
        java.util.List<String> cur = getSafFolderUris();
        if (cur.remove(uri)) {
            writeStringList("saf_folder_uris", cur);
        }
    }

    public java.util.List<String> getPickedMediaUris() {
        return readStringList("picked_media_uris");
    }

    public void addPickedMediaUri(String uri) {
        addUniqueToStringList("picked_media_uris", uri);
    }

    private java.util.List<String> readStringList(String key) {
        java.util.List<String> out = new java.util.ArrayList<>();
        String raw = prefs.getString(key, "[]");
        try {
            org.json.JSONArray arr = new org.json.JSONArray(raw);
            for (int i = 0; i < arr.length(); i++) {
                String s = arr.optString(i, "");
                if (!s.isEmpty()) out.add(s);
            }
        } catch (Exception ignored) {}
        return out;
    }

    private void addUniqueToStringList(String key, String val) {
        if (val == null || val.isEmpty()) return;
        java.util.List<String> cur = readStringList(key);
        if (!cur.contains(val)) {
            cur.add(val);
            writeStringList(key, cur);
        }
    }

    private void writeStringList(String key, java.util.List<String> list) {
        org.json.JSONArray arr = new org.json.JSONArray();
        for (String s : list) arr.put(s);
        prefs.edit().putString(key, arr.toString()).apply();
    }
}
