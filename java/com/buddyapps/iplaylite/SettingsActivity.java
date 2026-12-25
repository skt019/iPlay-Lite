package com.buddyapps.iplaylite;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.DialogInterface;
import android.content.Intent;
import android.graphics.Typeface;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.CheckBox;
import android.widget.CompoundButton;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.Switch;
import android.widget.TextView;
import android.widget.Toast;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * Settings screen for Video Player, Music Player, Simple Equalizer + 3D,
 * Gestures, Library, Storage, and UI Themes (100% Offline).
 */
public class SettingsActivity extends Activity {
    private static final int REQ_DELETE_MEDIA = 3101;
    private static final int CAT_HOME = 0;
    private static final int CAT_SOUND_LAB = 1;
    private static final int CAT_UI_THEMES = 2;
    private static final int CAT_VIDEO = 3;
    private static final int CAT_GESTURES = 4;
    private static final int CAT_LIBRARY = 5;
    private static final int CAT_STORAGE_BATTERY = 6;
    private static final int CAT_UPDATES = 7;

    private SettingsStore settings;
    private DolbyAudioEngine atmosEngine;
    private LinearLayout rootLayout;
    private ScrollView mainScroll;
    private LinearLayout contentList;
    private TextView titleTv;
    private int currentCategory = CAT_HOME;
    private final List<VideoItem> pendingDeleteItems = new ArrayList<>();
    private Runnable pendingDeleteUiRefresh = null;

    private String getAppVersionName() {
        try {
            String v = getPackageManager().getPackageInfo(getPackageName(), 0).versionName;
            return (v != null && !v.isEmpty()) ? v : "1.0.0";
        } catch (Throwable t) {
            return "1.0.0";
        }
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        settings = new SettingsStore(this);
        AppLang.applyLocale(this);
        atmosEngine = new DolbyAudioEngine(this);
        buildUi();
    }

    @Override
    public void onBackPressed() {
        if (currentCategory != CAT_HOME) {
            openCategory(CAT_HOME);
        } else {
            super.onBackPressed();
        }
    }

    private void openCategory(int cat) {
        currentCategory = cat;
        populateSettings();
        if (mainScroll != null) mainScroll.scrollTo(0, 0);
    }

    private String getCategoryTitle(int cat) {
        switch (cat) {
            case CAT_SOUND_LAB: return "Equalizer & 3D";
            case CAT_UI_THEMES: return "UI & Themes";
            case CAT_VIDEO: return "Video Playback";
            case CAT_GESTURES: return "Gestures & Controls";
            case CAT_LIBRARY: return "Library";
            case CAT_STORAGE_BATTERY: return "Storage & Battery";
            case CAT_UPDATES: return "App Updates (GitHub)";
            default: return "iPlay Lite Settings";
        }
    }

    private void buildUi() {
        UiHelper.applyTheme(this);
        if (getWindow() != null && getWindow().getDecorView() != null) {
            getWindow().getDecorView().setBackgroundColor(UiHelper.BG_DARK);
        }

        rootLayout = new LinearLayout(this);
        rootLayout.setOrientation(LinearLayout.VERTICAL);
        UiHelper.applyRootBackdrop(rootLayout, this);

        LinearLayout topBar = new LinearLayout(this);
        topBar.setOrientation(LinearLayout.HORIZONTAL);
        topBar.setGravity(Gravity.CENTER_VERTICAL);
        UiHelper.applyGlassDock(topBar, this, false);
        topBar.setPadding(UiHelper.dp(this, 10), UiHelper.dp(this, 36),
                UiHelper.dp(this, 16), UiHelper.dp(this, 12));

        TextView backBtn = new TextView(this);
        backBtn.setText("←");
        backBtn.setTextSize(18);
        backBtn.setTypeface(null, Typeface.BOLD);
        backBtn.setTextColor(UiHelper.TEXT_PRIMARY);
        backBtn.setGravity(Gravity.CENTER);
        backBtn.setBackground(UiHelper.borderedRectPx(
                this, UiHelper.BG_ELEVATED, UiHelper.BORDER_SUBTLE, 1, 18));
        backBtn.setElevation(UiHelper.dp(this, 2));
        LinearLayout.LayoutParams bbLp = new LinearLayout.LayoutParams(
                UiHelper.dp(this, 34), UiHelper.dp(this, 34));
        bbLp.rightMargin = UiHelper.dp(this, 10);
        backBtn.setLayoutParams(bbLp);
        backBtn.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                if (currentCategory != CAT_HOME) {
                    openCategory(CAT_HOME);
                } else {
                    finish();
                }
            }
        });
        topBar.addView(backBtn);

        android.widget.ImageView setLogoIv = UiHelper.makeAppLogoView(this, 28);
        LinearLayout.LayoutParams slLp = (LinearLayout.LayoutParams) setLogoIv.getLayoutParams();
        slLp.rightMargin = UiHelper.dp(this, 9);
        setLogoIv.setLayoutParams(slLp);
        topBar.addView(setLogoIv);

        titleTv = new TextView(this);
        titleTv.setText(getCategoryTitle(currentCategory));
        titleTv.setTextSize(18.5f);
        titleTv.setTypeface(null, Typeface.BOLD);
        titleTv.setTextColor(UiHelper.TEXT_PRIMARY);
        topBar.addView(titleTv);

        TextView proTag = new TextView(this);
        proTag.setText("LITE");
        proTag.setTextSize(9.5f);
        proTag.setTypeface(null, Typeface.BOLD);
        proTag.setTextColor(UiHelper.contrastTextOn(UiHelper.blendColor(UiHelper.ACCENT, UiHelper.PURPLE, 0.5f)));
        proTag.setBackground(UiHelper.makeGradientPill(
                this, UiHelper.ACCENT, UiHelper.PURPLE, UiHelper.withAlpha(android.graphics.Color.WHITE, 90), 8));
        proTag.setPadding(UiHelper.dp(this, 6), UiHelper.dp(this, 1), UiHelper.dp(this, 6), UiHelper.dp(this, 1));
        LinearLayout.LayoutParams ptLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        ptLp.leftMargin = UiHelper.dp(this, 7);
        proTag.setLayoutParams(ptLp);
        topBar.addView(proTag);

        rootLayout.addView(topBar);
        rootLayout.addView(UiHelper.makeDivider(this));

        mainScroll = new ScrollView(this);
        mainScroll.setLayoutParams(new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

        contentList = new LinearLayout(this);
        contentList.setOrientation(LinearLayout.VERTICAL);
        int pad = UiHelper.dp(this, 14);
        contentList.setPadding(pad, pad, pad, UiHelper.dp(this, 28));
        mainScroll.addView(contentList);
        rootLayout.addView(mainScroll);

        UiHelper.applySystemBarInsets(rootLayout, topBar, contentList);
        populateSettings();
        setContentView(rootLayout);
        UiHelper.enableFullDisplayWindow(this);
        rootLayout.requestApplyInsets();
    }

    private void addCategoryHubCard(final int catId, String emoji, String title, String summary, String c1, String c2) {
        LinearLayout card = makeRowCard();
        int padV = UiHelper.dp(this, 15);
        int padH = UiHelper.dp(this, 14);
        card.setPadding(padH, padV, padH, padV);

        LinearLayout.LayoutParams bLp = new LinearLayout.LayoutParams(
                UiHelper.dp(this, 42), UiHelper.dp(this, 42));
        bLp.rightMargin = UiHelper.dp(this, 13);
        TextView badge = new TextView(this);
        badge.setText(emoji);
        badge.setTextSize(18);
        badge.setTextColor(android.graphics.Color.WHITE);
        badge.setGravity(Gravity.CENTER);
        badge.setBackground(UiHelper.makeGradientPill(
                this, android.graphics.Color.parseColor(c1), android.graphics.Color.parseColor(c2),
                UiHelper.withAlpha(android.graphics.Color.WHITE, 95), 13));
        badge.setLayoutParams(bLp);
        card.addView(badge);

        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        TextView tTv = new TextView(this);
        tTv.setText(AppLang.tr(this, title));
        tTv.setTextColor(UiHelper.TEXT_PRIMARY);
        tTv.setTextSize(14.5f);
        tTv.setTypeface(null, Typeface.BOLD);
        col.addView(tTv);

        TextView sTv = new TextView(this);
        sTv.setText(AppLang.tr(this, summary));
        sTv.setTextColor(UiHelper.TEXT_SECONDARY);
        sTv.setTextSize(11.5f);
        LinearLayout.LayoutParams sLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        sLp.topMargin = UiHelper.dp(this, 2);
        sTv.setLayoutParams(sLp);
        col.addView(sTv);
        card.addView(col);

        TextView arrow = new TextView(this);
        arrow.setText("›");
        arrow.setTextColor(UiHelper.ACCENT);
        arrow.setTextSize(22);
        arrow.setPadding(UiHelper.dp(this, 8), 0, 0, 0);
        card.addView(arrow);

        card.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { openCategory(catId); }
        });
        contentList.addView(card);
    }

    private void populateSettings() {
        contentList.removeAllViews();
        if (titleTv != null) titleTv.setText(AppLang.tr(this, getCategoryTitle(currentCategory)));

        if (currentCategory == CAT_HOME) {
            final String[] aspectLabels = {"Auto Fit", "Full Screen", "16:9", "4:3", "Crop Fill"};
            int curAspect = Math.max(0, Math.min(aspectLabels.length - 1, settings.getDefaultAspect()));
            String soundSummary = (atmosEngine.isAtmosEnabled()
                    ? atmosEngine.getProfile() + " EQ"
                    : "EQ Off")
                    + " • 5-Band EQ • "
                    + (atmosEngine.getSurroundStrength() > 0 && atmosEngine.isAtmosEnabled() ? "3D Surround ON" : "3D Audio");
            String uiSummary = settings.getTheme() + " • " + SettingsStore.TIMELINE_STYLES[settings.getTimelineStyle()]
                    + " • Visualizer Style " + (settings.getMusicVisStyle() + 1);
            String videoSummary = settings.getRotateMode() + " • " + aspectLabels[curAspect]
                    + " • " + settings.getDefaultSpeed() + "x • Enhance: " + settings.getVideoEnhancePreset();
            String gestSummary = (settings.isSwipeGestures() ? "Side Edges ON" : "Swipe OFF")
                    + " • " + settings.getSeekStepSec() + "s Skip • 2x Hold • Pinch";
            String libSummary = "Stats • Rescan Folders • PIN Vault • "
                    + (settings.isShowShortClips() ? "Shorts Shown" : "Shorts Hidden");
            String storSummary = (settings.isZeroBackgroundBattery() ? "0% Battery Mode ON" : "BG Audio Active")
                    + " • Cache " + formatCacheSize() + " • Delete Manager";
            String updSummary = "Installed v" + UpdateChecker.getInstalledVersionName(this)
                    + " • " + (settings.isAutoUpdateEnabled() ? "Auto Check ON" : "Manual Check") + " • What's New";

            addCategoryHubCard(CAT_SOUND_LAB, "🎚", "EQUALIZER & 3D", soundSummary, "#06B6D4", "#6366F1");
            addCategoryHubCard(CAT_UI_THEMES, "🎨", "UI & THEMES", uiSummary, "#F59E0B", "#EC4899");
            addCategoryHubCard(CAT_VIDEO, "🎬", "VIDEO PLAYBACK", videoSummary, "#0EA5E9", "#3B82F6");
            addCategoryHubCard(CAT_GESTURES, "👆", "GESTURES & CONTROLS", gestSummary, "#8B5CF6", "#D946EF");
            addCategoryHubCard(CAT_LIBRARY, "📚", "LIBRARY", libSummary, "#10B981", "#059669");
            addCategoryHubCard(CAT_STORAGE_BATTERY, "🔋", "STORAGE & BATTERY", storSummary, "#22C55E", "#0D9488");
            addActionRow("🌐 App Language",
                    "Current: " + settings.getAppLanguageLabel(),
                    new Runnable() {
                        @Override public void run() { showAppLanguageDialog(); }
                    });
            addCategoryHubCard(CAT_UPDATES, "🚀", "APP UPDATES (GITHUB)", updSummary, "#38BDF8", "#10B981");

            addFooter();
            return;
        }

        if (currentCategory == CAT_SOUND_LAB) {
            addSectionHeader("Simple Equalizer & 3D Surround");
            addActionRow("🎚 Open 5-Band Equalizer & 3D",
                    "5-Band EQ sliders, presets, Bass Boost & 3D Spatial Surround",
                    new Runnable() {
                        @Override public void run() {
                            DolbyDialogHelper.showDialog(
                                    SettingsActivity.this, atmosEngine, 0, new Runnable() {
                                        @Override public void run() { populateSettings(); }
                                    });
                        }
                    });
            addSwitchRow("Enable Equalizer & 3D Audio",
                    "Apply 5-band Equalizer, Bass Boost, and 3D Surround to playback",
                    atmosEngine.isAtmosEnabled(), new SwitchCb() {
                        @Override public void onToggle(boolean on) {
                            atmosEngine.setAtmosEnabled(on);
                            populateSettings();
                        }
                    });
            addSwitchRow("3D Surround Sound",
                    "Widen stereo soundstage with binaural 3D surround",
                    atmosEngine.getSurroundStrength() > 0, new SwitchCb() {
                        @Override public void onToggle(boolean on) {
                            atmosEngine.setSurroundStrength(on ? 720 : 0);
                        }
                    });
            addSwitchRow("8D Auto-Orbit Panning",
                    "Smoothly pans vocals & music around headphones in 3D space",
                    settings.isSpatial8dEnabled(), new SwitchCb() {
                        @Override public void onToggle(boolean on) {
                            settings.setSpatial8dEnabled(on);
                            MusicPlaybackService svc = MusicPlaybackService.getInstance();
                            if (svc != null) svc.setSpatial8dEnabled(on);
                        }
                    });
            addSwitchRow("Smooth Music Fade & Crossfade",
                    "Gentle acoustic fade-in / transition when tracks start or switch",
                    settings.isSmoothFadeEnabled(), new SwitchCb() {
                        @Override public void onToggle(boolean on) { settings.setSmoothFadeEnabled(on); }
                    });

            addSectionHeader("Audio Playback & Headphones");
            addSwitchRow("Auto-Pause on Bluetooth Disconnect",
                    "Automatically pause music/video if Bluetooth headphones disconnect",
                    settings.isPauseOnBluetoothDisconnect(), new SwitchCb() {
                        @Override public void onToggle(boolean on) { settings.setPauseOnBluetoothDisconnect(on); }
                    });
            addChoiceRow("Preferred Audio Track Language", settings.getPreferredAudioLang(),
                    SettingsStore.AUDIO_LANGS, new ChoiceCb() {
                        @Override public void onPicked(int idx, String val) { settings.setPreferredAudioLang(val); }
                    });
            addSwitchRow("Background Music Playback",
                    "Keep music playing when exiting or minimizing the app (with notification controls)",
                    settings.isBackgroundAudio(), new SwitchCb() {
                        @Override public void onToggle(boolean on) {
                            boolean wasZero = settings.isZeroBackgroundBattery();
                            settings.setBackgroundAudio(on);
                            MusicPlaybackService.syncBackgroundPlaySetting(SettingsActivity.this);
                            if (on && wasZero) {
                                Toast.makeText(SettingsActivity.this,
                                        "Zero Background Battery Saver turned off for background audio",
                                        Toast.LENGTH_SHORT).show();
                                populateSettings();
                            }
                        }
                    });
            addChoiceRow("Repeat Mode", settings.getRepeatMode(), SettingsStore.REPEAT_MODES, new ChoiceCb() {
                @Override public void onPicked(int idx, String val) { settings.setRepeatMode(val); }
            });
            addSwitchRow("Shuffle Queue",
                    "Play music and playlists in shuffled order",
                    settings.isShuffle(), new SwitchCb() {
                        @Override public void onToggle(boolean on) { settings.setShuffle(on); }
                    });
        } else if (currentCategory == CAT_UI_THEMES) {
            addSectionHeader("Language & Appearance");
            addActionRow("🌐 App Language",
                    "Current: " + settings.getAppLanguageLabel(),
                    new Runnable() {
                        @Override public void run() { showAppLanguageDialog(); }
                    });
            addSectionHeader("Themes & Player Appearance");
            addActionRow("🎨 App Theme Studio",
                    "Current: " + settings.getTheme() + " • Visual wireframe theme cards (15 themes)",
                    new Runnable() {
                        @Override public void run() { showThemeStudioDialog(); }
                    });
            addSectionHeader("Bottom Navigation");
            addActionRow("↕ Customize Bottom Navigation",
                    "Move tabs forward or backward and reset to the default order",
                    new Runnable() {
                        @Override public void run() { showBottomNavigationCustomizer(); }
                    });
            addChoiceRow("Player Timeline Slider",
                    SettingsStore.TIMELINE_STYLES[settings.getTimelineStyle()],
                    SettingsStore.TIMELINE_STYLES, new ChoiceCb() {
                        @Override public void onPicked(int idx, String val) { settings.setTimelineStyle(idx); }
                    });
            addSwitchRow("Show Clock & Battery in Player",
                    "Display live time and battery percentage inside fullscreen player",
                    settings.isShowClockBattery(), new SwitchCb() {
                        @Override public void onToggle(boolean on) { settings.setShowClockBattery(on); }
                    });

            addSectionHeader("9-Mode Music Visualizer & Studio Covers");
            addSwitchRow("Music Visualizer Overlay",
                    "Show live animated visualizer effects over album artwork",
                    settings.isMusicVisualizerOverlayEnabled(), new SwitchCb() {
                        @Override public void onToggle(boolean on) { settings.setMusicVisualizerOverlayEnabled(on); }
                    });
            final String[] visModes = {
                    "3D Orbit Stage", "Neon Spectrum Halo", "Pulse Rings", "Vinyl Turntable",
                    "Aurora Mirror Bars", "Galaxy Burst", "Cyber Laser Crown", "Waveform Tunnel",
                    "3D Surround Dome"
            };
            addChoiceRow("Music Visualizer Style",
                    visModes[settings.getMusicVisStyle()],
                    visModes, new ChoiceCb() {
                        @Override public void onPicked(int idx, String val) {
                            settings.setMusicVisStyle(idx);
                            if (idx == 8) settings.setMusicVisualizerOverlayEnabled(true);
                        }
                    });
            final String[] visColors = {
                    "Lite Cyan", "Rainbow Prism", "Sunset Gold", "Emerald Matrix", "Crimson Beat", "Pure Platinum"
            };
            addChoiceRow("Visualizer Color Palette",
                    visColors[settings.getMusicVisColorTheme()],
                    visColors, new ChoiceCb() {
                        @Override public void onPicked(int idx, String val) { settings.setMusicVisColorTheme(idx); }
                    });
            final String[] coverLabels = new String[SettingsStore.STUDIO_COVERS.length];
            for (int i = 0; i < coverLabels.length; i++) {
                coverLabels[i] = "Studio Cover #" + (i + 1) + (i == 0 ? " (Classic Lite)" : "");
            }
            addChoiceRow("Default Studio Fallback Cover",
                    coverLabels[settings.getStudioCoverIndex()],
                    coverLabels, new ChoiceCb() {
                        @Override public void onPicked(int idx, String val) { settings.setStudioCoverIndex(idx); }
                    });
        } else if (currentCategory == CAT_VIDEO) {
            addSectionHeader("Screen & Picture Enhancement");
            addChoiceRow("Auto-Rotation Mode", settings.getRotateMode(), SettingsStore.ROTATE_MODES, new ChoiceCb() {
                @Override public void onPicked(int idx, String val) { settings.setRotateMode(val); }
            });
            addSwitchRow("Rotate Audio Player Screen",
                    "Keep Music Player locked Portrait by default, or allow sensor rotation",
                    settings.isAudioRotateWithSensor(), new SwitchCb() {
                        @Override public void onToggle(boolean on) { settings.setAudioRotateWithSensor(on); }
                    });
            addSwitchRow("Auto-Enable Embedded Subtitles",
                    "Keep subtitles active across videos that contain embedded subtitle tracks",
                    settings.isAutoSubtitleEnabled(), new SwitchCb() {
                        @Override public void onToggle(boolean on) { settings.setAutoSubtitleEnabled(on); }
                    });
            final String[] aspectLabels = {"Auto Fit", "Full Screen (Stretch)", "16:9", "4:3", "Crop Fill"};
            int curAspect = Math.max(0, Math.min(aspectLabels.length - 1, settings.getDefaultAspect()));
            addChoiceRow("Default Aspect Ratio", aspectLabels[curAspect], aspectLabels, new ChoiceCb() {
                @Override public void onPicked(int idx, String val) { settings.setDefaultAspect(idx); }
            });
            addChoiceRow("Video Enhance HD Preset",
                    settings.getVideoEnhancePreset(),
                    SettingsStore.VIDEO_ENHANCE_PRESETS, new ChoiceCb() {
                        @Override public void onPicked(int idx, String val) {
                            settings.setVideoEnhancePreset(val);
                            Toast.makeText(SettingsActivity.this, "Video Preset: " + val, Toast.LENGTH_SHORT).show();
                        }
                    });
            final String[] decoderLabels = {"Auto (Recommended)", "HW (MediaPlayer)", "System Compat", "System Alt"};
            int curDec = Math.max(0, Math.min(decoderLabels.length - 1, settings.getDefaultVideoDecoder()));
            addChoiceRow("Default Video Decoder", decoderLabels[curDec], decoderLabels, new ChoiceCb() {
                @Override public void onPicked(int idx, String val) {
                    settings.setDefaultVideoDecoder(idx);
                    Toast.makeText(SettingsActivity.this, "Default Decoder: " + val, Toast.LENGTH_SHORT).show();
                }
            });

            addSectionHeader("Playback Behavior & Resume");
            final String[] speedLabels = {"0.75x", "1.0x", "1.25x", "1.5x", "2.0x"};
            final float[] speedVals = {0.75f, 1.0f, 1.25f, 1.5f, 2.0f};
            addChoiceRow("Default Playback Speed", settings.getDefaultSpeed() + "x", speedLabels, new ChoiceCb() {
                @Override public void onPicked(int idx, String val) { settings.setDefaultSpeed(speedVals[idx]); }
            });
            addSwitchRow("Resume Playback",
                    "Remember last played timestamp for videos automatically",
                    settings.isResumeEnabled(), new SwitchCb() {
                        @Override public void onToggle(boolean on) { settings.setResumeEnabled(on); }
                    });
            final String[] rewindLabels = {"Exact Position (0 sec)", "Rewind 3 sec", "Rewind 5 sec", "Rewind 8 sec"};
            final int[] rewindVals = {0, 3, 5, 8};
            int curRwIdx = 0;
            for (int i = 0; i < rewindVals.length; i++) {
                if (rewindVals[i] == settings.getAutoRewindOnResumeSec()) { curRwIdx = i; break; }
            }
            addChoiceRow("Smart Rewind on Video Resume",
                    rewindLabels[curRwIdx],
                    rewindLabels, new ChoiceCb() {
                        @Override public void onPicked(int idx, String val) { settings.setAutoRewindOnResumeSec(rewindVals[idx]); }
                    });
            addSwitchRow("Auto-Play Next Video / Song",
                    "Continue automatically to next item in folder or playlist",
                    settings.isAutoPlayNext(), new SwitchCb() {
                        @Override public void onToggle(boolean on) { settings.setAutoPlayNext(on); }
                    });
            addSwitchRow("Auto Pop-up Video (PiP)",
                    "Shrink playing video into a floating pop-up window when switching apps",
                    settings.isPipEnabled(), new SwitchCb() {
                        @Override public void onToggle(boolean on) { settings.setPipEnabled(on); }
                    });
        } else if (currentCategory == CAT_GESTURES) {
            addSectionHeader("Touch & Swipe Gestures");
            addSwitchRow("Swipe Brightness & Volume",
                    "Brightness follows ambient light by default. Swipe the left edge for manual brightness; tap the sun control to resume auto. Swipe right for volume & boost.",
                    settings.isSwipeGestures(), new SwitchCb() {
                        @Override public void onToggle(boolean on) { settings.setSwipeGestures(on); }
                    });
            addSwitchRow("Adaptive Auto-Brightness (Video)",
                    "Auto-adjust video brightness from ambient light when a video starts/plays. Manual swipe pauses it until you resume.",
                    settings.isAutoBrightnessEnabled(), new SwitchCb() {
                        @Override public void onToggle(boolean on) { settings.setAutoBrightnessEnabled(on); }
                    });
            addSwitchRow("Swipe Left/Right in Music",
                    "Swipe horizontally on Music Player screen to switch Next / Previous song",
                    settings.isMusicSwipeTrackEnabled(), new SwitchCb() {
                        @Override public void onToggle(boolean on) { settings.setMusicSwipeTrackEnabled(on); }
                    });
            addSwitchRow("Double-Tap to Seek",
                    "Double-tap left or right side of video to skip backward or forward",
                    settings.isDoubleTapSeek(), new SwitchCb() {
                        @Override public void onToggle(boolean on) { settings.setDoubleTapSeek(on); }
                    });
            addSwitchRow("Long-Press Hold for 2.0x Speed",
                    "Hold finger on playing video to boost playback temporarily to 2.0x",
                    settings.isHold2xSpeedEnabled(), new SwitchCb() {
                        @Override public void onToggle(boolean on) { settings.setHold2xSpeedEnabled(on); }
                    });
            addSwitchRow("Pinch-to-Zoom (1x – 3x)",
                    "Pinch with two fingers inside video player to zoom or fill screen",
                    settings.isPinchZoomEnabled(), new SwitchCb() {
                        @Override public void onToggle(boolean on) { settings.setPinchZoomEnabled(on); }
                    });

            addSectionHeader("Timing & Seek Steps");
            final String[] stepLabels = {"5 seconds", "10 seconds", "15 seconds", "30 seconds"};
            final int[] stepVals = {5, 10, 15, 30};
            addChoiceRow("Seek / Skip Step", settings.getSeekStepSec() + " seconds", stepLabels, new ChoiceCb() {
                @Override public void onPicked(int idx, String val) { settings.setSeekStepSec(stepVals[idx]); }
            });
            final String[] hideLabels = {"2 seconds", "4 seconds", "6 seconds"};
            final int[] hideVals = {2, 4, 6};
            addChoiceRow("Controls Auto-Hide Delay", settings.getControlsHideSec() + " seconds", hideLabels, new ChoiceCb() {
                @Override public void onPicked(int idx, String val) { settings.setControlsHideSec(hideVals[idx]); }
            });
        } else if (currentCategory == CAT_LIBRARY) {
            addSectionHeader("Library Scan & Filters");
            addSwitchRow("Animated Video Thumbnails",
                    "Show top-to-bottom multi-frame thumbnail previews on video cards",
                    settings.isVideoPreviewEnabled(), new SwitchCb() {
                        @Override public void onToggle(boolean on) { settings.setVideoPreviewEnabled(on); }
                    });
            addSwitchRow("Folder 2×2 Thumbnail Collage",
                    "Show up to 4 cached video & album art previews inside folder cards",
                    settings.isFolderCollageEnabled(), new SwitchCb() {
                        @Override public void onToggle(boolean on) { settings.setFolderCollageEnabled(on); }
                    });
            final String[] folderSortLabels = {"Latest", "Name A–Z", "Most Items"};
            addChoiceRow("Default Folder Sort Order",
                    folderSortLabels[settings.getDefaultFolderSort()],
                    folderSortLabels, new ChoiceCb() {
                        @Override public void onPicked(int idx, String val) { settings.setDefaultFolderSort(idx); }
                    });
            addActionRow("🔄 Rescan Phone Folders",
                    "Scan and index newly downloaded videos, movies, and music files",
                    new Runnable() {
                        @Override public void run() {
                            Toast.makeText(SettingsActivity.this, "Scanning storage…", Toast.LENGTH_SHORT).show();
                            MediaRepository.scanCommonFolders(SettingsActivity.this, new Runnable() {
                                @Override public void run() {
                                    MediaRepository.markLibraryDirty();
                                    runOnUiThread(new Runnable() {
                                        @Override public void run() {
                                            Toast.makeText(SettingsActivity.this, "Media library refreshed", Toast.LENGTH_SHORT).show();
                                        }
                                    });
                                }
                            });
                        }
                    });
            if (Build.VERSION.SDK_INT >= 30) {
                boolean allFiles = MediaRepository.hasAllFilesAccess(this);
                addActionRow("🔓 All-Files Access (.rmvb, .rm, .vob)",
                        allFiles ? "Granted — scanning all storage folders for .rmvb & legacy videos"
                                : "Tap to allow full storage scan so .rmvb & legacy formats appear in browser",
                        new Runnable() {
                            @Override public void run() {
                                try {
                                    startActivity(new Intent(android.provider.Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION,
                                            android.net.Uri.parse("package:" + getPackageName())));
                                } catch (Throwable t) {
                                    try {
                                        startActivity(new Intent(android.provider.Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION));
                                    } catch (Throwable ignored) {}
                                }
                            }
                        });
            }
            addActionRow("📊 Library & Audio Overview",
                    "View total Videos, Music, Vault items & Equalizer + 3D status",
                    new Runnable() {
                        @Override public void run() { showLibraryOverviewDialog(); }
                    });
            addSwitchRow("Show Short Clips (< 5 sec)",
                    "Include very short status clips and ringtones inside main library tabs",
                    settings.isShowShortClips(), new SwitchCb() {
                        @Override public void onToggle(boolean on) { settings.setShowShortClips(on); }
                    });
            int exclCount = settings.getExcludedMusicFolders().size();
            addActionRow("🚫 Exclude Music Folders",
                    exclCount == 0
                            ? "Hide unwanted folders (e.g. Call Recordings, WhatsApp Audio) from Music tab"
                            : exclCount + " folder(s) hidden from Music library • Tap to manage",
                    new Runnable() {
                        @Override public void run() { showExcludeMusicFoldersDialog(); }
                    });
            addSwitchRow("Allow Delete Video & Music",
                    "Show Delete option in video, music, and storage manager menus",
                    settings.isAllowMediaDelete(), new SwitchCb() {
                        @Override public void onToggle(boolean on) { settings.setAllowMediaDelete(on); }
                    });
            PrivateVaultStore pv = new PrivateVaultStore(this);
            addActionRow("🔒 Private 4-Digit PIN Vault",
                    (pv.hasPin() ? "PIN Protected" : "No PIN Set") + " (" + pv.getVaultItems().size()
                            + " hidden item(s)) • Open Playlists tab to unlock Vault",
                    new Runnable() {
                        @Override public void run() {
                            Toast.makeText(SettingsActivity.this,
                                    "Open Playlists & Favourites tab → Private Vault", Toast.LENGTH_SHORT).show();
                        }
                    });
        } else if (currentCategory == CAT_STORAGE_BATTERY) {
            addSectionHeader("Power & Battery Protection");
            addSwitchRow("Zero Background Battery Saver",
                    "Stop playback, timers & audio DSP completely in background (0% idle drain)",
                    settings.isZeroBackgroundBattery(), new SwitchCb() {
                        @Override public void onToggle(boolean on) {
                            settings.setZeroBackgroundBattery(on);
                            MusicPlaybackService.syncBackgroundPlaySetting(SettingsActivity.this);
                            if (on) populateSettings();
                        }
                    });
            addSwitchRow("Keep Screen Awake During Music",
                    "Prevent screen timeout while enjoying Music Player Visualizers",
                    settings.isKeepScreenAwakeInMusic(), new SwitchCb() {
                        @Override public void onToggle(boolean on) { settings.setKeepScreenAwakeInMusic(on); }
                    });

            addSectionHeader("Startup & Storage Maintenance");
            final String[] startTabs = {"Recent", "Folders", "Music", "Playlists & Favourites", "Videos"};
            int curStart = Math.max(0, Math.min(startTabs.length - 1, settings.getDefaultStartupTab()));
            addChoiceRow("Default Launch Tab",
                    startTabs[curStart],
                    startTabs, new ChoiceCb() {
                        @Override public void onPicked(int idx, String val) { settings.setDefaultStartupTab(idx); }
                    });
            addActionRow("🗑 Delete Videos or Music",
                    "Browse local videos and music to permanently free up device storage",
                    new Runnable() {
                        @Override public void run() {
                            if (!settings.isAllowMediaDelete()) {
                                Toast.makeText(SettingsActivity.this,
                                        "Enable 'Allow Delete Video & Music' in Library first", Toast.LENGTH_SHORT).show();
                                return;
                            }
                            showDeleteMediaManager();
                        }
                    });
            addActionRow("🧹 Clear App Cache & Temp Thumbnails",
                    "Currently using " + formatCacheSize() + " • Safely clears cached thumbnails & temp files",
                    new Runnable() {
                        @Override public void run() { clearAppCache(); }
                    });
            addActionRow("🕒 Clear Resume History",
                    "Reset saved playback timestamps for all videos",
                    new Runnable() {
                        @Override public void run() {
                            settings.clearSavedPositions();
                            Toast.makeText(SettingsActivity.this, "Resume history cleared", Toast.LENGTH_SHORT).show();
                        }
                    });
        } else if (currentCategory == CAT_UPDATES) {
            addSectionHeader("App Updates (GitHub)");
            addSwitchRow("Auto Update Check (GitHub)",
                    "Quietly check skt019/iPlay-Lite for newer releases",
                    settings.isAutoUpdateEnabled(), new SwitchCb() {
                        @Override public void onToggle(boolean on) {
                            settings.setAutoUpdateEnabled(on);
                            Toast.makeText(SettingsActivity.this,
                                    on ? "Auto Update Enabled" : "Auto Update Turned Off",
                                    Toast.LENGTH_SHORT).show();
                        }
                    });
            addActionRow("⬆ Check for Updates Now",
                    "Installed: v" + UpdateChecker.getInstalledVersionName(this) + " • Checks GitHub latest release",
                    new Runnable() {
                        @Override public void run() { UpdateChecker.checkForUpdates(SettingsActivity.this, true); }
                    });
            addActionRow("✨ What's New in v" + UpdateChecker.getInstalledVersionName(this),
                    "Read release notes & improvements",
                    new Runnable() {
                        @Override public void run() { showWhatsNewDialogInSettings(); }
                    });
        }
    }

    private void addFooter() {
        // Compact small-text Developer & Contact Us footer
        LinearLayout footer = new LinearLayout(this);
        footer.setOrientation(LinearLayout.VERTICAL);
        footer.setGravity(Gravity.CENTER_HORIZONTAL);
        LinearLayout.LayoutParams fLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        fLp.topMargin = UiHelper.dp(this, 18);
        fLp.bottomMargin = UiHelper.dp(this, 8);
        footer.setLayoutParams(fLp);

        LinearLayout devRow = new LinearLayout(this);
        devRow.setOrientation(LinearLayout.HORIZONTAL);
        devRow.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams drLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        drLp.bottomMargin = UiHelper.dp(this, 4);
        devRow.setLayoutParams(drLp);

        android.widget.ImageView footLogoIv = UiHelper.makeAppLogoView(this, 22);
        LinearLayout.LayoutParams flLp = (LinearLayout.LayoutParams) footLogoIv.getLayoutParams();
        flLp.rightMargin = UiHelper.dp(this, 7);
        footLogoIv.setLayoutParams(flLp);
        devRow.addView(footLogoIv);

        TextView devTv = new TextView(this);
        devTv.setTextSize(10.8f);
        devTv.setTypeface(null, Typeface.BOLD);
        devTv.setTextColor(UiHelper.TEXT_SECONDARY);
        UiHelper.applyDarkRainbowDevText(
                devTv,
                "iPlay Lite v" + getAppVersionName() + "  •  Developer: Santosh Thakur",
                "Santosh Thakur");
        devRow.addView(devTv);
        footer.addView(devRow);

        TextView contactTv = new TextView(this);
        contactTv.setText("Contact Us: skt019@gmail.com");
        contactTv.setTextSize(10);
        contactTv.setTextColor(UiHelper.ACCENT);
        contactTv.setGravity(Gravity.CENTER);
        contactTv.setPadding(0, UiHelper.dp(this, 2), 0, UiHelper.dp(this, 4));
        contactTv.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { openContactEmail(); }
        });
        footer.addView(contactTv);
        contentList.addView(footer);
    }

    private String formatCacheSize() {
        long bytes = dirSize(getCacheDir()) + dirSize(getExternalCacheDir());
        if (bytes < 1024) return bytes + " B";
        if (bytes < 1024 * 1024) return (bytes / 1024) + " KB";
        return String.format(java.util.Locale.US, "%.1f MB", bytes / (1024f * 1024f));
    }

    private long dirSize(java.io.File dir) {
        if (dir == null || !dir.exists()) return 0L;
        long sum = 0L;
        java.io.File[] files = dir.listFiles();
        if (files != null) {
            for (java.io.File f : files) {
                sum += f.isDirectory() ? dirSize(f) : f.length();
            }
        }
        return sum;
    }

    private void deleteDirContents(java.io.File dir) {
        if (dir == null || !dir.exists()) return;
        java.io.File[] files = dir.listFiles();
        if (files != null) {
            for (java.io.File f : files) {
                if (f.isDirectory()) deleteDirContents(f);
                f.delete();
            }
        }
    }

    private void clearAppCache() {
        String before = formatCacheSize();
        deleteDirContents(getCacheDir());
        deleteDirContents(getExternalCacheDir());
        populateSettings();
        Toast.makeText(this, "Cleared cache (" + before + ")", Toast.LENGTH_SHORT).show();
    }

    private void showLibraryOverviewDialog() {
        Toast.makeText(this, "Calculating library stats…", Toast.LENGTH_SHORT).show();
        new Thread(new Runnable() {
            @Override public void run() {
                final MediaRepository.LibraryData lib = MediaRepository.loadLibrary(SettingsActivity.this, false);
                final PrivateVaultStore pv = new PrivateVaultStore(SettingsActivity.this);
                long vBytes = 0L, mBytes = 0L;
                for (VideoItem v : lib.allVideos) vBytes += Math.max(0L, v.sizeBytes);
                for (VideoItem m : lib.allMusic) mBytes += Math.max(0L, m.sizeBytes);
                final String msg = "🎬 Videos: " + lib.allVideos.size() + " (" + VideoItem.formatSize(vBytes) + ")\n"
                        + "♫ Music: " + lib.allMusic.size() + " (" + VideoItem.formatSize(mBytes) + ")\n"
                        + "📁 Video Folders: " + lib.folders.size() + "  •  Music Folders: " + lib.musicFolders.size() + "\n"
                        + "🔒 Private Vault: " + pv.getVaultItems().size() + " hidden item(s)\n"
                        + "🎚 Audio: " + atmosEngine.getSystemSpatialStatus() + "\n"
                        + "🛡 Zero Tracking • Zero Ads";
                runOnUiThread(new Runnable() {
                    @Override public void run() {
                        if (isFinishing() || isDestroyed()) return;
                        new AlertDialog.Builder(SettingsActivity.this)
                                .setTitle("📊 iPlay Lite Library & Audio Stats")
                                .setMessage(msg)
                                .setPositiveButton("Close", null)
                                .show();
                    }
                });
            }
        }).start();
    }

    private void showWhatsNewDialogInSettings() {
        StringBuilder sb = new StringBuilder();
        try (java.io.BufferedReader br = new java.io.BufferedReader(
                new java.io.InputStreamReader(getAssets().open("whats_new.txt"), "UTF-8"))) {
            String line;
            while ((line = br.readLine()) != null) {
                if (sb.length() > 0) sb.append("\n");
                sb.append(line);
            }
        } catch (Throwable ignored) {}
        String body = sb.length() > 0 ? sb.toString() : "iPlay Lite — 100% Offline Edition!";
        new AlertDialog.Builder(this)
                .setTitle("✨ What's New • v" + getAppVersionName())
                .setMessage(body)
                .setPositiveButton("OK", null)
                .show();
    }

    private void openContactEmail() {
        try {
            Intent email = new Intent(Intent.ACTION_SENDTO);
            email.setData(Uri.parse("mailto:skt019@gmail.com"));
            email.putExtra(Intent.EXTRA_SUBJECT, "iPlay Feedback");
            startActivity(email);
        } catch (Throwable t) {
            ClipboardManager cm = (ClipboardManager) getSystemService(CLIPBOARD_SERVICE);
            if (cm != null) {
                cm.setPrimaryClip(ClipData.newPlainText("Contact Email", "skt019@gmail.com"));
            }
            Toast.makeText(this, "Contact: skt019@gmail.com (copied)", Toast.LENGTH_LONG).show();
        }
    }

    private void showDeleteMediaManager() {
        Toast.makeText(this, "Loading videos & music…", Toast.LENGTH_SHORT).show();
        new Thread(new Runnable() {
            @Override
            public void run() {
                final MediaRepository.LibraryData lib =
                        MediaRepository.loadLibrary(SettingsActivity.this, true);
                runOnUiThread(new Runnable() {
                    @Override
                    public void run() {
                        if (isFinishing() || isDestroyed()) return;
                        showDeleteMediaDialog(lib);
                    }
                });
            }
        }).start();
    }

    private void showDeleteMediaDialog(final MediaRepository.LibraryData lib) {
        if (isFinishing() || isDestroyed()) return;
        final int[] filterMode = {0}; // 0=All, 1=Videos, 2=Music
        final Set<String> selectedUris = new HashSet<>();
        final AlertDialog[] dlgHolder = new AlertDialog[1];

        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setBackground(UiHelper.borderedRectPx(
                this, UiHelper.BG_CARD, UiHelper.ACCENT_DIM, 1, 14));
        int pad = UiHelper.dp(this, 14);
        box.setPadding(pad, pad, pad, pad);

        TextView title = new TextView(this);
        title.setText("Delete Videos or Music");
        title.setTextColor(UiHelper.TEXT_PRIMARY);
        title.setTextSize(16);
        title.setTypeface(null, Typeface.BOLD);
        box.addView(title);

        final TextView countTv = new TextView(this);
        countTv.setText("0 selected");
        countTv.setTextColor(UiHelper.ACCENT);
        countTv.setTextSize(11);
        LinearLayout.LayoutParams cLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        cLp.bottomMargin = UiHelper.dp(this, 8);
        countTv.setLayoutParams(cLp);
        box.addView(countTv);

        LinearLayout filterRow = new LinearLayout(this);
        filterRow.setOrientation(LinearLayout.HORIZONTAL);
        String[] filterNames = {"All", "Videos", "Music"};
        final TextView[] filterPills = new TextView[3];
        final LinearLayout itemsBox = new LinearLayout(this);
        itemsBox.setOrientation(LinearLayout.VERTICAL);

        final Runnable refreshList = new Runnable() {
            @Override
            public void run() {
                itemsBox.removeAllViews();
                List<VideoItem> list = new ArrayList<>();
                if (filterMode[0] == 0 || filterMode[0] == 1) list.addAll(lib.allVideos);
                if (filterMode[0] == 0 || filterMode[0] == 2) list.addAll(lib.allMusic);

                if (list.isEmpty()) {
                    TextView empty = new TextView(SettingsActivity.this);
                    empty.setText("No files found in this category.");
                    empty.setTextColor(UiHelper.TEXT_SECONDARY);
                    empty.setTextSize(13);
                    empty.setPadding(0, UiHelper.dp(SettingsActivity.this, 20), 0, UiHelper.dp(SettingsActivity.this, 20));
                    empty.setGravity(Gravity.CENTER);
                    itemsBox.addView(empty);
                } else {
                    for (final VideoItem item : list) {
                        LinearLayout row = new LinearLayout(SettingsActivity.this);
                        row.setOrientation(LinearLayout.HORIZONTAL);
                        row.setGravity(Gravity.CENTER_VERTICAL);
                        row.setBackground(UiHelper.borderedRectPx(
                                SettingsActivity.this, UiHelper.BG_ELEVATED, UiHelper.BORDER_SUBTLE, 1, 8));
                        int rp = UiHelper.dp(SettingsActivity.this, 8);
                        row.setPadding(rp, rp, rp, rp);
                        LinearLayout.LayoutParams rLp = new LinearLayout.LayoutParams(
                                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                        rLp.bottomMargin = UiHelper.dp(SettingsActivity.this, 5);
                        row.setLayoutParams(rLp);

                        final CheckBox cb = new CheckBox(SettingsActivity.this);
                        cb.setChecked(selectedUris.contains(item.uriString));
                        cb.setOnCheckedChangeListener(new CompoundButton.OnCheckedChangeListener() {
                            @Override
                            public void onCheckedChanged(CompoundButton buttonView, boolean isChecked) {
                                if (isChecked) selectedUris.add(item.uriString);
                                else selectedUris.remove(item.uriString);
                                countTv.setText(selectedUris.size() + " selected");
                            }
                        });
                        row.addView(cb);

                        LinearLayout info = new LinearLayout(SettingsActivity.this);
                        info.setOrientation(LinearLayout.VERTICAL);
                        info.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

                        TextView nameTv = new TextView(SettingsActivity.this);
                        nameTv.setText(item.title);
                        nameTv.setTextColor(UiHelper.TEXT_PRIMARY);
                        nameTv.setTextSize(13);
                        nameTv.setSingleLine(true);
                        info.addView(nameTv);

                        TextView metaTv = new TextView(SettingsActivity.this);
                        metaTv.setText((item.isAudio ? "MUSIC" : "VIDEO")
                                + " • " + VideoItem.formatDuration(item.durationMs)
                                + " • " + VideoItem.formatSize(item.sizeBytes));
                        metaTv.setTextColor(UiHelper.TEXT_SECONDARY);
                        metaTv.setTextSize(10);
                        info.addView(metaTv);
                        row.addView(info);

                        row.setOnClickListener(new View.OnClickListener() {
                            @Override public void onClick(View v) { cb.toggle(); }
                        });
                        itemsBox.addView(row);
                    }
                }
                countTv.setText(selectedUris.size() + " selected");
            }
        };

        for (int i = 0; i < 3; i++) {
            final int idx = i;
            TextView pill = UiHelper.makePill(this, filterNames[i], i == 0);
            pill.setTextSize(11);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                    0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
            if (i > 0) lp.leftMargin = UiHelper.dp(this, 6);
            pill.setLayoutParams(lp);
            filterPills[i] = pill;
            pill.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    filterMode[0] = idx;
                    for (int j = 0; j < 3; j++) {
                        boolean sel = j == idx;
                        filterPills[j].setTextColor(sel
                                ? (UiHelper.isLightTheme(SettingsActivity.this) ? 0xFFFFFFFF : UiHelper.BG_DARK)
                                : UiHelper.TEXT_SECONDARY);
                        filterPills[j].setBackground(sel
                                ? UiHelper.roundRectPx(SettingsActivity.this, UiHelper.ACCENT, 18)
                                : UiHelper.borderedRectPx(SettingsActivity.this, UiHelper.BG_ELEVATED, UiHelper.BORDER_SUBTLE, 1, 18));
                    }
                    refreshList.run();
                }
            });
            filterRow.addView(pill);
        }
        box.addView(filterRow);

        ScrollView listScroll = new ScrollView(this);
        LinearLayout.LayoutParams lsLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, UiHelper.dp(this, 310));
        lsLp.topMargin = UiHelper.dp(this, 8);
        listScroll.setLayoutParams(lsLp);
        listScroll.addView(itemsBox);
        box.addView(listScroll);

        refreshList.run();

        LinearLayout btnRow = new LinearLayout(this);
        btnRow.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams brLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        brLp.topMargin = UiHelper.dp(this, 10);
        btnRow.setLayoutParams(brLp);

        Button cancelBtn = new Button(this);
        cancelBtn.setText("Close");
        cancelBtn.setAllCaps(false);
        cancelBtn.setTextSize(12);
        cancelBtn.setTextColor(UiHelper.TEXT_PRIMARY);
        cancelBtn.setBackground(UiHelper.borderedRectPx(
                this, UiHelper.BG_ELEVATED, UiHelper.BORDER_SUBTLE, 1, 10));
        cancelBtn.setLayoutParams(new LinearLayout.LayoutParams(0, UiHelper.dp(this, 40), 1f));
        cancelBtn.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { if (dlgHolder[0] != null) dlgHolder[0].dismiss(); }
        });
        btnRow.addView(cancelBtn);

        Button delBtn = new Button(this);
        delBtn.setText("Delete Selected");
        delBtn.setAllCaps(false);
        delBtn.setTextSize(12);
        delBtn.setTextColor(0xFFFFFFFF);
        delBtn.setBackground(UiHelper.roundRectPx(this, 0xFFDC2626, 10));
        LinearLayout.LayoutParams dbLp = new LinearLayout.LayoutParams(0, UiHelper.dp(this, 40), 1.4f);
        dbLp.leftMargin = UiHelper.dp(this, 8);
        delBtn.setLayoutParams(dbLp);
        delBtn.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                if (selectedUris.isEmpty()) {
                    Toast.makeText(SettingsActivity.this, "Select at least one file", Toast.LENGTH_SHORT).show();
                    return;
                }
                final List<VideoItem> targets = new ArrayList<>();
                for (String u : selectedUris) {
                    VideoItem vi = lib.byUri.get(u);
                    if (vi == null) {
                        for (VideoItem x : lib.allVideos) if (u.equals(x.uriString)) { vi = x; break; }
                    }
                    if (vi == null) {
                        for (VideoItem x : lib.allMusic) if (u.equals(x.uriString)) { vi = x; break; }
                    }
                    if (vi != null) targets.add(vi);
                }
                if (targets.isEmpty()) return;

                new AlertDialog.Builder(SettingsActivity.this)
                        .setTitle("Confirm Delete")
                        .setMessage("Delete " + targets.size() + " selected file(s) from device?")
                        .setPositiveButton("Delete", new DialogInterface.OnClickListener() {
                            @Override
                            public void onClick(DialogInterface dialog, int which) {
                                pendingDeleteItems.clear();
                                pendingDeleteItems.addAll(targets);
                                pendingDeleteUiRefresh = new Runnable() {
                                    @Override
                                    public void run() {
                                        for (VideoItem gone : targets) {
                                            lib.allVideos.remove(gone);
                                            lib.allMusic.remove(gone);
                                            lib.recentVideos.remove(gone);
                                            lib.recentMusic.remove(gone);
                                            lib.byUri.remove(gone.uriString);
                                            selectedUris.remove(gone.uriString);
                                        }
                                        refreshList.run();
                                    }
                                };
                                MediaRepository.requestDeleteMedia(
                                        SettingsActivity.this, targets, REQ_DELETE_MEDIA,
                                        new MediaRepository.DeleteCallback() {
                                            @Override
                                            public void onComplete(int deletedCount) {
                                                Toast.makeText(SettingsActivity.this,
                                                        deletedCount > 0 ? "Deleted " + deletedCount + " file(s)" : "Could not delete file(s)",
                                                        Toast.LENGTH_SHORT).show();
                                                if (deletedCount > 0 && pendingDeleteUiRefresh != null) {
                                                    pendingDeleteUiRefresh.run();
                                                }
                                                pendingDeleteItems.clear();
                                            }
                                        });
                            }
                        })
                        .setNegativeButton("Cancel", null)
                        .show();
            }
        });
        btnRow.addView(delBtn);
        box.addView(btnRow);

        AlertDialog dlg = new AlertDialog.Builder(this).setView(box).create();
        dlgHolder[0] = dlg;
        dlg.show();
        if (dlg.getWindow() != null) {
            dlg.getWindow().setBackgroundDrawableResource(android.R.color.transparent);
        }
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode == REQ_DELETE_MEDIA) {
            if (resultCode == RESULT_OK) {
                MediaRepository.purgeItemsFromPlaylists(this, pendingDeleteItems);
                int cnt = pendingDeleteItems.size();
                if (pendingDeleteUiRefresh != null) pendingDeleteUiRefresh.run();
                Toast.makeText(this, "Deleted " + Math.max(1, cnt) + " file(s)", Toast.LENGTH_SHORT).show();
            }
            pendingDeleteItems.clear();
        }
    }

    private void showThemeStudioDialog() {
        UiHelper.showThemeWireframeDialog(this, settings, new Runnable() {
            @Override public void run() { buildUi(); }
        });
    }

    private void addSectionHeader(String title) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.topMargin = UiHelper.dp(this, 16);
        lp.bottomMargin = UiHelper.dp(this, 7);
        row.setLayoutParams(lp);

        View bar = new View(this);
        bar.setBackground(UiHelper.makeGradientPill(
                this, UiHelper.ACCENT, UiHelper.PURPLE, android.graphics.Color.TRANSPARENT, 4));
        LinearLayout.LayoutParams bLp = new LinearLayout.LayoutParams(
                UiHelper.dp(this, 4), UiHelper.dp(this, 14));
        bLp.rightMargin = UiHelper.dp(this, 8);
        bar.setLayoutParams(bLp);
        row.addView(bar);

        TextView tv = new TextView(this);
        tv.setText(AppLang.tr(this, title).toUpperCase());
        tv.setTextSize(11);
        tv.setTypeface(null, Typeface.BOLD);
        tv.setTextColor(UiHelper.ACCENT);
        row.addView(tv);
        contentList.addView(row);
    }

    private LinearLayout makeRowCard() {
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.HORIZONTAL);
        card.setGravity(Gravity.CENTER_VERTICAL);
        card.setBackground(UiHelper.borderedRectPx(
                this, UiHelper.BG_CARD, UiHelper.BORDER_SUBTLE, 1, 14));
        card.setElevation(UiHelper.dp(this, 2));
        int pad = UiHelper.dp(this, 14);
        card.setPadding(pad, pad, pad, pad);
        card.setFocusable(true);
        card.setClickable(true);
        card.setDescendantFocusability(ViewGroup.FOCUS_BLOCK_DESCENDANTS);
        card.setOnFocusChangeListener(new View.OnFocusChangeListener() {
            @Override public void onFocusChange(View v, boolean hasFocus) {
                v.setBackground(UiHelper.borderedRectPx(
                        SettingsActivity.this,
                        hasFocus ? UiHelper.blendColor(UiHelper.BG_CARD, UiHelper.ACCENT, 0.14f) : UiHelper.BG_CARD,
                        hasFocus ? UiHelper.ACCENT : UiHelper.BORDER_SUBTLE,
                        hasFocus ? 2 : 1, 14));
                v.setScaleX(hasFocus ? 1.015f : 1.0f);
                v.setScaleY(hasFocus ? 1.015f : 1.0f);
            }
        });
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.bottomMargin = UiHelper.dp(this, 7);
        card.setLayoutParams(lp);
        return card;
    }

    private interface SwitchCb { void onToggle(boolean on); }
    private interface ChoiceCb { void onPicked(int idx, String val); }

    private void addRowColorBadge(LinearLayout card, String title) {
        String lo = title != null ? title.toLowerCase() : "";
        String sym = null;
        String c1 = "#38BDF8", c2 = "#2563EB";
        if (lo.contains("language")) { sym = "🌐"; c1 = "#0EA5E9"; c2 = "#10B981"; }
        else if (lo.contains("music shar")) { sym = "🎧"; c1 = "#EC4899"; c2 = "#8B5CF6"; }
        else if (lo.contains("amoled") || lo.contains("dark black")) { sym = "🌑"; c1 = "#1E293B"; c2 = "#09090B"; }
        else if (lo.contains("theme")) { sym = "🎨"; c1 = "#F59E0B"; c2 = "#EC4899"; }
        else if (lo.contains("clock") || lo.contains("battery")) { sym = "🕒"; c1 = "#06B6D4"; c2 = "#3B82F6"; }
        else if (lo.contains("rotat") || lo.contains("aspect") || lo.contains("pip") || lo.contains("speed")) { sym = "🎬"; c1 = "#0EA5E9"; c2 = "#6366F1"; }
        else if (lo.contains("resume") || lo.contains("auto-play")) { sym = "▶"; c1 = "#10B981"; c2 = "#059669"; }
        else if (lo.contains("equalizer") || lo.contains("sound lab") || lo.contains("spatial") || lo.contains("3d") || lo.contains("8d")) { sym = "🎚"; c1 = "#8B5CF6"; c2 = "#06B6D4"; }
        else if (lo.contains("bluetooth") || lo.contains("background") || lo.contains("repeat") || lo.contains("audio")) { sym = "♫"; c1 = "#D946EF"; c2 = "#6366F1"; }
        else if (lo.contains("private") || lo.contains("pin")) { sym = "🔒"; c1 = "#7C3AED"; c2 = "#4F46E5"; }
        else if (lo.contains("what's new") || lo.contains("github")) { sym = "✨"; c1 = "#10B981"; c2 = "#0EA5E9"; }
        else if (lo.contains("delete")) { sym = "🗑"; c1 = "#EF4444"; c2 = "#DC2626"; }
        else if (lo.contains("zero")) { sym = "🔋"; c1 = "#22C55E"; c2 = "#0D9488"; }
        else if (lo.contains("short") || lo.contains("subtitle")) { sym = "💬"; c1 = "#FBBF24"; c2 = "#EA580C"; }

        LinearLayout.LayoutParams bLp = new LinearLayout.LayoutParams(
                UiHelper.dp(this, 36), UiHelper.dp(this, 36));
        bLp.rightMargin = UiHelper.dp(this, 12);
        android.graphics.drawable.Drawable bg = UiHelper.makeGradientPill(
                this,
                android.graphics.Color.parseColor(c1),
                android.graphics.Color.parseColor(c2),
                UiHelper.withAlpha(android.graphics.Color.WHITE, 95), 11);

        if (sym == null) {
            android.widget.ImageView gearIv = new android.widget.ImageView(this);
            gearIv.setScaleType(android.widget.ImageView.ScaleType.CENTER);
            gearIv.setImageDrawable(UiHelper.makeSettingsGearDrawable(this, 19, android.graphics.Color.WHITE));
            gearIv.setBackground(bg);
            gearIv.setLayoutParams(bLp);
            card.addView(gearIv);
            return;
        }

        TextView badge = new TextView(this);
        badge.setText(sym);
        badge.setTextSize(15);
        badge.setTextColor(android.graphics.Color.WHITE);
        badge.setGravity(Gravity.CENTER);
        badge.setBackground(bg);
        badge.setLayoutParams(bLp);
        card.addView(badge);
    }

    private void addSwitchRow(String title, String sub, boolean checked, final SwitchCb cb) {
        LinearLayout card = makeRowCard();
        addRowColorBadge(card, title);
        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        TextView tTv = new TextView(this);
        tTv.setText(AppLang.tr(this, title));
        tTv.setTextColor(UiHelper.TEXT_PRIMARY);
        tTv.setTextSize(14);
        tTv.setTypeface(null, Typeface.BOLD);
        col.addView(tTv);

        TextView sTv = new TextView(this);
        sTv.setText(AppLang.tr(this, sub));
        sTv.setTextColor(UiHelper.TEXT_SECONDARY);
        sTv.setTextSize(12);
        col.addView(sTv);
        card.addView(col);

        final Switch sw = new Switch(this);
        sw.setFocusable(false);
        sw.setFocusableInTouchMode(false);
        sw.setClickable(false);
        sw.setChecked(checked);
        UiHelper.styleHighContrastSwitch(sw, this);
        sw.setOnCheckedChangeListener(new CompoundButton.OnCheckedChangeListener() {
            @Override public void onCheckedChanged(CompoundButton buttonView, boolean isChecked) {
                cb.onToggle(isChecked);
            }
        });
        card.addView(sw);
        card.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { sw.toggle(); }
        });
        contentList.addView(card);
    }

    private void addChoiceRow(final String title, String currentVal, final String[] options, final ChoiceCb cb) {
        LinearLayout card = makeRowCard();
        addRowColorBadge(card, title);
        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        TextView tTv = new TextView(this);
        tTv.setText(AppLang.tr(this, title));
        tTv.setTextColor(UiHelper.TEXT_PRIMARY);
        tTv.setTextSize(14);
        tTv.setTypeface(null, Typeface.BOLD);
        col.addView(tTv);

        final TextView vTv = new TextView(this);
        vTv.setText(AppLang.tr(this, currentVal));
        vTv.setTextColor(UiHelper.ACCENT);
        vTv.setTextSize(12);
        col.addView(vTv);
        card.addView(col);

        TextView arrow = new TextView(this);
        arrow.setText("›");
        arrow.setTextColor(UiHelper.TEXT_SECONDARY);
        arrow.setTextSize(20);
        card.addView(arrow);

        card.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                new AlertDialog.Builder(SettingsActivity.this)
                        .setTitle(AppLang.tr(SettingsActivity.this, title))
                        .setItems(options, new DialogInterface.OnClickListener() {
                            @Override
                            public void onClick(DialogInterface dialog, int which) {
                                vTv.setText(options[which]);
                                cb.onPicked(which, options[which]);
                            }
                        })
                        .show();
            }
        });
        contentList.addView(card);
    }

    private void showAppLanguageDialog() {
        final String cur = settings.getAppLanguage();
        final String[] display = new String[SettingsStore.LANG_LABELS.length];
        for (int i = 0; i < SettingsStore.LANG_CODES.length; i++) {
            boolean sel = SettingsStore.LANG_CODES[i].equals(cur);
            display[i] = SettingsStore.LANG_LABELS[i] + (sel ? "  ✓" : "");
        }
        new AlertDialog.Builder(this)
                .setTitle(AppLang.tr(this, "App Language"))
                .setItems(display, new DialogInterface.OnClickListener() {
                    @Override public void onClick(DialogInterface dialog, int which) {
                        String code = SettingsStore.LANG_CODES[which];
                        settings.setAppLanguage(code);
                        AppLang.applyLocale(SettingsActivity.this);
                        Toast.makeText(SettingsActivity.this,
                                AppLang.tr(SettingsActivity.this, "Language updated")
                                        + " • " + SettingsStore.LANG_LABELS[which],
                                Toast.LENGTH_SHORT).show();
                        populateSettings();
                    }
                })
                .show();
    }

    private void addActionRow(String title, String sub, final Runnable action) {
        LinearLayout card = makeRowCard();
        addRowColorBadge(card, title);
        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        TextView tTv = new TextView(this);
        tTv.setText(AppLang.tr(this, title));
        tTv.setTextColor(UiHelper.TEXT_PRIMARY);
        tTv.setTextSize(14);
        tTv.setTypeface(null, Typeface.BOLD);
        col.addView(tTv);

        TextView sTv = new TextView(this);
        sTv.setText(AppLang.tr(this, sub));
        sTv.setTextColor(UiHelper.TEXT_SECONDARY);
        sTv.setTextSize(12);
        col.addView(sTv);
        card.addView(col);

        TextView arrow = new TextView(this);
        arrow.setText("›");
        arrow.setTextColor(UiHelper.ACCENT);
        arrow.setTextSize(20);
        card.addView(arrow);

        card.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { action.run(); }
        });
        contentList.addView(card);
    }

    private void showBottomNavigationCustomizer() {
        final java.util.List<String> order = new java.util.ArrayList<>(settings.getBottomNavOrder());
        final AlertDialog[] dlgRef = new AlertDialog[1];
        final Runnable[] rebuildRef = new Runnable[1];

        rebuildRef[0] = new Runnable() {
            @Override public void run() {
                ScrollView scroll = new ScrollView(SettingsActivity.this);
                LinearLayout root = new LinearLayout(SettingsActivity.this);
                root.setOrientation(LinearLayout.VERTICAL);
                int pad = UiHelper.dp(SettingsActivity.this, 12);
                root.setPadding(pad, UiHelper.dp(SettingsActivity.this, 8), pad, UiHelper.dp(SettingsActivity.this, 8));
                scroll.addView(root);

                for (int i = 0; i < order.size(); i++) {
                    final int idx = i;
                    final String label = order.get(i);
                    LinearLayout row = makeRowCard();
                    TextView name = new TextView(SettingsActivity.this);
                    name.setText((idx + 1) + ". " + label);
                    name.setTextColor(UiHelper.TEXT_PRIMARY);
                    name.setTextSize(13);
                    name.setTypeface(null, Typeface.BOLD);
                    name.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
                    row.removeAllViews();
                    row.addView(name);

                    TextView up = UiHelper.makePill(SettingsActivity.this, "↑", idx > 0);
                    up.setClickable(idx > 0);
                    up.setAlpha(idx > 0 ? 1f : 0.35f);
                    up.setOnClickListener(new View.OnClickListener() {
                        @Override public void onClick(View v) {
                            if (idx <= 0) return;
                            java.util.Collections.swap(order, idx, idx - 1);
                            settings.setBottomNavOrder(order);
                            dlgRef[0].dismiss();
                            showBottomNavigationCustomizerAfterChange(order);
                        }
                    });
                    LinearLayout.LayoutParams upLp = new LinearLayout.LayoutParams(
                            UiHelper.dp(SettingsActivity.this, 44), UiHelper.dp(SettingsActivity.this, 38));
                    upLp.leftMargin = UiHelper.dp(SettingsActivity.this, 6);
                    up.setLayoutParams(upLp);
                    row.addView(up);

                    TextView down = UiHelper.makePill(SettingsActivity.this, "↓", idx < order.size() - 1);
                    down.setClickable(idx < order.size() - 1);
                    down.setAlpha(idx < order.size() - 1 ? 1f : 0.35f);
                    down.setOnClickListener(new View.OnClickListener() {
                        @Override public void onClick(View v) {
                            if (idx >= order.size() - 1) return;
                            java.util.Collections.swap(order, idx, idx + 1);
                            settings.setBottomNavOrder(order);
                            dlgRef[0].dismiss();
                            showBottomNavigationCustomizerAfterChange(order);
                        }
                    });
                    LinearLayout.LayoutParams downLp = new LinearLayout.LayoutParams(
                            UiHelper.dp(SettingsActivity.this, 44), UiHelper.dp(SettingsActivity.this, 38));
                    downLp.leftMargin = UiHelper.dp(SettingsActivity.this, 6);
                    down.setLayoutParams(downLp);
                    row.addView(down);
                    root.addView(row);
                }

                TextView reset = UiHelper.makePill(SettingsActivity.this, "Reset Default Order", false);
                reset.setGravity(Gravity.CENTER);
                reset.setOnClickListener(new View.OnClickListener() {
                    @Override public void onClick(View v) {
                        settings.resetBottomNav();
                        dlgRef[0].dismiss();
                        populateSettings();
                        Toast.makeText(SettingsActivity.this,
                                "Bottom navigation reset", Toast.LENGTH_SHORT).show();
                    }
                });
                LinearLayout.LayoutParams resetLp = new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                resetLp.topMargin = UiHelper.dp(SettingsActivity.this, 10);
                reset.setLayoutParams(resetLp);
                root.addView(reset);

                dlgRef[0] = new AlertDialog.Builder(SettingsActivity.this,
                        AlertDialog.THEME_DEVICE_DEFAULT_DARK)
                        .setTitle("Customize Bottom Navigation")
                        .setView(scroll)
                        .setNegativeButton("Close", null)
                        .create();
                dlgRef[0].show();
                if (dlgRef[0].getWindow() != null) {
                    dlgRef[0].getWindow().setBackgroundDrawable(new android.graphics.drawable.ColorDrawable(
                            android.graphics.Color.TRANSPARENT));
                }
            }
        };
        rebuildRef[0].run();
    }

    private void showBottomNavigationCustomizerAfterChange(java.util.List<String> order) {
        settings.setBottomNavOrder(order);
        showBottomNavigationCustomizer();
    }

    private void showExcludeMusicFoldersDialog() {
        Toast.makeText(this, "Loading music folders…", Toast.LENGTH_SHORT).show();
        new Thread(new Runnable() {
            @Override public void run() {
                final MediaRepository.LibraryData data = MediaRepository.loadLibrary(
                        SettingsActivity.this, settings.isShowShortClips());
                runOnUiThread(new Runnable() {
                    @Override public void run() {
                        if (isFinishing() || isDestroyed()) return;
                        final java.util.List<FolderItem> folders = data.allMusicFoldersUnfiltered;
                        if (folders == null || folders.isEmpty()) {
                            Toast.makeText(SettingsActivity.this, "No music folders found", Toast.LENGTH_SHORT).show();
                            return;
                        }
                        java.util.Set<String> excludedSet = new java.util.HashSet<String>();
                        for (String s : settings.getExcludedMusicFolders()) {
                            if (s != null) excludedSet.add(s.toLowerCase(java.util.Locale.US));
                        }
                        final String[] labels = new String[folders.size()];
                        final String[] keys = new String[folders.size()];
                        final boolean[] checked = new boolean[folders.size()];
                        for (int i = 0; i < folders.size(); i++) {
                            FolderItem f = folders.get(i);
                            String key = (f.path != null && !f.path.isEmpty()) ? f.path : f.name;
                            keys[i] = key;
                            labels[i] = f.name + " (" + f.videos.size() + " tracks)"
                                    + (f.path != null && !f.path.isEmpty() ? "\n" + f.path : "");
                            checked[i] = (f.path != null && excludedSet.contains(f.path.toLowerCase(java.util.Locale.US)))
                                    || (f.name != null && excludedSet.contains(f.name.toLowerCase(java.util.Locale.US)));
                        }
                        new AlertDialog.Builder(SettingsActivity.this, AlertDialog.THEME_DEVICE_DEFAULT_DARK)
                                .setTitle("Exclude Music Folders")
                                .setMultiChoiceItems(labels, checked, new DialogInterface.OnMultiChoiceClickListener() {
                                    @Override public void onClick(DialogInterface dialog, int which, boolean isChecked) {
                                        checked[which] = isChecked;
                                    }
                                })
                                .setPositiveButton("Save", new DialogInterface.OnClickListener() {
                                    @Override public void onClick(DialogInterface dialog, int which) {
                                        java.util.List<String> out = new java.util.ArrayList<String>();
                                        for (int i = 0; i < keys.length; i++) {
                                            if (checked[i] && keys[i] != null && !keys[i].trim().isEmpty()) {
                                                out.add(keys[i]);
                                            }
                                        }
                                        settings.setExcludedMusicFolders(out);
                                        MediaRepository.markLibraryDirty();
                                        populateSettings();
                                        Toast.makeText(SettingsActivity.this,
                                                out.isEmpty() ? "All music folders visible"
                                                        : out.size() + " folder(s) excluded from Music",
                                                Toast.LENGTH_SHORT).show();
                                    }
                                })
                                .setNegativeButton("Cancel", null)
                                .show();
                    }
                });
            }
        }).start();
    }
}
