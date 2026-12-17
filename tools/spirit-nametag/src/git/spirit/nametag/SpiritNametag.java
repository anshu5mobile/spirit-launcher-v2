package git.spirit.nametag;

import net.fabricmc.api.ModInitializer;

/** Only prints a line so latest.log shows the helper was loaded (look for "[SpiritNametag]"). */
public class SpiritNametag implements ModInitializer {
    private static boolean logged;

    @Override
    public void onInitialize() {
        System.out.println("[SpiritNametag] loaded, own name tag helper " + (nametagOn() ? "active" : "off"));
        diagnose();
        try { SkinReload.start(); } catch (Throwable t) { System.out.println("[SpiritSkin] not started: " + t); }
    }

    /** Writes which of the methods the name tag mixins aim at really exist in this Minecraft (without loading the classes) */
    private static void diagnose() {
        try {
            for(String name : new String[] {"net.minecraft.class_897", "net.minecraft.class_922"}) {
                String res = name.replace('.', '/') + ".class";
                java.io.InputStream in = SpiritNametag.class.getClassLoader().getResourceAsStream(res);
                if(in == null) { System.out.println("[SpiritNametag] class " + name + ": not found"); continue; }
                byte[] b = in.readAllBytes();
                in.close();
                String s = new String(b, java.nio.charset.StandardCharsets.ISO_8859_1);
                System.out.println("[SpiritNametag] " + name + ": method_3921 " + (s.contains("method_3921") ? "present" : "missing")
                        + ", method_62354 " + (s.contains("method_62354") ? "present" : "missing"));
            }
        } catch (Throwable t) {
            System.out.println("[SpiritNametag] diagnose failed: " + t);
        }
    }

    /** The launcher setting "Show my name in 3rd person" (-Dspirit.ownNametag=false turns it off) */
    public static boolean nametagOn() {
        return !"false".equals(System.getProperty("spirit.ownNametag"));
    }

    /** Called from the mixins the first time they decide for your own player. */
    public static void firstHit(String where) {
        if(logged) return;
        logged = true;
        System.out.println("[SpiritNametag] own name tag forced on via " + where);
    }
}
