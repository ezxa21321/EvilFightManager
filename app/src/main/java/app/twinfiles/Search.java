package app.twinfiles;

import android.app.Dialog;
import android.content.*;
import android.graphics.*;
import android.graphics.drawable.*;
import android.text.*;
import android.text.style.*;
import android.view.*;
import android.view.inputmethod.*;
import android.widget.*;
import com.google.android.material.color.MaterialColors;
import com.google.android.material.progressindicator.LinearProgressIndicator;
import java.io.File;
import java.nio.file.Files;
import java.util.*;

/** Full screen search: results appear while typing, with type filters, sorting and recent queries. */
final class Search {
    private static final int LIMIT = 2000;
    private static final String[] TYPES = {"All", "Folders", "Images", "Video", "Music", "Docs", "APK", "Archives"};
    private static final String[] PATTERNS = {null, null,
            "png|jpe?g|webp|gif|bmp|heic|svg", "mp4|mkv|webm|3gp|mov|avi",
            "mp3|m4a|flac|wav|ogg|opus|aac", "txt|md|pdf|docx?|xlsx?|pptx?|json|xml|html?|log|java|kt|py|js|sh|css",
            "apk|apks|xapk", "zip|jar|rar|7z|tar|tgz|gz|bz2|xz"};
    private static final String[] SORTS = {"Name", "Newest", "Largest"};

    private static final class Hit {
        File file; boolean dir; long size, time;
    }

    private final MainActivity a;
    private final File root;
    private final Dialog dialog;
    private final List<Hit> found = new ArrayList<>(), shown = new ArrayList<>();
    private final TextView[] chips = new TextView[TYPES.length];
    private EditText input;
    private TextView status, sortChip, emptyTitle, emptyText;
    private ImageView clear;
    private LinearLayout empty, recentBox;
    private LinearProgressIndicator progress;
    private ListView list;
    private BaseAdapter adapter;
    private volatile int generation;
    private int type, sort;
    private boolean running;
    private String query = "";
    private final Runnable start = this::search;

    static void open(MainActivity a, File dir) { new Search(a, dir); }

    private Search(MainActivity a, File dir) {
        this.a = a;
        root = dir;
        dialog = new Dialog(a, R.style.App);
        // keeps the accent and pure black overlays of the activity
        dialog.getContext().getTheme().setTo(a.getTheme());
        dialog.setContentView(build());
        Window window = dialog.getWindow();
        window.setLayout(-1, -1);
        window.setBackgroundDrawable(new ColorDrawable(color(com.google.android.material.R.attr.colorSurface)));
        window.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE);
        boolean night = (a.getResources().getConfiguration().uiMode & 48) == 32;
        androidx.core.view.WindowCompat.getInsetsController(window, window.getDecorView()).setAppearanceLightStatusBars(!night);
        dialog.setOnDismissListener(d -> {
            generation++;
            input.removeCallbacks(start);
        });
        dialog.show();
        refresh();
        input.requestFocus();
        input.postDelayed(() -> ((InputMethodManager) a.getSystemService(Context.INPUT_METHOD_SERVICE))
                .showSoftInput(input, InputMethodManager.SHOW_IMPLICIT), 200);
    }

    private View build() {
        LinearLayout box = column();
        box.setFitsSystemWindows(true);
        int onSurface = color(com.google.android.material.R.attr.colorOnSurface);
        int muted = color(com.google.android.material.R.attr.colorOnSurfaceVariant);

        LinearLayout pill = new LinearLayout(context());
        pill.setGravity(Gravity.CENTER_VERTICAL);
        pill.setBackground(round(color(com.google.android.material.R.attr.colorSurfaceContainerHigh), 28));
        pill.setPadding(a.dp(4), 0, a.dp(4), 0);
        ImageView back = button(R.drawable.ic_back, "Close", onSurface);
        back.setOnClickListener(v -> dialog.dismiss());
        pill.addView(back, a.dp(48), a.dp(48));

        input = new EditText(context());
        input.setBackground(null);
        input.setSingleLine();
        input.setTextSize(17);
        input.setTextColor(onSurface);
        input.setHintTextColor(muted);
        input.setHint("Search in " + (root.equals(android.os.Environment.getExternalStorageDirectory())
                ? "Internal storage" : root.getName().isEmpty() ? "/" : root.getName()));
        input.setImeOptions(EditorInfo.IME_ACTION_SEARCH | EditorInfo.IME_FLAG_NO_EXTRACT_UI);
        input.addTextChangedListener(new TextWatcher() {
            public void beforeTextChanged(CharSequence c, int x, int y, int z) { }
            public void onTextChanged(CharSequence c, int x, int y, int z) { }
            public void afterTextChanged(Editable e) {
                query = e.toString().trim().toLowerCase(Locale.ROOT);
                clear.setVisibility(e.length() == 0 ? View.INVISIBLE : View.VISIBLE);
                input.removeCallbacks(start);
                generation++; // the old walk is for another word
                found.clear();
                running = !query.isEmpty();
                refresh();
                if (running) input.postDelayed(start, 250);
            }
        });
        input.setOnEditorActionListener((v, id, event) -> {
            remember();
            hideKeyboard();
            return true;
        });
        pill.addView(input, new LinearLayout.LayoutParams(0, a.dp(56), 1));
        // ic_add turned by 45 degrees is a cross
        clear = button(R.drawable.ic_add, "Clear", muted);
        clear.setRotation(45);
        clear.setVisibility(View.INVISIBLE);
        clear.setOnClickListener(v -> input.setText(""));
        pill.addView(clear, a.dp(48), a.dp(48));
        LinearLayout.LayoutParams pillLp = new LinearLayout.LayoutParams(-1, a.dp(56));
        pillLp.setMargins(a.dp(12), a.dp(8), a.dp(12), a.dp(4));
        box.addView(pill, pillLp);

        LinearLayout row = new LinearLayout(context());
        row.setPadding(a.dp(12), a.dp(6), a.dp(4), a.dp(6));
        for (int i = 0; i < TYPES.length; i++) {
            int index = i;
            chips[i] = chip(TYPES[i], () -> { type = index; refresh(); });
            row.addView(chips[i], spaced());
        }
        HorizontalScrollView scroll = new HorizontalScrollView(context());
        scroll.setHorizontalScrollBarEnabled(false);
        scroll.addView(row);
        box.addView(scroll);

        progress = new LinearProgressIndicator(context());
        progress.setIndeterminate(true);
        box.addView(progress, new LinearLayout.LayoutParams(-1, a.dp(4)));

        LinearLayout info = new LinearLayout(context());
        info.setGravity(Gravity.CENTER_VERTICAL);
        info.setPadding(a.dp(20), a.dp(2), a.dp(12), a.dp(2));
        status = label("", 13, muted);
        info.addView(status, new LinearLayout.LayoutParams(0, -2, 1));
        sortChip = chip("", () -> { sort = (sort + 1) % SORTS.length; refresh(); });
        info.addView(sortChip);
        box.addView(info);

        FrameLayout stage = new FrameLayout(context());
        list = new ListView(context());
        list.setDivider(null);
        list.setSelector(new ColorDrawable(0));
        list.setClipToPadding(false);
        list.setPadding(a.dp(12), 0, a.dp(12), a.dp(24));
        adapter = new BaseAdapter() {
            @Override public int getCount() { return shown.size(); }
            @Override public Object getItem(int i) { return shown.get(i); }
            @Override public long getItemId(int i) { return i; }
            // rows are not reused: a late thumbnail must not land on another file
            @Override public View getView(int i, View old, ViewGroup parent) { return row(shown.get(i)); }
        };
        list.setAdapter(adapter);
        list.setOnScrollListener(new AbsListView.OnScrollListener() {
            public void onScrollStateChanged(AbsListView v, int state) { if (state == SCROLL_STATE_TOUCH_SCROLL) hideKeyboard(); }
            public void onScroll(AbsListView v, int first, int visible, int total) { }
        });
        stage.addView(list);

        empty = column();
        empty.setGravity(Gravity.CENTER_HORIZONTAL);
        empty.setPadding(a.dp(32), a.dp(40), a.dp(32), 0);
        ImageView glass = new ImageView(context());
        glass.setImageResource(R.drawable.ic_search);
        glass.setColorFilter(color(com.google.android.material.R.attr.colorOnPrimaryContainer));
        glass.setPadding(a.dp(24), a.dp(24), a.dp(24), a.dp(24));
        glass.setBackground(round(color(com.google.android.material.R.attr.colorPrimaryContainer), 36));
        empty.addView(glass, a.dp(96), a.dp(96));
        emptyTitle = label("", 20, onSurface);
        emptyTitle.setGravity(Gravity.CENTER);
        emptyTitle.setPadding(0, a.dp(20), 0, a.dp(6));
        empty.addView(emptyTitle);
        emptyText = label("", 14, muted);
        emptyText.setGravity(Gravity.CENTER);
        empty.addView(emptyText);
        recentBox = column();
        recentBox.setPadding(0, a.dp(24), 0, 0);
        empty.addView(recentBox, new LinearLayout.LayoutParams(-1, -2));
        ScrollView emptyScroll = new ScrollView(context());
        emptyScroll.addView(empty);
        stage.addView(emptyScroll);
        box.addView(stage, new LinearLayout.LayoutParams(-1, 0, 1));
        return box;
    }

    // ---------------------------------------------------------------- searching

    private void search() {
        int mine = generation;
        String word = query;
        new Thread(() -> {
            List<Hit> batch = new ArrayList<>();
            Deque<File> queue = new ArrayDeque<>();
            queue.add(root);
            long sent = System.currentTimeMillis();
            int total = 0;
            // level by level, so that close matches come first
            while (!queue.isEmpty() && mine == generation && total < LIMIT) {
                File[] files = queue.poll().listFiles();
                if (files == null) continue;
                for (File f : files) {
                    if (mine != generation || total >= LIMIT) break;
                    boolean dir = f.isDirectory();
                    if (dir && !Files.isSymbolicLink(f.toPath())) queue.add(f);
                    if (!f.getName().toLowerCase(Locale.ROOT).contains(word)) continue;
                    Hit hit = new Hit();
                    hit.file = f;
                    hit.dir = dir;
                    hit.size = dir ? 0 : f.length();
                    hit.time = f.lastModified();
                    batch.add(hit);
                    total++;
                }
                if (!batch.isEmpty() && System.currentTimeMillis() - sent > 200) {
                    publish(mine, batch, false);
                    batch = new ArrayList<>();
                    sent = System.currentTimeMillis();
                }
            }
            publish(mine, batch, true);
        }).start();
    }

    private void publish(int mine, List<Hit> batch, boolean done) {
        a.runOnUiThread(() -> {
            if (mine != generation) return;
            found.addAll(batch);
            running = !done;
            refresh();
        });
    }

    private boolean matches(Hit hit) {
        if (type == 0) return true;
        if (type == 1) return hit.dir;
        return !hit.dir && hit.file.getName().toLowerCase(Locale.ROOT).matches(".*\\.(" + PATTERNS[type] + ")");
    }

    private void refresh() {
        shown.clear();
        for (Hit hit : found) if (matches(hit)) shown.add(hit);
        Comparator<Hit> order = sort == 1 ? (x, y) -> Long.compare(y.time, x.time)
                : sort == 2 ? (x, y) -> Long.compare(y.size, x.size)
                : (x, y) -> x.dir != y.dir ? (x.dir ? -1 : 1) : x.file.getName().compareToIgnoreCase(y.file.getName());
        shown.sort(order);
        adapter.notifyDataSetChanged();

        for (int i = 0; i < chips.length; i++) paint(chips[i], i == type);
        paint(sortChip, false);
        sortChip.setText("↕ " + SORTS[sort]);
        boolean typed = !query.isEmpty();
        progress.setVisibility(running ? View.VISIBLE : View.INVISIBLE);
        sortChip.setVisibility(typed ? View.VISIBLE : View.INVISIBLE);
        status.setText(!typed ? "" : running ? "Searching… " + shown.size()
                : "Found: " + shown.size() + (found.size() >= LIMIT ? " (first " + LIMIT + ")" : ""));

        ((View) empty.getParent()).setVisibility(shown.isEmpty() && !running ? View.VISIBLE : View.GONE);
        emptyTitle.setText(typed ? "Nothing found" : "Find anything");
        emptyText.setText(typed ? "Try another word or filter" : "Files and folders, including subfolders");
        recentBox.removeAllViews();
        if (!typed) recents();
    }

    // ---------------------------------------------------------------- recent queries

    private List<String> saved() {
        String text = a.getSharedPreferences("MainActivity", 0).getString("searches", "");
        return text.isEmpty() ? new ArrayList<>() : new ArrayList<>(Arrays.asList(text.split("\n")));
    }

    private void remember() {
        String word = input.getText().toString().trim();
        if (word.isEmpty()) return;
        List<String> words = saved();
        words.remove(word);
        words.add(0, word);
        if (words.size() > 6) words = words.subList(0, 6);
        a.getSharedPreferences("MainActivity", 0).edit().putString("searches", String.join("\n", words)).apply();
    }

    private void recents() {
        List<String> words = saved();
        if (words.isEmpty()) return;
        recentBox.addView(label("Recent", 14, color(androidx.appcompat.R.attr.colorPrimary)));
        for (String word : words) {
            TextView item = label(word, 16, color(com.google.android.material.R.attr.colorOnSurface));
            item.setSingleLine();
            item.setPadding(a.dp(20), a.dp(14), a.dp(20), a.dp(14));
            item.setBackground(ripple(color(com.google.android.material.R.attr.colorSurfaceContainerHigh)));
            item.setOnClickListener(v -> {
                input.setText(word);
                input.setSelection(input.length());
            });
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
            lp.topMargin = a.dp(6);
            recentBox.addView(item, lp);
        }
    }

    // ---------------------------------------------------------------- rows

    private View row(Hit hit) {
        File f = hit.file;
        String name = f.getName();
        LinearLayout card = new LinearLayout(context());
        card.setGravity(Gravity.CENTER_VERTICAL);
        card.setPadding(a.dp(12), a.dp(10), a.dp(14), a.dp(10));
        card.setBackground(ripple(color(com.google.android.material.R.attr.colorSurfaceContainer)));

        ImageView icon = new ImageView(context());
        String n = name.toLowerCase(Locale.ROOT);
        int image = R.drawable.ic_file, tile = color(com.google.android.material.R.attr.colorSurfaceContainerHighest);
        if (hit.dir) { image = R.drawable.ic_folder; tile = color(com.google.android.material.R.attr.colorPrimaryContainer); }
        else if (n.matches(".*\\.(sh|bash|zsh)")) image = R.drawable.ic_terminal;
        else if (n.matches(".*\\.(prop|properties|txt|md|log|cfg|conf|ini|pdf|docx?|rtf)")) image = R.drawable.ic_doc;
        else if (n.matches(".*\\.(" + PATTERNS[2] + ")")) image = R.drawable.ic_image;
        else if (n.matches(".*\\.(" + PATTERNS[3] + ")")) image = R.drawable.ic_video;
        else if (n.matches(".*\\.(" + PATTERNS[4] + ")")) image = R.drawable.ic_audio;
        else if (n.matches(".*\\.(" + PATTERNS[6] + ")")) image = R.drawable.ic_apk;
        else if (n.matches(".*\\.(" + PATTERNS[7] + ")")) image = R.drawable.ic_archive;
        else if (n.endsWith(".xml")) image = R.drawable.ic_xml;
        else if (n.matches(".*\\.(java|kt|py|js|json|css|smali)")) image = R.drawable.ic_code;
        icon.setImageResource(image);
        icon.setBackground(round(tile, image == R.drawable.ic_file ? 22 : 14));
        icon.setColorFilter(color(hit.dir ? com.google.android.material.R.attr.colorOnPrimaryContainer
                : com.google.android.material.R.attr.colorOnSurface));
        icon.setPadding(a.dp(10), a.dp(10), a.dp(10), a.dp(10));
        if (!hit.dir) Thumbs.load(icon, f);
        card.addView(icon, a.dp(44), a.dp(44));

        LinearLayout text = column();
        text.setPadding(a.dp(14), 0, 0, 0);
        SpannableString title = new SpannableString(name);
        int at = n.indexOf(query);
        if (!query.isEmpty() && at >= 0 && at + query.length() <= name.length()) {
            title.setSpan(new BackgroundColorSpan(color(com.google.android.material.R.attr.colorTertiaryContainer)),
                    at, at + query.length(), 0);
            title.setSpan(new ForegroundColorSpan(color(com.google.android.material.R.attr.colorOnTertiaryContainer)),
                    at, at + query.length(), 0);
            title.setSpan(new StyleSpan(Typeface.BOLD), at, at + query.length(), 0);
        }
        TextView first = label("", 16, color(com.google.android.material.R.attr.colorOnSurface));
        first.setText(title);
        first.setMaxLines(2);
        first.setEllipsize(TextUtils.TruncateAt.MIDDLE);
        text.addView(first);

        String parent = f.getParent();
        String where = parent.equals(root.getPath()) ? "In this folder"
                : parent.substring(root.getPath().endsWith("/") ? root.getPath().length() : root.getPath().length() + 1);
        TextView second = label(where, 13, color(androidx.appcompat.R.attr.colorPrimary));
        second.setSingleLine();
        second.setEllipsize(TextUtils.TruncateAt.START);
        text.addView(second);

        String details = new java.text.SimpleDateFormat("MMM d, yyyy", Locale.US).format(new Date(hit.time));
        if (!hit.dir) details = android.text.format.Formatter.formatShortFileSize(a, hit.size) + " · " + details;
        text.addView(label(details, 12, color(com.google.android.material.R.attr.colorOnSurfaceVariant)));
        card.addView(text, new LinearLayout.LayoutParams(0, -2, 1));

        card.setOnClickListener(v -> {
            remember();
            dialog.dismiss();
            a.reveal(hit.dir ? f : f.getParentFile());
        });
        card.setOnLongClickListener(v -> {
            ((android.content.ClipboardManager) a.getSystemService(Context.CLIPBOARD_SERVICE))
                    .setPrimaryClip(ClipData.newPlainText("path", f.getPath()));
            a.toast("Path copied");
            return true;
        });
        FrameLayout gap = new FrameLayout(context());
        gap.setPadding(0, 0, 0, a.dp(6));
        gap.addView(card);
        return gap;
    }

    // ---------------------------------------------------------------- helpers

    private Context context() { return dialog.getContext(); }

    private int color(int attribute) { return MaterialColors.getColor(context(), attribute, 0xFF888888); }

    private LinearLayout column() {
        LinearLayout box = new LinearLayout(context());
        box.setOrientation(LinearLayout.VERTICAL);
        return box;
    }

    private TextView label(String text, int size, int color) {
        TextView view = new TextView(context());
        view.setText(text);
        view.setTextSize(size);
        view.setTextColor(color);
        return view;
    }

    private GradientDrawable round(int color, int radius) {
        GradientDrawable shape = new GradientDrawable();
        shape.setColor(color);
        shape.setCornerRadius(a.dp(radius));
        return shape;
    }

    private Drawable ripple(int color) {
        return new RippleDrawable(android.content.res.ColorStateList.valueOf(
                this.color(androidx.appcompat.R.attr.colorControlHighlight)), round(color, 20), null);
    }

    private ImageView button(int image, String description, int tint) {
        ImageView view = new ImageView(context());
        view.setImageResource(image);
        view.setColorFilter(tint);
        view.setContentDescription(description);
        view.setPadding(a.dp(12), a.dp(12), a.dp(12), a.dp(12));
        return view;
    }

    private TextView chip(String text, Runnable tap) {
        TextView view = label(text, 14, 0);
        view.setGravity(Gravity.CENTER);
        view.setPadding(a.dp(16), a.dp(8), a.dp(16), a.dp(8));
        view.setOnClickListener(v -> tap.run());
        return view;
    }

    private void paint(TextView chip, boolean selected) {
        chip.setBackground(ripple(color(selected ? com.google.android.material.R.attr.colorSecondaryContainer
                : com.google.android.material.R.attr.colorSurfaceContainerHigh)));
        chip.setTextColor(color(selected ? com.google.android.material.R.attr.colorOnSecondaryContainer
                : com.google.android.material.R.attr.colorOnSurfaceVariant));
    }

    private LinearLayout.LayoutParams spaced() {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-2, -2);
        lp.rightMargin = a.dp(8);
        return lp;
    }

    private void hideKeyboard() {
        ((InputMethodManager) a.getSystemService(Context.INPUT_METHOD_SERVICE))
                .hideSoftInputFromWindow(input.getWindowToken(), 0);
    }
}
