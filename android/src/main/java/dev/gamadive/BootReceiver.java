package dev.gamadive;

import android.app.*;
import android.content.*;
import android.provider.Settings;

public final class BootReceiver extends BroadcastReceiver {
    @Override
    public void onReceive(Context context, Intent intent) {
        String action = intent == null ? null : intent.getAction();
        if (!Intent.ACTION_BOOT_COMPLETED.equals(action)
                && !Intent.ACTION_MY_PACKAGE_REPLACED.equals(action)) {
            return;
        }
        SharedPreferences prefs = context.getSharedPreferences("settings", 0);
        if (!prefs.getBoolean("autoStart", true)) return;

        Intent launch = new Intent(context, Home.class)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_SINGLE_TOP);
        try {
            if (Settings.canDrawOverlays(context)) {
                context.startActivity(launch);
            } else {
                showLaunchNotification(context, launch);
            }
        } catch (Exception ignored) {
            showLaunchNotification(context, launch);
        }
    }

    private void showLaunchNotification(Context context, Intent launch) {
        try {
            NotificationManager nm = context.getSystemService(NotificationManager.class);
            if (nm == null) return;
            nm.createNotificationChannel(new NotificationChannel("boot", "GamaDive Startup", NotificationManager.IMPORTANCE_LOW));
            PendingIntent pi = PendingIntent.getActivity(
                    context, 10, launch,
                    PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
            Notification note = new Notification.Builder(context, "boot")
                    .setContentTitle("GamaDive ready")
                    .setContentText("Tap to open GamaDive at top center")
                    .setSmallIcon(R.drawable.gamadive)
                    .setAutoCancel(true)
                    .setContentIntent(pi)
                    .build();
            nm.notify(10, note);
        } catch (Exception ignored) {}
    }
}
