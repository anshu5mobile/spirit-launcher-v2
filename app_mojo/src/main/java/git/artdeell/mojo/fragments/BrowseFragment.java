package git.artdeell.mojo.fragments;

import android.content.Context;
import android.graphics.Typeface;
import android.os.Bundle;
import android.text.TextUtils;
import android.view.LayoutInflater;
import android.view.View;
import android.view.inputmethod.EditorInfo;
import android.widget.ArrayAdapter;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.ProgressBar;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AlertDialog;
import androidx.core.content.ContextCompat;
import androidx.core.graphics.drawable.RoundedBitmapDrawableFactory;
import androidx.fragment.app.Fragment;

import com.kdt.mcgui.ProgressLayout;

import git.artdeell.mojo.MojoApplication;
import git.artdeell.mojo.R;
import git.artdeell.mojo.Tools;
import git.artdeell.mojo.browse.BrowseInstaller;
import git.artdeell.mojo.browse.BrowseKind;
import git.artdeell.mojo.browse.BrowseTarget;
import git.artdeell.mojo.browse.CurseWorlds;
import git.artdeell.mojo.browse.ModrinthClient;
import git.artdeell.mojo.modding.modpacks.imagecache.ImageReceiver;
import git.artdeell.mojo.modding.modpacks.imagecache.ModIconCache;
import git.artdeell.mojo.utils.SpiritScreen;
import git.artdeell.mojo.utils.lifecycle.ContextExecutor;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

/**
 * Browse screen: mods, resource packs, shaders (Modrinth) and worlds (CurseForge, needs a key).
 * Results are filtered by the selected instance's Minecraft version and loader, and installs go into the
 * matching folder of that instance. All network and disk work runs on the shared executor.
 */
public class BrowseFragment extends Fragment {
    public static final String TAG = "SpiritBrowseFragment";

    private static final int[] TAB_IDS = {
            R.id.spirit_tab_mods, R.id.spirit_tab_packs, R.id.spirit_tab_shaders, R.id.spirit_tab_worlds, R.id.spirit_tab_servers
    };
    private static final BrowseKind[] TAB_KINDS = {
            BrowseKind.MODS, BrowseKind.PACKS, BrowseKind.SHADERS, BrowseKind.WORLDS, BrowseKind.SERVERS
    };
    private static final String[] SORTS = {"relevance", "downloads", "updated"};
    private static final int[] SORT_LABELS = {
            R.string.spirit_sort_relevance, R.string.spirit_sort_downloads, R.string.spirit_sort_updated
    };

    /** Shared on purpose: the cache owns a thread pool that should not be created for every visit */
    private static ModIconCache sIcons;

    private LinearLayout mList;
    private View mBulkRow;
    private TextView mBoost;
    private TextView mEmpty, mTargetText, mSortView, mInstalledToggle, mUpdateAll, mMore;
    private ProgressBar mProgress;
    private EditText mInput;
    private View mRoot;

    private static final String[] SERVER_SORTS = {"relevance", "minecraft_java_server.ping.data.players_online", "newest"};
    private static final int[] SERVER_SORT_LABELS = {
            R.string.spirit_sort_relevance, R.string.spirit_server_sort_players, R.string.spirit_server_sort_newest
    };
    /** Language filter choices of the server list: label and Modrinth language code */
    private static final String[][] SERVER_LANGUAGES = {
            {"English", "en"}, {"Hindi", "hi"}, {"Spanish", "es"}, {"Portuguese", "pt"}, {"French", "fr"},
            {"German", "de"}, {"Russian", "ru"}, {"Turkish", "tr"}, {"Indonesian", "id"}, {"Chinese", "zh"}
    };
    private final git.artdeell.mojo.browse.ModrinthServers.Filters mServerFilters = new git.artdeell.mojo.browse.ModrinthServers.Filters();
    /** Tags of Modrinth's server list: header, then slug / label pairs (the slugs are the ones Modrinth uses) */
    private static final String[][] SERVER_TAGS = {
            {"#Gameplay"}, {"skyblock", "Skyblock"}, {"oneblock", "One Block"}, {"gens", "Gens"}, {"prison", "Prison"},
            {"factions", "Factions"}, {"lifesteal", "Lifesteal"}, {"anarchy", "Anarchy"}, {"towns", "Towns"},
            {"vanilla-like", "Vanilla Like"}, {"rpg", "RPG"}, {"minigames", "Minigames"}, {"racing", "Racing"},
            {"battle-royale", "Battle Royale"}, {"parkour", "Parkour"}, {"bedwars", "Bed Wars"}, {"kitpvp", "Kit PvP"},
            {"microgames", "Microgames"},
            {"#Features"}, {"pokemon", "Pokémon"}, {"teams", "Teams"}, {"pvp", "PvP"}, {"pve", "PvE"}, {"op", "OP"},
            {"economy", "Economy"}, {"plots", "Plots"}, {"questing", "Questing"}, {"personal-worlds", "Personal Worlds"},
            {"media", "Media"}, {"bosses", "Bosses"}, {"classes", "Classes"}, {"custom-content", "Custom Content"},
            {"dungeons", "Dungeons"},
            {"#Meta"}, {"crossplay", "Crossplay"}, {"whitelisted", "Whitelisted"}, {"keep-inventory", "Keep Inventory"},
            {"network", "Network"}, {"world-resets", "World Resets"}, {"creative-mode", "Creative Mode"},
            {"hardcore-mode", "Hardcore Mode"}, {"survival-mode", "Survival Mode"}, {"adventure-mode", "Adventure Mode"},
            {"#Community"}, {"smp", "SMP"}, {"mmo", "MMO"}, {"roleplay", "Roleplay"}, {"social", "Social"},
            {"creator-community", "Creator Community"}, {"recording-smp", "Recording SMP"}, {"competitive", "Competitive"},
            {"technical", "Technical"},
    };
    private static final String[][] SERVER_REGIONS = {
            {"Asia", "asia"}, {"Australia", "australia"}, {"Europe", "europe"}, {"Middle East", "middle_east"},
            {"Russia", "russia"}, {"South America", "south_america"}, {"US East", "us_east"}, {"US West", "us_west"}
    };

    /**
     * What the list looked like when the screen was left or rebuilt (the launcher activity is recreated for some system
     * changes, and a rebuilt screen used to start over at the top). Kept in memory for a few minutes.
     */
    private static final class Saved {
        BrowseKind kind;
        int sortIndex, offset, scrollY;
        String query;
        boolean more;
        String loader, version, category;
        List<ModrinthClient.Project> shown;
        long time;
    }
    private static Saved sSaved;
    private static final long SAVED_MAX_AGE_MS = 10 * 60 * 1000L;
    @Nullable private Saved mRestore;
    /** Projects currently on screen (browse mode only), so they can be put back */
    private final List<ModrinthClient.Project> mShown = new ArrayList<>();

    private BrowseKind mKind = BrowseKind.MODS;
    private int mSortIndex = 0;
    private boolean mInstalledMode = false;
    private int mOffset = 0;
    /** Bumped on every new query so a slow, outdated answer is never shown */
    private int mGeneration = 0;
    private boolean mTargetLoaded = false;
    @Nullable private BrowseTarget mTarget;
    // Filters chosen by the player. null = follow the selected instance, "any" = no filter.
    @Nullable private String mLoaderOverride;
    @Nullable private String mVersionOverride;
    @Nullable private String mCategory;
    @Nullable private CurseWorlds mCurse;

    public BrowseFragment() {
        super(R.layout.fragment_spirit_browse);
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        mRoot = view;
        SpiritScreen.bindBack(view, requireActivity());
        mList = view.findViewById(R.id.spirit_browse_list);
        mEmpty = view.findViewById(R.id.spirit_browse_empty);
        mTargetText = view.findViewById(R.id.spirit_browse_target);
        mSortView = view.findViewById(R.id.spirit_browse_sort);
        mInstalledToggle = view.findViewById(R.id.spirit_browse_installed_toggle);
        mUpdateAll = view.findViewById(R.id.spirit_browse_update_all);
        mBulkRow = view.findViewById(R.id.spirit_browse_bulk_row);
        view.findViewById(R.id.spirit_add_server).setOnClickListener(v -> showAddServer());
        view.findViewById(R.id.spirit_browse_enable_all).setOnClickListener(v -> setAllMods(true));
        view.findViewById(R.id.spirit_browse_disable_all).setOnClickListener(v ->
                new AlertDialog.Builder(requireContext())
                        .setMessage(R.string.spirit_browse_disable_all_confirm)
                        .setNegativeButton(android.R.string.cancel, null)
                        .setPositiveButton(R.string.spirit_browse_disable_all, (d, w) -> setAllMods(false))
                        .show());
        mMore = view.findViewById(R.id.spirit_browse_more);
        mProgress = view.findViewById(R.id.spirit_browse_progress);
        mInput = view.findViewById(R.id.spirit_browse_input);

        String key = getString(R.string.curseforge_api_key);
        mCurse = CurseWorlds.isAvailable(key) ? new CurseWorlds(key) : null;
        synchronized (BrowseFragment.class) {
            if(sIcons == null) sIcons = new ModIconCache();
        }

        for(int i = 0; i < TAB_IDS.length; i++) {
            final int index = i;
            view.findViewById(TAB_IDS[i]).setOnClickListener(v -> selectTab(index));
        }
        mInput.setOnEditorActionListener((v, actionId, event) -> {
            if(actionId == EditorInfo.IME_ACTION_SEARCH || actionId == EditorInfo.IME_ACTION_DONE) {
                android.view.inputmethod.InputMethodManager imm = (android.view.inputmethod.InputMethodManager)
                        requireContext().getSystemService(android.content.Context.INPUT_METHOD_SERVICE);
                if(imm != null) imm.hideSoftInputFromWindow(mInput.getWindowToken(), 0);
                reload();
                return true;
            }
            return false;
        });
        mSortView.setOnClickListener(v -> {
            mSortIndex = (mSortIndex + 1) % (mKind == BrowseKind.SERVERS ? SERVER_SORTS.length : SORTS.length);
            reload();
        });
        mInstalledToggle.setOnClickListener(v -> {
            mInstalledMode = !mInstalledMode;
            reload();
        });
        mMore.setOnClickListener(v -> searchPage());
        view.findViewById(R.id.spirit_browse_filters).setOnClickListener(v -> openFilters());
        mUpdateAll.setOnClickListener(v -> updateAllMods());
        mBoost = view.findViewById(R.id.spirit_browse_boost);
        mBoost.setOnClickListener(v -> askBoost());
        mEmpty.setOnClickListener(v -> reload()); // tap to retry after an error

        Saved saved = sSaved;
        if(saved != null && System.currentTimeMillis() - saved.time < SAVED_MAX_AGE_MS && saved.shown != null && !saved.shown.isEmpty()) {
            mRestore = saved;
            mKind = saved.kind;
            mSortIndex = saved.sortIndex;
            mLoaderOverride = saved.loader;
            mVersionOverride = saved.version;
            mCategory = saved.category;
            mInput.setText(saved.query);
        }
        styleTabs();
        loadTargetThenReload();
    }

    @Override
    public void onDestroyView() {
        saveState();
        super.onDestroyView();
        mGeneration++; // late answers are dropped
        mRoot = null;
    }

    // ---------------------------------------------------------------- state

    private void saveState() {
        if(mRoot == null || mInstalledMode || mKind == BrowseKind.SERVERS || mShown.isEmpty()) { sSaved = null; return; }
        Saved s = new Saved();
        s.kind = mKind;
        s.sortIndex = mSortIndex;
        s.offset = mOffset;
        s.query = mInput != null ? mInput.getText().toString() : "";
        s.more = mMore != null && mMore.getVisibility() == View.VISIBLE;
        s.loader = mLoaderOverride;
        s.version = mVersionOverride;
        s.category = mCategory;
        s.shown = new ArrayList<>(mShown);
        s.scrollY = mRoot.getScrollY();
        s.time = System.currentTimeMillis();
        sSaved = s;
    }

    /** Puts the saved list back exactly as it was, including how far it was scrolled */
    private void restoreList(Saved saved) {
        mGeneration++;
        mInstalledMode = false;
        mOffset = saved.offset;
        mList.removeAllViews();
        mShown.clear();
        mEmpty.setVisibility(View.GONE);
        mProgress.setVisibility(View.GONE);
        refreshHeader();
        for(ModrinthClient.Project p : saved.shown) { mShown.add(p); addProjectEntry(p, saved.kind); }
        mMore.setVisibility(saved.more ? View.VISIBLE : View.GONE);
        final int y = saved.scrollY;
        mRoot.post(() -> { if(mRoot != null) mRoot.scrollTo(0, y); });
    }

    private void loadTargetThenReload() {
        mProgress.setVisibility(View.VISIBLE);
        final int gen = ++mGeneration;
        MojoApplication.sExecutorService.execute(() -> {
            BrowseTarget target = null;
            try {
                target = BrowseTarget.forSelectedInstance();
            } catch (Throwable ignored) {
                // No readable instance: Browse still works, installing then asks for one
            }
            final BrowseTarget loaded = target;
            Tools.runOnUiThread(() -> {
                if(!isAlive() || gen != mGeneration) return;
                mTarget = loaded;
                mTargetLoaded = true;
                Saved restore = mRestore;
                mRestore = null;
                if(restore != null) restoreList(restore);
                else reload();
            });
        });
    }

    private boolean isAlive() {
        return isAdded() && mRoot != null;
    }

    private void selectTab(int index) {
        BrowseKind kind = TAB_KINDS[index];
        if(kind == mKind) return;
        mKind = kind;
        mSortIndex = 0;
        if(kind == BrowseKind.SERVERS) mInstalledMode = false; // open on the Modrinth server list
        styleTabs();
        reload();
    }

    private void styleTabs() {
        for(int i = 0; i < TAB_IDS.length; i++) {
            TextView tab = mRoot.findViewById(TAB_IDS[i]);
            boolean selected = TAB_KINDS[i] == mKind;
            tab.setBackgroundResource(selected ? R.drawable.spirit_badge_fill : R.drawable.spirit_card_bg);
            tab.setTextColor(ContextCompat.getColor(requireContext(),
                    selected ? R.color.spirit_on_lime : R.color.spirit_text));
            tab.setTypeface(null, Typeface.BOLD);
        }
    }

    /** Starts over: clears the list and loads the first page (or the installed list). */
    private void reload() {
        if(!isAlive()) return;
        mGeneration++;
        mOffset = 0;
        mList.removeAllViews();
        mShown.clear();
        // A new list starts at the top: staying scrolled down used to leave the new results out of sight
        mRoot.scrollTo(0, 0);
        mMore.setVisibility(View.GONE);
        mEmpty.setVisibility(View.GONE);
        mProgress.setVisibility(View.GONE);
        refreshHeader();
        if(!mTargetLoaded) {
            mProgress.setVisibility(View.VISIBLE);
            return;
        }

        if(mKind == BrowseKind.SERVERS) {
            if(mInstalledMode) showServers();
            else searchServers();
        }
        else if(mInstalledMode) showInstalled();
        else searchPage();
    }

    private void refreshHeader() {
        boolean servers = mKind == BrowseKind.SERVERS;
        mSortView.setText(servers ? SERVER_SORT_LABELS[mSortIndex % SERVER_SORTS.length] : SORT_LABELS[mSortIndex]);
        mSortView.setVisibility(mInstalledMode ? View.GONE : View.VISIBLE);
        mInput.setEnabled(!mInstalledMode);
        mInstalledToggle.setText(mInstalledMode ? R.string.spirit_browse_back_to_browse
                : servers ? R.string.spirit_server_mine : R.string.spirit_browse_installed);
        mBoost.setVisibility(mKind == BrowseKind.MODS ? View.VISIBLE : View.GONE);
        mUpdateAll.setVisibility(mInstalledMode && mKind == BrowseKind.MODS ? View.VISIBLE : View.GONE);
        mBulkRow.setVisibility(mInstalledMode && mKind == BrowseKind.MODS ? View.VISIBLE : View.GONE);
        updateTargetText();
    }

    private void updateTargetText() {
        BrowseTarget t = mTarget;
        if(t == null) {
            mTargetText.setText(R.string.spirit_browse_no_instance);
            return;
        }
        if(mInstalledMode) {
            mTargetText.setText(getString(R.string.spirit_browse_installed_in, t.instanceName));
            return;
        }
        if(mKind == BrowseKind.MODS && t.isVanilla()) {
            mTargetText.setText(R.string.spirit_browse_vanilla_warn);
            return;
        }
        List<String> parts = new ArrayList<>();
        if(mKind == BrowseKind.MODS && t.loaderName != null) parts.add(t.loaderName);
        if(t.mcVersion != null) parts.add(t.mcVersion);
        String filter = parts.isEmpty() ? getString(R.string.spirit_browse_any_version) : TextUtils.join(" · ", parts);
        mTargetText.setText(getString(R.string.spirit_browse_target_fmt, t.instanceName, filter));
    }

    // ---------------------------------------------------------------- search

    private void searchPage() {
        if(!isAlive()) return;
        if(mKind == BrowseKind.SERVERS) { searchServers(); return; }
        if(mKind == BrowseKind.WORLDS && mCurse == null) {
            showEmpty(getString(R.string.spirit_browse_worlds_key));
            return;
        }
        final int gen = ++mGeneration;
        final BrowseKind kind = mKind;
        final String query = mInput.getText().toString().trim();
        final String sort = SORTS[mSortIndex];
        final int offset = mOffset;
        final BrowseTarget target = mTarget;
        final CurseWorlds curse = mCurse;
        final String category = mCategory;
        mProgress.setVisibility(View.VISIBLE);
        mMore.setVisibility(View.GONE);
        mEmpty.setVisibility(View.GONE);

        MojoApplication.sExecutorService.execute(() -> {
            List<ModrinthClient.Project> found = null;
            try {
                String mc = effectiveVersion(target);
                if(kind == BrowseKind.WORLDS) {
                    found = curse.search(query, mc, sort, offset);
                } else {
                    List<String> loaders = effectiveLoaders(kind, target);
                    found = ModrinthClient.search(kind.modrinthType, query, mc, loaders, category, sort, offset);
                }
            } catch (IOException | RuntimeException e) {
                found = null;
            }
            final List<ModrinthClient.Project> result = found;
            Tools.runOnUiThread(() -> {
                if(!isAlive() || gen != mGeneration) return;
                mProgress.setVisibility(View.GONE);
                if(result == null) {
                    if(mList.getChildCount() == 0) showEmpty(getString(R.string.spirit_browse_error));
                    else git.artdeell.mojo.utils.SpiritToast.makeText(requireContext(), R.string.spirit_browse_error, Toast.LENGTH_SHORT).show();
                    return;
                }
                for(ModrinthClient.Project p : result) { mShown.add(p); addProjectEntry(p, kind); }
                mOffset += result.size();
                if(mList.getChildCount() == 0) showEmpty(getString(R.string.spirit_browse_no_results));
                mMore.setVisibility(result.size() >= ModrinthClient.PAGE_SIZE ? View.VISIBLE : View.GONE);
            });
        });
    }

    // ---------------------------------------------------------------- filters

    @Nullable
    private String effectiveVersion(@Nullable BrowseTarget target) {
        if(mVersionOverride != null) return "any".equals(mVersionOverride) ? null : mVersionOverride;
        return target != null ? target.mcVersion : null;
    }

    @Nullable
    private List<String> effectiveLoaders(BrowseKind kind, @Nullable BrowseTarget target) {
        if(kind != BrowseKind.MODS) return null;
        if(mLoaderOverride != null) {
            if("any".equals(mLoaderOverride)) return null;
            List<String> one = new ArrayList<>();
            one.add(mLoaderOverride);
            return one;
        }
        return target != null && !target.isVanilla() ? target.loaders : null;
    }

    private static final String[] MOD_CATEGORIES = {"adventure", "decoration", "economy", "equipment", "food",
            "game-mechanics", "library", "magic", "management", "mobs", "optimization", "social", "storage",
            "technology", "transportation", "utility", "worldgen"};
    private static final String[] PACK_CATEGORIES = {"combat", "decoration", "entities", "environment", "gui",
            "items", "realistic", "simplistic", "themed", "tweaks", "utility", "vanilla-like", "16x", "32x", "64x", "128x"};
    private static final String[] SHADER_CATEGORIES = {"cartoon", "fantasy", "realistic", "semi-realistic",
            "vanilla-like", "atmosphere", "bloom", "colored-lighting", "foliage", "pbr", "reflections", "shadows"};
    private static final String[] LOADERS = {"fabric", "forge", "neoforge", "quilt"};

    private String[] categoriesFor(BrowseKind kind) {
        if(kind == BrowseKind.MODS) return MOD_CATEGORIES;
        if(kind == BrowseKind.PACKS) return PACK_CATEGORIES;
        if(kind == BrowseKind.SHADERS) return SHADER_CATEGORIES;
        return new String[0];
    }

    private String describeFilter(@Nullable String value) {
        return value == null ? getString(R.string.spirit_filter_auto) : "any".equals(value) ? getString(R.string.spirit_filter_any) : value;
    }

    private void openServerFilters() {
        final Context c = requireContext();
        final float d = c.getResources().getDisplayMetrics().density;
        final int text = ContextCompat.getColor(c, R.color.spirit_text);
        final int dim = ContextCompat.getColor(c, R.color.spirit_text_dim);
        final git.artdeell.mojo.browse.ModrinthServers.Filters f = mServerFilters;
        final android.widget.LinearLayout box = new android.widget.LinearLayout(c);
        box.setOrientation(android.widget.LinearLayout.VERTICAL);
        box.setPadding((int) (20 * d), (int) (8 * d), (int) (20 * d), (int) (8 * d));

        // Server type: Java / Bedrock / both
        box.addView(filterHeader(c, "Server type", dim));
        final android.widget.RadioGroup type = radioGroup(c, text, new String[]{"Java", "Bedrock", "Both"}, f.type);
        box.addView(type);
        // Account: cracked or premium
        box.addView(filterHeader(c, "Account needed", dim));
        final android.widget.RadioGroup auth = radioGroup(c, text,
                new String[]{"Any", "Cracked (offline mode) allowed", "Premium (Microsoft) only"}, f.auth);
        box.addView(auth);
        final TextView authNote = new TextView(c);
        authNote.setText("Servers tell Modrinth themselves whether they allow offline mode, so a server can be missing the tag.");
        authNote.setTextColor(dim);
        authNote.setTextSize(11);
        box.addView(authNote);

        final android.widget.CheckBox online = new android.widget.CheckBox(c);
        online.setText("Online now only");
        online.setTextColor(text);
        online.setChecked(f.onlineOnly);
        box.addView(online);

        box.addView(filterHeader(c, "Region", dim));
        final android.widget.Spinner region = spinner(c, SERVER_REGIONS, f.region);
        box.addView(region);
        box.addView(filterHeader(c, "Language", dim));
        final android.widget.Spinner language = spinner(c, SERVER_LANGUAGES, f.language);
        box.addView(language);

        final java.util.Map<String, android.widget.CheckBox> tagBoxes = new java.util.LinkedHashMap<>();
        for(String[] t : SERVER_TAGS) {
            if(t.length == 1) { box.addView(filterHeader(c, t[0].substring(1), dim)); continue; }
            android.widget.CheckBox cb = new android.widget.CheckBox(c);
            cb.setText(t[1]);
            cb.setTextColor(text);
            cb.setChecked(f.tags.contains(t[0]));
            tagBoxes.put(t[0], cb);
            box.addView(cb);
        }
        android.widget.ScrollView scroll = new android.widget.ScrollView(c);
        scroll.addView(box);
        new AlertDialog.Builder(c)
                .setTitle(R.string.spirit_browse_filters)
                .setView(scroll)
                .setPositiveButton("Apply", (dlg, w) -> {
                    f.type = checkedIndex(type);
                    f.auth = checkedIndex(auth);
                    f.onlineOnly = online.isChecked();
                    int r = region.getSelectedItemPosition();
                    f.region = r <= 0 ? null : SERVER_REGIONS[r - 1][1];
                    int l = language.getSelectedItemPosition();
                    f.language = l <= 0 ? null : SERVER_LANGUAGES[l - 1][1];
                    f.tags.clear();
                    for(java.util.Map.Entry<String, android.widget.CheckBox> e : tagBoxes.entrySet()) if(e.getValue().isChecked()) f.tags.add(e.getKey());
                    reload();
                })
                .setNeutralButton(R.string.spirit_filter_reset, (dlg, w) -> {
                    f.type = git.artdeell.mojo.browse.ModrinthServers.Filters.JAVA;
                    f.auth = git.artdeell.mojo.browse.ModrinthServers.Filters.AUTH_ANY;
                    f.onlineOnly = false; f.language = null; f.region = null; f.tags.clear();
                    reload();
                })
                .setNegativeButton(android.R.string.cancel, null)
                .show();
    }

    private static TextView filterHeader(Context c, String text, int color) {
        TextView h = new TextView(c);
        h.setText(text);
        h.setTextColor(color);
        h.setTextSize(13);
        h.setTypeface(null, Typeface.BOLD);
        h.setPadding(0, (int) (14 * c.getResources().getDisplayMetrics().density), 0, (int) (4 * c.getResources().getDisplayMetrics().density));
        return h;
    }

    private static android.widget.RadioGroup radioGroup(Context c, int textColor, String[] labels, int checked) {
        android.widget.RadioGroup g = new android.widget.RadioGroup(c);
        for(int i = 0; i < labels.length; i++) {
            android.widget.RadioButton b = new android.widget.RadioButton(c);
            b.setId(View.generateViewId());
            b.setText(labels[i]);
            b.setTextColor(textColor);
            g.addView(b);
            if(i == checked) g.check(b.getId());
        }
        return g;
    }

    private static int checkedIndex(android.widget.RadioGroup g) {
        View chosen = g.findViewById(g.getCheckedRadioButtonId());
        return Math.max(0, g.indexOfChild(chosen));
    }

    private static android.widget.Spinner spinner(Context c, String[][] choices, @Nullable String current) {
        android.widget.Spinner sp = new android.widget.Spinner(c);
        String[] names = new String[choices.length + 1];
        names[0] = c.getString(R.string.spirit_filter_any);
        int selected = 0;
        for(int i = 0; i < choices.length; i++) {
            names[i + 1] = choices[i][0];
            if(choices[i][1].equals(current)) selected = i + 1;
        }
        sp.setAdapter(new android.widget.ArrayAdapter<>(c, android.R.layout.simple_spinner_dropdown_item, names));
        sp.setSelection(selected);
        return sp;
    }

    private void openFilters() {
        if(!isAlive()) return;
        if(mKind == BrowseKind.SERVERS) { openServerFilters(); return; }
        final boolean mods = mKind == BrowseKind.MODS;
        final boolean worlds = mKind == BrowseKind.WORLDS;
        List<String> rows = new ArrayList<>();
        if(mods) rows.add(getString(R.string.spirit_filter_loader, describeFilter(mLoaderOverride)));
        rows.add(getString(R.string.spirit_filter_version, describeFilter(mVersionOverride)));
        if(!worlds) rows.add(getString(R.string.spirit_filter_category, mCategory == null ? getString(R.string.spirit_filter_any) : mCategory));
        rows.add(getString(R.string.spirit_filter_reset));
        new AlertDialog.Builder(requireContext())
                .setTitle(R.string.spirit_browse_filters)
                .setItems(rows.toArray(new String[0]), (d, which) -> {
                    // Map the tapped row back to what it is, rows can be hidden
                    int i = 0;
                    String what = null;
                    if(mods) { if(which == i++) what = "loader"; }
                    if(what == null) { if(which == i++) what = "version"; }
                    if(what == null && !worlds) { if(which == i++) what = "category"; }
                    if(what == null) what = "reset";
                    switch(what) {
                        case "loader": pickLoader(); break;
                        case "version": pickVersion(); break;
                        case "category": pickCategory(); break;
                        default: mLoaderOverride = null; mVersionOverride = null; mCategory = null; reload();
                    }
                })
                .setNegativeButton(android.R.string.cancel, null)
                .show();
    }

    private void pickLoader() {
        final String[] values = new String[LOADERS.length + 2];
        final String[] labels = new String[values.length];
        values[0] = null; labels[0] = getString(R.string.spirit_filter_auto);
        values[1] = "any"; labels[1] = getString(R.string.spirit_filter_any);
        for(int i = 0; i < LOADERS.length; i++) { values[i + 2] = LOADERS[i]; labels[i + 2] = LOADERS[i]; }
        new AlertDialog.Builder(requireContext())
                .setTitle(R.string.spirit_filter_loader_title)
                .setItems(labels, (d, which) -> { mLoaderOverride = values[which]; reload(); })
                .show();
    }

    private void pickVersion() {
        final android.widget.EditText input = new android.widget.EditText(requireContext());
        input.setHint("1.21.1");
        input.setSingleLine();
        if(mVersionOverride != null && !"any".equals(mVersionOverride)) input.setText(mVersionOverride);
        new AlertDialog.Builder(requireContext())
                .setTitle(R.string.spirit_filter_version_title)
                .setMessage(R.string.spirit_filter_version_hint)
                .setView(input)
                .setPositiveButton(android.R.string.ok, (d, w) -> {
                    String t = input.getText().toString().trim();
                    mVersionOverride = t.isEmpty() ? null : t;
                    reload();
                })
                .setNeutralButton(R.string.spirit_filter_any, (d, w) -> { mVersionOverride = "any"; reload(); })
                .setNegativeButton(android.R.string.cancel, null)
                .show();
    }

    private void pickCategory() {
        final String[] cats = categoriesFor(mKind);
        final String[] labels = new String[cats.length + 1];
        labels[0] = getString(R.string.spirit_filter_any);
        System.arraycopy(cats, 0, labels, 1, cats.length);
        new AlertDialog.Builder(requireContext())
                .setTitle(R.string.spirit_filter_category_title)
                .setItems(labels, (d, which) -> { mCategory = which == 0 ? null : cats[which - 1]; reload(); })
                .show();
    }

    private void showEmpty(String text) {
        mEmpty.setText(text);
        mEmpty.setVisibility(View.VISIBLE);
    }

    private void addProjectEntry(ModrinthClient.Project project, BrowseKind kind) {
        View entry = LayoutInflater.from(requireContext()).inflate(R.layout.item_spirit_browse_entry, mList, false);
        ((TextView) entry.findViewById(R.id.spirit_entry_name)).setText(project.title);
        String sub = project.description != null ? project.description : "";
        String meta = project.author != null ? getString(R.string.spirit_browse_by, project.author) : null;
        if(project.downloads > 0) {
            String dl = getString(R.string.spirit_browse_downloads, formatCount(project.downloads));
            meta = meta != null ? meta + " · " + dl : dl;
        }
        if(meta != null) sub = sub.isEmpty() ? meta : meta + "\n" + sub;
        ((TextView) entry.findViewById(R.id.spirit_entry_sub)).setText(sub);

        ImageView icon = entry.findViewById(R.id.spirit_entry_icon);
        if(project.iconUrl != null && !project.iconUrl.isEmpty() && sIcons != null) {
            final ImageReceiver receiver = bitmap -> {
                if(!isAlive()) return;
                icon.setImageDrawable(RoundedBitmapDrawableFactory.create(getResources(), bitmap));
            };
            icon.setTag(receiver); // keep a strong reference while the row lives
            sIcons.getImage(receiver, (kind == BrowseKind.WORLDS ? "cf_" : "mr_") + project.id, project.iconUrl);
        }

        View.OnClickListener open = v -> pickVersion(project, kind);
        entry.setOnClickListener(open);
        entry.findViewById(R.id.spirit_entry_install).setOnClickListener(open);
        mList.addView(entry);
    }

    private static String formatCount(int n) {
        if(n >= 1_000_000) return String.format(java.util.Locale.US, "%.1fM", n / 1_000_000f);
        if(n >= 1_000) return String.format(java.util.Locale.US, "%.1fK", n / 1_000f);
        return String.valueOf(n);
    }

    // ---------------------------------------------------------------- install

    private void pickVersion(ModrinthClient.Project project, BrowseKind kind) {
        BrowseTarget target = mTarget;
        if(target == null) {
            git.artdeell.mojo.utils.SpiritToast.makeText(requireContext(), R.string.spirit_browse_no_instance, Toast.LENGTH_LONG).show();
            return;
        }
        if(kind == BrowseKind.MODS && target.isVanilla()) {
            new AlertDialog.Builder(requireContext())
                    .setTitle(R.string.spirit_browse_vanilla_title)
                    .setMessage(R.string.spirit_browse_vanilla_body)
                    .setPositiveButton(android.R.string.ok, null)
                    .show();
            return;
        }
        if(!ProgressLayout.ensureNoOngoingTasks(requireContext())) return;

        git.artdeell.mojo.utils.SpiritToast.makeText(requireContext(), R.string.spirit_browse_loading_versions, Toast.LENGTH_SHORT).show();
        final CurseWorlds curse = mCurse;
        MojoApplication.sExecutorService.execute(() -> {
            List<ModrinthClient.Version> versions;
            try {
                if(kind == BrowseKind.WORLDS) versions = curse.versions(project.id, target.mcVersion);
                else versions = ModrinthClient.versions(project.id, target.mcVersion,
                        kind == BrowseKind.MODS ? target.loaders : null);
            } catch (IOException | RuntimeException e) {
                versions = null;
            }
            final List<ModrinthClient.Version> result = versions;
            Tools.runOnUiThread(() -> {
                if(!isAlive()) return;
                if(result == null) {
                    git.artdeell.mojo.utils.SpiritToast.makeText(requireContext(), R.string.spirit_browse_error, Toast.LENGTH_LONG).show();
                } else if(result.isEmpty()) {
                    new AlertDialog.Builder(requireContext())
                            .setTitle(project.title)
                            .setMessage(R.string.spirit_browse_no_compatible)
                            .setPositiveButton(android.R.string.ok, null)
                            .show();
                } else {
                    showVersionDialog(project, kind, target, result);
                }
            });
        });
    }

    private void showVersionDialog(ModrinthClient.Project project, BrowseKind kind, BrowseTarget target,
                                   List<ModrinthClient.Version> versions) {
        float density = getResources().getDisplayMetrics().density;
        int pad = (int) (16 * density);

        LinearLayout content = new LinearLayout(requireContext());
        content.setOrientation(LinearLayout.VERTICAL);
        content.setPadding(pad, pad / 2, pad, 0);

        TextView description = new TextView(requireContext());
        String text = project.description != null ? project.description : "";
        description.setText(text + "\n\n" + getString(kind == BrowseKind.WORLDS
                ? R.string.spirit_browse_world_note : R.string.spirit_browse_deps_note));
        description.setTextSize(13);
        content.addView(description);

        String[] labels = new String[versions.size()];
        for(int i = 0; i < labels.length; i++) labels[i] = versions.get(i).label();
        ListView listView = new ListView(requireContext());
        listView.setChoiceMode(ListView.CHOICE_MODE_SINGLE);
        listView.setAdapter(new ArrayAdapter<>(requireContext(), android.R.layout.simple_list_item_single_choice, labels));
        listView.setItemChecked(0, true);
        content.addView(listView, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, (int) (220 * density)));

        new AlertDialog.Builder(requireContext())
                .setTitle(project.title)
                .setView(content)
                .setNegativeButton(android.R.string.cancel, null)
                .setPositiveButton(R.string.spirit_install, (d, w) -> {
                    int selected = listView.getCheckedItemPosition();
                    if(selected < 0) selected = 0;
                    startInstall(kind, target, versions.get(selected));
                })
                .show();
    }

    private void startInstall(BrowseKind kind, BrowseTarget target, ModrinthClient.Version version) {
        if(!ProgressLayout.ensureNoOngoingTasks(requireContext())) return;
        // Claim the task slot right away so a second install cannot start before the download reports progress
        ProgressLayout.setProgress(ProgressLayout.INSTALL_MODPACK, 0, R.string.global_waiting);
        final android.content.Context app = requireContext().getApplicationContext();
        MojoApplication.sExecutorService.execute(() -> {
            String summary;
            try {
                if(kind == BrowseKind.WORLDS) {
                    ModrinthClient.FileInfo file = version.primaryFile();
                    if(file == null) throw new IOException("No file to download");
                    String world = CurseWorlds.installWorld(target, file);
                    summary = app.getString(R.string.spirit_browse_world_added, world);
                } else {
                    BrowseInstaller.Result r = BrowseInstaller.install(target, kind, version);
                    summary = summarize(app, r);
                }
            } catch (IOException | RuntimeException e) {
                ProgressLayout.clearProgress(ProgressLayout.INSTALL_MODPACK);
                Tools.showErrorRemote(app, R.string.spirit_browse_install_failed, e);
                return;
            }
            final String message = summary;
            ContextExecutor.executeActivity(activity -> new AlertDialog.Builder(activity)
                    .setTitle(R.string.spirit_browse_done_title)
                    .setMessage(message)
                    .setPositiveButton(android.R.string.ok, null)
                    .show());
        });
    }

    private static String summarize(android.content.Context c, BrowseInstaller.Result r) {
        StringBuilder sb = new StringBuilder();
        if(!r.unsupported.isEmpty()) {
            sb.append(c.getString(R.string.spirit_boost_unsupported, TextUtils.join(", ", r.unsupported))).append("\n\n");
        }
        if(!r.added.isEmpty()) sb.append(c.getString(R.string.spirit_browse_added, TextUtils.join(", ", r.added)));
        if(!r.alreadyThere.isEmpty()) {
            if(sb.length() > 0) sb.append("\n\n");
            sb.append(c.getString(R.string.spirit_browse_already, TextUtils.join(", ", r.alreadyThere)));
        }
        if(!r.replaced.isEmpty()) {
            if(sb.length() > 0) sb.append("\n\n");
            sb.append(c.getString(R.string.spirit_browse_replaced, TextUtils.join(", ", r.replaced)));
        }
        if(!r.skippedDependencies.isEmpty()) {
            if(sb.length() > 0) sb.append("\n\n");
            sb.append(c.getString(R.string.spirit_browse_skipped_deps, TextUtils.join(", ", r.skippedDependencies)));
        }
        return sb.toString();
    }

    // ---------------------------------------------------------------- installed

    private void showInstalled() {
        final BrowseTarget target = mTarget;
        if(target == null) {
            showEmpty(getString(R.string.spirit_browse_no_instance));
            return;
        }
        final int gen = ++mGeneration;
        final BrowseKind kind = mKind;
        mProgress.setVisibility(View.VISIBLE);
        MojoApplication.sExecutorService.execute(() -> {
            List<BrowseInstaller.Installed> items = BrowseInstaller.listInstalled(target, kind);
            Tools.runOnUiThread(() -> {
                if(!isAlive() || gen != mGeneration) return;
                mProgress.setVisibility(View.GONE);
                if(items.isEmpty()) {
                    showEmpty(getString(R.string.spirit_browse_installed_empty));
                    return;
                }
                for(BrowseInstaller.Installed item : items) addInstalledEntry(item, kind);
            });
        });
    }

    // ---------------------------------------------------------------- servers

    private void searchServers() {
        if(!isAlive()) return;
        final int gen = ++mGeneration;
        final String query = mInput.getText().toString().trim();
        final String index = SERVER_SORTS[mSortIndex % SERVER_SORTS.length];
        final int offset = mOffset;
        final git.artdeell.mojo.browse.ModrinthServers.Filters filters = mServerFilters;
        mProgress.setVisibility(View.VISIBLE);
        mMore.setVisibility(View.GONE);
        mEmpty.setVisibility(View.GONE);
        MojoApplication.sExecutorService.execute(() -> {
            git.artdeell.mojo.browse.ModrinthServers.Page page = null;
            try {
                page = git.artdeell.mojo.browse.ModrinthServers.search(query, index, offset, filters);
            } catch (IOException | RuntimeException e) {
                page = null;
            }
            final git.artdeell.mojo.browse.ModrinthServers.Page result = page;
            Tools.runOnUiThread(() -> {
                if(!isAlive() || gen != mGeneration) return;
                mProgress.setVisibility(View.GONE);
                if(result == null) {
                    if(mList.getChildCount() == 0) showEmpty(getString(R.string.spirit_browse_error));
                    else git.artdeell.mojo.utils.SpiritToast.makeText(requireContext(), R.string.spirit_browse_error, Toast.LENGTH_SHORT).show();
                    return;
                }
                for(git.artdeell.mojo.browse.ModrinthServers.Server s : result.servers) addModrinthServerEntry(s);
                mOffset += result.raw;
                if(mList.getChildCount() == 0) showEmpty(getString(R.string.spirit_browse_no_results));
                mMore.setVisibility(result.raw >= result.limit ? View.VISIBLE : View.GONE);
            });
        });
    }

    private void addModrinthServerEntry(final git.artdeell.mojo.browse.ModrinthServers.Server s) {
        View entry = LayoutInflater.from(requireContext()).inflate(R.layout.item_spirit_browse_entry, mList, false);
        ((TextView) entry.findViewById(R.id.spirit_entry_name)).setText(s.name);
        String status = s.online
                ? getString(R.string.spirit_server_online, s.players, s.max, s.version == null ? "" : s.version)
                : getString(R.string.spirit_server_offline);
        String sub = s.address + " · " + status;
        if(s.bedrock) sub += " · Bedrock";
        else if(s.cracked) sub += " · Cracked OK";
        if(!s.summary.isEmpty()) sub += "\n" + s.summary;
        ((TextView) entry.findViewById(R.id.spirit_entry_sub)).setText(sub);
        ImageView icon = entry.findViewById(R.id.spirit_entry_icon);
        if(s.iconUrl != null && !s.iconUrl.isEmpty() && sIcons != null) {
            final ImageReceiver receiver = bitmap -> {
                if(!isAlive()) return;
                icon.setImageDrawable(RoundedBitmapDrawableFactory.create(getResources(), bitmap));
            };
            icon.setTag(receiver);
            sIcons.getImage(receiver, "mrs_" + s.id, s.iconUrl);
        }
        TextView add = entry.findViewById(R.id.spirit_entry_install);
        add.setText(s.bedrock ? "Copy" : getString(R.string.spirit_server_add_btn));
        View.OnClickListener click = v -> {
            if(s.bedrock) {
                // This launcher plays Minecraft: Java Edition, so a Bedrock address can only be copied
                android.content.ClipboardManager cm = (android.content.ClipboardManager) requireContext().getSystemService(Context.CLIPBOARD_SERVICE);
                if(cm != null) cm.setPrimaryClip(android.content.ClipData.newPlainText("server", s.address));
                git.artdeell.mojo.utils.SpiritToast.makeText(requireContext(), "Address copied. This launcher plays Java Edition only.", Toast.LENGTH_LONG).show();
                return;
            }
            BrowseTarget target = mTarget;
            if(target == null) {
                git.artdeell.mojo.utils.SpiritToast.makeText(requireContext(), R.string.spirit_browse_no_instance, Toast.LENGTH_LONG).show();
                return;
            }
            addServerAsync(target, s.name, s.address);
        };
        add.setOnClickListener(click);
        entry.setOnClickListener(click);
        mList.addView(entry);
    }

    private void showServers() {
        final BrowseTarget target = mTarget;
        mProgress.setVisibility(View.GONE);
        if(target == null) { showEmpty(getString(R.string.spirit_browse_no_instance)); return; }
        mTargetText.setText(getString(R.string.spirit_browse_installed_in, target.instanceName));
        final int gen = mGeneration;
        MojoApplication.sExecutorService.execute(() -> {
            java.util.List<String[]> mine;
            try {
                mine = git.artdeell.mojo.browse.ServersDat.list(target.gameDir);
            } catch (IOException | RuntimeException e) {
                mine = new ArrayList<>();
            }
            final java.util.List<String[]> fMine = mine;
            Tools.runOnUiThread(() -> {
                if(!isAlive() || gen != mGeneration) return;
                addServerHeader(getString(R.string.spirit_server_mine));
                if(fMine.isEmpty()) {
                    TextView none = new TextView(requireContext());
                    none.setText(R.string.spirit_server_empty);
                    none.setTextColor(ContextCompat.getColor(requireContext(), R.color.spirit_text_dim));
                    none.setPadding(0, 0, 0, 16);
                    mList.addView(none);
                }
                for(String[] s : fMine) addServerRow(s[0], s[1], true, target, gen);
                TextView note = new TextView(requireContext());
                note.setText(R.string.spirit_server_online_note);
                note.setTextSize(12);
                note.setTextColor(ContextCompat.getColor(requireContext(), R.color.spirit_text_dim));
                note.setPadding(0, 8, 0, 16);
                mList.addView(note);
            });
        });
    }

    private void addServerHeader(String text) {
        TextView h = new TextView(requireContext());
        h.setText(text);
        h.setTextSize(15);
        h.setTypeface(null, Typeface.BOLD);
        h.setTextColor(ContextCompat.getColor(requireContext(), R.color.spirit_text));
        h.setPadding(0, 12, 0, 10);
        mList.addView(h);
    }

    private void addServerRow(final String name, final String ip, final boolean saved, final BrowseTarget target, final int gen) {
        View entry = LayoutInflater.from(requireContext()).inflate(R.layout.item_spirit_browse_entry, mList, false);
        ((TextView) entry.findViewById(R.id.spirit_entry_name)).setText(name.isEmpty() ? ip : name);
        final TextView sub = entry.findViewById(R.id.spirit_entry_sub);
        sub.setText(ip + "\n" + getString(R.string.spirit_server_checking));
        TextView action = entry.findViewById(R.id.spirit_entry_install);
        TextView delete = entry.findViewById(R.id.spirit_entry_delete);
        if(saved) {
            action.setVisibility(View.GONE);
            delete.setVisibility(View.VISIBLE);
            delete.setOnClickListener(v -> new AlertDialog.Builder(requireContext())
                    .setTitle(name.isEmpty() ? ip : name)
                    .setMessage(R.string.spirit_server_delete_confirm)
                    .setNegativeButton(android.R.string.cancel, null)
                    .setPositiveButton(R.string.spirit_browse_remove, (d, w) -> MojoApplication.sExecutorService.execute(() -> {
                        try {
                            git.artdeell.mojo.browse.ServersDat.remove(target.gameDir, ip);
                        } catch (IOException | RuntimeException e) {
                            Tools.showErrorRemote(e);
                        }
                        Tools.runOnUiThread(this::reload);
                    }))
                    .show());
        } else {
            action.setText(R.string.spirit_install);
            action.setOnClickListener(v -> addServerAsync(target, name, ip));
        }
        mList.addView(entry);
        MojoApplication.sExecutorService.execute(() -> {
            final git.artdeell.mojo.browse.ServerStatus st = git.artdeell.mojo.browse.ServerStatus.fetch(ip);
            Tools.runOnUiThread(() -> {
                if(!isAlive() || gen != mGeneration) return;
                String line = !st.known ? getString(R.string.spirit_server_unknown)
                        : st.online ? getString(R.string.spirit_server_online, st.players, st.max, st.version)
                        : getString(R.string.spirit_server_offline);
                sub.setText(ip + "\n" + line);
            });
        });
    }

    private void addServerAsync(final BrowseTarget target, final String label, final String address) {
        MojoApplication.sExecutorService.execute(() -> {
            int message;
            String detail = null;
            try {
                message = git.artdeell.mojo.browse.ServersDat.add(target.gameDir, label, address)
                        ? R.string.spirit_server_added : R.string.spirit_server_exists;
            } catch (IOException | RuntimeException e) {
                message = R.string.spirit_server_failed;
                detail = String.valueOf(e.getMessage());
            }
            final int m = message;
            final String det = detail;
            Tools.runOnUiThread(() -> {
                if(!isAlive()) return;
                String text = det != null ? getString(m, det) : getString(m);
                git.artdeell.mojo.utils.SpiritToast.makeText(requireContext(), text, Toast.LENGTH_LONG).show();
                if(mKind == BrowseKind.SERVERS) reload();
            });
        });
    }

    private void showAddServer() {
        final BrowseTarget target = mTarget;
        if(target == null) {
            git.artdeell.mojo.utils.SpiritToast.makeText(requireContext(), R.string.spirit_browse_no_instance, Toast.LENGTH_LONG).show();
            return;
        }
        android.widget.LinearLayout box = new android.widget.LinearLayout(requireContext());
        box.setOrientation(android.widget.LinearLayout.VERTICAL);
        int pad = (int) (20 * getResources().getDisplayMetrics().density);
        box.setPadding(pad, pad / 2, pad, 0);
        final android.widget.EditText name = new android.widget.EditText(requireContext());
        name.setHint(R.string.spirit_server_name_hint);
        name.setSingleLine(true);
        final android.widget.EditText ip = new android.widget.EditText(requireContext());
        ip.setHint(R.string.spirit_server_ip_hint);
        ip.setSingleLine(true);
        ip.setInputType(android.text.InputType.TYPE_CLASS_TEXT | android.text.InputType.TYPE_TEXT_VARIATION_URI);
        // No password-manager popup ("Save sign-in info?") for these fields
        androidx.core.view.ViewCompat.setImportantForAutofill(box, View.IMPORTANT_FOR_AUTOFILL_NO_EXCLUDE_DESCENDANTS);
        androidx.core.view.ViewCompat.setImportantForAutofill(name, View.IMPORTANT_FOR_AUTOFILL_NO);
        androidx.core.view.ViewCompat.setImportantForAutofill(ip, View.IMPORTANT_FOR_AUTOFILL_NO);
        box.addView(name);
        box.addView(ip);
        new AlertDialog.Builder(requireContext())
                .setTitle(R.string.spirit_server_add_title)
                .setView(box)
                .setNegativeButton(android.R.string.cancel, null)
                .setPositiveButton(android.R.string.ok, (d, w) -> {
                    final String address = ip.getText().toString().trim();
                    final String label = name.getText().toString().trim().isEmpty() ? address : name.getText().toString().trim();
                    if(address.isEmpty()) return;
                    addServerAsync(target, label, address);
                })
                .show();
    }

    private void addModRow(BrowseInstaller.Installed item) {
        View row = LayoutInflater.from(requireContext()).inflate(R.layout.item_spirit_mod_row, mList, false);
        String name = item.displayName == null ? "" : item.displayName;
        ((TextView) row.findViewById(R.id.spirit_mod_letter)).setText(name.isEmpty() ? "?" : name.substring(0, 1).toUpperCase(java.util.Locale.ROOT));
        ((TextView) row.findViewById(R.id.spirit_mod_name)).setText(name);
        ((TextView) row.findViewById(R.id.spirit_mod_sub)).setText(item.file.getName());
        final android.widget.ImageView iconView = row.findViewById(R.id.spirit_mod_icon);
        final int sizePx = (int) (46 * getResources().getDisplayMetrics().density);
        MojoApplication.sExecutorService.execute(() -> {
            final android.graphics.Bitmap bmp = git.artdeell.mojo.browse.JarIcon.load(item.file, sizePx);
            if(bmp == null) return;
            Tools.runOnUiThread(() -> {
                iconView.setImageBitmap(bmp);
                iconView.setVisibility(View.VISIBLE);
            });
        });
        androidx.appcompat.widget.SwitchCompat sw = row.findViewById(R.id.spirit_mod_switch);
        sw.setChecked(item.enabled);
        sw.setOnCheckedChangeListener((b, checked) -> {
            if(checked == item.enabled) return;
            if(!BrowseInstaller.setEnabled(item, checked)) {
                git.artdeell.mojo.utils.SpiritToast.makeText(requireContext(), R.string.spirit_browse_error, Toast.LENGTH_SHORT).show();
            }
            reload();
        });
        row.findViewById(R.id.spirit_mod_info).setOnClickListener(v -> {
            long size = item.file.length();
            String sizeText = size >= 1048576L ? String.format(java.util.Locale.US, "%.1f MB", size / 1048576f) : Math.max(1, size / 1024) + " KB";
            new AlertDialog.Builder(requireContext())
                    .setTitle(name)
                    .setMessage(item.file.getName() + "\n" + sizeText + "\n"
                            + getString(item.enabled ? R.string.spirit_browse_enabled : R.string.spirit_browse_disabled))
                    .setPositiveButton(android.R.string.ok, null)
                    .show();
        });
        row.findViewById(R.id.spirit_mod_delete).setOnClickListener(v -> confirmRemove(item));
        mList.addView(row);
    }

    private void addInstalledEntry(BrowseInstaller.Installed item, BrowseKind kind) {
        if(kind == BrowseKind.MODS) { addModRow(item); return; }
        View entry = LayoutInflater.from(requireContext()).inflate(R.layout.item_spirit_browse_entry, mList, false);
        ((TextView) entry.findViewById(R.id.spirit_entry_name)).setText(item.displayName);
        TextView sub = entry.findViewById(R.id.spirit_entry_sub);
        TextView action = entry.findViewById(R.id.spirit_entry_install);
        TextView delete = entry.findViewById(R.id.spirit_entry_delete);
        if(kind == BrowseKind.MODS) {
            delete.setVisibility(View.VISIBLE);
            delete.setOnClickListener(v -> confirmRemove(item));
            sub.setText(item.enabled ? R.string.spirit_browse_enabled : R.string.spirit_browse_disabled);
            action.setText(item.enabled ? R.string.spirit_browse_disable : R.string.spirit_browse_enable);
            action.setOnClickListener(v -> {
                if(!BrowseInstaller.setEnabled(item, !item.enabled)) {
                    git.artdeell.mojo.utils.SpiritToast.makeText(requireContext(), R.string.spirit_browse_error, Toast.LENGTH_SHORT).show();
                }
                reload();
            });
        } else {
            sub.setText(kind.folder);
            action.setText(R.string.spirit_browse_remove);
            action.setOnClickListener(v -> confirmRemove(item));
        }
        entry.setOnClickListener(v -> confirmRemove(item));
        mList.addView(entry);
    }

    private void confirmRemove(BrowseInstaller.Installed item) {
        new AlertDialog.Builder(requireContext())
                .setTitle(item.displayName)
                .setMessage(R.string.spirit_browse_confirm_remove)
                .setNegativeButton(android.R.string.cancel, null)
                .setPositiveButton(R.string.spirit_browse_remove, (d, w) ->
                        MojoApplication.sExecutorService.execute(() -> {
                            try {
                                BrowseInstaller.remove(item);
                            } catch (IOException e) {
                                Tools.showErrorRemote(e);
                            }
                            Tools.runOnUiThread(this::reload);
                        }))
                .show();
    }

    /** Turns every mod of the selected instance on or off (a mod is switched by renaming its jar). */
    private void setAllMods(boolean enable) {
        final BrowseTarget target = mTarget;
        if(target == null) return;
        MojoApplication.sExecutorService.execute(() -> {
            int failed = 0;
            for(BrowseInstaller.Installed item : BrowseInstaller.listInstalled(target, BrowseKind.MODS)) {
                if(item.enabled != enable && !BrowseInstaller.setEnabled(item, enable)) failed++;
            }
            final int fFailed = failed;
            Tools.runOnUiThread(() -> {
                if(!isAlive()) return;
                if(fFailed > 0) git.artdeell.mojo.utils.SpiritToast.makeText(requireContext(), R.string.spirit_browse_error, Toast.LENGTH_SHORT).show();
                reload();
            });
        });
    }

    private void updateAllMods() {
        final BrowseTarget target = mTarget;
        if(target == null) return;
        if(!ProgressLayout.ensureNoOngoingTasks(requireContext())) return;
        ProgressLayout.setProgress(ProgressLayout.INSTALL_MODPACK, 0, R.string.global_waiting);
        final android.content.Context app = requireContext().getApplicationContext();
        MojoApplication.sExecutorService.execute(() -> {
            List<String> updated;
            try {
                updated = BrowseInstaller.updateAllMods(target);
            } catch (IOException | RuntimeException e) {
                ProgressLayout.clearProgress(ProgressLayout.INSTALL_MODPACK);
                Tools.showErrorRemote(app, R.string.spirit_browse_install_failed, e);
                return;
            }
            final String message = updated.isEmpty()
                    ? app.getString(R.string.spirit_browse_all_up_to_date)
                    : app.getString(R.string.spirit_browse_updated, TextUtils.join(", ", updated));
            ContextExecutor.executeActivity(activity -> new AlertDialog.Builder(activity)
                    .setTitle(R.string.spirit_browse_update_all)
                    .setMessage(message)
                    .setPositiveButton(android.R.string.ok, null)
                    .show());
            Tools.runOnUiThread(() -> { if(isAlive() && mInstalledMode) reload(); });
        });
    }

    // ---------------------------------------------------------------- performance boost

    private void askBoost() {
        final BrowseTarget target = mTarget;
        if(target == null) { showEmpty(getString(R.string.spirit_browse_no_instance)); return; }
        if(target.isVanilla()) {
            new AlertDialog.Builder(requireContext()).setTitle(R.string.spirit_boost_title)
                    .setMessage(R.string.spirit_boost_need_loader).setPositiveButton(android.R.string.ok, null).show();
            return;
        }
        String[] items = {getString(R.string.spirit_boost_safe), getString(R.string.spirit_boost_max)};
        new AlertDialog.Builder(requireContext())
                .setTitle(R.string.spirit_boost_title)
                .setMessage(R.string.spirit_boost_info)
                .setItems(items, (d, which) -> {
                    if(which == 0) startBoost(target, BrowseInstaller.BOOST_SAFE);
                    else if(target.versionId != null && target.versionId.toLowerCase(java.util.Locale.ROOT).contains("optifine")) {
                        new AlertDialog.Builder(requireContext()).setTitle(R.string.spirit_boost_title)
                                .setMessage(R.string.spirit_boost_optifine).setPositiveButton(android.R.string.ok, null).show();
                    } else if("opengles2".equals(git.artdeell.mojo.prefs.LauncherPreferences.PREF_RENDERER)) {
                        new AlertDialog.Builder(requireContext()).setTitle(R.string.spirit_boost_title)
                                .setMessage(R.string.spirit_boost_need_renderer).setPositiveButton(android.R.string.ok, null).show();
                    } else startBoost(target, BrowseInstaller.BOOST_MAX);
                })
                .setNegativeButton(android.R.string.cancel, null)
                .show();
    }

    private void startBoost(final BrowseTarget target, final String[] slugs) {
        if(!ProgressLayout.ensureNoOngoingTasks(requireContext())) return;
        ProgressLayout.setProgress(ProgressLayout.INSTALL_MODPACK, 0, R.string.global_waiting);
        final android.content.Context app = requireContext().getApplicationContext();
        MojoApplication.sExecutorService.execute(() -> {
            String summary;
            try {
                summary = summarize(app, BrowseInstaller.installBoost(target, slugs));
            } catch (IOException | RuntimeException e) {
                ProgressLayout.clearProgress(ProgressLayout.INSTALL_MODPACK);
                Tools.showErrorRemote(app, R.string.spirit_browse_install_failed, e);
                return;
            }
            final String message = summary;
            ContextExecutor.executeActivity(activity -> new AlertDialog.Builder(activity)
                    .setTitle(R.string.spirit_boost_title)
                    .setMessage(message)
                    .setPositiveButton(android.R.string.ok, null)
                    .show());
            Tools.runOnUiThread(() -> { if(isAlive() && mInstalledMode) reload(); });
        });
    }
}
