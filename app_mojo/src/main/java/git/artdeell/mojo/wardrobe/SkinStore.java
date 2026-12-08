package git.artdeell.mojo.wardrobe;

import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Color;

import androidx.annotation.Keep;
import androidx.annotation.Nullable;

import com.google.gson.reflect.TypeToken;

import git.artdeell.mojo.Tools;
import git.artdeell.mojo.authenticator.accounts.Account;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStreamWriter;
import java.io.Writer;
import java.lang.reflect.Type;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * Skin library plus "the skin currently worn" per account, kept in the launcher's private folder.
 * Everything here touches the disk, so call it off the main thread.
 */
public final class SkinStore {
    private static final Object LOCK = new Object();
    private static final Type ENTRY_LIST = new TypeToken<List<Entry>>() {}.getType();

    private SkinStore() {}

    /** One skin saved in the library */
    @Keep
    public static final class Entry {
        public String id;
        public String name;
        /** Where it came from when that is a public link (needed by Auto Skin), else null */
        @Nullable public String url;
        public boolean slim;
        public long added;
        public boolean fav;
        public boolean builtin;
    }

    /** One skin that was worn before */
    @Keep
    public static final class HistoryEntry {
        public String id;
        public String name;
        @Nullable public String url;
        public boolean slim;
        public long time;
    }

    @Keep
    private static final class ActiveMeta {
        String name;
        String url;
        boolean slim;
    }

    /** The skin an account wears right now, as far as the launcher knows */
    public static final class Active {
        public Bitmap bitmap;
        @Nullable public String name;
        @Nullable public String url;
        public boolean slim;
    }

    // ---------------------------------------------------------------- paths

    private static File root() {
        File dir = new File(Tools.DIR_DATA, "spirit_skins");
        //noinspection ResultOfMethodCallIgnored
        dir.mkdirs();
        return dir;
    }

    private static File activeDir() {
        File dir = new File(root(), "active");
        //noinspection ResultOfMethodCallIgnored
        dir.mkdirs();
        return dir;
    }

    private static File indexFile() {
        return new File(root(), "index.json");
    }

    private static File pngFor(String id) {
        return new File(root(), id + ".png");
    }

    /** File-name safe key of an account */
    public static String accountKey(Account account) {
        String id = account.isLocal() ? account.username : account.profileId;
        return (account.authType.name() + "_" + id).replaceAll("[^A-Za-z0-9_-]", "_");
    }

    // ---------------------------------------------------------------- library

    public static List<Entry> list() {
        synchronized (LOCK) {
            File index = indexFile();
            if(!index.isFile()) return new ArrayList<>();
            try {
                List<Entry> entries = Tools.GLOBAL_GSON.fromJson(readText(index), ENTRY_LIST);
                if(entries == null) return new ArrayList<>();
                // Drop entries whose picture is gone
                List<Entry> valid = new ArrayList<>(entries.size());
                for(Entry e : entries) {
                    if(e != null && e.id != null && pngFor(e.id).isFile()) valid.add(e);
                }
                java.util.Collections.sort(valid, (a, b) -> a.fav == b.fav ? 0 : (a.fav ? -1 : 1));
                return valid;
            } catch (Exception e) {
                return new ArrayList<>();
            }
        }
    }

    public static Entry add(String name, Bitmap skin, @Nullable String url, boolean slim) throws IOException {
        synchronized (LOCK) {
            Entry entry = new Entry();
            entry.id = UUID.randomUUID().toString();
            entry.name = name;
            entry.url = url;
            entry.slim = slim;
            entry.added = System.currentTimeMillis();
            writePng(pngFor(entry.id), skin);
            List<Entry> entries = list();
            entries.add(0, entry);
            writeIndex(entries);
            return entry;
        }
    }

    public static void remove(String id) throws IOException {
        synchronized (LOCK) {
            for(Entry e : list()) {
                if(e.id.equals(id) && e.builtin) throw new IOException("Built-in skins cannot be deleted.");
            }
            List<Entry> entries = list();
            List<Entry> kept = new ArrayList<>(entries.size());
            for(Entry e : entries) if(!e.id.equals(id)) kept.add(e);
            writeIndex(kept);
            //noinspection ResultOfMethodCallIgnored
            pngFor(id).delete();
        }
    }

    public static void setFavorite(String id, boolean fav) throws IOException {
        synchronized (LOCK) {
            List<Entry> entries = list();
            for(Entry e : entries) if(e.id.equals(id)) e.fav = fav;
            writeIndex(entries);
        }
    }

    /** Copies the two skins that ship with the launcher into the library, once */
    public static void seedBuiltins(android.content.Context context) {
        synchronized (LOCK) {
            try {
                List<Entry> entries = list();
                String[][] items = {
                        {"builtin_owner", "owner.png", "SPIRITY_PLAYZZ (Owner)"},
                        {"builtin_dev", "developer.png", "ItsAnshuXD (Developer)"}
                };
                boolean changed = false;
                for(String[] item : items) {
                    boolean has = false;
                    for(Entry e : entries) if(item[0].equals(e.id)) has = true;
                    if(has) continue;
                    Bitmap bmp;
                    try(InputStream in = context.getAssets().open("spirit_skins/" + item[1])) {
                        bmp = BitmapFactory.decodeStream(in);
                    }
                    if(bmp == null) continue;
                    bmp = normalize(bmp);
                    writePng(pngFor(item[0]), bmp);
                    Entry entry = new Entry();
                    entry.id = item[0];
                    entry.name = item[2];
                    entry.slim = detectSlim(bmp);
                    entry.added = System.currentTimeMillis();
                    entry.builtin = true;
                    entries.add(entry);
                    changed = true;
                }
                if(changed) writeIndex(entries);
            } catch (IOException | RuntimeException ignored) {
                // The library still works without the built-in skins
            }
        }
    }

    // ---------------------------------------------------------------- history

    private static File historyDir() {
        File dir = new File(root(), "history");
        //noinspection ResultOfMethodCallIgnored
        dir.mkdirs();
        return dir;
    }

    private static final Type HISTORY_LIST = new TypeToken<List<HistoryEntry>>() {}.getType();

    public static List<HistoryEntry> history() {
        synchronized (LOCK) {
            File index = new File(historyDir(), "index.json");
            if(!index.isFile()) return new ArrayList<>();
            try {
                List<HistoryEntry> list = Tools.GLOBAL_GSON.fromJson(readText(index), HISTORY_LIST);
                return list == null ? new ArrayList<>() : list;
            } catch (Exception e) {
                return new ArrayList<>();
            }
        }
    }

    public static void addHistory(Bitmap skin, @Nullable String name, @Nullable String url, boolean slim) {
        synchronized (LOCK) {
            try {
                HistoryEntry h = new HistoryEntry();
                h.id = UUID.randomUUID().toString();
                h.name = name;
                h.url = url;
                h.slim = slim;
                h.time = System.currentTimeMillis();
                writePng(new File(historyDir(), h.id + ".png"), skin);
                List<HistoryEntry> list = history();
                list.add(0, h);
                while(list.size() > 20) {
                    HistoryEntry old = list.remove(list.size() - 1);
                    //noinspection ResultOfMethodCallIgnored
                    new File(historyDir(), old.id + ".png").delete();
                }
                try(Writer writer = new OutputStreamWriter(new FileOutputStream(new File(historyDir(), "index.json")), StandardCharsets.UTF_8)) {
                    writer.write(Tools.GLOBAL_GSON.toJson(list, HISTORY_LIST));
                }
            } catch (IOException | RuntimeException ignored) {
                // History is a convenience only
            }
        }
    }

    @Nullable
    public static Bitmap loadHistory(HistoryEntry h) {
        return BitmapFactory.decodeFile(new File(historyDir(), h.id + ".png").getAbsolutePath());
    }

    @Nullable
    public static Bitmap load(Entry entry) {
        return BitmapFactory.decodeFile(pngFor(entry.id).getAbsolutePath());
    }

    private static void writeIndex(List<Entry> entries) throws IOException {
        try(Writer writer = new OutputStreamWriter(new FileOutputStream(indexFile()), StandardCharsets.UTF_8)) {
            writer.write(Tools.GLOBAL_GSON.toJson(entries, ENTRY_LIST));
        }
    }

    // ---------------------------------------------------------------- worn skin

    /** The skin picture of the account (may not exist) */
    public static File activeFile(Account account) {
        return new File(activeDir(), accountKey(account) + ".png");
    }

    /** The cape picture of the account (may not exist) */
    public static File capeFile(Account account) {
        return new File(activeDir(), accountKey(account) + ".cape.png");
    }

    /** Saves a cape for an offline account. A cape is 64x32 (or a bigger picture with the same shape), or the 22x17 classic size. */
    public static void saveCape(Account account, byte[] png) throws IOException {
        Bitmap b = BitmapFactory.decodeByteArray(png, 0, png.length);
        if(b == null) throw new IOException("not a picture");
        boolean ok = (b.getWidth() == 22 && b.getHeight() == 17) || (b.getWidth() >= 64 && b.getWidth() == b.getHeight() * 2 && b.getWidth() % 64 == 0);
        if(!ok) throw new IOException("A cape must be 64x32 (or 22x17)");
        synchronized (LOCK) {
            writePng(capeFile(account), b);
        }
    }

    public static void clearCape(Account account) {
        synchronized (LOCK) {
            //noinspection ResultOfMethodCallIgnored
            capeFile(account).delete();
        }
    }

    public static void saveActive(Account account, Bitmap skin, @Nullable String name, @Nullable String url, boolean slim) throws IOException {
        synchronized (LOCK) {
            String key = accountKey(account);
            writePng(new File(activeDir(), key + ".png"), skin);
            ActiveMeta meta = new ActiveMeta();
            meta.name = name;
            meta.url = url;
            meta.slim = slim;
            try(Writer writer = new OutputStreamWriter(new FileOutputStream(new File(activeDir(), key + ".json")), StandardCharsets.UTF_8)) {
                writer.write(Tools.GLOBAL_GSON.toJson(meta));
            }
        }
    }

    @Nullable
    public static Active loadActive(Account account) {
        synchronized (LOCK) {
            String key = accountKey(account);
            File png = new File(activeDir(), key + ".png");
            if(!png.isFile()) return null;
            Bitmap bitmap = BitmapFactory.decodeFile(png.getAbsolutePath());
            if(bitmap == null) return null;
            Active active = new Active();
            active.bitmap = bitmap;
            File json = new File(activeDir(), key + ".json");
            if(json.isFile()) {
                try {
                    ActiveMeta meta = Tools.GLOBAL_GSON.fromJson(readText(json), ActiveMeta.class);
                    if(meta != null) {
                        active.name = meta.name;
                        active.url = meta.url;
                        active.slim = meta.slim;
                    }
                } catch (Exception ignored) {
                    active.slim = detectSlim(bitmap);
                }
            } else {
                active.slim = detectSlim(bitmap);
            }
            return active;
        }
    }

    // ---------------------------------------------------------------- image rules

    /**
     * Checks that a picture is a skin (64x64 or the old 64x32) and returns it as a 64x64 ARGB bitmap.
     * @throws IOException with a message meant for the user when it is not a valid skin
     */
    public static Bitmap normalize(@Nullable Bitmap source) throws IOException {
        if(source == null) throw new IOException("This file is not a picture.");
        int w = source.getWidth(), h = source.getHeight();
        boolean modern = w == 64 && h == 64;
        boolean legacy = w == 64 && h == 32;
        if(!modern && !legacy) {
            throw new IOException("A skin must be 64x64 or 64x32 pixels, this one is " + w + "x" + h + ".");
        }
        Bitmap out = Bitmap.createBitmap(64, 64, Bitmap.Config.ARGB_8888);
        int[] pixels = new int[64 * h];
        source.getPixels(pixels, 0, 64, 0, 0, 64, h);
        out.setPixels(pixels, 0, 64, 0, 0, 64, h);
        if(legacy) upgradeLegacy(out);
        return out;
    }

    /** Fills the lower half of an old 64x32 skin the way the game does: left limbs are mirrored right limbs */
    private static void upgradeLegacy(Bitmap image) {
        copyRect(image, 4, 16, 16, 32, 4, 4);
        copyRect(image, 8, 16, 24, 32, 4, 4);
        copyRect(image, 0, 20, 24, 32, 4, 12);
        copyRect(image, 4, 20, 16, 32, 4, 12);
        copyRect(image, 8, 20, 8, 32, 4, 12);
        copyRect(image, 12, 20, 16, 32, 4, 12);
        copyRect(image, 44, 16, -8, 32, 4, 4);
        copyRect(image, 48, 16, -8, 32, 4, 4);
        copyRect(image, 40, 20, 0, 32, 4, 12);
        copyRect(image, 44, 20, -8, 32, 4, 12);
        copyRect(image, 48, 20, -16, 32, 4, 12);
        copyRect(image, 52, 20, -8, 32, 4, 12);
    }

    private static void copyRect(Bitmap image, int x, int y, int xOffset, int yOffset, int width, int height) {
        for(int dy = 0; dy < height; dy++) {
            for(int dx = 0; dx < width; dx++) {
                int mirrored = width - 1 - dx;
                image.setPixel(x + xOffset + mirrored, y + yOffset + dy, image.getPixel(x + dx, y + dy));
            }
        }
    }

    /** Slim (3 pixel) arms leave the last column of the arm region empty */
    public static boolean detectSlim(Bitmap skin) {
        if(skin.getWidth() < 64 || skin.getHeight() < 64) return false;
        for(int y = 20; y < 32; y++) {
            if(Color.alpha(skin.getPixel(55, y)) != 0) return false;
        }
        return true;
    }

    /** Decodes bytes as a picture after checking its size, so a huge image cannot eat the memory */
    public static Bitmap decodeBytes(byte[] data) throws IOException {
        BitmapFactory.Options bounds = new BitmapFactory.Options();
        bounds.inJustDecodeBounds = true;
        BitmapFactory.decodeByteArray(data, 0, data.length, bounds);
        if(bounds.outWidth <= 0 || bounds.outHeight <= 0) throw new IOException("This file is not a picture.");
        if(bounds.outWidth > 512 || bounds.outHeight > 512) {
            throw new IOException("A skin must be 64x64 or 64x32 pixels, this one is " + bounds.outWidth + "x" + bounds.outHeight + ".");
        }
        BitmapFactory.Options options = new BitmapFactory.Options();
        options.inScaled = false;
        return normalize(BitmapFactory.decodeByteArray(data, 0, data.length, options));
    }

    /** A cape picture (22x17, or 64x32 with nothing on the right) is easy to pick as a skin by mistake */
    public static boolean looksLikeCape(@Nullable Bitmap b) {
        if(b == null) return false;
        int w = b.getWidth(), h = b.getHeight();
        if(w * 17 == h * 22) return true;
        if(w != 2 * h || w < 64) return false;
        int[] row = new int[w];
        int from = w * 3 / 4;
        for(int y = 0; y < h; y++) {
            b.getPixels(row, 0, w, 0, y, w, 1);
            for(int x = from; x < w; x++) if((row[x] >>> 24) > 16) return false;
        }
        return true;
    }

    public static byte[] encodePng(Bitmap skin) throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        if(!skin.compress(Bitmap.CompressFormat.PNG, 100, out)) throw new IOException("Could not encode the skin.");
        return out.toByteArray();
    }

    // ---------------------------------------------------------------- io helpers

    private static void writePng(File file, Bitmap skin) throws IOException {
        try(FileOutputStream out = new FileOutputStream(file)) {
            if(!skin.compress(Bitmap.CompressFormat.PNG, 100, out)) throw new IOException("Could not save the skin.");
        }
    }

    private static String readText(File file) throws IOException {
        try(InputStream in = new FileInputStream(file)) {
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            byte[] buffer = new byte[8192];
            int read;
            while((read = in.read(buffer)) != -1) out.write(buffer, 0, read);
            return new String(out.toByteArray(), StandardCharsets.UTF_8);
        }
    }

    // ---------------------------------------------------------------- default skin override (offline accounts)

    private static final String PACK_NAME = "SpiritSkin.zip";

    /**
     * Writes a resource pack that replaces every default (Steve/Alex/...) skin with the chosen one and turns it on
     * in options.txt. Offline accounts have no skin of their own, the game shows a default one, so this is what
     * makes the skin visible in worlds and everywhere else.
     */
    public static void installDefaultSkinPack(File gameDir, Bitmap skin) throws IOException {
        File packs = new File(gameDir, "resourcepacks");
        if(!packs.isDirectory() && !packs.mkdirs()) throw new IOException("Could not create " + packs);
        byte[] png = encodePng(skin);
        String[] names = {"steve", "alex", "ari", "efe", "kai", "makena", "noor", "sunny", "zuri"};
        try(java.util.zip.ZipOutputStream zip = new java.util.zip.ZipOutputStream(new FileOutputStream(new File(packs, PACK_NAME)))) {
            // Minecraft 1.21.9+ dropped supported_formats and requires min_format/max_format: without them the pack is
            // rejected and the default skin never changes. Older versions ignore the keys they do not know.
            putEntry(zip, "pack.mcmeta", ("{\"pack\":{\"pack_format\":15,\"description\":\"Spirit Launcher skin\","
                    + "\"supported_formats\":{\"min_inclusive\":15,\"max_inclusive\":999},"
                    + "\"min_format\":15,\"max_format\":999}}").getBytes(StandardCharsets.UTF_8));
            for(String n : names) {
                putEntry(zip, "assets/minecraft/textures/entity/player/wide/" + n + ".png", png);
                putEntry(zip, "assets/minecraft/textures/entity/player/slim/" + n + ".png", png);
            }
            putEntry(zip, "assets/minecraft/textures/entity/steve.png", png);
            putEntry(zip, "assets/minecraft/textures/entity/alex.png", png);
        }
        enablePack(new File(gameDir, "options.txt"));
    }

    /**
     * Rewrites the skin pack of an offline account at game start, so packs made by an older launcher build
     * (with a pack.mcmeta new Minecraft versions reject) are fixed without applying the skin again.
     */
    public static void refreshDefaultSkinPack(File gameDir, git.artdeell.mojo.authenticator.accounts.Account account) {
        try {
            if(account == null || account.authType != git.artdeell.mojo.authenticator.AuthType.LOCAL) return;
            if(!new File(gameDir, "resourcepacks/" + PACK_NAME).isFile()) return;
            Active active = loadActive(account);
            if(active == null || active.bitmap == null) return;
            installDefaultSkinPack(gameDir, active.bitmap);
        } catch (IOException | RuntimeException ignored) { /* the game still starts */ }
    }

    private static void putEntry(java.util.zip.ZipOutputStream zip, String name, byte[] data) throws IOException {
        zip.putNextEntry(new java.util.zip.ZipEntry(name));
        zip.write(data);
        zip.closeEntry();
    }

    private static void enablePack(File options) throws IOException {
        String entry = "\"file/" + PACK_NAME + "\"";
        List<String> lines = new ArrayList<>();
        if(options.isFile()) {
            for(String l : readText(options).split("\r?\n")) lines.add(l);
        }
        boolean found = false;
        for(int i = 0; i < lines.size(); i++) {
            String l = lines.get(i);
            if(!l.startsWith("resourcePacks:")) continue;
            found = true;
            if(l.contains(entry)) break;
            int end = l.lastIndexOf(']');
            if(end < 0) { lines.set(i, "resourcePacks:[\"vanilla\"," + entry + "]"); break; }
            String head = l.substring(0, end);
            lines.set(i, head + (head.endsWith("[") ? "" : ",") + entry + "]");
            break;
        }
        if(!found) lines.add("resourcePacks:[\"vanilla\"," + entry + "]");
        StringBuilder sb = new StringBuilder();
        for(String l : lines) if(!l.isEmpty()) sb.append(l).append('\n');
        try(Writer writer = new OutputStreamWriter(new FileOutputStream(options), StandardCharsets.UTF_8)) {
            writer.write(sb.toString());
        }
    }
}
