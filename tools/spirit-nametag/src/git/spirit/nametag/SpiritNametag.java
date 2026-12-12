package git.spirit.nametag;

import net.fabricmc.api.ModInitializer;

/** Only prints a line so latest.log shows the helper was loaded (look for "[SpiritNametag]"). */
public class SpiritNametag implements ModInitializer {
    private static boolean logged;

    @Override
    public void onInitialize() {
        System.out.println("[SpiritNametag] loaded, own name tag helper " + (nametagOn() ? "active" : "off"));
        try { SkinReload.start(); } catch (Throwable t) { System.out.println("[SpiritSkin] not started: " + t); }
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
