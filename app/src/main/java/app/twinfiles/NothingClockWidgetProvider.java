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
import android.graphics.Path;
import android.widget.RemoteViews;

public class NothingClockWidgetProvider extends AppWidgetProvider {
    @Override public void onUpdate(Context context, AppWidgetManager manager, int[] ids) {
        for (int id : ids) update(context, manager, id);
    }

    public static void updateAll(Context context) {
        AppWidgetManager manager = AppWidgetManager.getInstance(context);
        int[] ids = manager.getAppWidgetIds(new ComponentName(context, NothingClockWidgetProvider.class));
        for (int id : ids) update(context, manager, id);
    }

    private static void update(Context context, AppWidgetManager manager, int id) {
        RemoteViews views = new RemoteViews(context.getPackageName(), R.layout.widget_nothing_clock);
        views.setImageViewBitmap(R.id.nothing_pattern, makePattern());
        Intent open = new Intent(context, MainActivity.class);
        PendingIntent pending = PendingIntent.getActivity(context, 4102, open,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        views.setOnClickPendingIntent(R.id.clock_root, pending);
        manager.updateAppWidget(id, views);
    }

    private static Bitmap makePattern() {
        int w = 1000, h = 340;
        Bitmap bitmap = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(bitmap);
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        // Faint dot fields, intentionally kept low-contrast behind the clock.
        for (int row = 0; row < 8; row++) {
            for (int col = 0; col < 9; col++) {
                float x = 42 + col * 29f, y = 44 + row * 29f;
                int alpha = Math.max(12, 54 - col * 5 - row * 2);
                p.setColor((alpha << 24) | 0x00FFFFFF);
                c.drawCircle(x, y, 4.2f, p);
            }
        }
        for (int row = 0; row < 6; row++) {
            for (int col = 0; col < 10; col++) {
                float x = w - 42 - col * 29f, y = h - 36 - row * 29f;
                int alpha = Math.max(10, 48 - col * 4 - row * 3);
                p.setColor((alpha << 24) | 0x00FFFFFF);
                c.drawCircle(x, y, 4.2f, p);
            }
        }
        // Sparse Nothing-red signal dots.
        p.setColor(0xFFD71920);
        c.drawCircle(78, 165, 5.5f, p);
        c.drawCircle(78, 205, 5.5f, p);
        c.drawCircle(w - 105, 235, 5.5f, p);
        c.drawCircle(w - 145, 235, 5.5f, p);

        // Fine geometric arcs and a diagonal circuit-like trace.
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth(1.7f);
        p.setColor(0x553F3F3F);
        c.drawArc(w - 220, -130, w + 110, 200, 90, 90, false, p);
        Path path = new Path();
        path.moveTo(0, h - 80);
        path.lineTo(120, h - 80);
        path.lineTo(250, h + 30);
        c.drawPath(path, p);
        return bitmap;
    }
}
