package com.ai.app.my;

import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;

/**
 * External Bridge for the standalone NexFile app.
 * NexFile is no longer bundled inside Liya Baby; commands are forwarded
 * via explicit broadcast/launch Intent if the standalone NexFile app is installed.
 */
public class NexFileCommandBus {

    public static boolean isAnyNexFileMediaPlaying() {
        return false;
    }

    public static boolean isExternalNexFileInstalled(Context ctx) {
        if (ctx == null) return false;
        try {
            PackageManager pm = ctx.getPackageManager();
            return pm.getLaunchIntentForPackage(NexFileCommandParser.NEXFILE_PACKAGE) != null
                    && !NexFileCommandParser.NEXFILE_PACKAGE.equals(ctx.getPackageName());
        } catch (Exception e) {
            return false;
        }
    }

    public static void handleCommandIntent(Context context, Intent intent) {
        if (context == null || intent == null) return;
        if (!isExternalNexFileInstalled(context)) return;
        try {
            Intent forward = new Intent(intent);
            forward.setPackage(NexFileCommandParser.NEXFILE_PACKAGE);
            context.sendBroadcast(forward);
        } catch (Exception ignored) {}
    }

    public static String executeControlCommandSync(Context context, NexFileCommandParser.ParsedCommand cmd, long timeoutMs) {
        if (context == null || cmd == null) {
            return "Invalid NexFile command.";
        }
        if (!isExternalNexFileInstalled(context)) {
            return "NexFile is now a separate app and is not currently installed on this device. "
                    + "I remember all NexFile screens, buttons, icons, and features if you want guidance on where anything is.";
        }
        try {
            Intent forward = new Intent(NexFileCommandParser.ACTION_LIYA_COMMAND);
            forward.setPackage(NexFileCommandParser.NEXFILE_PACKAGE);
            forward.putExtras(cmd.toBundle(""));
            context.sendBroadcast(forward);
            if ("open_app".equals(cmd.command)) {
                Intent launch = context.getPackageManager().getLaunchIntentForPackage(NexFileCommandParser.NEXFILE_PACKAGE);
                if (launch != null) {
                    launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                    context.startActivity(launch);
                }
            }
            return "Command sent to standalone NexFile app.";
        } catch (Exception e) {
            return "Could not reach standalone NexFile app: " + e.getMessage();
        }
    }
}
