package git.artdeell.mojo.utils.jre;

import static git.artdeell.mojo.Tools.NATIVE_LIB_DIR;

import android.content.Context;
import android.os.Build;
import android.system.ErrnoException;
import android.system.Os;
import android.util.Log;

import androidx.annotation.NonNull;

import git.artdeell.mojo.Architecture;
import git.artdeell.mojo.Tools;
import git.artdeell.mojo.awt.AWTView;
import git.artdeell.mojo.multirt.MultiRTUtils;
import git.artdeell.mojo.multirt.Runtime;
import git.artdeell.mojo.prefs.LauncherPreferences;
import git.artdeell.mojo.utils.JREUtils;

import java.io.File;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.ListIterator;
import java.util.Objects;
import java.util.TimeZone;

public class JavaRunner {
    /**
     * Set by the game launcher. A running game has no use for desktop windows: with AWT headless, Fabric and Forge
     * log their mod errors instead of opening a grey Swing window, and the launcher's own crash screen takes over.
     */
    public static volatile boolean sGameLaunch = false;

    private static boolean getCacioJavaArgs(List<String> javaArgList, boolean isJava8) {
        // Caciocavallo config AWT-enabled version
        boolean headless = sGameLaunch && !git.artdeell.mojo.prefs.LauncherPreferences.DEFAULT_PREF.getBoolean("spiritDesktopErrors", false);
        javaArgList.add("-Djava.awt.headless=" + headless);
        javaArgList.add("-Dcacio.managed.screensize=" + AWTView.AWT_CANVAS_WIDTH + "x" + AWTView.AWT_CANVAS_HEIGHT);
        javaArgList.add("-Dcacio.font.fontmanager=sun.awt.X11FontManager");
        javaArgList.add("-Dcacio.font.fontscaler=sun.font.FreetypeFontScaler");
        javaArgList.add("-Dswing.defaultlaf=javax.swing.plaf.metal.MetalLookAndFeel");
        if (isJava8) {
            javaArgList.add("-Dawt.toolkit=net.java.openjdk.cacio.ctc.CTCToolkit");
            javaArgList.add("-Djava.awt.graphicsenv=net.java.openjdk.cacio.ctc.CTCGraphicsEnvironment");
            StringBuilder cacioClasspath = createCacioClasspath();
            javaArgList.add(cacioClasspath.toString());
            return false;
        } else {
            File caciocavallo17AgentDir = new File(Tools.DIR_GAME_HOME, "caciocavallo17");
            File[] cacioJars = caciocavallo17AgentDir.listFiles((file, s) ->s.endsWith(".jar"));
            if(cacioJars == null || cacioJars.length < 1) {
                return false;
            }
            javaArgList.add("-javaagent:"+cacioJars[0].getAbsolutePath());
            javaArgList.add("-Dawt.toolkit=com.github.caciocavallosilano.cacio.ctc.CTCToolkit");
            javaArgList.add("-Djava.awt.graphicsenv=com.github.caciocavallosilano.cacio.ctc.CTCGraphicsEnvironment");

            javaArgList.add("--add-exports=java.desktop/java.awt=ALL-UNNAMED");
            javaArgList.add("--add-exports=java.desktop/java.awt.peer=ALL-UNNAMED");
            javaArgList.add("--add-exports=java.desktop/sun.awt.image=ALL-UNNAMED");
            javaArgList.add("--add-exports=java.desktop/sun.java2d=ALL-UNNAMED");
            javaArgList.add("--add-exports=java.desktop/java.awt.dnd.peer=ALL-UNNAMED");
            javaArgList.add("--add-exports=java.desktop/sun.awt=ALL-UNNAMED");
            javaArgList.add("--add-exports=java.desktop/sun.awt.event=ALL-UNNAMED");
            javaArgList.add("--add-exports=java.desktop/sun.awt.datatransfer=ALL-UNNAMED");
            javaArgList.add("--add-exports=java.desktop/sun.font=ALL-UNNAMED");
            javaArgList.add("--add-exports=java.base/sun.security.action=ALL-UNNAMED");
            javaArgList.add("--add-opens=java.base/java.util=ALL-UNNAMED");
            javaArgList.add("--add-opens=java.desktop/java.awt=ALL-UNNAMED");
            javaArgList.add("--add-opens=java.desktop/sun.font=ALL-UNNAMED");
            javaArgList.add("--add-opens=java.desktop/sun.java2d=ALL-UNNAMED");
            javaArgList.add("--add-opens=java.base/java.lang.reflect=ALL-UNNAMED");
            return true;
        }
    }

    @NonNull
    private static StringBuilder createCacioClasspath() {
        StringBuilder cacioClasspath = new StringBuilder();
        cacioClasspath.append("-Xbootclasspath/p");
        File cacioDir = new File(Tools.DIR_GAME_HOME, "caciocavallo");
        File[] cacioFiles = cacioDir.listFiles();
        if (cacioFiles != null) {
            for (File file : cacioFiles) {
                if (file.getName().endsWith(".jar")) {
                    cacioClasspath.append(":").append(file.getAbsolutePath());
                }
            }
        }
        return cacioClasspath;
    }

    /**
     *  Gives an argument list filled with both the user args
     *  and the auto-generated ones (eg. the window resolution).
     * @return A list filled with args.
     */
    private static List<String> getJavaArgs(String runtimeHome, List<String> userArguments) {
        String resolvFile;
        resolvFile = new File(Tools.DIR_DATA,"resolv.conf").getAbsolutePath();

        userArguments.add(0, "-Xms"+LauncherPreferences.PREF_RAM_ALLOCATION+"M");
        userArguments.add(0, "-Xmx"+LauncherPreferences.PREF_RAM_ALLOCATION+"M");

        ArrayList<String> overridableArguments = new ArrayList<>(Arrays.asList(
                "-Djava.home=" + runtimeHome,
                "-Djava.io.tmpdir=" + Tools.DIR_CACHE.getAbsolutePath(),
                "-Djna.boot.library.path=" + NATIVE_LIB_DIR,
                "-Duser.home=" + Tools.DIR_GAME_HOME,
                "-Duser.language=en",
                "-Duser.country=US",
                "-Dos.name=Linux",
                "-Dos.version=Android-" + Build.VERSION.RELEASE,
                "-Dmojo.path.game=" + Tools.DIR_GAME_NEW,
                "-Dmojo.path.account=" + Tools.DIR_ACCOUNT_NEW,
                "-Duser.timezone=" + TimeZone.getDefault().getID(),

                "-Dorg.lwjgl.vulkan.libname=libvulkan.so",
                "-Dorg.lwjgl.spvc.libname=spirv-cross-c-shared",
                "-Dorg.lwjgl.sdl.libname=" + new File(NATIVE_LIB_DIR, "libSDL3.so").getAbsolutePath(),
                "-Dorg.lwjgl.system.allocator=system",
                //LWJGL 3 DEBUG FLAGS
                //"-Dorg.lwjgl.util.Debug=true",
                //"-Dorg.lwjgl.util.DebugFunctions=true",
                //"-Dorg.lwjgl.util.DebugLoader=true",
                "-Dext.net.resolvPath=" +resolvFile,
                "-Dlog4j2.formatMsgNoLookups=true", //Log4j RCE mitigation
                "-Dfml.earlyprogresswindow=false", //Forge 1.14+ workaround
                "-Dloader.disable_forked_guis=true",
                "-Djdk.lang.Process.launchMechanism=FORK" // Default is POSIX_SPAWN which requires starting jspawnhelper, which doesn't work on Android
        ));
        List<String> additionalArguments = new ArrayList<>();
        for(String arg : overridableArguments) {
            String strippedArg = arg.substring(0,arg.indexOf('='));
            boolean add = true;
            for(String uarg : userArguments) {
                if(uarg.startsWith(strippedArg)) {
                    add = false;
                    break;
                }
            }
            if(add)
                additionalArguments.add(arg);
            else
                Log.i("ArgProcessor","Arg skipped: "+arg);
        }

        // "Fast game startup": skip bytecode verification of the (huge) game and mod jars while loading.
        // BytecodeVerificationRemote is a diagnostic flag, so it needs the unlock flag in front (without it the JVM
        // refuses to start with "Bad arguments"). Checked on desktop Java 21 only; the user can still override by
        // passing their own flag.
        // OFF unless the hidden pref is set: a build with this on ended with "Failed to start the main class" right
        // after Mixin init, and the cause was not confirmed. Kept so it can be tested on its own.
        if(LauncherPreferences.DEFAULT_PREF.getBoolean("spiritSkipVerify", false)) {
            boolean hasVerify = false;
            for(String uarg : userArguments) if(uarg.contains("BytecodeVerification") || uarg.startsWith("-Xverify")) hasVerify = true;
            if(!hasVerify) {
                if(!userArguments.contains("-XX:+UnlockDiagnosticVMOptions")) additionalArguments.add("-XX:+UnlockDiagnosticVMOptions");
                additionalArguments.add("-XX:-BytecodeVerificationRemote");
            }
        }

        //Add all the arguments
        userArguments.addAll(additionalArguments);
        return userArguments;
    }

    private static File getVmPath(File runtimeHomeDir, String arch, String flavor) {
        if(arch != null) return new File(runtimeHomeDir, "lib/"+arch+"/"+flavor+"/libjvm.so");
        else return new File(runtimeHomeDir, "lib/"+flavor+"/libjvm.so");
    }

    private static File findVmForArch(File runtimeHomeDir, String arch) {
        File finalPath;
        if((finalPath = getVmPath(runtimeHomeDir, arch, "server")).exists()) return finalPath;
        if((finalPath = getVmPath(runtimeHomeDir, arch, "client")).exists()) return finalPath;
        return null;
    }

    public static File findVmPath(File runtimeHomeDir, String runtimeArch) {
        File finalPath;
        if((finalPath = findVmForArch(runtimeHomeDir, null)) != null) return finalPath;
        switch (runtimeArch) {
            case "i386": case "i486": case "i586":
                if((finalPath = findVmForArch(runtimeHomeDir, "i386")) != null) return finalPath;
                if((finalPath = findVmForArch(runtimeHomeDir, "i486")) != null) return finalPath;
                if((finalPath = findVmForArch(runtimeHomeDir, "i586")) != null) return finalPath;
                break;
            default:
                if((finalPath = findVmForArch(runtimeHomeDir, runtimeArch)) != null) return finalPath;
        }
        return null;
    }

    private static void relocateLdLibPath(File vmPath, List<String> extraDirs) {
        // Java directory layout:
        // .../server/libjvm.so
        // .../libjava.so
        // and so on. Hotspot itself relies on this we also rely on this.
        File vmDir = Objects.requireNonNull(vmPath.getParentFile());
        File libsDir = Objects.requireNonNull(vmDir.getParentFile());
        StringBuilder libPathBuilder =  new StringBuilder()
                .append(libsDir.getAbsolutePath()).append(":")
                .append(NATIVE_LIB_DIR).append(':')
                .append(vmDir.getAbsolutePath()).append(':')
                .append(new File(libsDir, "jli").getAbsolutePath());

        if(extraDirs != null) for(String path : extraDirs) {
            libPathBuilder.append(':').append(path);
        }

        String ldLibPath = libPathBuilder.toString();
        try {
            Os.setenv("LD_LIBRARY_PATH", ldLibPath, true);
        }catch (ErrnoException e) {
            throw new RuntimeException(e);
        }
        JREUtils.setLdLibraryPath(ldLibPath);
    }

    private static void setImmutableEnvVars(File jreHome) {
        try {
            Os.setenv("JAVA_HOME", jreHome.getAbsolutePath(), true);
            Os.setenv("HOME", Tools.DIR_GAME_HOME, true);
            Os.setenv("TMPDIR", Tools.DIR_CACHE.getAbsolutePath(), true);
        }catch (ErrnoException e) {
            throw new RuntimeException(e);
        }
    }

    private static boolean preprocessUserArgs(List<String> args) {
        ListIterator<String> iterator = args.listIterator();
        boolean hasJavaAgent = false;
        while(iterator.hasNext()) {
            String arg = iterator.next();
            switch (arg) {
                case "-p":
                    arg = "--module-path";
                case "--add-reads":
                case "--add-exports":
                case "--add-opens":
                case "--add-modules":
                case "--limit-modules":
                case "--module-path":
                case "--patch-module":
                case "--upgrade-module-path":
                    iterator.remove();
                    String argValue = iterator.next();
                    iterator.remove();
                    iterator.add(arg+"="+argValue);
                    break;
                case "-d32":
                case "-d64":
                case "-Xint":
                case "-XX:+UseTransparentHugePages":
                case "-XX:+UseLargePagesInMetaspace":
                case "-XX:+UseLargePages":
                    iterator.remove();
                    break;
                case "-cp":
                    // remove classpath and the next argument (which is either garbage or pointless classpath definition)
                    iterator.remove();
                    iterator.next();
                    iterator.remove();
                    break;
                default:
                    if(arg.startsWith("-Xms") || arg.startsWith("-Xmx") || arg.startsWith("-XX:ActiveProcessorCount")) iterator.remove();
                    if(!hasJavaAgent && arg.startsWith("-javaagent:")) hasJavaAgent = true;
            }
        }
        return hasJavaAgent;
    }

    private static boolean hasArg(List<String> args, String prefix) {
        for(String a : args) if(a.startsWith(prefix)) return true;
        return false;
    }

    /**
     * Spirit: safe performance defaults. Anything the user or the version json already sets is left alone,
     * and unknown flags are ignored by the VM, so a runtime without G1 cannot fail to start because of this.
     */
    private static void addPerformanceArgs(List<String> args, int javaVersion) {
        if(!hasArg(args, "-XX:+IgnoreUnrecognizedVMOptions")) args.add(0, "-XX:+IgnoreUnrecognizedVMOptions");
        // No perf-data memory mapped file: faster start and less disk writing
        if(!hasArg(args, "-XX:+UsePerfData") && !hasArg(args, "-XX:-UsePerfData")) args.add("-XX:-UsePerfData");
        // NOTE: -XX:-BytecodeVerificationRemote was tried here and removed: it is a diagnostic flag on newer JVMs and
        // makes the VM refuse to start ("Bad arguments") unless -XX:+UnlockDiagnosticVMOptions comes first.
        // A small log of the collector (Java 9 and newer only, Java 8 does not know -Xlog). The Performance Center reads
        // it to show how long the game stopped for garbage collection in the last session.
        if(javaVersion >= 9 && LauncherPreferences.DEFAULT_PREF.getBoolean("spiritGcLog", true) && !hasArg(args, "-Xlog:gc")) {
            args.add("-Xlog:gc:file=" + Tools.DIR_DATA + "/spirit-gc.log:uptime:filecount=1,filesize=2m");
        }
        // "Smoother frames": ask the collector for shorter pauses (a smaller pause target makes it work in smaller
        // steps) and process references with several threads. Both are plain product flags, the collector itself
        // is still the JVM's choice. Not measured on a phone, so it has its own switch (Misc settings) and is skipped
        // when the user or the version json already set a collector or a pause target.
        if(LauncherPreferences.DEFAULT_PREF.getBoolean("spiritSmoothGc", true)
                && !hasArg(args, "-XX:MaxGCPauseMillis") && !hasArg(args, "-XX:+UseSerialGC")
                && !hasArg(args, "-XX:+UseParallelGC") && !hasArg(args, "-XX:+UseZGC") && !hasArg(args, "-XX:+UseShenandoahGC")) {
            args.add("-XX:MaxGCPauseMillis=30");
            if(!hasArg(args, "-XX:+ParallelRefProcEnabled") && !hasArg(args, "-XX:-ParallelRefProcEnabled")) args.add("-XX:+ParallelRefProcEnabled");
            // Minecraft makes a lot of short-lived garbage (chunk rebuilds, entities). A bigger young generation lets
            // that garbage die young instead of being promoted and cleaned in long mixed collections, which is
            // what shows up as sudden frame drops. The two G1New* flags are experimental ones, so the unlock flag has
            // to come before them. They only matter when G1 is the collector; otherwise the VM ignores them.
            if(!hasArg(args, "-XX:G1NewSizePercent") && !hasArg(args, "-XX:G1MaxNewSizePercent")) {
                if(!hasArg(args, "-XX:+UnlockExperimentalVMOptions")) args.add("-XX:+UnlockExperimentalVMOptions");
                args.add("-XX:G1NewSizePercent=30");
                args.add("-XX:G1MaxNewSizePercent=50");
                if(!hasArg(args, "-XX:G1ReservePercent")) args.add("-XX:G1ReservePercent=20");
                if(!hasArg(args, "-XX:InitiatingHeapOccupancyPercent")) args.add("-XX:InitiatingHeapOccupancyPercent=20");
            }
        }
        addLeanHeapArgs(args, javaVersion);
    }

    /**
     * "Lean memory": lets the heap shrink back after a burst (loading chunks, big farms) instead of staying as large as
     * it grew, and shares identical strings. Plain product flags, skipped when the user or the version json chose a
     * collector or set these themselves. Not measured on a phone, so no promise about how much memory it saves.
     */
    private static void addLeanHeapArgs(List<String> args, int javaVersion) {
        if(!LauncherPreferences.DEFAULT_PREF.getBoolean("spiritLeanHeap", false)) return;
        if(!hasArg(args, "-XX:MinHeapFreeRatio") && !hasArg(args, "-XX:MaxHeapFreeRatio")) {
            args.add("-XX:MinHeapFreeRatio=10");
            args.add("-XX:MaxHeapFreeRatio=30");
        }
        boolean otherCollector = hasArg(args, "-XX:+UseSerialGC") || hasArg(args, "-XX:+UseParallelGC")
                || hasArg(args, "-XX:+UseZGC") || hasArg(args, "-XX:+UseShenandoahGC");
        if(javaVersion >= 11 && !otherCollector && !hasArg(args, "-XX:+UseStringDeduplication") && !hasArg(args, "-XX:-UseStringDeduplication")) {
            args.add("-XX:+UseStringDeduplication");
        }
    }

    /**
     * Faster start: from Java 19 the VM can keep the classes it loaded (a "class data sharing" archive) and map them
     * from disk next time instead of loading and checking them again. The VM creates the archive itself when the game
     * quits normally and rebuilds it when the classpath changed; if it cannot use or write the file it just carries on
     * without it. One file per runtime and classpath. Not measured on a phone, so it has a switch (Misc settings).
     */
    private static void addStartupArgs(List<String> args, Runtime runtime, List<String> classpathEntries) {
        if(runtime.javaVersion < 19) return;
        // Off by default: the first try made the VM stop with "Must enable AllowArchivingWithJavaAgent" when a Java agent
        // (skin server, Cacio) was running, so it is never used together with an agent.
        if(!LauncherPreferences.DEFAULT_PREF.getBoolean("spiritClassCache", true)) return;
        if(hasArg(args, "-javaagent:")) return;
        if(hasArg(args, "-Xshare") || hasArg(args, "-XX:SharedArchiveFile") || hasArg(args, "-XX:ArchiveClassesAtExit")
                || hasArg(args, "-XX:+AutoCreateSharedArchive")) return;
        try {
            StringBuilder key = new StringBuilder(runtime.name);
            for(String entry : classpathEntries) key.append('|').append(entry);
            File dir = new File(Tools.DIR_DATA, "class-cache");
            if(!dir.isDirectory() && !dir.mkdirs()) return;
            // Keep the folder small: only the newest few archives stay
            File[] old = dir.listFiles();
            if(old != null && old.length > 4) {
                File oldest = null;
                for(File f : old) if(oldest == null || f.lastModified() < oldest.lastModified()) oldest = f;
                if(oldest != null) oldest.delete();
            }
            File jsa = new File(dir, Integer.toHexString(key.toString().hashCode()) + ".jsa");
            args.add("-XX:+AutoCreateSharedArchive");
            args.add("-XX:SharedArchiveFile=" + jsa.getAbsolutePath());
        } catch (RuntimeException ignored) { /* startup without the cache is fine */ }
    }

    private static void addx86SignalWorkaround(List<String> args) {
        if(Build.VERSION.SDK_INT != 23) return;
        if(Architecture.getDeviceArchitecture() != Architecture.ARCH_X86) return;
        // On Marshmallow x86, something related to signal handling is broken inside of ART/sigchain library
        // is broken, causing unclaimed signals to be sent into the sigchain. This drops the whole launcher into an abort.
        // Enabling -Xrs prevents the VM from sending those signals (
        args.add("-Xrs");
    }

    /**
     * Start the Java(tm) Virtual Machine.
     * @param runtime the Runtime that we're starting.
     * @param vmArgs the command line parameters for the virtual machine
     * @param classpathEntries the absolute path for each classpath entry
     * @param mainClass the application main class
     * @param applicationArgs the application arguments
     * @throws VMLoadException if an error occurred during VM loading
     */
    public static void startJvm(Runtime runtime, List<String> vmArgs, List<String> classpathEntries, String mainClass, List<String> applicationArgs) throws VMLoadException{
        File runtimeHomeDir = MultiRTUtils.getRuntimeHome(runtime.name);
        File vmPath = findVmPath(runtimeHomeDir, runtime.arch);
        if(vmPath == null) {
            throw new VMLoadException("Unable to find the Java VM", 0, -1);
        }

        boolean hasJavaAgent = preprocessUserArgs(vmArgs);
        List<String> runtimeArgs = new ArrayList<>();
        if(getCacioJavaArgs(runtimeArgs,runtime.javaVersion == 8)) hasJavaAgent = true;
        runtimeArgs.addAll(getJavaArgs(runtimeHomeDir.getAbsolutePath(), vmArgs));
        vmArgs.clear();


        addPerformanceArgs(runtimeArgs, runtime.javaVersion);
        addStartupArgs(runtimeArgs, runtime, classpathEntries);
        runtimeArgs.add("-XX:ActiveProcessorCount=" + java.lang.Runtime.getRuntime().availableProcessors());
        addx86SignalWorkaround(runtimeArgs);
        StringBuilder classpathBuilder = new StringBuilder().append("-Djava.class.path=");
        boolean first = true;
        for(String entry : classpathEntries) {
            if(first) first = false;
            else classpathBuilder.append(':');
            classpathBuilder.append(entry);
        }
        Tools.maybeClearList(classpathEntries);
        runtimeArgs.add(classpathBuilder.toString());

        setImmutableEnvVars(runtimeHomeDir);
        relocateLdLibPath(vmPath, null);

        // Since this function never returns, under normal circumstances these strings will never be
        // freed. Move them to manually-managed memory and invalidate references here to reduce memory
        // footprint
        long javaArgsL = nativeTransferArguments(runtimeArgs.toArray(new String[0]));
        runtimeArgs.clear();

        long appArgsL = nativeTransferArguments(applicationArgs.toArray(new String[0]));
        Tools.maybeClearList(applicationArgs);

        if(javaArgsL == 0 || appArgsL == 0)
            throw new VMLoadException("Failed to transfer arguments", -1, -4);

        System.gc();

        nativeLoadJVM(vmPath.getAbsolutePath(), javaArgsL, mainClass, appArgsL, hasJavaAgent);
    }

    public static native long nativeTransferArguments(String[] args);

    public static native boolean nativeLoadJVM(String vmPath, long javaArgsL, String mainClass, long appArgsL, boolean hasJavaAgents) throws VMLoadException;
    public static native void nativeSetupExit(Context context);
}
