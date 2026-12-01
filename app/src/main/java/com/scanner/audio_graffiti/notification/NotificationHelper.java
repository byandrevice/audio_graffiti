package com.scanner.audio_graffiti.notification;

import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.os.Build;
import androidx.core.app.NotificationCompat;

import com.scanner.audio_graffiti.CampusMapActivity;
import com.scanner.audio_graffiti.R;

/**
 * Helper to trigger live real-time system notification alerts for voice drops, replies, likes, and mentions.
 */
public class NotificationHelper {

    private static final String CHANNEL_ID = "audio_graffiti_live_notifications";
    private static final String PREFS_NAME = "notification_prefs";

    public static void sendLiveNotification(Context context, String title, String message, String prefKey) {
        if (context == null) return;

        SharedPreferences prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
        if (prefKey != null && !prefs.getBoolean(prefKey, true)) {
            return; // Notification disabled by user setting
        }

        NotificationManager notificationManager = (NotificationManager) context.getSystemService(Context.NOTIFICATION_SERVICE);
        if (notificationManager == null) return;

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            NotificationChannel channel = new NotificationChannel(
                    CHANNEL_ID,
                    "Audio Graffiti Live Alerts",
                    NotificationManager.IMPORTANCE_HIGH
            );
            channel.setDescription("Live campus voice drop alerts, replies, and likes");
            notificationManager.createNotificationChannel(channel);
        }

        Intent intent = new Intent(context, CampusMapActivity.class);
        PendingIntent pendingIntent = PendingIntent.getActivity(
                context,
                0,
                intent,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE
        );

        NotificationCompat.Builder builder = new NotificationCompat.Builder(context, CHANNEL_ID)
                .setSmallIcon(R.drawable.app_logo)
                .setContentTitle(title)
                .setContentText(message)
                .setPriority(NotificationCompat.PRIORITY_HIGH)
                .setContentIntent(pendingIntent)
                .setAutoCancel(true);

        int notificationId = (int) System.currentTimeMillis();
        notificationManager.notify(notificationId, builder.build());
    }
}
