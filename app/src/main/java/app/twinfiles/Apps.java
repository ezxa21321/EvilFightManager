package app.twinfiles;

import android.content.pm.*;
import android.graphics.drawable.Drawable;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ArrayAdapter;
import android.widget.TextView;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import java.io.*;
import java.nio.file.*;
import java.util.*;
import java.util.zip.*;

/** Lists installed apps and saves their APK files. */
final class Apps {
    static void open(MainActivity a, File left, File right) {
        PackageManager pm = a.getPackageManager();
        List<ApplicationInfo> apps = new ArrayList<>();
        List<String> names = new ArrayList<>();
        List<Drawable> icons = new ArrayList<>();
        a.run(() -> {
            List<ApplicationInfo> all = pm.getInstalledApplications(0);
            all.removeIf(i -> (i.flags & ApplicationInfo.FLAG_SYSTEM) != 0);
            all.sort(Comparator.comparing(i -> i.loadLabel(pm).toString(), String.CASE_INSENSITIVE_ORDER));
            for (ApplicationInfo i : all) {
                apps.add(i);
                names.add(i.loadLabel(pm) + "\n" + i.packageName);
                icons.add(i.loadIcon(pm));
            }
        }, () -> new MaterialAlertDialogBuilder(a).setTitle("Installed apps: " + apps.size())
                .setAdapter(rows(a, names, icons), (d, i) -> {
                    String[] places = {"Left pane: " + left.getName(), "Right pane: " + right.getName()};
                    new MaterialAlertDialogBuilder(a).setTitle("Extract to")
                            .setItems(places, (x, where) -> save(a, apps.get(i), where == 0 ? left : right)).show();
                })
                .setPositiveButton("Close", null).show());
    }

    /** A row with the app icon on the left, then its name and package. */
    private static ArrayAdapter<String> rows(MainActivity a, List<String> names, List<Drawable> icons) {
        float density = a.getResources().getDisplayMetrics().density;
        int side = Math.round(40 * density), gap = Math.round(16 * density);
        return new ArrayAdapter<String>(a, android.R.layout.simple_list_item_1, names) {
            @Override public View getView(int position, View old, ViewGroup parent) {
                TextView row = (TextView) super.getView(position, old, parent);
                Drawable icon = icons.get(position);
                icon.setBounds(0, 0, side, side);
                row.setCompoundDrawablesRelative(icon, null, null, null);
                row.setCompoundDrawablePadding(gap);
                row.setTextSize(14);
                row.setPadding(gap, gap / 2, gap, gap / 2);
                return row;
            }
        };
    }

    private static void save(MainActivity a, ApplicationInfo app, File folder) {
        String label = app.loadLabel(a.getPackageManager()).toString().replaceAll("[\\\\/:*?\"<>|]", "_");
        a.run(() -> {
            boolean split = app.splitSourceDirs != null && app.splitSourceDirs.length > 0;
            File out = new File(folder, label + (split ? ".apks" : ".apk"));
            if (out.exists()) throw new IOException("Already exists: " + out.getName());
            if (!split) { Files.copy(new File(app.sourceDir).toPath(), out.toPath()); return; }
            try (ZipOutputStream zip = new ZipOutputStream(Files.newOutputStream(out.toPath()))) {
                List<String> parts = new ArrayList<>(Arrays.asList(app.splitSourceDirs));
                parts.add(0, app.sourceDir);
                for (String part : parts) {
                    zip.putNextEntry(new ZipEntry(new File(part).getName()));
                    Files.copy(new File(part).toPath(), zip);
                }
            }
        });
    }
}
