package app.twinfiles;

import android.content.Context;
import android.graphics.*;
import android.graphics.drawable.GradientDrawable;
import android.media.MediaMetadataRetriever;
import android.net.Uri;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.widget.*;

/** iOS-like "Dynamic Island" player: a black pill at the top that opens into a card on tap. */
final class IslandView extends LinearLayout {
    private final ImageView cover, toggle;
    private final TextView title, artist, elapsed, total;
    private final SeekBar seek;
    private final LinearLayout details;
    private final View bars;
    private final GradientDrawable shape = new GradientDrawable();
    private boolean expanded, dragging, playing;
    private String shown = "";

    private final Runnable tick = new Runnable() {
        @Override public void run() {
            update();
            postDelayed(this, 400);
        }
    };

    IslandView(Context context) {
        super(context);
        setOrientation(VERTICAL);
        shape.setColor(Color.BLACK);
        setBackground(shape);
        setPadding(dp(8), dp(6), dp(14), dp(6));
        setVisibility(GONE);

        LinearLayout head = new LinearLayout(context);
        head.setGravity(Gravity.CENTER_VERTICAL);
        cover = new ImageView(context);
        cover.setClipToOutline(true);
        head.addView(cover, new LayoutParams(dp(32), dp(32)));
        LinearLayout words = new LinearLayout(context);
        words.setOrientation(VERTICAL);
        words.setPadding(dp(10), 0, dp(10), 0);
        title = label(14, Color.WHITE);
        artist = label(12, 0xFF9E9E9E);
        artist.setVisibility(GONE);
        words.addView(title);
        words.addView(artist);
        head.addView(words, new LayoutParams(0, -2, 1));
        bars = new View(context) {
            private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
            @Override protected void onDraw(Canvas canvas) {
                paint.setColor(0xFF30D158);
                float step = getWidth() / 4f;
                for (int i = 0; i < 4; i++) {
                    double wave = playing ? Math.abs(Math.sin(System.currentTimeMillis() / (140.0 + i * 37) + i)) : 0;
                    float half = (float) (0.12 + 0.38 * wave) * getHeight();
                    canvas.drawRoundRect(i * step + step * 0.2f, getHeight() / 2f - half,
                            (i + 1) * step - step * 0.2f, getHeight() / 2f + half, step, step, paint);
                }
                if (playing) postInvalidateOnAnimation();
            }
        };
        head.addView(bars, new LayoutParams(dp(22), dp(20)));
        addView(head, new LayoutParams(-1, -2));

        details = new LinearLayout(context);
        details.setOrientation(VERTICAL);
        details.setVisibility(GONE);
        seek = new SeekBar(context);
        seek.setMax(1000);
        seek.setProgressTintList(android.content.res.ColorStateList.valueOf(Color.WHITE));
        seek.setThumbTintList(android.content.res.ColorStateList.valueOf(Color.WHITE));
        seek.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override public void onProgressChanged(SeekBar bar, int value, boolean fromUser) { }
            @Override public void onStartTrackingTouch(SeekBar bar) { dragging = true; }
            @Override public void onStopTrackingTouch(SeekBar bar) {
                dragging = false;
                AudioPlayerController player = player();
                if (player != null) player.seekTo(player.durationMs() * bar.getProgress() / 1000);
            }
        });
        LayoutParams wide = new LayoutParams(-1, -2);
        wide.topMargin = dp(12);
        details.addView(seek, wide);
        LinearLayout times = new LinearLayout(context);
        times.setPadding(dp(12), 0, dp(8), 0);
        elapsed = label(11, 0xFF9E9E9E);
        total = label(11, 0xFF9E9E9E);
        total.setGravity(Gravity.END);
        times.addView(elapsed, new LayoutParams(0, -2, 1));
        times.addView(total, new LayoutParams(0, -2, 1));
        details.addView(times);
        LinearLayout buttons = new LinearLayout(context);
        buttons.setGravity(Gravity.CENTER);
        buttons.addView(button(R.drawable.ic_prev, "Previous", () -> { if (player() != null) player().previous(); }));
        toggle = button(R.drawable.ic_pause, "Play or pause", () -> { if (player() != null) player().toggle(); });
        buttons.addView(toggle);
        buttons.addView(button(R.drawable.ic_next, "Next", () -> { if (player() != null) player().next(); }));
        ImageView close = button(R.drawable.ic_add, "Stop", () -> {
            IslandPlaybackService service = IslandPlaybackService.instance;
            if (service != null) service.stopPlayback();
            setVisibility(GONE);
        });
        close.setRotation(45);
        buttons.addView(close);
        details.addView(buttons);
        addView(details, new LayoutParams(-1, -2));

        setOnClickListener(v -> expand(!expanded));
    }

    private void expand(boolean open) {
        expanded = open;
        android.transition.TransitionManager.beginDelayedTransition((android.view.ViewGroup) getParent());
        details.setVisibility(open ? VISIBLE : GONE);
        artist.setVisibility(open && artist.length() > 0 ? VISIBLE : GONE);
        cover.setLayoutParams(new LayoutParams(dp(open ? 56 : 32), dp(open ? 56 : 32)));
        setPadding(dp(open ? 16 : 8), dp(open ? 16 : 6), dp(open ? 16 : 14), dp(open ? 8 : 6));
        LinearLayout.LayoutParams own = (LinearLayout.LayoutParams) getLayoutParams();
        own.width = open ? LayoutParams.MATCH_PARENT : dp(240);
        setLayoutParams(own);
        shape.setCornerRadius(dp(open ? 32 : 24));
    }

    /** Adds the island as the first child of a vertical screen, so it never covers the toolbar. */
    void attach(LinearLayout screen) {
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(dp(240), -2);
        params.gravity = Gravity.CENTER_HORIZONTAL;
        params.setMargins(dp(12), dp(6), dp(12), 0);
        shape.setCornerRadius(dp(24));
        screen.addView(this, 0, params);
    }

    @Override protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        post(tick);
    }

    @Override protected void onDetachedFromWindow() {
        removeCallbacks(tick);
        super.onDetachedFromWindow();
    }

    private static AudioPlayerController player() {
        IslandPlaybackService service = IslandPlaybackService.instance;
        return service == null ? null : service.controller();
    }

    private void update() {
        IslandPlaybackService service = IslandPlaybackService.instance;
        String uri = service == null ? null : service.currentUri();
        if (uri == null) {
            setVisibility(GONE);
            shown = "";
            return;
        }
        setVisibility(VISIBLE);
        AudioPlayerController player = service.controller();
        if (!uri.equals(shown)) {
            shown = uri;
            describe(uri);
        }
        boolean now = player.isPlaying();
        if (now != playing) {
            playing = now;
            toggle.setImageResource(now ? R.drawable.ic_pause : R.drawable.ic_play);
            bars.invalidate();
        }
        long duration = player.durationMs(), position = player.positionMs();
        elapsed.setText(time(position));
        total.setText(time(duration));
        if (!dragging && duration > 0) seek.setProgress((int) (position * 1000 / duration));
    }

    /** Title, artist and embedded cover, read off the main thread. */
    private void describe(String uri) {
        String path = Uri.parse(uri).getPath();
        String name = Uri.parse(uri).getLastPathSegment();
        title.setText(name);
        artist.setText("");
        artist.setVisibility(GONE);
        showCover(null);
        new Thread(() -> {
            String songTitle = null, songArtist = null;
            Bitmap picture = null;
            MediaMetadataRetriever data = new MediaMetadataRetriever();
            try {
                data.setDataSource(path);
                songTitle = data.extractMetadata(MediaMetadataRetriever.METADATA_KEY_TITLE);
                songArtist = data.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ARTIST);
                byte[] art = data.getEmbeddedPicture();
                if (art != null) {
                    BitmapFactory.Options options = new BitmapFactory.Options();
                    options.inJustDecodeBounds = true;
                    BitmapFactory.decodeByteArray(art, 0, art.length, options);
                    options.inSampleSize = Math.max(1, options.outWidth / 256);
                    options.inJustDecodeBounds = false;
                    picture = BitmapFactory.decodeByteArray(art, 0, art.length, options);
                }
            } catch (RuntimeException ignored) {
                // no tags: the file name stays
            } finally {
                try { data.release(); } catch (Exception ignored) { }
            }
            String foundTitle = songTitle, foundArtist = songArtist;
            Bitmap foundPicture = picture;
            post(() -> {
                if (!uri.equals(shown)) return;
                if (foundTitle != null && !foundTitle.isEmpty()) title.setText(foundTitle);
                if (foundArtist != null) artist.setText(foundArtist);
                artist.setVisibility(expanded && artist.length() > 0 ? VISIBLE : GONE);
                showCover(foundPicture);
            });
        }).start();
    }

    private void showCover(Bitmap picture) {
        GradientDrawable back = new GradientDrawable();
        back.setColor(0xFF2C2C2E);
        back.setCornerRadius(dp(10));
        cover.setBackground(back);
        if (picture == null) {
            cover.setImageResource(R.drawable.ic_audio);
            cover.setColorFilter(Color.WHITE);
            cover.setPadding(dp(6), dp(6), dp(6), dp(6));
        } else {
            cover.clearColorFilter();
            cover.setPadding(0, 0, 0, 0);
            cover.setScaleType(ImageView.ScaleType.CENTER_CROP);
            cover.setImageBitmap(picture);
        }
    }

    private static String time(long ms) {
        return String.format(java.util.Locale.US, "%d:%02d", ms / 60000, ms / 1000 % 60);
    }

    private TextView label(int sp, int color) {
        TextView text = new TextView(getContext());
        text.setTextSize(sp);
        text.setTextColor(color);
        text.setSingleLine();
        text.setEllipsize(TextUtils.TruncateAt.END);
        return text;
    }

    private ImageView button(int icon, String description, Runnable tap) {
        ImageView image = new ImageView(getContext());
        image.setImageResource(icon);
        image.setColorFilter(Color.WHITE);
        image.setContentDescription(description);
        image.setPadding(dp(14), dp(14), dp(14), dp(14));
        image.setLayoutParams(new LayoutParams(dp(56), dp(56)));
        image.setOnClickListener(v -> tap.run());
        return image;
    }

    private int dp(int value) { return Math.round(value * getResources().getDisplayMetrics().density); }
}
