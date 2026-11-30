package git.artdeell.mojo.perf;

import java.io.File;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/** Looks at the mods folder and says which performance mods are installed, so the Performance Center can tailor itself. */
public final class ModSetup {
    public static final class Mod {
        public final String name;
        /** true when Apply changes this mod's settings, false when its defaults are already tuned or it has no settings the launcher edits */
        public final boolean tuned;
        public final String note;
        Mod(String name, boolean tuned, String note) {
            this.name = name;
            this.tuned = tuned;
            this.note = note;
        }
    }

    public final List<Mod> mods = new ArrayList<>();
    public boolean optifine;
    public int jarCount;

    // {name fragment in the file name, shown name, tuned by Apply, note}
    private static final Object[][] KNOWN = {
            {"sodium-extra", "Sodium Extra", true, "animations, particles and details"},
            {"sodiumextra", "Sodium Extra", true, "animations, particles and details"},
            {"sodium", "Sodium", true, "culling and chunk updates"},
            {"embeddium", "Embeddium", true, "culling and chunk updates"},
            {"rubidium", "Rubidium", true, "culling and chunk updates"},
            {"lithium", "Lithium", false, "defaults are already the fast ones"},
            {"ferritecore", "FerriteCore", false, "saves memory by itself"},
            {"modernfix", "ModernFix", false, "saves memory and load time by itself"},
            {"immediatelyfast", "ImmediatelyFast", false, "defaults are already tuned"},
            {"entityculling", "Entity Culling", false, "works by itself"},
            {"moreculling", "More Culling", false, "works by itself"},
            {"c2me", "C2ME", false, "faster chunk loading by itself"},
            {"krypton", "Krypton", false, "network only"},
            {"dynamic_fps", "Dynamic FPS", false, "works by itself"},
            {"dynamicfps", "Dynamic FPS", false, "works by itself"},
            {"iris", "Iris", false, "shaders cost a lot of FPS, switch them off in Video settings if the game lags"},
            {"oculus", "Oculus", false, "shaders cost a lot of FPS, switch them off in Video settings if the game lags"},
    };

    public static ModSetup read(File gameDir, String versionId) {
        ModSetup s = new ModSetup();
        if(versionId != null && versionId.toLowerCase(Locale.ROOT).contains("optifine")) s.optifine = true;
        File[] files = new File(gameDir, "mods").listFiles();
        if(files == null) return s;
        List<String> shown = new ArrayList<>();
        for(File f : files) {
            String n = f.getName().toLowerCase(Locale.ROOT);
            if(!n.endsWith(".jar")) continue;
            s.jarCount++;
            if(n.contains("optifine")) { s.optifine = true; continue; }
            for(Object[] k : KNOWN) {
                if(n.contains((String) k[0])) {
                    String name = (String) k[1];
                    if(!shown.contains(name)) {
                        shown.add(name);
                        s.mods.add(new Mod(name, (Boolean) k[2], (String) k[3]));
                    }
                    break;
                }
            }
        }
        return s;
    }
}
