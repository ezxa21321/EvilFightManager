package app.twinfiles;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.Context;
import android.graphics.Bitmap;
import android.os.Build;
import androidx.core.app.NotificationCompat;

public class IslandNotification {
    public static final String CHANNEL_ID = "twinfiles_island_playback";
    public static final int NOTIFICATION_ID = 4041;

    public static void ensureChannel(Context context) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            NotificationChannel ch = new NotificationChannel(
                CHANNEL_ID, "Воспроизведение", NotificationManager.IMPORTANCE_LOW
            );
            ch.setShowBadge(false);
            NotificationManager nm = context.getSystemService(NotificationManager.class);
            if (nm != null) nm.createNotificationChannel(ch);
        }
    }

    public static Notification build(
        Context context, String title, String artist, Bitmap cover, boolean isPlaying,
        PendingIntent contentIntent, PendingIntent toggleIntent, PendingIntent nextIntent
    ) {
        ensureChannel(context);
        return new NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_audio)
            .setContentTitle(title)
            .setContentText(artist)
            .setLargeIcon(cover)
            .setContentIntent(contentIntent)
            .setOngoing(isPlaying)
            .setOnlyAlertOnce(true)
            .setCategory(NotificationCompat.CATEGORY_TRANSPORT)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .addAction(isPlaying ? R.drawable.ic_pause : R.drawable.ic_play, isPlaying ? "Пауза" : "Играть", toggleIntent)
            .addAction(R.drawable.ic_next, "Далее", nextIntent)
            .setStyle(new androidx.media.app.NotificationCompat.MediaStyle().setShowActionsInCompactView(0, 1))
            .build();
    }
}
