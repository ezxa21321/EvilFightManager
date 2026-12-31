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
        LinearLayout bar = new LinearLayout(a);
        bar.setGravity(Gravity.CENTER_VERTICAL);
        TextView name = title(bar, "Device Info", 26);
        name.setLayoutParams(new LinearLayout.LayoutParams(0, -2, 1));
        int ink = attr(page, com.google.android.material.R.attr.colorOnSurface), accent = attr(page, androidx.appcompat.R.attr.colorPrimary);
        ImageView find = Icons.view(a, Icons.SEARCH, ink, 26, 48), export = Icons.view(a, Icons.EXPORT, ink, 26, 48),
                gear = Icons.view(a, Icons.GEAR, ink, 26, 48);
        bar.addView(find);
        bar.addView(export);
        bar.addView(gear);
        page.addView(bar);
        EditText search = new EditText(a);
        search.setHint("Search");
        search.setSingleLine();
        search.setVisibility(View.GONE);
        page.addView(search, -1, -2);
        find.setOnClickListener(v -> search.setVisibility(search.getVisibility() == View.GONE ? View.VISIBLE : View.GONE));
        export.setOnClickListener(v -> {
            StringBuilder report = new StringBuilder();
            collect(page, report);
            a.startActivity(Intent.createChooser(new Intent(Intent.ACTION_SEND).setType("text/plain")
                    .putExtra(Intent.EXTRA_TEXT, report.toString()), "Export"));
        });
        gear.setOnClickListener(v -> a.startActivity(new Intent(android.provider.Settings.ACTION_DEVICE_INFO_SETTINGS)));
        LinearLayout head = card(a, attr(page, com.google.android.material.R.attr.colorPrimaryContainer));
        head.setOrientation(LinearLayout.HORIZONTAL);
        head.setGravity(Gravity.CENTER_VERTICAL);
        ImageView phone = Icons.view(a, Icons.PHONE, attr(page, com.google.android.material.R.attr.colorPrimaryContainer), 44, 88);
        phone.setBackground(scallop(accent));
        head.addView(phone, a.dp(88), a.dp(88));
        LinearLayout device = page(a);
        device.setPadding(a.dp(20), 0, 0, 0);
        title(device, Build.MANUFACTURER + " " + Build.MODEL, 24);
        title(device, "Android " + Build.VERSION.RELEASE, 14);
        head.addView(device, new LinearLayout.LayoutParams(0, -2, 1));
        add(a, page, head);

        String[] names = {"Processor", "Memory", "Storage", "Battery", "Temperatures", "Network"};
        TextView[] value = new TextView[6], sub = new TextView[6];
        Wave[] wave = new Wave[6];
        LinearLayout row = null;
        for (int i = 0; i < 6; i++) {
            if (i % 2 == 0) { row = new LinearLayout(a); add(a, page, row); }
            LinearLayout card = card(a, attr(page, com.google.android.material.R.attr.colorSurfaceContainerHigh));
            TextView label = title(card, names[i], 14);
            label.setCompoundDrawablesWithIntrinsicBounds(Icons.of(ICONS[i], accent, a.dp(24)), null, null, null);
            label.setCompoundDrawablePadding(a.dp(12));
            label.setGravity(Gravity.CENTER_VERTICAL);
            value[i] = title(card, "", 30);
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
                {"Graphics", "OpenGL ES " + am.getDeviceConfigurationInfo().getGlEsVersion() + vulkan(a)},
                {"Memory", size(a, memory.totalMem) + " of RAM"},
                {"Storage", size(a, disk.getAvailableBytes()) + " free of " + size(a, disk.getTotalBytes())}};
        for (String[] item : list) {
            LinearLayout card = card(a, attr(page, com.google.android.material.R.attr.colorSurfaceContainerHigh));
            card.setOrientation(LinearLayout.HORIZONTAL);
            int kind = item[0].equals("Graphics") ? 6 : java.util.Arrays.asList(names).indexOf(item[0]);
            ImageView badge = Icons.view(a, ICONS[kind], ink, 24, 48);
            badge.setBackground(scallop(attr(page, kind == 6 ? com.google.android.material.R.attr.colorTertiaryContainer : com.google.android.material.R.attr.colorSecondaryContainer)));
            card.addView(badge, a.dp(48), a.dp(48));
            LinearLayout words = page(a);
            words.setPadding(a.dp(16), 0, 0, 0);
            title(words, item[0], 16);
            title(words, item[1], 14);
            card.addView(words, new LinearLayout.LayoutParams(0, -2, 1));
            add(a, page, card);
        }

        search.addTextChangedListener(new android.text.TextWatcher() {
            public void beforeTextChanged(CharSequence c, int x, int y, int z) { }
            public void onTextChanged(CharSequence c, int x, int y, int z) { }
            public void afterTextChanged(android.text.Editable e) {
                String query = e.toString().toLowerCase(Locale.ROOT);
                for (int i = 3; i < page.getChildCount(); i++) {
                    StringBuilder words = new StringBuilder();
                    collect(page.getChildAt(i), words);
                    page.getChildAt(i).setVisibility(words.toString().toLowerCase(Locale.ROOT).contains(query) ? View.VISIBLE : View.GONE);
                }
            }
        });
        Handler handler = new Handler(Looper.getMainLooper());
        long[] last = {TrafficStats.getTotalRxBytes()}, cpu = {0, 0};
        float[] load = {-1};
        Runnable tick = new Runnable() {
            public void run() {
                long now = 0, max = 0;
                for (int i = 0; i < cores; i++) {
                    String dir = "/sys/devices/system/cpu/cpu" + i + "/cpufreq/";
                    now += read(dir + "scaling_cur_freq");
                    max += read(dir + "cpuinfo_max_freq");
                }
                String clock = String.format(Locale.US, "%.2f GHz", now / 1e6 / cores);
                value[0].setText(load[0] < 0 ? clock : Math.round(load[0] * 100) + "%");
                sub[0].setText(load[0] < 0 ? "Average clock" : clock);
                wave[0].set(load[0] >= 0 ? load[0] : max == 0 ? 0 : (float) now / max);
                // /proc/stat is closed to apps, so real load needs root or Shizuku
                new Thread(() -> {
                    try {
                        String[] f = Tasks.run("head -n 1 /proc/stat").trim().split("\\s+");
                        long total = 0;
                        for (int i = 1; i < 9; i++) total += Long.parseLong(f[i]);
                        long idle = Long.parseLong(f[4]) + Long.parseLong(f[5]);
                        if (cpu[0] != 0 && total > cpu[0]) load[0] = 1f - (float) (idle - cpu[1]) / (total - cpu[0]);
                        cpu[0] = total;
                        cpu[1] = idle;
                    } catch (Exception ignored) { }
                }).start();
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
                    BatteryManager meter = (BatteryManager) a.getSystemService(Context.BATTERY_SERVICE);
                    double watts = meter.getLongProperty(BatteryManager.BATTERY_PROPERTY_CURRENT_NOW) / 1e6
                            * battery.getIntExtra(BatteryManager.EXTRA_VOLTAGE, 0) / 1e3;
                    if (Math.abs(watts) < 200) sub[3].append(String.format(Locale.US, ", %.2f W", watts));
                    wave[3].set(level / 100f);
                    value[4].setText(battery.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, 0) / 10f + " °C");
                    PowerManager power = (PowerManager) a.getSystemService(Context.POWER_SERVICE);
                    boolean slow = Build.VERSION.SDK_INT >= 29 && power.getCurrentThermalStatus() > 0;
                    sub[4].setText(slow ? "Battery · Slowed down" : "Battery · Not slowed down");
                }
                long rx = TrafficStats.getTotalRxBytes();
                value[5].setText("↓ " + size(a, Math.max(0, rx - last[0])) + "/s");
                last[0] = rx;
                ConnectivityManager net = (ConnectivityManager) a.getSystemService(Context.CONNECTIVITY_SERVICE);
                NetworkCapabilities caps = net.getNetworkCapabilities(net.getActiveNetwork());
                sub[5].setText(caps == null ? "Offline" : caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) ? "Wi-Fi" : "Connected");
                if (caps != null && Build.VERSION.SDK_INT >= 29 && caps.getSignalStrength() > Integer.MIN_VALUE)
                    sub[5].append(" · " + caps.getSignalStrength() + " dBm");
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

    private static final String[] ICONS = {Icons.CPU, Icons.MEMORY, Icons.STORAGE, Icons.BATTERY,
            Icons.TEMPERATURE, Icons.WIFI, Icons.CUBE};

    private static String vulkan(Context c) {
        for (android.content.pm.FeatureInfo f : c.getPackageManager().getSystemAvailableFeatures())
            if ("android.hardware.vulkan.version".equals(f.name))
                return " · Vulkan " + (f.version >> 22) + "." + ((f.version >> 12) & 0x3ff);
        return "";
    }

    private static void collect(View v, StringBuilder out) {
        if (v instanceof TextView) out.append(((TextView) v).getText()).append('\n');
        if (v instanceof ViewGroup)
            for (int i = 0; i < ((ViewGroup) v).getChildCount(); i++) collect(((ViewGroup) v).getChildAt(i), out);
    }

    private static Drawable scallop(int color) {
        Path path = new Path();
        for (int i = 0; i <= 120; i++) {
            double angle = i * Math.PI / 60, r = 46 + 4 * Math.cos(angle * 8);
            float x = (float) (50 + r * Math.cos(angle)), y = (float) (50 + r * Math.sin(angle));
            if (i == 0) path.moveTo(x, y); else path.lineTo(x, y);
        }
        ShapeDrawable d = new ShapeDrawable(new android.graphics.drawable.shapes.PathShape(path, 100, 100));
        d.getPaint().setColor(color);
        return d;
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
