package app.twinfiles;

import android.app.PendingIntent;
import android.app.Service;
import android.content.Intent;
import android.os.IBinder;
import androidx.annotation.Nullable;
import java.util.ArrayList;

public class IslandPlaybackService extends Service {
    public static final String EXTRA_URIS = "uris";
    public static final String EXTRA_INDEX = "index";
    public static final String ACTION_TOGGLE = "app.twinfiles.TOGGLE";
    public static final String ACTION_NEXT = "app.twinfiles.NEXT";

    /** The running service, read by the island on screen; null when nothing plays. */
    static IslandPlaybackService instance;

    private AudioPlayerController controller;
    private ArrayList<String> uris = new ArrayList<>();
    private String currentTitle = "Аудио";

    @Override
    public void onCreate() {
        super.onCreate();
        instance = this;
        controller = new AudioPlayerController(this);
        controller.setListener((isPlaying, durationMs, index) -> pushNotification(isPlaying));
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        if (intent != null) {
            String action = intent.getAction();
            if (ACTION_TOGGLE.equals(action)) {
                controller.toggle();
                return START_STICKY;
            }
            if (ACTION_NEXT.equals(action)) {
                controller.next();
                return START_STICKY;
            }
            ArrayList<String> incoming = intent.getStringArrayListExtra(EXTRA_URIS);
            if (incoming != null && !incoming.isEmpty()) {
                uris = incoming;
                instance = this;
                controller.setListener((isPlaying, durationMs, index) -> pushNotification(isPlaying));
                int idx = intent.getIntExtra(EXTRA_INDEX, 0);
                currentTitle = nameFromUri(uris.get(Math.min(idx, uris.size() - 1)));
                controller.setPlaylist(uris, idx);
                pushNotification(true);
            }
        }
        return START_STICKY;
    }

    private void pushNotification(boolean isPlaying) {
        if (uris.isEmpty()) return;
        currentTitle = nameFromUri(currentUri());

        PendingIntent openApp = PendingIntent.getActivity(
            this, 0, new Intent(this, MainActivity.class),
            PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE
        );
        PendingIntent toggle = PendingIntent.getService(
            this, 1, new Intent(this, IslandPlaybackService.class).setAction(ACTION_TOGGLE),
            PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE
        );
        PendingIntent next = PendingIntent.getService(
            this, 2, new Intent(this, IslandPlaybackService.class).setAction(ACTION_NEXT),
            PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE
        );

        startForeground(
            IslandNotification.NOTIFICATION_ID,
            IslandNotification.build(this, currentTitle, "TwinFiles", null, isPlaying, openApp, toggle, next)
        );
    }

    AudioPlayerController controller() { return controller; }

    String currentUri() {
        return uris.isEmpty() ? null : uris.get(Math.min(controller.currentIndex(), uris.size() - 1));
    }

    void stopPlayback() {
        controller.setListener(null);
        if (controller.isPlaying()) controller.toggle();
        uris = new ArrayList<>();
        instance = null;
        stopForeground(STOP_FOREGROUND_REMOVE);
        stopSelf();
    }

    private String nameFromUri(String encoded) {
        String uri = android.net.Uri.decode(encoded);
        int slash = uri.lastIndexOf('/');
        return slash >= 0 && slash + 1 < uri.length() ? uri.substring(slash + 1) : uri;
    }

    @Override
    public void onDestroy() {
        if (instance == this) instance = null;
        controller.setListener(null);
        controller.release();
        super.onDestroy();
    }

    @Nullable @Override public IBinder onBind(Intent intent) { return null; }
}
