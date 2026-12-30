package app.twinfiles;

import android.content.Context;
import androidx.annotation.NonNull;
import androidx.media3.common.MediaItem;
import androidx.media3.common.Player;
import androidx.media3.exoplayer.ExoPlayer;
import java.util.List;

public class AudioPlayerController {
    public interface Listener {
        void onStateChanged(boolean isPlaying, long durationMs, int index);
    }

    private final ExoPlayer player;
    private Listener listener;

    public AudioPlayerController(@NonNull Context ctx) {
        // audio focus: pause for calls and other players, and when headphones are unplugged
        player = new ExoPlayer.Builder(ctx)
                .setAudioAttributes(new androidx.media3.common.AudioAttributes.Builder()
                        .setUsage(androidx.media3.common.C.USAGE_MEDIA)
                        .setContentType(androidx.media3.common.C.AUDIO_CONTENT_TYPE_MUSIC).build(), true)
                .setHandleAudioBecomingNoisy(true)
                .build();
        player.addListener(new Player.Listener() {
            @Override public void onIsPlayingChanged(boolean isPlaying) { notifyListener(); }
            @Override public void onPlaybackStateChanged(int state) { notifyListener(); }
            @Override public void onMediaItemTransition(MediaItem item, int reason) { notifyListener(); }
        });
    }

    public void setListener(Listener l) { this.listener = l; }

    public void setPlaylist(@NonNull List<String> uris, int startIndex) {
        player.clearMediaItems();
        for (String u : uris) player.addMediaItem(MediaItem.fromUri(u));
        player.prepare();
        player.seekTo(Math.max(0, startIndex), 0L);
        player.play();
    }

    public void toggle() {
        if (player.isPlaying()) { player.pause(); return; }
        if (player.getPlaybackState() == Player.STATE_ENDED) player.seekTo(0, 0L);
        player.play();
    }
    public void previous() { player.seekToPrevious(); }
    public void seekTo(long ms) { player.seekTo(ms); }
    public long positionMs() { return Math.max(0, player.getCurrentPosition()); }
    public void next() { if (player.hasNextMediaItem()) player.seekToNextMediaItem(); }
    public boolean isPlaying() { return player.isPlaying(); }
    public int currentIndex() { return Math.max(0, player.getCurrentMediaItemIndex()); }
    public long durationMs() { long d = player.getDuration(); return d > 0 ? d : 0L; }
    public void release() { player.release(); }

    private void notifyListener() {
        if (listener != null) listener.onStateChanged(player.isPlaying(), durationMs(), currentIndex());
    }
}
