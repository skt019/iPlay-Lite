package com.buddyapps.iplaylite;

import android.Manifest;
import android.animation.Animator;
import android.animation.AnimatorListenerAdapter;
import android.animation.AnimatorSet;
import android.animation.ObjectAnimator;
import android.app.Activity;
import android.app.AlertDialog;
import android.content.DialogInterface;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.Typeface;
import android.graphics.drawable.ColorDrawable;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.Editable;
import android.text.InputFilter;
import android.text.InputType;
import android.text.TextUtils;
import android.text.TextWatcher;
import android.view.Gravity;
import android.view.HapticFeedbackConstants;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.ScaleGestureDetector;
import android.view.View;
import android.view.ViewGroup;
import android.view.animation.AccelerateDecelerateInterpolator;
import android.view.animation.DecelerateInterpolator;
import android.view.animation.OvershootInterpolator;
import android.widget.AbsListView;
import android.widget.AdapterView;
import android.widget.BaseAdapter;
import android.widget.Button;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.PopupWindow;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;
import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * iPlay Library Hub:
 * - Recent (All Recent, Downloads, 7 Days, Today)
 * - Folders (All video folders on phone)
 * - Music (All songs/audio on phone, recent audio downloads, audio folders)
 * - Playlists (Supports both videos & music)
 * - All Videos
 * - Top bar 3-dot menu with Settings (⚙), Dolby Atmos Studio, Theme, Rescan
 */
public class MainActivity extends Activity {
    private static final int REQ_MEDIA_PERM = 2001;
    private static final int REQ_DELETE_MEDIA = 2002;
    private static final int REQ_HIDE_TO_PRIVATE = 2003;
    private static final int REQ_PICK_VIDEO_FILE = 2004;
    private static final int REQ_PICK_SAF_FOLDER = 2005;
    private static final int REQ_VOICE_CONTROL = 2006;

    private static final int TAB_RECENT = 0;
    private static final int TAB_FOLDERS = 1;
    private static final int TAB_MUSIC = 2;
    private static final int TAB_PLAYLISTS = 3;
    private static final int TAB_ALL = 5;

    private static final int RECENT_ALL = 0;
    private static final int RECENT_DOWNLOADS = 1;
    private static final int RECENT_7D = 2;
    private static final int RECENT_TODAY = 3;

    private static final int MUSIC_ALL = 0;
    private static final int MUSIC_ARTISTS = 1;
    private static final int MUSIC_ALBUMS = 2;
    private static final int MUSIC_RECENT = 3;
    private static final int MUSIC_DOWNLOADS = 4;
    private static final int MUSIC_FOLDERS = 5;
    private static final int MUSIC_FAVS = 6;

    private static final int FOLDER_SORT_RECENT = 0;
    private static final int FOLDER_SORT_NAME = 1;
    private static final int FOLDER_SORT_COUNT = 2;

    private static final int VIDEO_SORT_NEWEST = 0;
    private static final int VIDEO_SORT_NAME = 1;
    private static final int VIDEO_SORT_SIZE = 2;
    private static final int VIDEO_SORT_DURATION = 3;

    private static final int FAV_FILTER_VIDEO = 0;
    private static final int FAV_FILTER_MUSIC = 1;

    private DolbyAudioEngine atmosEngine;
    private PlaylistStore playlistStore;
    private PrivateVaultStore privateVault;
    private SettingsStore settings;
    private final Runnable throttledMetaRefreshRunnable = new Runnable() {
        private boolean scheduled = false;
        @Override public void run() {
            if (scheduled) return;
            scheduled = true;
            mainHandler.postDelayed(new Runnable() {
                @Override public void run() {
                    scheduled = false;
                    if (!isFinishing() && !isDestroyed() && listAdapter != null) {
                        listAdapter.notifyDataSetChanged();
                    }
                }
            }, 280L);
        }
    };
    private final List<Integer> tabHistory = new ArrayList<>();
    private long lastBackExitTapMs = 0L;
    private MediaRepository.LibraryData library = new MediaRepository.LibraryData();

    private final ExecutorService bgExecutor = Executors.newSingleThreadExecutor();
    private final Handler mainHandler = new Handler(Looper.getMainLooper());

    private int activeTab = TAB_RECENT;
    private int recentFilter = RECENT_ALL;
    private int musicFilter = MUSIC_ALL;
    private int folderSort = FOLDER_SORT_RECENT;
    private int allSort = VIDEO_SORT_NEWEST;
    private int favFilter = FAV_FILTER_VIDEO;

    private FolderItem openedFolder = null;
    private FolderItem rootFolderNode = null;
    private FolderItem currentTreeFolder = null;
    private int folderMediaFilter = 0;
    private FolderItem openedMusicFolder = null;
    private PlaylistStore.Playlist openedPlaylist = null;
    private boolean privateUnlocked = false;
    private final List<VideoItem> pendingDeleteItems = new ArrayList<>();
    private boolean multiSelectMode = false;
    private final java.util.LinkedHashSet<String> selectedDeleteUris = new java.util.LinkedHashSet<>();
    private LinearLayout multiSelectBar;
    private TextView multiSelectCountTv;
    private TextView multiSelectAllBtn;
    private TextView multiSelectDeleteBtn;
    private final List<VideoItem> pendingPrivateSrcs = new ArrayList<>();
    private final List<VideoItem> pendingPrivateVaultCopies = new ArrayList<>();
    private String searchQuery = "";
    private String appliedTheme = "";
    private String appliedLang = "";
    private boolean hasLoadedLibrary = false;
    private boolean lastAllFilesGranted = false;
    private boolean welcomeShownThisLaunch = false;
    private boolean welcomeFinished = false;

    private FrameLayout activityContainer;
    private FrameLayout welcomeOverlay;
    private LinearLayout rootLayout;
    private TextView subtitleTv;
    private TextView atmosPillTv;
    private EditText searchEt;
    private TextView clearSearchTv;
    private TextView viewModeBtn;
    private TextView zoomHudTv;
    private FrameLayout contentFrame;
    private LinearLayout searchControlRow;
    private LinearLayout subHeaderBox;
    private ListView listView;
    private ScaleGestureDetector scaleDetector;
    private float pinchAccumScale = 1.0f;
    private final Runnable hideZoomHudRunnable = new Runnable() {
        @Override public void run() {
            if (zoomHudTv != null) {
                zoomHudTv.animate().alpha(0f).setDuration(220).withEndAction(new Runnable() {
                    @Override public void run() {
                        if (zoomHudTv != null) zoomHudTv.setVisibility(View.GONE);
                    }
                }).start();
            }
        }
    };
    private LinearLayout permissionBox;
    private TextView emptyTv;
    private LinearLayout miniPlayerBar;
    private ImageView miniArtIv;
    private TextView miniTitleTv;
    private TextView miniSubTv;
    private TextView miniPlayPauseBtn;
    private final LinearLayout[] navTabs = new LinearLayout[7];
    private final Nav3dIconView[] navIcons = new Nav3dIconView[7];
    private final TextView[] navLabels = new TextView[7];
    private LinearLayout navBar;
    private final List<Integer> visibleNavTabs = new ArrayList<>();
    private String bottomNavSignature = "";

    private static final int GRID_MEDIA = 0;
    private static final int GRID_FOLDER = 1;
    private static final int GRID_PLAYLIST = 2;

    private static class GridRow {
        final int type;
        final int cols;
        final List<Object> items = new ArrayList<>();
        final List<Integer> mediaIndices = new ArrayList<>();

        GridRow(int type, int cols) {
            this.type = type;
            this.cols = cols;
        }
    }

    private final List<Object> displayRows = new ArrayList<>();
    private final List<VideoItem> cachedMediaList = new ArrayList<>();
    private final java.util.HashMap<String, Integer> playlistCountCache = new java.util.HashMap<>();
    private LibraryAdapter listAdapter;
    private final Runnable searchDebounceRunnable = new Runnable() {
        @Override public void run() {
            rebuildVisibleRows();
        }
    };
    private final Runnable miniBarUpdateRunnable = new Runnable() {
        @Override public void run() { updateMiniPlayerBar(); }
    };

    // ---- Multi-frame animated video thumbnails (top-to-bottom sequential scheduler) ----
    private final List<MediaHolder> previewCandidates = new ArrayList<>();
    private MediaHolder previewActiveHolder;
    private android.widget.TextView previewBadgeTv;
    private android.graphics.Bitmap[] previewActiveFrames;
    private int previewCandidateIdx = 0;
    private int previewFrameIdx = 0;
    private int previewToken = 0;
    private final Runnable startVideoPreviewRunnable = new Runnable() {
        @Override public void run() { startVideoPreviewForVisibleCard(); }
    };
    private final Runnable previewTickRunnable = new Runnable() {
        @Override public void run() { advanceMultiFramePreview(); }
    };

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        atmosEngine = new DolbyAudioEngine(this);
        playlistStore = new PlaylistStore(this);
        privateVault = new PrivateVaultStore(this);
        settings = new SettingsStore(this);
        folderMediaFilter = settings.getFolderMediaFilter();
        folderSort = settings.getDefaultFolderSort();
        allSort = settings.getDefaultAllVideoSort();
        activeTab = settings.getDefaultStartupTab();
        refreshVisibleNavTabs();
        if (!visibleNavTabs.contains(activeTab)) activeTab = visibleNavTabs.isEmpty() ? TAB_RECENT : visibleNavTabs.get(0);
        appliedTheme = settings.getTheme();
        appliedLang = settings.getAppLanguage();
        AppLang.applyLocale(this);
        UiHelper.applyTheme(this);
        buildUi();
        UiHelper.enableFullDisplayWindow(this);
        if (hasAnyMediaPermission()) {
            permissionBox.setVisibility(View.GONE);
            listView.setVisibility(View.VISIBLE);
        }
        if (hasAnyMediaPermission()) {
            reloadLibraryAsync(false);
            bgExecutor.execute(new Runnable() {
                @Override public void run() {
                    MediaRepository.scanCommonFolders(MainActivity.this, new Runnable() {
                        @Override public void run() { reloadLibraryAsync(false); }
                    });
                }
            });
        }
        if (welcomeOverlay == null) {
            onWelcomeFinished();
        }
    }

    @Override
    public boolean dispatchKeyEvent(KeyEvent event) {
        if (event.getAction() == KeyEvent.ACTION_DOWN && visibleNavTabs != null && !visibleNavTabs.isEmpty()) {
            // Only let DPAD_LEFT/RIGHT switch tabs when focus is directly inside the bottom navBar.
            android.view.View focus = getCurrentFocus();
            boolean inBottomNav = false;
            if (focus != null && navBar != null) {
                android.view.ViewParent p = focus.getParent();
                while (p != null) {
                    if (p == navBar) { inBottomNav = true; break; }
                    p = p.getParent();
                }
            }
            if (!inBottomNav || welcomeOverlay != null || focus instanceof EditText) {
                return super.dispatchKeyEvent(event);
            }
            int index = visibleNavTabs.indexOf(activeTab);
            if (event.getKeyCode() == KeyEvent.KEYCODE_DPAD_LEFT) {
                if (index > 0) {
                    int nextIdx = index - 1;
                    switchTab(visibleNavTabs.get(nextIdx));
                    if (navTabs[nextIdx] != null) navTabs[nextIdx].requestFocus();
                    return true;
                }
            } else if (event.getKeyCode() == KeyEvent.KEYCODE_DPAD_RIGHT) {
                if (index >= 0 && index + 1 < visibleNavTabs.size()) {
                    int nextIdx = index + 1;
                    switchTab(visibleNavTabs.get(nextIdx));
                    if (navTabs[nextIdx] != null) navTabs[nextIdx].requestFocus();
                    return true;
                }
            }
        }
        return super.dispatchKeyEvent(event);
    }

    private void onWelcomeFinished() {
        if (welcomeFinished) return;
        welcomeFinished = true;
        if (isFinishing() || isDestroyed()) return;
        if (!hasAllPermissions()) {
            checkPermissionsAndLoad();
        }
        if (rootLayout != null) {
            rootLayout.post(new Runnable() {
                @Override public void run() {
                    if (isFinishing() || isDestroyed()) return;
                    checkAndShowWhatsNew(false);
                    UpdateChecker.autoCheckOnLaunch(MainActivity.this);
                }
            });
        }
    }

    private void checkAndShowWhatsNew(boolean forceShow) {
        int curCode = 32;
        String verName = "7.2";
        try {
            android.content.pm.PackageInfo pi =
                    getPackageManager().getPackageInfo(getPackageName(), 0);
            curCode = (int) pi.getLongVersionCode();
            if (pi.versionName != null) verName = pi.versionName;
        } catch (Throwable ignored) {}

        int lastSeen = settings.getLastSeenVersionCode();
        if (!forceShow && lastSeen >= curCode) return;
        settings.setLastSeenVersionCode(curCode);

        ScrollView sv = new ScrollView(this);
        sv.setBackground(UiHelper.borderedRectPx(
                this, UiHelper.BG_MODAL, UiHelper.ACCENT_DIM, 1, 16));
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        int pad = UiHelper.dp(this, 18);
        box.setPadding(pad, pad, pad, pad);
        sv.addView(box);

        TextView badge = UiHelper.makeBadge(this, "WHAT'S NEW • v" + verName, UiHelper.ACCENT_DIM, UiHelper.ACCENT);
        LinearLayout.LayoutParams bLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        bLp.bottomMargin = UiHelper.dp(this, 6);
        badge.setLayoutParams(bLp);
        box.addView(badge);

        LinearLayout hdrRow = new LinearLayout(this);
        hdrRow.setOrientation(LinearLayout.HORIZONTAL);
        hdrRow.setGravity(Gravity.CENTER_VERTICAL);
        ImageView hdrLogo = UiHelper.makeAppLogoView(this, 30);
        LinearLayout.LayoutParams hlLp = (LinearLayout.LayoutParams) hdrLogo.getLayoutParams();
        hlLp.rightMargin = UiHelper.dp(this, 10);
        hdrLogo.setLayoutParams(hlLp);
        hdrRow.addView(hdrLogo);

        TextView hdr = new TextView(this);
        hdr.setText("What's New in iPlay Lite v" + verName);
        hdr.setTextColor(UiHelper.TEXT_PRIMARY);
        hdr.setTextSize(17);
        hdr.setTypeface(null, Typeface.BOLD);
        hdrRow.addView(hdr);
        box.addView(hdrRow);

        List<String> notes = loadBundledChangelogLines(verName);
        for (String line : notes) {
            TextView tv = new TextView(this);
            tv.setText(line);
            tv.setTextColor(UiHelper.TEXT_SECONDARY);
            tv.setTextSize(12.5f);
            tv.setLineSpacing(UiHelper.dp(this, 2), 1.08f);
            LinearLayout.LayoutParams lLp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            lLp.topMargin = UiHelper.dp(this, 8);
            tv.setLayoutParams(lLp);
            box.addView(tv);
        }

        final AlertDialog[] holder = new AlertDialog[1];
        Button okBtn = new Button(this);
        okBtn.setText("Continue to App");
        okBtn.setAllCaps(false);
        okBtn.setTextSize(13);
        okBtn.setTypeface(null, Typeface.BOLD);
        okBtn.setTextColor(UiHelper.isLightTheme(this) ? Color.WHITE : UiHelper.BG_DARK);
        okBtn.setBackground(UiHelper.roundRectPx(this, UiHelper.ACCENT, 12));
        LinearLayout.LayoutParams okLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, UiHelper.dp(this, 42));
        okLp.topMargin = UiHelper.dp(this, 14);
        okBtn.setLayoutParams(okLp);
        okBtn.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { if (holder[0] != null) holder[0].dismiss(); }
        });
        box.addView(okBtn);

        AlertDialog dlg = new AlertDialog.Builder(this).setView(sv).create();
        holder[0] = dlg;
        dlg.show();
        if (dlg.getWindow() != null) {
            dlg.getWindow().setBackgroundDrawableResource(android.R.color.transparent);
        }
    }

    private List<String> loadBundledChangelogLines(String verName) {
        List<String> out = new ArrayList<>();
        try (BufferedReader br = new BufferedReader(
                new InputStreamReader(getAssets().open("whats_new.txt"), "UTF-8"))) {
            String line;
            while ((line = br.readLine()) != null) {
                String t = line.trim();
                if (t.isEmpty()) continue;
                if (t.matches("^v?\\d+\\.\\d+.*:$")) continue;
                if (t.startsWith("- ")) t = "• " + t.substring(2).trim();
                else if (!t.startsWith("•")) t = "• " + t;
                out.add(t);
            }
        } catch (Throwable ignored) {}
        if (out.isEmpty()) {
            out.add("• iPlay Lite v" + verName + ": Lightweight Video & Music Player with Simple 5-Band Equalizer & 3D Surround, Folders, PIN Vault & TV Support.");
        }
        return out;
    }

    private String getAppVersionName() {
        try {
            String v = getPackageManager().getPackageInfo(getPackageName(), 0).versionName;
            return (v != null && !v.isEmpty()) ? v : "1.0.0";
        } catch (Throwable t) {
            return "1.0.0";
        }
    }

    @Override
    protected void onResume() {
        super.onResume();
        ThumbnailLoader.setPaused(false);
        String navSignature = settings.getBottomNavOrder().toString();
        if (!navSignature.equals(bottomNavSignature)) {
            rebuildBottomNav();
        }
        if (!settings.getTheme().equals(appliedTheme) || !settings.getAppLanguage().equals(appliedLang)) {
            appliedTheme = settings.getTheme();
            appliedLang = settings.getAppLanguage();
            AppLang.applyLocale(this);
            UiHelper.applyTheme(this);
            buildUi();
        }
        if (welcomeOverlay == null && !welcomeFinished) {
            onWelcomeFinished();
        }
        refreshAtmosPill();
        MusicPlaybackService.setMiniBarListener(miniBarUpdateRunnable);
        updateMiniPlayerBar();
        boolean allFilesNow = MediaRepository.hasAllFilesAccess(this);
        if (allFilesNow != lastAllFilesGranted) {
            lastAllFilesGranted = allFilesNow;
            MediaRepository.markLibraryDirty();
        }
        if (hasAnyMediaPermission() && (!hasLoadedLibrary || MediaRepository.consumeLibraryDirty())) {
            reloadLibraryAsync(false);
        } else if (activeTab == TAB_PLAYLISTS) {
            reloadPlaylistState();
        }
    }

    @Override
    protected void onPause() {
        super.onPause();
        MusicPlaybackService.setMiniBarListener(null);
        ThumbnailLoader.setPaused(true);
        stopVideoPreview("pause");
        mainHandler.removeCallbacksAndMessages(null);
    }

    @Override
    protected void onStop() {
        stopVideoPreview("stop");
        super.onStop();
    }

    private String[] requiredPermissions() {
        if (Build.VERSION.SDK_INT >= 33) {
            return new String[]{
                    Manifest.permission.READ_MEDIA_VIDEO,
                    Manifest.permission.READ_MEDIA_AUDIO
            };
        }
        return new String[]{Manifest.permission.READ_EXTERNAL_STORAGE};
    }

    private boolean hasAllPermissions() {
        for (String p : requiredPermissions()) {
            if (checkSelfPermission(p) != PackageManager.PERMISSION_GRANTED) return false;
        }
        return true;
    }

    private boolean hasAnyMediaPermission() {
        for (String p : requiredPermissions()) {
            if (checkSelfPermission(p) == PackageManager.PERMISSION_GRANTED) return true;
        }
        return false;
    }

    private void checkPermissionsAndLoad() {
        if (hasAllPermissions()) {
            permissionBox.setVisibility(View.GONE);
            listView.setVisibility(View.VISIBLE);
            reloadLibraryAsync(true);
        } else if (hasAnyMediaPermission()) {
            permissionBox.setVisibility(View.GONE);
            listView.setVisibility(View.VISIBLE);
            requestPermissions(requiredPermissions(), REQ_MEDIA_PERM);
            reloadLibraryAsync(true);
        } else {
            permissionBox.setVisibility(View.VISIBLE);
            listView.setVisibility(View.GONE);
            emptyTv.setVisibility(View.GONE);
            requestPermissions(requiredPermissions(), REQ_MEDIA_PERM);
        }
    }

    @Override
    public void onRequestPermissionsResult(int requestCode, String[] permissions, int[] grantResults) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);
        if (requestCode == REQ_MEDIA_PERM) {
            if (hasAnyMediaPermission()) {
                permissionBox.setVisibility(View.GONE);
                listView.setVisibility(View.VISIBLE);
                reloadLibraryAsync(true);
            } else {
                permissionBox.setVisibility(View.VISIBLE);
                listView.setVisibility(View.GONE);
                Toast.makeText(this, "Media permission is needed to load videos & music.", Toast.LENGTH_LONG).show();
            }
        }
    }

    private int tabIdForLabel(String label) {
        if ("Folders".equals(label)) return TAB_FOLDERS;
        if ("Music".equals(label)) return TAB_MUSIC;
        if ("Playlists".equals(label)) return TAB_PLAYLISTS;
        if ("All".equals(label)) return TAB_ALL;
        return TAB_RECENT;
    }

    private String labelForTab(int tabId) {
        switch (tabId) {
            case TAB_FOLDERS: return "Folders";
            case TAB_MUSIC: return "Music";
            case TAB_PLAYLISTS: return "Playlists";
            case TAB_ALL: return "All";
            default: return "Recent";
        }
    }

    private void refreshVisibleNavTabs() {
        visibleNavTabs.clear();
        for (String label : settings.getBottomNavOrder()) {
            int tabId = tabIdForLabel(label);
            if (!visibleNavTabs.contains(tabId)) visibleNavTabs.add(tabId);
        }
        if (visibleNavTabs.isEmpty()) {
            visibleNavTabs.add(TAB_RECENT);
            visibleNavTabs.add(TAB_FOLDERS);
            visibleNavTabs.add(TAB_MUSIC);
            visibleNavTabs.add(TAB_PLAYLISTS);
            visibleNavTabs.add(TAB_ALL);
        }
        bottomNavSignature = settings.getBottomNavOrder().toString();
    }

    private boolean isNavTabVisible(int tabId) {
        return visibleNavTabs.contains(tabId);
    }

    private void rebuildBottomNav() {
        if (navBar == null) return;
        refreshVisibleNavTabs();
        navBar.removeAllViews();
        for (int i = 0; i < navTabs.length; i++) {
            navTabs[i] = null;
            navIcons[i] = null;
            navLabels[i] = null;
        }
        for (int pos = 0; pos < visibleNavTabs.size(); pos++) {
            final int tabId = visibleNavTabs.get(pos);
            LinearLayout tabItem = new LinearLayout(this);
            tabItem.setOrientation(LinearLayout.VERTICAL);
            tabItem.setGravity(Gravity.CENTER);
            tabItem.setPadding(UiHelper.dp(this, 2), UiHelper.dp(this, 5),
                    UiHelper.dp(this, 2), UiHelper.dp(this, 5));
            LinearLayout.LayoutParams tiLp = new LinearLayout.LayoutParams(
                    0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
            tiLp.leftMargin = pos > 0 ? UiHelper.dp(this, 2) : 0;
            tabItem.setLayoutParams(tiLp);
            tabItem.setFocusable(true);
            tabItem.setFocusableInTouchMode(false);
            String dispLabel = AppLang.tr(this, labelForTab(tabId));
            tabItem.setContentDescription(dispLabel);
            Nav3dIconView icon = new Nav3dIconView(this, tabId);
            icon.setLayoutParams(new LinearLayout.LayoutParams(
                    UiHelper.dp(this, 28), UiHelper.dp(this, 25)));
            tabItem.addView(icon);
            TextView label = new TextView(this);
            label.setText(dispLabel);
            label.setTextSize(9.8f);
            label.setGravity(Gravity.CENTER);
            label.setSingleLine(true);
            LinearLayout.LayoutParams lblLp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            lblLp.topMargin = UiHelper.dp(this, 2);
            label.setLayoutParams(lblLp);
            tabItem.addView(label);
            tabItem.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) { switchTab(tabId); }
            });
            navTabs[pos] = tabItem;
            navIcons[pos] = icon;
            navLabels[pos] = label;
            navBar.addView(tabItem);
        }
        if (!visibleNavTabs.contains(activeTab)) activeTab = visibleNavTabs.isEmpty() ? TAB_RECENT : visibleNavTabs.get(0);
        refreshNavStyle();
    }

    private void buildUi() {
        if (getWindow() != null && getWindow().getDecorView() != null) {
            getWindow().getDecorView().setBackgroundColor(UiHelper.BG_DARK);
        }
        rootLayout = new LinearLayout(this);
        rootLayout.setOrientation(LinearLayout.VERTICAL);
        UiHelper.applyRootBackdrop(rootLayout, this);

        // Top App Bar
        LinearLayout topBar = new LinearLayout(this);
        topBar.setOrientation(LinearLayout.HORIZONTAL);
        topBar.setGravity(Gravity.CENTER_VERTICAL);
        UiHelper.applyGlassDock(topBar, this, false);
        topBar.setPadding(UiHelper.dp(this, 12), UiHelper.dp(this, 30),
                UiHelper.dp(this, 8), UiHelper.dp(this, 8));

        ImageView topLogoIv = UiHelper.makeAppLogoView(this, 30);
        LinearLayout.LayoutParams tlLp = (LinearLayout.LayoutParams) topLogoIv.getLayoutParams();
        tlLp.rightMargin = UiHelper.dp(this, 10);
        topLogoIv.setLayoutParams(tlLp);
        topBar.addView(topLogoIv);

        LinearLayout titleCol = new LinearLayout(this);
        titleCol.setOrientation(LinearLayout.VERTICAL);
        titleCol.setLayoutParams(new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        LinearLayout titleBadgeRow = new LinearLayout(this);
        titleBadgeRow.setOrientation(LinearLayout.HORIZONTAL);
        titleBadgeRow.setGravity(Gravity.CENTER_VERTICAL);

        TextView appTitle = new TextView(this);
        appTitle.setText("iPlay");
        appTitle.setTextSize(18);
        appTitle.setTypeface(null, Typeface.BOLD);
        appTitle.setTextColor(UiHelper.TEXT_PRIMARY);
        titleBadgeRow.addView(appTitle);

        TextView proTag = new TextView(this);
        proTag.setText("LITE");
        proTag.setTextSize(9.5f);
        proTag.setTypeface(null, Typeface.BOLD);
        proTag.setTextColor(UiHelper.contrastTextOn(UiHelper.blendColor(UiHelper.ACCENT, UiHelper.PURPLE, 0.5f)));
        proTag.setBackground(UiHelper.makeGradientPill(
                this, UiHelper.ACCENT, UiHelper.PURPLE, UiHelper.withAlpha(Color.WHITE, 90), 8));
        proTag.setPadding(UiHelper.dp(this, 6), UiHelper.dp(this, 1), UiHelper.dp(this, 6), UiHelper.dp(this, 1));
        LinearLayout.LayoutParams ptLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        ptLp.leftMargin = UiHelper.dp(this, 6);
        proTag.setLayoutParams(ptLp);
        titleBadgeRow.addView(proTag);
        titleCol.addView(titleBadgeRow);

        subtitleTv = new TextView(this);
        subtitleTv.setText("Scanning library…");
        subtitleTv.setTextSize(9.5f);
        subtitleTv.setTextColor(UiHelper.TEXT_SECONDARY);
        titleCol.addView(subtitleTv);
        topBar.addView(titleCol);

        atmosPillTv = new TextView(this);
        atmosPillTv.setTextSize(11);
        atmosPillTv.setTypeface(null, Typeface.BOLD);
        atmosPillTv.setPadding(UiHelper.dp(this, 10), UiHelper.dp(this, 6),
                UiHelper.dp(this, 10), UiHelper.dp(this, 6));
        atmosPillTv.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                DolbyDialogHelper.showDialog(MainActivity.this, atmosEngine, 0, new Runnable() {
                    @Override public void run() { refreshAtmosPill(); }
                });
            }
        });
        topBar.addView(atmosPillTv);

        ImageView refreshBtn = new ImageView(this);
        refreshBtn.setScaleType(ImageView.ScaleType.CENTER);
        refreshBtn.setImageDrawable(UiHelper.makeRefreshDrawable(this, 16, Color.parseColor("#38BDF8")));
        refreshBtn.setContentDescription("Rescan videos and music");
        refreshBtn.setBackground(UiHelper.makeGradientCard(
                this,
                UiHelper.blendColor(UiHelper.BG_ELEVATED, Color.parseColor("#0284C7"), 0.25f),
                UiHelper.BG_ELEVATED,
                UiHelper.withAlpha(Color.parseColor("#38BDF8"), 120), 1, 18));
        LinearLayout.LayoutParams rbLp = new LinearLayout.LayoutParams(
                UiHelper.dp(this, 40), UiHelper.dp(this, 40));
        rbLp.leftMargin = UiHelper.dp(this, 6);
        refreshBtn.setLayoutParams(rbLp);
        refreshBtn.setElevation(UiHelper.dp(this, 1));
        refreshBtn.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                if (hasAnyMediaPermission()) {
                    Toast.makeText(MainActivity.this, "Scanning videos & music…", Toast.LENGTH_SHORT).show();
                    reloadLibraryAsync(true);
                } else {
                    checkPermissionsAndLoad();
                }
            }
        });
        topBar.addView(refreshBtn);

        ImageView settingsTopBtn = new ImageView(this);
        settingsTopBtn.setScaleType(ImageView.ScaleType.CENTER);
        settingsTopBtn.setImageDrawable(UiHelper.makeSettingsGearDrawable(this, 16, Color.parseColor("#38BDF8")));
        settingsTopBtn.setContentDescription("Open settings");
        settingsTopBtn.setBackground(UiHelper.makeGradientCard(
                this,
                UiHelper.blendColor(UiHelper.BG_ELEVATED, Color.parseColor("#0284C7"), 0.22f),
                UiHelper.BG_ELEVATED,
                UiHelper.withAlpha(Color.parseColor("#38BDF8"), 120), 1, 18));
        LinearLayout.LayoutParams stLp = new LinearLayout.LayoutParams(
                UiHelper.dp(this, 40), UiHelper.dp(this, 40));
        stLp.leftMargin = UiHelper.dp(this, 6);
        stLp.rightMargin = UiHelper.dp(this, 4);
        settingsTopBtn.setLayoutParams(stLp);
        settingsTopBtn.setElevation(UiHelper.dp(this, 2));
        settingsTopBtn.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                startActivity(new Intent(MainActivity.this, SettingsActivity.class));
            }
        });
        topBar.addView(settingsTopBtn);
        rootLayout.addView(topBar);
        rootLayout.addView(UiHelper.makeDivider(this));

        // Search bar + Top View Mode toggle (present across all tabs)
        searchControlRow = new LinearLayout(this);
        searchControlRow.setOrientation(LinearLayout.HORIZONTAL);
        searchControlRow.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout.LayoutParams scrLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        int sidePad = UiHelper.dp(this, getResponsiveSideMarginDp());
        scrLp.setMargins(sidePad, UiHelper.dp(this, 8),
                sidePad, UiHelper.dp(this, 4));
        searchControlRow.setLayoutParams(scrLp);

        LinearLayout searchWrap = new LinearLayout(this);
        searchWrap.setOrientation(LinearLayout.HORIZONTAL);
        searchWrap.setGravity(Gravity.CENTER_VERTICAL);
        searchWrap.setBackground(UiHelper.borderedRectPx(
                this, UiHelper.BG_ELEVATED, UiHelper.blendColor(UiHelper.BORDER_SUBTLE, UiHelper.ACCENT, 0.2f), 1, 16));
        LinearLayout.LayoutParams swLp = new LinearLayout.LayoutParams(
                0, UiHelper.dp(this, 38), 1f);
        searchWrap.setLayoutParams(swLp);
        searchWrap.setElevation(UiHelper.dp(this, 3));
        searchWrap.setPadding(UiHelper.dp(this, 12), 0, UiHelper.dp(this, 10), 0);

        ImageView searchIcon = new ImageView(this);
        searchIcon.setScaleType(ImageView.ScaleType.CENTER);
        searchIcon.setImageDrawable(UiHelper.makeSearchDrawable(this, 16, UiHelper.ACCENT));
        LinearLayout.LayoutParams siLp = new LinearLayout.LayoutParams(
                UiHelper.dp(this, 24), UiHelper.dp(this, 24));
        siLp.rightMargin = UiHelper.dp(this, 4);
        searchIcon.setLayoutParams(siLp);
        searchWrap.addView(searchIcon);

        searchEt = new EditText(this);
        searchEt.setHint("Search videos, music, or folders…");
        searchEt.setHintTextColor(UiHelper.TEXT_SECONDARY);
        searchEt.setTextColor(UiHelper.TEXT_PRIMARY);
        searchEt.setTextSize(14);
        searchEt.setBackgroundColor(Color.TRANSPARENT);
        searchEt.setSingleLine(true);
        searchEt.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        searchEt.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) {}
            @Override public void onTextChanged(CharSequence s, int start, int before, int count) {
                searchQuery = s != null ? s.toString().trim().toLowerCase() : "";
                clearSearchTv.setVisibility(searchQuery.isEmpty() ? View.GONE : View.VISIBLE);
                mainHandler.removeCallbacks(searchDebounceRunnable);
                if (searchQuery.isEmpty()) {
                    rebuildVisibleRows();
                } else {
                    mainHandler.postDelayed(searchDebounceRunnable, 160);
                }
            }
            @Override public void afterTextChanged(Editable s) {}
        });
        searchWrap.addView(searchEt);

        clearSearchTv = new TextView(this);
        clearSearchTv.setText("✕");
        clearSearchTv.setTextColor(UiHelper.TEXT_SECONDARY);
        clearSearchTv.setTextSize(15);
        clearSearchTv.setPadding(UiHelper.dp(this, 8), UiHelper.dp(this, 4),
                UiHelper.dp(this, 4), UiHelper.dp(this, 4));
        clearSearchTv.setVisibility(View.GONE);
        clearSearchTv.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { searchEt.setText(""); }
        });
        searchWrap.addView(clearSearchTv);
        searchControlRow.addView(searchWrap);

        ImageView voiceControlBtn = new ImageView(this);
        voiceControlBtn.setScaleType(ImageView.ScaleType.CENTER);
        voiceControlBtn.setImageDrawable(UiHelper.makeVoiceDrawable(this, 20, UiHelper.ACCENT));
        voiceControlBtn.setContentDescription("Voice search and playback commands");
        voiceControlBtn.setBackground(UiHelper.makeGradientCard(
                this, UiHelper.blendColor(UiHelper.BG_ELEVATED, UiHelper.ACCENT, 0.18f),
                UiHelper.BG_ELEVATED, UiHelper.withAlpha(UiHelper.ACCENT, 115), 1, 15));
        LinearLayout.LayoutParams voiceLp = new LinearLayout.LayoutParams(
                UiHelper.dp(this, 38), UiHelper.dp(this, 38));
        voiceLp.leftMargin = UiHelper.dp(this, 6);
        voiceControlBtn.setLayoutParams(voiceLp);
        voiceControlBtn.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { startVoiceControl(); }
        });
        searchControlRow.addView(voiceControlBtn);

        viewModeBtn = new TextView(this);
        viewModeBtn.setTextSize(12);
        viewModeBtn.setTypeface(null, Typeface.BOLD);
        viewModeBtn.setTextColor(UiHelper.ACCENT);
        viewModeBtn.setGravity(Gravity.CENTER);
        viewModeBtn.setSingleLine(true);
        viewModeBtn.setBackground(UiHelper.makeGradientCard(
                this,
                UiHelper.blendColor(UiHelper.BG_ELEVATED, UiHelper.ACCENT, 0.20f),
                UiHelper.BG_ELEVATED,
                UiHelper.withAlpha(UiHelper.ACCENT, 130), 1, 14));
        viewModeBtn.setPadding(UiHelper.dp(this, 11), 0, UiHelper.dp(this, 11), 0);
        LinearLayout.LayoutParams vmLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, UiHelper.dp(this, 38));
        vmLp.leftMargin = UiHelper.dp(this, 8);
        viewModeBtn.setLayoutParams(vmLp);
        viewModeBtn.setElevation(UiHelper.dp(this, 3));
        viewModeBtn.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { showViewModeDialog(); }
        });
        searchControlRow.addView(viewModeBtn);
        refreshViewModeButton();
        rootLayout.addView(searchControlRow);

        // Dynamic sub-header
        subHeaderBox = new LinearLayout(this);
        subHeaderBox.setOrientation(LinearLayout.VERTICAL);
        subHeaderBox.setPadding(UiHelper.dp(this, 12), UiHelper.dp(this, 4),
                UiHelper.dp(this, 12), UiHelper.dp(this, 6));
        rootLayout.addView(subHeaderBox);

        // Multi-Select & Multi-Delete Action Bar
        multiSelectBar = new LinearLayout(this);
        multiSelectBar.setOrientation(LinearLayout.HORIZONTAL);
        multiSelectBar.setGravity(Gravity.CENTER_VERTICAL);
        multiSelectBar.setBackground(UiHelper.borderedRectPx(
                this, UiHelper.BG_ELEVATED, UiHelper.ACCENT, 1, 13));
        multiSelectBar.setPadding(UiHelper.dp(this, 10), UiHelper.dp(this, 6),
                UiHelper.dp(this, 8), UiHelper.dp(this, 6));
        LinearLayout.LayoutParams msbLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        msbLp.setMargins(sidePad, UiHelper.dp(this, 2), sidePad, UiHelper.dp(this, 6));
        multiSelectBar.setLayoutParams(msbLp);
        multiSelectBar.setVisibility(View.GONE);

        multiSelectCountTv = new TextView(this);
        multiSelectCountTv.setText("0 selected");
        multiSelectCountTv.setTextColor(UiHelper.TEXT_PRIMARY);
        multiSelectCountTv.setTextSize(13f);
        multiSelectCountTv.setTypeface(null, Typeface.BOLD);
        multiSelectCountTv.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        multiSelectBar.addView(multiSelectCountTv);

        multiSelectAllBtn = UiHelper.makePill(this, "All", false);
        multiSelectAllBtn.setTextSize(11f);
        LinearLayout.LayoutParams maLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        maLp.rightMargin = UiHelper.dp(this, 6);
        multiSelectAllBtn.setLayoutParams(maLp);
        multiSelectAllBtn.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { toggleSelectAllMedia(); }
        });
        multiSelectBar.addView(multiSelectAllBtn);

        multiSelectDeleteBtn = new TextView(this);
        multiSelectDeleteBtn.setText("🗑 Delete");
        multiSelectDeleteBtn.setTextSize(11f);
        multiSelectDeleteBtn.setTypeface(null, Typeface.BOLD);
        multiSelectDeleteBtn.setTextColor(Color.WHITE);
        multiSelectDeleteBtn.setPadding(UiHelper.dp(this, 11), UiHelper.dp(this, 5),
                UiHelper.dp(this, 11), UiHelper.dp(this, 5));
        multiSelectDeleteBtn.setBackground(UiHelper.roundRectPx(this, Color.parseColor("#DC2626"), 14));
        LinearLayout.LayoutParams mdLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        mdLp.rightMargin = UiHelper.dp(this, 6);
        multiSelectDeleteBtn.setLayoutParams(mdLp);
        multiSelectDeleteBtn.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { confirmAndDeleteSelectedMedia(); }
        });
        multiSelectBar.addView(multiSelectDeleteBtn);

        TextView closeSelBtn = UiHelper.makePill(this, "✕", false);
        closeSelBtn.setTextSize(12f);
        closeSelBtn.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { exitMultiSelectMode(); }
        });
        multiSelectBar.addView(closeSelBtn);
        rootLayout.addView(multiSelectBar);

        // Content Frame
        contentFrame = new FrameLayout(this);
        contentFrame.setLayoutParams(new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

        scaleDetector = new ScaleGestureDetector(this, new ScaleGestureDetector.SimpleOnScaleGestureListener() {
            @Override
            public boolean onScaleBegin(ScaleGestureDetector detector) {
                pinchAccumScale = 1.0f;
                return true;
            }

            @Override
            public boolean onScale(ScaleGestureDetector detector) {
                pinchAccumScale *= detector.getScaleFactor();
                int cur = getActiveTabColumns();
                if (pinchAccumScale >= 1.24f) {
                    if (cur > 1) {
                        setActiveTabColumns(cur - 1, true);
                        if (listView != null) listView.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
                    } else {
                        showZoomHud(1);
                    }
                    pinchAccumScale = 1.0f;
                    return true;
                } else if (pinchAccumScale <= 0.80f) {
                    if (cur < 4) {
                        setActiveTabColumns(cur + 1, true);
                        if (listView != null) listView.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
                    } else {
                        showZoomHud(4);
                    }
                    pinchAccumScale = 1.0f;
                    return true;
                }
                return false;
            }
        });

        listView = new ListView(this) {
            private boolean pinchConsuming = false;
            @Override
            public boolean dispatchTouchEvent(MotionEvent ev) {
                if (scaleDetector != null) {
                    scaleDetector.onTouchEvent(ev);
                }
                int act = ev.getActionMasked();
                if (ev.getPointerCount() >= 2 || (scaleDetector != null && scaleDetector.isInProgress())) {
                    if (!pinchConsuming) {
                        pinchConsuming = true;
                        MotionEvent cancel = MotionEvent.obtain(ev);
                        cancel.setAction(MotionEvent.ACTION_CANCEL);
                        super.dispatchTouchEvent(cancel);
                        cancel.recycle();
                    }
                    return true;
                }
                if (pinchConsuming) {
                    if (act == MotionEvent.ACTION_UP || act == MotionEvent.ACTION_CANCEL) {
                        pinchConsuming = false;
                    }
                    return true;
                }
                return super.dispatchTouchEvent(ev);
            }
        };
        listView.setDivider(null);
        listView.setDividerHeight(0);
        listView.setClipToPadding(false);
        listView.setFastScrollEnabled(true);
        listView.setScrollingCacheEnabled(false);
        listView.setPadding(UiHelper.dp(this, 10), UiHelper.dp(this, 4),
                UiHelper.dp(this, 10), UiHelper.dp(this, 16));
        listAdapter = new LibraryAdapter();
        listView.setAdapter(listAdapter);
        listView.setOnScrollListener(new AbsListView.OnScrollListener() {
            private boolean wasFlinging = false;
            @Override
            public void onScrollStateChanged(AbsListView view, int scrollState) {
                boolean isFling = (scrollState == SCROLL_STATE_FLING);
                ThumbnailLoader.setFlinging(isFling);
                if (scrollState == SCROLL_STATE_TOUCH_SCROLL || scrollState == SCROLL_STATE_FLING) {
                    stopVideoPreview("scroll");
                }
                if (scrollState == SCROLL_STATE_IDLE) {
                    refreshVisibleThumbnailsOnly();
                    scheduleVideoPreviewIfEligible();
                }
                wasFlinging = isFling;
            }
            @Override
            public void onScroll(AbsListView view, int firstVisibleItem, int visibleItemCount, int totalItemCount) {}
        });
        contentFrame.addView(listView);

        zoomHudTv = new TextView(this);
        zoomHudTv.setTextColor(Color.WHITE);
        zoomHudTv.setTextSize(14);
        zoomHudTv.setTypeface(null, Typeface.BOLD);
        zoomHudTv.setGravity(Gravity.CENTER);
        zoomHudTv.setBackground(UiHelper.makeGradientPill(
                this,
                UiHelper.withAlpha(UiHelper.BG_ELEVATED, 235),
                UiHelper.withAlpha(UiHelper.blendColor(UiHelper.BG_ELEVATED, UiHelper.ACCENT, 0.35f), 235),
                UiHelper.withAlpha(UiHelper.ACCENT, 190), 22));
        zoomHudTv.setPadding(UiHelper.dp(this, 18), UiHelper.dp(this, 10),
                UiHelper.dp(this, 18), UiHelper.dp(this, 10));
        zoomHudTv.setElevation(UiHelper.dp(this, 8));
        FrameLayout.LayoutParams zhLp = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.CENTER);
        zoomHudTv.setLayoutParams(zhLp);
        zoomHudTv.setVisibility(View.GONE);
        contentFrame.addView(zoomHudTv);

        emptyTv = new TextView(this);
        emptyTv.setText("No media found");
        emptyTv.setTextColor(UiHelper.TEXT_SECONDARY);
        emptyTv.setTextSize(15);
        emptyTv.setGravity(Gravity.CENTER);
        emptyTv.setPadding(UiHelper.dp(this, 24), UiHelper.dp(this, 24),
                UiHelper.dp(this, 24), UiHelper.dp(this, 24));
        emptyTv.setVisibility(View.GONE);
        contentFrame.addView(emptyTv);

        permissionBox = new LinearLayout(this);
        permissionBox.setOrientation(LinearLayout.VERTICAL);
        permissionBox.setGravity(Gravity.CENTER);
        permissionBox.setPadding(UiHelper.dp(this, 24), UiHelper.dp(this, 24),
                UiHelper.dp(this, 24), UiHelper.dp(this, 24));
        permissionBox.setVisibility(View.GONE);

        TextView permTitle = new TextView(this);
        permTitle.setText("Allow Video & Music Access");
        permTitle.setTextColor(UiHelper.TEXT_PRIMARY);
        permTitle.setTextSize(18);
        permTitle.setTypeface(null, Typeface.BOLD);
        permTitle.setGravity(Gravity.CENTER);
        permissionBox.addView(permTitle);

        TextView permDesc = new TextView(this);
        permDesc.setText("Grant access to show all video folders, recent downloads, music tracks, and playlists.");
        permDesc.setTextColor(UiHelper.TEXT_SECONDARY);
        permDesc.setTextSize(14);
        permDesc.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams pdLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        pdLp.topMargin = UiHelper.dp(this, 8);
        pdLp.bottomMargin = UiHelper.dp(this, 16);
        permDesc.setLayoutParams(pdLp);
        permissionBox.addView(permDesc);

        Button grantBtn = new Button(this);
        grantBtn.setText("Allow Access");
        grantBtn.setAllCaps(false);
        grantBtn.setTextColor(UiHelper.isLightTheme(this) ? Color.WHITE : UiHelper.BG_DARK);
        grantBtn.setBackground(UiHelper.roundRectPx(this, UiHelper.ACCENT, 12));
        grantBtn.setPadding(UiHelper.dp(this, 20), UiHelper.dp(this, 10),
                UiHelper.dp(this, 20), UiHelper.dp(this, 10));
        grantBtn.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { requestPermissions(requiredPermissions(), REQ_MEDIA_PERM); }
        });
        permissionBox.addView(grantBtn);
        contentFrame.addView(permissionBox);

        rootLayout.addView(contentFrame);

        // Background Music Now-Playing Floating Glass Pill Bar
        miniPlayerBar = new LinearLayout(this);
        miniPlayerBar.setOrientation(LinearLayout.HORIZONTAL);
        miniPlayerBar.setGravity(Gravity.CENTER_VERTICAL);
        miniPlayerBar.setBackground(UiHelper.borderedRectPx(
                this,
                UiHelper.isLightTheme(this) ? Color.parseColor("#F5FFFFFF") : Color.parseColor("#EB121828"),
                UiHelper.withAlpha(UiHelper.ACCENT, 85), 1, 18));
        miniPlayerBar.setElevation(UiHelper.dp(this, 8));
        LinearLayout.LayoutParams mpBarLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        mpBarLp.leftMargin = UiHelper.dp(this, 10);
        mpBarLp.rightMargin = UiHelper.dp(this, 10);
        mpBarLp.bottomMargin = UiHelper.dp(this, 6);
        mpBarLp.topMargin = UiHelper.dp(this, 4);
        miniPlayerBar.setLayoutParams(mpBarLp);
        miniPlayerBar.setPadding(UiHelper.dp(this, 12), UiHelper.dp(this, 8),
                UiHelper.dp(this, 8), UiHelper.dp(this, 8));
        miniPlayerBar.setVisibility(View.GONE);
        miniPlayerBar.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                Intent i = new Intent(MainActivity.this, PlayerActivity.class);
                i.putExtra(PlayerActivity.EXTRA_RECONNECT_SERVICE, true);
                startActivity(i);
            }
        });

        miniArtIv = new ImageView(this);
        miniArtIv.setScaleType(ImageView.ScaleType.CENTER_CROP);
        miniArtIv.setClipToOutline(true);
        miniArtIv.setBackground(UiHelper.roundRectPx(this, UiHelper.BG_ELEVATED, 10));
        miniArtIv.setLayoutParams(new LinearLayout.LayoutParams(
                UiHelper.dp(this, 38), UiHelper.dp(this, 38)));
        miniArtIv.setImageResource(R.drawable.ic_brand_logo);
        miniPlayerBar.addView(miniArtIv);

        LinearLayout miniTextCol = new LinearLayout(this);
        miniTextCol.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams mtLp = new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        mtLp.leftMargin = UiHelper.dp(this, 10);
        mtLp.rightMargin = UiHelper.dp(this, 6);
        miniTextCol.setLayoutParams(mtLp);

        miniTitleTv = new TextView(this);
        miniTitleTv.setTextColor(UiHelper.TEXT_PRIMARY);
        miniTitleTv.setTextSize(13);
        miniTitleTv.setTypeface(null, Typeface.BOLD);
        miniTitleTv.setSingleLine(true);
        miniTitleTv.setEllipsize(TextUtils.TruncateAt.END);
        miniTextCol.addView(miniTitleTv);

        miniSubTv = new TextView(this);
        miniSubTv.setTextColor(UiHelper.ACCENT);
        miniSubTv.setTextSize(10.5f);
        miniSubTv.setSingleLine(true);
        miniSubTv.setEllipsize(TextUtils.TruncateAt.END);
        miniTextCol.addView(miniSubTv);
        miniPlayerBar.addView(miniTextCol);

        miniPlayPauseBtn = new TextView(this);
        miniPlayPauseBtn.setText("❚❚");
        miniPlayPauseBtn.setTextSize(13);
        miniPlayPauseBtn.setTypeface(null, Typeface.BOLD);
        miniPlayPauseBtn.setTextColor(UiHelper.contrastTextOn(UiHelper.ACCENT));
        miniPlayPauseBtn.setGravity(Gravity.CENTER);
        miniPlayPauseBtn.setBackground(UiHelper.makeGradientPill(
                this, UiHelper.ACCENT, UiHelper.blendColor(UiHelper.ACCENT, UiHelper.PURPLE, 0.45f),
                UiHelper.withAlpha(Color.WHITE, 90), 18));
        miniPlayPauseBtn.setLayoutParams(new LinearLayout.LayoutParams(
                UiHelper.dp(this, 34), UiHelper.dp(this, 34)));
        miniPlayPauseBtn.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                MusicPlaybackService svc = MusicPlaybackService.getInstance();
                if (svc != null && svc.hasQueue()) {
                    MusicPlaybackService.sendAction(MainActivity.this, MusicPlaybackService.ACTION_TOGGLE);
                    return;
                }
                SettingsStore.AudioSessionState saved = settings != null ? settings.getSavedAudioSession() : null;
                if (saved != null && !saved.uris.isEmpty()) {
                    MusicPlaybackService.playQueue(
                            MainActivity.this,
                            saved.uris, saved.titles, saved.artists,
                            saved.isAudio, saved.albumIds, saved.artUrls,
                            saved.currentIndex, 1.0f, saved.positionMs, true);
                    mainHandler.postDelayed(miniBarUpdateRunnable, 350L);
                }
            }
        });
        miniPlayerBar.addView(miniPlayPauseBtn);

        TextView miniNextBtn = new TextView(this);
        miniNextBtn.setText("⏭");
        miniNextBtn.setTextSize(14);
        miniNextBtn.setTextColor(UiHelper.TEXT_PRIMARY);
        miniNextBtn.setGravity(Gravity.CENTER);
        miniNextBtn.setBackground(UiHelper.borderedRectPx(
                this, UiHelper.BG_ELEVATED, UiHelper.BORDER_SUBTLE, 1, 16));
        LinearLayout.LayoutParams mnLp = new LinearLayout.LayoutParams(
                UiHelper.dp(this, 32), UiHelper.dp(this, 32));
        mnLp.leftMargin = UiHelper.dp(this, 6);
        miniNextBtn.setLayoutParams(mnLp);
        miniNextBtn.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                MusicPlaybackService svc = MusicPlaybackService.getInstance();
                if (svc != null && svc.hasQueue()) {
                    MusicPlaybackService.sendAction(MainActivity.this, MusicPlaybackService.ACTION_NEXT);
                    return;
                }
                SettingsStore.AudioSessionState saved = settings != null ? settings.getSavedAudioSession() : null;
                if (saved != null && !saved.uris.isEmpty()) {
                    int nextIdx = (saved.currentIndex + 1) % saved.uris.size();
                    MusicPlaybackService.playQueue(
                            MainActivity.this,
                            saved.uris, saved.titles, saved.artists,
                            saved.isAudio, saved.albumIds, saved.artUrls,
                            nextIdx, 1.0f, 0, true);
                    mainHandler.postDelayed(miniBarUpdateRunnable, 350L);
                }
            }
        });
        miniPlayerBar.addView(miniNextBtn);

        TextView miniCloseBtn = new TextView(this);
        miniCloseBtn.setText("✕");
        miniCloseBtn.setTextSize(12);
        miniCloseBtn.setTextColor(UiHelper.TEXT_SECONDARY);
        miniCloseBtn.setGravity(Gravity.CENTER);
        miniCloseBtn.setBackground(UiHelper.borderedRectPx(
                this, UiHelper.BG_ELEVATED, UiHelper.BORDER_SUBTLE, 1, 16));
        LinearLayout.LayoutParams mcLp = new LinearLayout.LayoutParams(
                UiHelper.dp(this, 32), UiHelper.dp(this, 32));
        mcLp.leftMargin = UiHelper.dp(this, 5);
        miniCloseBtn.setLayoutParams(mcLp);
        miniCloseBtn.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                MusicPlaybackService.stopPlayback(MainActivity.this);
                if (settings != null) settings.clearAudioSession();
                updateMiniPlayerBar();
            }
        });
        miniPlayerBar.addView(miniCloseBtn);
        rootLayout.addView(miniPlayerBar);

        // Bottom navigation is rebuilt from persistent display order and visibility settings.
        navBar = new LinearLayout(this);
        navBar.setOrientation(LinearLayout.HORIZONTAL);
        navBar.setBackgroundColor(Color.TRANSPARENT);
        navBar.setElevation(0f);
        navBar.setPadding(UiHelper.dp(this, 4), UiHelper.dp(this, 2),
                UiHelper.dp(this, 4), UiHelper.dp(this, 10));
        applyResponsiveChrome();
        rebuildBottomNav();
        rootLayout.addView(navBar);

        UiHelper.applySystemBarInsets(rootLayout, topBar, navBar);
        activityContainer = new FrameLayout(this);
        activityContainer.setLayoutParams(new ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        activityContainer.addView(rootLayout, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        if (!welcomeShownThisLaunch) {
            welcomeShownThisLaunch = true;
            welcomeOverlay = buildAndPlayWelcomeOverlay();
            activityContainer.addView(welcomeOverlay, new FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        }
        setContentView(activityContainer);
        rootLayout.requestApplyInsets();
        refreshAtmosPill();
        refreshNavStyle();
        refreshViewModeButton();
        rebuildSubHeader();
        rebuildVisibleRows();
        AppLang.applyToViewTree(this, searchControlRow);
        AppLang.applyToViewTree(this, multiSelectBar);
        if (contentFrame != null) {
            contentFrame.animate().cancel();
            contentFrame.setAlpha(0.78f);
            contentFrame.animate().alpha(1f).setDuration(150).start();
        }
        if (listView != null) {
            listView.post(new Runnable() {
                @Override public void run() { scheduleVideoPreviewIfEligible(); }
            });
        }
        updateMiniPlayerBar();
    }

    private FrameLayout buildAndPlayWelcomeOverlay() {
        final FrameLayout overlay = new FrameLayout(this);
        overlay.setBackgroundColor(Color.BLACK);
        overlay.setClickable(true);
        overlay.setFocusable(true);
        overlay.setElevation(UiHelper.dp(this, 24));

        // Exact match to iPlay Pro welcome overlay: animated logo + rainbow Developer mark
        LinearLayout centerBox = new LinearLayout(this);
        centerBox.setOrientation(LinearLayout.VERTICAL);
        centerBox.setGravity(Gravity.CENTER);
        FrameLayout.LayoutParams cbLp = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.CENTER);
        cbLp.bottomMargin = UiHelper.dp(this, 24);
        centerBox.setLayoutParams(cbLp);

        final ImageView logoIv = UiHelper.makeAppLogoView(this, 90);
        logoIv.setAlpha(0f);
        logoIv.setScaleX(0.55f);
        logoIv.setScaleY(0.55f);
        logoIv.setElevation(UiHelper.dp(this, 10));
        centerBox.addView(logoIv);

        overlay.addView(centerBox);

        final TextView devTv = new TextView(this);
        UiHelper.applyRainbowDevNameWithMark(this, devTv, 15);
        devTv.setTextSize(15f);
        devTv.setTypeface(null, Typeface.BOLD);
        devTv.setLetterSpacing(0.035f);
        devTv.setGravity(Gravity.CENTER);
        final FrameLayout.LayoutParams devLp = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT,
                Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL);
        devLp.bottomMargin = UiHelper.dp(this, 44);
        devTv.setLayoutParams(devLp);
        devTv.setAlpha(0f);
        devTv.setTranslationY(UiHelper.dp(this, 8));
        overlay.addView(devTv);

        overlay.setOnApplyWindowInsetsListener(new View.OnApplyWindowInsetsListener() {
            @Override
            public android.view.WindowInsets onApplyWindowInsets(View v, android.view.WindowInsets insets) {
                int bottom = 0;
                if (Build.VERSION.SDK_INT >= 30) {
                    bottom = insets.getInsets(
                            android.view.WindowInsets.Type.systemBars()
                                    | android.view.WindowInsets.Type.displayCutout()).bottom;
                } else {
                    bottom = insets.getSystemWindowInsetBottom();
                }
                devLp.bottomMargin = bottom + UiHelper.dp(MainActivity.this, 18);
                devTv.setLayoutParams(devLp);
                return insets;
            }
        });

        final boolean[] dismissed = {false};
        final Runnable dismissAction = new Runnable() {
            @Override public void run() {
                if (dismissed[0]) return;
                dismissed[0] = true;
                overlay.animate()
                        .alpha(0f)
                        .scaleX(1.04f)
                        .scaleY(1.04f)
                        .setDuration(300)
                        .setInterpolator(new AccelerateDecelerateInterpolator())
                        .setListener(new AnimatorListenerAdapter() {
                            @Override public void onAnimationEnd(Animator animation) {
                                if (activityContainer != null) {
                                    activityContainer.removeView(overlay);
                                }
                                if (welcomeOverlay == overlay) {
                                    welcomeOverlay = null;
                                }
                                onWelcomeFinished();
                            }
                        })
                        .start();
            }
        };

        overlay.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                overlay.removeCallbacks(dismissAction);
                dismissAction.run();
            }
        });

        overlay.post(new Runnable() {
            @Override public void run() {
                overlay.requestApplyInsets();
                AnimatorSet logoSet = new AnimatorSet();
                logoSet.playTogether(
                        ObjectAnimator.ofFloat(logoIv, View.ALPHA, 0f, 1f),
                        ObjectAnimator.ofFloat(logoIv, View.SCALE_X, 0.55f, 1f),
                        ObjectAnimator.ofFloat(logoIv, View.SCALE_Y, 0.55f, 1f)
                );
                logoSet.setDuration(560);
                logoSet.setInterpolator(new OvershootInterpolator(1.35f));

                AnimatorSet devSet = new AnimatorSet();
                devSet.playTogether(
                        ObjectAnimator.ofFloat(devTv, View.ALPHA, 0f, 0.85f),
                        ObjectAnimator.ofFloat(devTv, View.TRANSLATION_Y, UiHelper.dp(MainActivity.this, 8), 0f)
                );
                devSet.setStartDelay(240);
                devSet.setDuration(420);
                devSet.setInterpolator(new DecelerateInterpolator());

                AnimatorSet master = new AnimatorSet();
                master.playTogether(logoSet, devSet);
                master.start();

                overlay.postDelayed(dismissAction, 1550L);
            }
        });

        return overlay;
    }

    private void updateMiniPlayerBar() {
        if (miniPlayerBar == null) return;
        MusicPlaybackService svc = MusicPlaybackService.getInstance();
        boolean hasLiveSvc = svc != null && svc.hasQueue();
        SettingsStore.AudioSessionState saved = (!hasLiveSvc && settings != null)
                ? settings.getSavedAudioSession() : null;
        if (!hasLiveSvc && (saved == null || saved.uris.isEmpty())) {
            miniPlayerBar.setVisibility(View.GONE);
            return;
        }
        if (miniPlayerBar.getVisibility() != View.VISIBLE) {
            miniPlayerBar.setVisibility(View.VISIBLE);
            miniPlayerBar.setAlpha(0f);
            miniPlayerBar.setTranslationY(UiHelper.dp(this, 12));
            miniPlayerBar.animate().alpha(1f).translationY(0f).setDuration(180).start();
        }
        if (hasLiveSvc) {
            miniTitleTv.setText(svc.getCurrentTitle());
            boolean playing = svc.isPlaying();
            miniSubTv.setText(svc.getCurrentArtist() + (playing ? " • Playing in Background" : " • Paused"));
            miniPlayPauseBtn.setText(playing ? "❚❚" : "▶");
            bindMiniPlayerArtwork(svc.getCachedArtBitmap(), svc.getCurrentTrackUri(),
                    svc.getCurrentAlbumId(), svc.getCurrentArtUrl());
        } else {
            int idx = Math.max(0, Math.min(saved.uris.size() - 1, saved.currentIndex));
            String title = idx < saved.titles.size() ? saved.titles.get(idx) : "Audio";
            String artist = idx < saved.artists.size() ? saved.artists.get(idx) : "iPlay Lite";
            String trackUri = idx < saved.uris.size() ? saved.uris.get(idx) : "";
            long aid = idx < saved.albumIds.size() ? saved.albumIds.get(idx) : 0L;
            String artU = idx < saved.artUrls.size() ? saved.artUrls.get(idx) : "";
            miniTitleTv.setText(title);
            miniSubTv.setText(artist + " • Tap ▶ to Resume");
            miniPlayPauseBtn.setText("▶");
            bindMiniPlayerArtwork(null, trackUri, aid, artU);
        }
    }

    private void bindMiniPlayerArtwork(android.graphics.Bitmap preloaded, String uriStr, long albumId, String artUrl) {
        if (miniArtIv == null) return;
        if (preloaded != null && !preloaded.isRecycled()) {
            miniArtIv.setTag(null);
            miniArtIv.setImageBitmap(preloaded);
            return;
        }
        if (uriStr == null || uriStr.isEmpty()) {
            miniArtIv.setTag(null);
            miniArtIv.setImageResource(R.drawable.ic_brand_logo);
            return;
        }
        VideoItem dummy = new VideoItem();
        dummy.isAudio = true;
        dummy.uriString = uriStr;
        dummy.albumId = albumId;
        dummy.artUrl = artUrl != null ? artUrl : "";
        final String expectedKey = "full:" + uriStr;
        ThumbnailLoader.loadFullArt(MainActivity.this, dummy, miniArtIv, null, new ThumbnailLoader.ArtLoadedCallback() {
            @Override public void onArtLoaded(android.graphics.Bitmap bitmap) {
                if (miniArtIv == null || !expectedKey.equals(miniArtIv.getTag())) return;
                if (bitmap != null && !bitmap.isRecycled()) {
                    miniArtIv.setImageBitmap(bitmap);
                } else {
                    miniArtIv.setImageResource(R.drawable.ic_brand_logo);
                }
            }
        });
    }

    private void showTopThreeDotMenu(View anchor) {
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setBackground(UiHelper.borderedRectPx(
                this, UiHelper.BG_MODAL, UiHelper.BORDER_SUBTLE, 1, 12));
        int padV = UiHelper.dp(this, 6);
        card.setPadding(0, padV, 0, padV);

        final PopupWindow popup = new PopupWindow(
                card, UiHelper.dp(this, 232), ViewGroup.LayoutParams.WRAP_CONTENT, true);
        popup.setOutsideTouchable(true);
        popup.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
        popup.setElevation(UiHelper.dp(this, 8));

        addMenuRowWithIcon(card, UiHelper.makeSettingsGearDrawable(this, 16, UiHelper.ACCENT), "Settings", new Runnable() {
            @Override public void run() {
                popup.dismiss();
                startActivity(new Intent(MainActivity.this, SettingsActivity.class));
            }
        });
        addMenuRow(card, "🎚  Equalizer & 3D Surround", new Runnable() {
            @Override public void run() {
                popup.dismiss();
                DolbyDialogHelper.showDialog(MainActivity.this, atmosEngine, 0, new Runnable() {
                    @Override public void run() { refreshAtmosPill(); }
                });
            }
        });
        addMenuRow(card, "🎨  Change Theme", new Runnable() {
            @Override public void run() {
                popup.dismiss();
                showQuickThemePicker();
            }
        });
        addMenuRow(card, "📊  Library Stats", new Runnable() {
            @Override public void run() {
                popup.dismiss();
                showLibraryStatsDialog();
            }
        });
        addMenuRow(card, "🔄  Rescan Videos & Music", new Runnable() {
            @Override public void run() {
                popup.dismiss();
                reloadLibraryAsync(true);
                Toast.makeText(MainActivity.this, "Rescanning phone storage…", Toast.LENGTH_SHORT).show();
            }
        });
        addMenuRow(card, "📂  Open Video File (.rmvb…)", new Runnable() {
            @Override public void run() {
                popup.dismiss();
                openDocumentPickerForVideo();
            }
        });
        addMenuRow(card, "✨ What's New", new Runnable() {
            @Override public void run() {
                popup.dismiss();
                checkAndShowWhatsNew(true);
            }
        });
        addMenuRow(card, "⬆ Check for Updates", new Runnable() {
            @Override public void run() {
                popup.dismiss();
                UpdateChecker.checkForUpdates(MainActivity.this, true);
            }
        });

        card.addView(UiHelper.makeDivider(this));

        LinearLayout aboutBox = new LinearLayout(this);
        aboutBox.setOrientation(LinearLayout.VERTICAL);
        aboutBox.setPadding(UiHelper.dp(this, 14), UiHelper.dp(this, 7),
                UiHelper.dp(this, 14), UiHelper.dp(this, 4));

        LinearLayout verRow = new LinearLayout(this);
        verRow.setOrientation(LinearLayout.HORIZONTAL);
        verRow.setGravity(Gravity.CENTER_VERTICAL);
        ImageView menuLogoIv = UiHelper.makeAppLogoView(this, 22);
        LinearLayout.LayoutParams mlLp = (LinearLayout.LayoutParams) menuLogoIv.getLayoutParams();
        mlLp.rightMargin = UiHelper.dp(this, 7);
        menuLogoIv.setLayoutParams(mlLp);
        verRow.addView(menuLogoIv);

        TextView verTv = new TextView(this);
        verTv.setText("iPlay Lite v" + UpdateChecker.getInstalledVersionName(this));
        verTv.setTextSize(10.5f);
        verTv.setTypeface(null, Typeface.BOLD);
        verTv.setTextColor(UiHelper.TEXT_PRIMARY);
        verRow.addView(verTv);
        aboutBox.addView(verRow);

        TextView devTv = new TextView(this);
        devTv.setTextSize(10f);
        devTv.setTypeface(null, Typeface.BOLD);
        devTv.setTextColor(UiHelper.TEXT_SECONDARY);
        UiHelper.applyDarkRainbowDevText(devTv, "Developer: Santosh Thakur", "Santosh Thakur");
        devTv.setPadding(0, UiHelper.dp(this, 2), 0, UiHelper.dp(this, 1));
        aboutBox.addView(devTv);

        TextView contactTv = new TextView(this);
        contactTv.setText("Contact Us: skt019@gmail.com");
        contactTv.setTextSize(9.5f);
        contactTv.setTextColor(UiHelper.ACCENT);
        contactTv.setPadding(0, UiHelper.dp(this, 1), 0, UiHelper.dp(this, 2));
        aboutBox.addView(contactTv);
        card.addView(aboutBox);

        popup.showAsDropDown(anchor, 0, UiHelper.dp(this, 4), Gravity.END);
    }

    private void addMenuRow(LinearLayout parent, String label, final Runnable action) {
        TextView tv = new TextView(this);
        tv.setText(label);
        tv.setTextSize(14);
        tv.setTextColor(UiHelper.TEXT_PRIMARY);
        tv.setPadding(UiHelper.dp(this, 14), UiHelper.dp(this, 10),
                UiHelper.dp(this, 14), UiHelper.dp(this, 10));
        tv.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { action.run(); }
        });
        parent.addView(tv);
    }

    private void addMenuRowWithIcon(LinearLayout parent, android.graphics.drawable.Drawable icon, String label, final Runnable action) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(UiHelper.dp(this, 14), UiHelper.dp(this, 10),
                UiHelper.dp(this, 14), UiHelper.dp(this, 10));
        ImageView iv = new ImageView(this);
        iv.setImageDrawable(icon);
        LinearLayout.LayoutParams iLp = new LinearLayout.LayoutParams(
                UiHelper.dp(this, 18), UiHelper.dp(this, 18));
        iLp.rightMargin = UiHelper.dp(this, 10);
        iv.setLayoutParams(iLp);
        row.addView(iv);
        TextView tv = new TextView(this);
        tv.setText(label);
        tv.setTextSize(14);
        tv.setTypeface(null, Typeface.BOLD);
        tv.setTextColor(UiHelper.TEXT_PRIMARY);
        row.addView(tv);
        row.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { action.run(); }
        });
        parent.addView(row);
    }

    private void showQuickThemePicker() {
        UiHelper.showThemeWireframeDialog(this, settings, new Runnable() {
            @Override public void run() {
                appliedTheme = settings.getTheme();
                UiHelper.applyTheme(MainActivity.this);
                buildUi();
                rebuildVisibleRows();
            }
        });
    }

    private void showLibraryStatsDialog() {
        long vidBytes = 0L, musBytes = 0L, privBytes = 0L;
        for (VideoItem v : library.allVideos) vidBytes += Math.max(0L, v.sizeBytes);
        for (VideoItem m : library.allMusic) musBytes += Math.max(0L, m.sizeBytes);
        List<VideoItem> priv = privateVault.getVaultItems();
        for (VideoItem p : priv) privBytes += Math.max(0L, p.sizeBytes);

        int[] favCounts = {0, 0};
        for (PlaylistStore.Playlist p : playlistStore.getAll()) {
            if (PlaylistStore.ID_FAVOURITE.equals(p.id)) {
                favCounts = countFavouriteSplit(p);
                break;
            }
        }
        DolbyAudioEngine.OutputRouteInfo route = atmosEngine.getActiveOutputRoute();
        String msg = "🎬 Total Videos: " + library.allVideos.size() + " (" + VideoItem.formatSize(vidBytes) + ")\n"
                + "♫ Total Music: " + library.allMusic.size() + " (" + VideoItem.formatSize(musBytes) + ")\n"
                + "📁 Video Folders: " + library.folders.size() + "  •  Music Folders: " + library.musicFolders.size() + "\n"
                + "★ Favourites: " + favCounts[0] + " videos, " + favCounts[1] + " music\n"
                + "🔒 Private Vault: " + (privateVault.hasPin() ? "PIN Protected" : "No PIN Set")
                + " (" + priv.size() + " hidden • " + VideoItem.formatSize(privBytes) + ")\n\n"
                + "🎧 Audio Output: " + route.fullStatus + "\n"
                + "⚡ Equalizer & 3D: " + atmosEngine.getSystemSpatialStatus() + "\n"
                + "🛡 Privacy: No Tracking • No Ads";
        new AlertDialog.Builder(this)
                .setTitle("📊 iPlay Lite Library & Audio Stats")
                .setMessage(msg)
                .setPositiveButton("Close", null)
                .show();
    }

    private void refreshAtmosPill() {
        boolean on = atmosEngine.isAtmosEnabled();
        boolean spatialOn = on && atmosEngine.getSurroundStrength() > 0;
        atmosPillTv.setText(on ? (spatialOn ? "🎚 EQ · 3D" : "🎚 " + atmosEngine.getProfile()) : "🎚 EQ OFF");
        if (on) {
            int endCol = UiHelper.blendColor(UiHelper.ACCENT, UiHelper.PURPLE, 0.45f);
            atmosPillTv.setTextColor(UiHelper.contrastTextOn(UiHelper.blendColor(UiHelper.ACCENT, endCol, 0.5f)));
            atmosPillTv.setBackground(UiHelper.makeGradientPill(
                    this, UiHelper.ACCENT, endCol, UiHelper.withAlpha(Color.WHITE, 90), 16));
            atmosPillTv.setElevation(UiHelper.dp(this, 4));
        } else {
            atmosPillTv.setTextColor(UiHelper.TEXT_SECONDARY);
            atmosPillTv.setBackground(UiHelper.borderedRectPx(
                    this, UiHelper.BG_ELEVATED, UiHelper.BORDER_SUBTLE, 1, 16));
            atmosPillTv.setElevation(0f);
        }
    }

    private void switchTab(int tab) {
        switchTabInternal(tab, true);
    }

    private void switchTabInternal(int tab, boolean recordHistory) {
        stopVideoPreview("switch-tab");
        if (multiSelectMode) exitMultiSelectMode();
        if (!visibleNavTabs.contains(tab)) {
            tab = visibleNavTabs.isEmpty() ? TAB_RECENT : visibleNavTabs.get(0);
        }
        if (recordHistory && tab != activeTab) {
            tabHistory.remove(Integer.valueOf(activeTab));
            tabHistory.add(activeTab);
            if (tabHistory.size() > 20) tabHistory.remove(0);
        }
        activeTab = tab;
        openedFolder = null;
        currentTreeFolder = rootFolderNode;
        openedMusicFolder = null;
        openedPlaylist = null;
        privateUnlocked = false;
        if (searchEt != null) {
            searchEt.setHint("Search videos, music, or folders…");
        }
        refreshNavStyle();
        refreshViewModeButton();
        rebuildSubHeader();
        rebuildVisibleRows();
        AppLang.applyToViewTree(this, searchControlRow);
        AppLang.applyToViewTree(this, multiSelectBar);
        if (contentFrame != null) {
            contentFrame.animate().cancel();
            contentFrame.setAlpha(0.78f);
            contentFrame.animate().alpha(1f).setDuration(150).start();
        }
        if (!hasAnyMediaPermission()) {
            permissionBox.setVisibility(View.VISIBLE);
            listView.setVisibility(View.GONE);
            emptyTv.setVisibility(View.GONE);
        }
    }

    private void refreshNavStyle() {
        for (int pos = 0; pos < visibleNavTabs.size(); pos++) {
            if (navTabs[pos] == null || navIcons[pos] == null || navLabels[pos] == null) continue;
            int tabId = visibleNavTabs.get(pos);
            boolean sel = tabId == activeTab;
            navIcons[pos].setSelectedTab(sel);
            navIcons[pos].animate().cancel();
            navIcons[pos].animate().scaleX(sel ? 1.14f : 1.0f).scaleY(sel ? 1.14f : 1.0f).setDuration(140).start();
            navLabels[pos].setTextColor(sel ? UiHelper.ACCENT : UiHelper.TEXT_SECONDARY);
            navLabels[pos].setTypeface(null, sel ? Typeface.BOLD : Typeface.NORMAL);
            navTabs[pos].setBackground(sel
                    ? UiHelper.makeGradientCard(this,
                    UiHelper.withAlpha(UiHelper.ACCENT, UiHelper.isLightTheme(this) ? 45 : 58),
                    UiHelper.withAlpha(UiHelper.PURPLE, UiHelper.isLightTheme(this) ? 35 : 44),
                    UiHelper.ACCENT, 1, 15)
                    : null);
            navTabs[pos].setElevation(sel ? UiHelper.dp(this, 6) : 0f);
        }
        for (int i = visibleNavTabs.size(); i < navTabs.length; i++) {
            if (navTabs[i] != null) {
                navTabs[i].setVisibility(View.GONE);
            }
        }
    }

    private void reloadLibraryAsync(final boolean triggerScan) {
        bgExecutor.execute(new Runnable() {
            @Override
            public void run() {
                if (triggerScan) {
                    MediaRepository.scanCommonFolders(MainActivity.this, new Runnable() {
                        @Override public void run() { loadAndPost(); }
                    });
                } else {
                    loadAndPost();
                }
            }
        });
    }

    private void loadAndPost() {
        final MediaRepository.LibraryData loaded = MediaRepository.loadLibrary(
                MainActivity.this, settings.isShowShortClips());
        mainHandler.post(new Runnable() {
            @Override
            public void run() {
                hasLoadedLibrary = true;
                library = loaded;
                rebuildFolderTree();
                subtitleTv.setText(library.allVideos.size() + " videos • "
                        + library.allMusic.size() + " music • "
                        + library.folders.size() + " folders");
                if (openedFolder != null) {
                    FolderItem matched = null;
                    for (FolderItem f : getFlatFolderListForFilter()) {
                        if (f.key.equals(openedFolder.key)) { matched = f; break; }
                    }
                    openedFolder = matched;
                }
                if (openedMusicFolder != null) {
                    FolderItem matched = null;
                    for (FolderItem f : library.musicFolders) {
                        if (f.key.equals(openedMusicFolder.key)) { matched = f; break; }
                    }
                    openedMusicFolder = matched;
                }
                if (openedPlaylist != null) {
                    PlaylistStore.Playlist matched = null;
                    for (PlaylistStore.Playlist p : buildAllPlaylistCards()) {
                        if (p.id.equals(openedPlaylist.id)) { matched = p; break; }
                    }
                    openedPlaylist = matched;
                }
                rebuildSubHeader();
                rebuildVisibleRows();
            }
        });
    }

    private void rebuildSubHeader() {
        subHeaderBox.removeAllViews();
        if (searchEt != null) {
            if (activeTab == TAB_MUSIC) searchEt.setHint(AppLang.tr(this, "Search songs, artists, or albums…"));
            else if (activeTab == TAB_FOLDERS) searchEt.setHint(AppLang.tr(this, "Search folders or media…"));
            else if (activeTab == TAB_PLAYLISTS) searchEt.setHint(AppLang.tr(this, "Search playlists or media…"));
            else searchEt.setHint(AppLang.tr(this, "Search videos, music, or folders…"));
        }

        if (activeTab == TAB_RECENT) {
            LinearLayout chips = new LinearLayout(this);
            chips.setOrientation(LinearLayout.HORIZONTAL);
            String[] fLabels = {"All Recent", "Downloads", "7 Days", "Today"};
            for (int i = 0; i < 4; i++) {
                final int idx = i;
                TextView p = UiHelper.makePill(this, AppLang.tr(this, fLabels[i]), recentFilter == idx);
                LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                        0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
                if (i > 0) lp.leftMargin = UiHelper.dp(this, 6);
                p.setLayoutParams(lp);
                p.setOnClickListener(new View.OnClickListener() {
                    @Override public void onClick(View v) {
                        recentFilter = idx;
                        rebuildSubHeader();
                        rebuildVisibleRows();
                    }
                });
                chips.addView(p);
            }
            subHeaderBox.addView(chips);
            String title = recentFilter == RECENT_DOWNLOADS ? "Downloaded Videos"
                    : (recentFilter == RECENT_7D ? "Last 7 Days"
                    : (recentFilter == RECENT_TODAY ? "Added Today" : "Recent Videos"));
            addPlayAllStrip(title, getFilteredRecentVideos());

        } else if (activeTab == TAB_FOLDERS) {
            final boolean hierarchy = settings.isFolderHierarchyEnabled();
            if (hierarchy && currentTreeFolder != null && currentTreeFolder != rootFolderNode) {
                List<VideoItem> directOrSub = getFilteredTreeDirectMedia(currentTreeFolder);
                List<VideoItem> playList = !directOrSub.isEmpty() ? directOrSub
                        : filterItemsBySearch(currentTreeFolder.collectAllMediaRecursive());
                String upLabel = (currentTreeFolder.parent != null && currentTreeFolder.parent != rootFolderNode)
                        ? "← " + currentTreeFolder.parent.name
                        : "← Up";
                FolderItem displayNode = new FolderItem(
                        currentTreeFolder.key,
                        buildTreeBreadcrumb(currentTreeFolder),
                        currentTreeFolder.path);
                displayNode.totalVideoCount = currentTreeFolder.totalVideoCount;
                displayNode.totalAudioCount = currentTreeFolder.totalAudioCount;
                for (VideoItem vi : playList) displayNode.videos.add(vi);
                addFolderBreadcrumb(upLabel, displayNode, playList, new Runnable() {
                    @Override public void run() {
                        currentTreeFolder = (currentTreeFolder.parent != null)
                                ? currentTreeFolder.parent : rootFolderNode;
                        if (listView != null) listView.setSelection(0);
                        rebuildSubHeader();
                        rebuildVisibleRows();
                    }
                });
                addFolderModeAndFilterStrip(hierarchy);
                addFolderSortChips();
            } else if (!hierarchy && openedFolder != null) {
                addFolderBreadcrumb("← Folders", openedFolder, getFilteredFolderVideos(), new Runnable() {
                    @Override public void run() {
                        openedFolder = null;
                        rebuildSubHeader();
                        rebuildVisibleRows();
                    }
                });
                addFolderModeAndFilterStrip(false);
                addFolderSortChips();
            } else {
                boolean allFiles = MediaRepository.hasAllFilesAccess(this);
                int topCount = hierarchy
                        ? (rootFolderNode != null ? rootFolderNode.subfolders.size() : 0)
                        : getFlatFolderListForFilter().size();
                String heroTitle = hierarchy
                        ? ("Folders • " + topCount + " Top Folders")
                        : ("All Folders • " + topCount);
                String heroSub = library.allVideos.size() + " videos • "
                        + library.allMusic.size() + " audio • "
                        + (hierarchy ? "Tap to browse subfolders" : "Flat folder view");
                addProHeroCard("📁",
                        heroTitle,
                        heroSub,
                        UiHelper.withAlpha(UiHelper.ACCENT, UiHelper.isLightTheme(this) ? 35 : 46),
                        UiHelper.withAlpha(UiHelper.PURPLE, UiHelper.isLightTheme(this) ? 28 : 34),
                        UiHelper.ACCENT,
                        "📂 Add Folder", new Runnable() {
                            @Override public void run() { openSafFolderPicker(); }
                        },
                        allFiles ? "📄 Open File" : "🔓 .rmvb Access", new Runnable() {
                            @Override public void run() {
                                if (MediaRepository.hasAllFilesAccess(MainActivity.this)) {
                                    openDocumentPickerForVideo();
                                } else {
                                    requestAllFilesAccess();
                                }
                            }
                        });
                addFolderModeAndFilterStrip(hierarchy);
                addFolderSortChips();
            }

        } else if (activeTab == TAB_MUSIC) {
            if (openedMusicFolder != null) {
                addFolderBreadcrumb("← Music Folders", openedMusicFolder, getFilteredMusicFolderItems(), new Runnable() {
                    @Override public void run() {
                        openedMusicFolder = null;
                        rebuildSubHeader();
                        rebuildVisibleRows();
                    }
                });
            } else {
                addProHeroCard("🎧",
                        "Audio Studio • 7.1 Atmos",
                        library.allMusic.size() + " tracks • Rich HD playback",
                        UiHelper.withAlpha(UiHelper.PURPLE, UiHelper.isLightTheme(this) ? 36 : 52),
                        UiHelper.withAlpha(UiHelper.ACCENT, UiHelper.isLightTheme(this) ? 30 : 42),
                        UiHelper.PURPLE,
                        "🔀 Shuffle", new Runnable() {
                            @Override public void run() {
                                List<VideoItem> list = getFilteredMusicItems();
                                if (list.isEmpty()) {
                                    Toast.makeText(MainActivity.this, "No music tracks in view", Toast.LENGTH_SHORT).show();
                                    return;
                                }
                                List<VideoItem> shuf = new ArrayList<>(list);
                                Collections.shuffle(shuf);
                                openPlayer(shuf, 0);
                            }
                        },
                        "▶ Play All", new Runnable() {
                            @Override public void run() {
                                List<VideoItem> list = getFilteredMusicItems();
                                if (list.isEmpty()) {
                                    Toast.makeText(MainActivity.this, "No music tracks in view", Toast.LENGTH_SHORT).show();
                                    return;
                                }
                                openPlayer(list, 0);
                            }
                        });
                HorizontalScrollView chipScroll = new HorizontalScrollView(this);
                chipScroll.setHorizontalScrollBarEnabled(false);
                LinearLayout.LayoutParams csLp = new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                csLp.topMargin = UiHelper.dp(this, 8);
                chipScroll.setLayoutParams(csLp);
                LinearLayout chips = new LinearLayout(this);
                chips.setOrientation(LinearLayout.HORIZONTAL);
                String[] mLabels = {"All Songs", "Artists", "Albums", "Recent", "Downloads", "Folders", "★ Favourites"};
                for (int i = 0; i < mLabels.length; i++) {
                    final int idx = i;
                    TextView p = UiHelper.makePill(this, mLabels[i], musicFilter == idx);
                    LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                            ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                    if (i > 0) lp.leftMargin = UiHelper.dp(this, 6);
                    p.setLayoutParams(lp);
                    p.setOnClickListener(new View.OnClickListener() {
                        @Override public void onClick(View v) {
                            musicFilter = idx;
                            rebuildSubHeader();
                            rebuildVisibleRows();
                        }
                    });
                    chips.addView(p);
                }
                chipScroll.addView(chips);
                subHeaderBox.addView(chipScroll);
                if (musicFilter != MUSIC_FOLDERS) {
                    String title;
                    if (musicFilter == MUSIC_DOWNLOADS) title = "Downloaded Music";
                    else if (musicFilter == MUSIC_RECENT) title = "Recent Music";
                    else if (musicFilter == MUSIC_ARTISTS) title = "By Artist";
                    else if (musicFilter == MUSIC_ALBUMS) title = "By Album";
                    else if (musicFilter == MUSIC_FAVS) title = "Favourite Music";
                    else title = "All Music";
                    addPlayAllStrip(title, getFilteredMusicItems());
                }
            }

        } else if (activeTab == TAB_PLAYLISTS) {
            if (openedPlaylist != null) {
                final boolean isPrivate = PlaylistStore.ID_PRIVATE.equals(openedPlaylist.id);
                final boolean isFavourite = PlaylistStore.ID_FAVOURITE.equals(openedPlaylist.id);
                LinearLayout bar = new LinearLayout(this);
                bar.setOrientation(LinearLayout.HORIZONTAL);
                bar.setGravity(Gravity.CENTER_VERTICAL);

                TextView back = UiHelper.makePill(this, "← Playlists", false);
                back.setOnClickListener(new View.OnClickListener() {
                    @Override public void onClick(View v) {
                        openedPlaylist = null;
                        privateUnlocked = false;
                        rebuildSubHeader();
                        rebuildVisibleRows();
                    }
                });
                bar.addView(back);

                TextView pname = new TextView(this);
                pname.setText(isPrivate ? "🔒 Private" : (isFavourite ? "★ Favourite" : openedPlaylist.name));
                pname.setTextColor(UiHelper.TEXT_PRIMARY);
                pname.setTextSize(15);
                pname.setTypeface(null, Typeface.BOLD);
                pname.setSingleLine(true);
                LinearLayout.LayoutParams pnLp = new LinearLayout.LayoutParams(
                        0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
                pnLp.leftMargin = UiHelper.dp(this, 8);
                pname.setLayoutParams(pnLp);
                bar.addView(pname);

                TextView addBtn = UiHelper.makePill(this, isPrivate ? "+ Add Videos" : "+ Add", false);
                addBtn.setVisibility(openedPlaylist.isSmart ? View.GONE : View.VISIBLE);
                addBtn.setOnClickListener(new View.OnClickListener() {
                    @Override public void onClick(View v) {
                        if (isPrivate) showAddVideosToPrivateDialog();
                        else showAddMediaToPlaylistDialog(openedPlaylist);
                    }
                });
                bar.addView(addBtn);

                TextView playBtn = UiHelper.makePill(this, "▶ Play", true);
                LinearLayout.LayoutParams pbLp = new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                pbLp.leftMargin = UiHelper.dp(this, 6);
                playBtn.setLayoutParams(pbLp);
                playBtn.setOnClickListener(new View.OnClickListener() {
                    @Override public void onClick(View v) { openPlayer(getPlaylistMedia(openedPlaylist), 0); }
                });
                bar.addView(playBtn);
                subHeaderBox.addView(bar);

                if (isFavourite) {
                    int[] counts = countFavouriteSplit(openedPlaylist);
                    LinearLayout favRow = new LinearLayout(this);
                    favRow.setOrientation(LinearLayout.HORIZONTAL);
                    LinearLayout.LayoutParams frLp = new LinearLayout.LayoutParams(
                            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                    frLp.topMargin = UiHelper.dp(this, 8);
                    favRow.setLayoutParams(frLp);

                    TextView vidTab = UiHelper.makePill(this, "🎬 Videos (" + counts[0] + ")",
                            favFilter == FAV_FILTER_VIDEO);
                    LinearLayout.LayoutParams vl = new LinearLayout.LayoutParams(
                            0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
                    vl.rightMargin = UiHelper.dp(this, 6);
                    vidTab.setLayoutParams(vl);
                    vidTab.setOnClickListener(new View.OnClickListener() {
                        @Override public void onClick(View v) {
                            favFilter = FAV_FILTER_VIDEO;
                            rebuildSubHeader();
                            rebuildVisibleRows();
                        }
                    });
                    favRow.addView(vidTab);

                    TextView musTab = UiHelper.makePill(this, "♫ Music (" + counts[1] + ")",
                            favFilter == FAV_FILTER_MUSIC);
                    musTab.setLayoutParams(new LinearLayout.LayoutParams(
                            0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
                    musTab.setOnClickListener(new View.OnClickListener() {
                        @Override public void onClick(View v) {
                            favFilter = FAV_FILTER_MUSIC;
                            rebuildSubHeader();
                            rebuildVisibleRows();
                        }
                    });
                    favRow.addView(musTab);
                    subHeaderBox.addView(favRow);
                }

                if (isPrivate) {
                    LinearLayout privActions = new LinearLayout(this);
                    privActions.setOrientation(LinearLayout.HORIZONTAL);
                    LinearLayout.LayoutParams paLp = new LinearLayout.LayoutParams(
                            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                    paLp.topMargin = UiHelper.dp(this, 8);
                    privActions.setLayoutParams(paLp);

                    TextView lockBtn = UiHelper.makePill(this, "🔒 Lock Now", false);
                    LinearLayout.LayoutParams lbLp = new LinearLayout.LayoutParams(
                            0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
                    lbLp.rightMargin = UiHelper.dp(this, 6);
                    lockBtn.setLayoutParams(lbLp);
                    lockBtn.setOnClickListener(new View.OnClickListener() {
                        @Override public void onClick(View v) { lockPrivateVault(); }
                    });
                    privActions.addView(lockBtn);

                    TextView pinBtn = UiHelper.makePill(this, "🔑 Change 4-Digit PIN", false);
                    pinBtn.setLayoutParams(new LinearLayout.LayoutParams(
                            0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
                    pinBtn.setOnClickListener(new View.OnClickListener() {
                        @Override public void onClick(View v) {
                            showSetPinDialog(true, null);
                        }
                    });
                    privActions.addView(pinBtn);
                    subHeaderBox.addView(privActions);
                }
            } else {
                addProHeroCard("★",
                        "Collections & Vault",
                        playlistStore.getAll().size() + " playlists • 4-Digit PIN Private Vault",
                        UiHelper.withAlpha(UiHelper.AMBER, UiHelper.isLightTheme(this) ? 35 : 46),
                        UiHelper.withAlpha(UiHelper.PURPLE, UiHelper.isLightTheme(this) ? 30 : 40),
                        UiHelper.AMBER,
                        "+ New Playlist", new Runnable() {
                            @Override public void run() { showCreatePlaylistDialog(null); }
                        },
                        null, null);
            }

        } else if (activeTab == TAB_ALL) {
            LinearLayout chips = new LinearLayout(this);
            chips.setOrientation(LinearLayout.HORIZONTAL);
            String[] sLabels = {"Newest", "Name", "Size", "Duration"};
            for (int i = 0; i < 4; i++) {
                final int idx = i;
                TextView p = UiHelper.makePill(this, sLabels[i], allSort == idx);
                LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                        0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
                if (i > 0) lp.leftMargin = UiHelper.dp(this, 6);
                p.setLayoutParams(lp);
                p.setOnClickListener(new View.OnClickListener() {
                    @Override public void onClick(View v) {
                        allSort = idx;
                        if (settings != null) settings.setDefaultAllVideoSort(idx);
                        rebuildSubHeader();
                        rebuildVisibleRows();
                    }
                });
                chips.addView(p);
            }
            subHeaderBox.addView(chips);
            addPlayAllStrip("All Videos", getFilteredAllVideos());
            if (Build.VERSION.SDK_INT >= 30 && !MediaRepository.hasAllFilesAccess(this)) {
                addLegacyFormatAccessStrip();
            }
        }
    }

    private void addFolderBreadcrumb(String backLabel, FolderItem folder, final List<VideoItem> items, final Runnable onBack) {
        LinearLayout bar = new LinearLayout(this);
        bar.setOrientation(LinearLayout.HORIZONTAL);
        bar.setGravity(Gravity.CENTER_VERTICAL);

        TextView back = UiHelper.makePill(this, backLabel, false);
        back.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { onBack.run(); }
        });
        bar.addView(back);

        LinearLayout nameCol = new LinearLayout(this);
        nameCol.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams fnLp = new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        fnLp.leftMargin = UiHelper.dp(this, 10);
        fnLp.rightMargin = UiHelper.dp(this, 8);
        nameCol.setLayoutParams(fnLp);

        String rawName = folder.name != null ? folder.name : "Folder";
        String parentTrail = "";
        String currentLeaf = rawName;
        int lastSep = rawName.lastIndexOf(" › ");
        if (lastSep > 0) {
            parentTrail = rawName.substring(0, lastSep);
            currentLeaf = rawName.substring(lastSep + 3);
        }
        if (!parentTrail.isEmpty()) {
            TextView pathTv = new TextView(this);
            pathTv.setText(parentTrail);
            pathTv.setTextColor(UiHelper.TEXT_SECONDARY);
            pathTv.setTextSize(10.5f);
            pathTv.setSingleLine(true);
            pathTv.setEllipsize(TextUtils.TruncateAt.START);
            nameCol.addView(pathTv);
        }

        TextView fname = new TextView(this);
        int count = items != null ? items.size() : folder.videos.size();
        fname.setText(currentLeaf + " (" + count + ")");
        fname.setTextColor(UiHelper.TEXT_PRIMARY);
        fname.setTextSize(14.5f);
        fname.setTypeface(null, Typeface.BOLD);
        fname.setMaxLines(2);
        fname.setEllipsize(TextUtils.TruncateAt.END);
        nameCol.addView(fname);
        bar.addView(nameCol);

        TextView playBtn = UiHelper.makePill(this, "▶ Play All", true);
        playBtn.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { openPlayer(items, 0); }
        });
        if (items != null && !items.isEmpty() && canShowMultiSelectForCurrentTab()) {
            TextView selBtn = UiHelper.makePill(this, "☑ Select", false);
            selBtn.setTextSize(10.5f);
            LinearLayout.LayoutParams sLp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            sLp.rightMargin = UiHelper.dp(this, 6);
            selBtn.setLayoutParams(sLp);
            selBtn.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) { enterMultiSelectMode(null); }
            });
            bar.addView(selBtn);
        }
        bar.addView(playBtn);
        subHeaderBox.addView(bar);
    }

    private void addProHeroCard(String icon, String title, String subtitle,
                                int startTint, int endTint, int accentTint,
                                String cta1Label, final Runnable cta1Action,
                                String cta2Label, final Runnable cta2Action) {
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.HORIZONTAL);
        card.setGravity(Gravity.CENTER_VERTICAL);
        card.setBackground(UiHelper.makeGradientCard(
                this,
                UiHelper.blendColor(UiHelper.BG_CARD, startTint, 0.45f),
                UiHelper.blendColor(UiHelper.BG_ELEVATED, endTint, 0.45f),
                UiHelper.blendColor(UiHelper.BORDER_SUBTLE, accentTint, 0.45f),
                1, 15));
        card.setElevation(UiHelper.dp(this, 1));
        card.setPadding(UiHelper.dp(this, 8), UiHelper.dp(this, 7),
                UiHelper.dp(this, 8), UiHelper.dp(this, 7));

        TextView iconTv = new TextView(this);
        iconTv.setText(icon);
        iconTv.setTextSize(16);
        iconTv.setGravity(Gravity.CENTER);
        iconTv.setBackground(UiHelper.makeGradientPill(
                this,
                UiHelper.withAlpha(accentTint, UiHelper.isLightTheme(this) ? 45 : 65),
                UiHelper.withAlpha(UiHelper.PURPLE, UiHelper.isLightTheme(this) ? 30 : 48),
                UiHelper.withAlpha(accentTint, 120), 12));
        iconTv.setLayoutParams(new LinearLayout.LayoutParams(
                UiHelper.dp(this, 34), UiHelper.dp(this, 34)));
        card.addView(iconTv);

        LinearLayout textCol = new LinearLayout(this);
        textCol.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams tcLp = new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        tcLp.leftMargin = UiHelper.dp(this, 10);
        tcLp.rightMargin = UiHelper.dp(this, 6);
        textCol.setLayoutParams(tcLp);

        TextView titleTv = new TextView(this);
        titleTv.setText(title);
        titleTv.setTextColor(UiHelper.TEXT_PRIMARY);
        titleTv.setTextSize(12.5f);
        titleTv.setTypeface(null, Typeface.BOLD);
        titleTv.setSingleLine(true);
        textCol.addView(titleTv);

        TextView subTv = new TextView(this);
        subTv.setText(subtitle);
        subTv.setTextColor(UiHelper.TEXT_SECONDARY);
        subTv.setTextSize(9.5f);
        subTv.setSingleLine(true);
        subTv.setEllipsize(TextUtils.TruncateAt.END);
        textCol.addView(subTv);
        card.addView(textCol);

        if (cta1Label != null && cta1Action != null) {
            TextView b1 = UiHelper.makePill(this, cta1Label, true);
            b1.setTextSize(10.5f);
            b1.setPadding(UiHelper.dp(this, 9), UiHelper.dp(this, 5), UiHelper.dp(this, 9), UiHelper.dp(this, 5));
            b1.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) { cta1Action.run(); }
            });
            card.addView(b1);
        }
        if (cta2Label != null && cta2Action != null) {
            TextView b2 = UiHelper.makePill(this, cta2Label, false);
            b2.setTextSize(10.5f);
            b2.setPadding(UiHelper.dp(this, 9), UiHelper.dp(this, 5), UiHelper.dp(this, 9), UiHelper.dp(this, 5));
            LinearLayout.LayoutParams b2Lp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            b2Lp.leftMargin = UiHelper.dp(this, 5);
            b2.setLayoutParams(b2Lp);
            b2.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) { cta2Action.run(); }
            });
            card.addView(b2);
        }
        subHeaderBox.addView(card);
    }

    private void addPlayAllStrip(String label, final List<VideoItem> list) {
        LinearLayout strip = new LinearLayout(this);
        strip.setOrientation(LinearLayout.HORIZONTAL);
        strip.setGravity(Gravity.CENTER_VERTICAL);
        strip.setBackground(UiHelper.borderedRectPx(
                this, UiHelper.BG_ELEVATED, UiHelper.BORDER_SUBTLE, 1, 13));
        strip.setElevation(UiHelper.dp(this, 2));
        strip.setPadding(UiHelper.dp(this, 10), UiHelper.dp(this, 6),
                UiHelper.dp(this, 8), UiHelper.dp(this, 6));
        LinearLayout.LayoutParams sLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        sLp.topMargin = UiHelper.dp(this, 8);
        strip.setLayoutParams(sLp);

        TextView countTv = new TextView(this);
        countTv.setText(label + " • " + list.size() + " items");
        countTv.setTextColor(UiHelper.TEXT_PRIMARY);
        countTv.setTextSize(12);
        countTv.setTypeface(null, Typeface.BOLD);
        countTv.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        strip.addView(countTv);

        if (!list.isEmpty()) {
            if (canShowMultiSelectForCurrentTab()) {
                TextView selBtn = UiHelper.makePill(this, "☑ Select", false);
                selBtn.setTextSize(11);
                selBtn.setPadding(UiHelper.dp(this, 9), UiHelper.dp(this, 4), UiHelper.dp(this, 9), UiHelper.dp(this, 4));
                LinearLayout.LayoutParams slLp = new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                slLp.rightMargin = UiHelper.dp(this, 6);
                selBtn.setLayoutParams(slLp);
                selBtn.setOnClickListener(new View.OnClickListener() {
                    @Override public void onClick(View v) { enterMultiSelectMode(null); }
                });
                strip.addView(selBtn);
            }
            TextView shufBtn = UiHelper.makePill(this, "🔀", false);
            shufBtn.setTextSize(11);
            shufBtn.setPadding(UiHelper.dp(this, 9), UiHelper.dp(this, 4), UiHelper.dp(this, 9), UiHelper.dp(this, 4));
            LinearLayout.LayoutParams shLp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            shLp.rightMargin = UiHelper.dp(this, 6);
            shufBtn.setLayoutParams(shLp);
            shufBtn.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) {
                    List<VideoItem> copy = new ArrayList<>(list);
                    Collections.shuffle(copy);
                    openPlayer(copy, 0);
                }
            });
            strip.addView(shufBtn);

            TextView playAll = UiHelper.makePill(this, "▶ Play All", true);
            playAll.setTextSize(11);
            playAll.setPadding(UiHelper.dp(this, 10), UiHelper.dp(this, 4), UiHelper.dp(this, 10), UiHelper.dp(this, 4));
            playAll.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) { openPlayer(list, 0); }
            });
            strip.addView(playAll);
        }
        subHeaderBox.addView(strip);
    }

    private List<VideoItem> getFilteredRecentVideos() {
        List<VideoItem> source = (recentFilter == RECENT_DOWNLOADS)
                ? library.recentDownloads : library.recentVideos;
        long nowSec = System.currentTimeMillis() / 1000L;
        List<VideoItem> out = new ArrayList<>();
        for (VideoItem v : source) {
            long t = Math.max(v.dateAddedSec, v.dateModifiedSec);
            if (recentFilter == RECENT_7D && (nowSec - t) > 7L * 86400L) continue;
            if (recentFilter == RECENT_TODAY && (nowSec - t) > 86400L) continue;
            if (matchesSearch(v)) out.add(v);
        }
        return out;
    }

    private void rebuildFolderTree() {
        String prevKey = (currentTreeFolder != null) ? currentTreeFolder.key : null;
        rootFolderNode = MediaRepository.buildFolderTree(library, folderMediaFilter);
        if (prevKey != null) {
            FolderItem restored = MediaRepository.findFolderNodeByKey(rootFolderNode, prevKey);
            currentTreeFolder = (restored != null) ? restored : rootFolderNode;
        } else {
            currentTreeFolder = rootFolderNode;
        }
    }

    private List<FolderItem> getFlatFolderListForFilter() {
        if (folderMediaFilter == 1) return library.folders;
        if (folderMediaFilter == 2) return library.musicFolders;
        return library.allMediaFolders;
    }

    private String buildTreeBreadcrumb(FolderItem node) {
        if (node == null) return "Folders";
        List<String> parts = new ArrayList<>();
        FolderItem cur = node;
        while (cur != null && cur != rootFolderNode) {
            parts.add(0, cur.name);
            cur = cur.parent;
        }
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < parts.size(); i++) {
            if (i > 0) sb.append(" › ");
            sb.append(parts.get(i));
        }
        return sb.length() > 0 ? sb.toString() : "Folders";
    }

    private void addFolderModeAndFilterStrip(final boolean hierarchy) {
        HorizontalScrollView scroll = new HorizontalScrollView(this);
        scroll.setHorizontalScrollBarEnabled(false);
        LinearLayout.LayoutParams sLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        sLp.topMargin = UiHelper.dp(this, 7);
        scroll.setLayoutParams(sLp);

        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);

        String[] mLabels = {"All (Vid+Audio)", "🎬 Videos", "♫ Audio"};
        for (int i = 0; i < mLabels.length; i++) {
            final int idx = i;
            TextView pill = UiHelper.makePill(this, mLabels[i], folderMediaFilter == idx);
            pill.setTextSize(10.5f);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            if (i > 0) lp.leftMargin = UiHelper.dp(this, 6);
            pill.setLayoutParams(lp);
            pill.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) {
                    if (folderMediaFilter == idx) return;
                    folderMediaFilter = idx;
                    settings.setFolderMediaFilter(idx);
                    rebuildFolderTree();
                    rebuildSubHeader();
                    rebuildVisibleRows();
                }
            });
            row.addView(pill);
        }

        TextView modeToggle = UiHelper.makePill(
                this, hierarchy ? "🌲 Hierarchy" : "▤ Flat List", true);
        modeToggle.setTextSize(10.5f);
        LinearLayout.LayoutParams mtLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        mtLp.leftMargin = UiHelper.dp(this, 8);
        modeToggle.setLayoutParams(mtLp);
        modeToggle.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                boolean next = !settings.isFolderHierarchyEnabled();
                settings.setFolderHierarchyEnabled(next);
                openedFolder = null;
                currentTreeFolder = rootFolderNode;
                if (listView != null) listView.setSelection(0);
                rebuildSubHeader();
                rebuildVisibleRows();
                Toast.makeText(MainActivity.this,
                        next ? "Folder Hierarchy View" : "Flat Folder List View",
                        Toast.LENGTH_SHORT).show();
            }
        });
        row.addView(modeToggle);
        scroll.addView(row);
        subHeaderBox.addView(scroll);
    }

    private List<VideoItem> filterItemsBySearch(List<VideoItem> source) {
        List<VideoItem> out = new ArrayList<>();
        for (VideoItem v : source) {
            if (matchesSearch(v)) out.add(v);
        }
        return out;
    }

    private void addFolderSortChips() {
        LinearLayout chips = new LinearLayout(this);
        chips.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams cLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        cLp.topMargin = UiHelper.dp(this, 6);
        chips.setLayoutParams(cLp);
        String[] sLabels = {"Latest", "Name A–Z", "Most Items"};
        for (int i = 0; i < 3; i++) {
            final int idx = i;
            TextView p = UiHelper.makePill(this, sLabels[i], folderSort == idx);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                    0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
            if (i > 0) lp.leftMargin = UiHelper.dp(this, 6);
            p.setLayoutParams(lp);
            p.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) {
                    folderSort = idx;
                    if (settings != null) settings.setDefaultFolderSort(idx);
                    rebuildSubHeader();
                    rebuildVisibleRows();
                }
            });
            chips.addView(p);
        }
        subHeaderBox.addView(chips);
    }

    private void sortSubfolderMedia(List<VideoItem> list) {
        Collections.sort(list, new Comparator<VideoItem>() {
            @Override public int compare(VideoItem a, VideoItem b) {
                if (a.isAudio != b.isAudio) return a.isAudio ? 1 : -1;
                if (folderSort == FOLDER_SORT_NAME) {
                    return a.title.compareToIgnoreCase(b.title);
                }
                if (folderSort == FOLDER_SORT_COUNT) {
                    int sz = Long.compare(b.sizeBytes, a.sizeBytes);
                    if (sz != 0) return sz;
                }
                long ta = Math.max(a.dateAddedSec, a.dateModifiedSec);
                long tb = Math.max(b.dateAddedSec, b.dateModifiedSec);
                int dt = Long.compare(tb, ta);
                return dt != 0 ? dt : a.title.compareToIgnoreCase(b.title);
            }
        });
    }

    private List<VideoItem> getFilteredTreeDirectMedia(FolderItem node) {
        if (node == null) return Collections.emptyList();
        List<VideoItem> out = new ArrayList<>();
        for (VideoItem v : node.videos) {
            if (folderMediaFilter == 1 && v.isAudio) continue;
            if (folderMediaFilter == 2 && !v.isAudio) continue;
            if (matchesSearch(v)) out.add(v);
        }
        sortSubfolderMedia(out);
        return out;
    }

    private List<VideoItem> getFilteredFolderVideos() {
        if (openedFolder == null) return Collections.emptyList();
        List<VideoItem> out = new ArrayList<>();
        for (VideoItem v : openedFolder.videos) {
            if (folderMediaFilter == 1 && v.isAudio) continue;
            if (folderMediaFilter == 2 && !v.isAudio) continue;
            if (matchesSearch(v)) out.add(v);
        }
        sortSubfolderMedia(out);
        return out;
    }

    private List<VideoItem> getFilteredMusicItems() {
        List<VideoItem> source = (musicFilter == MUSIC_DOWNLOADS) ? library.musicDownloads
                : (musicFilter == MUSIC_RECENT ? library.recentMusic : library.allMusic);
        List<VideoItem> out = new ArrayList<>();
        boolean onlyFavMusic = (musicFilter == MUSIC_FAVS);
        for (VideoItem m : source) {
            if (onlyFavMusic && !isInFavourite(m.uriString)) continue;
            if (matchesSearch(m)) out.add(m);
        }
        if (musicFilter == MUSIC_ALL) {
            Collections.sort(out, new Comparator<VideoItem>() {
                @Override public int compare(VideoItem a, VideoItem b) {
                    return a.title.compareToIgnoreCase(b.title);
                }
            });
        } else if (musicFilter == MUSIC_ARTISTS) {
            Collections.sort(out, new Comparator<VideoItem>() {
                @Override public int compare(VideoItem a, VideoItem b) {
                    String aa = a.artist != null ? a.artist : "";
                    String ba = b.artist != null ? b.artist : "";
                    int c = aa.compareToIgnoreCase(ba);
                    return c != 0 ? c : a.title.compareToIgnoreCase(b.title);
                }
            });
        } else if (musicFilter == MUSIC_ALBUMS) {
            Collections.sort(out, new Comparator<VideoItem>() {
                @Override public int compare(VideoItem a, VideoItem b) {
                    String aa = a.album != null ? a.album : "";
                    String ba = b.album != null ? b.album : "";
                    int c = aa.compareToIgnoreCase(ba);
                    return c != 0 ? c : a.title.compareToIgnoreCase(b.title);
                }
            });
        }
        return out;
    }

    private List<VideoItem> getFilteredMusicFolderItems() {
        if (openedMusicFolder == null) return Collections.emptyList();
        List<VideoItem> out = new ArrayList<>();
        for (VideoItem m : openedMusicFolder.videos) {
            if (matchesSearch(m)) out.add(m);
        }
        return out;
    }

    private List<VideoItem> getSmartMovies() {
        List<VideoItem> out = new ArrayList<>();
        long minDurMs = 20L * 60L * 1000L;
        for (VideoItem v : library.recentVideos) {
            if (v.durationMs >= minDurMs && matchesSearch(v)) out.add(v);
        }
        return out;
    }

    private List<VideoItem> getSmartShorts() {
        List<VideoItem> out = new ArrayList<>();
        long maxDurMs = 2L * 60L * 1000L;
        for (VideoItem v : library.recentVideos) {
            if (v.durationMs > 0L && v.durationMs <= maxDurMs && matchesSearch(v)) out.add(v);
        }
        return out;
    }

    private List<PlaylistStore.Playlist> buildAllPlaylistCards() {
        List<PlaylistStore.Playlist> stored = playlistStore.getAll();
        List<PlaylistStore.Playlist> ordered = new ArrayList<>();

        PlaylistStore.Playlist fav = null;
        List<PlaylistStore.Playlist> others = new ArrayList<>();
        for (PlaylistStore.Playlist p : stored) {
            if (PlaylistStore.ID_FAVOURITE.equals(p.id)) {
                int[] counts = countFavouriteSplit(p);
                p.subtitle = counts[0] + " videos • " + counts[1] + " music";
                fav = p;
            } else {
                others.add(p);
            }
        }
        if (fav != null) ordered.add(fav);

        PlaylistStore.Playlist movie = new PlaylistStore.Playlist();
        movie.id = PlaylistStore.ID_MOVIE;
        movie.name = "Movie";
        movie.subtitle = "Videos 20+ min";
        movie.isSmart = true;
        ordered.add(movie);

        PlaylistStore.Playlist shorts = new PlaylistStore.Playlist();
        shorts.id = PlaylistStore.ID_SHORT;
        shorts.name = "Short";
        shorts.subtitle = "Videos up to 2 min";
        shorts.isSmart = true;
        ordered.add(shorts);

        PlaylistStore.Playlist priv = new PlaylistStore.Playlist();
        priv.id = PlaylistStore.ID_PRIVATE;
        priv.name = "Private";
        priv.subtitle = privateUnlocked
                ? "Unlocked • Hidden from phone"
                : (privateVault.hasPin() ? "4-Digit PIN Locked" : "Set 4-Digit PIN to Hide Videos");
        priv.isSmart = false;
        ordered.add(priv);

        ordered.addAll(others);
        return ordered;
    }

    private VideoItem resolvePlaylistMediaItem(String uri) {
        if (uri == null || uri.isEmpty()) return null;
        if (UniversalPlayer.isHttpStream(uri)) {
            return null;
        }
        VideoItem v = library.byUri.get(uri);
        if (v != null) return v;
        for (VideoItem item : library.allVideos) {
            if (uri.equals(item.uriString) || uri.equals(item.path)) return item;
        }
        for (VideoItem item : library.allMusic) {
            if (uri.equals(item.uriString) || uri.equals(item.path)) return item;
        }
        // Fallback when item is a <5s short clip hidden by !showShortClips or opened externally
        android.net.Uri u = android.net.Uri.parse(uri);
        String name = u.getLastPathSegment();
        if (name == null || name.isEmpty()) name = "Saved Media";
        boolean isAud = MediaRepository.isKnownAudioExtension(uri)
                || uri.contains("/audio/");
        VideoItem fallback = new VideoItem();
        fallback.uriString = uri;
        fallback.displayName = name;
        fallback.title = name;
        fallback.isAudio = isAud;
        fallback.artist = isAud ? "Music" : "";
        fallback.folderName = "Saved";
        fallback.mimeType = isAud ? "audio/*" : "video/*";
        return fallback;
    }

    private int[] countFavouriteSplit(PlaylistStore.Playlist fav) {
        int vids = 0;
        int mus = 0;
        if (fav != null) {
            for (String uri : fav.videoUris) {
                VideoItem v = resolvePlaylistMediaItem(uri);
                if (v != null) {
                    if (v.isAudio) mus++;
                    else vids++;
                }
            }
        }
        return new int[]{vids, mus};
    }

    private List<VideoItem> getPlaylistMedia(PlaylistStore.Playlist p) {
        List<VideoItem> out = new ArrayList<>();
        if (p == null) return out;
        if (PlaylistStore.ID_MOVIE.equals(p.id)) return getSmartMovies();
        if (PlaylistStore.ID_SHORT.equals(p.id)) return getSmartShorts();
        if (PlaylistStore.ID_PRIVATE.equals(p.id)) {
            if (!privateUnlocked) return out;
            for (VideoItem v : privateVault.getVaultItems()) {
                if (matchesSearch(v)) out.add(v);
            }
            return out;
        }
        boolean isFavPlaylist = PlaylistStore.ID_FAVOURITE.equals(p.id);
        boolean splitFav = isFavPlaylist
                && openedPlaylist != null
                && PlaylistStore.ID_FAVOURITE.equals(openedPlaylist.id);
        boolean wantMusic = (favFilter == FAV_FILTER_MUSIC);
        for (String uri : p.videoUris) {
            VideoItem v = resolvePlaylistMediaItem(uri);
            if (v != null && (!splitFav || v.isAudio == wantMusic) && matchesSearch(v)) {
                out.add(v);
            }
        }
        return out;
    }

    private List<VideoItem> getFilteredAllVideos() {
        List<VideoItem> out = new ArrayList<>();
        for (VideoItem v : library.allVideos) {
            if (matchesSearch(v)) out.add(v);
        }
        Collections.sort(out, new Comparator<VideoItem>() {
            @Override
            public int compare(VideoItem a, VideoItem b) {
                if (allSort == VIDEO_SORT_NAME) return a.title.compareToIgnoreCase(b.title);
                if (allSort == VIDEO_SORT_SIZE) return Long.compare(b.sizeBytes, a.sizeBytes);
                if (allSort == VIDEO_SORT_DURATION) return Long.compare(b.durationMs, a.durationMs);
                long ta = Math.max(a.dateAddedSec, a.dateModifiedSec);
                long tb = Math.max(b.dateAddedSec, b.dateModifiedSec);
                return Long.compare(tb, ta);
            }
        });
        return out;
    }

    private boolean matchesSearch(VideoItem v) {
        if (searchQuery.isEmpty()) return true;
        String t = v.title != null ? v.title.toLowerCase() : "";
        String d = v.displayName != null ? v.displayName.toLowerCase() : "";
        String f = v.folderName != null ? v.folderName.toLowerCase() : "";
        String a = v.artist != null ? v.artist.toLowerCase() : "";
        return t.contains(searchQuery) || d.contains(searchQuery)
                || f.contains(searchQuery) || a.contains(searchQuery);
    }

    private int getCachedPlaylistCount(PlaylistStore.Playlist p) {
        if (p == null || p.id == null) return 0;
        Integer cached = playlistCountCache.get(p.id);
        if (cached != null) return cached;
        int count = getPlaylistMedia(p).size();
        playlistCountCache.put(p.id, count);
        return count;
    }

    private int getScreenWidthDp() {
        android.util.DisplayMetrics dm = getResources().getDisplayMetrics();
        if (dm.density <= 0f) return 360;
        return Math.round(dm.widthPixels / dm.density);
    }

    private boolean isWideScreen() {
        return getScreenWidthDp() >= 600;
    }

    private int getResponsiveSideMarginDp() {
        int wDp = getScreenWidthDp();
        if (wDp >= 960) return 32;
        if (wDp >= 720) return 22;
        return 10;
    }

    private void applyResponsiveChrome() {
        int sideDp = getResponsiveSideMarginDp();
        int sidePx = UiHelper.dp(this, sideDp);
        if (searchControlRow != null && searchControlRow.getLayoutParams() instanceof LinearLayout.LayoutParams) {
            LinearLayout.LayoutParams lp = (LinearLayout.LayoutParams) searchControlRow.getLayoutParams();
            lp.leftMargin = sidePx;
            lp.rightMargin = sidePx;
            searchControlRow.setLayoutParams(lp);
        }
        if (subHeaderBox != null) {
            subHeaderBox.setPadding(sidePx, UiHelper.dp(this, 4), sidePx, UiHelper.dp(this, 4));
        }
        if (listView != null) {
            listView.setPadding(sidePx, UiHelper.dp(this, 4), sidePx, UiHelper.dp(this, 16));
        }
        if (multiSelectBar != null && multiSelectBar.getLayoutParams() instanceof LinearLayout.LayoutParams) {
            LinearLayout.LayoutParams msLp = (LinearLayout.LayoutParams) multiSelectBar.getLayoutParams();
            msLp.leftMargin = sidePx;
            msLp.rightMargin = sidePx;
            multiSelectBar.setLayoutParams(msLp);
        }
        if (miniPlayerBar != null && miniPlayerBar.getLayoutParams() instanceof LinearLayout.LayoutParams) {
            LinearLayout.LayoutParams mp = (LinearLayout.LayoutParams) miniPlayerBar.getLayoutParams();
            mp.leftMargin = sidePx;
            mp.rightMargin = sidePx;
            miniPlayerBar.setLayoutParams(mp);
        }
    }

    private int getDefaultColumnsForTab(int tab) {
        int wDp = getScreenWidthDp();
        if (wDp >= 840) {
            if (tab == TAB_MUSIC || tab == TAB_PLAYLISTS) return 3;
            return 4;
        }
        if (wDp >= 600) {
            return 3;
        }
        return 2;
    }

    private int getActiveTabColumns() {
        if (settings == null) return getDefaultColumnsForTab(activeTab);
        return settings.getTabViewColumns(activeTab, getDefaultColumnsForTab(activeTab), isWideScreen());
    }

    private String getActiveTabLabel() {
        switch (activeTab) {
            case TAB_FOLDERS: return "Folders";
            case TAB_MUSIC: return "Music";
            case TAB_PLAYLISTS: return "Playlists & Favourites";
            case TAB_ALL: return "Videos";
            default: return "Recent";
        }
    }

    private void refreshViewModeButton() {
        if (viewModeBtn == null) return;
        int cols = getActiveTabColumns();
        String icon = cols == 1 ? "☰" : (cols == 2 ? "⊞" : (cols == 3 ? "▦" : "❖"));
        viewModeBtn.setText(icon + " " + cols + "× ▾");
    }

    private void showZoomHud(int cols) {
        if (zoomHudTv == null) return;
        mainHandler.removeCallbacks(hideZoomHudRunnable);
        String desc = cols == 1 ? "☰  1 Column • List View"
                : (cols == 2 ? "⊞  2 Columns • Side-by-Side"
                : (cols == 3 ? "▦  3 Columns • Compact Grid"
                : (cols == 4 ? "❖  4 Columns • Dense Grid"
                : (cols == 5 ? "▦▦  5 Columns • Tablet Dense"
                : "▦▦  6 Columns • Ultra Dense"))));
        zoomHudTv.setText(desc);
        zoomHudTv.animate().cancel();
        zoomHudTv.setAlpha(1f);
        zoomHudTv.setVisibility(View.VISIBLE);
        mainHandler.postDelayed(hideZoomHudRunnable, 950);
    }

    private int maxGridColumnsForTab() {
        boolean tablet = getResources().getConfiguration().smallestScreenWidthDp >= 600;
        return tablet ? 6 : 5;
    }

    private void setActiveTabColumns(int newCols, boolean showHud) {
        int oldCols = getActiveTabColumns();
        int clamped = Math.max(1, Math.min(maxGridColumnsForTab(), newCols));
        if (settings != null) settings.setTabViewColumns(activeTab, clamped, isWideScreen());
        refreshViewModeButton();
        if (oldCols != clamped) {
            int anchorFlat = 0;
            if (listView != null && !displayRows.isEmpty()) {
                int firstPos = Math.max(0, listView.getFirstVisiblePosition());
                anchorFlat = firstPos * Math.max(1, oldCols);
            }
            rebuildVisibleRows();
            if (listView != null && !displayRows.isEmpty()) {
                int targetRow = Math.min(displayRows.size() - 1, Math.max(0, anchorFlat / clamped));
                listView.setSelection(targetRow);
            }
        }
        if (showHud) showZoomHud(clamped);
    }

    private void showViewModeDialog() {
        final int currentCols = getActiveTabColumns();
        LinearLayout sheet = new LinearLayout(this);
        sheet.setOrientation(LinearLayout.VERTICAL);
        sheet.setBackground(UiHelper.borderedRectPx(
                this, UiHelper.BG_CARD, UiHelper.BORDER_SUBTLE, 1, 18));
        sheet.setPadding(UiHelper.dp(this, 18), UiHelper.dp(this, 18),
                UiHelper.dp(this, 18), UiHelper.dp(this, 16));

        TextView heading = new TextView(this);
        heading.setText("View Mode • " + getActiveTabLabel());
        heading.setTextColor(UiHelper.TEXT_PRIMARY);
        heading.setTextSize(17);
        heading.setTypeface(null, Typeface.BOLD);
        sheet.addView(heading);

        TextView sub = new TextView(this);
        sub.setText("Choose cards per row, or pinch with 2 fingers on the list anytime to zoom in/out.");
        sub.setTextColor(UiHelper.TEXT_SECONDARY);
        sub.setTextSize(12);
        LinearLayout.LayoutParams subLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        subLp.topMargin = UiHelper.dp(this, 4);
        subLp.bottomMargin = UiHelper.dp(this, 12);
        sub.setLayoutParams(subLp);
        sheet.addView(sub);

        final AlertDialog dlg = new AlertDialog.Builder(this)
                .setView(sheet)
                .create();
        if (dlg.getWindow() != null) {
            dlg.getWindow().setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
        }

        final String[] titles = {
                "☰   1 Column — Detailed List",
                "⊞   2 Columns — Side-by-Side Grid",
                "▦   3 Columns — Compact Grid",
                "❖   4 Columns — Dense Grid",
                "▦▦  5 Columns — Tablet Dense",
                "▦▦  6 Columns — Ultra Dense"
        };
        final String[] hints = {
                "Full width cards with all details",
                "Balanced 2-up cards (Video & Music default)",
                "3 cards per row",
                "More items visible at once",
                "Great for tablets / landscape",
                "Maximum items per row on large screens"
        };
        final int maxCols = maxGridColumnsForTab();
        for (int c = 1; c <= maxCols; c++) {
            final int colChoice = c;
            boolean sel = (c == currentCols);
            LinearLayout opt = new LinearLayout(this);
            opt.setOrientation(LinearLayout.VERTICAL);
            opt.setBackground(sel
                    ? UiHelper.makeGradientCard(
                            this,
                            UiHelper.blendColor(UiHelper.BG_ELEVATED, UiHelper.ACCENT, 0.28f),
                            UiHelper.BG_ELEVATED,
                            UiHelper.ACCENT, 1, 12)
                    : UiHelper.borderedRectPx(
                            this, UiHelper.BG_ELEVATED, UiHelper.BORDER_SUBTLE, 1, 12));
            opt.setPadding(UiHelper.dp(this, 14), UiHelper.dp(this, 11),
                    UiHelper.dp(this, 14), UiHelper.dp(this, 11));
            LinearLayout.LayoutParams oLp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            oLp.topMargin = UiHelper.dp(this, 8);
            opt.setLayoutParams(oLp);

            TextView t1 = new TextView(this);
            t1.setText(titles[c - 1] + (sel ? "  ✓" : ""));
            t1.setTextColor(sel ? UiHelper.ACCENT : UiHelper.TEXT_PRIMARY);
            t1.setTextSize(14);
            t1.setTypeface(null, Typeface.BOLD);
            opt.addView(t1);

            TextView t2 = new TextView(this);
            t2.setText(hints[c - 1]);
            t2.setTextColor(UiHelper.TEXT_SECONDARY);
            t2.setTextSize(11);
            opt.addView(t2);

            opt.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) {
                    dlg.dismiss();
                    setActiveTabColumns(colChoice, true);
                }
            });
            sheet.addView(opt);
        }
        dlg.show();
    }

    private void rebuildVisibleRows() {
        stopVideoPreview("rebuild");
        displayRows.clear();
        cachedMediaList.clear();
        playlistCountCache.clear();

        List<Object> rawItems = new ArrayList<>();
        int rowType = GRID_MEDIA;

        if (activeTab == TAB_RECENT) {
            rawItems.addAll(getFilteredRecentVideos());
            emptyTv.setText(recentFilter == RECENT_DOWNLOADS
                    ? "No downloaded videos found yet" : "No recent videos found");

        } else if (activeTab == TAB_FOLDERS) {
            boolean hierarchy = settings.isFolderHierarchyEnabled();
            int cols = getActiveTabColumns();
            if (hierarchy) {
                if (rootFolderNode == null) rebuildFolderTree();
                FolderItem node = (currentTreeFolder != null) ? currentTreeFolder : rootFolderNode;
                List<FolderItem> subList = new ArrayList<>();
                List<VideoItem> mediaList = new ArrayList<>();
                if (node != null) {
                    if (!searchQuery.isEmpty() && node == rootFolderNode) {
                        for (FolderItem f : getFlatFolderListForFilter()) {
                            if (f.name.toLowerCase().contains(searchQuery)
                                    || (f.path != null && f.path.toLowerCase().contains(searchQuery))) {
                                subList.add(f);
                            }
                        }
                        mediaList.addAll(filterItemsBySearch(node.collectAllMediaRecursive()));
                    } else {
                        for (FolderItem sub : node.subfolders) {
                            if (searchQuery.isEmpty()
                                    || sub.name.toLowerCase().contains(searchQuery)
                                    || (sub.path != null && sub.path.toLowerCase().contains(searchQuery))) {
                                subList.add(sub);
                            }
                        }
                        mediaList.addAll(getFilteredTreeDirectMedia(node));
                    }
                }
                sortFolderList(subList);
                cachedMediaList.addAll(mediaList);
                appendChunkedRows(subList, GRID_FOLDER, cols);
                appendChunkedRows(mediaList, GRID_MEDIA, cols);
                listAdapter.notifyDataSetChanged();
                if (hasAnyMediaPermission()) {
                    boolean empty = subList.isEmpty() && mediaList.isEmpty();
                    emptyTv.setText((node != null && node != rootFolderNode)
                            ? "This folder is empty" : "No video or audio folders found on phone");
                    emptyTv.setVisibility(empty ? View.VISIBLE : View.GONE);
                }
                return;
            } else if (openedFolder != null) {
                rawItems.addAll(getFilteredFolderVideos());
                emptyTv.setText("No media files in this folder");
            } else {
                List<FolderItem> folders = new ArrayList<>();
                for (FolderItem f : getFlatFolderListForFilter()) {
                    if (searchQuery.isEmpty() || f.name.toLowerCase().contains(searchQuery)
                            || (f.path != null && f.path.toLowerCase().contains(searchQuery))) {
                        folders.add(f);
                    }
                }
                sortFolderList(folders);
                rawItems.addAll(folders);
                rowType = GRID_FOLDER;
                emptyTv.setText("No folders found on phone");
            }

        } else if (activeTab == TAB_MUSIC) {
            if (openedMusicFolder != null) {
                rawItems.addAll(getFilteredMusicFolderItems());
                emptyTv.setText("No songs in this folder");
            } else if (musicFilter == MUSIC_FOLDERS) {
                for (FolderItem f : library.musicFolders) {
                    if (searchQuery.isEmpty() || f.name.toLowerCase().contains(searchQuery)
                            || (f.path != null && f.path.toLowerCase().contains(searchQuery))) {
                        rawItems.add(f);
                    }
                }
                rowType = GRID_FOLDER;
                emptyTv.setText("No music folders found");
            } else {
                rawItems.addAll(getFilteredMusicItems());
                emptyTv.setText("No music/audio files found on phone");
            }

        } else if (activeTab == TAB_PLAYLISTS) {
            if (openedPlaylist != null) {
                rawItems.addAll(getPlaylistMedia(openedPlaylist));
                if (PlaylistStore.ID_PRIVATE.equals(openedPlaylist.id)) {
                    emptyTv.setText("Private vault is empty. Tap + Add Videos or use ⋮ -> Move to Private on any video.");
                } else if (PlaylistStore.ID_FAVOURITE.equals(openedPlaylist.id)) {
                    emptyTv.setText(favFilter == FAV_FILTER_MUSIC
                            ? "No favourite music yet. Tap ☆ in Music Player or ⋮ -> ★ Add to Favourite on any song."
                            : "No favourite videos yet. Tap ⋮ -> ★ Add to Favourite on any video.");
                } else {
                    emptyTv.setText(openedPlaylist.isSmart
                            ? "No matching videos found for " + openedPlaylist.name
                            : "Playlist is empty. Tap + Add to add videos or songs.");
                }
            } else {
                for (PlaylistStore.Playlist p : buildAllPlaylistCards()) {
                    if (searchQuery.isEmpty() || p.name.toLowerCase().contains(searchQuery)) {
                        rawItems.add(p);
                    }
                }
                rowType = GRID_PLAYLIST;
                emptyTv.setText("No playlists yet. Tap + New Playlist.");
            }

        } else if (activeTab == TAB_ALL) {
            rawItems.addAll(getFilteredAllVideos());
            emptyTv.setText("No videos found");
        }

        for (Object o : rawItems) {
            if (o instanceof VideoItem) cachedMediaList.add((VideoItem) o);
        }

        int cols = getActiveTabColumns();
        appendChunkedRows(rawItems, rowType, cols);

        listAdapter.notifyDataSetChanged();
        if (hasAnyMediaPermission()) {
            emptyTv.setVisibility(rawItems.isEmpty() ? View.VISIBLE : View.GONE);
        }
        if (listView != null) {
            listView.post(new Runnable() {
                @Override public void run() { scheduleVideoPreviewIfEligible(); }
            });
        }
    }

    private void sortFolderList(List<FolderItem> folders) {
        Collections.sort(folders, new Comparator<FolderItem>() {
            @Override public int compare(FolderItem a, FolderItem b) {
                if (folderSort == FOLDER_SORT_NAME) return a.name.compareToIgnoreCase(b.name);
                if (folderSort == FOLDER_SORT_COUNT) {
                    int ca = a.isTreeNode ? (a.getTotalMediaCount() + a.subfolders.size()) : a.videos.size();
                    int cb = b.isTreeNode ? (b.getTotalMediaCount() + b.subfolders.size()) : b.videos.size();
                    return Integer.compare(cb, ca);
                }
                return Long.compare(b.latestDateSec, a.latestDateSec);
            }
        });
    }

    private void appendChunkedRows(List<?> items, int rowType, int cols) {
        int flatMediaIdx = cachedMediaList.size() - (items == null ? 0 : items.size());
        if (flatMediaIdx < 0) flatMediaIdx = 0;
        for (int i = 0; i < items.size(); i += cols) {
            GridRow row = new GridRow(rowType, cols);
            int end = Math.min(items.size(), i + cols);
            for (int j = i; j < end; j++) {
                Object obj = items.get(j);
                row.items.add(obj);
                if (obj instanceof VideoItem) {
                    row.mediaIndices.add(flatMediaIdx++);
                }
            }
            displayRows.add(row);
        }
    }

    private boolean isVideoPreviewSupported(VideoItem v) {
        if (v == null || v.isAudio || v.uriString == null) return false;
        String uri = v.uriString;
        if (uri.startsWith("http://") || uri.startsWith("https://")) return false;
        return true;
    }

    private boolean isVideoPreviewTabEligible() {
        if (multiSelectMode) return false;
        if (activeTab == TAB_MUSIC) return false;
        if (activeTab == TAB_RECENT || activeTab == TAB_ALL) return true;
        if (activeTab == TAB_FOLDERS) return openedFolder != null || currentTreeFolder != null;
        if (activeTab == TAB_PLAYLISTS) return openedPlaylist != null;
        return false;
    }

    private void scheduleVideoPreviewIfEligible() {
        mainHandler.removeCallbacks(startVideoPreviewRunnable);
        if (settings == null || !settings.isVideoPreviewEnabled()) return;
        if (!isVideoPreviewTabEligible()) return;
        if (listView == null || listAdapter == null || displayRows.isEmpty()) return;
        mainHandler.postDelayed(startVideoPreviewRunnable, 480L);
    }

    private void restoreActivePreviewCardThumbnail() {
        if (previewBadgeTv != null) {
            try {
                if (previewBadgeTv.getParent() instanceof ViewGroup) {
                    ((ViewGroup) previewBadgeTv.getParent()).removeView(previewBadgeTv);
                }
            } catch (Throwable ignored) {}
            previewBadgeTv = null;
        }
        if (previewActiveHolder != null && previewActiveHolder.iv != null && previewActiveHolder.boundItem != null) {
            ThumbnailLoader.load(MainActivity.this, previewActiveHolder.boundItem, previewActiveHolder.iv, null);
        }
        previewActiveHolder = null;
        previewActiveFrames = null;
        previewFrameIdx = 0;
    }

    private void stopVideoPreview(String reason) {
        mainHandler.removeCallbacks(startVideoPreviewRunnable);
        mainHandler.removeCallbacks(previewTickRunnable);
        previewToken++;
        restoreActivePreviewCardThumbnail();
        previewCandidates.clear();
        previewCandidateIdx = 0;
    }

    private void applyMediaBadges(MediaHolder h, VideoItem v, int cols) {
        if (h == null || v == null) return;
        boolean isLiveStream = UniversalPlayer.isHttpStream(v.uriString);
        if (h.durBadge != null) {
            if (isLiveStream) {
                h.durBadge.setVisibility(View.VISIBLE);
                h.durBadge.setText("LIVE");
                h.durBadge.setBackground(UiHelper.roundRectPx(MainActivity.this, Color.argb(215, 185, 28, 28), 6));
                h.durBadge.setTextColor(Color.WHITE);
            } else if (v.durationMs > 0) {
                h.durBadge.setVisibility(View.VISIBLE);
                h.durBadge.setText(VideoItem.formatDuration(v.durationMs));
                h.durBadge.setBackground(UiHelper.roundRectPx(MainActivity.this, Color.argb(200, 0, 0, 0), 6));
                h.durBadge.setTextColor(Color.WHITE);
            } else {
                h.durBadge.setVisibility(View.GONE);
            }
        }
        if (h.resBadge != null) {
            if (isLiveStream && cols >= 2) {
                h.resBadge.setVisibility(View.GONE);
            } else {
                String res = isLiveStream ? "RADIO" : v.getResolutionLabel();
                if (res.isEmpty() || cols >= 4) {
                    h.resBadge.setVisibility(View.GONE);
                } else {
                    h.resBadge.setVisibility(View.VISIBLE);
                    h.resBadge.setText(res);
                }
            }
        }
    }

    private void refreshVisibleThumbnailsOnly() {
        if (listView == null || listAdapter == null) return;
        int first = listView.getFirstVisiblePosition();
        int last = listView.getLastVisiblePosition();
        if (first < 0 || last < first) return;
        for (int pos = first; pos <= last; pos++) {
            View rowView = listView.getChildAt(pos - listView.getFirstVisiblePosition());
            if (rowView == null) continue;
            Object tag = rowView.getTag();
            if (!(tag instanceof GridRowHolder)) continue;
            GridRowHolder grh = (GridRowHolder) tag;
            if (grh.type == GRID_FOLDER) {
                if (settings != null && settings.isFolderCollageEnabled()) {
                    boolean isMus = activeTab == TAB_MUSIC;
                    for (int c = 0; c < grh.cols && c < grh.holders.length; c++) {
                        Object hObj = grh.holders[c];
                        if (!(hObj instanceof FolderHolder)) continue;
                        final FolderHolder fh = (FolderHolder) hObj;
                        if (fh.boundFolder == null || fh.collageIv == null) continue;
                        if (fh.collageIv.getDrawable() == null) {
                            boolean audioOnly = isMus || (fh.boundFolder.totalVideoCount == 0 && fh.boundFolder.totalAudioCount > 0);
                            List<VideoItem> cands = selectFolderPreviewItems(fh.boundFolder, audioOnly);
                            if (!cands.isEmpty()) {
                                String cKey = ThumbnailLoader.buildFolderCollageKey(fh.boundFolder.key, cands);
                                ThumbnailLoader.loadFolderCollage(MainActivity.this, cKey, cands, fh.collageIv,
                                        new ThumbnailLoader.FolderCollageCallback() {
                                            @Override public void onCollageResult(String key, boolean hasCollage) {
                                                applyFolderVisualState(fh, hasCollage);
                                            }
                                        });
                            }
                        }
                    }
                }
                continue;
            }
            if (grh.type != GRID_MEDIA) continue;
            for (int c = 0; c < grh.cols && c < grh.holders.length; c++) {
                Object hObj = grh.holders[c];
                if (!(hObj instanceof MediaHolder)) continue;
                MediaHolder h = (MediaHolder) hObj;
                if (h.boundItem == null) continue;
                ThumbnailLoader.applyCachedVideoMeta(MainActivity.this, h.boundItem);
                applyMediaBadges(h, h.boundItem, grh.cols);
                Object imgTag = h.iv.getTag();
                String expected = h.boundItem.uriString;
                if (h.iv.getDrawable() == null || imgTag == null || !String.valueOf(imgTag).equals(expected)) {
                    h.noteTv.setVisibility(View.VISIBLE);
                    ThumbnailLoader.load(MainActivity.this, h.boundItem, h.iv, throttledMetaRefreshRunnable);
                } else {
                    ThumbnailLoader.probeVideoMetaIfNeeded(MainActivity.this, h.boundItem, throttledMetaRefreshRunnable);
                }
            }
        }
    }

    private void startVideoPreviewForVisibleCard() {
        if (settings == null || !settings.isVideoPreviewEnabled()) return;
        if (!isVideoPreviewTabEligible() || listView == null) return;
        if (isFinishing() || (Build.VERSION.SDK_INT >= 17 && isDestroyed())) return;

        int first = listView.getFirstVisiblePosition();
        int last = listView.getLastVisiblePosition();
        if (first < 0 || last < first) return;

        stopVideoPreview("restart");
        final int token = ++previewToken;
        int[] listLoc = new int[2];
        listView.getLocationOnScreen(listLoc);

        for (int pos = first; pos <= last; pos++) {
            View rowView = listView.getChildAt(pos - first);
            if (rowView == null) continue;
            Object tag = rowView.getTag();
            if (!(tag instanceof GridRowHolder)) continue;
            GridRowHolder grh = (GridRowHolder) tag;
            if (grh.type == GRID_FOLDER) {
                if (settings != null && settings.isFolderCollageEnabled()) {
                    boolean isMus = activeTab == TAB_MUSIC;
                    for (int c = 0; c < grh.cols && c < grh.holders.length; c++) {
                        Object hObj = grh.holders[c];
                        if (!(hObj instanceof FolderHolder)) continue;
                        final FolderHolder fh = (FolderHolder) hObj;
                        if (fh.boundFolder == null || fh.collageIv == null) continue;
                        if (fh.collageIv.getDrawable() == null) {
                            boolean audioOnly = isMus || (fh.boundFolder.totalVideoCount == 0 && fh.boundFolder.totalAudioCount > 0);
                            List<VideoItem> cands = selectFolderPreviewItems(fh.boundFolder, audioOnly);
                            if (!cands.isEmpty()) {
                                String cKey = ThumbnailLoader.buildFolderCollageKey(fh.boundFolder.key, cands);
                                ThumbnailLoader.loadFolderCollage(MainActivity.this, cKey, cands, fh.collageIv,
                                        new ThumbnailLoader.FolderCollageCallback() {
                                            @Override public void onCollageResult(String key, boolean hasCollage) {
                                                applyFolderVisualState(fh, hasCollage);
                                            }
                                        });
                            }
                        }
                    }
                }
                continue;
            }
            if (grh.type != GRID_MEDIA) continue;
            for (int c = 0; c < grh.cols && c < grh.holders.length; c++) {
                Object hObj = grh.holders[c];
                if (!(hObj instanceof MediaHolder)) continue;
                MediaHolder h = (MediaHolder) hObj;
                if (h.boundItem == null || !isVideoPreviewSupported(h.boundItem)) continue;
                if (h.thumbBox.getWidth() <= 0 || h.thumbBox.getHeight() <= 0) continue;
                int[] loc = new int[2];
                h.thumbBox.getLocationOnScreen(loc);
                int top = loc[1] - listLoc[1];
                int bottom = top + h.thumbBox.getHeight();
                int visibleH = Math.max(0, Math.min(bottom, listView.getHeight()) - Math.max(top, 0));
                if (visibleH >= h.thumbBox.getHeight() * 0.55f) {
                    previewCandidates.add(h);
                }
            }
        }
        if (previewCandidates.isEmpty()) return;
        previewCandidateIdx = 0;
        startNextMultiFramePreviewCandidate(token);
    }

    private void startNextMultiFramePreviewCandidate(final int token) {
        if (token != previewToken || previewCandidates.isEmpty()) return;
        if (settings == null || !settings.isVideoPreviewEnabled()) return;
        if (previewCandidateIdx >= previewCandidates.size()) {
            previewCandidateIdx = 0;
        }
        final MediaHolder candidate = previewCandidates.get(previewCandidateIdx);
        final VideoItem item = candidate.boundItem;
        if (item == null || !isVideoPreviewSupported(item) || candidate.thumbBox == null) {
            previewCandidateIdx++;
            if (previewCandidateIdx < previewCandidates.size()) {
                mainHandler.postDelayed(new Runnable() {
                    @Override public void run() { startNextMultiFramePreviewCandidate(token); }
                }, 120L);
            }
            return;
        }
        final String targetUri = item.uriString;
        ThumbnailLoader.loadPreviewFramesAsync(this, item, new ThumbnailLoader.PreviewFramesCallback() {
            @Override
            public void onFramesReady(String uriString, android.graphics.Bitmap[] frames) {
                if (token != previewToken) return;
                if (candidate.boundItem == null || !targetUri.equals(candidate.boundItem.uriString)) {
                    previewCandidateIdx++;
                    mainHandler.postDelayed(new Runnable() {
                        @Override public void run() { startNextMultiFramePreviewCandidate(token); }
                    }, 120L);
                    return;
                }
                if (frames == null || frames.length < 2) {
                    // Unsupported/single-frame file: skip cleanly to next visible card
                    previewCandidates.remove(candidate);
                    if (!previewCandidates.isEmpty()) {
                        startNextMultiFramePreviewCandidate(token);
                    }
                    return;
                }
                restoreActivePreviewCardThumbnail();
                previewActiveHolder = candidate;
                previewActiveFrames = frames;
                previewFrameIdx = 0;

                android.widget.TextView badge = new android.widget.TextView(MainActivity.this);
                badge.setText("▶");
                badge.setTextSize(8.5f);
                badge.setTypeface(null, Typeface.BOLD);
                badge.setTextColor(Color.WHITE);
                badge.setPadding(UiHelper.dp(MainActivity.this, 5), UiHelper.dp(MainActivity.this, 1),
                        UiHelper.dp(MainActivity.this, 5), UiHelper.dp(MainActivity.this, 1));
                badge.setBackground(UiHelper.roundRectPx(MainActivity.this, UiHelper.withAlpha(UiHelper.ACCENT, 195), 7));
                FrameLayout.LayoutParams bLp = new FrameLayout.LayoutParams(
                        ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT,
                        Gravity.BOTTOM | Gravity.START);
                bLp.leftMargin = UiHelper.dp(MainActivity.this, 5);
                bLp.bottomMargin = UiHelper.dp(MainActivity.this, 6);
                badge.setLayoutParams(bLp);
                candidate.thumbBox.addView(badge);
                previewBadgeTv = badge;

                advanceMultiFramePreview();
            }
        });
    }

    private void advanceMultiFramePreview() {
        if (previewActiveHolder == null || previewActiveFrames == null || previewActiveFrames.length == 0) return;
        if (previewActiveHolder.iv == null || previewActiveHolder.boundItem == null) {
            restoreActivePreviewCardThumbnail();
            return;
        }
        if (previewFrameIdx < previewActiveFrames.length) {
            android.graphics.Bitmap bmp = previewActiveFrames[previewFrameIdx++];
            if (bmp != null && !bmp.isRecycled()) {
                previewActiveHolder.iv.setImageBitmap(bmp);
            }
            mainHandler.postDelayed(previewTickRunnable, 460L);
        } else {
            restoreActivePreviewCardThumbnail();
            previewCandidateIdx++;
            if (previewCandidates.size() > 1) {
                final int token = previewToken;
                mainHandler.postDelayed(new Runnable() {
                    @Override public void run() { startNextMultiFramePreviewCandidate(token); }
                }, 180L);
            } else if (!previewCandidates.isEmpty()) {
                previewCandidateIdx = 0;
                final int token = previewToken;
                mainHandler.postDelayed(new Runnable() {
                    @Override public void run() { startNextMultiFramePreviewCandidate(token); }
                }, 360L);
            }
        }
    }

    private void openPlayer(List<VideoItem> queue, int startIndex) {
        stopVideoPreview("open-player");
        PlayerActivity.dismissPipIfActive();
        if (queue == null || queue.isEmpty()) {
            Toast.makeText(this, "No media to play", Toast.LENGTH_SHORT).show();
            return;
        }
        ArrayList<String> uris = new ArrayList<>();
        ArrayList<String> titles = new ArrayList<>();
        ArrayList<String> artists = new ArrayList<>();
        boolean[] audioFlags = new boolean[queue.size()];
        long[] albumIds = new long[queue.size()];
        ArrayList<String> artUrls = new ArrayList<>();
        for (int i = 0; i < queue.size(); i++) {
            VideoItem v = queue.get(i);
            uris.add(v.uriString);
            titles.add(v.title);
            artists.add(v.artist != null ? v.artist : v.folderName);
            audioFlags[i] = v.isAudio;
            albumIds[i] = v.albumId;
            artUrls.add(v.artUrl != null ? v.artUrl : "");
        }
        QueueTransfer.setWithArt(uris, titles, artists, audioFlags, albumIds, artUrls, startIndex);
        Intent intent = new Intent(this, PlayerActivity.class);
        intent.addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_SINGLE_TOP);
        intent.putExtra(PlayerActivity.EXTRA_START_INDEX, startIndex);
        intent.putExtra("use_queue_transfer", true);
        startActivity(intent);
    }

    private boolean isInFavourite(String uri) {
        if (uri == null) return false;
        for (PlaylistStore.Playlist p : playlistStore.getAll()) {
            if (PlaylistStore.ID_FAVOURITE.equals(p.id)) {
                return p.videoUris.contains(uri);
            }
        }
        return false;
    }

    private void showMediaMenu(final VideoItem item, final List<VideoItem> contextQueue, final int idx) {
        final boolean inPrivate = activeTab == TAB_PLAYLISTS
                && openedPlaylist != null
                && PlaylistStore.ID_PRIVATE.equals(openedPlaylist.id);
        final boolean isFav = isInFavourite(item.uriString);
        List<String> opts = new ArrayList<>();
        opts.add(item.isAudio ? "Play Song" : "Play Video");
        if (inPrivate) {
            opts.add("🔓 Restore to Phone");
            opts.add("File Info");
            opts.add("🗑 Delete Permanently");
        } else {
            opts.add(isFav ? "★ Remove from Favourite" : "★ Add to Favourite");
            opts.add("Add to Playlist");
            if (!item.isAudio) {
                opts.add("🔒 Move to Private");
            }
            if (activeTab == TAB_PLAYLISTS && openedPlaylist != null && !openedPlaylist.isSmart) {
                opts.add("Remove from Playlist");
            }
            opts.add("File Info");
            opts.add("📤 Share");
            if (settings.isAllowMediaDelete()) {
                opts.add("☑ Multi-Select & Delete");
                opts.add("Delete from Device");
            }
        }
        if (inPrivate) {
            opts.add("☑ Multi-Select & Delete");
        }

        final String[] arr = opts.toArray(new String[0]);
        new AlertDialog.Builder(this)
                .setTitle(item.title)
                .setItems(arr, new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface dialog, int which) {
                        String choice = arr[which];
                        if ("Play Video".equals(choice) || "Play Song".equals(choice)) {
                            openPlayer(contextQueue, idx);
                        } else if ("🔓 Restore to Phone".equals(choice)) {
                            confirmRestoreFromPrivate(item);
                        } else if ("🗑 Delete Permanently".equals(choice)) {
                            confirmDeleteVaultItem(item);
                        } else if ("🔒 Move to Private".equals(choice)) {
                            confirmAndMoveSingleToPrivate(item);
                        } else if ("★ Add to Favourite".equals(choice)) {
                            playlistStore.addVideoToPlaylist(PlaylistStore.ID_FAVOURITE, item.uriString);
                            Toast.makeText(MainActivity.this, "Added to Favourite ★", Toast.LENGTH_SHORT).show();
                            if (activeTab == TAB_PLAYLISTS) reloadPlaylistState();
                        } else if ("★ Remove from Favourite".equals(choice)) {
                            playlistStore.removeVideoFromPlaylist(PlaylistStore.ID_FAVOURITE, item.uriString);
                            Toast.makeText(MainActivity.this, "Removed from Favourite", Toast.LENGTH_SHORT).show();
                            if (activeTab == TAB_PLAYLISTS) reloadPlaylistState();
                        } else if ("Add to Playlist".equals(choice)) {
                            showPickPlaylistDialog(item);
                        } else if ("Remove from Playlist".equals(choice) && openedPlaylist != null) {
                            playlistStore.removeVideoFromPlaylist(openedPlaylist.id, item.uriString);
                            reloadPlaylistState();
                        } else if ("File Info".equals(choice)) {
                            showMediaInfoDialog(item);
                        } else if ("📤 Share".equals(choice)) {
                            shareMediaItem(item);
                        } else if ("☑ Multi-Select & Delete".equals(choice)) {
                            enterMultiSelectMode(item);
                        } else if ("Delete from Device".equals(choice)) {
                            confirmAndDeleteSingleMedia(item);
                        }
                    }
                })
                .show();
    }

    private boolean canShowMultiSelectForCurrentTab() {
        boolean inPrivate = activeTab == TAB_PLAYLISTS
                && openedPlaylist != null
                && PlaylistStore.ID_PRIVATE.equals(openedPlaylist.id);
        if (inPrivate) return true;
        if (settings == null || !settings.isAllowMediaDelete()) return false;
        return activeTab == TAB_RECENT || activeTab == TAB_ALL
                || (activeTab == TAB_FOLDERS && (openedFolder != null || (currentTreeFolder != null && currentTreeFolder != rootFolderNode)))
                || (activeTab == TAB_MUSIC && (openedMusicFolder != null || musicFilter != MUSIC_FOLDERS))
                || (activeTab == TAB_PLAYLISTS && openedPlaylist != null);
    }

    private void enterMultiSelectMode(VideoItem initialItem) {
        stopVideoPreview("multi-select");
        multiSelectMode = true;
        selectedDeleteUris.clear();
        if (initialItem != null && initialItem.uriString != null) {
            selectedDeleteUris.add(initialItem.uriString);
        }
        updateMultiSelectBar();
        if (listAdapter != null) listAdapter.notifyDataSetChanged();
    }

    private void exitMultiSelectMode() {
        multiSelectMode = false;
        selectedDeleteUris.clear();
        updateMultiSelectBar();
        if (listAdapter != null) listAdapter.notifyDataSetChanged();
    }

    private void toggleSelectAllMedia() {
        if (!multiSelectMode) return;
        int selectableCount = 0;
        for (VideoItem v : cachedMediaList) {
            if (v != null && v.uriString != null && !UniversalPlayer.isHttpStream(v.uriString)) {
                selectableCount++;
            }
        }
        if (selectableCount == 0) return;
        if (selectedDeleteUris.size() >= selectableCount) {
            selectedDeleteUris.clear();
        } else {
            selectedDeleteUris.clear();
            for (VideoItem v : cachedMediaList) {
                if (v != null && v.uriString != null && !UniversalPlayer.isHttpStream(v.uriString)) {
                    selectedDeleteUris.add(v.uriString);
                }
            }
        }
        updateMultiSelectBar();
        if (listAdapter != null) listAdapter.notifyDataSetChanged();
    }

    private void updateMultiSelectBar() {
        if (multiSelectBar == null) return;
        multiSelectBar.setVisibility(multiSelectMode ? View.VISIBLE : View.GONE);
        if (!multiSelectMode) return;
        int count = selectedDeleteUris.size();
        multiSelectCountTv.setText(count + " selected");
        multiSelectDeleteBtn.setAlpha(count > 0 ? 1f : 0.45f);
        multiSelectDeleteBtn.setText(count > 0 ? ("🗑 Delete (" + count + ")") : "🗑 Delete");
    }

    private void confirmAndDeleteSelectedMedia() {
        if (selectedDeleteUris.isEmpty()) {
            Toast.makeText(this, "Tap files to select them first", Toast.LENGTH_SHORT).show();
            return;
        }
        final List<VideoItem> targets = new ArrayList<>();
        for (VideoItem v : cachedMediaList) {
            if (v != null && v.uriString != null && selectedDeleteUris.contains(v.uriString)) {
                targets.add(v);
            }
        }
        if (targets.isEmpty()) {
            exitMultiSelectMode();
            return;
        }
        final boolean inPrivate = activeTab == TAB_PLAYLISTS
                && openedPlaylist != null
                && PlaylistStore.ID_PRIVATE.equals(openedPlaylist.id);
        new AlertDialog.Builder(this)
                .setTitle(inPrivate ? "🗑 Delete Permanently" : "Delete Selected Files")
                .setMessage(inPrivate
                        ? ("Delete " + targets.size() + " selected file(s) permanently from Private Vault? This cannot be undone.")
                        : ("Delete " + targets.size() + " selected file(s) permanently from device?"))
                .setPositiveButton("Delete", new DialogInterface.OnClickListener() {
                    @Override public void onClick(DialogInterface dialog, int which) {
                        if (inPrivate) {
                            int gone = 0;
                            for (VideoItem vi : targets) {
                                if (privateVault.deleteVaultItem(vi)) gone++;
                            }
                            exitMultiSelectMode();
                            Toast.makeText(MainActivity.this,
                                    "Deleted " + gone + " file(s) permanently", Toast.LENGTH_SHORT).show();
                            rebuildSubHeader();
                            rebuildVisibleRows();
                            return;
                        }
                        pendingDeleteItems.clear();
                        pendingDeleteItems.addAll(targets);
                        MediaRepository.requestDeleteMedia(
                                MainActivity.this,
                                targets,
                                REQ_DELETE_MEDIA,
                                new MediaRepository.DeleteCallback() {
                                    @Override public void onComplete(int deletedCount) {
                                        pendingDeleteItems.clear();
                                        exitMultiSelectMode();
                                        if (deletedCount > 0) {
                                            Toast.makeText(MainActivity.this,
                                                    "Deleted " + deletedCount + " file(s)", Toast.LENGTH_SHORT).show();
                                            reloadLibraryAsync(false);
                                        } else {
                                            Toast.makeText(MainActivity.this,
                                                    "Could not delete selected file(s)", Toast.LENGTH_SHORT).show();
                                        }
                                    }
                                });
                    }
                })
                .setNegativeButton("Cancel", null)
                .show();
    }

    private void confirmAndDeleteSingleMedia(final VideoItem item) {
        if (item == null) return;
        new AlertDialog.Builder(this)
                .setTitle("Delete " + (item.isAudio ? "Music" : "Video"))
                .setMessage("Delete \"" + item.title + "\" permanently from device?")
                .setPositiveButton("Delete", new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface dialog, int which) {
                        pendingDeleteItems.clear();
                        pendingDeleteItems.add(item);
                        MediaRepository.requestDeleteMedia(
                                MainActivity.this,
                                Collections.singletonList(item),
                                REQ_DELETE_MEDIA,
                                new MediaRepository.DeleteCallback() {
                                    @Override
                                    public void onComplete(int deletedCount) {
                                        pendingDeleteItems.clear();
                                        if (deletedCount > 0) {
                                            Toast.makeText(MainActivity.this, "Deleted", Toast.LENGTH_SHORT).show();
                                            reloadLibraryAsync(false);
                                        } else {
                                            Toast.makeText(MainActivity.this, "Could not delete file", Toast.LENGTH_SHORT).show();
                                        }
                                    }
                                });
                    }
                })
                .setNegativeButton("Cancel", null)
                .show();
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode == REQ_VOICE_CONTROL) {
            if (resultCode == RESULT_OK && data != null) {
                ArrayList<String> matches = data.getStringArrayListExtra(
                        android.speech.RecognizerIntent.EXTRA_RESULTS);
                if (matches != null && !matches.isEmpty()) {
                    handleVoiceCommand(matches.get(0));
                } else {
                    Toast.makeText(this, "No voice command recognized", Toast.LENGTH_SHORT).show();
                }
            }
        } else if (requestCode == REQ_DELETE_MEDIA) {
            int deletedCount = pendingDeleteItems.size();
            if (resultCode == RESULT_OK) {
                if (!pendingDeleteItems.isEmpty()) {
                    MediaRepository.purgeItemsFromPlaylists(this, pendingDeleteItems);
                }
                Toast.makeText(this,
                        deletedCount > 1 ? ("Deleted " + deletedCount + " file(s) from device") : "Deleted from device",
                        Toast.LENGTH_SHORT).show();
                reloadLibraryAsync(false);
            }
            pendingDeleteItems.clear();
            if (multiSelectMode) exitMultiSelectMode();
        } else if (requestCode == REQ_HIDE_TO_PRIVATE) {
            if (resultCode == RESULT_OK && !pendingPrivateVaultCopies.isEmpty()) {
                privateVault.commitVaultItems(pendingPrivateVaultCopies);
                MediaRepository.purgeItemsFromPlaylists(this, pendingPrivateSrcs);
                int moved = pendingPrivateVaultCopies.size();
                Toast.makeText(this,
                        "Moved " + moved + (moved == 1 ? " video" : " videos") + " to 🔒 Private",
                        Toast.LENGTH_LONG).show();
                pendingPrivateSrcs.clear();
                pendingPrivateVaultCopies.clear();
                reloadLibraryAsync(false);
            } else {
                privateVault.discardUncommitted(pendingPrivateVaultCopies);
                pendingPrivateSrcs.clear();
                pendingPrivateVaultCopies.clear();
                Toast.makeText(this, "Cancelled — video kept visible on phone", Toast.LENGTH_SHORT).show();
            }
        } else if (requestCode == REQ_PICK_VIDEO_FILE && resultCode == RESULT_OK && data != null && data.getData() != null) {
            Uri uri = data.getData();
            try {
                getContentResolver().takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION);
            } catch (Throwable ignored) {}
            settings.addPickedMediaUri(uri.toString());
            MediaRepository.markLibraryDirty();
            reloadLibraryAsync(false);
            String title = resolvePickedDisplayName(uri);
            VideoItem item = new VideoItem();
            item.uriString = uri.toString();
            item.displayName = title;
            item.title = title;
            item.isAudio = MediaRepository.isKnownAudioExtension(title);
            openPlayer(Collections.singletonList(item), 0);
        } else if (requestCode == REQ_PICK_SAF_FOLDER && resultCode == RESULT_OK && data != null && data.getData() != null) {
            Uri treeUri = data.getData();
            try {
                int takeFlags = data.getFlags() & (Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_GRANT_WRITE_URI_PERMISSION);
                if (takeFlags == 0) takeFlags = Intent.FLAG_GRANT_READ_URI_PERMISSION;
                getContentResolver().takePersistableUriPermission(treeUri, Intent.FLAG_GRANT_READ_URI_PERMISSION);
            } catch (Throwable ignored) {}
            settings.addSafFolderUri(treeUri.toString());
            MediaRepository.markLibraryDirty();
            Toast.makeText(this, "Folder added — scanning .rmvb & video files…", Toast.LENGTH_SHORT).show();
            reloadLibraryAsync(false);
        }
    }

    private void startVoiceControl() {
        Intent intent = new Intent(android.speech.RecognizerIntent.ACTION_RECOGNIZE_SPEECH);
        intent.putExtra(android.speech.RecognizerIntent.EXTRA_LANGUAGE_MODEL,
                android.speech.RecognizerIntent.LANGUAGE_MODEL_FREE_FORM);
        intent.putExtra(android.speech.RecognizerIntent.EXTRA_LANGUAGE, java.util.Locale.getDefault());
        intent.putExtra(android.speech.RecognizerIntent.EXTRA_PROMPT,
                "Say a command or search for a song, video, or channel");
        intent.putExtra(android.speech.RecognizerIntent.EXTRA_MAX_RESULTS, 1);
        try {
            startActivityForResult(intent, REQ_VOICE_CONTROL);
        } catch (android.content.ActivityNotFoundException e) {
            Toast.makeText(this, "No speech recognition service is available on this device",
                    Toast.LENGTH_LONG).show();
        }
    }

    private void handleVoiceCommand(String spokenText) {
        if (spokenText == null || spokenText.trim().isEmpty()) {
            Toast.makeText(this, "No voice command recognized", Toast.LENGTH_SHORT).show();
            return;
        }
        final String command = spokenText.trim().toLowerCase(java.util.Locale.US);
        if (command.equals("pause")) {
            MusicPlaybackService svc = MusicPlaybackService.getInstance();
            if (svc != null && svc.isPlaying()) {
                MusicPlaybackService.sendAction(this, MusicPlaybackService.ACTION_TOGGLE);
            } else {
                Toast.makeText(this, "Music is already paused", Toast.LENGTH_SHORT).show();
            }
            return;
        }
        if (command.equals("play") || command.equals("resume") || command.equals("continue")) {
            MusicPlaybackService svc = MusicPlaybackService.getInstance();
            if (svc != null && svc.hasQueue() && !svc.isPlaying()) {
                MusicPlaybackService.sendAction(this, MusicPlaybackService.ACTION_TOGGLE);
            } else if (svc == null || !svc.hasQueue()) {
                Toast.makeText(this, "Start a song first, then use voice playback controls",
                        Toast.LENGTH_SHORT).show();
            }
            return;
        }
        if (command.equals("toggle playback")) {
            MusicPlaybackService.sendAction(this, MusicPlaybackService.ACTION_TOGGLE);
            return;
        }
        if (command.equals("next") || command.equals("next song") || command.equals("next track")
                || command.equals("skip")) {
            MusicPlaybackService.sendAction(this, MusicPlaybackService.ACTION_NEXT);
            return;
        }
        if (command.equals("previous") || command.equals("previous song")
                || command.equals("previous track") || command.equals("go back")) {
            MusicPlaybackService.sendAction(this, MusicPlaybackService.ACTION_PREV);
            return;
        }
        if (command.equals("stop") || command.equals("stop music") || command.equals("stop playback")) {
            MusicPlaybackService.stopPlayback(this);
            return;
        }
        if (command.contains("music") || command.contains("songs")) {
            switchTabInternal(TAB_MUSIC, true);
            return;
        }
        if (command.contains("video") || command.contains("movies")) {
            switchTabInternal(TAB_ALL, true);
            return;
        }
        if (command.startsWith("play ")) {
            String titleQuery = command.substring("play ".length()).trim();
            VideoItem match = findVoiceMediaMatch(titleQuery);
            if (match != null) {
                List<VideoItem> queue = match.isAudio ? library.allMusic : library.allVideos;
                int index = queue.indexOf(match);
                if (index >= 0) {
                    openPlayer(queue, index);
                    return;
                }
            }
        }

        String query = command;
        if (query.startsWith("search for ")) query = query.substring("search for ".length()).trim();
        else if (query.startsWith("search ")) query = query.substring("search ".length()).trim();
        else if (query.startsWith("find ")) query = query.substring("find ".length()).trim();
        if (!query.isEmpty()) {
            searchEt.setText(query);
            searchEt.setSelection(searchEt.length());
            Toast.makeText(this, "Searching for " + query, Toast.LENGTH_SHORT).show();
        }
    }

    private VideoItem findVoiceMediaMatch(String titleQuery) {
        if (titleQuery == null || titleQuery.trim().isEmpty()) return null;
        String q = titleQuery.trim().toLowerCase(java.util.Locale.US);
        VideoItem partial = null;
        List<List<VideoItem>> sources = new ArrayList<>();
        sources.add(library.allMusic);
        sources.add(library.allVideos);
        for (List<VideoItem> source : sources) {
            for (VideoItem item : source) {
                String title = item.title != null ? item.title.toLowerCase(java.util.Locale.US) : "";
                if (title.equals(q)) return item;
                if (partial == null && (title.startsWith(q) || title.contains(q))) partial = item;
            }
        }
        return partial;
    }

    private void addLegacyFormatAccessStrip() {
        LinearLayout bar = new LinearLayout(this);
        bar.setOrientation(LinearLayout.HORIZONTAL);
        bar.setGravity(Gravity.CENTER_VERTICAL);
        bar.setBackground(UiHelper.borderedRectPx(
                this, UiHelper.BG_ELEVATED, UiHelper.withAlpha(UiHelper.ACCENT, 95), 1, 12));
        bar.setPadding(UiHelper.dp(this, 10), UiHelper.dp(this, 6),
                UiHelper.dp(this, 8), UiHelper.dp(this, 6));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.topMargin = UiHelper.dp(this, 6);
        bar.setLayoutParams(lp);

        TextView msg = new TextView(this);
        msg.setText("Missing .rmvb / .rm / .vob files?");
        msg.setTextColor(UiHelper.TEXT_SECONDARY);
        msg.setTextSize(11);
        msg.setSingleLine(true);
        msg.setEllipsize(TextUtils.TruncateAt.END);
        msg.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        bar.addView(msg);

        TextView folderBtn = UiHelper.makePill(this, "📂 Folder", false);
        folderBtn.setTextSize(10.5f);
        folderBtn.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { openSafFolderPicker(); }
        });
        bar.addView(folderBtn);

        TextView allowBtn = UiHelper.makePill(this, "All Files", true);
        allowBtn.setTextSize(10.5f);
        LinearLayout.LayoutParams abLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        abLp.leftMargin = UiHelper.dp(this, 5);
        allowBtn.setLayoutParams(abLp);
        allowBtn.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { requestAllFilesAccess(); }
        });
        bar.addView(allowBtn);
        subHeaderBox.addView(bar);
    }

    private void openDocumentPickerForVideo() {
        try {
            Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT);
            i.addCategory(Intent.CATEGORY_OPENABLE);
            i.setType("*/*");
            i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION);
            startActivityForResult(i, REQ_PICK_VIDEO_FILE);
        } catch (Throwable t) {
            Toast.makeText(this, "No file picker available", Toast.LENGTH_SHORT).show();
        }
    }

    private void openSafFolderPicker() {
        try {
            Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT_TREE);
            i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION
                    | Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION
                    | Intent.FLAG_GRANT_PREFIX_URI_PERMISSION);
            startActivityForResult(i, REQ_PICK_SAF_FOLDER);
        } catch (Throwable t) {
            Toast.makeText(this, "No folder picker available", Toast.LENGTH_SHORT).show();
        }
    }

    private void requestAllFilesAccess() {
        if (Build.VERSION.SDK_INT < 30) {
            reloadLibraryAsync(true);
            return;
        }
        try {
            Intent i = new Intent(android.provider.Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION,
                    Uri.parse("package:" + getPackageName()));
            startActivity(i);
        } catch (Throwable t) {
            try {
                startActivity(new Intent(android.provider.Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION));
            } catch (Throwable ignored) {
                openSafFolderPicker();
            }
        }
    }

    private String resolvePickedDisplayName(Uri uri) {
        android.database.Cursor c = null;
        try {
            c = getContentResolver().query(uri,
                    new String[]{android.provider.OpenableColumns.DISPLAY_NAME}, null, null, null);
            if (c != null && c.moveToFirst()) {
                String n = c.getString(0);
                if (n != null && !n.isEmpty()) return n;
            }
        } catch (Throwable ignored) {
        } finally {
            if (c != null) try { c.close(); } catch (Throwable ignored) {}
        }
        String seg = uri.getLastPathSegment();
        return (seg != null && !seg.isEmpty()) ? seg : "Video";
    }

    private void reloadPlaylistState() {
        if (openedPlaylist != null && !openedPlaylist.isSmart
                && !PlaylistStore.ID_PRIVATE.equals(openedPlaylist.id)) {
            for (PlaylistStore.Playlist p : playlistStore.getAll()) {
                if (p.id.equals(openedPlaylist.id)) { openedPlaylist = p; break; }
            }
        }
        rebuildSubHeader();
        rebuildVisibleRows();
        AppLang.applyToViewTree(this, searchControlRow);
        AppLang.applyToViewTree(this, multiSelectBar);
    }

    private void showPickPlaylistDialog(final VideoItem item) {
        final List<PlaylistStore.Playlist> pls = playlistStore.getAll();
        String[] names = new String[pls.size() + 1];
        for (int i = 0; i < pls.size(); i++) {
            names[i] = pls.get(i).name + " (" + pls.get(i).videoUris.size() + ")";
        }
        names[pls.size()] = "+ Create New Playlist";

        new AlertDialog.Builder(this)
                .setTitle("Add to Playlist")
                .setItems(names, new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface dialog, int which) {
                        if (which == pls.size()) {
                            showCreatePlaylistDialog(item);
                        } else {
                            PlaylistStore.Playlist chosen = pls.get(which);
                            boolean added = playlistStore.addVideoToPlaylist(chosen.id, item.uriString);
                            Toast.makeText(MainActivity.this,
                                    added ? "Added to " + chosen.name : "Already in " + chosen.name,
                                    Toast.LENGTH_SHORT).show();
                            if (activeTab == TAB_PLAYLISTS) reloadPlaylistState();
                        }
                    }
                })
                .show();
    }

    private void showCreatePlaylistDialog(final VideoItem autoAddItem) {
        final EditText et = new EditText(this);
        et.setHint("Playlist name");
        et.setSingleLine(true);
        int pad = UiHelper.dp(this, 16);
        LinearLayout wrap = new LinearLayout(this);
        wrap.setPadding(pad, pad / 2, pad, 0);
        wrap.addView(et, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        new AlertDialog.Builder(this)
                .setTitle("New Playlist")
                .setView(wrap)
                .setPositiveButton("Create", new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface dialog, int which) {
                        String name = et.getText().toString().trim();
                        if (name.isEmpty()) return;
                        PlaylistStore.Playlist created = playlistStore.createPlaylist(name);
                        if (autoAddItem != null) {
                            playlistStore.addVideoToPlaylist(created.id, autoAddItem.uriString);
                            Toast.makeText(MainActivity.this,
                                    "Added to " + created.name, Toast.LENGTH_SHORT).show();
                        }
                        if (activeTab == TAB_PLAYLISTS) {
                            rebuildSubHeader();
                            rebuildVisibleRows();
                        }
                    }
                })
                .setNegativeButton("Cancel", null)
                .show();
    }

    private void showPlaylistMenu(final PlaylistStore.Playlist playlist) {
        if (PlaylistStore.ID_PRIVATE.equals(playlist.id)) {
            final List<String> privOpts = new ArrayList<>();
            if (privateUnlocked) {
                privOpts.add("Open Private Vault");
                privOpts.add("Play All");
                privOpts.add("Change 4-Digit PIN");
                privOpts.add("Lock Private Vault");
            } else {
                privOpts.add(privateVault.hasPin() ? "🔓 Unlock with 4-Digit PIN" : "🔑 Set 4-Digit PIN & Open");
            }
            final String[] pArr = privOpts.toArray(new String[0]);
            new AlertDialog.Builder(this)
                    .setTitle("🔒 Private")
                    .setItems(pArr, new DialogInterface.OnClickListener() {
                        @Override
                        public void onClick(DialogInterface dialog, int which) {
                            String ch = pArr[which];
                            if ("Play All".equals(ch)) {
                                openPlayer(getPlaylistMedia(playlist), 0);
                            } else if ("Change 4-Digit PIN".equals(ch)) {
                                showSetPinDialog(true, null);
                            } else if ("Lock Private Vault".equals(ch)) {
                                lockPrivateVault();
                            } else {
                                openPlaylistWithPinCheck(playlist);
                            }
                        }
                    })
                    .show();
            return;
        }
        final List<String> optList = new ArrayList<>();
        optList.add("Play All");
        if (!playlist.isSmart) {
            optList.add("Rename");
            if (!PlaylistStore.ID_FAVOURITE.equals(playlist.id)) {
                optList.add("Delete");
            }
        }
        final String[] opts = optList.toArray(new String[0]);
        new AlertDialog.Builder(this)
                .setTitle(playlist.name)
                .setItems(opts, new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface dialog, int which) {
                        String ch = opts[which];
                        if ("Play All".equals(ch)) openPlayer(getPlaylistMedia(playlist), 0);
                        else if ("Rename".equals(ch)) showRenamePlaylistDialog(playlist);
                        else if ("Delete".equals(ch)) {
                            playlistStore.deletePlaylist(playlist.id);
                            rebuildVisibleRows();
                        }
                    }
                })
                .show();
    }

    private void showRenamePlaylistDialog(final PlaylistStore.Playlist playlist) {
        final EditText et = new EditText(this);
        et.setText(playlist.name);
        et.setSingleLine(true);
        int pad = UiHelper.dp(this, 16);
        LinearLayout wrap = new LinearLayout(this);
        wrap.setPadding(pad, pad / 2, pad, 0);
        wrap.addView(et, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        new AlertDialog.Builder(this)
                .setTitle("Rename Playlist")
                .setView(wrap)
                .setPositiveButton("Save", new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface dialog, int which) {
                        String name = et.getText().toString().trim();
                        if (!name.isEmpty()) {
                            playlistStore.renamePlaylist(playlist.id, name);
                            reloadPlaylistState();
                        }
                    }
                })
                .setNegativeButton("Cancel", null)
                .show();
    }

    private void showAddMediaToPlaylistDialog(final PlaylistStore.Playlist playlist) {
        final List<VideoItem> all = new ArrayList<>();
        all.addAll(library.recentVideos);
        all.addAll(library.recentMusic);
        if (all.isEmpty()) {
            Toast.makeText(this, "No videos or music found on phone", Toast.LENGTH_SHORT).show();
            return;
        }
        String[] labels = new String[all.size()];
        final boolean[] checked = new boolean[all.size()];
        for (int i = 0; i < all.size(); i++) {
            VideoItem v = all.get(i);
            labels[i] = (v.isAudio ? "♫ " : "🎬 ") + v.title + " (" + v.folderName + ")";
            checked[i] = playlist.videoUris.contains(v.uriString);
        }
        new AlertDialog.Builder(this)
                .setTitle("Add Media to " + playlist.name)
                .setMultiChoiceItems(labels, checked, new DialogInterface.OnMultiChoiceClickListener() {
                    @Override public void onClick(DialogInterface dialog, int which, boolean isChecked) {
                        checked[which] = isChecked;
                    }
                })
                .setPositiveButton("Save", new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface dialog, int which) {
                        for (int i = 0; i < all.size(); i++) {
                            String uri = all.get(i).uriString;
                            if (checked[i]) playlistStore.addVideoToPlaylist(playlist.id, uri);
                            else playlistStore.removeVideoFromPlaylist(playlist.id, uri);
                        }
                        reloadPlaylistState();
                    }
                })
                .setNegativeButton("Cancel", null)
                .show();
    }

    private void showMediaInfoDialog(VideoItem v) {
        String durText = UniversalPlayer.isHttpStream(v.uriString)
                ? "Live Stream"
                : (v.durationMs > 0 ? VideoItem.formatDuration(v.durationMs) : "Unknown");
        String info = "Title: " + v.displayName
                + (v.isAudio ? "\nArtist: " + v.artist + "\nAlbum: " + v.album : "")
                + "\nFolder: " + v.folderName
                + "\nPath: " + v.path
                + "\nDuration: " + durText
                + "\nSize: " + VideoItem.formatSize(v.sizeBytes)
                + (v.isAudio ? "" : "\nResolution: " + v.width + " × " + v.height)
                + "\nAdded: " + MediaRepository.formatRelativeTime(Math.max(v.dateAddedSec, v.dateModifiedSec));
        new AlertDialog.Builder(this)
                .setTitle("Media Info")
                .setMessage(info)
                .setPositiveButton("Close", null)
                .show();
    }

    private static class GridRowHolder {
        final int type;
        final int cols;
        final LinearLayout rowRoot;
        final View[] slots;
        final Object[] holders;

        GridRowHolder(int type, int cols, LinearLayout rowRoot) {
            this.type = type;
            this.cols = cols;
            this.rowRoot = rowRoot;
            this.slots = new View[cols];
            this.holders = new Object[cols];
        }
    }

    private static class MediaHolder {
        LinearLayout card;
        FrameLayout thumbBox;
        TextView noteTv;
        ImageView iv;
        TextView durBadge;
        FrameLayout resumeTrack;
        View resumeFill;
        TextView titleTv;
        LinearLayout badgesRow;
        TextView resBadge;
        TextView dlBadge;
        TextView resumeBadge;
        TextView metaTv;
        TextView menuBtn;
        TextView checkBadge;
        VideoItem boundItem;
        int boundPos;
        boolean wasAudio = false;
    }

    private static class FolderHolder {
        LinearLayout card;
        FrameLayout previewBox;
        ImageView collageIv;
        TextView icon;
        TextView countPill;
        TextView nameTv;
        TextView pathTv;
        TextView statsTv;
        FolderItem boundFolder;
        int cols = 1;
        boolean audioOnly = false;
        String lastStyleKey = "";
        boolean lastHasCollage = false;
    }

    private List<VideoItem> selectFolderPreviewItems(FolderItem f, boolean audioOnly) {
        if (f == null) return Collections.emptyList();
        List<VideoItem> all = f.collectAllMediaRecursive();
        if (all.isEmpty()) return Collections.emptyList();
        List<VideoItem> picked = new ArrayList<>();
        for (VideoItem v : all) {
            if (v != null && v.uriString != null && v.isAudio == audioOnly) {
                picked.add(v);
            }
        }
        if (picked.isEmpty() && !audioOnly) {
            for (VideoItem v : all) {
                if (v != null && v.uriString != null) picked.add(v);
            }
        }
        if (picked.isEmpty()) return Collections.emptyList();
        Collections.sort(picked, new Comparator<VideoItem>() {
            @Override public int compare(VideoItem a, VideoItem b) {
                int c = Long.compare(b.dateModifiedSec, a.dateModifiedSec);
                if (c != 0) return c;
                String ua = a.uriString != null ? a.uriString : "";
                String ub = b.uriString != null ? b.uriString : "";
                return ua.compareTo(ub);
            }
        });
        int lim = Math.min(8, picked.size());
        return new ArrayList<>(picked.subList(0, lim));
    }

    private void applyFolderVisualState(FolderHolder h, boolean hasCollage) {
        if (h == null || h.icon == null || h.collageIv == null) return;
        h.collageIv.setVisibility(hasCollage ? View.VISIBLE : View.GONE);
        if (h.lastHasCollage == hasCollage && h.icon.getLayoutParams() != null) {
            return;
        }
        h.lastHasCollage = hasCollage;
        if (hasCollage) {
            int badgeSz = UiHelper.dp(MainActivity.this, h.cols == 1 ? 22 : (h.cols >= 4 ? 18 : 24));
            FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(
                    badgeSz, badgeSz, Gravity.TOP | Gravity.START);
            int m = UiHelper.dp(MainActivity.this, h.cols >= 3 ? 4 : 5);
            lp.setMargins(m, m, 0, 0);
            h.icon.setLayoutParams(lp);
            h.icon.setTextSize(h.cols == 1 ? 11 : (h.cols >= 4 ? 9.5f : 12));
            h.icon.setBackground(UiHelper.roundRectPx(MainActivity.this, Color.argb(175, 10, 14, 24), 7));
        } else {
            FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT, Gravity.CENTER);
            h.icon.setLayoutParams(lp);
            h.icon.setTextSize(h.cols == 1 ? 26 : (h.cols == 2 ? 36 : (h.cols == 3 ? 28 : 22)));
            h.icon.setBackground(null);
        }
    }

    private class LibraryAdapter extends BaseAdapter {
        @Override public int getCount() { return displayRows.size(); }
        @Override public Object getItem(int position) {
            return (position >= 0 && position < displayRows.size()) ? displayRows.get(position) : null;
        }
        @Override public long getItemId(int position) { return position; }
        @Override public int getViewTypeCount() { return 3; }

        @Override
        public int getItemViewType(int position) {
            if (position < 0 || position >= displayRows.size()) return GRID_MEDIA;
            GridRow row = (GridRow) displayRows.get(position);
            return row.type;
        }

        @Override
        public View getView(final int position, View convertView, ViewGroup parent) {
            if (position < 0 || position >= displayRows.size()) {
                return convertView != null ? convertView : new View(MainActivity.this);
            }
            GridRow row = (GridRow) displayRows.get(position);
            switch (row.type) {
                case GRID_FOLDER: return bindFolderGridRow(row, convertView);
                case GRID_PLAYLIST: return bindPlaylistGridRow(row, convertView);
                default: return bindMediaGridRow(row, convertView);
            }
        }

        private GridRowHolder createRowShell(int type, int cols) {
            LinearLayout rowRoot = new LinearLayout(MainActivity.this);
            rowRoot.setOrientation(LinearLayout.HORIZONTAL);
            rowRoot.setBaselineAligned(false);
            int vPad = UiHelper.dp(MainActivity.this, cols == 1 ? 4 : 3);
            rowRoot.setPadding(0, vPad, 0, vPad);
            GridRowHolder grh = new GridRowHolder(type, cols, rowRoot);
            int gap = UiHelper.dp(MainActivity.this, cols <= 2 ? 8 : 6);
            for (int c = 0; c < cols; c++) {
                View slot;
                Object cellHolder;
                if (type == GRID_FOLDER) {
                    FolderHolder fh = createFolderCell(cols);
                    slot = fh.card;
                    cellHolder = fh;
                } else if (type == GRID_PLAYLIST) {
                    PlaylistHolder ph = createPlaylistCell(cols);
                    slot = ph.card;
                    cellHolder = ph;
                } else {
                    MediaHolder mh = createMediaCell(cols);
                    slot = mh.card;
                    cellHolder = mh;
                }
                LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                        0, ViewGroup.LayoutParams.MATCH_PARENT, 1f);
                if (cols > 1) {
                    lp.leftMargin = c == 0 ? 0 : gap / 2;
                    lp.rightMargin = c == cols - 1 ? 0 : gap / 2;
                }
                slot.setLayoutParams(lp);
                grh.slots[c] = slot;
                grh.holders[c] = cellHolder;
                rowRoot.addView(slot);
            }
            rowRoot.setTag(grh);
            return grh;
        }

        private GridRowHolder ensureRowShell(GridRow row, View convertView) {
            if (convertView != null && convertView.getTag() instanceof GridRowHolder) {
                GridRowHolder existing = (GridRowHolder) convertView.getTag();
                if (existing.type == row.type && existing.cols == row.cols) {
                    return existing;
                }
            }
            return createRowShell(row.type, row.cols);
        }

        private int approxSlotInnerWidthPx(int cols, int cardPadDp) {
            int gapDp = cols <= 2 ? 8 : 6;
            int sideMarginDp = getResponsiveSideMarginDp() * 2;
            int totalMarginDp = sideMarginDp + Math.max(0, cols - 1) * gapDp;
            int screenW = getResources().getDisplayMetrics().widthPixels;
            int cardW = Math.max(UiHelper.dp(MainActivity.this, 60),
                    (screenW - UiHelper.dp(MainActivity.this, totalMarginDp)) / Math.max(1, cols));
            return Math.max(UiHelper.dp(MainActivity.this, 44), cardW - UiHelper.dp(MainActivity.this, cardPadDp * 2));
        }

        private MediaHolder createMediaCell(int cols) {
            final MediaHolder h = new MediaHolder();
            boolean isGrid = cols >= 2;
            int padDp = !isGrid ? 10 : (cols == 2 ? 7 : (cols == 3 ? 6 : 4));
            h.card = new LinearLayout(MainActivity.this);
            h.card.setOrientation(isGrid ? LinearLayout.VERTICAL : LinearLayout.HORIZONTAL);
            h.card.setGravity(isGrid ? Gravity.NO_GRAVITY : Gravity.CENTER_VERTICAL);
            h.card.setBackground(UiHelper.borderedRectPx(
                    MainActivity.this, UiHelper.BG_CARD, UiHelper.BORDER_SUBTLE, 1, cols >= 3 ? 11 : 14));
            h.card.setElevation(UiHelper.dp(MainActivity.this, isGrid ? 2 : 3));
            int pad = UiHelper.dp(MainActivity.this, padDp);
            h.card.setPadding(pad, pad, pad, pad);

            h.thumbBox = new FrameLayout(MainActivity.this);
            h.thumbBox.setBackground(UiHelper.makeGradientCard(
                    MainActivity.this,
                    UiHelper.blendColor(UiHelper.BG_ELEVATED, UiHelper.ACCENT, 0.14f),
                    UiHelper.BG_ELEVATED,
                    UiHelper.withAlpha(UiHelper.ACCENT, 70),
                    1, 10));
            h.thumbBox.setClipToOutline(true);

            h.noteTv = new TextView(MainActivity.this);
            h.noteTv.setText("♫");
            h.noteTv.setTextSize(!isGrid ? 26 : (cols == 2 ? 25 : (cols == 3 ? 21 : 17)));
            h.noteTv.setTextColor(UiHelper.ACCENT);
            h.noteTv.setGravity(Gravity.CENTER);
            h.thumbBox.addView(h.noteTv);

            h.iv = new ImageView(MainActivity.this);
            h.iv.setScaleType(ImageView.ScaleType.CENTER_CROP);
            h.iv.setLayoutParams(new FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
            h.thumbBox.addView(h.iv);

            h.durBadge = UiHelper.makeBadge(
                    MainActivity.this, "0:00", Color.argb(200, 0, 0, 0), Color.WHITE);
            if (cols >= 3) h.durBadge.setTextSize(8.5f);
            else if (cols == 2) h.durBadge.setTextSize(9.5f);
            FrameLayout.LayoutParams dbLp = new FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT,
                    Gravity.BOTTOM | Gravity.END);
            dbLp.setMargins(0, 0, UiHelper.dp(MainActivity.this, 4), UiHelper.dp(MainActivity.this, 6));
            h.durBadge.setLayoutParams(dbLp);
            h.thumbBox.addView(h.durBadge);

            h.resumeTrack = new FrameLayout(MainActivity.this);
            h.resumeTrack.setBackgroundColor(Color.argb(140, 0, 0, 0));
            h.resumeTrack.setLayoutParams(new FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, UiHelper.dp(MainActivity.this, 3), Gravity.BOTTOM));
            h.resumeFill = new View(MainActivity.this);
            h.resumeFill.setBackgroundColor(UiHelper.ACCENT);
            h.resumeTrack.addView(h.resumeFill);
            h.thumbBox.addView(h.resumeTrack);

            if (isGrid) {
                h.resBadge = UiHelper.makeBadge(MainActivity.this, "", Color.argb(190, 15, 23, 42), UiHelper.ACCENT);
                h.resBadge.setTextSize(cols == 2 ? 9f : 8f);
                FrameLayout.LayoutParams rbLp = new FrameLayout.LayoutParams(
                        ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT,
                        Gravity.TOP | Gravity.START);
                rbLp.setMargins(UiHelper.dp(MainActivity.this, 4), UiHelper.dp(MainActivity.this, 4), 0, 0);
                h.resBadge.setLayoutParams(rbLp);
                h.thumbBox.addView(h.resBadge);

                h.menuBtn = new TextView(MainActivity.this);
                h.menuBtn.setText("⋮");
                h.menuBtn.setTextColor(Color.WHITE);
                h.menuBtn.setTextSize(14);
                h.menuBtn.setGravity(Gravity.CENTER);
                h.menuBtn.setBackground(UiHelper.roundRectPx(MainActivity.this, Color.argb(155, 0, 0, 0), 12));
                FrameLayout.LayoutParams mbLp = new FrameLayout.LayoutParams(
                        UiHelper.dp(MainActivity.this, 24), UiHelper.dp(MainActivity.this, 24),
                        Gravity.TOP | Gravity.END);
                mbLp.setMargins(0, UiHelper.dp(MainActivity.this, 4), UiHelper.dp(MainActivity.this, 4), 0);
                h.menuBtn.setLayoutParams(mbLp);
                h.menuBtn.setVisibility(cols <= 3 ? View.VISIBLE : View.GONE);
                h.thumbBox.addView(h.menuBtn);
            }

            h.checkBadge = new TextView(MainActivity.this);
            h.checkBadge.setText("☐");
            h.checkBadge.setTextSize(13f);
            h.checkBadge.setTypeface(null, Typeface.BOLD);
            h.checkBadge.setGravity(Gravity.CENTER);
            h.checkBadge.setTextColor(Color.WHITE);
            FrameLayout.LayoutParams cbLp = new FrameLayout.LayoutParams(
                    UiHelper.dp(MainActivity.this, 24), UiHelper.dp(MainActivity.this, 24),
                    Gravity.TOP | Gravity.END);
            cbLp.setMargins(0, UiHelper.dp(MainActivity.this, 4), UiHelper.dp(MainActivity.this, 4), 0);
            h.checkBadge.setLayoutParams(cbLp);
            h.checkBadge.setVisibility(View.GONE);
            h.thumbBox.addView(h.checkBadge);

            h.card.addView(h.thumbBox);

            LinearLayout infoCol = new LinearLayout(MainActivity.this);
            infoCol.setOrientation(LinearLayout.VERTICAL);
            if (isGrid) {
                LinearLayout.LayoutParams icLp = new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                icLp.topMargin = UiHelper.dp(MainActivity.this, cols == 4 ? 4 : 6);
                infoCol.setLayoutParams(icLp);
            } else {
                LinearLayout.LayoutParams icLp = new LinearLayout.LayoutParams(
                        0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
                icLp.leftMargin = UiHelper.dp(MainActivity.this, 10);
                infoCol.setLayoutParams(icLp);
            }

            h.titleTv = new TextView(MainActivity.this);
            h.titleTv.setTextColor(UiHelper.TEXT_PRIMARY);
            h.titleTv.setTextSize(!isGrid ? 14 : (cols == 2 ? 12.5f : (cols == 3 ? 11.2f : 10f)));
            h.titleTv.setTypeface(null, Typeface.BOLD);
            h.titleTv.setMaxLines(2);
            h.titleTv.setEllipsize(TextUtils.TruncateAt.END);
            infoCol.addView(h.titleTv);

            LinearLayout badges = new LinearLayout(MainActivity.this);
            h.badgesRow = badges;
            badges.setOrientation(LinearLayout.HORIZONTAL);
            LinearLayout.LayoutParams bLp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            bLp.topMargin = UiHelper.dp(MainActivity.this, isGrid ? 3 : 5);
            badges.setLayoutParams(bLp);

            if (!isGrid) {
                h.resBadge = UiHelper.makeBadge(MainActivity.this, "", UiHelper.ACCENT_DIM, UiHelper.ACCENT);
                badges.addView(h.resBadge);
            }

            h.dlBadge = UiHelper.makeBadge(MainActivity.this, isGrid ? "DL" : "Downloaded",
                    Color.parseColor("#133A2E"), UiHelper.GREEN);
            if (!isGrid) {
                LinearLayout.LayoutParams dlLp = new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                dlLp.leftMargin = UiHelper.dp(MainActivity.this, 5);
                h.dlBadge.setLayoutParams(dlLp);
            } else {
                h.dlBadge.setTextSize(8.5f);
            }
            badges.addView(h.dlBadge);

            h.resumeBadge = UiHelper.makeBadge(MainActivity.this, "Resume",
                    Color.parseColor("#3B2A12"), UiHelper.AMBER);
            LinearLayout.LayoutParams rsLp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            rsLp.leftMargin = UiHelper.dp(MainActivity.this, 4);
            h.resumeBadge.setLayoutParams(rsLp);
            if (isGrid) h.resumeBadge.setTextSize(8.5f);
            badges.addView(h.resumeBadge);
            infoCol.addView(badges);

            h.metaTv = new TextView(MainActivity.this);
            h.metaTv.setTextColor(UiHelper.TEXT_SECONDARY);
            h.metaTv.setTextSize(!isGrid ? 11 : (cols == 2 ? 10.5f : 10f));
            h.metaTv.setSingleLine(true);
            h.metaTv.setEllipsize(TextUtils.TruncateAt.END);
            LinearLayout.LayoutParams mLp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            mLp.topMargin = UiHelper.dp(MainActivity.this, isGrid ? 2 : 4);
            h.metaTv.setLayoutParams(mLp);
            infoCol.addView(h.metaTv);
            h.card.addView(infoCol);

            if (!isGrid) {
                h.menuBtn = new TextView(MainActivity.this);
                h.menuBtn.setText("⋮");
                h.menuBtn.setTextColor(UiHelper.TEXT_SECONDARY);
                h.menuBtn.setTextSize(20);
                h.menuBtn.setGravity(Gravity.CENTER);
                h.menuBtn.setPadding(UiHelper.dp(MainActivity.this, 10), UiHelper.dp(MainActivity.this, 8),
                        UiHelper.dp(MainActivity.this, 6), UiHelper.dp(MainActivity.this, 8));
                h.card.addView(h.menuBtn);
            }

            h.menuBtn.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View view) {
                    if (h.boundItem != null) showMediaMenu(h.boundItem, cachedMediaList, h.boundPos);
                }
            });
            h.card.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View view) {
                    if (h.boundItem == null) return;
                    if (multiSelectMode) {
                        if (UniversalPlayer.isHttpStream(h.boundItem.uriString)) return;
                        if (selectedDeleteUris.contains(h.boundItem.uriString)) {
                            selectedDeleteUris.remove(h.boundItem.uriString);
                        } else {
                            selectedDeleteUris.add(h.boundItem.uriString);
                        }
                        updateMultiSelectBar();
                        if (listAdapter != null) listAdapter.notifyDataSetChanged();
                    } else {
                        openPlayer(cachedMediaList, h.boundPos);
                    }
                }
            });
            h.card.setOnLongClickListener(new View.OnLongClickListener() {
                @Override public boolean onLongClick(View view) {
                    if (h.boundItem == null) return true;
                    if (multiSelectMode) {
                        h.card.performClick();
                    } else {
                        showMediaMenu(h.boundItem, cachedMediaList, h.boundPos);
                    }
                    return true;
                }
            });
            return h;
        }

        private View bindMediaGridRow(GridRow row, View convertView) {
            GridRowHolder grh = ensureRowShell(row, convertView);
            int cols = row.cols;
            int padDp = cols == 1 ? 10 : (cols == 2 ? 7 : (cols == 3 ? 6 : 4));
            int gridTrackW = approxSlotInnerWidthPx(cols, padDp);
            boolean roomyGrid = cols == 1 || gridTrackW >= UiHelper.dp(MainActivity.this, 148);
            for (int c = 0; c < cols; c++) {
                MediaHolder h = (MediaHolder) grh.holders[c];
                // If this cell is being recycled while hosting an active preview, stop it cleanly.
                if (previewActiveHolder == h) {
                    restoreActivePreviewCardThumbnail();
                }
                if (c >= row.items.size()) {
                    h.boundItem = null;
                    grh.slots[c].setVisibility(View.INVISIBLE);
                    continue;
                }
                grh.slots[c].setVisibility(View.VISIBLE);
                VideoItem v = (VideoItem) row.items.get(c);
                h.boundItem = v;
                h.boundPos = row.mediaIndices.get(c);

                int thumbW;
                int thumbH;
                if (cols == 1) {
                    thumbW = v.isAudio ? UiHelper.dp(MainActivity.this, 68) : UiHelper.dp(MainActivity.this, 120);
                    thumbH = v.isAudio ? UiHelper.dp(MainActivity.this, 68) : UiHelper.dp(MainActivity.this, 72);
                } else {
                    thumbW = ViewGroup.LayoutParams.MATCH_PARENT;
                    if (v.isAudio) {
                        thumbH = Math.max(UiHelper.dp(MainActivity.this, 56),
                                Math.min(UiHelper.dp(MainActivity.this, 136), Math.round(gridTrackW * 0.56f)));
                    } else {
                        thumbH = Math.max(UiHelper.dp(MainActivity.this, 64),
                                Math.min(UiHelper.dp(MainActivity.this, 185), Math.round(gridTrackW * 9f / 16f)));
                    }
                }
                ViewGroup.LayoutParams tLp = h.thumbBox.getLayoutParams();
                if (tLp == null || tLp.width != thumbW || tLp.height != thumbH || h.wasAudio != v.isAudio) {
                    h.thumbBox.setLayoutParams(new LinearLayout.LayoutParams(thumbW, thumbH));
                    h.wasAudio = v.isAudio;
                }
                if (cols >= 2) {
                    h.titleTv.setTextSize(roomyGrid ? 12.5f : (cols == 3 ? 11.2f : 10.2f));
                    if (h.badgesRow != null) h.badgesRow.setVisibility(roomyGrid ? View.VISIBLE : View.GONE);
                    if (h.metaTv != null) h.metaTv.setVisibility(roomyGrid ? View.VISIBLE : View.GONE);
                    if (h.menuBtn != null) h.menuBtn.setVisibility(!multiSelectMode && (cols <= 3 || roomyGrid) ? View.VISIBLE : View.GONE);
                }
                boolean isSelected = multiSelectMode && v.uriString != null && selectedDeleteUris.contains(v.uriString);
                if (h.checkBadge != null) {
                    if (multiSelectMode && !UniversalPlayer.isHttpStream(v.uriString)) {
                        h.checkBadge.setVisibility(View.VISIBLE);
                        h.checkBadge.setText(isSelected ? "✓" : "");
                        h.checkBadge.setBackground(UiHelper.roundRectPx(
                                MainActivity.this,
                                isSelected ? UiHelper.ACCENT : Color.argb(150, 0, 0, 0),
                                12));
                    } else {
                        h.checkBadge.setVisibility(View.GONE);
                    }
                }
                h.card.setBackground(UiHelper.borderedRectPx(
                        MainActivity.this,
                        isSelected ? UiHelper.blendColor(UiHelper.BG_CARD, UiHelper.ACCENT, 0.22f) : UiHelper.BG_CARD,
                        isSelected ? UiHelper.ACCENT : UiHelper.BORDER_SUBTLE,
                        isSelected ? 2 : 1,
                        cols >= 3 ? 11 : 14));
                h.noteTv.setText(v.isAudio ? "♫" : "🎬");
                h.noteTv.setVisibility(View.VISIBLE);
                ThumbnailLoader.load(MainActivity.this, v, h.iv, throttledMetaRefreshRunnable);

                applyMediaBadges(h, v, roomyGrid ? Math.min(cols, 2) : cols);
                h.titleTv.setText(v.title);
                h.dlBadge.setVisibility((cols <= 2 || roomyGrid) && v.isInDownloadFolder() ? View.VISIBLE : View.GONE);

                int savedMs = (!v.isAudio && v.durationMs > 0) ? settings.getSavedPosition(v.uriString) : 0;
                if (savedMs > 2000 && savedMs < v.durationMs - 3000) {
                    h.resumeTrack.setVisibility(View.VISIBLE);
                    float ratio = Math.max(0.05f, Math.min(1f, savedMs / (float) v.durationMs));
                    int trackW = cols == 1 ? thumbW : gridTrackW;
                    int fillW = Math.max(1, Math.round(trackW * ratio));
                    ViewGroup.LayoutParams rLp = h.resumeFill.getLayoutParams();
                    if (rLp == null || rLp.width != fillW) {
                        h.resumeFill.setLayoutParams(new FrameLayout.LayoutParams(
                                fillW, ViewGroup.LayoutParams.MATCH_PARENT));
                    }
                    if (cols <= 2 || roomyGrid) {
                        h.resumeBadge.setVisibility(View.VISIBLE);
                        h.resumeBadge.setText(cols == 1 ? ("Resume " + VideoItem.formatDuration(savedMs)) : "Resume");
                    } else {
                        h.resumeBadge.setVisibility(View.GONE);
                    }
                } else {
                    h.resumeTrack.setVisibility(View.GONE);
                    h.resumeBadge.setVisibility(View.GONE);
                }

                if (cols < 4 || roomyGrid) {
                    String rel = MediaRepository.formatRelativeTime(Math.max(v.dateAddedSec, v.dateModifiedSec));
                    if (cols == 1) {
                        String prefix = v.isAudio ? (v.artist + " • " + v.folderName) : v.folderName;
                        h.metaTv.setText(prefix + " • " + VideoItem.formatSize(v.sizeBytes)
                                + (rel.isEmpty() ? "" : " • " + rel));
                    } else if (cols == 2 || roomyGrid) {
                        String lead = v.isAudio ? (v.artist != null && !v.artist.isEmpty() ? v.artist : v.folderName) : v.folderName;
                        h.metaTv.setText(lead + " • " + VideoItem.formatSize(v.sizeBytes));
                    } else {
                        h.metaTv.setText(VideoItem.formatSize(v.sizeBytes) + (rel.isEmpty() ? "" : " • " + rel));
                    }
                }
            }
            return grh.rowRoot;
        }

        private FolderHolder createFolderCell(int cols) {
            final FolderHolder h = new FolderHolder();
            h.cols = cols;
            boolean isGrid = cols >= 2;
            h.card = new LinearLayout(MainActivity.this);
            h.card.setOrientation(isGrid ? LinearLayout.VERTICAL : LinearLayout.HORIZONTAL);
            h.card.setGravity(isGrid ? Gravity.TOP : Gravity.CENTER_VERTICAL);
            h.card.setBackground(UiHelper.borderedRectPx(
                    MainActivity.this, UiHelper.BG_CARD, UiHelper.BORDER_SUBTLE, 1, cols >= 3 ? 12 : 14));
            h.card.setElevation(UiHelper.dp(MainActivity.this, 2));
            int pad = UiHelper.dp(MainActivity.this, !isGrid ? 10 : (cols == 2 ? 8 : (cols == 3 ? 7 : 5)));
            h.card.setPadding(pad, pad, pad, pad);

            h.previewBox = new FrameLayout(MainActivity.this);
            h.previewBox.setClipToOutline(true);
            int padDp = !isGrid ? 10 : (cols == 2 ? 8 : (cols == 3 ? 7 : 5));
            int slotW = approxSlotInnerWidthPx(cols, padDp);
            int prevW = !isGrid ? UiHelper.dp(MainActivity.this, 78) : ViewGroup.LayoutParams.MATCH_PARENT;
            int prevH = !isGrid ? UiHelper.dp(MainActivity.this, 64)
                    : Math.max(UiHelper.dp(MainActivity.this, 76),
                    Math.min(UiHelper.dp(MainActivity.this, 152), Math.round(slotW * 0.60f)));
            h.previewBox.setLayoutParams(new LinearLayout.LayoutParams(prevW, prevH));

            h.collageIv = new ImageView(MainActivity.this);
            h.collageIv.setScaleType(ImageView.ScaleType.CENTER_CROP);
            h.collageIv.setLayoutParams(new FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
            h.collageIv.setVisibility(View.GONE);
            h.previewBox.addView(h.collageIv);

            h.icon = new TextView(MainActivity.this);
            h.icon.setGravity(Gravity.CENTER);
            h.icon.setTextSize(!isGrid ? 26 : (cols == 2 ? 36 : (cols == 3 ? 28 : 22)));
            h.icon.setLayoutParams(new FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT, Gravity.CENTER));
            h.previewBox.addView(h.icon);

            h.countPill = UiHelper.makeBadge(MainActivity.this, "", Color.argb(195, 8, 12, 22), Color.WHITE);
            h.countPill.setTextSize(cols >= 4 ? 8f : 9.2f);
            h.countPill.setPadding(UiHelper.dp(MainActivity.this, 5), UiHelper.dp(MainActivity.this, 1),
                    UiHelper.dp(MainActivity.this, 5), UiHelper.dp(MainActivity.this, 1));
            FrameLayout.LayoutParams cpLp = new FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT,
                    Gravity.BOTTOM | Gravity.END);
            cpLp.setMargins(0, 0, UiHelper.dp(MainActivity.this, 5), UiHelper.dp(MainActivity.this, 5));
            h.countPill.setLayoutParams(cpLp);
            h.countPill.setVisibility(isGrid ? View.VISIBLE : View.GONE);
            h.previewBox.addView(h.countPill);

            h.card.addView(h.previewBox);

            LinearLayout col = new LinearLayout(MainActivity.this);
            col.setOrientation(LinearLayout.VERTICAL);
            if (isGrid) {
                col.setGravity(Gravity.CENTER_HORIZONTAL);
                LinearLayout.LayoutParams cLp = new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                cLp.topMargin = UiHelper.dp(MainActivity.this, 7);
                col.setLayoutParams(cLp);
            } else {
                LinearLayout.LayoutParams cLp = new LinearLayout.LayoutParams(
                        0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
                cLp.leftMargin = UiHelper.dp(MainActivity.this, 12);
                col.setLayoutParams(cLp);
            }

            h.nameTv = new TextView(MainActivity.this);
            h.nameTv.setTextColor(UiHelper.TEXT_PRIMARY);
            h.nameTv.setTextSize(!isGrid ? 15 : (cols == 2 ? 13 : (cols == 3 ? 11.5f : 10.2f)));
            h.nameTv.setTypeface(null, Typeface.BOLD);
            h.nameTv.setMaxLines(isGrid ? 2 : 1);
            h.nameTv.setSingleLine(!isGrid);
            h.nameTv.setEllipsize(TextUtils.TruncateAt.END);
            if (isGrid) h.nameTv.setGravity(Gravity.CENTER_HORIZONTAL);
            col.addView(h.nameTv);

            h.pathTv = new TextView(MainActivity.this);
            h.pathTv.setTextColor(UiHelper.TEXT_SECONDARY);
            h.pathTv.setTextSize(11);
            h.pathTv.setSingleLine(true);
            h.pathTv.setEllipsize(TextUtils.TruncateAt.END);
            if (isGrid) h.pathTv.setVisibility(View.GONE);
            col.addView(h.pathTv);

            h.statsTv = new TextView(MainActivity.this);
            h.statsTv.setTextColor(UiHelper.ACCENT);
            h.statsTv.setTextSize(!isGrid ? 11 : (cols == 2 ? 10.2f : (cols == 3 ? 9.5f : 8.5f)));
            h.statsTv.setSingleLine(true);
            h.statsTv.setEllipsize(TextUtils.TruncateAt.END);
            if (isGrid) h.statsTv.setGravity(Gravity.CENTER_HORIZONTAL);
            LinearLayout.LayoutParams stLp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            stLp.topMargin = UiHelper.dp(MainActivity.this, 3);
            h.statsTv.setLayoutParams(stLp);
            col.addView(h.statsTv);
            h.card.addView(col);

            if (!isGrid) {
                TextView arrow = new TextView(MainActivity.this);
                arrow.setText("›");
                arrow.setTextColor(UiHelper.TEXT_SECONDARY);
                arrow.setTextSize(22);
                arrow.setPadding(UiHelper.dp(MainActivity.this, 8), 0, UiHelper.dp(MainActivity.this, 4), 0);
                h.card.addView(arrow);
            }

            h.card.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) {
                    if (h.boundFolder == null) return;
                    if (activeTab == TAB_MUSIC) {
                        openedMusicFolder = h.boundFolder;
                    } else if (settings.isFolderHierarchyEnabled() && h.boundFolder.isTreeNode) {
                        currentTreeFolder = h.boundFolder;
                    } else {
                        openedFolder = h.boundFolder;
                    }
                    if (listView != null) listView.setSelection(0);
                    rebuildSubHeader();
                    rebuildVisibleRows();
                }
            });
            return h;
        }

        private View bindFolderGridRow(GridRow row, View convertView) {
            GridRowHolder grh = ensureRowShell(row, convertView);
            int cols = row.cols;
            boolean isMus = activeTab == TAB_MUSIC;
            int padDp = cols == 1 ? 10 : (cols == 2 ? 8 : (cols == 3 ? 7 : 5));
            int gridTrackW = approxSlotInnerWidthPx(cols, padDp);
            boolean collageOn = settings != null && settings.isFolderCollageEnabled();
            for (int c = 0; c < cols; c++) {
                final FolderHolder h = (FolderHolder) grh.holders[c];
                h.cols = cols;
                if (c >= row.items.size()) {
                    h.boundFolder = null;
                    h.collageIv.setTag(null);
                    h.collageIv.setImageDrawable(null);
                    grh.slots[c].setVisibility(View.INVISIBLE);
                    continue;
                }
                grh.slots[c].setVisibility(View.VISIBLE);
                FolderItem f = (FolderItem) row.items.get(c);
                h.boundFolder = f;
                boolean audioOnlyFolder = isMus || (f.totalVideoCount == 0 && f.totalAudioCount > 0);
                h.audioOnly = audioOnlyFolder;

                int prevW = (cols == 1) ? UiHelper.dp(MainActivity.this, 78) : ViewGroup.LayoutParams.MATCH_PARENT;
                int prevH = (cols == 1) ? UiHelper.dp(MainActivity.this, 64)
                        : Math.max(UiHelper.dp(MainActivity.this, 76),
                        Math.min(UiHelper.dp(MainActivity.this, 152), Math.round(gridTrackW * 0.60f)));
                ViewGroup.LayoutParams pLp = h.previewBox.getLayoutParams();
                if (pLp == null || pLp.width != prevW || pLp.height != prevH) {
                    h.previewBox.setLayoutParams(new LinearLayout.LayoutParams(prevW, prevH));
                }

                h.icon.setText(audioOnlyFolder ? "🎵" : "📁");
                String styleKey = (audioOnlyFolder ? "aud" : "vid") + ":" + cols;
                if (!styleKey.equals(h.lastStyleKey)) {
                    h.lastStyleKey = styleKey;
                    h.previewBox.setBackground(UiHelper.makeGradientPill(
                            MainActivity.this,
                            UiHelper.withAlpha(Color.parseColor(audioOnlyFolder ? "#EC4899" : "#F59E0B"), 185),
                            UiHelper.withAlpha(Color.parseColor(audioOnlyFolder ? "#8B5CF6" : "#EA580C"), 195),
                            UiHelper.withAlpha(Color.WHITE, 90), 12));
                }

                int totalItems = Math.max(f.videos.size(), f.getTotalMediaCount());
                if (cols >= 2 && totalItems > 0) {
                    h.countPill.setVisibility(View.VISIBLE);
                    h.countPill.setText(String.valueOf(totalItems));
                } else {
                    h.countPill.setVisibility(View.GONE);
                }

                if (collageOn) {
                    List<VideoItem> cands = selectFolderPreviewItems(f, audioOnlyFolder);
                    if (!cands.isEmpty()) {
                        String cKey = ThumbnailLoader.buildFolderCollageKey(f.key, cands);
                        ThumbnailLoader.loadFolderCollage(MainActivity.this, cKey, cands, h.collageIv,
                                new ThumbnailLoader.FolderCollageCallback() {
                                    @Override public void onCollageResult(String key, boolean hasCollage) {
                                        applyFolderVisualState(h, hasCollage);
                                    }
                                });
                    } else {
                        h.collageIv.setTag(null);
                        h.collageIv.setImageDrawable(null);
                        applyFolderVisualState(h, false);
                    }
                } else {
                    h.collageIv.setTag(null);
                    h.collageIv.setImageDrawable(null);
                    applyFolderVisualState(h, false);
                }

                h.nameTv.setText(f.name);
                String summary = formatFolderStats(f, isMus, cols);
                if (cols == 1) {
                    h.pathTv.setText(f.path);
                    String rel = MediaRepository.formatRelativeTime(f.latestDateSec);
                    h.statsTv.setText(summary + (rel.isEmpty() ? "" : " • " + rel));
                } else {
                    h.statsTv.setText(summary);
                }
            }
            return grh.rowRoot;
        }

        private String formatFolderStats(FolderItem f, boolean isMus, int cols) {
            if (isMus) {
                return f.videos.size() + (cols >= 3 ? " songs" : " songs • " + VideoItem.formatSize(f.totalSizeBytes));
            }
            StringBuilder sb = new StringBuilder();
            if (f.isTreeNode && !f.subfolders.isEmpty()) {
                sb.append(f.subfolders.size()).append(f.subfolders.size() == 1 ? " folder" : " folders");
            }
            if (f.totalVideoCount > 0) {
                if (sb.length() > 0) sb.append(" • ");
                sb.append(f.totalVideoCount).append(cols >= 3 ? " vid" : (f.totalVideoCount == 1 ? " video" : " videos"));
            }
            if (f.totalAudioCount > 0) {
                if (sb.length() > 0) sb.append(" • ");
                sb.append(f.totalAudioCount).append(cols >= 3 ? " aud" : (f.totalAudioCount == 1 ? " song" : " songs"));
            }
            if (sb.length() == 0) {
                sb.append(f.videos.size()).append(" items");
            }
            if (cols <= 2 && f.totalSizeBytes > 0) {
                sb.append(" • ").append(VideoItem.formatSize(f.totalSizeBytes));
            }
            return sb.toString();
        }

        private class PlaylistHolder {
            LinearLayout card;
            TextView icon;
            TextView nameTv;
            TextView countTv;
            PlaylistStore.Playlist boundPlaylist;
            String lastPlaylistStyleKey = "";
        }

        private PlaylistHolder createPlaylistCell(int cols) {
            final PlaylistHolder h = new PlaylistHolder();
            boolean isGrid = cols >= 2;
            h.card = new LinearLayout(MainActivity.this);
            h.card.setOrientation(isGrid ? LinearLayout.VERTICAL : LinearLayout.HORIZONTAL);
            h.card.setGravity(isGrid ? Gravity.CENTER_HORIZONTAL : Gravity.CENTER_VERTICAL);
            h.card.setBackground(UiHelper.borderedRectPx(
                    MainActivity.this, UiHelper.BG_CARD, UiHelper.BORDER_SUBTLE, 1, cols >= 3 ? 12 : 14));
            h.card.setElevation(UiHelper.dp(MainActivity.this, 2));
            int pad = UiHelper.dp(MainActivity.this, !isGrid ? 12 : (cols == 2 ? 10 : 8));
            h.card.setPadding(pad, pad, pad, pad);

            int iconSz = UiHelper.dp(MainActivity.this, !isGrid ? 46 : (cols == 2 ? 40 : (cols == 3 ? 34 : 28)));
            h.icon = new TextView(MainActivity.this);
            h.icon.setTextColor(UiHelper.PURPLE);
            h.icon.setTextSize(!isGrid ? 20 : (cols == 2 ? 18 : (cols == 3 ? 16 : 14)));
            h.icon.setTypeface(null, Typeface.BOLD);
            h.icon.setGravity(Gravity.CENTER);
            h.icon.setBackground(UiHelper.roundRectPx(MainActivity.this, UiHelper.ACCENT_DIM, 10));
            h.icon.setLayoutParams(new LinearLayout.LayoutParams(iconSz, iconSz));

            TextView menuBtn = new TextView(MainActivity.this);
            menuBtn.setText("⋮");
            menuBtn.setTextColor(UiHelper.TEXT_SECONDARY);
            menuBtn.setTextSize(isGrid ? 16 : 20);
            menuBtn.setPadding(UiHelper.dp(MainActivity.this, 6), UiHelper.dp(MainActivity.this, 2),
                    UiHelper.dp(MainActivity.this, 4), UiHelper.dp(MainActivity.this, 2));
            menuBtn.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) {
                    if (h.boundPlaylist != null) showPlaylistMenu(h.boundPlaylist);
                }
            });

            if (isGrid) {
                FrameLayout topHeader = new FrameLayout(MainActivity.this);
                topHeader.setLayoutParams(new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
                FrameLayout.LayoutParams icFp = new FrameLayout.LayoutParams(iconSz, iconSz, Gravity.CENTER);
                h.icon.setLayoutParams(icFp);
                topHeader.addView(h.icon);
                FrameLayout.LayoutParams mbFp = new FrameLayout.LayoutParams(
                        ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT,
                        Gravity.TOP | Gravity.END);
                menuBtn.setLayoutParams(mbFp);
                topHeader.addView(menuBtn);
                h.card.addView(topHeader);

                LinearLayout col = new LinearLayout(MainActivity.this);
                col.setOrientation(LinearLayout.VERTICAL);
                col.setGravity(Gravity.CENTER_HORIZONTAL);
                LinearLayout.LayoutParams cLp = new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                cLp.topMargin = UiHelper.dp(MainActivity.this, 6);
                col.setLayoutParams(cLp);

                h.nameTv = new TextView(MainActivity.this);
                h.nameTv.setTextColor(UiHelper.TEXT_PRIMARY);
                h.nameTv.setTextSize(cols == 2 ? 13 : (cols == 3 ? 11.5f : 10f));
                h.nameTv.setTypeface(null, Typeface.BOLD);
                h.nameTv.setGravity(Gravity.CENTER_HORIZONTAL);
                h.nameTv.setMaxLines(2);
                h.nameTv.setEllipsize(TextUtils.TruncateAt.END);
                col.addView(h.nameTv);

                h.countTv = new TextView(MainActivity.this);
                h.countTv.setTextColor(UiHelper.TEXT_SECONDARY);
                h.countTv.setTextSize(cols == 2 ? 10.5f : (cols == 3 ? 9.5f : 8.5f));
                h.countTv.setGravity(Gravity.CENTER_HORIZONTAL);
                h.countTv.setMaxLines(2);
                h.countTv.setEllipsize(TextUtils.TruncateAt.END);
                col.addView(h.countTv);
                h.card.addView(col);
            } else {
                h.card.addView(h.icon);

                LinearLayout col = new LinearLayout(MainActivity.this);
                col.setOrientation(LinearLayout.VERTICAL);
                LinearLayout.LayoutParams cLp = new LinearLayout.LayoutParams(
                        0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
                cLp.leftMargin = UiHelper.dp(MainActivity.this, 12);
                col.setLayoutParams(cLp);

                h.nameTv = new TextView(MainActivity.this);
                h.nameTv.setTextColor(UiHelper.TEXT_PRIMARY);
                h.nameTv.setTextSize(15);
                h.nameTv.setTypeface(null, Typeface.BOLD);
                col.addView(h.nameTv);

                h.countTv = new TextView(MainActivity.this);
                h.countTv.setTextColor(UiHelper.TEXT_SECONDARY);
                h.countTv.setTextSize(12);
                col.addView(h.countTv);
                h.card.addView(col);

                h.card.addView(menuBtn);
            }

            h.card.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) {
                    if (h.boundPlaylist == null) return;
                    openPlaylistWithPinCheck(h.boundPlaylist);
                }
            });
            h.card.setOnLongClickListener(new View.OnLongClickListener() {
                @Override public boolean onLongClick(View v) {
                    if (h.boundPlaylist != null) showPlaylistMenu(h.boundPlaylist);
                    return true;
                }
            });
            return h;
        }

        private View bindPlaylistGridRow(GridRow row, View convertView) {
            GridRowHolder grh = ensureRowShell(row, convertView);
            int cols = row.cols;
            for (int c = 0; c < cols; c++) {
                PlaylistHolder h = (PlaylistHolder) grh.holders[c];
                if (c >= row.items.size()) {
                    h.boundPlaylist = null;
                    grh.slots[c].setVisibility(View.INVISIBLE);
                    continue;
                }
                grh.slots[c].setVisibility(View.VISIBLE);
                PlaylistStore.Playlist p = (PlaylistStore.Playlist) row.items.get(c);
                h.boundPlaylist = p;
                String sym = "♫";
                int iconTint = UiHelper.ACCENT;
                if (PlaylistStore.ID_FAVOURITE.equals(p.id)) {
                    sym = "★";
                    iconTint = UiHelper.AMBER;
                } else if (PlaylistStore.ID_MOVIE.equals(p.id)) {
                    sym = "🎬";
                    iconTint = Color.parseColor("#0EA5E9");
                } else if (PlaylistStore.ID_SHORT.equals(p.id)) {
                    sym = "⚡";
                    iconTint = UiHelper.GREEN;
                } else if (PlaylistStore.ID_PRIVATE.equals(p.id)) {
                    sym = privateUnlocked ? "🔓" : "🔒";
                    iconTint = UiHelper.PURPLE;
                }
                h.icon.setText(sym);
                h.icon.setTextColor(Color.WHITE);
                String styleKey = p.id + ":" + sym;
                if (!styleKey.equals(h.lastPlaylistStyleKey)) {
                    h.lastPlaylistStyleKey = styleKey;
                    h.icon.setBackground(UiHelper.makeGradientPill(
                            MainActivity.this,
                            UiHelper.withAlpha(iconTint, 185),
                            UiHelper.withAlpha(UiHelper.blendColor(iconTint, UiHelper.BG_DARK, 0.35f), 210),
                            UiHelper.withAlpha(Color.WHITE, 90), 12));
                }
                h.nameTv.setText(p.name);
                if (PlaylistStore.ID_PRIVATE.equals(p.id)) {
                    if (privateUnlocked) {
                        h.countTv.setText(getCachedPlaylistCount(p) + (cols == 1 ? " private videos • Unlocked" : " unlocked"));
                    } else if (cols == 1) {
                        h.countTv.setText(privateVault.hasPin()
                                ? "4-Digit PIN Protected • Tap to Unlock"
                                : "Tap to set 4-Digit PIN");
                    } else {
                        h.countTv.setText(privateVault.hasPin() ? "PIN Protected" : "Set PIN");
                    }
                } else {
                    String sub = (cols == 1 && p.subtitle != null && !p.subtitle.isEmpty()) ? " • " + p.subtitle : "";
                    h.countTv.setText(getCachedPlaylistCount(p) + " items" + sub);
                }
            }
            return grh.rowRoot;
        }
    }

    private void openPlaylistWithPinCheck(final PlaylistStore.Playlist playlist) {
        if (!PlaylistStore.ID_PRIVATE.equals(playlist.id)) {
            PlaylistStore.Playlist fresh = playlist;
            for (PlaylistStore.Playlist item : playlistStore.getAll()) {
                if (item.id.equals(playlist.id)) { fresh = item; break; }
            }
            openedPlaylist = fresh;
            rebuildSubHeader();
            rebuildVisibleRows();
            return;
        }
        if (!privateVault.hasPin()) {
            showSetPinDialog(false, new Runnable() {
                @Override public void run() {
                    privateUnlocked = true;
                    openedPlaylist = playlist;
                    rebuildSubHeader();
                    rebuildVisibleRows();
                }
            });
        } else if (!privateUnlocked) {
            showEnterPinDialog(new Runnable() {
                @Override public void run() {
                    privateUnlocked = true;
                    openedPlaylist = playlist;
                    rebuildSubHeader();
                    rebuildVisibleRows();
                }
            });
        } else {
            openedPlaylist = playlist;
            rebuildSubHeader();
            rebuildVisibleRows();
        }
    }

    private void lockPrivateVault() {
        privateUnlocked = false;
        if (openedPlaylist != null && PlaylistStore.ID_PRIVATE.equals(openedPlaylist.id)) {
            openedPlaylist = null;
        }
        Toast.makeText(this, "🔒 Private Vault Locked", Toast.LENGTH_SHORT).show();
        rebuildSubHeader();
        rebuildVisibleRows();
        AppLang.applyToViewTree(this, searchControlRow);
        AppLang.applyToViewTree(this, multiSelectBar);
    }

    private EditText makeFourDigitPinInput(String hint) {
        EditText et = new EditText(this);
        et.setHint(hint);
        et.setInputType(InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_VARIATION_PASSWORD);
        et.setFilters(new InputFilter[]{new InputFilter.LengthFilter(4)});
        et.setGravity(Gravity.CENTER);
        et.setTextSize(20);
        et.setTypeface(Typeface.MONOSPACE, Typeface.BOLD);
        return et;
    }

    private void showSetPinDialog(final boolean changingExisting, final Runnable onReady) {
        if (changingExisting && privateVault.hasPin()) {
            showEnterPinDialog(new Runnable() {
                @Override public void run() {
                    showCreateNewPinDialog(true, onReady);
                }
            }, "Verify Current 4-Digit PIN");
        } else {
            showCreateNewPinDialog(false, onReady);
        }
    }

    private void showCreateNewPinDialog(final boolean isChange, final Runnable onReady) {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        int pad = UiHelper.dp(this, 18);
        box.setPadding(pad, UiHelper.dp(this, 10), pad, UiHelper.dp(this, 6));

        TextView msg = new TextView(this);
        msg.setText(isChange
                ? "Enter a new 4-digit PIN (0–9) for your 🔒 Private vault."
                : "Create a 4-digit password to lock 🔒 Private. Videos moved here will be hidden from your phone.");
        msg.setTextSize(13);
        msg.setTextColor(UiHelper.TEXT_SECONDARY);
        box.addView(msg);

        final EditText pin1 = makeFourDigitPinInput("Enter 4-digit PIN");
        LinearLayout.LayoutParams lp1 = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp1.topMargin = UiHelper.dp(this, 12);
        box.addView(pin1, lp1);

        final EditText pin2 = makeFourDigitPinInput("Confirm 4-digit PIN");
        LinearLayout.LayoutParams lp2 = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp2.topMargin = UiHelper.dp(this, 8);
        box.addView(pin2, lp2);

        final TextView errTv = new TextView(this);
        errTv.setTextColor(Color.parseColor("#FF6B6B"));
        errTv.setTextSize(12);
        errTv.setVisibility(View.GONE);
        LinearLayout.LayoutParams eLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        eLp.topMargin = UiHelper.dp(this, 6);
        box.addView(errTv, eLp);

        final AlertDialog dlg = new AlertDialog.Builder(this)
                .setTitle(isChange ? "🔑 Change 4-Digit PIN" : "🔒 Set 4-Digit Private PIN")
                .setView(box)
                .setPositiveButton("Save PIN", null)
                .setNegativeButton("Cancel", null)
                .create();
        dlg.show();
        dlg.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                String p1 = pin1.getText().toString().trim();
                String p2 = pin2.getText().toString().trim();
                if (!PrivateVaultStore.isValidFourDigitPin(p1)) {
                    errTv.setText("PIN must be exactly 4 digits (0-9).");
                    errTv.setVisibility(View.VISIBLE);
                    return;
                }
                if (!p1.equals(p2)) {
                    errTv.setText("Both PIN entries do not match.");
                    errTv.setVisibility(View.VISIBLE);
                    return;
                }
                privateVault.setPin(p1);
                dlg.dismiss();
                Toast.makeText(MainActivity.this,
                        isChange ? "4-Digit PIN updated" : "4-Digit Private PIN set 🔒",
                        Toast.LENGTH_SHORT).show();
                if (onReady != null) onReady.run();
            }
        });
    }

    private void showEnterPinDialog(final Runnable onUnlocked) {
        showEnterPinDialog(onUnlocked, "🔒 Unlock Private Playlist");
    }

    private void showEnterPinDialog(final Runnable onUnlocked, String title) {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        int pad = UiHelper.dp(this, 18);
        box.setPadding(pad, UiHelper.dp(this, 10), pad, UiHelper.dp(this, 6));

        TextView msg = new TextView(this);
        msg.setText("Enter your 4-digit password to continue.");
        msg.setTextSize(13);
        msg.setTextColor(UiHelper.TEXT_SECONDARY);
        box.addView(msg);

        final EditText pinEt = makeFourDigitPinInput("••••");
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.topMargin = UiHelper.dp(this, 12);
        box.addView(pinEt, lp);

        final TextView errTv = new TextView(this);
        errTv.setTextColor(Color.parseColor("#FF6B6B"));
        errTv.setTextSize(12);
        errTv.setVisibility(View.GONE);
        LinearLayout.LayoutParams eLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        eLp.topMargin = UiHelper.dp(this, 6);
        box.addView(errTv, eLp);

        final AlertDialog dlg = new AlertDialog.Builder(this)
                .setTitle(title)
                .setView(box)
                .setPositiveButton("Unlock", null)
                .setNegativeButton("Cancel", null)
                .create();
        dlg.show();
        dlg.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                String pin = pinEt.getText().toString().trim();
                if (!PrivateVaultStore.isValidFourDigitPin(pin)) {
                    errTv.setText("Enter a 4-digit PIN.");
                    errTv.setVisibility(View.VISIBLE);
                    return;
                }
                if (!privateVault.verifyPin(pin)) {
                    errTv.setText("Incorrect 4-digit PIN. Try again.");
                    errTv.setVisibility(View.VISIBLE);
                    pinEt.setText("");
                    return;
                }
                dlg.dismiss();
                if (onUnlocked != null) onUnlocked.run();
            }
        });
    }

    private void confirmAndMoveSingleToPrivate(final VideoItem item) {
        if (item == null || item.isAudio) return;
        if (!privateVault.hasPin()) {
            showSetPinDialog(false, new Runnable() {
                @Override public void run() { confirmAndMoveSingleToPrivate(item); }
            });
            return;
        }
        new AlertDialog.Builder(this)
                .setTitle("🔒 Move to Private")
                .setMessage("\"" + item.title + "\" will be moved into your PIN-locked 🔒 Private playlist and removed from Gallery, File Manager & public tabs.")
                .setPositiveButton("Move to Private", new DialogInterface.OnClickListener() {
                    @Override public void onClick(DialogInterface dialog, int which) {
                        moveVideosToPrivate(Collections.singletonList(item));
                    }
                })
                .setNegativeButton("Cancel", null)
                .show();
    }

    private void showAddVideosToPrivateDialog() {
        final List<VideoItem> all = new ArrayList<>(library.recentVideos);
        if (all.isEmpty()) {
            Toast.makeText(this, "No public videos found on phone", Toast.LENGTH_SHORT).show();
            return;
        }
        String[] labels = new String[all.size()];
        final boolean[] checked = new boolean[all.size()];
        for (int i = 0; i < all.size(); i++) {
            VideoItem v = all.get(i);
            String durPart = v.durationMs > 0 ? (" • " + VideoItem.formatDuration(v.durationMs)) : "";
            labels[i] = v.title + " (" + v.folderName + durPart + ")";
        }
        new AlertDialog.Builder(this)
                .setTitle("🔒 Move Videos to Private")
                .setMultiChoiceItems(labels, checked, new DialogInterface.OnMultiChoiceClickListener() {
                    @Override public void onClick(DialogInterface dialog, int which, boolean isChecked) {
                        checked[which] = isChecked;
                    }
                })
                .setPositiveButton("Hide in Private", new DialogInterface.OnClickListener() {
                    @Override public void onClick(DialogInterface dialog, int which) {
                        List<VideoItem> picked = new ArrayList<>();
                        for (int i = 0; i < all.size(); i++) {
                            if (checked[i]) picked.add(all.get(i));
                        }
                        if (!picked.isEmpty()) {
                            moveVideosToPrivate(picked);
                        }
                    }
                })
                .setNegativeButton("Cancel", null)
                .show();
    }

    private void moveVideosToPrivate(final List<VideoItem> sources) {
        if (sources == null || sources.isEmpty()) return;
        if (!privateVault.hasPin()) {
            showSetPinDialog(false, new Runnable() {
                @Override public void run() { moveVideosToPrivate(sources); }
            });
            return;
        }

        final AlertDialog waitDlg = new AlertDialog.Builder(this)
                .setTitle("🔒 Securing Video...")
                .setMessage("Moving into PIN-locked Private Vault...")
                .setCancelable(false)
                .create();
        waitDlg.show();

        bgExecutor.execute(new Runnable() {
            @Override
            public void run() {
                final List<VideoItem> copiedSrcs = new ArrayList<>();
                final List<VideoItem> vaultCopies = new ArrayList<>();
                for (VideoItem src : sources) {
                    VideoItem vc = privateVault.prepareVaultCopy(src);
                    if (vc != null) {
                        copiedSrcs.add(src);
                        vaultCopies.add(vc);
                    }
                }
                mainHandler.post(new Runnable() {
                    @Override
                    public void run() {
                        try {
                            if (waitDlg.isShowing()) waitDlg.dismiss();
                        } catch (Throwable ignored) {}
                        if (isFinishing() || isDestroyed()) return;
                        if (vaultCopies.isEmpty()) {
                            Toast.makeText(MainActivity.this,
                                    "Could not copy video to Private Vault", Toast.LENGTH_LONG).show();
                            return;
                        }
                        pendingPrivateSrcs.clear();
                        pendingPrivateSrcs.addAll(copiedSrcs);
                        pendingPrivateVaultCopies.clear();
                        pendingPrivateVaultCopies.addAll(vaultCopies);

                        MediaRepository.requestDeleteMedia(
                                MainActivity.this,
                                copiedSrcs,
                                REQ_HIDE_TO_PRIVATE,
                                new MediaRepository.DeleteCallback() {
                                    @Override
                                    public void onComplete(int deletedCount) {
                                        if (deletedCount > 0 && deletedCount >= pendingPrivateVaultCopies.size()) {
                                            privateVault.commitVaultItems(pendingPrivateVaultCopies);
                                            MediaRepository.purgeItemsFromPlaylists(MainActivity.this, pendingPrivateSrcs);
                                            Toast.makeText(MainActivity.this,
                                                    "Moved " + deletedCount + (deletedCount == 1 ? " video" : " videos") + " to 🔒 Private",
                                                    Toast.LENGTH_LONG).show();
                                            pendingPrivateSrcs.clear();
                                            pendingPrivateVaultCopies.clear();
                                            reloadLibraryAsync(false);
                                        } else {
                                            privateVault.discardUncommitted(pendingPrivateVaultCopies);
                                            pendingPrivateSrcs.clear();
                                            pendingPrivateVaultCopies.clear();
                                            Toast.makeText(MainActivity.this,
                                                    "Could not remove original file from public storage",
                                                    Toast.LENGTH_LONG).show();
                                        }
                                    }
                                });
                    }
                });
            }
        });
    }

    private void confirmRestoreFromPrivate(final VideoItem vaultItem) {
        new AlertDialog.Builder(this)
                .setTitle("🔓 Restore to Phone")
                .setMessage("Restore \"" + vaultItem.title + "\" back to Movies/iPlay so it appears in Gallery and public library again?")
                .setPositiveButton("Restore", new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface dialog, int which) {
                        final AlertDialog waitDlg = new AlertDialog.Builder(MainActivity.this)
                                .setTitle("🔓 Restoring Video...")
                                .setMessage("Exporting to Movies/iPlay...")
                                .setCancelable(false)
                                .create();
                        waitDlg.show();
                        bgExecutor.execute(new Runnable() {
                            @Override
                            public void run() {
                                final boolean ok = privateVault.restoreToPhoneSync(vaultItem);
                                mainHandler.post(new Runnable() {
                                    @Override
                                    public void run() {
                                        try {
                                            if (waitDlg.isShowing()) waitDlg.dismiss();
                                        } catch (Throwable ignored) {}
                                        if (isFinishing() || isDestroyed()) return;
                                        Toast.makeText(MainActivity.this,
                                                ok ? "Restored to Movies/iPlay" : "Failed to restore video",
                                                Toast.LENGTH_LONG).show();
                                        if (ok) reloadLibraryAsync(false);
                                    }
                                });
                            }
                        });
                    }
                })
                .setNegativeButton("Cancel", null)
                .show();
    }

    private void confirmDeleteVaultItem(final VideoItem vaultItem) {
        new AlertDialog.Builder(this)
                .setTitle("🗑 Delete Permanently")
                .setMessage("Delete \"" + vaultItem.title + "\" permanently from Private Vault? This cannot be undone.")
                .setPositiveButton("Delete", new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface dialog, int which) {
                        privateVault.deleteVaultItem(vaultItem);
                        Toast.makeText(MainActivity.this, "Deleted permanently", Toast.LENGTH_SHORT).show();
                        rebuildSubHeader();
                        rebuildVisibleRows();
                    }
                })
                .setNegativeButton("Cancel", null)
                .show();
    }

    private void shareMediaItem(VideoItem item) {
        if (item == null || item.uriString == null) return;
        try {
            Intent share = new Intent(Intent.ACTION_SEND);
            share.setType(item.isAudio ? "audio/*" : "video/*");
            share.putExtra(Intent.EXTRA_STREAM, Uri.parse(item.uriString));
            share.putExtra(Intent.EXTRA_SUBJECT, item.title);
            share.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
            startActivity(Intent.createChooser(share, "Share " + item.title));
        } catch (Throwable t) {
            Toast.makeText(this, "Could not share media", Toast.LENGTH_SHORT).show();
        }
    }

    /** Custom-drawn glossy 3D isometric bottom navigation icon view. */
    private static final class Nav3dIconView extends View {
        private final int tabIndex;
        private boolean selected;
        private final float d;
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF rf = new RectF();
        private final Path path = new Path();

        Nav3dIconView(android.content.Context ctx, int tabIndex) {
            super(ctx);
            this.tabIndex = tabIndex;
            this.d = ctx.getResources().getDisplayMetrics().density;
        }

        void setSelectedTab(boolean sel) {
            if (this.selected != sel) {
                this.selected = sel;
                invalidate();
            }
        }

        private float dp(float v) { return v * d; }

        @Override
        protected void onDraw(Canvas canvas) {
            super.onDraw(canvas);
            float w = getWidth();
            float h = getHeight();
            if (w <= 0 || h <= 0) return;

            float cx = w * 0.5f;
            float cy = h * 0.5f;
            int col = selected ? (tabIndex == 4 ? Color.parseColor("#38BDF8")
                    : tabIndex == 2 ? Color.parseColor("#A78BFA")
                    : tabIndex == 6 ? Color.parseColor("#34D399")
                    : UiHelper.ACCENT)
                    : UiHelper.TEXT_SECONDARY;
            paint.setShader(null);
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(dp(1.7f));
            paint.setStrokeCap(Paint.Cap.ROUND);
            paint.setStrokeJoin(Paint.Join.ROUND);
            paint.setColor(col);
            if (tabIndex == 0) {
                rf.set(cx - dp(8f), cy - dp(8f), cx + dp(8f), cy + dp(8f));
                canvas.drawOval(rf, paint);
                canvas.drawLine(cx, cy, cx, cy - dp(4.8f), paint);
                canvas.drawLine(cx, cy, cx + dp(4.3f), cy + dp(2f), paint);
            } else if (tabIndex == 1) {
                rf.set(cx - dp(9f), cy - dp(6f), cx + dp(9f), cy + dp(7f));
                canvas.drawRoundRect(rf, dp(2f), dp(2f), paint);
                canvas.drawLine(cx - dp(8f), cy - dp(6f), cx - dp(2f), cy - dp(6f), paint);
            } else if (tabIndex == 2) {
                canvas.drawLine(cx - dp(3f), cy + dp(7f), cx - dp(3f), cy - dp(8f), paint);
                canvas.drawLine(cx + dp(5f), cy + dp(5f), cx + dp(5f), cy - dp(10f), paint);
                canvas.drawLine(cx - dp(3f), cy - dp(8f), cx + dp(5f), cy - dp(10f), paint);
                canvas.drawOval(cx - dp(7f), cy + dp(4f), cx - dp(1f), cy + dp(9f), paint);
                canvas.drawOval(cx + dp(1f), cy + dp(2f), cx + dp(7f), cy + dp(7f), paint);
            } else if (tabIndex == 3) {
                rf.set(cx - dp(9f), cy - dp(8f), cx + dp(9f), cy + dp(8f));
                canvas.drawRoundRect(rf, dp(2f), dp(2f), paint);
                canvas.drawLine(cx - dp(5f), cy - dp(3f), cx + dp(5f), cy - dp(3f), paint);
                canvas.drawLine(cx - dp(5f), cy + dp(2f), cx + dp(5f), cy + dp(2f), paint);
                canvas.drawLine(cx - dp(5f), cy + dp(6f), cx + dp(1f), cy + dp(6f), paint);
            } else if (tabIndex == 4) {
                rf.set(cx - dp(9f), cy - dp(6f), cx + dp(9f), cy + dp(7f));
                canvas.drawRoundRect(rf, dp(2f), dp(2f), paint);
                canvas.drawLine(cx - dp(3f), cy + dp(7f), cx - dp(5f), cy + dp(10f), paint);
                canvas.drawLine(cx + dp(3f), cy + dp(7f), cx + dp(5f), cy + dp(10f), paint);
                paint.setStyle(Paint.Style.FILL);
                path.reset();
                path.moveTo(cx - dp(2f), cy - dp(2f));
                path.lineTo(cx + dp(4f), cy);
                path.lineTo(cx - dp(2f), cy + dp(2f));
                path.close();
                canvas.drawPath(path, paint);
            } else if (tabIndex == 5) {
                rf.set(cx - dp(9f), cy - dp(7f), cx + dp(9f), cy + dp(7f));
                canvas.drawRoundRect(rf, dp(2f), dp(2f), paint);
                canvas.drawRect(cx - dp(7f), cy - dp(3f), cx + dp(7f), cy + dp(3f), paint);
                paint.setStyle(Paint.Style.STROKE);
                canvas.drawLine(cx - dp(3f), cy - dp(4f), cx - dp(3f), cy + dp(4f), paint);
                canvas.drawLine(cx + dp(3f), cy - dp(4f), cx + dp(3f), cy + dp(4f), paint);
            } else {
                rf.set(cx - dp(8f), cy - dp(8f), cx + dp(8f), cy + dp(8f));
                canvas.drawArc(rf, 210f, 120f, false, paint);
                rf.set(cx - dp(5f), cy - dp(5f), cx + dp(5f), cy + dp(5f));
                canvas.drawArc(rf, 210f, 120f, false, paint);
                paint.setStyle(Paint.Style.FILL);
                canvas.drawCircle(cx, cy, dp(2f), paint);
            }
            /*
            Legacy 3D/nav drawing retained as inert source for compatibility.
            int topCol, botCol;
            if (tabIndex == 0) {
                topCol = selected ? Color.parseColor("#38BDF8") : Color.parseColor("#0EA5E9");
                botCol = selected ? Color.parseColor("#2563EB") : Color.parseColor("#1D4ED8");
            } else if (tabIndex == 1) {
                topCol = selected ? Color.parseColor("#FDE047") : Color.parseColor("#FBBF24");
                botCol = selected ? Color.parseColor("#EA580C") : Color.parseColor("#D97706");
            } else if (tabIndex == 2) {
                topCol = selected ? Color.parseColor("#F472B6") : Color.parseColor("#EC4899");
                botCol = selected ? Color.parseColor("#8B5CF6") : Color.parseColor("#7C3AED");
            } else if (tabIndex == 3) {
                topCol = selected ? Color.parseColor("#34D399") : Color.parseColor("#10B981");
                botCol = selected ? Color.parseColor("#06B6D4") : Color.parseColor("#0284C7");
            } else if (tabIndex == 4) {
                topCol = selected ? Color.parseColor("#FB7185") : Color.parseColor("#F43F5E");
                botCol = selected ? Color.parseColor("#9333EA") : Color.parseColor("#BE123C");
            } else if (tabIndex == 5) {
                topCol = selected ? Color.parseColor("#C084FC") : Color.parseColor("#A855F7");
                botCol = selected ? Color.parseColor("#38BDF8") : Color.parseColor("#3B82F6");
            } else {
                topCol = selected ? Color.parseColor("#6EE7B7") : Color.parseColor("#10B981");
                botCol = selected ? Color.parseColor("#38BDF8") : Color.parseColor("#0284C7");
            }

            // Soft 3D ambient floor shadow below icon
            paint.setShader(null);
            paint.setStyle(Paint.Style.FILL);
            paint.setColor(selected ? UiHelper.withAlpha(topCol, 130) : Color.argb(75, 0, 0, 0));
            rf.set(cx - dp(9f), h - dp(4.5f), cx + dp(9f), h - dp(1f));
            canvas.drawOval(rf, paint);

            LinearGradient bodyGrad = new LinearGradient(
                    0f, dp(2f), w, h - dp(4f), topCol, botCol, Shader.TileMode.CLAMP);

            if (tabIndex == 0) {
                // 3D Rounded Clock-Play Disc with extruded depth rim
                paint.setShader(null);
                paint.setColor(Color.argb(180, 15, 23, 42));
                canvas.drawCircle(cx, cy + dp(1.5f), dp(9.5f), paint);

                paint.setShader(bodyGrad);
                canvas.drawCircle(cx, cy - dp(0.6f), dp(9.5f), paint);
                paint.setShader(null);

                // Glossy top-left arc reflection
                paint.setStyle(Paint.Style.STROKE);
                paint.setStrokeWidth(dp(1.4f));
                paint.setColor(Color.argb(selected ? 190 : 100, 255, 255, 255));
                rf.set(cx - dp(8.2f), cy - dp(8.8f), cx + dp(8.2f), cy + dp(7.6f));
                canvas.drawArc(rf, 200f, 115f, false, paint);

                // Inner play prism
                paint.setStyle(Paint.Style.FILL);
                paint.setColor(Color.WHITE);
                path.reset();
                path.moveTo(cx - dp(2.4f), cy - dp(4.6f));
                path.lineTo(cx + dp(4.8f), cy - dp(0.5f));
                path.lineTo(cx - dp(2.4f), cy + dp(3.6f));
                path.close();
                canvas.drawPath(path, paint);
            } else if (tabIndex == 1) {
                // 3D Layered Folder with back tab + extruded front glass flap
                paint.setShader(null);
                paint.setColor(Color.argb(170, 120, 53, 15));
                rf.set(cx - dp(10.5f), cy - dp(7.5f), cx + dp(1.5f), cy - dp(2.5f));
                canvas.drawRoundRect(rf, dp(2.5f), dp(2.5f), paint);
                rf.set(cx - dp(10.5f), cy - dp(5.5f), cx + dp(10.5f), cy + dp(7.8f));
                canvas.drawRoundRect(rf, dp(3.5f), dp(3.5f), paint);

                paint.setShader(bodyGrad);
                rf.set(cx - dp(10.5f), cy - dp(3.8f), cx + dp(10.5f), cy + dp(6.8f));
                canvas.drawRoundRect(rf, dp(3.5f), dp(3.5f), paint);
                paint.setShader(null);

                // Specular glass edge highlight on folder flap
                paint.setStyle(Paint.Style.STROKE);
                paint.setStrokeWidth(dp(1.2f));
                paint.setColor(Color.argb(selected ? 210 : 110, 255, 255, 255));
                canvas.drawLine(cx - dp(8.5f), cy - dp(2.8f), cx + dp(8.5f), cy - dp(2.8f), paint);
                paint.setStyle(Paint.Style.FILL);
            } else if (tabIndex == 2) {
                // 3D Studio Double-Beamed Music Note
                paint.setShader(null);
                paint.setColor(Color.argb(170, 15, 23, 42));
                canvas.drawOval(new RectF(cx - dp(9.5f), cy + dp(1.8f), cx - dp(2.0f), cy + dp(8.5f)), paint);
                canvas.drawOval(new RectF(cx + dp(1.5f), cy + dp(0.3f), cx + dp(9.0f), cy + dp(7.0f)), paint);

                paint.setShader(bodyGrad);
                rf.set(cx - dp(9.5f), cy + dp(1.0f), cx - dp(2.0f), cy + dp(7.5f));
                canvas.drawOval(rf, paint);
                rf.set(cx + dp(1.5f), cy - dp(0.5f), cx + dp(9.0f), cy + dp(6.0f));
                canvas.drawOval(rf, paint);

                paint.setStrokeWidth(dp(2.4f));
                paint.setStyle(Paint.Style.STROKE);
                canvas.drawLine(cx - dp(2.6f), cy + dp(4.0f), cx - dp(2.6f), cy - dp(7.5f), paint);
                canvas.drawLine(cx + dp(8.4f), cy + dp(2.5f), cx + dp(8.4f), cy - dp(9.2f), paint);
                paint.setStyle(Paint.Style.FILL);
                path.reset();
                path.moveTo(cx - dp(3.8f), cy - dp(7.8f));
                path.lineTo(cx + dp(9.5f), cy - dp(9.8f));
                path.lineTo(cx + dp(9.5f), cy - dp(6.2f));
                path.lineTo(cx - dp(3.8f), cy - dp(4.2f));
                path.close();
                canvas.drawPath(path, paint);
                paint.setShader(null);

                // Gloss specular dot on note heads
                paint.setColor(Color.argb(selected ? 210 : 120, 255, 255, 255));
                canvas.drawCircle(cx - dp(6.8f), cy + dp(3.2f), dp(1.2f), paint);
                canvas.drawCircle(cx + dp(4.2f), cy + dp(1.7f), dp(1.2f), paint);
            } else if (tabIndex == 3) {
                // 3D Stacked Playlist Deck
                paint.setShader(null);
                paint.setColor(Color.argb(125, 148, 163, 184));
                rf.set(cx - dp(6.8f), cy - dp(9.2f), cx + dp(9.5f), cy + dp(4.2f));
                canvas.drawRoundRect(rf, dp(3f), dp(3f), paint);

                paint.setColor(Color.argb(175, 56, 189, 248));
                rf.set(cx - dp(8.6f), cy - dp(7.0f), cx + dp(7.7f), cy + dp(5.8f));
                canvas.drawRoundRect(rf, dp(3f), dp(3f), paint);

                paint.setShader(bodyGrad);
                rf.set(cx - dp(10.5f), cy - dp(4.5f), cx + dp(5.8f), cy + dp(7.8f));
                canvas.drawRoundRect(rf, dp(3.2f), dp(3.2f), paint);
                paint.setShader(null);

                paint.setStyle(Paint.Style.STROKE);
                paint.setStrokeWidth(dp(1.2f));
                paint.setColor(Color.argb(selected ? 220 : 120, 255, 255, 255));
                canvas.drawRoundRect(rf, dp(3.2f), dp(3.2f), paint);
                paint.setStyle(Paint.Style.FILL);
                paint.setColor(Color.WHITE);
                canvas.drawRect(cx - dp(7.2f), cy - dp(0.6f), cx + dp(2.2f), cy + dp(0.9f), paint);
                canvas.drawRect(cx - dp(7.2f), cy + dp(2.6f), cx - dp(0.2f), cy + dp(4.1f), paint);
            } else if (tabIndex == 4) {
                // 3D Live IPTV Broadcast Screen + Twin Cyan Antennas
                paint.setShader(null);
                paint.setStyle(Paint.Style.STROKE);
                paint.setStrokeWidth(dp(1.6f));
                paint.setColor(selected ? Color.parseColor("#38BDF8") : Color.parseColor("#22D3EE"));
                canvas.drawLine(cx, cy - dp(4.8f), cx - dp(4.5f), cy - dp(9.5f), paint);
                canvas.drawLine(cx, cy - dp(4.8f), cx + dp(4.5f), cy - dp(9.5f), paint);
                paint.setStyle(Paint.Style.FILL);

                paint.setColor(Color.argb(170, 15, 23, 42));
                rf.set(cx - dp(9.5f), cy - dp(4.2f), cx + dp(10.2f), cy + dp(7.8f));
                canvas.drawRoundRect(rf, dp(3.0f), dp(3.0f), paint);

                paint.setShader(bodyGrad);
                rf.set(cx - dp(10.5f), cy - dp(5.2f), cx + dp(9.5f), cy + dp(6.8f));
                canvas.drawRoundRect(rf, dp(3.0f), dp(3.0f), paint);
                paint.setShader(null);

                paint.setStyle(Paint.Style.STROKE);
                paint.setStrokeWidth(dp(1.1f));
                paint.setColor(Color.argb(selected ? 215 : 155, 255, 255, 255));
                canvas.drawRoundRect(rf, dp(3.0f), dp(3.0f), paint);
                paint.setStyle(Paint.Style.FILL);

                // Glowing live broadcast dot + play arrow
                paint.setColor(Color.parseColor("#FEF08A"));
                canvas.drawCircle(cx - dp(4.2f), cy + dp(0.8f), dp(2.0f), paint);
                paint.setColor(Color.WHITE);
                path.reset();
                path.moveTo(cx + dp(0.2f), cy - dp(2.0f));
                path.lineTo(cx + dp(5.2f), cy + dp(0.8f));
                path.lineTo(cx + dp(0.2f), cy + dp(3.6f));
                path.close();
                canvas.drawPath(path, paint);
            } else if (tabIndex == 5) {
                // 3D Cinema Film Strip & Sprockets
                paint.setShader(null);
                paint.setColor(Color.argb(170, 15, 23, 42));
                rf.set(cx - dp(9.5f), cy - dp(7.5f), cx + dp(10.5f), cy + dp(8.2f));
                canvas.drawRoundRect(rf, dp(3.2f), dp(3.2f), paint);

                paint.setShader(bodyGrad);
                rf.set(cx - dp(10.5f), cy - dp(8.5f), cx + dp(9.5f), cy + dp(6.8f));
                canvas.drawRoundRect(rf, dp(3.2f), dp(3.2f), paint);
                paint.setShader(null);

                paint.setColor(Color.argb(selected ? 225 : 150, 255, 255, 255));
                for (int s = -1; s <= 1; s++) {
                    float sx = cx - dp(0.5f) + s * dp(5.6f);
                    canvas.drawRect(sx - dp(1.4f), cy - dp(7.0f), sx + dp(1.4f), cy - dp(5.0f), paint);
                    canvas.drawRect(sx - dp(1.4f), cy + dp(3.5f), sx + dp(1.4f), cy + dp(5.5f), paint);
                }
                path.reset();
                path.moveTo(cx - dp(2.8f), cy - dp(3.2f));
                path.lineTo(cx + dp(3.2f), cy - dp(0.8f));
                path.lineTo(cx - dp(2.8f), cy + dp(1.8f));
                path.close();
                canvas.drawPath(path, paint);
            } else {
                // 3D Radio Tower & Broadcast Waves
                paint.setShader(null);
                paint.setStyle(Paint.Style.STROKE);
                paint.setStrokeWidth(dp(1.6f));
                paint.setColor(topCol);
                rf.set(cx - dp(9.5f), cy - dp(8.5f), cx + dp(9.5f), cy + dp(6.5f));
                canvas.drawArc(rf, 210f, 120f, false, paint);
                rf.set(cx - dp(6.0f), cy - dp(5.8f), cx + dp(6.0f), cy + dp(4.5f));
                canvas.drawArc(rf, 210f, 120f, false, paint);
                paint.setStyle(Paint.Style.FILL);
                paint.setShader(bodyGrad);
                canvas.drawCircle(cx, cy - dp(1.2f), dp(2.6f), paint);
                paint.setShader(null);
                paint.setColor(Color.WHITE);
                path.reset();
                path.moveTo(cx, cy + dp(0.5f));
                path.lineTo(cx - dp(4.2f), cy + dp(7.8f));
                path.lineTo(cx + dp(4.2f), cy + dp(7.8f));
                path.close();
                canvas.drawPath(path, paint);
            }
            */
        }
    }

    @Override
    public void onBackPressed() {
        if (multiSelectMode) {
            exitMultiSelectMode();
        } else if (activeTab == TAB_FOLDERS && settings.isFolderHierarchyEnabled()
                && currentTreeFolder != null && currentTreeFolder != rootFolderNode) {
            currentTreeFolder = (currentTreeFolder.parent != null) ? currentTreeFolder.parent : rootFolderNode;
            if (listView != null) listView.setSelection(0);
            rebuildSubHeader();
            rebuildVisibleRows();
        } else if (activeTab == TAB_FOLDERS && openedFolder != null) {
            openedFolder = null;
            rebuildSubHeader();
            rebuildVisibleRows();
        } else if (activeTab == TAB_MUSIC && openedMusicFolder != null) {
            openedMusicFolder = null;
            rebuildSubHeader();
            rebuildVisibleRows();
        } else if (activeTab == TAB_PLAYLISTS && openedPlaylist != null) {
            openedPlaylist = null;
            privateUnlocked = false;
            rebuildSubHeader();
            rebuildVisibleRows();
        } else if (!tabHistory.isEmpty()) {
            int prevTab = -1;
            while (!tabHistory.isEmpty()) {
                int candidate = tabHistory.remove(tabHistory.size() - 1);
                if (visibleNavTabs.contains(candidate)) {
                    prevTab = candidate;
                    break;
                }
            }
            if (prevTab >= 0) switchTabInternal(prevTab, false);
            else if (!visibleNavTabs.isEmpty()) switchTabInternal(visibleNavTabs.get(0), false);
        } else if (!visibleNavTabs.isEmpty() && activeTab != visibleNavTabs.get(0)) {
            switchTabInternal(visibleNavTabs.get(0), false);
        } else {
            long now = System.currentTimeMillis();
            if (now - lastBackExitTapMs < 2000L) {
                super.onBackPressed();
            } else {
                lastBackExitTapMs = now;
                Toast.makeText(this, "Press Back again to exit iPlay Lite", Toast.LENGTH_SHORT).show();
            }
        }
    }

    @Override
    public void onConfigurationChanged(android.content.res.Configuration newConfig) {
        super.onConfigurationChanged(newConfig);
        stopVideoPreview("config-change");
        applyResponsiveChrome();
        refreshViewModeButton();
        rebuildSubHeader();
        rebuildVisibleRows();
        AppLang.applyToViewTree(this, searchControlRow);
        AppLang.applyToViewTree(this, multiSelectBar);
    }

    @Override
    protected void onDestroy() {
        stopVideoPreview("destroy");
        mainHandler.removeCallbacksAndMessages(null);
        bgExecutor.shutdownNow();
        super.onDestroy();
    }
}
