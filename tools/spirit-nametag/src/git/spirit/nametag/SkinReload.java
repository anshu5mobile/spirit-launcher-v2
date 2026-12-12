package git.spirit.nametag;

import java.io.File;
import java.io.FileInputStream;
import java.io.InputStream;
import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Executor;
import java.util.function.Supplier;

/**
 * Puts a new skin / cape on your own player while the game runs, so F3+T is not needed.
 *
 * The launcher writes the new pictures to disk and then changes a small "flag" file (path in -Dspirit.skinFlag).
 * A background thread notices it, and on the render thread this replaces the texture that the game already uses for your
 * player (the one called skins/xxxx or capes/xxxx) with the new picture. After that it writes "<flag>.ack" with "ok ..."
 * or "error ..." so the launcher can tell you what happened.
 *
 * Everything works by reflection on Fabric intermediary names, so it needs no mappings. If a Minecraft version looks
 * different the answer is simply "error ..." and the launcher says to rejoin the world instead.
 */
public final class SkinReload {
    private SkinReload() {}

    private static final String ID = "net.minecraft.class_2960";

    public static void start() {
        final String path = System.getProperty("spirit.skinFlag");
        if(path == null || path.isEmpty()) return;
        final File flag = new File(path);
        final File ack = new File(path + ".ack");
        Thread t = new Thread(() -> loop(flag, ack), "spirit-skin-reload");
        t.setDaemon(true);
        t.start();
        System.out.println("[SpiritSkin] instant skin reload ready");
    }

    private static void loop(File flag, File ack) {
        long seen = stamp(flag);
        while(true) {
            try { Thread.sleep(400); } catch (InterruptedException e) { return; }
            long now = stamp(flag);
            if(now == seen) continue;
            seen = now;
            final String text;
            try { text = new String(Files.readAllBytes(flag.toPath()), StandardCharsets.UTF_8); }
            catch (Throwable e) { continue; }
            final String id = firstLine(text, "id=");
            final String skin = firstLine(text, "skin=");
            final String cape = firstLine(text, "cape=");
            try {
                Object mc = Class.forName("net.minecraft.class_310").getMethod("method_1551").invoke(null);
                ((Executor) mc).execute(() -> {
                    String result;
                    try { result = apply(mc, skin, cape); }
                    catch (Throwable e) {
                        Throwable c = e.getCause() != null ? e.getCause() : e;
                        result = "error " + c;
                    }
                    System.out.println("[SpiritSkin] " + result);
                    writeAck(ack, id, result);
                });
            } catch (Throwable e) {
                writeAck(ack, id, "error " + e);
            }
        }
    }

    private static long stamp(File f) { return f.isFile() ? f.lastModified() * 31 + f.length() : 0; }

    private static String firstLine(String text, String key) {
        for(String line : text.split("\n")) if(line.startsWith(key)) return line.substring(key.length()).trim();
        return null;
    }

    private static void writeAck(File ack, String id, String result) {
        try { Files.write(ack.toPath(), ((id == null ? "" : id) + "\n" + result).getBytes(StandardCharsets.UTF_8)); }
        catch (Throwable ignored) {}
    }

    // ------------------------------------------------------------------------------------------ the work

    private static String apply(Object mc, String skinPath, String capePath) throws Exception {
        Object player = field(mc.getClass(), "field_1724").get(mc);
        if(player == null) return "error not in a world";

        Object skinTextures = playerSkin(player);
        List<Object> ids = new ArrayList<>();
        collectIds(skinTextures, 0, ids, new IdentityHashMap<>());
        Object skinId = null, capeId = null;
        for(Object o : ids) {
            String s = o.toString();
            if(s.contains("skins/") && skinId == null) skinId = o;
            else if(s.contains("capes/") && capeId == null) capeId = o;
        }
        Object manager = mc.getClass().getMethod("method_1531").invoke(mc);
        StringBuilder done = new StringBuilder("ok");
        if(skinPath != null && !skinPath.isEmpty()) {
            if(skinId == null) return "error your skin is not a downloaded one yet (join the world again)";
            register(manager, skinId, load(skinPath));
            done.append(" skin");
        }
        if(capePath != null && !capePath.isEmpty() && !capePath.equals("keep")) {
            if(capeId == null) done.append(" (no cape slot yet: rejoin to see the cape)");
            else {
                register(manager, capeId, capePath.equals("none") ? blank(64, 32) : load(capePath));
                done.append(capePath.equals("none") ? " cape-removed" : " cape");
            }
        }
        return done.toString();
    }

    /** AbstractClientPlayerEntity.getSkinTextures(): method_52814 (1.20.2+); older versions are not supported here */
    private static Object playerSkin(Object player) throws Exception {
        for(Class<?> c = player.getClass(); c != null; c = c.getSuperclass()) {
            for(Method m : c.getDeclaredMethods()) {
                if(m.getParameterCount() == 0 && !Modifier.isStatic(m.getModifiers())
                        && m.getName().equals("method_52814")) {
                    m.setAccessible(true);
                    return m.invoke(player);
                }
            }
        }
        for(Class<?> c = player.getClass(); c != null; c = c.getSuperclass()) {
            for(Method m : c.getDeclaredMethods()) {
                if(m.getParameterCount() == 0 && !Modifier.isStatic(m.getModifiers())
                        && m.getReturnType().getName().equals("net.minecraft.class_8685")) {
                    m.setAccessible(true);
                    return m.invoke(player);
                }
            }
        }
        throw new NoSuchMethodException("player skin getter");
    }

    private static void collectIds(Object o, int depth, List<Object> out, Map<Object, Boolean> seen) throws Exception {
        if(o == null || depth > 3 || seen.put(o, true) != null) return;
        for(Class<?> c = o.getClass(); c != null && c != Object.class; c = c.getSuperclass()) {
            for(Field f : c.getDeclaredFields()) {
                if(Modifier.isStatic(f.getModifiers()) || f.getType().isPrimitive()) continue;
                f.setAccessible(true);
                Object v = f.get(o);
                if(v == null) continue;
                if(v.getClass().getName().equals(ID)) out.add(v);
                else if(v.getClass().getName().startsWith("net.minecraft.") && !v.getClass().isEnum()) collectIds(v, depth + 1, out, seen);
            }
        }
    }

    private static Field field(Class<?> c, String name) throws Exception {
        Field f = c.getDeclaredField(name);
        f.setAccessible(true);
        return f;
    }

    private static Object load(String path) throws Exception {
        Class<?> ni = Class.forName("net.minecraft.class_1011");
        try(InputStream in = new FileInputStream(path)) {
            for(Method m : ni.getDeclaredMethods()) {
                if(Modifier.isStatic(m.getModifiers()) && m.getReturnType() == ni
                        && m.getParameterCount() == 1 && m.getParameterTypes()[0] == InputStream.class) {
                    m.setAccessible(true);
                    return m.invoke(null, in);
                }
            }
        }
        throw new NoSuchMethodException("NativeImage.read");
    }

    private static Object blank(int w, int h) throws Exception {
        Class<?> ni = Class.forName("net.minecraft.class_1011");
        for(Constructor<?> k : ni.getDeclaredConstructors()) {
            Class<?>[] p = k.getParameterTypes();
            if(p.length == 3 && p[0] == int.class && p[1] == int.class && p[2] == boolean.class) {
                k.setAccessible(true);
                return k.newInstance(w, h, true);
            }
        }
        throw new NoSuchMethodException("NativeImage(w,h,calloc)");
    }

    /** Registers a fresh NativeImageBackedTexture under the same Identifier: the game swaps the old texture out. */
    private static void register(Object manager, Object id, Object image) throws Exception {
        Class<?> tex = Class.forName("net.minecraft.class_1043");
        Class<?> ni = Class.forName("net.minecraft.class_1011");
        Object texture = null;
        for(Constructor<?> k : tex.getDeclaredConstructors()) {
            Class<?>[] p = k.getParameterTypes();
            Object[] args = new Object[p.length];
            boolean ok = p.length > 0;
            boolean hasImage = false;
            for(int i = 0; i < p.length && ok; i++) {
                if(p[i] == ni) { args[i] = image; hasImage = true; }
                else if(p[i] == Supplier.class) args[i] = (Supplier<String>) () -> "spirit-skin";
                else if(p[i] == String.class) args[i] = "spirit-skin";
                else ok = false;
            }
            if(ok && hasImage) { k.setAccessible(true); texture = k.newInstance(args); break; }
        }
        if(texture == null) throw new NoSuchMethodException("NativeImageBackedTexture constructor");
        for(Method m : manager.getClass().getMethods()) {
            Class<?>[] p = m.getParameterTypes();
            if(p.length == 2 && p[0].getName().equals(ID) && p[1].isInstance(texture)
                    && p[1].getName().equals("net.minecraft.class_1044") && m.getReturnType() == void.class) {
                m.invoke(manager, id, texture);
                return;
            }
        }
        throw new NoSuchMethodException("TextureManager.registerTexture");
    }
}
