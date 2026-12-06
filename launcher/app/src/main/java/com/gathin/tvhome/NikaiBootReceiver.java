package com.gathin.tvhome;

import android.annotation.SuppressLint;
import android.app.AlarmManager;
import android.app.PendingIntent;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.os.Build;
import android.os.PowerManager;
import android.os.SystemClock;
import android.util.Log;

/** Opt-in, one-shot cold-boot Home for the tested Android 9 NIKAI firmware. */
public final class NikaiBootReceiver extends BroadcastReceiver {
    private static final String TAG = "NikaiBoot";
    private static final String OPEN_HOME = "com.gathin.tvhome.action.NIKAI_BOOT_HOME";
    private static final String DUE = "due_elapsed";
    private static final long DELAY_MS = 12_000L;
    private static final long MAX_LATE_MS = 15_000L;

    @Override
    public void onReceive(Context context, Intent intent) {
        if (intent == null || Build.VERSION.SDK_INT != Build.VERSION_CODES.P
                || !"Hi3751V560".equals(Build.DEVICE) || !"bigfish".equals(Build.HARDWARE)) return;
        if (!isDefaultHome(context)) return;

        if (Intent.ACTION_BOOT_COMPLETED.equals(intent.getAction())) {
            schedule(context);
        } else if (OPEN_HOME.equals(intent.getAction())) {
            long due = intent.getLongExtra(DUE, -1);
            long now = SystemClock.elapsedRealtime();
            PowerManager power = context.getSystemService(PowerManager.class);
            if (due < 0 || now < due || now - due > MAX_LATE_MS
                    || power == null || !power.isInteractive()) {
                Log.i(TAG, "Skipping late or non-interactive boot launch");
                return;
            }
            Intent home = new Intent(Intent.ACTION_MAIN)
                    .addCategory(Intent.CATEGORY_HOME)
                    .setClass(context, MainActivity.class)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            try {
                context.startActivity(home);
                Log.i(TAG, "Requested Home once after cold boot");
            } catch (RuntimeException e) {
                Log.w(TAG, "Could not open Home; leaving TV input available", e);
            }
        }
    }

    private static boolean isDefaultHome(Context context) {
        ResolveInfo info = context.getPackageManager().resolveActivity(
                new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME),
                PackageManager.MATCH_DEFAULT_ONLY);
        return info != null && info.activityInfo != null
                && context.getPackageName().equals(info.activityInfo.packageName)
                && MainActivity.class.getName().equals(info.activityInfo.name);
    }

    // This receiver only runs on Android 9, before exact-alarm special access existed.
    @SuppressLint("ScheduleExactAlarm")
    private static void schedule(Context context) {
        AlarmManager alarm = context.getSystemService(AlarmManager.class);
        if (alarm == null) return;
        long due = SystemClock.elapsedRealtime() + DELAY_MS;
        Intent callback = new Intent(context, NikaiBootReceiver.class)
                .setAction(OPEN_HOME).putExtra(DUE, due);
        PendingIntent pending = PendingIntent.getBroadcast(context, 0, callback,
                PendingIntent.FLAG_CANCEL_CURRENT | PendingIntent.FLAG_ONE_SHOT
                        | PendingIntent.FLAG_IMMUTABLE);
        try {
            // Not a wakeup alarm: never wake a sleeping TV to show Home.
            alarm.setExact(AlarmManager.ELAPSED_REALTIME, due, pending);
            Log.i(TAG, "Scheduled one Home launch after boot");
        } catch (RuntimeException e) {
            pending.cancel();
            Log.w(TAG, "Could not schedule Home", e);
        }
    }
}
