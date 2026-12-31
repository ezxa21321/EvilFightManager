package app.twinfiles;

import android.app.PendingIntent;
import android.appwidget.AppWidgetManager;
import android.appwidget.AppWidgetProvider;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Typeface;
import android.os.Environment;
import android.os.StatFs;
import android.widget.RemoteViews;
import java.text.DecimalFormat;

public class StorageWidgetProvider extends AppWidgetProvider {
    private static final int WHITE = 0xFFF2F2F2;
    private static final int MUTED = 0xFF777777;
    private static final int TRACK = 0xFF303030;

    @Override public void onUpdate(Context context, AppWidgetManager manager, int[] ids) {
        for (int id : ids) update(context, manager, id);
    }

    public static void updateAll(Context context) {
        AppWidgetManager manager = AppWidgetManager.getInstance(context);
        int[] ids = manager.getAppWidgetIds(new ComponentName(context, StorageWidgetProvider.class));
        for (int id : ids) update(context, manager, id);
    }

    private static void update(Context context, AppWidgetManager manager, int id) {
        RemoteViews views = new RemoteViews(context.getPackageName(), R.layout.widget_storage);
        try {
            StatFs stat = new StatFs(Environment.getExternalStorageDirectory().getAbsolutePath());
            long total = stat.getTotalBytes();
            long free = stat.getAvailableBytes();
            long used = Math.max(0, total - free);
            int percent = total > 0 ? (int) Math.round(used * 100.0 / total) : 0;
            views.setImageViewBitmap(R.id.storage_ring, makeRing(percent));
            views.setTextViewText(R.id.storage_percent, percent + "%");
            views.setTextViewText(R.id.storage_detail,
                    Formatter.format(used) + " / " + Formatter.format(total));
            views.setTextViewText(R.id.storage_caption, "INTERNAL STORAGE");
            views.setTextViewText(R.id.storage_free, Formatter.format(free) + " FREE");
        } catch (Exception e) {
            views.setTextViewText(R.id.storage_percent, "--%");
            views.setTextViewText(R.id.storage_detail, "Storage unavailable");
            views.setTextViewText(R.id.storage_caption, "INTERNAL STORAGE");
            views.setTextViewText(R.id.storage_free, "");
        }
        Intent open = new Intent(context, MainActivity.class);
        PendingIntent pending = PendingIntent.getActivity(context, 4101, open,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        views.setOnClickPendingIntent(R.id.storage_root, pending);
        manager.updateAppWidget(id, views);
    }

    private static Bitmap makeRing(int percent) {
        int size = 360;
        Bitmap bitmap = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888);
        Canvas canvas = new Canvas(bitmap);
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        int count = 48;
        float cx = size / 2f, cy = size / 2f, radius = 145f;
        for (int i = 0; i < count; i++) {
            double a = Math.toRadians(-90 + i * 360.0 / count);
            float x = cx + (float) Math.cos(a) * radius;
            float y = cy + (float) Math.sin(a) * radius;
            p.setColor(i < Math.round(count * percent / 100f) ? WHITE : TRACK);
            canvas.drawCircle(x, y, 7.5f, p);
        }
        p.setColor(WHITE);
        p.setTextAlign(Paint.Align.CENTER);
        p.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        p.setTextSize(58f);
        canvas.drawText(percent + "%", cx, cy + 20f, p);
        return bitmap;
    }

    private static final class Formatter {
        static String format(long bytes) {
            if (bytes < 1024) return bytes + " B";
            String[] units = {"KB", "MB", "GB", "TB"};
            double value = bytes;
            int unit = -1;
            do { value /= 1024.0; unit++; } while (value >= 1024 && unit < units.length - 1);
            return new DecimalFormat("0.#").format(value) + " " + units[unit];
        }
    }
}
