package app.twinfiles;

import android.content.*;
import android.graphics.*;
import android.graphics.drawable.*;
import android.net.Uri;
import android.view.*;
import android.widget.*;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import java.io.*;
import java.nio.file.*;
import java.util.*;

/** Full-screen pictures: swipe between the images of a folder or archive, crop, copy. */
final class ImageViewer {
    private final MainActivity a;
    private final List<File> images;
    private final File other;
    private int index;
    private File shown;
    private final ImageView picture;
    private androidx.appcompat.app.AlertDialog dialog;

    static boolean isImage(String name) {
        return name.toLowerCase(Locale.ROOT).matches(".*\\.(png|jpe?g|webp|gif|bmp|heic)");
    }

    ImageViewer(MainActivity a, List<File> images, int start, File other) {
        this.a = a;
        this.images = images;
        this.other = other;
        index = start;
        picture = new ImageView(a);
        picture.setAdjustViewBounds(true);
        picture.setBackgroundColor(Md3.color(a, com.google.android.material.R.attr.colorSurfaceContainerLow));
        picture.setMinimumHeight(dp(200));
        // only the bottom corners of the picture are rounded, as in the earlier viewer
        picture.setOutlineProvider(new ViewOutlineProvider() {
            @Override public void getOutline(View view, Outline outline) {
                if (picture.getDrawable() == null) return;
                RectF r = new RectF(picture.getDrawable().getBounds());
                picture.getImageMatrix().mapRect(r);
                int radius = dp(18);
                outline.setRoundRect((int) r.left, (int) r.top - radius, (int) r.right, (int) r.bottom, radius);
            }
        });
        picture.setClipToOutline(true);
        picture.addOnLayoutChangeListener((v, l, t, r, b, ol, ot, or, ob) -> v.invalidateOutline());
        GestureDetector swipes = new GestureDetector(a, new GestureDetector.SimpleOnGestureListener() {
            @Override public boolean onDown(MotionEvent e) { return true; }
            @Override public boolean onFling(MotionEvent from, MotionEvent to, float vx, float vy) {
                if (Math.abs(vx) <= Math.abs(vy)) return false;
                step(vx < 0 ? 1 : -1);
                return true;
            }
        });
        picture.setOnTouchListener((v, e) -> swipes.onTouchEvent(e));
        dialog = new MaterialAlertDialogBuilder(a).setTitle(images.get(index).getName()).setView(picture)
                .setNeutralButton("Crop", (d, w) -> { if (shown != null) Crop.open(a, shown, folder()); })
                .setNegativeButton("Copy", (d, w) -> copy())
                .setPositiveButton("Close", null).show();
        load(0);
    }

    private int dp(int value) { return Math.round(value * a.getResources().getDisplayMetrics().density); }

    private void step(int by) {
        int next = index + by;
        if (next < 0 || next >= images.size()) return;
        index = next;
        load(by);
    }

    /** Where new files go: next to the picture, or the other pane for pictures in an archive. */
    private File folder() {
        File f = images.get(index);
        File archive = Arc.find(f);
        return archive == null && !f.getPath().startsWith(a.getCacheDir().getPath()) ? f.getParentFile() : other;
    }

    private void load(int direction) {
        int wanted = index;
        File f = images.get(wanted);
        dialog.setTitle(f.getName() + (images.size() > 1 ? "  (" + (wanted + 1) + "/" + images.size() + ")" : ""));
        shown = null;
        new Thread(() -> {
            try {
                File real = Arc.real(a, f);
                Drawable drawable = ImageDecoder.decodeDrawable(ImageDecoder.createSource(real), (d, info, s) ->
                        d.setTargetSampleSize(Math.max(1, Math.max(info.getSize().getWidth(), info.getSize().getHeight()) / 2048)));
                a.runOnUiThread(() -> {
                    if (wanted != index) return;
                    shown = real;
                    picture.setImageDrawable(drawable);
                    picture.invalidateOutline();
                    if (drawable instanceof Animatable) ((Animatable) drawable).start();
                    picture.setTranslationX(direction * picture.getWidth() / 3f);
                    picture.setAlpha(0f);
                    picture.animate().translationX(0).alpha(1f).setDuration(220);
                });
            } catch (IOException e) {
                a.runOnUiThread(() -> a.toast("Could not open: " + e.getMessage()));
            }
        }).start();
    }

    private void copy() {
        File source = shown;
        if (source == null) return;
        new MaterialAlertDialogBuilder(a).setTitle("Copy image")
                .setItems(new String[]{"To the other pane", "To clipboard"}, (d, w) -> {
                    if (w == 0) a.run(() -> {
                        File out = new File(other, source.getName());
                        Files.copy(source.toPath(), out.toPath());
                    });
                    else {
                        Uri uri = androidx.core.content.FileProvider.getUriForFile(a, a.getPackageName() + ".files", source);
                        a.getSystemService(ClipboardManager.class)
                                .setPrimaryClip(ClipData.newUri(a.getContentResolver(), source.getName(), uri));
                        a.toast("Copied to clipboard");
                    }
                }).show();
    }
}
