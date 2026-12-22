package git.artdeell.mojo.utils.jre;

import android.app.ActivityManager;
import android.content.Context;
import android.content.Intent;
import android.os.Process;

import java.util.List;

import git.artdeell.mojo.services.GameService;

/**
 * The game runs in its own ":game" process, and a Java VM can only be created once per process. If that process
 * outlived an earlier game (force close, killed activity) the next Play would attach to it and the game would
 * close at once. Called from the launcher before a start so the game always gets a fresh process.
 */
public final class StaleGameProcess {
    private StaleGameProcess() {}

    public static void killBeforeStart(Context context) {
        try {
            Context app = context.getApplicationContext();
            context.stopService(new Intent(app, GameService.class));
            String name = app.getPackageName() + ":game";
            ActivityManager am = (ActivityManager) app.getSystemService(Context.ACTIVITY_SERVICE);
            if(am == null) return;
            long deadline = System.currentTimeMillis() + 2000;
            boolean found;
            do {
                found = false;
                List<ActivityManager.RunningAppProcessInfo> list = am.getRunningAppProcesses();
                if(list == null) return;
                for(ActivityManager.RunningAppProcessInfo info : list) {
                    if(name.equals(info.processName) && info.pid != Process.myPid()) {
                        found = true;
                        Process.killProcess(info.pid);
                    }
                }
                if(found) Thread.sleep(50);
            } while(found && System.currentTimeMillis() < deadline);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        } catch (Throwable ignored) {
            // Never block a start because the cleanup was not possible
        }
    }
}
