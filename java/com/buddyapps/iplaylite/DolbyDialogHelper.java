package com.buddyapps.iplaylite;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.ColorDrawable;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.CompoundButton;
import android.widget.HorizontalScrollView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.SeekBar;
import android.widget.Switch;
import android.widget.TextView;
import android.widget.Toast;

/**
 * Simple 5-Band Equalizer & 3D Surround dialog for iPlay Lite.
 * Clean, responsive controls for EQ presets, 5 frequency bands, 3D Surround,
 * 8D Auto-Orbit, Bass Boost, Volume Boost, and Room Reverb.
 */
public class DolbyDialogHelper {

    private static final String[] BAND_LABELS = {"60Hz", "230Hz", "910Hz", "3.6kHz", "14kHz"};
    private static final String[] PRESET_KEYS = {
            DolbyAudioEngine.PROFILE_MOVIE,
            DolbyAudioEngine.PROFILE_MUSIC,
            DolbyAudioEngine.PROFILE_DYNAMIC,
            DolbyAudioEngine.PROFILE_CONCERT,
            DolbyAudioEngine.PROFILE_VOICE,
            DolbyAudioEngine.PROFILE_GAMING,
            DolbyAudioEngine.PROFILE_CUSTOM
    };
    private static final String[] PRESET_LABELS = {
            "Cinema", "Music", "Pop / Dynamic", "Live Hall", "Clear Vocal", "3D Boost", "Custom"
    };

    public static void showDialog(
            final Activity activity,
            final DolbyAudioEngine engine,
            final int audioSessionId,
            final Runnable onStateChanged) {
        if (activity == null || engine == null || activity.isFinishing() || activity.isDestroyed()) return;
        if (audioSessionId > 0) {
            engine.attachToSession(audioSessionId);
        }

        final SettingsStore settings = new SettingsStore(activity);

        ScrollView scroll = new ScrollView(activity);
        scroll.setBackground(UiHelper.borderedRectPx(
                activity, UiHelper.BG_MODAL, UiHelper.BORDER_SUBTLE, 1, 18));

        LinearLayout root = new LinearLayout(activity);
        root.setOrientation(LinearLayout.VERTICAL);
        int pad = UiHelper.dp(activity, 16);
        root.setPadding(pad, pad, pad, pad);
        scroll.addView(root);

        // Header Row
        LinearLayout hdrRow = new LinearLayout(activity);
        hdrRow.setOrientation(LinearLayout.HORIZONTAL);
        hdrRow.setGravity(Gravity.CENTER_VERTICAL);

        LinearLayout titleCol = new LinearLayout(activity);
        titleCol.setOrientation(LinearLayout.VERTICAL);
        titleCol.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        TextView pillBadge = UiHelper.makeBadge(
                activity, "EQUALIZER & 3D SURROUND", UiHelper.ACCENT_DIM, UiHelper.ACCENT);
        LinearLayout.LayoutParams pbLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        pbLp.bottomMargin = UiHelper.dp(activity, 4);
        pillBadge.setLayoutParams(pbLp);
        titleCol.addView(pillBadge);

        TextView titleTv = new TextView(activity);
        titleTv.setText("🎚 Simple Equalizer & 3D");
        titleTv.setTextColor(UiHelper.TEXT_PRIMARY);
        titleTv.setTextSize(17.5f);
        titleTv.setTypeface(null, Typeface.BOLD);
        titleCol.addView(titleTv);

        final TextView routeTv = new TextView(activity);
        DolbyAudioEngine.OutputRouteInfo route = engine.getActiveOutputRoute();
        routeTv.setText("Output: " + route.fullStatus + " • " + engine.getEffectiveRouteProfileLabel());
        routeTv.setTextColor(UiHelper.TEXT_SECONDARY);
        routeTv.setTextSize(11f);
        titleCol.addView(routeTv);
        hdrRow.addView(titleCol);

        final Switch masterSwitch = new Switch(activity);
        masterSwitch.setChecked(engine.isAtmosEnabled());
        UiHelper.styleHighContrastSwitch(masterSwitch, activity);
        hdrRow.addView(masterSwitch);
        root.addView(hdrRow);

        // Acoustic Output Tuning strip (Auto / Phone Speaker / Wired Earbuds / BT Earbuds)
        addSectionTitle(activity, root, "OUTPUT TUNING");
        HorizontalScrollView rtScroll = new HorizontalScrollView(activity);
        rtScroll.setHorizontalScrollBarEnabled(false);
        LinearLayout rtRow = new LinearLayout(activity);
        rtRow.setOrientation(LinearLayout.HORIZONTAL);
        final String[] rKeys = {
                DolbyAudioEngine.ROUTE_AUTO,
                DolbyAudioEngine.ROUTE_SPEAKER,
                DolbyAudioEngine.ROUTE_WIRED_HP,
                DolbyAudioEngine.ROUTE_BT_EARBUDS
        };
        final String[] rLabels = {"Auto", "Phone Speaker", "Wired Earbuds", "BT Earbuds"};
        final TextView[] rPills = new TextView[rKeys.length];
        for (int i = 0; i < rKeys.length; i++) {
            final int ri = i;
            boolean sel = rKeys[i].equals(engine.getRouteProfileOverride());
            TextView rp = UiHelper.makePill(activity, rLabels[i], sel);
            rp.setTextSize(11f);
            rp.setPadding(UiHelper.dp(activity, 11), UiHelper.dp(activity, 6),
                    UiHelper.dp(activity, 11), UiHelper.dp(activity, 6));
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            if (i > 0) lp.leftMargin = UiHelper.dp(activity, 6);
            rp.setLayoutParams(lp);
            rPills[i] = rp;
            rp.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) {
                    engine.setRouteProfileOverride(rKeys[ri]);
                    for (int k = 0; k < rPills.length; k++) {
                        boolean isSel = (k == ri);
                        rPills[k].setTextColor(isSel ? Color.WHITE : UiHelper.TEXT_PRIMARY);
                        rPills[k].setBackground(isSel
                                ? UiHelper.roundRectPx(activity, UiHelper.ACCENT, 16)
                                : UiHelper.borderedRectPx(activity, UiHelper.BG_CARD, UiHelper.BORDER_SUBTLE, 1, 16));
                    }
                    DolbyAudioEngine.OutputRouteInfo cur = engine.getActiveOutputRoute();
                    routeTv.setText("Output: " + cur.fullStatus + " • " + engine.getEffectiveRouteProfileLabel());
                    if (onStateChanged != null) onStateChanged.run();
                }
            });
            rtRow.addView(rp);
        }
        rtScroll.addView(rtRow);
        root.addView(rtScroll);

        // Preset strip
        addSectionTitle(activity, root, "EQ PRESETS");
        HorizontalScrollView pScroll = new HorizontalScrollView(activity);
        pScroll.setHorizontalScrollBarEnabled(false);
        LinearLayout pRow = new LinearLayout(activity);
        pRow.setOrientation(LinearLayout.HORIZONTAL);
        final TextView[] presetPills = new TextView[PRESET_KEYS.length];
        for (int i = 0; i < PRESET_KEYS.length; i++) {
            final int idx = i;
            boolean sel = PRESET_KEYS[i].equals(engine.getProfile());
            TextView pill = UiHelper.makePill(activity, PRESET_LABELS[i], sel);
            pill.setTextSize(11.5f);
            pill.setPadding(UiHelper.dp(activity, 12), UiHelper.dp(activity, 7),
                    UiHelper.dp(activity, 12), UiHelper.dp(activity, 7));
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            if (i > 0) lp.leftMargin = UiHelper.dp(activity, 6);
            pill.setLayoutParams(lp);
            presetPills[i] = pill;
            pRow.addView(pill);
        }
        pScroll.addView(pRow);
        root.addView(pScroll);

        // 5-Band Equalizer Card
        addSectionTitle(activity, root, "5-BAND GRAPHIC EQUALIZER");
        LinearLayout eqCard = new LinearLayout(activity);
        eqCard.setOrientation(LinearLayout.VERTICAL);
        eqCard.setBackground(UiHelper.borderedRectPx(
                activity, UiHelper.BG_CARD, UiHelper.BORDER_SUBTLE, 1, 14));
        eqCard.setPadding(UiHelper.dp(activity, 12), UiHelper.dp(activity, 10),
                UiHelper.dp(activity, 12), UiHelper.dp(activity, 10));

        final SeekBar[] bandBars = new SeekBar[5];
        final TextView[] bandVals = new TextView[5];
        final boolean[] programmaticUpdate = {false};

        for (int b = 0; b < 5; b++) {
            final int bandIdx = b;
            LinearLayout row = new LinearLayout(activity);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setGravity(Gravity.CENTER_VERTICAL);
            if (b > 0) {
                LinearLayout.LayoutParams rLp = new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                rLp.topMargin = UiHelper.dp(activity, 6);
                row.setLayoutParams(rLp);
            }

            TextView lbl = new TextView(activity);
            lbl.setText(BAND_LABELS[b]);
            lbl.setTextColor(UiHelper.TEXT_PRIMARY);
            lbl.setTextSize(12f);
            lbl.setTypeface(null, Typeface.BOLD);
            lbl.setLayoutParams(new LinearLayout.LayoutParams(
                    UiHelper.dp(activity, 52), ViewGroup.LayoutParams.WRAP_CONTENT));
            row.addView(lbl);

            SeekBar sb = new SeekBar(activity);
            sb.setMax(2400); // -1200 .. +1200 mB
            int curMb = engine.getEffectiveBandLevel(b);
            sb.setProgress(Math.max(0, Math.min(2400, curMb + 1200)));
            styleSeekBarColors(sb);
            sb.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
            bandBars[b] = sb;
            row.addView(sb);

            final TextView valTv = new TextView(activity);
            valTv.setText(formatDb(curMb));
            valTv.setTextColor(UiHelper.ACCENT);
            valTv.setTextSize(11.5f);
            valTv.setTypeface(null, Typeface.BOLD);
            valTv.setGravity(Gravity.END);
            valTv.setLayoutParams(new LinearLayout.LayoutParams(
                    UiHelper.dp(activity, 54), ViewGroup.LayoutParams.WRAP_CONTENT));
            bandVals[b] = valTv;
            row.addView(valTv);

            eqCard.addView(row);

            sb.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
                @Override public void onProgressChanged(SeekBar seekBar, int progress, boolean fromUser) {
                    int mb = progress - 1200;
                    valTv.setText(formatDb(mb));
                    if (!fromUser || programmaticUpdate[0]) return;
                    if (!engine.isAtmosEnabled()) {
                        engine.setAtmosEnabled(true);
                        masterSwitch.setChecked(true);
                    }
                    // Seed unset custom bands from current profile first
                    if (!DolbyAudioEngine.PROFILE_CUSTOM.equals(engine.getProfile())) {
                        for (int k = 0; k < 5; k++) {
                            if (k != bandIdx) {
                                int kMb = bandBars[k].getProgress() - 1200;
                                engine.setCustomBandLevel(k, kMb);
                            }
                        }
                    }
                    engine.setCustomBandLevel(bandIdx, mb);
                    highlightPresetPills(activity, presetPills, DolbyAudioEngine.PROFILE_CUSTOM);
                    notifyLiveChanged(onStateChanged);
                }
                @Override public void onStartTrackingTouch(SeekBar seekBar) {}
                @Override public void onStopTrackingTouch(SeekBar seekBar) {}
            });
        }
        root.addView(eqCard);

        // 3D Surround & Boost Controls
        addSectionTitle(activity, root, "3D SURROUND & AUDIO BOOST");
        LinearLayout fxCard = new LinearLayout(activity);
        fxCard.setOrientation(LinearLayout.VERTICAL);
        fxCard.setBackground(UiHelper.borderedRectPx(
                activity, UiHelper.BG_CARD, UiHelper.BORDER_SUBTLE, 1, 14));
        fxCard.setPadding(UiHelper.dp(activity, 12), UiHelper.dp(activity, 10),
                UiHelper.dp(activity, 12), UiHelper.dp(activity, 12));

        // 3D Surround Switch Row
        LinearLayout row3d = new LinearLayout(activity);
        row3d.setOrientation(LinearLayout.HORIZONTAL);
        row3d.setGravity(Gravity.CENTER_VERTICAL);
        TextView lbl3d = new TextView(activity);
        lbl3d.setText("🎧 3D Surround Function");
        lbl3d.setTextColor(UiHelper.TEXT_PRIMARY);
        lbl3d.setTextSize(13.5f);
        lbl3d.setTypeface(null, Typeface.BOLD);
        lbl3d.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        row3d.addView(lbl3d);
        final Switch switch3d = new Switch(activity);
        switch3d.setChecked(engine.getSurroundStrength() > 0);
        styleSwitchColors(switch3d);
        row3d.addView(switch3d);
        fxCard.addView(row3d);

        final TextView surroundValTv = new TextView(activity);
        final SeekBar surroundSb = addSliderRow(
                activity, fxCard, "3D Spatial Width",
                (engine.getSurroundStrength() / 10) + "%",
                engine.getSurroundStrength(), 1000, surroundValTv);

        // 8D Orbit Row
        LinearLayout row8d = new LinearLayout(activity);
        row8d.setOrientation(LinearLayout.HORIZONTAL);
        row8d.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout.LayoutParams r8Lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        r8Lp.topMargin = UiHelper.dp(activity, 8);
        row8d.setLayoutParams(r8Lp);
        TextView lbl8d = new TextView(activity);
        lbl8d.setText("🌌 8D Auto-Orbit Panning");
        lbl8d.setTextColor(UiHelper.TEXT_PRIMARY);
        lbl8d.setTextSize(13f);
        lbl8d.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        row8d.addView(lbl8d);
        final Switch switch8d = new Switch(activity);
        switch8d.setChecked(settings.isSpatial8dEnabled());
        styleSwitchColors(switch8d);
        switch8d.setOnCheckedChangeListener(new CompoundButton.OnCheckedChangeListener() {
            @Override public void onCheckedChanged(CompoundButton buttonView, boolean isChecked) {
                settings.setSpatial8dEnabled(isChecked);
                MusicPlaybackService svc = MusicPlaybackService.getInstance();
                if (svc != null) svc.setSpatial8dEnabled(isChecked);
                notifyLiveChanged(onStateChanged);
            }
        });
        row8d.addView(switch8d);
        fxCard.addView(row8d);

        final TextView bassValTv = new TextView(activity);
        final SeekBar bassSb = addSliderRow(
                activity, fxCard, "Bass Boost",
                (engine.getBassStrength() / 10) + "%",
                engine.getBassStrength(), 1000, bassValTv);

        final TextView boostValTv = new TextView(activity);
        final SeekBar boostSb = addSliderRow(
                activity, fxCard, "Volume Boost",
                engine.getVolumeBoostPct() + "%",
                Math.max(0, engine.getVolumeBoostPct() - 100), 100, boostValTv);

        // Room Reverb chips
        TextView revLbl = new TextView(activity);
        revLbl.setText("Room Acoustics");
        revLbl.setTextColor(UiHelper.TEXT_SECONDARY);
        revLbl.setTextSize(11.5f);
        revLbl.setTypeface(null, Typeface.BOLD);
        LinearLayout.LayoutParams rvLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        rvLp.topMargin = UiHelper.dp(activity, 10);
        rvLp.bottomMargin = UiHelper.dp(activity, 6);
        revLbl.setLayoutParams(rvLp);
        fxCard.addView(revLbl);

        HorizontalScrollView rScroll = new HorizontalScrollView(activity);
        rScroll.setHorizontalScrollBarEnabled(false);
        LinearLayout rRow = new LinearLayout(activity);
        rRow.setOrientation(LinearLayout.HORIZONTAL);
        final TextView[] revPills = new TextView[DolbyAudioEngine.REVERB_LABELS.length];
        for (int i = 0; i < DolbyAudioEngine.REVERB_LABELS.length; i++) {
            final int ri = i;
            TextView pill = UiHelper.makePill(activity, DolbyAudioEngine.REVERB_LABELS[i], engine.getReverbIndex() == i);
            pill.setTextSize(11f);
            pill.setPadding(UiHelper.dp(activity, 10), UiHelper.dp(activity, 6),
                    UiHelper.dp(activity, 10), UiHelper.dp(activity, 6));
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            if (i > 0) lp.leftMargin = UiHelper.dp(activity, 6);
            pill.setLayoutParams(lp);
            revPills[i] = pill;
            pill.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) {
                    engine.setReverbIndex(ri);
                    highlightIndexPills(activity, revPills, ri);
                    notifyLiveChanged(onStateChanged);
                }
            });
            rRow.addView(pill);
        }
        rScroll.addView(rRow);
        fxCard.addView(rScroll);
        root.addView(fxCard);

        // Wire interactive listeners
        masterSwitch.setOnCheckedChangeListener(new CompoundButton.OnCheckedChangeListener() {
            @Override public void onCheckedChanged(CompoundButton buttonView, boolean isChecked) {
                engine.setAtmosEnabled(isChecked);
                notifyLiveChanged(onStateChanged);
            }
        });

        for (int i = 0; i < presetPills.length; i++) {
            final int idx = i;
            presetPills[i].setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) {
                    String prof = PRESET_KEYS[idx];
                    if (!engine.isAtmosEnabled()) {
                        engine.setAtmosEnabled(true);
                        masterSwitch.setChecked(true);
                    }
                    engine.setProfile(prof);
                    highlightPresetPills(activity, presetPills, prof);
                    programmaticUpdate[0] = true;
                    for (int b = 0; b < 5; b++) {
                        int mb = engine.getEffectiveBandLevel(b);
                        bandBars[b].setProgress(Math.max(0, Math.min(2400, mb + 1200)));
                        bandVals[b].setText(formatDb(mb));
                    }
                    programmaticUpdate[0] = false;
                    notifyLiveChanged(onStateChanged);
                }
            });
        }

        switch3d.setOnCheckedChangeListener(new CompoundButton.OnCheckedChangeListener() {
            @Override public void onCheckedChanged(CompoundButton buttonView, boolean isChecked) {
                int target = isChecked ? Math.max(650, engine.getSurroundStrength()) : 0;
                if (isChecked && target == 0) target = 720;
                engine.setSurroundStrength(target);
                programmaticUpdate[0] = true;
                surroundSb.setProgress(target);
                surroundValTv.setText((target / 10) + "%");
                programmaticUpdate[0] = false;
                if (isChecked && !engine.isAtmosEnabled()) {
                    engine.setAtmosEnabled(true);
                    masterSwitch.setChecked(true);
                }
                notifyLiveChanged(onStateChanged);
            }
        });

        surroundSb.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override public void onProgressChanged(SeekBar seekBar, int progress, boolean fromUser) {
                surroundValTv.setText((progress / 10) + "%");
                if (!fromUser || programmaticUpdate[0]) return;
                engine.setSurroundStrength(progress);
                programmaticUpdate[0] = true;
                switch3d.setChecked(progress > 0);
                programmaticUpdate[0] = false;
                if (progress > 0 && !engine.isAtmosEnabled()) {
                    engine.setAtmosEnabled(true);
                    masterSwitch.setChecked(true);
                }
                notifyLiveChanged(onStateChanged);
            }
            @Override public void onStartTrackingTouch(SeekBar seekBar) {}
            @Override public void onStopTrackingTouch(SeekBar seekBar) {}
        });

        bassSb.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override public void onProgressChanged(SeekBar seekBar, int progress, boolean fromUser) {
                bassValTv.setText((progress / 10) + "%");
                if (!fromUser) return;
                engine.setBassStrength(progress);
                notifyLiveChanged(onStateChanged);
            }
            @Override public void onStartTrackingTouch(SeekBar seekBar) {}
            @Override public void onStopTrackingTouch(SeekBar seekBar) {}
        });

        boostSb.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override public void onProgressChanged(SeekBar seekBar, int progress, boolean fromUser) {
                int pct = 100 + progress;
                boostValTv.setText(pct + "%");
                if (!fromUser) return;
                engine.setVolumeBoostPct(pct);
                notifyLiveChanged(onStateChanged);
            }
            @Override public void onStartTrackingTouch(SeekBar seekBar) {}
            @Override public void onStopTrackingTouch(SeekBar seekBar) {}
        });

        // Bottom Buttons
        LinearLayout btnRow = new LinearLayout(activity);
        btnRow.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams brLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        brLp.topMargin = UiHelper.dp(activity, 14);
        btnRow.setLayoutParams(brLp);

        Button resetBtn = new Button(activity);
        resetBtn.setText("Reset");
        resetBtn.setAllCaps(false);
        resetBtn.setTextColor(UiHelper.TEXT_PRIMARY);
        resetBtn.setBackground(UiHelper.borderedRectPx(
                activity, UiHelper.BG_ELEVATED, UiHelper.BORDER_SUBTLE, 1, 12));
        LinearLayout.LayoutParams rsLp = new LinearLayout.LayoutParams(0, UiHelper.dp(activity, 42), 1f);
        rsLp.rightMargin = UiHelper.dp(activity, 8);
        resetBtn.setLayoutParams(rsLp);
        btnRow.addView(resetBtn);

        Button doneBtn = new Button(activity);
        doneBtn.setText("Done");
        doneBtn.setAllCaps(false);
        doneBtn.setTypeface(null, Typeface.BOLD);
        doneBtn.setTextColor(UiHelper.isLightTheme(activity) ? Color.WHITE : UiHelper.BG_DARK);
        doneBtn.setBackground(UiHelper.roundRectPx(activity, UiHelper.ACCENT, 12));
        doneBtn.setLayoutParams(new LinearLayout.LayoutParams(0, UiHelper.dp(activity, 42), 1.4f));
        btnRow.addView(doneBtn);
        root.addView(btnRow);

        final AlertDialog dlg = new AlertDialog.Builder(activity).setView(scroll).create();
        if (dlg.getWindow() != null) {
            dlg.getWindow().setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
        }

        resetBtn.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                engine.setAtmosEnabled(true);
                engine.setProfile(DolbyAudioEngine.PROFILE_MUSIC);
                for (int b = 0; b < 5; b++) engine.setCustomBandLevel(b, 0);
                engine.setProfile(DolbyAudioEngine.PROFILE_MUSIC);
                engine.setSurroundStrength(720);
                engine.setBassStrength(500);
                engine.setVolumeBoostPct(100);
                engine.setReverbIndex(0);
                settings.setSpatial8dEnabled(false);

                programmaticUpdate[0] = true;
                masterSwitch.setChecked(true);
                switch3d.setChecked(true);
                switch8d.setChecked(false);
                surroundSb.setProgress(720);
                surroundValTv.setText("72%");
                bassSb.setProgress(500);
                bassValTv.setText("50%");
                boostSb.setProgress(0);
                boostValTv.setText("100%");
                for (int b = 0; b < 5; b++) {
                    int mb = engine.getEffectiveBandLevel(b);
                    bandBars[b].setProgress(Math.max(0, Math.min(2400, mb + 1200)));
                    bandVals[b].setText(formatDb(mb));
                }
                programmaticUpdate[0] = false;
                highlightPresetPills(activity, presetPills, DolbyAudioEngine.PROFILE_MUSIC);
                highlightIndexPills(activity, revPills, 0);
                notifyLiveChanged(onStateChanged);
                Toast.makeText(activity, "Equalizer & 3D reset", Toast.LENGTH_SHORT).show();
            }
        });

        doneBtn.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                dlg.dismiss();
            }
        });

        dlg.show();
    }

    private static SeekBar addSliderRow(
            Activity activity,
            LinearLayout parent,
            String label,
            String initialVal,
            int progress,
            int max,
            TextView valTvOut) {
        LinearLayout top = new LinearLayout(activity);
        top.setOrientation(LinearLayout.HORIZONTAL);
        top.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout.LayoutParams tLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        tLp.topMargin = UiHelper.dp(activity, 10);
        top.setLayoutParams(tLp);

        TextView lbl = new TextView(activity);
        lbl.setText(label);
        lbl.setTextColor(UiHelper.TEXT_PRIMARY);
        lbl.setTextSize(12.5f);
        lbl.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        top.addView(lbl);

        valTvOut.setText(initialVal);
        valTvOut.setTextColor(UiHelper.ACCENT);
        valTvOut.setTextSize(12f);
        valTvOut.setTypeface(null, Typeface.BOLD);
        top.addView(valTvOut);
        parent.addView(top);

        SeekBar sb = new SeekBar(activity);
        sb.setMax(max);
        sb.setProgress(Math.max(0, Math.min(max, progress)));
        styleSeekBarColors(sb);
        parent.addView(sb);
        return sb;
    }

    private static void addSectionTitle(Activity activity, LinearLayout parent, String text) {
        TextView tv = new TextView(activity);
        tv.setText(text);
        tv.setTextColor(UiHelper.TEXT_SECONDARY);
        tv.setTextSize(11f);
        tv.setTypeface(null, Typeface.BOLD);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.topMargin = UiHelper.dp(activity, 12);
        lp.bottomMargin = UiHelper.dp(activity, 6);
        tv.setLayoutParams(lp);
        parent.addView(tv);
    }

    private static void highlightPresetPills(Activity activity, TextView[] pills, String activeKey) {
        for (int i = 0; i < pills.length; i++) {
            boolean on = PRESET_KEYS[i].equals(activeKey);
            pills[i].setTextColor(on
                    ? (UiHelper.isLightTheme(activity) ? Color.WHITE : UiHelper.BG_DARK)
                    : UiHelper.TEXT_SECONDARY);
            pills[i].setBackground(on
                    ? UiHelper.roundRectPx(activity, UiHelper.ACCENT, 18)
                    : UiHelper.borderedRectPx(activity, UiHelper.BG_ELEVATED, UiHelper.BORDER_SUBTLE, 1, 18));
        }
    }

    private static void highlightIndexPills(Activity activity, TextView[] pills, int activeIdx) {
        for (int i = 0; i < pills.length; i++) {
            boolean on = (i == activeIdx);
            pills[i].setTextColor(on
                    ? (UiHelper.isLightTheme(activity) ? Color.WHITE : UiHelper.BG_DARK)
                    : UiHelper.TEXT_SECONDARY);
            pills[i].setBackground(on
                    ? UiHelper.roundRectPx(activity, UiHelper.ACCENT, 18)
                    : UiHelper.borderedRectPx(activity, UiHelper.BG_ELEVATED, UiHelper.BORDER_SUBTLE, 1, 18));
        }
    }

    private static void styleSeekBarColors(SeekBar sb) {
        sb.setProgressTintList(ColorStateList.valueOf(UiHelper.ACCENT));
        sb.setThumbTintList(ColorStateList.valueOf(UiHelper.ACCENT));
    }

    private static void styleSwitchColors(Switch sw) {
        sw.setThumbTintList(ColorStateList.valueOf(UiHelper.ACCENT));
    }

    private static String formatDb(int mb) {
        float db = mb / 100f;
        return String.format(java.util.Locale.US, "%+.1fdB", db);
    }

    private static void notifyLiveChanged(Runnable onStateChanged) {
        if (onStateChanged != null) onStateChanged.run();
    }
}
