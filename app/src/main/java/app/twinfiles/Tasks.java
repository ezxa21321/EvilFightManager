package app.twinfiles;

import android.app.Dialog;
import android.content.pm.*;
import android.graphics.drawable.GradientDrawable;
import android.os.*;
import android.text.*;
import android.view.*;
import android.widget.*;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import java.io.*;
import java.util.*;

/** Process list through root or Shizuku. */
final class Tasks {
    private static final class Group {
        String id, label;
        ApplicationInfo app;
        int count;
        long memory;
        double cpu, disk;
        final List<String> children = new ArrayList<>();
        boolean user;
    }

    static void show(MainActivity a) {
        LinearLayout page = Info.page(a);
        LinearLayout top = new LinearLayout(a);
        LinearLayout titles = Info.page(a);
        titles.setPadding(0, 0, 0, a.dp(8));
        Info.title(titles, "Processes", 26);
        TextView status = Info.title(titles, "Loading…", 13);
        top.addView(titles, new LinearLayout.LayoutParams(0, -2, 1));
        EditText search = new EditText(a);
        search.setHint("Search");
        search.setSingleLine();
        search.setVisibility(View.GONE);
        int[] sort = {1};
        boolean[] paused = {false}, open = {true};
        TextView find = button(a, top, "⌕"), pause = button(a, top, "⏸");
        find.setOnClickListener(v -> search.setVisibility(search.getVisibility() == View.GONE ? View.VISIBLE : View.GONE));
        pause.setOnClickListener(v -> { paused[0] = !paused[0]; pause.setText(paused[0] ? "▶" : "⏸"); });
        page.addView(top);
        LinearLayout chips = new LinearLayout(a);
        TextView[] chip = new TextView[4];
        page.addView(chips);
        page.addView(search, -1, -2);

        List<Group> all = new ArrayList<>();
        List<Object> rows = new ArrayList<>();
        Set<String> expanded = new HashSet<>();
        PackageManager pm = a.getPackageManager();
        BaseAdapter adapter = new BaseAdapter() {
            public int getCount() { return rows.size(); }
            public Object getItem(int i) { return rows.get(i); }
            public long getItemId(int i) { return i; }
            public View getView(int i, View old, ViewGroup parent) {
                LinearLayout outer = Info.page(a);
                outer.setPadding(0, 0, 0, a.dp(3));
                if (rows.get(i) instanceof String) {
                    TextView header = Info.title(outer, (String) rows.get(i), 15);
                    header.setTextColor(Info.attr(outer, androidx.appcompat.R.attr.colorPrimary));
                    header.setPadding(a.dp(22), a.dp(20), 0, a.dp(10));
                    return outer;
                }
                Group g = (Group) rows.get(i);
                LinearLayout row = new LinearLayout(a);
                row.setGravity(Gravity.CENTER_VERTICAL);
                row.setPadding(a.dp(16), a.dp(14), a.dp(12), a.dp(14));
                boolean first = rows.get(i - 1) instanceof String;
                boolean last = i + 1 == rows.size() || rows.get(i + 1) instanceof String;
                float up = a.dp(first ? 24 : 4), down = a.dp(last ? 24 : 4);
                GradientDrawable back = new GradientDrawable();
                back.setColor(Info.attr(outer, com.google.android.material.R.attr.colorSurfaceContainerHigh));
                back.setCornerRadii(new float[]{up, up, up, up, down, down, down, down});
                row.setBackground(back);
                ImageView icon = new ImageView(a);
                icon.setImageDrawable(g.app == null ? pm.getDefaultActivityIcon() : g.app.loadIcon(pm));
                row.addView(icon, a.dp(48), a.dp(48));
                LinearLayout words = Info.page(a);
                words.setPadding(a.dp(14), 0, 0, 0);
                String arrow = g.count < 2 ? "" : expanded.contains(g.id) ? "  ▴" : "  ▾";
                Info.title(words, g.count > 1 ? g.label + "  " + g.count + arrow : g.label, 17);
                LinearLayout values = new LinearLayout(a);
                String[] text = {String.format(Locale.US, "%.1f%%", g.cpu), size(a, g.memory),
                        g.disk < 0 ? "—" : size(a, (long) g.disk) + "/s"};
                boolean[] busy = {g.cpu >= 1, g.memory >= 100_000_000, g.disk >= 100_000};
                for (int k = 0; k < 3; k++) {
                    TextView t = Info.title(values, text[k], 14);
                    t.setGravity(Gravity.CENTER);
                    t.setPadding(0, a.dp(5), 0, a.dp(5));
                    if (busy[k]) t.setBackground(pill(a, Info.attr(outer, com.google.android.material.R.attr.colorSecondaryContainer), 10));
                    LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(0, -2, 1);
                    p.rightMargin = a.dp(6);
                    t.setLayoutParams(p);
                }
                words.addView(values, -1, -2);
                if (expanded.contains(g.id)) for (String child : g.children) Info.title(words, child, 12);
                row.addView(words, new LinearLayout.LayoutParams(0, -2, 1));
                outer.addView(row, -1, -2);
                return outer;
            }
        };
        Runnable filter = () -> {
            String query = search.getText().toString().toLowerCase(Locale.ROOT);
            double cpu = 0, disk = 0;
            long memory = 0;
            for (Group g : all) { cpu += g.cpu; memory += g.memory; disk += Math.max(0, g.disk); }
            String[] totals = {"A‑Z\nName", String.format(Locale.US, "%.0f%%\nCPU", cpu),
                    size(a, memory) + "\nMemory", size(a, (long) disk) + "/s\nDisk"};
            for (int k = 0; k < 4; k++) {
                chip[k].setText(totals[k] + (sort[0] == k ? " ↓" : ""));
                chip[k].setBackground(pill(a, Info.attr(page, sort[0] == k
                        ? com.google.android.material.R.attr.colorSecondaryContainer
                        : com.google.android.material.R.attr.colorSurfaceContainerHigh), sort[0] == k ? 28 : 14));
            }
            Comparator<Group> order = sort[0] == 0 ? Comparator.comparing(g -> g.label.toLowerCase(Locale.ROOT))
                    : sort[0] == 1 ? Comparator.comparingDouble(g -> -g.cpu)
                    : sort[0] == 2 ? Comparator.comparingLong(g -> -g.memory) : Comparator.comparingDouble(g -> -g.disk);
            all.sort(order);
            rows.clear();
            String[] sections = {"Apps", "Background", "System"};
            for (int k = 0; k < 3; k++) {
                List<Group> part = new ArrayList<>();
                for (Group g : all)
                    if ((g.app == null ? 2 : g.user ? 0 : 1) == k && (g.label + " " + g.id).toLowerCase(Locale.ROOT).contains(query))
                        part.add(g);
                if (part.isEmpty()) continue;
                rows.add(sections[k] + " · " + part.size());
                rows.addAll(part);
            }
            adapter.notifyDataSetChanged();
        };
        for (int k = 0; k < 4; k++) {
            int index = k;
            chip[k] = Info.title(chips, "", 14);
            chip[k].setPadding(a.dp(12), a.dp(12), a.dp(4), a.dp(12));
            chip[k].setOnClickListener(v -> { sort[0] = index; filter.run(); });
            LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(0, -2, 1);
            p.rightMargin = a.dp(3);
            chip[k].setLayoutParams(p);
        }
        search.addTextChangedListener(new TextWatcher() {
            public void beforeTextChanged(CharSequence c, int x, int y, int z) { }
            public void onTextChanged(CharSequence c, int x, int y, int z) { }
            public void afterTextChanged(Editable e) { filter.run(); }
        });
        ListView list = new ListView(a);
        list.setDivider(null);
        list.setAdapter(adapter);
        page.addView(list, new LinearLayout.LayoutParams(-1, 0, 1));
        list.setOnItemClickListener((p, v, i, id) -> {
            if (!(rows.get(i) instanceof Group)) return;
            String key = ((Group) rows.get(i)).id;
            if (!expanded.remove(key)) expanded.add(key);
            adapter.notifyDataSetChanged();
        });
        list.setOnItemLongClickListener((p, v, i, id) -> {
            if (!(rows.get(i) instanceof Group)) return false;
            Group g = (Group) rows.get(i);
            if (g.app == null || g.id.equals(a.getPackageName())) return true;
            new MaterialAlertDialogBuilder(a).setTitle(g.label).setMessage("Force stop " + g.id + "?")
                    .setNegativeButton("Cancel", null)
                    .setPositiveButton("Force stop", (d, w) -> new Thread(() -> {
                        try { run("am force-stop " + g.id); }
                        catch (IOException e) { a.runOnUiThread(() -> a.toast(e.getMessage())); }
                    }).start()).show();
            return true;
        });

        Dialog dialog = Info.full(a, page);
        dialog.setOnDismissListener(d -> open[0] = false);
        new Thread(() -> {
            Map<String, Double> times = new HashMap<>();
            Map<String, Long> bytes = new HashMap<>();
            long last = 0;
            int cores = Runtime.getRuntime().availableProcessors();
            while (open[0]) {
                if (!paused[0]) try {
                    String output = run("ps -A -o PID,TCNT,TIME+,RSS,NAME; grep -E '^(read|write)_bytes' /proc/[0-9]*/io 2>/dev/null");
                    long now = SystemClock.elapsedRealtime();
                    Map<String, Long> io = new HashMap<>();
                    for (String line : output.split("\n")) {
                        if (!line.startsWith("/proc/")) continue;
                        String[] f = line.split("[/:\\s]+");
                        io.merge(f[2], Long.parseLong(f[f.length - 1]), Long::sum);
                    }
                    Map<String, Group> groups = new HashMap<>();
                    int processes = 0, threads = 0;
                    for (String line : output.split("\n")) {
                        String[] f = line.trim().split("\\s+", 5);
                        if (f.length < 5 || !f[0].matches("\\d+")) continue;
                        double seconds = 0;
                        for (String part : f[2].split(":")) seconds = seconds * 60 + Double.parseDouble(part);
                        String id = f[4].split(":")[0];
                        Group g = groups.get(id);
                        if (g == null) {
                            g = new Group();
                            g.id = g.label = id;
                            g.disk = io.isEmpty() ? -1 : 0;
                            try {
                                g.app = pm.getApplicationInfo(id, 0);
                                g.label = g.app.loadLabel(pm).toString();
                                g.user = pm.getLaunchIntentForPackage(id) != null;
                            } catch (PackageManager.NameNotFoundException ignored) { }
                            groups.put(id, g);
                        }
                        g.count++;
                        processes++;
                        threads += Integer.parseInt(f[1]);
                        long memory = Long.parseLong(f[3]) * 1024;
                        g.memory += memory;
                        g.children.add(f[4] + " · " + f[0] + " · " + size(a, memory));
                        Double old = times.put(f[0], seconds);
                        if (old != null) g.cpu += Math.max(0, seconds - old) * 100000 / (now - last) / cores;
                        Long total = io.get(f[0]), before = total == null ? null : bytes.put(f[0], total);
                        if (before != null) g.disk += Math.max(0, total - before) * 1000.0 / (now - last);
                    }
                    last = now;
                    if (processes == 0) throw new IOException("No access");
                    String summary = processes + " processes · " + threads + " threads";
                    a.runOnUiThread(() -> {
                        status.setText(summary);
                        all.clear();
                        all.addAll(groups.values());
                        filter.run();
                    });
                } catch (IOException | NumberFormatException e) {
                    a.runOnUiThread(() -> status.setText("Needs root or Shizuku access"));
                    return;
                }
                SystemClock.sleep(2000);
            }
        }).start();
    }

    private static TextView button(MainActivity a, LinearLayout bar, String symbol) {
        TextView t = Info.title(bar, symbol, 24);
        t.setPadding(a.dp(14), a.dp(10), a.dp(10), a.dp(10));
        return t;
    }

    private static GradientDrawable pill(MainActivity a, int color, int radius) {
        GradientDrawable d = new GradientDrawable();
        d.setColor(color);
        d.setCornerRadius(a.dp(radius));
        return d;
    }

    private static String size(MainActivity a, long bytes) { return android.text.format.Formatter.formatShortFileSize(a, bytes); }

    static String run(String command) throws IOException {
        java.lang.Process process = Access.start(command, null);
        try (InputStream in = process.getInputStream()) {
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            byte[] buffer = new byte[8192];
            for (int n; (n = in.read(buffer)) > 0; ) out.write(buffer, 0, n);
            return out.toString("UTF-8");
        } finally { process.destroy(); }
    }
}
