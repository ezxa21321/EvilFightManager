package app.twinfiles;

import android.app.Dialog;
import android.content.pm.*;
import android.os.*;
import android.text.*;
import android.view.*;
import android.widget.*;
import com.google.android.material.button.*;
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
        double cpu;
    }

    static void show(MainActivity a) {
        LinearLayout page = Info.page(a);
        Info.title(page, "Processes", 24);
        TextView status = Info.title(page, "Loading…", 13);
        EditText search = new EditText(a);
        search.setHint("Search");
        search.setSingleLine();
        page.addView(search, -1, -2);

        int[] sort = {1};
        boolean[] paused = {false}, open = {true};
        List<Group> all = new ArrayList<>(), shown = new ArrayList<>();
        PackageManager pm = a.getPackageManager();
        BaseAdapter adapter = new BaseAdapter() {
            public int getCount() { return shown.size(); }
            public Object getItem(int i) { return shown.get(i); }
            public long getItemId(int i) { return i; }
            public View getView(int i, View old, ViewGroup parent) {
                LinearLayout row = old != null ? (LinearLayout) old : new LinearLayout(a);
                if (old == null) {
                    row.setGravity(Gravity.CENTER_VERTICAL);
                    row.setPadding(a.dp(8), a.dp(12), a.dp(8), a.dp(12));
                    row.addView(new ImageView(a), a.dp(44), a.dp(44));
                    LinearLayout words = Info.page(a);
                    words.setPadding(a.dp(14), 0, 0, 0);
                    Info.title(words, "", 16);
                    Info.title(words, "", 14);
                    row.addView(words, new LinearLayout.LayoutParams(0, -2, 1));
                }
                Group g = shown.get(i);
                ImageView icon = (ImageView) row.getChildAt(0);
                icon.setImageDrawable(g.app == null ? pm.getDefaultActivityIcon() : g.app.loadIcon(pm));
                LinearLayout words = (LinearLayout) row.getChildAt(1);
                ((TextView) words.getChildAt(0)).setText(g.count > 1 ? g.label + "  " + g.count : g.label);
                ((TextView) words.getChildAt(1)).setText(String.format(Locale.US, "CPU %.1f%%      %s", g.cpu,
                        android.text.format.Formatter.formatShortFileSize(a, g.memory)));
                return row;
            }
        };
        Runnable filter = () -> {
            String query = search.getText().toString().toLowerCase(Locale.ROOT);
            shown.clear();
            for (Group g : all) if ((g.label + " " + g.id).toLowerCase(Locale.ROOT).contains(query)) shown.add(g);
            Comparator<Group> order = sort[0] == 0 ? Comparator.comparing(g -> g.label.toLowerCase(Locale.ROOT))
                    : sort[0] == 1 ? Comparator.comparingDouble(g -> -g.cpu) : Comparator.comparingLong(g -> -g.memory);
            // apps installed by the user come first, then everything else
            Comparator<Group> apps = Comparator.comparingInt(g -> g.app != null && (g.app.flags & ApplicationInfo.FLAG_SYSTEM) == 0 ? 0 : 1);
            shown.sort(apps.thenComparing(order));
            adapter.notifyDataSetChanged();
        };
        search.addTextChangedListener(new TextWatcher() {
            public void beforeTextChanged(CharSequence c, int x, int y, int z) { }
            public void onTextChanged(CharSequence c, int x, int y, int z) { }
            public void afterTextChanged(Editable e) { filter.run(); }
        });

        MaterialButtonToggleGroup group = new MaterialButtonToggleGroup(a);
        group.setSingleSelection(true);
        group.setSelectionRequired(true);
        String[] names = {"Name", "CPU", "Memory", "Pause"};
        for (int i = 0; i < 4; i++) {
            MaterialButton b = new MaterialButton(a, null, com.google.android.material.R.attr.materialButtonOutlinedStyle);
            b.setId(View.generateViewId());
            b.setText(names[i]);
            int index = i;
            if (i < 3) {
                group.addView(b, new LinearLayout.LayoutParams(0, -2, 1));
                if (i == 1) group.check(b.getId());
                b.setOnClickListener(v -> { sort[0] = index; filter.run(); });
            } else {
                b.setOnClickListener(v -> { paused[0] = !paused[0]; b.setText(paused[0] ? "Resume" : "Pause"); });
                page.addView(group, -1, -2);
                page.addView(b, -1, -2);
            }
        }
        ListView list = new ListView(a);
        list.setAdapter(adapter);
        page.addView(list, new LinearLayout.LayoutParams(-1, 0, 1));
        list.setOnItemClickListener((p, v, i, id) -> {
            Group g = shown.get(i);
            if (g.app == null || g.id.equals(a.getPackageName())) return;
            new MaterialAlertDialogBuilder(a).setTitle(g.label).setMessage("Force stop " + g.id + "?")
                    .setNegativeButton("Cancel", null)
                    .setPositiveButton("Force stop", (d, w) -> new Thread(() -> {
                        try { run("am force-stop " + g.id); }
                        catch (IOException e) { a.runOnUiThread(() -> a.toast(e.getMessage())); }
                    }).start()).show();
        });

        Dialog dialog = Info.full(a, page);
        dialog.setOnDismissListener(d -> open[0] = false);
        new Thread(() -> {
            Map<String, Double> before = new HashMap<>();
            long last = 0;
            int cores = Runtime.getRuntime().availableProcessors();
            while (open[0]) {
                if (!paused[0]) try {
                    String output = run("ps -A -o PID,TIME+,RSS,NAME");
                    long now = SystemClock.elapsedRealtime();
                    Map<String, Group> groups = new HashMap<>();
                    int processes = 0;
                    for (String line : output.split("\n")) {
                        String[] f = line.trim().split("\\s+", 4);
                        if (f.length < 4 || !f[0].matches("\\d+")) continue;
                        double seconds = 0;
                        for (String part : f[1].split(":")) seconds = seconds * 60 + Double.parseDouble(part);
                        String id = f[3].split(":")[0];
                        Group g = groups.get(id);
                        if (g == null) {
                            g = new Group();
                            g.id = g.label = id;
                            try {
                                g.app = pm.getApplicationInfo(id, 0);
                                g.label = g.app.loadLabel(pm).toString();
                            } catch (PackageManager.NameNotFoundException ignored) { }
                            groups.put(id, g);
                        }
                        g.count++;
                        processes++;
                        g.memory += Long.parseLong(f[2]) * 1024;
                        Double old = before.put(f[0], seconds);
                        if (old != null && last != 0) g.cpu += Math.max(0, seconds - old) * 100000 / (now - last) / cores;
                    }
                    last = now;
                    if (processes == 0) throw new IOException("No access");
                    String summary = processes + " processes";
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

    private static String run(String command) throws IOException {
        java.lang.Process process = Access.start(command, null);
        try (InputStream in = process.getInputStream()) {
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            byte[] buffer = new byte[8192];
            for (int n; (n = in.read(buffer)) > 0; ) out.write(buffer, 0, n);
            return out.toString("UTF-8");
        } finally { process.destroy(); }
    }
}
