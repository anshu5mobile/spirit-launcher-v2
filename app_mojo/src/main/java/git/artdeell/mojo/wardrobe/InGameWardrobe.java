package git.artdeell.mojo.wardrobe;

import android.app.Activity;
import android.graphics.Bitmap;
import android.text.InputType;
import android.widget.EditText;
import android.widget.Toast;

import androidx.annotation.Nullable;
import androidx.appcompat.app.AlertDialog;

import git.artdeell.mojo.MojoApplication;
import git.artdeell.mojo.R;
import git.artdeell.mojo.Tools;
import git.artdeell.mojo.authenticator.AuthType;
import git.artdeell.mojo.authenticator.accounts.Account;
import git.artdeell.mojo.authenticator.accounts.Accounts;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.List;

/**
 * The Wardrobe inside the game (gear button, below "Custom controls"): change skin and cape without leaving the world.
 * Library skins and capes need no internet; a username or a link does. The new picture is saved for the account and
 * handed to the running game through the built-in helper mod (see {@link #reload}), so F3+T is not needed.
 */
public final class InGameWardrobe {
    private InGameWardrobe() {}

    /** The helper mod watches this file; the launcher writes it from the other process */
    public static File flagFile() {
        return new File(Tools.DIR_DATA, "spirit_skins/reload.flag");
    }

    public static void show(final Activity activity, @Nullable Account launched) {
        // The game runs as the account it was started with
        final Account account = launched != null ? launched : Accounts.getCurrent();
        if(account == null || account.authType != AuthType.LOCAL) {
            new AlertDialog.Builder(activity)
                    .setTitle(R.string.spirit_wardrobe_title)
                    .setMessage(activity.getString(R.string.spirit_ingame_skin_online, account == null ? "?" : account.username))
                    .setPositiveButton(android.R.string.ok, null)
                    .show();
            return;
        }
        String[] items = {
                activity.getString(R.string.spirit_wardrobe_skin_library),
                activity.getString(R.string.spirit_wardrobe_cape_library),
                activity.getString(R.string.spirit_skin_username),
                activity.getString(R.string.spirit_skin_url),
        };
        new AlertDialog.Builder(activity)
                .setTitle(R.string.spirit_wardrobe_title)
                .setItems(items, (d, which) -> {
                    if(which == 0) pickSkin(activity, account);
                    else if(which == 1) pickCape(activity, account);
                    else if(which == 2) ask(activity, R.string.spirit_skin_username, R.string.spirit_skin_username_hint,
                            InputType.TYPE_CLASS_TEXT, text -> fetch(activity, account, text, true));
                    else ask(activity, R.string.spirit_skin_url, R.string.spirit_skin_url_hint,
                            InputType.TYPE_TEXT_VARIATION_URI, text -> fetch(activity, account, text, false));
                })
                .setNegativeButton(android.R.string.cancel, null)
                .show();
    }

    private interface Text { void got(String text); }

    private static void ask(Activity activity, int title, int hint, int type, Text callback) {
        final EditText input = new EditText(activity);
        input.setSingleLine(true);
        input.setInputType(type);
        input.setHint(hint);
        new AlertDialog.Builder(activity)
                .setTitle(title)
                .setView(input)
                .setPositiveButton(android.R.string.ok, (d, w) -> {
                    String text = input.getText().toString().trim();
                    if(!text.isEmpty()) callback.got(text);
                })
                .setNegativeButton(android.R.string.cancel, null)
                .show();
    }

    // ---------------------------------------------------------------- skins

    private static void pickSkin(final Activity activity, final Account account) {
        MojoApplication.sExecutorService.execute(() -> {
            SkinStore.seedBuiltins(activity.getApplicationContext());
            final List<SkinStore.Entry> entries = SkinStore.list();
            Tools.runOnUiThread(() -> {
                if(activity.isFinishing()) return;
                String[] names = new String[entries.size()];
                for(int i = 0; i < names.length; i++) {
                    SkinStore.Entry e = entries.get(i);
                    names[i] = (e.fav ? "★ " : "") + e.name + (e.slim ? "  (slim)" : "");
                }
                new AlertDialog.Builder(activity)
                        .setTitle(R.string.spirit_wardrobe_skin_library)
                        .setItems(names, (d, which) -> {
                            final SkinStore.Entry e = entries.get(which);
                            MojoApplication.sExecutorService.execute(() -> {
                                Bitmap b = SkinStore.load(e);
                                if(b == null) { say(activity, activity.getString(R.string.spirit_skin_apply_failed, "file missing")); return; }
                                wearSkin(activity, account, b, e.name, e.url, e.slim);
                            });
                        })
                        .setNegativeButton(android.R.string.cancel, null)
                        .show();
            });
        });
    }

    private static void fetch(final Activity activity, final Account account, final String text, final boolean username) {
        say(activity, activity.getString(R.string.spirit_wardrobe_loading));
        MojoApplication.sExecutorService.execute(() -> {
            try {
                SkinNet.Skin skin = username ? SkinNet.fetchByUsername(text) : SkinNet.fetchByUrl(text);
                String name = skin.name != null && !skin.name.isEmpty() ? skin.name : null;
                try { SkinStore.add(name, skin.bitmap, skin.url, skin.slim); } catch (IOException ignored) {}
                wearSkin(activity, account, skin.bitmap, name != null ? name : "skin", skin.url, skin.slim);
            } catch (IOException | RuntimeException e) {
                say(activity, activity.getString(R.string.spirit_wardrobe_net_failed, String.valueOf(e.getMessage())));
            }
        });
    }

    private static void wearSkin(Activity activity, Account account, Bitmap bitmap, String name, @Nullable String url, boolean slim) {
        try {
            SkinStore.saveActive(account, bitmap, name, url, slim);
            account.updateFaceFromSkin(bitmap);
        } catch (IOException | RuntimeException e) {
            say(activity, activity.getString(R.string.spirit_skin_apply_failed, String.valueOf(e.getMessage())));
            return;
        }
        String result = reload(SkinStore.activeFile(account).getAbsolutePath(), "keep");
        say(activity, describe(activity, name, result, slim));
    }

    // ---------------------------------------------------------------- capes

    private static void pickCape(final Activity activity, final Account account) {
        MojoApplication.sExecutorService.execute(() -> {
            SkinStore.importWornCape(account);
            final List<SkinStore.Entry> capes = SkinStore.listCapes();
            final String worn = SkinStore.wornCapeId(account);
            Tools.runOnUiThread(() -> {
                if(activity.isFinishing()) return;
                List<String> names = new ArrayList<>();
                names.add(activity.getString(R.string.spirit_cape_none));
                for(SkinStore.Entry e : capes) names.add((e.id.equals(worn) ? "✓ " : "") + (e.fav ? "★ " : "") + e.name);
                new AlertDialog.Builder(activity)
                        .setTitle(R.string.spirit_wardrobe_cape_library)
                        .setItems(names.toArray(new String[0]), (d, which) -> MojoApplication.sExecutorService.execute(() -> {
                            try {
                                String name;
                                String capePath;
                                if(which == 0) {
                                    SkinStore.clearCape(account);
                                    name = activity.getString(R.string.spirit_cape_none);
                                    capePath = "none";
                                } else {
                                    SkinStore.Entry e = capes.get(which - 1);
                                    SkinStore.wearCape(account, e);
                                    name = e.name;
                                    capePath = SkinStore.capeFile(account).getAbsolutePath();
                                }
                                String result = reload("", capePath);
                                say(activity, describe(activity, name, result, false));
                            } catch (IOException | RuntimeException e) {
                                say(activity, activity.getString(R.string.spirit_cape_failed, String.valueOf(e.getMessage())));
                            }
                        }))
                        .setNegativeButton(android.R.string.cancel, null)
                        .show();
            });
        });
    }

    // ---------------------------------------------------------------- hand over to the running game

    /**
     * Writes the flag file the helper mod watches and waits a few seconds for its answer.
     * Returns "ok ..." when the game took the new picture, "error ..." when it tried and could not, or null when
     * nobody answered (an instance that is not Fabric has no helper).
     */
    @Nullable
    private static String reload(String skinPath, String capePath) {
        // Only Fabric instances carry the helper mod. Without it nobody would answer, and the player would wait
        // four seconds for nothing before being told to rejoin.
        git.artdeell.mojo.instances.Instance running = git.artdeell.mojo.instances.Instances.loadSelectedInstance();
        String vid = running == null ? null : running.versionId;
        if(vid == null || !vid.toLowerCase(java.util.Locale.ROOT).contains("fabric")) return null;
        File flag = flagFile();
        File ack = new File(flag.getPath() + ".ack");
        try {
            File dir = flag.getParentFile();
            if(dir != null) dir.mkdirs();
            ack.delete();
            String id = String.valueOf(System.nanoTime());
            String body = "id=" + id + "\nskin=" + skinPath + "\ncape=" + capePath + "\n";
            Files.write(flag.toPath(), body.getBytes(StandardCharsets.UTF_8));
            for(int i = 0; i < 40; i++) {
                Thread.sleep(100);
                if(ack.isFile()) {
                    String text = new String(Files.readAllBytes(ack.toPath()), StandardCharsets.UTF_8);
                    int nl = text.indexOf('\n');
                    if(nl >= 0 && text.substring(0, nl).equals(id)) return text.substring(nl + 1).trim();
                }
            }
        } catch (IOException | InterruptedException ignored) {}
        return null;
    }

    private static String describe(Activity activity, String name, @Nullable String result, boolean slim) {
        if(result != null && result.startsWith("ok")) {
            String s = activity.getString(R.string.spirit_wardrobe_done, name);
            if(result.contains("rejoin")) s += "\n" + activity.getString(R.string.spirit_wardrobe_cape_rejoin);
            else if(slim) s += "\n" + activity.getString(R.string.spirit_wardrobe_slim_note);
            return s;
        }
        return activity.getString(R.string.spirit_wardrobe_saved_rejoin, name);
    }

    private static void say(final Activity activity, final String message) {
        Tools.runOnUiThread(() -> git.artdeell.mojo.utils.SpiritToast.makeText(activity, message, Toast.LENGTH_LONG).show());
    }
}
