package app.twinfiles;

import android.app.AlarmManager;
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
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

public class NothingClockWidgetProvider extends AppWidgetProvider {
    static final String ACTION_TICK = "app.twinfiles.action.NOTHING_CLOCK_TICK";

    @Override public void onUpdate(Context context, AppWidgetManager manager, int[] ids) {
        for (int id : ids) update(context, manager, id);
        schedule(context);
    }

    @Override public void onEnabled(Context context) {
        schedule(context);
    }

    @Override public void onDisabled(Context context) {
        PendingIntent pi = tickPendingIntent(context, PendingIntent.FLAG_NO_CREATE);
        if (pi != null) {
            AlarmManager alarm = (AlarmManager) context.getSystemService(Context.ALARM_SERVICE);
            if (alarm != null) alarm.cancel(pi);
            pi.cancel();
        }
    }

    static void schedule(Context context) {
        AlarmManager alarm = (AlarmManager) context.getSystemService(Context.ALARM_SERVICE);
        if (alarm == null) return;
        long first = ((System.currentTimeMillis() / 60000L) + 1L) * 60000L;
        alarm.setInexactRepeating(AlarmManager.RTC, first, 60000L,
                tickPendingIntent(context, PendingIntent.FLAG_UPDATE_CURRENT));
    }

    private static PendingIntent tickPendingIntent(Context context, int flag) {
        Intent intent = new Intent(context, NothingClockTickReceiver.class).setAction(ACTION_TICK);
        int flags = flag == PendingIntent.FLAG_NO_CREATE
                ? PendingIntent.FLAG_NO_CREATE | PendingIntent.FLAG_IMMUTABLE
                : PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE;
        return PendingIntent.getBroadcast(context, 4103, intent, flags);
    }

    public static void updateAll(Context context) {
        AppWidgetManager manager = AppWidgetManager.getInstance(context);
        int[] ids = manager.getAppWidgetIds(new ComponentName(context, NothingClockWidgetProvider.class));
        for (int id : ids) update(context, manager, id);
    }

    private static void update(Context context, AppWidgetManager manager, int id) {
        android.widget.RemoteViews views =
                new android.widget.RemoteViews(context.getPackageName(), R.layout.widget_nothing_clock);
        views.setImageViewBitmap(R.id.nothing_clock_art, renderClock());
        Intent open = new Intent(context, MainActivity.class);
        PendingIntent pending = PendingIntent.getActivity(context, 4102, open,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        views.setOnClickPendingIntent(R.id.clock_root, pending);
        manager.updateAppWidget(id, views);
    }

    private static Bitmap renderClock() {
        final int w = 1000, h = 340;
        Bitmap bitmap = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(bitmap);
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        p.setColor(0xFF101010);
        c.drawColor(0x00000000);

        // Subtle Nothing-inspired dot fields and geometric circuit marks.
        for (int row = 0; row < 7; row++) for (int col = 0; col < 7; col++) {
            int alpha = Math.max(18, 62 - col * 6 - row * 3);
            p.setColor((alpha << 24) | 0x00FFFFFF);
            c.drawCircle(38 + col * 24f, 42 + row * 24f, 3.8f, p);
        }
        for (int row = 0; row < 6; row++) for (int col = 0; col < 9; col++) {
            int alpha = Math.max(12, 48 - col * 4 - row * 3);
            p.setColor((alpha << 24) | 0x00FFFFFF);
            c.drawCircle(w - 40 - col * 24f, h - 36 - row * 24f, 3.8f, p);
        }
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth(2f);
        p.setColor(0x553F3F3F);
        c.drawArc(-100, h - 185, 210, h + 125, 270, 90, false, p);
        c.drawArc(w - 190, -150, w + 130, 170, 90, 90, false, p);
        Path trace = new Path();
        trace.moveTo(20, h - 62); trace.lineTo(130, h - 62); trace.lineTo(205, h + 10);
        c.drawPath(trace, p);

        String time = new SimpleDateFormat("HH:mm", Locale.getDefault()).format(new Date());
        String date = new SimpleDateFormat("EEE  dd MMM", Locale.getDefault()).format(new Date()).toUpperCase(Locale.getDefault());
        drawDotText(c, time, 500, 177, 19f, 6f, 0xFFF4F4F4, true);
        drawDotText(c, date, 500, 258, 5.2f, 2.5f, 0xFF999999, false);

        p.setStyle(Paint.Style.FILL);
        p.setColor(0xFFD71920);
        c.drawCircle(86, 260, 5.5f, p);
        c.drawCircle(w - 88, 82, 5.5f, p);
        c.drawCircle(w - 122, 82, 5.5f, p);
        return bitmap;
    }

    private static final String[] GLYPHS = {
        "111101101101111","010110010010111","111001111100111","111001111001111",
        "101101111001001","111100111001111","111100111101111","111001001001001",
        "111101111101111","111101111001111",
        "000000010000010",
        "010101111101101","110101110101110","011100100100011",
        "110101101101110","111100110100111","111100110100100",
        "011100101101011","101101111101101","111010010010111",
        "001001001101111","101101110101101","100100100100111",
        "101111111101101","110101101101101","010101101101010",
        "110101110100100","010101101111011","110101110101101",
        "011100010001110","111010010010010","101101101101111",
        "101101101101010","101101111111101","101101010101101",
        "101101010010010","111001010100111"
    };
    private static final String CHARS = "0123456789:ABCDEFGHIJKLMNOPQRSTUVWXYZ";

    private static void drawDotText(Canvas canvas, String text, float centerX, float centerY,
                                    float dot, float spacing, int color, boolean redMinute) {
        float glyphWidth = 5 * (dot * 2 + spacing);
        float total = text.length() * (glyphWidth + dot * 3) - dot * 3;
        float start = centerX - total / 2f;
        Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        paint.setStyle(Paint.Style.FILL);
        for (int n = 0; n < text.length(); n++) {
            char ch = Character.toUpperCase(text.charAt(n));
            int index = CHARS.indexOf(ch);
            if (index < 0) { start += glyphWidth + dot * 3; continue; }
            String bits = GLYPHS[index];
            int glyphColor = redMinute && n >= 3 ? 0xFFD71920 : color;
            paint.setColor(glyphColor);
            for (int y = 0; y < 5; y++) for (int x = 0; x < 3; x++) {
                // Compact 3x5 dot-matrix glyph, derived from the central columns of a 5x7 font.
                int source = y * 3 + x;
                if (bits.charAt(source) == '1') {
                    float px = start + x * (dot * 2 + spacing);
                    float py = centerY - 5 * (dot + spacing) / 2f + y * (dot * 2 + spacing);
                    canvas.drawCircle(px, py, dot, paint);
                }
            }
            start += glyphWidth + dot * 3;
        }
    }
}
