package app.twinfiles;

import android.content.Intent;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.*;
import android.provider.Settings;
import android.text.InputType;
import android.view.*;
import android.widget.*;
import androidx.appcompat.app.AppCompatActivity;
import com.google.android.material.appbar.MaterialToolbar;
import com.google.android.material.bottomsheet.BottomSheetDialog;
import com.google.android.material.button.MaterialButton;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import java.io.*;
import java.nio.file.*;
import java.util.*;

public class MainActivity extends AppCompatActivity {
    private final Pane[] panes = new Pane[2];
    private final TextView[] paneChips = new TextView[2];
    private MaterialToolbar bar;
    private boolean busy, rootMode, showHidden, askedStorage;
    private int active;
    private Snow snow;
    static final String[] ACCENT_NAMES = {"Wallpaper (Monet)", "Ocean", "Lagoon", "Forest", "Honey", "Clay", "Rose", "Plum", "Iris"};
    private static final int[] ACCENTS = {0, 0xFF4A91B5, 0xFF168C80, 0xFF477B45, 0xFFB77A16, 0xFFB66A4A, 0xFFB65D78, 0xFF895A9C, 0xFF686DB2};
    private final Map<File, Arc.Item> virtual = new HashMap<>();
    private final Set<File> rootDirs = new HashSet<>();
    private final List<String> recentPaths = new ArrayList<>();
    private static final java.util.concurrent.ExecutorService io = java.util.concurrent.Executors.newFixedThreadPool(2);

    private class Pane {
        File root = new File("/");
        File dir = Environment.getExternalStorageDirectory();
        final List<File> files = new ArrayList<>();
        final Deque<File> back = new ArrayDeque<>(), forward = new ArrayDeque<>();
        final BaseAdapter adapter = new BaseAdapter() {
            @Override public int getCount() { return files.size() + 1; }
            @Override public Object getItem(int pos) { return pos; }
            @Override public long getItemId(int pos) { return pos; }
            @Override public View getView(int pos, View old, ViewGroup parent) {
                return row(pos == 0 ? null : files.get(pos - 1));
            }
        };
        ListView list;
        TextView chip;

        View build(int index) {
            LinearLayout col = new LinearLayout(MainActivity.this);
            col.setOrientation(LinearLayout.VERTICAL);

            chip = new TextView(MainActivity.this);
            chip.setSingleLine(true);
            chip.setEllipsize(android.text.TextUtils.TruncateAt.MIDDLE);
            chip.setGravity(Gravity.CENTER_VERTICAL);
            chip.setTextSize(13);
            chip.setTypeface(android.graphics.Typeface.DEFAULT_BOLD);
            chip.setPadding(dp(14), dp(10), dp(14), dp(10));
            chip.setOnClickListener(v -> {
                activate(index);
                goToSheet(index);
            });
            LinearLayout.LayoutParams chipLp = new LinearLayout.LayoutParams(-1, dp(44));
            chipLp.setMargins(dp(4), dp(4), dp(4), dp(6));
            col.addView(chip, chipLp);
            paneChips[index] = chip;

            list = new ListView(MainActivity.this);
            list.setDivider(null);
            list.setSelector(android.R.color.transparent);
            list.setClipToPadding(false);
            list.setPadding(dp(4), dp(2), dp(4), dp(96));
            list.setAdapter(adapter);
            list.setOnTouchListener((v, e) -> { activate(index); return false; });
            list.setOnItemClickListener((parent, v, pos, id) -> {
                activate(index);
                if (pos == 0) up();
                else if (isDir(files.get(pos - 1))) go(files.get(pos - 1));
                else open(files.get(pos - 1), panes[1 - index].dir);
            });
            list.setOnItemLongClickListener((parent, v, pos, id) -> {
                activate(index);
                if (pos > 0) longPress(files.get(pos - 1), panes[1 - index].dir);
                return true;
            });
            col.addView(list, new LinearLayout.LayoutParams(-1, 0, 1));
            return col;
        }

        void go(File target) {
            if (target.equals(dir)) return;
            back.push(dir);
            forward.clear();
            dir = target;
            pushRecent(dir.getPath());
            load();
            animate(1);
        }

        void up() {
            if (dir.equals(root) || dir.getParentFile() == null) go(Environment.getExternalStorageDirectory());
            else go(dir.getParentFile());
        }

        void step(Deque<File> from, Deque<File> to) {
            if (from.isEmpty()) return;
            to.push(dir);
            dir = from.pop();
            load();
            animate(-1);
        }

        void animate(int direction) {
            list.animate().cancel();
            list.setAlpha(0f);
            list.setTranslationX(direction * dp(28));
            list.animate().alpha(1f).translationX(0).setDuration(200)
                    .setInterpolator(new android.view.animation.DecelerateInterpolator());
        }

        void addKnown() {
            String[] names = {};
            if (dir.getPath().equals("/")) names = new String[]{"apex", "data", "dev", "etc", "mnt", "odm",
                    "proc", "product", "sdcard", "storage", "system", "system_ext", "vendor"};
            else if (dir.getPath().equals("/storage")) names = new String[]{"emulated", "self"};
            else if (dir.getPath().equals("/storage/emulated")) names = new String[]{"0"};
            for (String name : names) {
                File f = new File(dir, name);
                if (f.exists()) files.add(f);
            }
            if (names.length == 0) toast("No access to this folder without root");
        }

        private int loadToken;

        void load() {
            final File target = dir;
            final boolean privileged = rootMode;
            final boolean hidden = showHidden;
            final int sort = prefs().getInt("sort", 0);
            final int token = ++loadToken;
            io.execute(() -> {
                List<File> result = new ArrayList<>();
                Map<File, Arc.Item> archiveItems = new HashMap<>();
                Set<File> foundRootDirs = new HashSet<>();
                String error = null;
                try {
                    File archive = privileged ? null : Arc.find(target);
                    if (archive != null) {
                        String at = Arc.inner(archive, target), prefix = at.isEmpty() ? "" : at + "/";
                        for (Map.Entry<String, Arc.Item> e : Arc.list(archive).entrySet()) {
                            String name = e.getKey();
                            if (!name.startsWith(prefix) || name.indexOf('/', prefix.length()) >= 0) continue;
                            File item = new File(archive, name);
                            archiveItems.put(item, e.getValue());
                            result.add(item);
                        }
                    } else if (privileged) {
                        String out = su("cd " + q(target) + " && for f in * .[!.]* ..?*; do [ -e \"$f\" ] || continue; "
                                + "if [ -d \"$f\" ]; then echo \"d$f\"; else echo \"f$f\"; fi; done");
                        for (String line : out.split("\\n")) {
                            if (line.length() < 2) continue;
                            File item = new File(target, line.substring(1));
                            if (line.charAt(0) == 'd') foundRootDirs.add(item);
                            result.add(item);
                        }
                    } else {
                        File[] found = target.listFiles();
                        if (found != null) Collections.addAll(result, found);
                        else if (target.getPath().equals("/")) {
                            for (String name : new String[]{"apex", "data", "dev", "etc", "mnt", "odm", "proc", "product", "sdcard", "storage", "system", "system_ext", "vendor"}) {
                                File item = new File(target, name);
                                if (item.exists()) result.add(item);
                            }
                        } else if (target.getPath().equals("/storage")) {
                            for (String name : new String[]{"emulated", "self"}) { File item = new File(target, name); if (item.exists()) result.add(item); }
                        } else if (target.getPath().equals("/storage/emulated")) {
                            File item = new File(target, "0"); if (item.exists()) result.add(item);
                        }
                    }
                    if (!hidden) result.removeIf(item -> item.getName().startsWith("."));
                    Map<File, Arc.Item> metadata = archiveItems;
                    Comparator<File> order = Comparator.comparing(File::getName, String.CASE_INSENSITIVE_ORDER);
                    if (sort == 1) order = Comparator.comparingLong((File item) -> metadata.containsKey(item) ? metadata.get(item).time : item.lastModified()).reversed().thenComparing(order);
                    if (sort == 2) order = Comparator.comparingLong((File item) -> metadata.containsKey(item) ? metadata.get(item).size : item.length()).reversed().thenComparing(order);
                    result.sort(Comparator.comparing((File item) -> {
                        Arc.Item meta = metadata.get(item);
                        boolean directory = privileged ? foundRootDirs.contains(item) : meta != null ? meta.dir : item.isDirectory();
                        return !directory;
                    }).thenComparing(order));
                } catch (IOException e) { error = e.getMessage(); }
                final String failure = error;
                runOnUiThread(() -> {
                    if (isFinishing() || isDestroyed() || token != loadToken || !target.equals(dir)) return;
                    files.clear();
                    files.addAll(result);
                    virtual.putAll(archiveItems);
                    rootDirs.clear();
                    rootDirs.addAll(foundRootDirs);
                    adapter.notifyDataSetChanged();
                    updateBar();
                    list.setAlpha(0f);
                    list.animate().alpha(1f).setDuration(140)
                            .setInterpolator(new android.view.animation.DecelerateInterpolator());
                    if (failure != null) toast(failure);
                });
            });
        }
    }

    private android.content.SharedPreferences prefs() { return getPreferences(MODE_PRIVATE); }

    int dp(int value) { return Math.round(value * getResources().getDisplayMetrics().density); }

    private int color(int attribute) {
        return com.google.android.material.color.MaterialColors.getColor(this, attribute, 0xFF888888);
    }

    private GradientDrawable pill(int fillColor, int radiusDp, int strokeColor) {
        GradientDrawable d = new GradientDrawable();
        d.setColor(fillColor);
        d.setCornerRadius(dp(radiusDp));
        if (strokeColor != Color.TRANSPARENT) d.setStroke(dp(1), strokeColor);
        return d;
    }

    private void pushRecent(String path) {
        recentPaths.remove(path);
        recentPaths.add(0, path);
        if (recentPaths.size() > 8) recentPaths.remove(recentPaths.size() - 1);
    }

    private View row(File f) {
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.HORIZONTAL);
        card.setGravity(Gravity.CENTER_VERTICAL);
        card.setPadding(dp(10), dp(10), dp(10), dp(10));
        card.setBackground(pill(color(com.google.android.material.R.attr.colorSurfaceContainerLow), 16, Color.TRANSPARENT));

        ImageView icon = new ImageView(this);
        String n = f == null ? "" : f.getName().toLowerCase(Locale.ROOT);
        int image = R.drawable.ic_file, tile = color(com.google.android.material.R.attr.colorSurfaceContainerHigh);
        if (f == null || isDir(f)) {
            image = R.drawable.ic_folder;
            tile = color(com.google.android.material.R.attr.colorPrimaryContainer);
        } else if (n.matches(".*\\.(sh|bash|zsh)")) image = R.drawable.ic_terminal;
        else if (n.matches(".*\\.(prop|properties|txt|md|log|cfg|conf|ini|pdf|docx?|rtf)")) image = R.drawable.ic_doc;
        else if (n.matches(".*\\.(png|jpe?g|webp|gif|bmp|heic|svg)")) image = R.drawable.ic_image;
        else if (n.matches(".*\\.(mp3|wav|ogg|m4a|flac|aac|opus)")) image = R.drawable.ic_audio;
        else if (n.matches(".*\\.(mp4|mkv|webm|3gp|mov)")) image = R.drawable.ic_video;
        else if (n.matches(".*\\.(mcpack|mcaddon|mcworld|mctemplate|zip|jar|rar|cbr|cbz|7z|tar|tgz|tbz2|txz|gz|bz2|xz|aar|war|epub|apks|xapk|arsc)")) image = R.drawable.ic_archive;
        else if (n.endsWith(".apk")) image = R.drawable.ic_apk;
        else if (n.endsWith(".dex")) image = R.drawable.ic_dex;
        else if (n.endsWith(".xml")) image = R.drawable.ic_xml;
        else if (n.matches(".*\\.(java|kt|kts|c|h|hpp|hh|hxx|cpp|cc|cxx|cs|py|js|jsx|ts|tsx|json|css|smali|go|rs|php|rb|swift|dart|lua|sql|gradle|yml|yaml|toml|pro|cmake|mk|glsl|vert|frag)")) image = R.drawable.ic_code;

        // plain files sit in a circle, everything recognised in a rounded square
        icon.setBackground(pill(tile, image == R.drawable.ic_file ? 19 : 12, Color.TRANSPARENT));
        icon.setImageResource(image);
        icon.setColorFilter(f == null || isDir(f)
                ? color(com.google.android.material.R.attr.colorOnPrimaryContainer)
                : color(com.google.android.material.R.attr.colorOnSurface));
        icon.setPadding(dp(8), dp(8), dp(8), dp(8));
        if (!rootMode && f != null && !isDir(f)) Thumbs.load(icon, f);
        card.addView(icon, new LinearLayout.LayoutParams(dp(38), dp(38)));

        LinearLayout text = new LinearLayout(this);
        text.setOrientation(LinearLayout.VERTICAL);
        text.setPadding(dp(10), 0, 0, 0);
        TextView name = new TextView(this);
        name.setText(f == null ? ".." : f.getName());
        name.setTextSize(14);
        name.setMaxLines(2);
        name.setTextColor(color(com.google.android.material.R.attr.colorOnSurface));
        text.addView(name);

        if (f != null) {
            String details = time(f) > 0 && prefs().getBoolean("dates", true)
                    ? new java.text.SimpleDateFormat("MMM d", Locale.US).format(new Date(time(f))) : "";
            if (!isDir(f) && size(f) >= 0) {
                details += (details.isEmpty() ? "" : " · ") + android.text.format.Formatter.formatShortFileSize(this, size(f));
            }
            if (!details.isEmpty()) {
                TextView date = new TextView(this);
                date.setText(details);
                date.setTextSize(11);
                date.setTextColor(color(com.google.android.material.R.attr.colorOnSurfaceVariant));
                text.addView(date);
            }
        }
        card.addView(text, new LinearLayout.LayoutParams(0, -2, 1));

        FrameLayout wrap = new FrameLayout(this);
        wrap.setPadding(0, dp(3), 0, dp(3));
        wrap.addView(card, new FrameLayout.LayoutParams(-1, -2));
        return wrap;
    }

    private void activate(int index) {
        if (active == index) return;
        active = index;
        updateBar();
    }

    private String shortLabel(File dir) {
        if (dir.equals(Environment.getExternalStorageDirectory())) return "Internal storage";
        String n = dir.getName();
        return n.isEmpty() ? "/" : n;
    }

    private void updateBar() {
        if (panes[0] == null || panes[1] == null || panes[0].list == null || panes[1].list == null) return;
        Pane pane = panes[active];
        int folders = 0;
        for (File f : pane.files) if (isDir(f)) folders++;
        String left = shortLabel(panes[0].dir);
        String right = shortLabel(panes[1].dir);
        bar.setTitle(left + "  →  " + right);
        bar.setSubtitle(folders + " folders, " + (pane.files.size() - folders) + " files");

        for (int i = 0; i < 2; i++) {
            boolean sel = i == active;
            TextView chip = paneChips[i];
            if (chip != null) {
                chip.setText(shortLabel(panes[i].dir));
                chip.setBackground(pill(
                        sel ? color(com.google.android.material.R.attr.colorPrimaryContainer)
                            : color(com.google.android.material.R.attr.colorSurfaceContainerHigh),
                        22, Color.TRANSPARENT));
                chip.setTextColor(sel
                        ? color(com.google.android.material.R.attr.colorOnPrimaryContainer)
                        : color(com.google.android.material.R.attr.colorOnSurface));
            }
        }
    }

    @Override protected void attachBaseContext(android.content.Context base) {
        android.content.res.Configuration config = new android.content.res.Configuration(base.getResources().getConfiguration());
        config.fontScale = base.getSharedPreferences("MainActivity", 0).getInt("font", 14) / 14f;
        super.attachBaseContext(base.createConfigurationContext(config));
    }

    @Override protected void onCreate(Bundle state) {
        getDelegate().setLocalNightMode(nightMode(prefs().getInt("theme", 2)));
        super.onCreate(state);
        int accent = prefs().getInt("accent", 0);
        if (accent > 0) com.google.android.material.color.DynamicColors.applyToActivityIfAvailable(this,
                new com.google.android.material.color.DynamicColorsOptions.Builder()
                        .setContentBasedSource(ACCENTS[accent]).build());
        if (prefs().getBoolean("black", false) && (getResources().getConfiguration().uiMode
                & android.content.res.Configuration.UI_MODE_NIGHT_MASK) == android.content.res.Configuration.UI_MODE_NIGHT_YES)
            getTheme().applyStyle(R.style.Black, true);
        showHidden = prefs().getBoolean("hidden", false);
        Access.custom = prefs().getString("su", "");

        LinearLayout screen = new LinearLayout(this);
        screen.setOrientation(LinearLayout.VERTICAL);
        screen.setBackgroundColor(color(com.google.android.material.R.attr.colorSurface));
        screen.setFitsSystemWindows(true);

        bar = new MaterialToolbar(this);
        bar.setTitleTextAppearance(this, com.google.android.material.R.style.TextAppearance_Material3_TitleMedium);
        bar.setSubtitleTextAppearance(this, com.google.android.material.R.style.TextAppearance_Material3_BodySmall);
        bar.setNavigationIcon(R.drawable.ic_menu);
        bar.setNavigationOnClickListener(v -> places());
        bar.getMenu().add("Search").setIcon(R.drawable.ic_search).setOnMenuItemClickListener(i -> {
            if (rootMode) toast("Search is not available in root mode"); else Tools.search(this, panes[active].dir);
            return true;
        }).setShowAsAction(MenuItem.SHOW_AS_ACTION_ALWAYS);
        bar.getMenu().add("Go to path").setOnMenuItemClickListener(i -> { goToSheet(active); return true; });
        bar.getMenu().add("Apps").setOnMenuItemClickListener(i -> { Apps.open(this, panes[0].dir, panes[1].dir); return true; });
        bar.getMenu().add("Settings").setOnMenuItemClickListener(i -> settings());
        bar.getMenu().add("Internal storage").setOnMenuItemClickListener(i -> {
            panes[active].go(Environment.getExternalStorageDirectory());
            return true;
        });
        bar.getMenu().add("Root on/off").setOnMenuItemClickListener(i -> toggleRoot());
        screen.addView(bar);
        bar.setOnClickListener(v -> goToSheet(active));
        barSpace(prefs().getInt("barSpace", 6));

        LinearLayout panesRow = new LinearLayout(this);
        panesRow.setPadding(dp(4), 0, dp(4), 0);
        rootMode = state != null && state.getBoolean("root");
        for (int i = 0; i < 2; i++) {
            panes[i] = new Pane();
            if (rootMode) panes[i].root = new File("/");
            if (state != null) panes[i].dir = new File(state.getString("dir" + i, panes[i].dir.getPath()));
            panesRow.addView(panes[i].build(i), new LinearLayout.LayoutParams(0, -1, 1));
        }
        screen.addView(panesRow, new LinearLayout.LayoutParams(-1, 0, 1));

        // Floating MD3 dock
        LinearLayout dock = new LinearLayout(this);
        dock.setGravity(Gravity.CENTER_VERTICAL);
        dock.setPadding(dp(12), dp(8), dp(12), dp(8));
        android.graphics.drawable.GradientDrawable panel = new android.graphics.drawable.GradientDrawable();
        panel.setColor(color(com.google.android.material.R.attr.colorSurfaceContainerHigh));
        panel.setCornerRadii(new float[]{dp(28), dp(28), dp(28), dp(28), 0, 0, 0, 0});
        dock.setBackground(panel);
        dock.setElevation(dp(6));

        int[] icons = {R.drawable.ic_back, R.drawable.ic_forward, R.drawable.ic_add, R.drawable.ic_swap, R.drawable.ic_up};
        String[] labels = {"Back", "Next", "New", "Sync", "Up"};
        Runnable[] taps = {
                () -> panes[active].step(panes[active].back, panes[active].forward),
                () -> panes[active].step(panes[active].forward, panes[active].back),
                this::create,
                () -> panes[1 - active].go(panes[active].dir),
                () -> panes[active].up()};
        for (int i = 0; i < icons.length; i++) {
            boolean primary = i == 2;
            MaterialButton btn = new MaterialButton(this, null, primary
                    ? com.google.android.material.R.attr.materialIconButtonFilledStyle
                    : com.google.android.material.R.attr.materialIconButtonStyle);
            btn.setIconResource(icons[i]);
            btn.setIconPadding(0);
            btn.setIconGravity(MaterialButton.ICON_GRAVITY_TEXT_START);
            btn.setPadding(0, 0, 0, 0);
            btn.setGravity(Gravity.CENTER);
            btn.setContentDescription(labels[i]);
            final Runnable tap = taps[i];
            btn.setOnClickListener(v -> {
                v.animate().scaleX(0.82f).scaleY(0.82f).setDuration(80)
                        .withEndAction(() -> v.animate().scaleX(1f).scaleY(1f).setDuration(120));
                tap.run();
            });
            FrameLayout slot = new FrameLayout(this);
            slot.addView(btn, new FrameLayout.LayoutParams(dp(primary ? 64 : 48), dp(48), Gravity.CENTER));
            dock.addView(slot, new LinearLayout.LayoutParams(0, dp(56), 1));
        }

        FrameLayout stage = new FrameLayout(this);
        stage.addView(screen);
        FrameLayout.LayoutParams dockLp = new FrameLayout.LayoutParams(-1, -2, Gravity.BOTTOM);
                stage.addView(dock, dockLp);

        snow = new Snow(this, dock);
        snow.setVisibility(prefs().getBoolean("snow", true) ? View.VISIBLE : View.GONE);
        stage.addView(snow);
        new IslandView(this).attach(screen);
        setContentView(stage);
        showLoadingOverlay(stage, dock);

        if (state == null) requestAccess();
        getOnBackPressedDispatcher().addCallback(this, new androidx.activity.OnBackPressedCallback(true) {
            private long lastPress;
            @Override public void handleOnBackPressed() {
                                Pane pane = panes[active];
                if (!pane.back.isEmpty()) pane.step(pane.back, pane.forward);
                else if (!pane.dir.equals(Environment.getExternalStorageDirectory()) && pane.dir.getParentFile() != null) {
                    pane.dir = pane.dir.getParentFile();
                    pane.load();
                    pane.animate(-1);
                } else if (System.currentTimeMillis() - lastPress < 2000) finish();
                else {
                    lastPress = System.currentTimeMillis();
                    toast("Press back again to exit");
                }
            }
        });
    }

    /** Short, non-blocking startup animation. Falls back safely if the GIF cannot be decoded. */
    private void showLoadingOverlay(FrameLayout stage, View dock) {
        // Keep the app dock out of the loading screen; restore it when the overlay is gone.
        dock.setVisibility(View.GONE);
        final android.view.Window window = getWindow();
        final int oldStatusBarColor = window.getStatusBarColor();
        final int oldNavigationBarColor = window.getNavigationBarColor();
        final int oldSystemUiVisibility = window.getDecorView().getSystemUiVisibility();
        window.setStatusBarColor(Color.WHITE);
        window.setNavigationBarColor(Color.WHITE);
        window.getDecorView().setSystemUiVisibility(
                oldSystemUiVisibility | View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR
                        | View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR);
        FrameLayout overlay = new FrameLayout(this);
        overlay.setBackgroundColor(Color.WHITE);
        overlay.setClickable(true);
        overlay.setFocusable(true);

        ImageView image = new ImageView(this);
        image.setScaleType(ImageView.ScaleType.FIT_CENTER);
        FrameLayout.LayoutParams imageLp = new FrameLayout.LayoutParams(
                dp(300), dp(300), Gravity.CENTER);
        overlay.addView(image, imageLp);
        stage.addView(overlay, new FrameLayout.LayoutParams(-1, -1));

        try {
            android.graphics.drawable.Drawable drawable =
                    android.graphics.ImageDecoder.decodeDrawable(
                            android.graphics.ImageDecoder.createSource(getResources(), R.drawable.loading));
            image.setImageDrawable(drawable);
            if (drawable instanceof android.graphics.drawable.AnimatedImageDrawable) {
                android.graphics.drawable.AnimatedImageDrawable animated =
                        (android.graphics.drawable.AnimatedImageDrawable) drawable;
                animated.setRepeatCount(android.graphics.drawable.AnimatedImageDrawable.REPEAT_INFINITE);
                animated.start();
            }
        } catch (Exception ignored) {
            // Keep the app usable even if an image decoder/resource fails.
        }

        new Handler(Looper.getMainLooper()).postDelayed(() -> {
            overlay.animate().alpha(0f).setDuration(260).withEndAction(() -> {
                if (overlay.getParent() == stage) stage.removeView(overlay);
                dock.setVisibility(View.VISIBLE);
                window.setStatusBarColor(oldStatusBarColor);
                window.setNavigationBarColor(oldNavigationBarColor);
                window.getDecorView().setSystemUiVisibility(oldSystemUiVisibility);
            }).start();
        }, 2200);
    }

    /** MD3 "Go to" bottom sheet with breadcrumbs, path input, storage bar, bookmarks & recent. */
    private void goToSheet(int paneIndex) {
        BottomSheetDialog dialog = new BottomSheetDialog(this);
        ScrollView scroll = new ScrollView(this);
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(dp(20), dp(12), dp(20), dp(28));
        scroll.addView(root);

        View handle = new View(this);
        handle.setBackground(pill(color(com.google.android.material.R.attr.colorOutlineVariant), 4, Color.TRANSPARENT));
        LinearLayout.LayoutParams hLp = new LinearLayout.LayoutParams(dp(40), dp(4));
        hLp.gravity = Gravity.CENTER_HORIZONTAL;
        hLp.bottomMargin = dp(16);
        root.addView(handle, hLp);

        TextView title = new TextView(this);
        title.setText("Go to");
        title.setTextSize(24);
        title.setTypeface(android.graphics.Typeface.DEFAULT_BOLD);
        title.setTextColor(color(com.google.android.material.R.attr.colorOnSurface));
        root.addView(title);

        HorizontalScrollView crumbsScroll = new HorizontalScrollView(this);
        LinearLayout crumbs = new LinearLayout(this);
        crumbs.setOrientation(LinearLayout.HORIZONTAL);
        crumbs.setPadding(0, dp(12), 0, dp(12));
        List<File> chain = new ArrayList<>();
        for (File cur = panes[paneIndex].dir; cur != null; cur = cur.getParentFile()) chain.add(cur);
        Collections.reverse(chain);
        for (int i = 0; i < chain.size(); i++) {
            File f = chain.get(i);
            TextView c = new TextView(this);
            c.setText(f.getPath().equals("/") ? "/" : shortLabel(f));
            c.setTextSize(13);
            c.setPadding(dp(14), dp(8), dp(14), dp(8));
            boolean last = i == chain.size() - 1;
            c.setBackground(pill(last ? color(com.google.android.material.R.attr.colorPrimaryContainer)
                    : color(com.google.android.material.R.attr.colorSurfaceContainerHigh), 20, Color.TRANSPARENT));
            c.setTextColor(last ? color(com.google.android.material.R.attr.colorOnPrimaryContainer)
                    : color(com.google.android.material.R.attr.colorOnSurface));
            c.setOnClickListener(v -> { active = paneIndex; panes[paneIndex].go(f); dialog.dismiss(); });
            LinearLayout.LayoutParams cLp = new LinearLayout.LayoutParams(-2, -2);
            if (i > 0) cLp.setMarginStart(dp(8));
            crumbs.addView(c, cLp);
        }
        crumbsScroll.addView(crumbs);
        root.addView(crumbsScroll);

        LinearLayout pathRow = new LinearLayout(this);
        pathRow.setGravity(Gravity.CENTER_VERTICAL);
        pathRow.setPadding(dp(16), dp(6), dp(8), dp(6));
        pathRow.setBackground(pill(Color.TRANSPARENT, 16, color(com.google.android.material.R.attr.colorOutline)));
        EditText pathInput = new EditText(this);
        pathInput.setSingleLine(true);
        pathInput.setBackground(null);
        pathInput.setText(panes[paneIndex].dir.getPath());
        pathInput.setTextColor(color(com.google.android.material.R.attr.colorOnSurface));
        pathRow.addView(pathInput, new LinearLayout.LayoutParams(0, -2, 1));
        MaterialButton goBtn = new MaterialButton(this, null, com.google.android.material.R.attr.materialIconButtonFilledStyle);
        goBtn.setIconResource(R.drawable.ic_forward);
        goBtn.setOnClickListener(v -> { active = paneIndex; openPath(pathInput.getText().toString().trim()); dialog.dismiss(); });
        pathRow.addView(goBtn);
        root.addView(pathRow);

        try {
            StatFs stat = new StatFs(panes[paneIndex].dir.getPath());
            long total = stat.getTotalBytes(), used = total - stat.getAvailableBytes();
            LinearLayout st = sheetCard(root);
            TextView sTitle = new TextView(this);
            sTitle.setText("Internal storage");
            sTitle.setTypeface(android.graphics.Typeface.DEFAULT_BOLD);
            sTitle.setTextColor(color(com.google.android.material.R.attr.colorOnSurface));
            st.addView(sTitle);
            TextView sSub = new TextView(this);
            sSub.setText(String.format(Locale.US, "%.0f GB of %.0f GB used", used / 1e9, total / 1e9));
            sSub.setTextColor(color(com.google.android.material.R.attr.colorOnSurfaceVariant));
            st.addView(sSub);
            ProgressBar barView = new ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal);
            barView.setMax(1000);
            barView.setProgress(total > 0 ? (int) (used * 1000 / total) : 0);
            barView.setProgressTintList(android.content.res.ColorStateList.valueOf(color(com.google.android.material.R.attr.colorPrimary)));
            LinearLayout.LayoutParams pLp = new LinearLayout.LayoutParams(-1, dp(10));
            pLp.topMargin = dp(8);
            st.addView(barView, pLp);
            st.setOnClickListener(v -> { active = paneIndex; panes[paneIndex].go(Environment.getExternalStorageDirectory()); dialog.dismiss(); });
        } catch (IllegalArgumentException ignored) { }

        Set<String> pins = prefs().getStringSet("pins", new HashSet<>());
        if (!pins.isEmpty()) {
            sectionLabel(root, "Bookmarks");
            for (String p : pins) {
                File f = new File(p);
                LinearLayout row = sheetCard(root);
                addSheetText(row, f.getName(), f.getParent());
                row.setOnClickListener(v -> { active = paneIndex; panes[paneIndex].go(f); dialog.dismiss(); });
            }
        }

        if (!recentPaths.isEmpty()) {
            sectionLabel(root, "Recent");
            for (String p : recentPaths) {
                File f = new File(p);
                LinearLayout row = sheetCard(root);
                addSheetText(row, shortLabel(f), p);
                row.setOnClickListener(v -> { active = paneIndex; panes[paneIndex].go(f); dialog.dismiss(); });
            }
        }

        dialog.setContentView(scroll);
        dialog.show();
    }

    private void scriptSheet(File sh, File otherDir) {
        BottomSheetDialog dialog = new BottomSheetDialog(this);
        ScrollView scroll = new ScrollView(this);
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(dp(20), dp(12), dp(20), dp(28));
        scroll.addView(root);

        View handle = new View(this);
        handle.setBackground(pill(color(com.google.android.material.R.attr.colorOutlineVariant), 4, Color.TRANSPARENT));
        LinearLayout.LayoutParams hLp = new LinearLayout.LayoutParams(dp(40), dp(4));
        hLp.gravity = Gravity.CENTER_HORIZONTAL;
        hLp.bottomMargin = dp(16);
        root.addView(handle, hLp);

        LinearLayout head = new LinearLayout(this);
        head.setGravity(Gravity.CENTER_VERTICAL);
        ImageView ic = new ImageView(this);
        ic.setImageResource(R.drawable.ic_code);
        ic.setBackground(pill(color(com.google.android.material.R.attr.colorSurfaceContainerHigh), 14, Color.TRANSPARENT));
        ic.setColorFilter(color(com.google.android.material.R.attr.colorOnSurface));
        ic.setPadding(dp(12), dp(12), dp(12), dp(12));
        head.addView(ic, new LinearLayout.LayoutParams(dp(56), dp(56)));
        LinearLayout ht = new LinearLayout(this);
        ht.setOrientation(LinearLayout.VERTICAL);
        ht.setPadding(dp(14), 0, 0, 0);
        TextView name = new TextView(this);
        name.setText(sh.getName());
        name.setTextSize(20);
        name.setTypeface(android.graphics.Typeface.DEFAULT_BOLD);
        name.setTextColor(color(com.google.android.material.R.attr.colorOnSurface));
        ht.addView(name);
        TextView sub = new TextView(this);
        sub.setText("Shell script · " + android.text.format.Formatter.formatShortFileSize(this, sh.length()));
        sub.setTextColor(color(com.google.android.material.R.attr.colorOnSurfaceVariant));
        ht.addView(sub);
        head.addView(ht);
        root.addView(head);

        final boolean[] inBg = {false};
        LinearLayout modeRow = new LinearLayout(this);
        modeRow.setPadding(0, dp(16), 0, dp(8));
        MaterialButton termBtn = new MaterialButton(this);
        termBtn.setText("In the terminal");
        termBtn.setCornerRadius(dp(24));
        MaterialButton bgBtn = new MaterialButton(this);
        bgBtn.setText("In the background");
        bgBtn.setCornerRadius(dp(24));
        Runnable syncMode = () -> {
            int p = color(com.google.android.material.R.attr.colorPrimary);
            int op = color(com.google.android.material.R.attr.colorOnPrimary);
            int c = color(com.google.android.material.R.attr.colorSurfaceContainerHigh);
            int oc = color(com.google.android.material.R.attr.colorOnSurface);
            termBtn.setBackgroundTintList(android.content.res.ColorStateList.valueOf(inBg[0] ? c : p));
            termBtn.setTextColor(inBg[0] ? oc : op);
            bgBtn.setBackgroundTintList(android.content.res.ColorStateList.valueOf(inBg[0] ? p : c));
            bgBtn.setTextColor(inBg[0] ? op : oc);
        };
        syncMode.run();
        termBtn.setOnClickListener(v -> { inBg[0] = false; syncMode.run(); });
        bgBtn.setOnClickListener(v -> { inBg[0] = true; syncMode.run(); });
        LinearLayout.LayoutParams mLp = new LinearLayout.LayoutParams(0, dp(52), 1);
        mLp.setMarginEnd(dp(6));
        modeRow.addView(termBtn, mLp);
        modeRow.addView(bgBtn, new LinearLayout.LayoutParams(0, dp(52), 1));
        root.addView(modeRow);

        EditText args = new EditText(this);
        args.setHint("Arguments");
        args.setSingleLine(true);
        LinearLayout.LayoutParams aLp = new LinearLayout.LayoutParams(-1, -2);
        aLp.topMargin = dp(10);

        EditText vars = new EditText(this);
        vars.setHint("Variables");
        vars.setSingleLine(true);

        MaterialButton runBtn = new MaterialButton(this);
        runBtn.setText("Run");
        runBtn.setCornerRadius(dp(24));
        runBtn.setBackgroundTintList(android.content.res.ColorStateList.valueOf(color(com.google.android.material.R.attr.colorPrimary)));
        runBtn.setTextColor(color(com.google.android.material.R.attr.colorOnPrimary));
        LinearLayout.LayoutParams rLp = new LinearLayout.LayoutParams(-1, dp(54));
        rLp.topMargin = dp(8);
        runBtn.setOnClickListener(v -> {
            dialog.dismiss();
            runScript(sh, args.getText().toString(), vars.getText().toString(), false, !inBg[0]);
        });
        root.addView(runBtn, rLp);

        LinearLayout two = new LinearLayout(this);
        two.setPadding(0, dp(8), 0, dp(12));
        MaterialButton rootRun = new MaterialButton(this, null, com.google.android.material.R.attr.materialButtonOutlinedStyle);
        rootRun.setText("Run as root");
        rootRun.setCornerRadius(dp(24));
        rootRun.setOnClickListener(v -> {
            dialog.dismiss();
            runScript(sh, args.getText().toString(), vars.getText().toString(), true, !inBg[0]);
        });
        MaterialButton editBtn = new MaterialButton(this, null, com.google.android.material.R.attr.materialButtonOutlinedStyle);
        editBtn.setText("Edit");
        editBtn.setCornerRadius(dp(24));
        editBtn.setOnClickListener(v -> { dialog.dismiss(); edit(sh, sh); });
        LinearLayout.LayoutParams tLp = new LinearLayout.LayoutParams(0, dp(50), 1);
        tLp.setMarginEnd(dp(6));
        two.addView(rootRun, tLp);
        two.addView(editBtn, new LinearLayout.LayoutParams(0, dp(50), 1));
        root.addView(two);

        LinearLayout adv = sheetCard(root);
        addSheetText(adv, "Advanced", sh.getParent() == null ? "" : shortLabel(sh.getParentFile()));
        root.addView(args, aLp);
        root.addView(vars);

        LinearLayout work = sheetCard(root);
        addSheetText(work, "Working folder", sh.getParent() == null ? "" : sh.getParent());

        dialog.setContentView(scroll);
        dialog.show();
    }

    /** Runs a .sh file in the terminal window or in the background with its output in a dialog. */
    private void runScript(File sh, String args, String vars, boolean asRoot, boolean inTerminal) {
        File script = sh;
        try {
            // sh cannot execute Windows line endings, so such a file is run from a cleaned copy
            if (sh.canRead() && sh.length() < 2_000_000) {
                String body = new String(Files.readAllBytes(sh.toPath()), java.nio.charset.StandardCharsets.ISO_8859_1);
                if (body.indexOf('\r') >= 0) {
                    script = new File(getExternalCacheDir(), sh.getName());
                    Files.write(script.toPath(), body.replace("\r", "").getBytes(java.nio.charset.StandardCharsets.ISO_8859_1));
                }
            }
        } catch (IOException e) { toast(e.getMessage()); return; }
        String command = (vars.trim().isEmpty() ? "" : vars.trim() + " ") + "sh " + q(script) + " " + args.trim();
        if (inTerminal) {
            Term.open(this, sh.getParentFile(), asRoot, command);
            return;
        }
        toast("Running " + sh.getName() + "…");
        new Thread(() -> {
            String out = exec(command, new File[]{sh.getParentFile()}, asRoot);
            runOnUiThread(() -> {
                if (isDestroyed()) return;
                new MaterialAlertDialogBuilder(this).setTitle("Output")
                        .setMessage(out).setPositiveButton("Close", null).show();
                reload();
            });
        }).start();
    }

    private void detailsSheet(File f, File otherDir) {
        BottomSheetDialog dialog = new BottomSheetDialog(this);
        ScrollView scroll = new ScrollView(this);
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(dp(20), dp(12), dp(20), dp(28));
        scroll.addView(root);

        View handle = new View(this);
        handle.setBackground(pill(color(com.google.android.material.R.attr.colorOutlineVariant), 4, Color.TRANSPARENT));
        LinearLayout.LayoutParams hLp = new LinearLayout.LayoutParams(dp(40), dp(4));
        hLp.gravity = Gravity.CENTER_HORIZONTAL;
        hLp.bottomMargin = dp(16);
        root.addView(handle, hLp);

        TextView title = new TextView(this);
        title.setText(f.getName());
        title.setTextSize(22);
        title.setTypeface(android.graphics.Typeface.DEFAULT_BOLD);
        title.setTextColor(color(com.google.android.material.R.attr.colorOnSurface));
        root.addView(title);

        TextView sub = new TextView(this);
        sub.setText(isDir(f) ? "Folder" : android.text.format.Formatter.formatShortFileSize(this, size(f)));
        sub.setTextColor(color(com.google.android.material.R.attr.colorOnSurfaceVariant));
        root.addView(sub);

        LinearLayout detailsBox = new LinearLayout(this);
        detailsBox.setOrientation(LinearLayout.VERTICAL);
        detailsBox.setPadding(0, dp(12), 0, 0);
        LinearLayout folderCard = sheetCard(detailsBox);
        addSheetText(folderCard, "Folder", f.getParent() == null ? "/" : f.getParent());
        LinearLayout sizeCard = sheetCard(detailsBox);
        addSheetText(sizeCard, "Size", isDir(f) ? "Folder" : size(f) + " bytes");
        if (time(f) > 0) {
            LinearLayout modCard = sheetCard(detailsBox);
            addSheetText(modCard, "Modified", new java.text.SimpleDateFormat("MMM d, yyyy, h:mm a", Locale.US).format(new Date(time(f))));
        }

        LinearLayout permsBox = new LinearLayout(this);
        permsBox.setOrientation(LinearLayout.VERTICAL);
        permsBox.setPadding(0, dp(12), 0, 0);
        permsBox.setVisibility(View.GONE);
        LinearLayout info = new LinearLayout(this);
        info.setPadding(dp(16), dp(14), dp(16), dp(14));
        info.setBackground(pill(color(com.google.android.material.R.attr.colorSecondaryContainer), 18, Color.TRANSPARENT));
        TextView infoTxt = new TextView(this);
        infoTxt.setText("Shared storage has no permissions of its own. Use root mode for POSIX chmod changes.");
        infoTxt.setTextColor(color(com.google.android.material.R.attr.colorOnSecondaryContainer));
        info.addView(infoTxt);
        permsBox.addView(info);

        LinearLayout octCard = sheetCard(permsBox);
        EditText octal = new EditText(this);
        octal.setHint("Octal code (e.g. 0644)");
        octal.setInputType(InputType.TYPE_CLASS_NUMBER);
        octal.setBackground(null);
        octCard.addView(octal);
        MaterialButton applyPerm = new MaterialButton(this);
        applyPerm.setText("Apply chmod (root)");
        applyPerm.setCornerRadius(dp(20));
        LinearLayout.LayoutParams apLp = new LinearLayout.LayoutParams(-1, dp(48));
        apLp.topMargin = dp(10);
        applyPerm.setOnClickListener(v -> {
            String code = octal.getText().toString().trim();
            if (code.isEmpty()) return;
            run(() -> su("chmod " + q(new File(code)).replace("'", "") + " " + q(f)));
            dialog.dismiss();
        });
        permsBox.addView(applyPerm, apLp);

        LinearLayout tabs = new LinearLayout(this);
        tabs.setPadding(0, dp(14), 0, dp(4));
        MaterialButton dTab = new MaterialButton(this);
        dTab.setText("Details");
        dTab.setCornerRadius(dp(20));
        MaterialButton pTab = new MaterialButton(this);
        pTab.setText("Permissions");
        pTab.setCornerRadius(dp(20));
        Runnable showDetails = () -> {
            detailsBox.setVisibility(View.VISIBLE);
            permsBox.setVisibility(View.GONE);
            dTab.setBackgroundTintList(android.content.res.ColorStateList.valueOf(color(com.google.android.material.R.attr.colorPrimaryContainer)));
            pTab.setBackgroundTintList(android.content.res.ColorStateList.valueOf(color(com.google.android.material.R.attr.colorSurfaceContainerHigh)));
        };
        Runnable showPerms = () -> {
            detailsBox.setVisibility(View.GONE);
            permsBox.setVisibility(View.VISIBLE);
            pTab.setBackgroundTintList(android.content.res.ColorStateList.valueOf(color(com.google.android.material.R.attr.colorPrimaryContainer)));
            dTab.setBackgroundTintList(android.content.res.ColorStateList.valueOf(color(com.google.android.material.R.attr.colorSurfaceContainerHigh)));
        };
        dTab.setOnClickListener(v -> showDetails.run());
        pTab.setOnClickListener(v -> showPerms.run());
        LinearLayout.LayoutParams tabLp = new LinearLayout.LayoutParams(0, dp(46), 1);
        tabLp.setMarginEnd(dp(8));
        tabs.addView(dTab, tabLp);
        tabs.addView(pTab, new LinearLayout.LayoutParams(0, dp(46), 1));
        root.addView(tabs);
        root.addView(detailsBox);
        root.addView(permsBox);
        showDetails.run();

        MaterialButton more = new MaterialButton(this, null, com.google.android.material.R.attr.materialButtonOutlinedStyle);
        more.setText("File actions (Copy / Move / Rename / Delete)");
        more.setCornerRadius(dp(20));
        LinearLayout.LayoutParams mLp = new LinearLayout.LayoutParams(-1, dp(48));
        mLp.topMargin = dp(14);
        more.setOnClickListener(v -> { dialog.dismiss(); actions(f, otherDir); });
        root.addView(more, mLp);

        dialog.setContentView(scroll);
        dialog.show();
    }

    private LinearLayout sheetCard(LinearLayout parent) {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(dp(16), dp(14), dp(16), dp(14));
        box.setBackground(pill(color(com.google.android.material.R.attr.colorSurfaceContainerHigh), 18, Color.TRANSPARENT));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
        lp.topMargin = dp(10);
        parent.addView(box, lp);
        return box;
    }

    private void sectionLabel(LinearLayout parent, String text) {
        TextView tv = new TextView(this);
        tv.setText(text);
        tv.setTextSize(13);
        tv.setTypeface(android.graphics.Typeface.DEFAULT_BOLD);
        tv.setTextColor(color(com.google.android.material.R.attr.colorOnSurfaceVariant));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
        lp.topMargin = dp(16);
        parent.addView(tv, lp);
    }

    private void addSheetText(LinearLayout box, String title, String subtitle) {
        TextView t = new TextView(this);
        t.setText(title);
        t.setTextSize(14);
        t.setTypeface(android.graphics.Typeface.DEFAULT_BOLD);
        t.setTextColor(color(com.google.android.material.R.attr.colorOnSurface));
        box.addView(t);
        if (subtitle != null && !subtitle.isEmpty()) {
            TextView s = new TextView(this);
            s.setText(subtitle);
            s.setTextSize(12);
            s.setTextColor(color(com.google.android.material.R.attr.colorOnSurfaceVariant));
            box.addView(s);
        }
    }

    @Override protected void onSaveInstanceState(Bundle state) {
        super.onSaveInstanceState(state);
        state.putBoolean("root", rootMode);
        for (int i = 0; i < 2; i++) state.putString("dir" + i, panes[i].dir.getPath());
    }

    static int nightMode(int choice) { return choice == 0 ? -1 : choice == 1 ? 1 : 2; }

    private void places() { goToSheet(active); }

    private void create() {
        File parent = panes[active].dir;
        new MaterialAlertDialogBuilder(this).setTitle("New").setItems(new String[]{"Folder", "File"}, (d, i) -> {
            if (i == 0) newFolder(parent);
            else ask("File name", "", name -> run(() -> {
                File f = new File(parent, name);
                if (rootMode) su("[ ! -e " + q(f) + " ] && touch " + q(f)); else Files.createFile(f.toPath());
            }));
        }).show();
    }

    @Override protected void onResume() {
        super.onResume();
        if (Build.VERSION.SDK_INT >= 30) {
            if (!Environment.isExternalStorageManager())
                startActivity(new Intent(Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION,
                        Uri.parse("package:" + getPackageName())));
        } else if (!askedStorage && checkSelfPermission(android.Manifest.permission.WRITE_EXTERNAL_STORAGE)
                != android.content.pm.PackageManager.PERMISSION_GRANTED) {
            askedStorage = true;
            requestPermissions(new String[]{android.Manifest.permission.WRITE_EXTERNAL_STORAGE}, 1);
        }
        reload();
    }

    @Override public void onRequestPermissionsResult(int code, String[] permissions, int[] results) {
        super.onRequestPermissionsResult(code, permissions, results);
        reload();
    }

    private void openPath(String text) {
        if (!text.startsWith("/")) { toast("The path must start with /"); return; }
        File target = new File(text);
        boolean packed = !rootMode && Arc.find(target) != null;
        if (rootMode) {
            try {
                String kind = su("if [ -d " + q(target) + " ]; then echo d; elif [ -e " + q(target) + " ]; then echo f; fi").trim();
                if (kind.equals("d")) panes[active].go(target);
                else if (kind.equals("f")) { panes[active].go(target.getParentFile()); open(target, panes[1 - active].dir); }
                else toast("Path not found");
            } catch (IOException e) { toast(e.getMessage()); }
        } else if (target.isDirectory() || packed) panes[active].go(target);
        else if (target.isFile()) { panes[active].go(target.getParentFile()); open(target, panes[1 - active].dir); }
        else toast("Path not found or no access");
    }

    void reload() { for (Pane p : panes) p.load(); }

    private void actions(File src, File otherDir) {
        List<String> items = new ArrayList<>(Arrays.asList("Copy →", "Move →", "Rename", "Delete", "Compress →", "Details & permissions"));
        String kind = src.getName().toLowerCase(Locale.ROOT);
        if (!rootMode && src.equals(Arc.find(src))) {
            items.add("Extract →");
            if (kind.matches(".*\\.(apk|apks|xapk)")) items.add("Install");
            if (kind.endsWith(".apk")) items.add("Sign");
        }
        if (!rootMode && src.isFile()) items.add(kind.endsWith(".age") ? "Decrypt" : "Encrypt");
        new MaterialAlertDialogBuilder(this).setTitle(src.getName()).setItems(items.toArray(new String[0]), (d, which) -> {
            if (which == 5) { detailsSheet(src, otherDir); return; }
            if (which >= 6) {
                String choice = items.get(which);
                if (choice.endsWith("crypt")) Screens.age(this, src, otherDir, choice.equals("Encrypt"));
                else if (choice.equals("Install")) install(src);
                else if (choice.equals("Sign")) Tools.sign(this, src);
                else run(() -> {
                    File out = new File(otherDir, src.getName() + "_files");
                    if (out.exists()) throw new IOException("Already exists: " + out.getName());
                    Arc.unlock(src);
                    Files.createDirectory(out.toPath());
                    Arc.extract(src, "", out);
                });
                return;
            }
            File target = new File(otherDir, src.getName());
            if (rootMode && which != 2 && which != 3) {
                if (which == 4) toast("ZIP is not supported in root mode");
                else run(() -> transfer(src, target, which == 1));
                return;
            }
            if (which == 0) run(() -> copy(src, target));
            if (which == 1) run(() -> { copy(src, target); delete(src); });
            if (which == 2) ask("New name", src.getName(), name ->
                    run(() -> {
                        File to = new File(src.getParentFile(), name);
                        if (rootMode) transfer(src, to, true); else Files.move(src.toPath(), to.toPath());
                    }));
            if (which == 3) new MaterialAlertDialogBuilder(this)
                    .setMessage("Delete " + src.getName() + " permanently?")
                    .setNegativeButton("Cancel", null)
                    .setPositiveButton("Delete", (x, y) -> run(() -> {
                        if (!rootMode) { delete(src); return; }
                        if (src.getParent().equals("/")) throw new IOException("Cannot delete a system folder");
                        su("rm -rf -- " + q(src));
                    })).show();
            if (which == 4) Pack.choose(this, src, otherDir);
        }).show();
    }

    private void open(File f, File otherDir) {
        if (!rootMode && ImageViewer.isImage(f.getName())) {
            List<File> images = new ArrayList<>();
            for (File other : panes[active].files)
                if (ImageViewer.isImage(other.getName()) && !isDir(other)) images.add(other);
            if (!images.contains(f)) images = new ArrayList<>(Collections.singletonList(f));
            new ImageViewer(this, images, images.indexOf(f), otherDir);
            return;
        }
        if (!rootMode && f.isFile() && f.getName().toLowerCase(Locale.ROOT).endsWith(".age")) {
            Screens.age(this, f, otherDir, false);
            return;
        }
        File archive = rootMode ? null : Arc.find(f);
        if (archive != null) {
            if (!archive.equals(f)) openInside(archive, f, otherDir);
            else if (f.getName().toLowerCase(Locale.ROOT).matches(".*\\.(apk|apks|xapk)"))
                Installer.open(this, f, () -> panes[active].go(f));
            else panes[active].go(f);
            return;
        }
        String n = f.getName().toLowerCase(Locale.ROOT);
        if (rootMode) {
            try {
                File tmp = new File(Access.shell ? getExternalCacheDir() : getCacheDir(), f.getName());
                tmp.createNewFile();
                su("cat " + q(f) + " > " + q(tmp));
                if (n.matches(".*\\.(apk|zip|jar)")) { toast("Copy it to phone storage first"); return; }
                if (!view(tmp, n)) edit(tmp, f);
            } catch (IOException e) { toast(e.getMessage()); }
            return;
        }
        if (view(f, n)) return;
        if (n.matches(".*\\.(7z|tar|tar\\.gz|tgz)")) {
            new MaterialAlertDialogBuilder(this).setTitle("Extract to the other pane?")
                    .setNegativeButton("Cancel", null)
                    .setPositiveButton("Extract", (d, w) -> run(() -> Pack.unpack(f, new File(otherDir, f.getName() + "_files")))).show();
            return;
        }
        if (n.endsWith(".dex")) { DexTools.open(this, f); return; }
        if (n.endsWith(".arsc")) { DexTools.arsc(this, f); return; }
        if (n.endsWith(".xml")) { xmlTools(f); return; }
        if (n.endsWith(".apk")) {
            new MaterialAlertDialogBuilder(this).setTitle(f.getName())
                    .setItems(new String[]{"Install", "View contents", "Extract", "Sign"}, (d, w) -> {
                        if (w == 0) install(f);
                        if (w == 1) Tools.viewZip(this, f);
                        if (w == 2) run(() -> unzip(f, new File(otherDir, f.getName() + "_files")));
                        if (w == 3) Tools.sign(this, f);
                    }).show();
        } else if (n.endsWith(".zip") || n.endsWith(".jar") || n.endsWith(".apks")) {
            new MaterialAlertDialogBuilder(this).setTitle(f.getName())
                    .setItems(new String[]{"View contents", "Extract"}, (d, w) -> {
                        if (w == 0) Tools.viewZip(this, f);
                        else run(() -> unzip(f, new File(otherDir, f.getName() + "_files")));
                    }).show();
        } else if (n.endsWith(".svg")) {
            Tools.svg(this, f);
        } else if (n.endsWith(".p12") || n.endsWith(".pfx")) {
            new MaterialAlertDialogBuilder(this).setTitle("Use this key for signing?")
                    .setNegativeButton("Cancel", null)
                    .setPositiveButton("Import", (d, w) -> run(() -> Files.copy(f.toPath(),
                            new File(getFilesDir(), "sign.p12").toPath(),
                            StandardCopyOption.REPLACE_EXISTING))).show();
        } else if (n.endsWith(".sh")) {
            scriptSheet(f, otherDir);
        } else if (f.length() > 1024 * 1024 && !isText(n)) {
            hex(f);
        } else edit(f, f);
    }

    private void xmlTools(File f) {
        new MaterialAlertDialogBuilder(this).setTitle(f.getName())
                .setItems(new String[]{"Decompile", "String list"}, (d, w) -> {
                    try {
                        if (w == 0) decompile(f);
                        else if (w == 1) stringList(f);
                    } catch (Exception e) {
                        toast("Could not read XML: " + (e.getMessage() == null ? e.getClass().getSimpleName() : e.getMessage()));
                    }
                }).show();
    }

    private void treeView(File f) throws IOException {
        byte[] data = Axml.read(f);
        String body = Axml.isBinary(data) ? new Axml(data).xml : new String(data, java.nio.charset.StandardCharsets.UTF_8);
        List<String> labels = new ArrayList<>();
        List<Integer> depths = new ArrayList<>();
        try {
            org.xmlpull.v1.XmlPullParser x = android.util.Xml.newPullParser();
            x.setInput(new StringReader(body));
            for (int e = x.next(); e != org.xmlpull.v1.XmlPullParser.END_DOCUMENT; e = x.next()) {
                if (e != org.xmlpull.v1.XmlPullParser.START_TAG) continue;
                StringBuilder label = new StringBuilder(x.getName());
                for (int i = 0; i < x.getAttributeCount(); i++)
                    label.append("\n  ").append(x.getAttributeName(i)).append(" = ").append(x.getAttributeValue(i));
                labels.add(label.toString());
                depths.add(x.getDepth() - 1);
            }
        } catch (org.xmlpull.v1.XmlPullParserException e) { toast("Broken XML: " + e.getMessage()); return; }
        Set<Integer> folded = new HashSet<>();
        List<Integer> shown = new ArrayList<>();
        ArrayAdapter<String> adapter = new ArrayAdapter<>(this, android.R.layout.simple_list_item_1);
        Runnable refresh = () -> {
            shown.clear();
            adapter.clear();
            int hidden = Integer.MAX_VALUE;
            for (int i = 0; i < labels.size(); i++) {
                if (depths.get(i) > hidden) continue;
                hidden = folded.contains(i) ? depths.get(i) : Integer.MAX_VALUE;
                boolean parent = i + 1 < labels.size() && depths.get(i + 1) > depths.get(i);
                String mark = !parent ? "   " : folded.contains(i) ? "+  " : "-  ";
                shown.add(i);
                adapter.add("    ".repeat(depths.get(i)) + mark + labels.get(i).replace("\n", "\n" + "    ".repeat(depths.get(i) + 1)));
            }
        };
        refresh.run();
        ListView list = new ListView(this);
        list.setAdapter(adapter);
        list.setOnItemClickListener((parent, v, pos, id) -> {
            int node = shown.get(pos);
            if (!folded.remove(node)) folded.add(node);
            refresh.run();
        });
        new MaterialAlertDialogBuilder(this).setTitle(f.getName()).setView(list).setPositiveButton("Close", null).show();
    }

    private void decompile(File f) throws IOException {
        byte[] data = Axml.read(f);
        if (!Axml.isBinary(data)) { toast("This XML is already text"); edit(f, f); return; }
        File out = new File(f.getParentFile(), f.getName().replaceAll("(?i)\\.xml$", "") + "_decoded.xml");
        Editor.open(this, out.getName(), new Axml(data).xml, out, null, java.nio.charset.StandardCharsets.UTF_8,
                (body, charset, done) -> run(() -> Files.write(out.toPath(), body.getBytes(charset)), done));
    }

    private void stringList(File f) throws IOException {
        String[] items = Axml.list(f).toArray(new String[0]);
        new MaterialAlertDialogBuilder(this).setTitle("Strings: " + items.length)
                .setItems(items, (d, i) -> {
                    android.content.ClipboardManager clipboard = getSystemService(android.content.ClipboardManager.class);
                    clipboard.setPrimaryClip(android.content.ClipData.newPlainText("string", items[i]));
                    toast("Copied");
                })
                .setPositiveButton("Close", null).show();
    }

    private static boolean isText(String name) {
        return name.toLowerCase(Locale.ROOT).matches(".*\\.(h|hpp|hh|hxx|c|cc|cpp|cxx|cs|java|kt|kts|py|js|ts|jsx|tsx|json|xml|txt|md|log|"
                + "html|css|sh|smali|go|rs|php|rb|swift|dart|lua|sql|gradle|yml|yaml|toml|ini|cfg|conf|properties|mk|cmake|mcfunction|lang|material)");
    }

    void edit(File f, File target) {
        if (isText(f.getName()) && f.length() > 1024 * 1024) { Tools.pages(this, f); return; }
        try {
            byte[] bytes = Files.readAllBytes(f.toPath());
            java.nio.charset.Charset charset = java.nio.charset.StandardCharsets.UTF_8;
            String text;
            try {
                if (bytes.length > 1 && ((bytes[0] == -1 && bytes[1] == -2) || (bytes[0] == -2 && bytes[1] == -1)))
                    charset = java.nio.charset.StandardCharsets.UTF_16;
                text = charset.newDecoder().decode(java.nio.ByteBuffer.wrap(bytes)).toString();
            } catch (java.nio.charset.CharacterCodingException e) {
                if (!isText(f.getName())) for (byte b : bytes) if (b == 0) throw e;
                charset = java.nio.charset.Charset.forName("windows-1251");
                text = new String(bytes, charset);
            }
            Editor.open(this, f.getName(), text, target, f, charset, (body, encoding, done) -> run(() -> {
                Files.write(f.toPath(), body.getBytes(encoding));
                if (!f.equals(target)) su("cat " + q(f) + " > " + q(target));
            }, done));
        } catch (IOException e) { hex(f); }
    }

    private boolean view(File f, String n) {
        if (ImageViewer.isImage(n)) {
            new ImageViewer(this, new ArrayList<>(Collections.singletonList(f)), 0, panes[1 - active].dir);
            return true;
        }
        if (n.matches(".*\\.(mp3|wav|ogg|m4a|flac|aac|opus)")) {
            // the playlist is every track of the open folder, starting with the tapped one
            ArrayList<String> list = new ArrayList<>();
            int start = 0;
            if (panes[active].files.contains(f)) {
                for (File other : panes[active].files) {
                    if (isDir(other) || !other.getName().toLowerCase(Locale.ROOT)
                            .matches(".*\\.(mp3|wav|ogg|m4a|flac|aac|opus)")) continue;
                    if (other.equals(f)) start = list.size();
                    list.add(Uri.fromFile(other).toString());
                }
            } else list.add(Uri.fromFile(f).toString());
            if (Build.VERSION.SDK_INT >= 33 && checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS)
                    != android.content.pm.PackageManager.PERMISSION_GRANTED)
                requestPermissions(new String[]{android.Manifest.permission.POST_NOTIFICATIONS}, 2);
            Intent intent = new Intent(this, IslandPlaybackService.class);
            intent.putStringArrayListExtra(IslandPlaybackService.EXTRA_URIS, list);
            intent.putExtra(IslandPlaybackService.EXTRA_INDEX, start);
            androidx.core.content.ContextCompat.startForegroundService(this, intent);
            return true;
        }
        try {
            View content;
            if (n.matches(".*\\.(mp4|mkv|webm|3gp|mov)")) {
                VideoView video = new VideoView(this);
                video.setMinimumHeight(600);
                video.setVideoPath(f.getPath());
                MediaController controls = new MediaController(this);
                controls.setAnchorView(video);
                video.setMediaController(controls);
                video.setOnPreparedListener(m -> { video.start(); controls.show(0); });
                content = video;
            } else if (n.matches(".*\\.(ttf|otf)")) {
                Screens.font(this, f);
                return true;
            } else return false;
            new MaterialAlertDialogBuilder(this).setTitle(f.getName()).setView(content).setPositiveButton("Close", null).show();
        } catch (Exception e) { toast("Could not open: " + e.getMessage()); }
        return true;
    }

    private boolean settings() {
        String[] sorts = {"name", "date", "size"};
        String[] items = {
                "Show hidden files: " + (showHidden ? "on" : "off"),
                "Show dates: " + (prefs().getBoolean("dates", true) ? "on" : "off"),
                "Sort by: " + sorts[prefs().getInt("sort", 0)],
                "Appearance",
                "Colors: " + ACCENT_NAMES[prefs().getInt("accent", 0)],
                "Custom su command: " + (Access.custom.isEmpty() ? "auto" : Access.custom),
                "Request root access: " + (prefs().getBoolean("rootStart", false) ? "on" : "off"),
                "Request shell access: " + (prefs().getBoolean("shellStart", false) ? "on" : "off"),
                "Space before toolbar: " + prefs().getInt("barSpace", 6) + " dp",
                "Snow: " + (prefs().getBoolean("snow", true) ? "on" : "off"),
                "Special thanks"};
        new MaterialAlertDialogBuilder(this).setTitle("Settings").setItems(items, (d, i) -> {
            android.content.SharedPreferences.Editor edit = prefs().edit();
            if (i == 0) { showHidden = !showHidden; edit.putBoolean("hidden", showHidden); }
            if (i == 1) edit.putBoolean("dates", !prefs().getBoolean("dates", true));
            if (i == 2) edit.putInt("sort", (prefs().getInt("sort", 0) + 1) % 3);
            if (i == 3) { Screens.appearance(this); return; }
            if (i == 4) {
                int nextAccent = (prefs().getInt("accent", 0) + 1) % ACCENTS.length;
                prefs().edit().putInt("accent", nextAccent).apply();
                recreate();
                return;
            }
            if (i == 5) { suDialog(); return; }
            if (i == 6) accessDialog("rootStart", "Request root access",
                    "Request root permissions at startup. Restart the app after changing this option.");
            if (i == 7) accessDialog("shellStart", "Request shell access",
                    "If root access is not obtained at startup, the app will try to use Shizuku to get shell access. "
                            + "Restart the app after changing this option.");
            if (i == 8) { spaceDialog(); return; }
            if (i == 10) { specialThanks(); return; }
            if (i == 9) {
                boolean on = !prefs().getBoolean("snow", true);
                prefs().edit().putBoolean("snow", on).apply();
                snow.setVisibility(on ? View.VISIBLE : View.GONE);
                settings();
                return;
            }
            if (i >= 5) return;
            edit.apply();
            reload();
            settings();
        }).setPositiveButton("Close", null).show();
        return true;
    }

        private void hex(File f) {
        try (InputStream in = Files.newInputStream(f.toPath())) {
            byte[] buf = new byte[4096];
            int size = Math.max(0, in.read(buf));
            byte[] data = Arrays.copyOf(buf, size);
            StringBuilder out = new StringBuilder();
            for (int i = 0; i < data.length; i++) {
                if (i % 8 == 0) out.append(String.format("\n%08X  ", i));
                out.append(String.format("%02X ", data[i] & 0xFF));
            }
            TextView text = new TextView(this);
            text.setTypeface(android.graphics.Typeface.MONOSPACE);
            text.setText(out);
            ScrollView scroll = new ScrollView(this);
            scroll.addView(text);
            new MaterialAlertDialogBuilder(this).setTitle("HEX, first 4 KB").setView(scroll)
                    .setPositiveButton("Close", null).show();
        } catch (IOException e) { toast(e.getMessage()); }
    }

    static String exec(String command, File[] cwd, boolean asRoot) {
        try {
            String script = "cd " + q(cwd[0]) + " || exit 1\n" + command + "\necho \"[exit code $?]\"; echo __CWD__$PWD";
            java.lang.Process p = asRoot ? Access.start(script, null)
                    : new ProcessBuilder("sh", "-c", script).redirectErrorStream(true).start();
            p.getOutputStream().close();
            Handler timer = new Handler(Looper.getMainLooper());
            timer.postDelayed(p::destroyForcibly, 600000);
            StringBuilder text = new StringBuilder();
            try (BufferedReader reader = new BufferedReader(new InputStreamReader(p.getInputStream()))) {
                for (String line; (line = reader.readLine()) != null; ) {
                    if (line.startsWith("__CWD__")) cwd[0] = new File(line.substring(7));
                    else if (text.length() < 20000) text.append(line).append('\n');
                }
            }
            timer.removeCallbacksAndMessages(null);
            return text.toString();
        } catch (IOException e) { return e.getMessage() + "\n"; }
    }

    private void barSpace(int value) {
        LinearLayout.LayoutParams params = (LinearLayout.LayoutParams) bar.getLayoutParams();
        params.topMargin = dp(value);
        bar.setLayoutParams(params);
    }

    private void spaceDialog() {
        int old = prefs().getInt("barSpace", 6);
        SeekBar slider = new SeekBar(this);
        slider.setMin(6);
        slider.setMax(30);
        slider.setProgress(old);
        slider.setPadding(dp(32), dp(24), dp(32), dp(8));
        androidx.appcompat.app.AlertDialog dialog = new MaterialAlertDialogBuilder(this)
                .setTitle("Space before toolbar: " + old + " dp").setView(slider)
                .setNegativeButton("Cancel", (d, w) -> barSpace(old))
                .setPositiveButton("Save", (d, w) -> prefs().edit().putInt("barSpace", slider.getProgress()).apply())
                .setOnCancelListener(d -> barSpace(old)).show();
        slider.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override public void onProgressChanged(SeekBar view, int value, boolean fromUser) {
                dialog.setTitle("Space before toolbar: " + value + " dp");
                barSpace(value);
            }
            @Override public void onStartTrackingTouch(SeekBar view) { }
            @Override public void onStopTrackingTouch(SeekBar view) { }
        });
    }

    private String version() {
        try { return getPackageManager().getPackageInfo(getPackageName(), 0).versionName; }
        catch (android.content.pm.PackageManager.NameNotFoundException e) { return "?"; }
    }

    private void specialThanks() {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setGravity(Gravity.CENTER_HORIZONTAL);
        box.setPadding(dp(24), dp(8), dp(24), 0);
        ImageView avatar = new ImageView(this);
        avatar.setImageResource(R.drawable.thanks_avatar);
        avatar.setScaleType(ImageView.ScaleType.CENTER_CROP);
        avatar.setOutlineProvider(new ViewOutlineProvider() {
            @Override public void getOutline(View view, android.graphics.Outline outline) {
                outline.setOval(0, 0, view.getWidth(), view.getHeight());
            }
        });
        avatar.setClipToOutline(true);
        box.addView(avatar, new LinearLayout.LayoutParams(dp(128), dp(128)));
        TextView name = new TextView(this);
        name.setText("ezxa21321");
        name.setTextSize(22);
        name.setTypeface(android.graphics.Typeface.DEFAULT_BOLD);
        name.setPadding(0, dp(16), 0, dp(4));
        box.addView(name);
        TextView role = new TextView(this);
        role.setText("Idea, testing and feedback");
        role.setAlpha(0.7f);
        box.addView(role);
        LinearLayout links = new LinearLayout(this);
        links.setPadding(0, dp(16), 0, 0);
        links.addView(linkButton("ic_github", R.drawable.ic_code, "GitHub", "https://github.com/ezxa21321"));
        links.addView(linkButton("ic_telegram", R.drawable.ic_telegram, "Telegram", "https://t.me/theftfelt"));
        box.addView(links, new LinearLayout.LayoutParams(-2, -2));
        new MaterialAlertDialogBuilder(this).setTitle("Special thanks").setView(box)
                .setPositiveButton("Close", null).show();
    }

    /** Round icon button that opens a link. A drawable with the given name replaces the plain icon. */
    private View linkButton(String drawable, int fallback, String label, String url) {
        com.google.android.material.button.MaterialButton button = new com.google.android.material.button.MaterialButton(
                this, null, com.google.android.material.R.attr.materialIconButtonFilledTonalStyle);
        int own = getResources().getIdentifier(drawable, "drawable", getPackageName());
        button.setIconResource(own != 0 ? own : fallback);
        button.setIconSize(dp(24));
        button.setIconPadding(0);
        button.setGravity(Gravity.CENTER);
        button.setInsetTop(0);
        button.setInsetBottom(0);
        button.setPadding(0, 0, 0, 0);
        button.setContentDescription(label);
        button.setOnClickListener(v -> {
            try {
                startActivity(new android.content.Intent(android.content.Intent.ACTION_VIEW, android.net.Uri.parse(url)));
            } catch (android.content.ActivityNotFoundException e) { toast("No app can open this link"); }
        });
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(dp(56), dp(56));
        lp.setMargins(dp(8), 0, dp(8), 0);
        button.setLayoutParams(lp);
        return button;
    }

    private void suDialog() {
        EditText input = new EditText(this);
        input.setSingleLine();
        input.setText(Access.custom);
        input.setHint("auto");
        new MaterialAlertDialogBuilder(this).setTitle("Custom su command")
                .setMessage("The command used to request root access. Leave empty to detect it automatically.")
                .setView(input).setNegativeButton("Cancel", null)
                .setPositiveButton("Save", (d, w) -> {
                    Access.custom = input.getText().toString().trim();
                    prefs().edit().putString("su", Access.custom).apply();
                }).show();
    }

    private void accessDialog(String key, String title, String message) {
        new MaterialAlertDialogBuilder(this).setTitle(title).setMessage(message)
                .setNegativeButton("Off", (d, w) -> prefs().edit().putBoolean(key, false).apply())
                .setPositiveButton("On", (d, w) -> prefs().edit().putBoolean(key, true).apply()).show();
    }

    private void requestAccess() {
        boolean root = prefs().getBoolean("rootStart", false), viaShell = prefs().getBoolean("shellStart", false);
        if (!root && !viaShell) return;
        new Thread(() -> {
            boolean granted = false;
            if (root) {
                try { granted = su("id -u").trim().equals("0"); }
                catch (IOException ignored) { }
            }
            boolean ok = granted;
            runOnUiThread(() -> {
                if (ok) enterPrivileged();
                else if (viaShell) Access.requestShell(this, this::enterPrivileged);
                else toast("Root is not available");
            });
        }).start();
    }

    private void enterPrivileged() {
        if (rootMode || isDestroyed()) return;
        rootMode = true;
        for (Pane p : panes) p.root = new File("/");
        reload();
    }

    private boolean toggleRoot() {
        if (busy) return true;
        if (!rootMode) {
            try {
                if (!su("id -u").trim().equals(Access.shell ? "2000" : "0")) throw new IOException("no access");
            } catch (IOException e) { toast("Root is not available"); return true; }
        }
        rootMode = !rootMode;
        for (Pane p : panes) {
            p.dir = Environment.getExternalStorageDirectory();
            p.back.clear();
            p.forward.clear();
        }
        reload();
        return true;
    }

    private boolean isDir(File f) {
        if (rootMode) return rootDirs.contains(f);
        Arc.Item item = virtual.get(f);
        return item != null ? item.dir : f.isDirectory();
    }

    private long time(File f) { return virtual.containsKey(f) ? virtual.get(f).time : f.lastModified(); }

    private long size(File f) { return virtual.containsKey(f) ? virtual.get(f).size : f.length(); }

    void toast(String s) { Toast.makeText(this, s, Toast.LENGTH_LONG).show(); }

    private static String q(File f) { return "'" + f.getPath().replace("'", "'\\''") + "'"; }

    private static String su(String command) throws IOException {
        java.lang.Process p = Access.start(command, null);
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        byte[] chunk = new byte[8192];
        for (int n; (n = p.getInputStream().read(chunk)) != -1; ) bytes.write(chunk, 0, n);
        String out = new String(bytes.toByteArray(), java.nio.charset.StandardCharsets.UTF_8);
        try {
            if (p.waitFor() != 0) throw new IOException(out.isEmpty() ? "su error" : out);
        } catch (InterruptedException e) { throw new IOException(e); }
        return out;
    }

    private static void transfer(File from, File to, boolean move) throws IOException {
        if ((to.getPath() + "/").startsWith(from.getPath() + "/"))
            throw new IOException("Cannot copy into itself");
        su("[ ! -e " + q(to) + " ] && " + (move ? "mv -- " : "cp -a -- ") + q(from) + " " + q(to));
    }

    private void install(File f) { Installer.open(this, f, () -> panes[active].go(f)); }

    private static void unzip(File archive, File out) throws IOException {
        Files.createDirectory(out.toPath());
        String base = out.getCanonicalPath() + "/";
        try (java.util.zip.ZipFile z = new java.util.zip.ZipFile(archive)) {
            for (java.util.zip.ZipEntry e : Collections.list(z.entries())) {
                File target = new File(out, e.getName());
                if (!target.getCanonicalPath().startsWith(base)) continue;
                if (e.isDirectory()) { Files.createDirectories(target.toPath()); continue; }
                Files.createDirectories(target.getParentFile().toPath());
                try (InputStream in = z.getInputStream(e)) { Files.copy(in, target.toPath()); }
            }
        }
    }

    private void openInside(File archive, File f, File otherDir) {
        String inner = Arc.inner(archive, f);
        File folder = new File(getCacheDir(), "arc/" + Integer.toHexString((archive.getPath() + f.getParent()).hashCode()));
        File out = new File(folder, f.getName());
        run(() -> {
            Files.createDirectories(folder.toPath());
            if (inner.endsWith(".dex")) {
                String parent = inner.substring(0, inner.lastIndexOf('/') + 1);
                for (String name : Arc.list(archive).keySet())
                    if (name.startsWith(parent) && name.endsWith(".dex") && name.indexOf('/', parent.length()) < 0)
                        Arc.extract(archive, name, new File(folder, name.substring(parent.length())));
            } else Arc.extract(archive, inner, out);
        }, () -> {
            toast("Opened a copy: changes are not written back to the archive");
            open(out, otherDir);
        });
    }

    private void longPress(File f, File otherDir) {
        File archive = rootMode ? null : Arc.find(f);
        if (archive == null || archive.equals(f)) { detailsSheet(f, otherDir); return; }
        new MaterialAlertDialogBuilder(this).setTitle(f.getName())
                .setItems(new String[]{"Extract →"}, (d, w) -> run(() -> {
                    File out = new File(otherDir, f.getName());
                    if (out.exists()) throw new IOException("Already exists: " + out.getName());
                    Arc.unlock(archive);
                    if (isDir(f)) Files.createDirectory(out.toPath());
                    Arc.extract(archive, Arc.inner(archive, f), out);
                })).show();
    }

    private boolean newFolder(File parent) {
        ask("Folder name", "", name -> run(() -> {
            File f = new File(parent, name);
            if (rootMode) su("mkdir " + q(f)); else Files.createDirectory(f.toPath());
        }));
        return true;
    }

    interface Name { void accept(String s); }

    void ask(String title, String initial, Name done) {
        EditText input = new EditText(this);
        input.setText(initial);
        new MaterialAlertDialogBuilder(this).setTitle(title).setView(input)
                .setPositiveButton("OK", (d, w) -> {
                    String s = input.getText().toString().trim();
                    if (!s.isEmpty() && !s.contains("/") && !s.equals(".") && !s.equals("..")) done.accept(s);
                }).show();
    }

    interface Job { void run() throws IOException; }

    void reveal(File folder) { panes[active].go(folder); }

    void run(Job job) { run(job, null); }

    void run(Job job, Runnable then) {
        if (busy) { Toast.makeText(this, "Please wait", Toast.LENGTH_SHORT).show(); return; }
        busy = true;
        bar.setSubtitle("Working…");
        new Thread(() -> {
            String error = null;
            File locked = null;
            try { job.run(); }
            catch (Arc.NeedPassword e) { locked = e.archive; }
            catch (Exception e) { error = e.toString(); }
            File archive = locked;
            String result = error;
            runOnUiThread(() -> {
                busy = false;
                bar.setSubtitle(null);
                if (archive != null) { askPassword(archive, job, then); return; }
                if (result != null) Toast.makeText(this, result, Toast.LENGTH_LONG).show();
                reload();
                if (then != null && result == null) then.run();
            });
        }).start();
    }

    private void askPassword(File archive, Job job, Runnable then) {
        EditText input = new EditText(this);
        input.setInputType(android.text.InputType.TYPE_CLASS_TEXT | android.text.InputType.TYPE_TEXT_VARIATION_PASSWORD);
        new MaterialAlertDialogBuilder(this).setTitle("Password for " + archive.getName()).setView(input)
                .setNegativeButton("Cancel", null)
                .setPositiveButton("OK", (d, w) -> {
                    Arc.passwords.put(archive.getPath(), input.getText().toString());
                    run(job, then);
                }).show();
    }

    private static void copy(File from, File to) throws IOException {
        if (to.exists()) throw new IOException("Already exists: " + to.getName());
        if ((to.getCanonicalPath() + "/").startsWith(from.getCanonicalPath() + "/"))
            throw new IOException("Cannot copy a folder into itself");
        if (from.isDirectory()) {
            Files.createDirectory(to.toPath());
            File[] children = from.listFiles();
            if (children == null) throw new IOException("No access: " + from.getName());
            for (File c : children) copy(c, new File(to, c.getName()));
        } else Files.copy(from.toPath(), to.toPath());
    }

    private static void delete(File f) throws IOException {
        if (f.isDirectory() && !Files.isSymbolicLink(f.toPath())) {
            File[] children = f.listFiles();
            if (children != null) for (File c : children) delete(c);
        }
        Files.delete(f.toPath());
    }
}

    
