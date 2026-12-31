package app.twinfiles;

import android.app.ActivityManager;
import android.app.Dialog;
import android.content.*;
import android.graphics.*;
import android.graphics.drawable.*;
import android.net.*;
import android.os.*;
import android.text.format.Formatter;
import android.view.*;
import android.widget.*;
import com.google.android.material.color.MaterialColors;
import java.io.*;
import java.util.Locale;

/** Device Info screen: live cards and a short hardware list. */
final class Info {
    static void show(MainActivity a) {
        LinearLayout page = page(a);
        title(page, "Device Info", 24);
        LinearLayout head = card(a, attr(page, com.google.android.material.R.attr.colorSecondaryContainer));
        title(head, Build.MANUFACTURER + " " + Build.MODEL, 24);
        title(head, "Android " + Build.VERSION.RELEASE, 14);
        add(a, page, head);

        String[] names = {"Processor", "Memory", "Storage", "Battery", "Temperature", "Network"};
        TextView[] value = new TextView[6], sub = new TextView[6];
        Wave[] wave = new Wave[6];
        LinearLayout row = null;
        for (int i = 0; i < 6; i++) {
            if (i % 2 == 0) { row = new LinearLayout(a); add(a, page, row); }
            LinearLayout card = card(a, attr(page, com.google.android.material.R.attr.colorSurfaceContainerHigh));
            title(card, names[i], 14);
            value[i] = title(card, "", 24);
            sub[i] = title(card, "", 13);
            wave[i] = new Wave(a, attr(page, androidx.appcompat.R.attr.colorPrimary));
            card.addView(wave[i], -1, a.dp(20));
            if (i == 4) wave[i].setVisibility(View.INVISIBLE);
            LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(0, -1, 1);
            p.setMargins(i % 2 * a.dp(4), 0, (1 - i % 2) * a.dp(4), 0);
            row.addView(card, p);
        }

        ActivityManager am = (ActivityManager) a.getSystemService(Context.ACTIVITY_SERVICE);
        ActivityManager.MemoryInfo memory = new ActivityManager.MemoryInfo();
        am.getMemoryInfo(memory);
        StatFs disk = new StatFs(Environment.getDataDirectory().getPath());
        int cores = Runtime.getRuntime().availableProcessors();
        String chip = Build.VERSION.SDK_INT >= 31 ? Build.SOC_MANUFACTURER + " " + Build.SOC_MODEL : Build.HARDWARE;
        String[][] list = {{"Processor", chip + " · " + cores + " cores"},
                {"Graphics", "OpenGL ES " + am.getDeviceConfigurationInfo().getGlEsVersion()},
                {"Memory", size(a, memory.totalMem) + " of RAM"},
                {"Storage", size(a, disk.getAvailableBytes()) + " free of " + size(a, disk.getTotalBytes())}};
        for (String[] item : list) {
            LinearLayout card = card(a, attr(page, com.google.android.material.R.attr.colorSurfaceContainerHigh));
            title(card, item[0], 16);
            title(card, item[1], 14);
            add(a, page, card);
        }

        Handler handler = new Handler(Looper.getMainLooper());
        long[] last = {TrafficStats.getTotalRxBytes()};
        Runnable tick = new Runnable() {
            public void run() {
                long now = 0, max = 0;
                for (int i = 0; i < cores; i++) {
                    String dir = "/sys/devices/system/cpu/cpu" + i + "/cpufreq/";
                    now += read(dir + "scaling_cur_freq");
                    max += read(dir + "cpuinfo_max_freq");
                }
                value[0].setText(String.format(Locale.US, "%.2f GHz", now / 1e6 / cores));
                sub[0].setText("Average clock");
                wave[0].set(max == 0 ? 0 : (float) now / max);
                am.getMemoryInfo(memory);
                long used = memory.totalMem - memory.availMem;
                value[1].setText(size(a, used));
                sub[1].setText("of " + size(a, memory.totalMem));
                wave[1].set((float) used / memory.totalMem);
                disk.restat(Environment.getDataDirectory().getPath());
                long taken = disk.getTotalBytes() - disk.getAvailableBytes();
                value[2].setText(size(a, taken));
                sub[2].setText("of " + size(a, disk.getTotalBytes()));
                wave[2].set((float) taken / disk.getTotalBytes());
                Intent battery = a.registerReceiver(null, new IntentFilter(Intent.ACTION_BATTERY_CHANGED));
                if (battery != null) {
                    int level = battery.getIntExtra(BatteryManager.EXTRA_LEVEL, 0) * 100
                            / Math.max(1, battery.getIntExtra(BatteryManager.EXTRA_SCALE, 100));
                    value[3].setText(level + "%");
                    sub[3].setText(battery.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0) != 0 ? "Charging" : "In use");
                    wave[3].set(level / 100f);
                    value[4].setText(battery.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, 0) / 10f + " °C");
                    sub[4].setText("Battery");
                }
                long rx = TrafficStats.getTotalRxBytes();
                value[5].setText("↓ " + size(a, Math.max(0, rx - last[0])) + "/s");
                last[0] = rx;
                ConnectivityManager net = (ConnectivityManager) a.getSystemService(Context.CONNECTIVITY_SERVICE);
                NetworkCapabilities caps = net.getNetworkCapabilities(net.getActiveNetwork());
                sub[5].setText(caps == null ? "Offline" : caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) ? "Wi-Fi" : "Connected");
                wave[5].set(caps == null ? 0 : 1);
                handler.postDelayed(this, 1000);
            }
        };
        ScrollView scroll = new ScrollView(a);
        scroll.addView(page);
        Dialog d = full(a, scroll);
        d.setOnDismissListener(x -> handler.removeCallbacks(tick));
        tick.run();
    }

    static Dialog full(MainActivity a, View content) {
        Dialog d = new Dialog(a);
        d.requestWindowFeature(Window.FEATURE_NO_TITLE);
        content.setFitsSystemWindows(true);
        d.setContentView(content);
        d.show();
        d.getWindow().setBackgroundDrawable(new ColorDrawable(attr(content, com.google.android.material.R.attr.colorSurface)));
        d.getWindow().setLayout(-1, -1);
        return d;
    }

    static int attr(View v, int id) { return MaterialColors.getColor(v, id); }
    private static String size(Context c, long bytes) { return Formatter.formatShortFileSize(c, bytes); }

    private static long read(String path) {
        try (BufferedReader r = new BufferedReader(new FileReader(path))) { return Long.parseLong(r.readLine().trim()); }
        catch (Exception e) { return 0; }
    }

    static LinearLayout page(Context c) {
        LinearLayout l = new LinearLayout(c);
        l.setOrientation(LinearLayout.VERTICAL);
        int p = Math.round(12 * c.getResources().getDisplayMetrics().density);
        l.setPadding(p, p, p, p);
        return l;
    }

    private static LinearLayout card(MainActivity a, int color) {
        LinearLayout l = page(a);
        l.setPadding(a.dp(18), a.dp(18), a.dp(18), a.dp(18));
        GradientDrawable background = new GradientDrawable();
        background.setColor(color);
        background.setCornerRadius(a.dp(24));
        l.setBackground(background);
        return l;
    }

    private static void add(MainActivity a, LinearLayout page, View v) {
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(-1, -2);
        p.topMargin = a.dp(8);
        page.addView(v, p);
    }

    static TextView title(LinearLayout parent, String text, int size) {
        TextView t = new TextView(parent.getContext());
        t.setText(text);
        t.setTextSize(size);
        t.setTextColor(attr(parent, com.google.android.material.R.attr.colorOnSurface));
        parent.addView(t);
        return t;
    }

    /** Wavy progress line: a sine up to the value, a straight track after it. */
    private static final class Wave extends View {
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final int color;
        private float value;
        Wave(Context c, int color) {
            super(c);
            this.color = color;
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeCap(Paint.Cap.ROUND);
            paint.setStrokeWidth(4 * getResources().getDisplayMetrics().density);
        }
        void set(float v) { value = Math.max(0, Math.min(1, v)); invalidate(); }
        @Override protected void onDraw(Canvas canvas) {
            float unit = paint.getStrokeWidth(), y = getHeight() / 2f, end = unit + value * (getWidth() - 2 * unit);
            Path path = new Path();
            path.moveTo(unit, y);
            for (float x = unit; x <= end; x += 3) path.lineTo(x, y + (float) Math.sin(x / unit * .7) * unit * .7f);
            paint.setColor(color);
            canvas.drawPath(path, paint);
            paint.setAlpha(70);
            if (end + 2 * unit < getWidth() - unit) canvas.drawLine(end + 2 * unit, y, getWidth() - unit, y, paint);
        }
    }
}
