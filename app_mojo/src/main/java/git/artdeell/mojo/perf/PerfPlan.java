package git.artdeell.mojo.perf;

import java.util.LinkedHashMap;
import java.util.Map;

/** Everything one tap on Apply will change: game options, Sodium Extra switches, RAM and resolution scale. */
public final class PerfPlan {
    public final Map<String, String> options;
    public final Map<String, Boolean> sodium;
    /** config file (relative to the game folder) to its true/false settings, for Sodium, Embeddium, Rubidium... */
    public final Map<String, Map<String, Boolean>> modConfigs = new LinkedHashMap<>();
    /** optionsof.txt values (OptiFine) */
    public Map<String, String> optifine = new LinkedHashMap<>();
    public int ramMb;
    public int resolutionPercent;

    public PerfPlan(Map<String, String> options, Map<String, Boolean> sodium, int ramMb, int resolutionPercent) {
        this.options = options;
        this.sodium = sodium;
        this.ramMb = ramMb;
        this.resolutionPercent = resolutionPercent;
    }

    public static PerfPlan of(PerfProfile p, DeviceInfo d) {
        PerfPlan plan = new PerfPlan(new LinkedHashMap<>(p.options(d)), new LinkedHashMap<>(p.sodiumExtra()), p.ramMb(d), p.resolutionPercent(d));
        for(String f : PerfProfile.SODIUM_FILES) plan.modConfigs.put(f, p.sodiumCore());
        plan.optifine = new LinkedHashMap<>(p.optifine());
        return plan;
    }

    public static final String[] DISTANCE_KEYS = {"renderDistance", "simulationDistance", "entityDistanceScaling"};
    public static final String[] FPS_KEYS = {"maxFps", "enableVsync"};

    /** Drops the keys the player wants to keep as they are */
    public PerfPlan without(String[] keys) {
        for(String k : keys) options.remove(k);
        return this;
    }
}
