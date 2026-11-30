package git.artdeell.mojo.fragments;

import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.view.Gravity;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AlertDialog;
import androidx.fragment.app.Fragment;

import git.artdeell.mojo.MojoApplication;
import git.artdeell.mojo.R;
import git.artdeell.mojo.Tools;
import git.artdeell.mojo.browse.BrowseTarget;
import git.artdeell.mojo.perf.DeviceInfo;
import git.artdeell.mojo.perf.OptionsFile;
import git.artdeell.mojo.perf.PerfPlan;
import git.artdeell.mojo.perf.PerfProfile;
import git.artdeell.mojo.prefs.LauncherPreferences;
import git.artdeell.mojo.utils.SpiritScreen;

import java.io.File;
import java.io.IOException;
import java.util.List;
import java.util.Locale;

/**
 * Performance Center: reads the phone, recommends a profile, applies it to the selected instance. Everything it changes is listed to the player and can be restored.
 */
public class PerformanceFragment extends Fragment {
    public static final String TAG = "SpiritPerformanceFragment";

    private static final int BG = 0xFF0A0C09, CARD = 0xFF141812, LIME = 0xFFA6F03A, TEXT = 0xFFEAF2E0, DIM = 0xFF9FAB96, WARN = 0xFFFFC857;

    private LinearLayout mBody;
    @Nullable private DeviceInfo mDevice;
    @Nullable private BrowseTarget mTarget;
    @Nullable private git.artdeell.mojo.perf.ModSetup mSetup;

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container, @Nullable Bundle state) {
        ScrollView scroll = new ScrollView(requireContext());
        scroll.setBackgroundColor(BG);
        scroll.setFillViewport(true);
        LinearLayout root = new LinearLayout(requireContext());
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(dp(16), dp(12), dp(16), dp(24));
        scroll.addView(root);

        LinearLayout header = new LinearLayout(requireContext());
        header.setGravity(Gravity.CENTER_VERTICAL);
        ImageView back = new ImageView(requireContext());
        back.setId(R.id.spirit_back);
        back.setImageResource(R.drawable.ic_spirit_back);
        back.setColorFilter(TEXT);
        back.setPadding(dp(10), dp(10), dp(10), dp(10));
        LinearLayout.LayoutParams bp = new LinearLayout.LayoutParams(dp(44), dp(44));
        bp.leftMargin = -dp(10);
        header.addView(back, bp);
        header.addView(text(getString(R.string.spirit_perf_title), 22, TEXT, true));
        root.addView(header);

        // two columns of cards when the phone is held sideways, one column otherwise
        mBody = new git.artdeell.mojo.utils.TwoColumnLayout(requireContext());
        root.addView(mBody);
        SpiritScreen.bindBack(root, requireActivity());
        return scroll;
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        mBody.addView(text(getString(R.string.spirit_perf_reading), 13, DIM, false));
        final android.content.Context app = requireContext().getApplicationContext();
        MojoApplication.sExecutorService.execute(() -> {
            final DeviceInfo info = DeviceInfo.read(app);
            BrowseTarget target = null;
            try { target = BrowseTarget.forSelectedInstance(); } catch (Throwable ignored) { /* no instance selected */ }
            final BrowseTarget t = target;
            final git.artdeell.mojo.perf.ModSetup setup = t == null ? null : git.artdeell.mojo.perf.ModSetup.read(t.gameDir, t.versionId);
            Tools.runOnUiThread(() -> {
                if(!isAdded()) return;
                mDevice = info;
                mTarget = t;
                mSetup = setup;
                render();
            });
        });
    }

    // ---------------------------------------------------------------- ui helpers

    private int dp(int v) {
        return (int) (v * getResources().getDisplayMetrics().density);
    }

    private TextView text(String t, int sp, int color, boolean bold) {
        TextView v = new TextView(requireContext());
        v.setText(t);
        v.setTextSize(sp);
        v.setTextColor(color);
        if(bold) v.setTypeface(null, Typeface.BOLD);
        return v;
    }

    private GradientDrawable round(int fill, int stroke, int radiusDp) {
        GradientDrawable d = new GradientDrawable();
        d.setColor(fill);
        d.setCornerRadius(dp(radiusDp));
        d.setStroke(dp(1), stroke);
        return d;
    }

    private LinearLayout card(String title) {
        LinearLayout c = new LinearLayout(requireContext());
        c.setOrientation(LinearLayout.VERTICAL);
        c.setBackground(round(CARD, 0xFF2A3026, 18));
        c.setPadding(dp(16), dp(14), dp(16), dp(14));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.topMargin = dp(12);
        c.setLayoutParams(lp);
        if(title != null) {
            TextView t = text(title, 12, LIME, true);
            t.setPadding(0, 0, 0, dp(6));
            c.addView(t);
        }
        return c;
    }

    private TextView button(String label, boolean primary, View.OnClickListener l) {
        TextView t = text(label, 14, primary ? 0xFF0A0C09 : TEXT, true);
        t.setGravity(Gravity.CENTER);
        t.setBackground(round(primary ? LIME : 0xFF1B2018, primary ? LIME : 0xFF2A3026, 22));
        t.setOnClickListener(l);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(44));
        lp.topMargin = dp(8);
        t.setLayoutParams(lp);
        return t;
    }

    private void line(LinearLayout card, String label, String value) {
        LinearLayout row = new LinearLayout(requireContext());
        row.setPadding(0, dp(3), 0, dp(3));
        TextView l = text(label, 13, DIM, false);
        TextView v = text(value, 13, TEXT, false);
        v.setGravity(Gravity.END);
        row.addView(l, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 0.9f));
        row.addView(v, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1.4f));
        card.addView(row);
    }

    // ---------------------------------------------------------------- screen

    private String tierName(DeviceInfo.Tier t) {
        switch(t) {
            case LOW: return getString(R.string.spirit_perf_tier_low);
            case ENTRY: return getString(R.string.spirit_perf_tier_entry);
            case MID: return getString(R.string.spirit_perf_tier_mid);
            default: return getString(R.string.spirit_perf_tier_high);
        }
    }

    private PerfProfile recommended(DeviceInfo d) {
        switch(d.tier) {
            case LOW: return PerfProfile.POTATO;
            case ENTRY: return PerfProfile.PERFORMANCE;
            case MID: return PerfProfile.BALANCED;
            default: return PerfProfile.QUALITY;
        }
    }

    private String profileName(PerfProfile p) {
        switch(p) {
            case POTATO: return getString(R.string.spirit_perf_potato);
            case BALANCED: return getString(R.string.spirit_perf_balanced);
            case PERFORMANCE: return getString(R.string.spirit_perf_performance);
            default: return getString(R.string.spirit_perf_quality);
        }
    }

    /** One line with the main values the profile sets, so the player sees what a tap will change */
    private String settingsLine(PerfProfile p, DeviceInfo d) {
        java.util.Map<String, String> o = p.options(d);
        String gfx = "0".equals(o.get("graphicsMode")) ? "Fast" : "1".equals(o.get("graphicsMode")) ? "Fancy" : "?";
        String part = "2".equals(o.get("particles")) ? "Minimal" : "1".equals(o.get("particles")) ? "Decreased" : "All";
        boolean anim = p.sodiumExtra().get("animation_settings.animation");
        return "Render " + o.get("renderDistance") + " · Sim " + o.get("simulationDistance") + " · " + gfx
                + " · Particles " + part + " · Anim " + (anim ? "on" : "off") + " · RAM " + p.ramMb(d) + " MB";
    }

    private String profileDesc(PerfProfile p) {
        switch(p) {
            case POTATO: return getString(R.string.spirit_perf_potato_d);
            case BALANCED: return getString(R.string.spirit_perf_balanced_d);
            case PERFORMANCE: return getString(R.string.spirit_perf_performance_d);
            default: return getString(R.string.spirit_perf_quality_d);
        }
    }

    private void render() {
        if(!isAdded() || mDevice == null) return;
        final DeviceInfo d = mDevice;
        mBody.removeAllViews();
        final PerfProfile rec = recommended(d);

        // --- device
        LinearLayout dev = card(getString(R.string.spirit_perf_device));
        TextView tier = text(tierName(d.tier), 22, TEXT, true);
        dev.addView(tier);
        line(dev, getString(R.string.spirit_perf_soc), d.soc + " · " + d.abi);
        line(dev, getString(R.string.spirit_perf_cpu), d.cores + " cores" + (d.maxMhz > 0 ? String.format(Locale.US, " · up to %.1f GHz", d.maxMhz / 1000f) : ""));
        line(dev, getString(R.string.spirit_perf_ram), String.format(Locale.US, "%.1f GB total · %.1f GB free", d.totalRamMb / 1024f, d.freeRamMb / 1024f));
        line(dev, getString(R.string.spirit_perf_screen), d.widthPx + "x" + d.heightPx + " · " + Math.round(d.refreshHz) + " Hz");
        line(dev, "Android", String.valueOf(d.sdk));
        line(dev, getString(R.string.spirit_perf_storage), d.freeStorageMb < 0 ? "?" : String.format(Locale.US, "%.1f GB free", d.freeStorageMb / 1024f));
        if(d.freeStorageMb >= 0 && d.freeStorageMb < 2048) {
            TextView warn = text(getString(R.string.spirit_perf_low_storage), 12, WARN, false);
            warn.setPadding(0, dp(6), 0, 0);
            dev.addView(warn);
        }
        TextView note = text(getString(R.string.spirit_perf_gpu_note), 11, DIM, false);
        note.setPadding(0, dp(8), 0, 0);
        dev.addView(note);
        mBody.addView(dev);

        // --- quick optimize
        LinearLayout quick = card(getString(R.string.spirit_perf_recommended));
        quick.addView(text(profileName(rec), 20, TEXT, true));
        quick.addView(text(profileDesc(rec), 13, DIM, false));
        quick.addView(button(getString(R.string.spirit_perf_quick), true, v -> confirmApply(rec)));
        mBody.addView(quick);

        // --- what is installed in the selected instance, and what Apply will do about it
        LinearLayout setup = card(getString(R.string.spirit_perf_setup_title));
        if(mTarget == null) {
            setup.addView(text(getString(R.string.spirit_browse_no_instance), 12, DIM, false));
        } else {
            line(setup, getString(R.string.spirit_perf_instance), mTarget.instanceName);
            line(setup, getString(R.string.spirit_perf_loader), (mTarget.loaderName != null ? mTarget.loaderName : getString(R.string.spirit_chip_vanilla))
                    + (mTarget.mcVersion != null ? " · " + mTarget.mcVersion : ""));
            git.artdeell.mojo.perf.ModSetup ms = mSetup;
            if(ms != null) {
                line(setup, getString(R.string.spirit_perf_mods_count), String.valueOf(ms.jarCount));
                if(ms.optifine) setup.addView(text("OptiFine: " + getString(R.string.spirit_perf_optifine_note), 12, TEXT, false));
                for(git.artdeell.mojo.perf.ModSetup.Mod m : ms.mods) {
                    TextView t = text((m.tuned ? "✓ " : "· ") + m.name + ": " + m.note, 12, m.tuned ? TEXT : DIM, false);
                    t.setPadding(0, dp(3), 0, 0);
                    setup.addView(t);
                }
                if(ms.mods.isEmpty() && !ms.optifine) setup.addView(text(getString(R.string.spirit_perf_no_perf_mods), 12, DIM, false));
                TextView first = text(getString(R.string.spirit_perf_run_once), 11, DIM, false);
                first.setPadding(0, dp(6), 0, 0);
                setup.addView(first);
            }
        }
        mBody.addView(setup);

        // --- profiles
        LinearLayout profiles = card(getString(R.string.spirit_perf_profiles));
        for(final PerfProfile p : PerfProfile.values()) {
            LinearLayout row = new LinearLayout(requireContext());
            row.setOrientation(LinearLayout.VERTICAL);
            row.setPadding(0, dp(8), 0, dp(4));
            row.addView(text(profileName(p) + (p == rec ? "  ★" : ""), 15, TEXT, true));
            row.addView(text(profileDesc(p), 12, DIM, false));
            row.addView(text(settingsLine(p, d), 11, DIM, false));
            row.addView(button(getString(R.string.spirit_perf_apply), false, v -> confirmApply(p)));
            profiles.addView(row);
        }
        LinearLayout own = new LinearLayout(requireContext());
        own.setOrientation(LinearLayout.VERTICAL);
        own.setPadding(0, dp(8), 0, dp(4));
        own.addView(text(getString(R.string.spirit_perf_custom_title), 15, TEXT, true));
        own.addView(text(getString(R.string.spirit_perf_custom), 12, DIM, false));
        own.addView(button(getString(R.string.spirit_perf_custom_open), false, v -> openCustom()));
        profiles.addView(own);
        mBody.addView(profiles);

        // --- current setup
        LinearLayout cur = card(getString(R.string.spirit_perf_current));
        int alloc = LauncherPreferences.PREF_RAM_ALLOCATION;
        line(cur, getString(R.string.spirit_perf_ram_alloc), alloc + " MB  (" + getString(R.string.spirit_perf_recommended_short, d.recommendedRamMb()) + ")");
        if(alloc > d.totalRamMb * 0.55) {
            TextView warn = text(getString(R.string.spirit_perf_ram_warn), 12, WARN, false);
            warn.setPadding(0, dp(4), 0, dp(4));
            cur.addView(warn);
        }
        line(cur, getString(R.string.spirit_perf_renderer), LauncherPreferences.PREF_RENDERER);
        line(cur, getString(R.string.spirit_perf_scale), Math.round(LauncherPreferences.PREF_SCALE_FACTOR * 100) + " %");
        line(cur, getString(R.string.spirit_perf_instance), mTarget != null ? mTarget.instanceName + (mTarget.mcVersion != null ? " · " + mTarget.mcVersion : "") : "-");
        mBody.addView(cur);

        // --- last session: how long the game stopped for garbage collection (measured by the JVM on this phone)
        LinearLayout gc = card(getString(R.string.spirit_perf_gc_title));
        git.artdeell.mojo.perf.GcReport report = git.artdeell.mojo.perf.GcReport.read(new File(Tools.DIR_DATA, "spirit-gc.log"));
        if(report == null) {
            gc.addView(text(getString(R.string.spirit_perf_gc_none), 12, DIM, false));
        } else {
            line(gc, getString(R.string.spirit_perf_gc_session), String.format(java.util.Locale.US, "%.0f s", report.sessionSeconds));
            line(gc, getString(R.string.spirit_perf_gc_pauses), report.pauses + " (" + report.over50 + " over 50 ms, " + report.over100 + " over 100 ms)");
            line(gc, getString(R.string.spirit_perf_gc_longest), String.format(java.util.Locale.US, "%.0f ms", report.maxMs));
            line(gc, getString(R.string.spirit_perf_gc_share), String.format(java.util.Locale.US, "%.1f %%", report.pausePercent()));
            if(report.heapMb > 0) line(gc, getString(R.string.spirit_perf_gc_heap), report.heapMb + " MB");
            String verdict;
            if(report.fullGcs > 0) verdict = getString(R.string.spirit_perf_gc_verdict_full, report.fullGcs);
            else if(report.over100 > 0 || report.pausePercent() > 5) verdict = getString(R.string.spirit_perf_gc_verdict_bad);
            else verdict = getString(R.string.spirit_perf_gc_verdict_ok);
            TextView v = text(verdict, 12, report.fullGcs > 0 || report.over100 > 0 || report.pausePercent() > 5 ? WARN : TEXT, false);
            v.setPadding(0, dp(6), 0, 0);
            gc.addView(v);
        }
        mBody.addView(gc);

        // --- tips
        LinearLayout tips = card(getString(R.string.spirit_perf_tips));
        tips.addView(text(getString(R.string.spirit_perf_tips_body), 13, TEXT, false));
        mBody.addView(tips);

        // --- restore
        LinearLayout restore = card(getString(R.string.spirit_perf_restore_title));
        restore.addView(text(getString(R.string.spirit_perf_restore_d), 12, DIM, false));
        restore.addView(button(getString(R.string.spirit_perf_restore), false, v -> confirmRestore()));
        mBody.addView(restore);
    }

    // ---------------------------------------------------------------- apply

    private void confirmApply(final PerfProfile profile) {
        final DeviceInfo d = mDevice;
        if(d == null) return;
        confirmPlan(profileName(profile), PerfPlan.of(profile, d));
    }

    /** Every change a plan would make, as "name: old -> new" lines, without writing anything */
    private List<String> planDiff(PerfPlan p, File gameDir) {
        List<String> diff = new java.util.ArrayList<>(OptionsFile.preview(new File(gameDir, "options.txt"), p.options));
        for(String line : git.artdeell.mojo.perf.ModConfigFile.previewBooleans(new File(gameDir, "config/sodium-extra-options.json"), p.sodium))
            diff.add("Sodium Extra " + line);
        for(java.util.Map.Entry<String, java.util.Map<String, Boolean>> mc : p.modConfigs.entrySet()) {
            for(String line : git.artdeell.mojo.perf.ModConfigFile.previewBooleans(new File(gameDir, mc.getKey()), mc.getValue()))
                diff.add(new File(mc.getKey()).getName() + " " + line);
        }
        for(String line : OptionsFile.preview(new File(gameDir, "optionsof.txt"), p.optifine)) diff.add("OptiFine " + line);
        return diff;
    }

    /** Shows exactly what will change (current value -> new value) and lets the player keep some of their own settings */
    private void confirmPlan(String title, final PerfPlan base) {
        if(mTarget == null) {
            git.artdeell.mojo.utils.SpiritToast.makeText(requireContext(), R.string.spirit_browse_no_instance, Toast.LENGTH_LONG).show();
            return;
        }
        final File options = new File(mTarget.gameDir, "options.txt");
        LinearLayout box = new LinearLayout(requireContext());
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(dp(20), dp(8), dp(20), 0);
        final android.widget.CheckBox keepDistance = new android.widget.CheckBox(requireContext());
        keepDistance.setText(R.string.spirit_perf_keep_distance);
        final android.widget.CheckBox keepFps = new android.widget.CheckBox(requireContext());
        keepFps.setText(R.string.spirit_perf_keep_fps);
        final TextView preview = text("", 12, DIM, false);
        preview.setTypeface(Typeface.MONOSPACE);
        box.addView(keepDistance);
        box.addView(keepFps);
        TextView head = text(getString(R.string.spirit_perf_will_change, base.ramMb, base.resolutionPercent), 13, TEXT, false);
        head.setPadding(0, dp(10), 0, dp(4));
        box.addView(head);
        box.addView(preview);
        final Runnable refresh = () -> {
            PerfPlan p = filtered(base, keepDistance.isChecked(), keepFps.isChecked());
            List<String> diff = planDiff(p, mTarget.gameDir);
            preview.setText(diff.isEmpty() ? getString(R.string.spirit_perf_nothing) : android.text.TextUtils.join("\n", diff));
        };
        keepDistance.setOnCheckedChangeListener((c, on) -> refresh.run());
        keepFps.setOnCheckedChangeListener((c, on) -> refresh.run());
        refresh.run();
        ScrollView sv = new ScrollView(requireContext());
        sv.addView(box);
        new AlertDialog.Builder(requireContext())
                .setTitle(title)
                .setView(sv)
                .setNegativeButton(android.R.string.cancel, null)
                .setPositiveButton(R.string.spirit_perf_apply, (dialog, w) ->
                        apply(filtered(base, keepDistance.isChecked(), keepFps.isChecked())))
                .show();
    }

    private PerfPlan filtered(PerfPlan base, boolean keepDistance, boolean keepFps) {
        PerfPlan p = new PerfPlan(new java.util.LinkedHashMap<>(base.options), base.sodium, base.ramMb, base.resolutionPercent);
        p.modConfigs.putAll(base.modConfigs);
        p.optifine = base.optifine;
        if(keepDistance) p.without(PerfPlan.DISTANCE_KEYS);
        if(keepFps) p.without(PerfPlan.FPS_KEYS);
        return p;
    }

    private void apply(final PerfPlan plan) {
        final DeviceInfo d = mDevice;
        final BrowseTarget target = mTarget;
        if(d == null || target == null) return;
        final android.content.Context app = requireContext().getApplicationContext();
        MojoApplication.sExecutorService.execute(() -> {
            List<String> changes;
            try {
                changes = OptionsFile.apply(new File(target.gameDir, "options.txt"), plan.options);
            } catch (IOException e) {
                Tools.runOnUiThread(() -> { if(isAdded()) new AlertDialog.Builder(requireContext())
                        .setTitle(R.string.spirit_perf_title)
                        .setMessage(R.string.spirit_perf_no_options)
                        .setPositiveButton(android.R.string.ok, null).show(); });
                return;
            }
            // Sodium Extra: animations, particles, details (only when it is installed and has run once)
            changes.addAll(git.artdeell.mojo.perf.ModConfigFile.applyBooleans(
                    new File(target.gameDir, "config/sodium-extra-options.json"), plan.sodium));
            // Sodium / Embeddium / Rubidium
            for(java.util.Map.Entry<String, java.util.Map<String, Boolean>> mc : plan.modConfigs.entrySet()) {
                for(String line : git.artdeell.mojo.perf.ModConfigFile.applyBooleans(new File(target.gameDir, mc.getKey()), mc.getValue()))
                    changes.add(new File(mc.getKey()).getName() + " " + line);
            }
            // OptiFine
            if(!plan.optifine.isEmpty()) {
                try {
                    for(String line : OptionsFile.apply(new File(target.gameDir, "optionsof.txt"), plan.optifine)) changes.add("OptiFine " + line);
                } catch (IOException ignored) { /* OptiFine is not installed, or has not run yet */ }
            }
            LauncherPreferences.DEFAULT_PREF.edit()
                    .putInt("allocation", plan.ramMb)
                    .putInt("resolutionRatio", plan.resolutionPercent)
                    .apply();
            LauncherPreferences.loadPreferences(app);
            final String summary = changes.isEmpty() ? getString(R.string.spirit_perf_nothing)
                    : android.text.TextUtils.join("\n", changes);
            Tools.runOnUiThread(() -> {
                if(!isAdded()) return;
                new AlertDialog.Builder(requireContext())
                        .setTitle(R.string.spirit_perf_applied)
                        .setMessage(getString(R.string.spirit_perf_applied_d, plan.ramMb, plan.resolutionPercent) + "\n\n" + summary
                                + "\n\n" + getString(R.string.spirit_perf_applied_once))
                        .setPositiveButton(android.R.string.ok, null)
                        .show();
                render();
            });
        });
    }

    // ---------------------------------------------------------------- custom profile

    private static final String[] PARTICLES = {"0", "1", "2"};

    private int prefInt(String key, int def) {
        return LauncherPreferences.DEFAULT_PREF.getInt(key, def);
    }

    private int optInt(String key, int def) {
        try {
            String v = mTarget == null ? null : OptionsFile.get(new File(mTarget.gameDir, "options.txt"), key);
            return v == null ? def : (int) Float.parseFloat(v);
        } catch (NumberFormatException e) {
            return def;
        }
    }

    /** A slider row: label with the live value, then the bar. Returns the bar. */
    private android.widget.SeekBar slider(LinearLayout box, String label, final int min, int max, int step, int value, final String unit) {
        final TextView t = text("", 13, TEXT, false);
        t.setPadding(0, dp(10), 0, 0);
        box.addView(t);
        final android.widget.SeekBar bar = new android.widget.SeekBar(requireContext());
        final int steps = (max - min) / step;
        bar.setMax(steps);
        bar.setProgress(Math.max(0, Math.min(steps, (value - min) / step)));
        bar.getProgressDrawable().setColorFilter(LIME, android.graphics.PorterDuff.Mode.SRC_IN);
        bar.getThumb().setColorFilter(LIME, android.graphics.PorterDuff.Mode.SRC_IN);
        final String l = label;
        final int st = step;
        final Runnable upd = () -> t.setText(l + ": " + (min + bar.getProgress() * st) + unit);
        bar.setOnSeekBarChangeListener(new android.widget.SeekBar.OnSeekBarChangeListener() {
            @Override public void onProgressChanged(android.widget.SeekBar b, int p, boolean u) { upd.run(); }
            @Override public void onStartTrackingTouch(android.widget.SeekBar b) {}
            @Override public void onStopTrackingTouch(android.widget.SeekBar b) {}
        });
        upd.run();
        box.addView(bar);
        bar.setTag(new int[]{min, step});
        return bar;
    }

    private int val(android.widget.SeekBar bar) {
        int[] t = (int[]) bar.getTag();
        return t[0] + bar.getProgress() * t[1];
    }

    /** Own settings: the player picks every value, starting from what the game has now */
    private void openCustom() {
        final DeviceInfo d = mDevice;
        if(d == null) return;
        final PerfPlan basis = PerfPlan.of(PerfProfile.BALANCED, d);
        LinearLayout box = new LinearLayout(requireContext());
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(dp(20), dp(4), dp(20), dp(8));
        int maxRam = Math.max(768, (int) (d.totalRamMb * 0.55) / 64 * 64);
        final android.widget.SeekBar render = slider(box, getString(R.string.spirit_perf_c_render), 2, 32, 1,
                optInt("renderDistance", Integer.parseInt(basis.options.get("renderDistance"))), "");
        final android.widget.SeekBar sim = slider(box, getString(R.string.spirit_perf_c_sim), 5, 32, 1,
                optInt("simulationDistance", Integer.parseInt(basis.options.get("simulationDistance"))), "");
        final android.widget.SeekBar fps = slider(box, getString(R.string.spirit_perf_c_fps), 30, 260, 10,
                optInt("maxFps", Math.round(d.refreshHz)), "");
        final android.widget.SeekBar res = slider(box, getString(R.string.spirit_perf_c_res), 40, 100, 5,
                prefInt("resolutionRatio", basis.resolutionPercent), " %");
        final android.widget.SeekBar ram = slider(box, getString(R.string.spirit_perf_c_ram), 512, maxRam, 64,
                prefInt("allocation", basis.ramMb), " MB");
        final android.widget.SeekBar part = slider(box, getString(R.string.spirit_perf_c_particles), 0, 2, 1,
                optInt("particles", 1), "  (0 all · 1 decreased · 2 minimal)");
        final android.widget.CheckBox fast = new android.widget.CheckBox(requireContext());
        fast.setText(R.string.spirit_perf_c_fast);
        fast.setChecked(optInt("graphicsMode", 0) == 0);
        box.addView(fast);
        final android.widget.CheckBox ao = new android.widget.CheckBox(requireContext());
        ao.setText(R.string.spirit_perf_c_nosmooth);
        ao.setChecked("false".equals(mTarget == null ? null : OptionsFile.get(new File(mTarget.gameDir, "options.txt"), "ao")));
        box.addView(ao);
        ScrollView sv = new ScrollView(requireContext());
        sv.addView(box);
        new AlertDialog.Builder(requireContext())
                .setTitle(R.string.spirit_perf_custom_title)
                .setView(sv)
                .setNegativeButton(android.R.string.cancel, null)
                .setPositiveButton(R.string.spirit_perf_c_next, (dialog, w) -> {
                    java.util.Map<String, String> o = new java.util.LinkedHashMap<>();
                    o.put("renderDistance", String.valueOf(val(render)));
                    o.put("simulationDistance", String.valueOf(val(sim)));
                    o.put("maxFps", String.valueOf(val(fps)));
                    o.put("particles", PARTICLES[val(part)]);
                    o.put("graphicsMode", fast.isChecked() ? "0" : "1");
                    o.put("fancyGraphics", fast.isChecked() ? "false" : "true");
                    o.put("ao", ao.isChecked() ? "false" : "true");
                    // Sodium Extra switches stay as they are: only the values the player set are written
                    confirmPlan(getString(R.string.spirit_perf_custom_title),
                            new PerfPlan(o, new java.util.LinkedHashMap<>(), val(ram), val(res)));
                })
                .show();
    }

    private void confirmRestore() {
        new AlertDialog.Builder(requireContext())
                .setTitle(R.string.spirit_perf_restore_title)
                .setMessage(R.string.spirit_perf_restore_confirm)
                .setNegativeButton(android.R.string.cancel, null)
                .setPositiveButton(R.string.spirit_perf_restore, (dialog, w) -> restore())
                .show();
    }

    private void restore() {
        final BrowseTarget target = mTarget;
        final android.content.Context app = requireContext().getApplicationContext();
        MojoApplication.sExecutorService.execute(() -> {
            boolean optionsBack = false;
            if(target != null) {
                File backup = new File(target.gameDir, "options.txt.spirit-backup");
                File options = new File(target.gameDir, "options.txt");
                if(backup.isFile()) {
                    try {
                        java.nio.file.Files.copy(backup.toPath(), options.toPath(), java.nio.file.StandardCopyOption.REPLACE_EXISTING);
                        optionsBack = backup.delete() || true;
                    } catch (IOException | RuntimeException ignored) { /* keep the current file */ }
                }
            }
            if(target != null) optionsBack |= git.artdeell.mojo.perf.ModConfigFile.restore(new File(target.gameDir, "config/sodium-extra-options.json"));
            if(target != null) {
                for(String f : PerfProfile.SODIUM_FILES) optionsBack |= git.artdeell.mojo.perf.ModConfigFile.restore(new File(target.gameDir, f));
                optionsBack |= git.artdeell.mojo.perf.ModConfigFile.restore(new File(target.gameDir, "optionsof.txt"));
            }
            LauncherPreferences.DEFAULT_PREF.edit().remove("allocation").remove("resolutionRatio").remove("javaArgs").apply();
            LauncherPreferences.loadPreferences(app);
            final boolean restored = optionsBack;
            Tools.runOnUiThread(() -> {
                if(!isAdded()) return;
                git.artdeell.mojo.utils.SpiritToast.makeText(requireContext(), restored ? R.string.spirit_perf_restored_all : R.string.spirit_perf_restored, Toast.LENGTH_LONG).show();
                render();
            });
        });
    }
}
