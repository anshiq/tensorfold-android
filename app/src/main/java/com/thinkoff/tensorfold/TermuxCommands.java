package com.thinkoff.tensorfold;

import android.app.PendingIntent;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.os.Build;
import android.os.Bundle;

import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.function.BooleanSupplier;

/**
 * Runs a command the user has just approved in Termux, through Termux's own RUN_COMMAND service, and brings back its
 * output. GitHub builds only: the permission is in src/github's manifest. ChatActivity asks the user first, unless they chose Always allow; the network
 * API (ConnectServer) never comes here.
 */
public final class TermuxCommands extends BroadcastReceiver {
    static final String PERMISSION = "com.termux.permission.RUN_COMMAND";
    static final String SETUP = "mkdir -p ~/.termux && echo 'allow-external-apps=true' >> ~/.termux/termux.properties && termux-reload-settings";
    private static final String PREF = "termux_commands", ALWAYS = "tools_always_allowed", TERMUX = "com.termux", ID = "id";
    private static final String BIN = "/data/data/com.termux/files/usr/bin/", HOME = "/data/data/com.termux/files/home";
    private static final ConcurrentHashMap<String, CompletableFuture<Bundle>> WAITING = new ConcurrentHashMap<>();

    /** This build may ask Termux, and Termux is on the phone. */
    static boolean offered(Context c) {
        if (!BuildConfig.FLAVOR.equals("github")) return false;
        try {
            c.getPackageManager().getPackageInfo(TERMUX, 0);
            return true;
        } catch (PackageManager.NameNotFoundException e) {
            return false;
        }
    }

    static boolean enabled(Context c) { return EngineSetup.prefs(c).getBoolean(PREF, false); }

    static void setEnabled(Context c, boolean on) { EngineSetup.prefs(c).edit().putBoolean(PREF, on).apply(); }

    /** The user chose "Always allow": commands and web pages run without a card. Off again in Settings. */
    static boolean always(Context c) { return EngineSetup.prefs(c).getBoolean(ALWAYS, false); }

    static void setAlways(Context c, boolean on) { EngineSetup.prefs(c).edit().putBoolean(ALWAYS, on).apply(); }

    /** Opens the Termux app: Android may keep an app that was never opened, or was force-stopped, from answering. */
    static boolean open(Context c) {
        Intent i = c.getPackageManager().getLaunchIntentForPackage(TERMUX);
        if (i == null) return false;
        try {
            c.startActivity(i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
            return true;
        } catch (RuntimeException e) {
            return false;
        }
    }

    static boolean permitted(Context c) { return c.checkSelfPermission(PERMISSION) == PackageManager.PERMISSION_GRANTED; }

    /** The model is told about run_command: switched on, allowed, and a Qwen4 (the small ones call tools unreliably). */
    static boolean usable(Context c) {
        return enabled(c) && offered(c) && permitted(c) && ModelSpec.current(c).isQwen4();
    }

    /** Termux's answer to one command. */
    @Override
    public void onReceive(Context c, Intent i) {
        String id = i.getStringExtra(ID);
        CompletableFuture<Bundle> f = id == null ? null : WAITING.remove(id);
        Bundle result = i.getBundleExtra("result");
        if (f != null) f.complete(result == null ? new Bundle() : result);
    }

    /** Runs an approved command and waits for it. Not on the main thread. {@code stopped}: the user pressed Stop. */
    static AgentTools.Result run(Context c, String command, BooleanSupplier stopped) {
        String id = UUID.randomUUID().toString();
        CompletableFuture<Bundle> answer = new CompletableFuture<>();
        WAITING.put(id, answer);
        try {
            // Mutable, because Termux adds the result to it; it names this receiver, so it can go nowhere else.
            PendingIntent back = PendingIntent.getBroadcast(c, id.hashCode(), new Intent(c, TermuxCommands.class).putExtra(ID, id),
                    PendingIntent.FLAG_ONE_SHOT | PendingIntent.FLAG_UPDATE_CURRENT | (Build.VERSION.SDK_INT >= 31 ? PendingIntent.FLAG_MUTABLE : 0));
            c.startForegroundService(new Intent("com.termux.RUN_COMMAND").setClassName(TERMUX, "com.termux.app.RunCommandService")
                    .putExtra("com.termux.RUN_COMMAND_PATH", BIN + "timeout")
                    .putExtra("com.termux.RUN_COMMAND_ARGUMENTS", new String[]{"-k", "5", String.valueOf(TermuxCore.LIMIT_S), BIN + "bash", "-c", command})
                    .putExtra("com.termux.RUN_COMMAND_WORKDIR", HOME)
                    .putExtra("com.termux.RUN_COMMAND_BACKGROUND", true)
                    .putExtra("com.termux.RUN_COMMAND_PENDING_INTENT", back));
            Bundle r = null;
            for (int s = 0; r == null && s < TermuxCore.LIMIT_S + 20; s++) {
                if (stopped.getAsBoolean())
                    return AgentTools.Result.refused("you pressed Stop; the command may still run in Termux for up to " + TermuxCore.LIMIT_S + " seconds");
                try {
                    r = answer.get(1, TimeUnit.SECONDS);
                } catch (TimeoutException ignored) {
                }
            }
            if (r == null) {
                // Not sent a second time by itself: the first one may have run.
                open(c);
                return AgentTools.Result.refused("Termux did not answer, so it was opened. Come back and ask again");
            }
            String err = r.getString("errmsg", "");
            if (r.getInt("err", -1) != -1 || !r.containsKey("exitCode")) {
                return AgentTools.Result.refused(err.contains("allow-external-apps")
                        ? "Termux does not allow other apps yet. Settings > Termux commands shows the setup line"
                        : "Termux could not run it" + (err.isEmpty() ? "" : ": " + TermuxCore.trim(err)));
            }
            int exit = r.getInt("exitCode");
            return new AgentTools.Result(TermuxCore.forModel(exit, r.getString("stdout"), r.getString("stderr")), TermuxCore.shown(command, exit), true);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return AgentTools.Result.refused("it was interrupted");
        } catch (Exception e) {
            return AgentTools.Result.refused("Termux could not be started (" + e.getClass().getSimpleName() + ")");
        } finally {
            WAITING.remove(id);
        }
    }
}
