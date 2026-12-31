package app.twinfiles;

import android.app.Dialog;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.text.*;
import android.text.style.BackgroundColorSpan;
import android.text.style.ForegroundColorSpan;
import android.view.*;
import android.widget.*;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowCompat;
import androidx.core.view.WindowInsetsCompat;
import com.google.android.material.appbar.MaterialToolbar;
import com.google.android.material.bottomsheet.BottomSheetDialog;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import java.io.File;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.*;
import java.util.regex.*;

/** The text editor: tabs, notices, floating panel, find and replace, drafts, diff and encodings. */
final class Editor {
    /** Writes the text somewhere and calls done only if it worked. */
    interface Saver { void save(String body, Charset charset, Runnable done); }

    private static final class Change {
        final int start;
        final String removed, added;
        Change(int start, String removed, String added) { this.start = start; this.removed = removed; this.added = added; }
    }

    /** One open tab. */
    private static final class Doc {
        String name, ext, text, saved, draft, stamp;
        File file, source;
        Charset charset;
        Saver saver;
        boolean recoded;
        int cursor;
        final Deque<Change> undo = new ArrayDeque<>(), redo = new ArrayDeque<>();
    }

    private final MainActivity a;
    private final boolean night;
    private final Dialog dialog;
    private final List<Doc> docs = new ArrayList<>();
    private Doc doc;
    private boolean replaying;

    private MaterialToolbar bar;
    private MenuItem saveItem;
    private Lint.Editor input;
    private ScrollView scroll;
    private HorizontalScrollView tabScroll;
    private LinearLayout tabs, notice, banner, pill, missing, find, replaceRow;
    private TextView bannerText, count, findError, languageButton;
    private ImageView undoButton, redoButton, saveButton;
    private EditText query, replacement;
    private boolean matchCase, wholeWords, regex;
    private final List<Map.Entry<Integer, String>> issues = new ArrayList<>();
    private int issue;
    private final Runnable analyse = this::analyse;

    static void open(MainActivity a, String name, String text, File file, File source, Charset charset, Saver saver) {
        new Editor(a).start(a, name, text, file, source, charset, saver);
    }

    private Editor(MainActivity a) {
        this.a = a;
        night = (a.getResources().getConfiguration().uiMode & android.content.res.Configuration.UI_MODE_NIGHT_MASK)
                == android.content.res.Configuration.UI_MODE_NIGHT_YES;
        dialog = new Dialog(a, R.style.App);
    }

    private void start(MainActivity activity, String name, String text, File file, File source, Charset charset,
            Saver saver) {
        Doc first = new Doc();
        first.name = name;
        first.file = file;
        first.source = source;
        first.charset = charset;
        first.saver = saver;
        prepare(first, text);
        // a decompiled text is not on disk yet, so it can be saved as it is
        first.recoded = source == null && !file.exists();
        docs.add(first);
        build();
        show(first);
        dialog.show();
    }

    private void prepare(Doc d, String text) {
        d.ext = d.name.substring(d.name.lastIndexOf('.') + 1).toLowerCase(Locale.ROOT);
        // the EditText keeps the text as given, so this is what "unchanged" means
        d.text = text;
        d.saved = text;
        if (d.source != null) {
            d.stamp = stamp(d.source);
            try {
                File draft = draftFile(d);
                if (draft.isFile()) {
                    String kept = new String(Files.readAllBytes(draft.toPath()), StandardCharsets.UTF_8);
                    if (kept.equals(text)) draft.delete(); else d.draft = kept;
                }
            } catch (IOException ignored) { }
        }
    }

    // ---------------------------------------------------------------- layout

    private void build() {
        LinearLayout box = column();
        box.setBackgroundColor(color(com.google.android.material.R.attr.colorSurface));

        bar = new MaterialToolbar(a);
        bar.setTitleTextAppearance(a, com.google.android.material.R.style.TextAppearance_Material3_TitleLarge);
        bar.setSubtitleTextAppearance(a, com.google.android.material.R.style.TextAppearance_Material3_BodySmall);
        bar.setNavigationIcon(R.drawable.ic_back);
        bar.setNavigationContentDescription("Close");
        bar.setNavigationOnClickListener(v -> close());
        saveItem = bar.getMenu().add("Save");
        saveItem.setIcon(R.drawable.ic_save);
        saveItem.setShowAsAction(MenuItem.SHOW_AS_ACTION_ALWAYS);
        saveItem.setVisible(false);
        saveItem.setOnMenuItemClickListener(i -> { save(); return true; });
        MenuItem search = bar.getMenu().add("Find");
        search.setIcon(R.drawable.ic_search);
        search.setShowAsAction(MenuItem.SHOW_AS_ACTION_ALWAYS);
        search.setOnMenuItemClickListener(i -> { showFind(find.getVisibility() != View.VISIBLE); return true; });
        menu("Unsaved changes", () -> compare("Unsaved changes", doc.saved, input.getText().toString()));
        menu("Encoding", this::encodings);
        menu("Language", this::languages);
        menu("Outline", this::outline);
        menu("Pin / unpin", this::pin);
        box.addView(bar);

        tabScroll = new HorizontalScrollView(a);
        tabScroll.setHorizontalScrollBarEnabled(false);
        tabs = new LinearLayout(a);
        tabs.setGravity(Gravity.CENTER_VERTICAL);
        tabs.setPadding(dp(12), 0, dp(12), dp(4));
        tabScroll.addView(tabs);
        box.addView(tabScroll);

        notice = column();
        box.addView(notice);
        buildWarning(box);

        scroll = new ScrollView(a);
        scroll.setFillViewport(true);
        input = new Lint.Editor(a);
        input.setTypeface(Screens.face(input.getContext(), "editorFont"));
        input.setTextSize(13);
        input.setTextColor(color(com.google.android.material.R.attr.colorOnSurface));
        input.setGravity(Gravity.TOP);
        input.setBackground(null);
        input.setPadding(dp(48), dp(8), dp(8), dp(112));
        input.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE
                | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        scroll.addView(input, new FrameLayout.LayoutParams(-1, -2));
        input.addTextChangedListener(new TextWatcher() {
            private String old = "";
            public void beforeTextChanged(CharSequence s, int start, int length, int after) {
                old = s.subSequence(start, start + length).toString();
            }
            public void onTextChanged(CharSequence s, int start, int before, int length) {
                if (replaying) return;
                doc.undo.push(new Change(start, old, s.subSequence(start, start + length).toString()));
                if (doc.undo.size() > 200) doc.undo.removeLast();
                doc.redo.clear();
            }
            public void afterTextChanged(Editable s) {
                if (replaying) return;
                status();
                input.removeCallbacks(analyse);
                input.postDelayed(analyse, 400);
            }
        });

        FrameLayout body = new FrameLayout(a);
        body.addView(scroll, new FrameLayout.LayoutParams(-1, -1));
        buildMissing();
        body.addView(missing, new FrameLayout.LayoutParams(-1, -1));
        buildPill();
        FrameLayout.LayoutParams floating = new FrameLayout.LayoutParams(-2, -2,
                Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL);
        floating.bottomMargin = dp(16);
        body.addView(pill, floating);
        box.addView(body, new LinearLayout.LayoutParams(-1, 0, 1));

        buildFind();
        box.addView(find);

        dialog.setContentView(box);
        Window window = dialog.getWindow();
        WindowCompat.setDecorFitsSystemWindows(window, false);
        WindowCompat.getInsetsController(window, box).setAppearanceLightStatusBars(!night);
        WindowCompat.getInsetsController(window, box).setAppearanceLightNavigationBars(!night);
        // keeps the panels above the system bars and the keyboard
        ViewCompat.setOnApplyWindowInsetsListener(box, (v, insets) -> {
            androidx.core.graphics.Insets space = insets.getInsets(
                    WindowInsetsCompat.Type.systemBars() | WindowInsetsCompat.Type.ime());
            v.setPadding(space.left, space.top, space.right, space.bottom);
            return WindowInsetsCompat.CONSUMED;
        });
        window.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE
                | WindowManager.LayoutParams.SOFT_INPUT_STATE_HIDDEN);
        window.setWindowAnimations(android.R.style.Animation_InputMethod);
        dialog.setOnKeyListener((d, key, event) -> {
            if (key != KeyEvent.KEYCODE_BACK) return false;
            if (event.getAction() == KeyEvent.ACTION_UP) {
                if (find.getVisibility() == View.VISIBLE) showFind(false);
                else close();
            }
            return true;
        });
        // coming back from another app: the file may have been changed or deleted
        box.getViewTreeObserver().addOnWindowFocusChangeListener(focused -> { if (focused) checkDisk(); });
    }

    private void menu(String title, Runnable action) {
        bar.getMenu().add(title).setOnMenuItemClickListener(i -> { action.run(); return true; });
    }

    private void buildPill() {
        pill = new LinearLayout(a);
        pill.setGravity(Gravity.CENTER_VERTICAL);
        pill.setPadding(dp(10), dp(8), dp(10), dp(8));
        pill.setBackground(round(color(com.google.android.material.R.attr.colorSurfaceContainerHigh), 36));
        pill.setElevation(dp(6));
        pill.setClickable(true);
        undoButton = button(R.drawable.ic_undo, "Undo", () -> step(doc.undo, doc.redo, true));
        redoButton = button(R.drawable.ic_redo, "Redo", () -> step(doc.redo, doc.undo, false));
        saveButton = button(R.drawable.ic_save, "Save", this::save);
        pill.addView(undoButton);
        pill.addView(redoButton);
        languageButton = text(languageName(docs.get(0).ext), 14, color(com.google.android.material.R.attr.colorOnSecondaryContainer));
        languageButton.setGravity(Gravity.CENTER);
        languageButton.setTypeface(Typeface.DEFAULT_BOLD);
        languageButton.setPadding(dp(16), dp(10), dp(16), dp(10));
        languageButton.setMinWidth(dp(82));
        languageButton.setBackground(round(color(com.google.android.material.R.attr.colorSecondaryContainer), 28));
        languageButton.setOnClickListener(v -> languages());
        pill.addView(languageButton, new LinearLayout.LayoutParams(-2, dp(44)));
        pill.addView(saveButton);
        pill.addView(button(R.drawable.ic_code, "Format", this::format));
    }

    private void buildWarning(LinearLayout box) {
        int fill = night ? 0xFF5C3D00 : 0xFFFFDEA6, on = night ? 0xFFFFDDB0 : 0xFF281900;
        banner = new LinearLayout(a);
        banner.setGravity(Gravity.CENTER_VERTICAL);
        banner.setPadding(dp(16), dp(2), dp(4), dp(2));
        banner.setBackground(round(fill, 20));
        banner.setVisibility(View.GONE);
        ImageView sign = new ImageView(a);
        sign.setImageResource(R.drawable.ic_warning);
        sign.setColorFilter(on);
        banner.addView(sign, new LinearLayout.LayoutParams(dp(22), dp(22)));
        bannerText = text("", 13, on);
        bannerText.setPadding(dp(14), 0, dp(8), 0);
        bannerText.setOnClickListener(v -> walk(0));
        banner.addView(bannerText, new LinearLayout.LayoutParams(0, -2, 1));
        ImageView previous = button(R.drawable.ic_up, "Previous problem", () -> walk(-1));
        previous.setColorFilter(on);
        ImageView next = button(R.drawable.ic_up, "Next problem", () -> walk(1));
        next.setColorFilter(on);
        next.setRotation(180);
        banner.addView(previous);
        banner.addView(next);
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(-1, -2);
        params.setMargins(dp(12), dp(4), dp(12), dp(4));
        box.addView(banner, params);
    }

    private void buildMissing() {
        missing = column();
        missing.setGravity(Gravity.CENTER);
        missing.setPadding(dp(32), 0, dp(32), 0);
        missing.setBackgroundColor(color(com.google.android.material.R.attr.colorSurface));
        missing.setClickable(true);
        missing.setVisibility(View.GONE);
        ImageView sign = new ImageView(a);
        sign.setImageResource(R.drawable.ic_warning);
        sign.setColorFilter(color(com.google.android.material.R.attr.colorOnSecondaryContainer));
        sign.setBackground(round(color(com.google.android.material.R.attr.colorSecondaryContainer), 40));
        sign.setPadding(dp(20), dp(20), dp(20), dp(20));
        missing.addView(sign, new LinearLayout.LayoutParams(dp(80), dp(80)));
        TextView title = text("The file is no longer here", 17, color(com.google.android.material.R.attr.colorOnSurface));
        title.setTypeface(Typeface.DEFAULT_BOLD);
        title.setPadding(0, dp(20), 0, dp(8));
        missing.addView(title, new LinearLayout.LayoutParams(-2, -2));
        TextView hint = text("It was moved or deleted. Refresh the folder.", 14,
                color(com.google.android.material.R.attr.colorOnSurfaceVariant));
        hint.setGravity(Gravity.CENTER);
        missing.addView(hint, new LinearLayout.LayoutParams(-2, -2));
        missing.addView(textButton("Try again", () -> { a.reload(); checkDisk(); }), new LinearLayout.LayoutParams(-2, -2));
        missing.addView(textButton("Write it back", () -> write(true)), new LinearLayout.LayoutParams(-2, -2));
    }

    // ---------------------------------------------------------------- tabs and state

    private void show(Doc next) {
        if (doc != null && doc != next) {
            doc.text = input.getText().toString();
            doc.cursor = Math.max(0, input.getSelectionStart());
        }
        doc = next;
        replaying = true;
        input.setText(doc.text);
        replaying = false;
        input.setSelection(Math.min(doc.cursor, input.length()));
        bar.setTitle(doc.name);
        issue = 0;
        notice.removeAllViews();
        missing.setVisibility(View.GONE);
        pill.setVisibility(find.getVisibility() == View.VISIBLE ? View.GONE : View.VISIBLE);
        if (doc.draft != null) draftNotice();
        fillTabs();
        status();
        analyse();
        checkDisk();
    }

    /** Tabs only make sense for real files, not for copies from archives or root mode. */
    private boolean tabbed() {
        Doc first = docs.get(0);
        return first.source != null && first.source.equals(first.file)
                && !first.file.getPath().startsWith(a.getCacheDir().getPath());
    }

    private void fillTabs() {
        tabScroll.setVisibility(tabbed() ? View.VISIBLE : View.GONE);
        tabs.removeAllViews();
        if (!tabbed()) return;
        for (Doc d : docs) {
            boolean current = d == doc;
            int fg = current ? color(com.google.android.material.R.attr.colorOnPrimary)
                    : color(com.google.android.material.R.attr.colorOnSurfaceVariant);
            LinearLayout tab = new LinearLayout(a);
            tab.setGravity(Gravity.CENTER_VERTICAL);
            tab.setPadding(dp(14), 0, docs.size() > 1 ? dp(4) : dp(14), 0);
            if (current) tab.setBackground(round(color(com.google.android.material.R.attr.colorPrimary), 18));
            tab.addView(text(d.name, 13, fg));
            if (docs.size() > 1) {
                ImageView cross = button(R.drawable.ic_add, "Close tab", () -> closeTab(d));
                cross.setRotation(45);
                cross.setColorFilter(fg);
                cross.setPadding(dp(8), dp(8), dp(8), dp(8));
                tab.addView(cross, new LinearLayout.LayoutParams(dp(32), dp(32)));
            }
            tab.setOnClickListener(v -> { if (d != doc) show(d); });
            tabs.addView(tab, new LinearLayout.LayoutParams(-2, dp(36)));
        }
        ImageView add = button(R.drawable.ic_add, "Open another file", this::pickFile);
        tabs.addView(add, new LinearLayout.LayoutParams(dp(40), dp(40)));
    }

    private void closeTab(Doc d) {
        Runnable remove = () -> {
            int at = docs.indexOf(d);
            docs.remove(d);
            if (d == doc) {
                doc = null;
                show(docs.get(Math.max(0, at - 1)));
            } else fillTabs();
        };
        if (!dirty(d)) { remove.run(); return; }
        new MaterialAlertDialogBuilder(a).setTitle("Discard changes in " + d.name + "?")
                .setNegativeButton("Keep editing", null)
                .setPositiveButton("Discard", (x, w) -> { draftFile(d).delete(); remove.run(); }).show();
    }

    private void pickFile() {
        File[] found = doc.file.getParentFile() == null ? null : doc.file.getParentFile().listFiles();
        List<File> choices = new ArrayList<>();
        if (found != null) for (File f : found) {
            if (!f.isFile() || f.length() > 1024 * 1024 || !f.getName().toLowerCase(Locale.ROOT).matches(
                    ".*\\.(txt|md|log|json|xml|html|htm|css|js|ts|java|kt|kts|c|h|cpp|hpp|cs|py|sh|smali|go|rs|php|gradle|yml|yaml|toml|ini|cfg|conf|properties|pro|lua|sql|csv)"))
                continue;
            boolean already = false;
            for (Doc d : docs) already |= f.equals(d.file);
            if (!already) choices.add(f);
        }
        if (choices.isEmpty()) { a.toast("No other text files in this folder"); return; }
        choices.sort(Comparator.comparing(File::getName, String.CASE_INSENSITIVE_ORDER));
        BottomSheetDialog sheet = new BottomSheetDialog(a);
        LinearLayout list = sheet(sheet, "Open file");
        for (File f : choices) row(list, f.getName(), null, false, () -> {
            try {
                byte[] bytes = Files.readAllBytes(f.toPath());
                Doc d = new Doc();
                d.name = f.getName();
                d.file = f;
                d.source = f;
                d.charset = guess(bytes);
                d.saver = (body, charset, done) -> a.run(() -> Files.write(f.toPath(), body.getBytes(charset)), done);
                prepare(d, new String(bytes, d.charset));
                docs.add(d);
                sheet.dismiss();
                show(d);
            } catch (IOException e) { a.toast(e.getMessage()); }
        });
        sheet.show();
    }

    private static Charset guess(byte[] bytes) throws IOException {
        if (bytes.length > 1 && ((bytes[0] == -1 && bytes[1] == -2) || (bytes[0] == -2 && bytes[1] == -1)))
            return StandardCharsets.UTF_16;
        try {
            StandardCharsets.UTF_8.newDecoder().decode(ByteBuffer.wrap(bytes));
            return StandardCharsets.UTF_8;
        } catch (CharacterCodingException e) {
            for (byte b : bytes) if (b == 0) throw new IOException("This is not a text file");
            return Charset.forName("windows-1251");
        }
    }

    private boolean dirty(Doc d) {
        String now = d == doc ? input.getText().toString() : d.text;
        return d.recoded || !d.saved.equals(now);
    }

    private void status() {
        boolean changed = dirty(doc);
        File parent = doc.file.getParentFile();
        String folder = parent == null ? "" : parent.getName();
        File above = parent == null ? null : parent.getParentFile();
        if (above != null && !above.getName().isEmpty()) folder = above.getName() + " \u203a " + folder;
        bar.setSubtitle((changed ? "Not saved \u00b7 " : "") + folder);
        if (languageButton != null) languageButton.setText(languageName(doc.ext));
        enable(undoButton, !doc.undo.isEmpty());
        enable(redoButton, !doc.redo.isEmpty());
        saveButton.setEnabled(changed);
        saveButton.setBackground(round(color(changed ? com.google.android.material.R.attr.colorPrimary
                : com.google.android.material.R.attr.colorSurfaceContainerHighest), 24));
        saveButton.setColorFilter(color(changed ? com.google.android.material.R.attr.colorOnPrimary
                : com.google.android.material.R.attr.colorOutline));
        saveItem.setEnabled(changed);
    }

    private void enable(View view, boolean on) {
        view.setEnabled(on);
        view.setAlpha(on ? 1f : 0.35f);
    }

    /** Runs a moment after typing stops: colors, problems, matches and the draft. */
    private void analyse() {
        highlight(input.getText(), doc.ext);
        SortedMap<Integer, String> problems = Lint.check(input.getText().toString(), doc.ext);
        input.show(problems);
        issues.clear();
        issues.addAll(problems.entrySet());
        issue = Math.min(issue, Math.max(0, issues.size() - 1));
        banner.setVisibility(issues.isEmpty() ? View.GONE : View.VISIBLE);
        describeIssue();
        if (find.getVisibility() == View.VISIBLE) mark(matches(), -1);
        // a draft that still waits for an answer must not be overwritten
        if (doc.source == null || doc.draft != null) return;
        File draft = draftFile(doc);
        if (!dirty(doc)) { draft.delete(); return; }
        try { Files.write(draft.toPath(), input.getText().toString().getBytes(StandardCharsets.UTF_8)); }
        catch (IOException ignored) { }
    }

    private File draftFile(Doc d) {
        File folder = new File(a.getFilesDir(), "drafts");
        folder.mkdirs();
        return new File(folder, UUID.nameUUIDFromBytes(d.file.getPath().getBytes(StandardCharsets.UTF_8)).toString());
    }

    private static String stamp(File f) { return f.lastModified() + ":" + f.length(); }

    // ---------------------------------------------------------------- saving and notices

    private void save() {
        if (doc.source != null && !doc.source.exists()) { checkDisk(); return; }
        if (doc.source != null && !doc.stamp.equals(stamp(doc.source))) { externalNotice(); return; }
        write(false);
    }

    private void write(boolean restoring) {
        Doc target = doc;
        String body = input.getText().toString();
        if (!target.charset.newEncoder().canEncode(body)) {
            a.toast(target.charset.name() + " cannot store some characters. Choose another encoding in Save in.");
            return;
        }
        target.saver.save(body, target.charset, () -> {
            target.saved = body;
            target.recoded = false;
            target.draft = null;
            if (target.source != null) target.stamp = stamp(target.source);
            draftFile(target).delete();
            if (doc == target) {
                notice.removeAllViews();
                if (restoring) checkDisk();
                status();
            }
        });
    }

    private void checkDisk() {
        if (doc == null || doc.source == null) return;
        if (!doc.source.exists()) {
            missing.setVisibility(View.VISIBLE);
            pill.setVisibility(View.GONE);
            banner.setVisibility(View.GONE);
            return;
        }
        if (missing.getVisibility() == View.VISIBLE) {
            missing.setVisibility(View.GONE);
            pill.setVisibility(View.VISIBLE);
            describeIssue();
            banner.setVisibility(issues.isEmpty() ? View.GONE : View.VISIBLE);
        }
        if (!doc.stamp.equals(stamp(doc.source))) externalNotice();
    }

    private String onDisk() throws IOException {
        return new String(Files.readAllBytes(doc.source.toPath()), doc.charset);
    }

    private void externalNotice() {
        notice("Another app has changed this file. Your text is still here.",
                night ? 0xFF4A3B00 : 0xFFFCE8A0, night ? 0xFFFFE08A : 0xFF221B00,
                new String[]{"Keep mine", "Compare", "Read again"}, new Runnable[]{
                        () -> {
                            doc.stamp = stamp(doc.source);
                            doc.recoded = true; // the file differs, so Save stays available
                            notice.removeAllViews();
                            status();
                        },
                        () -> {
                            try { compare("File on disk and your text", onDisk(), input.getText().toString()); }
                            catch (IOException e) { a.toast(e.getMessage()); }
                        },
                        () -> {
                            try { reread(doc.charset); notice.removeAllViews(); }
                            catch (IOException e) { a.toast(e.getMessage()); }
                        }});
    }

    private void draftNotice() {
        String date = java.text.DateFormat.getDateTimeInstance(java.text.DateFormat.MEDIUM,
                java.text.DateFormat.SHORT, Locale.US).format(new Date(draftFile(doc).lastModified()));
        notice("Unsaved changes from " + date,
                color(com.google.android.material.R.attr.colorSecondaryContainer),
                color(com.google.android.material.R.attr.colorOnSecondaryContainer),
                new String[]{"Discard", "Compare", "Restore"}, new Runnable[]{
                        () -> {
                            doc.draft = null;
                            draftFile(doc).delete();
                            notice.removeAllViews();
                        },
                        () -> compare("Unsaved changes", doc.saved, doc.draft),
                        () -> {
                            String kept = doc.draft;
                            doc.draft = null;
                            input.getText().replace(0, input.length(), kept);
                            notice.removeAllViews();
                        }});
    }

    private void notice(String message, int fill, int on, String[] labels, Runnable[] actions) {
        notice.removeAllViews();
        LinearLayout card = column();
        card.setBackground(round(fill, 20));
        card.setPadding(dp(16), dp(12), dp(8), dp(4));
        card.addView(text(message, 13, on));
        LinearLayout buttons = new LinearLayout(a);
        buttons.setGravity(Gravity.END);
        for (int i = 0; i < labels.length; i++) {
            TextView button = textButton(labels[i], actions[i]);
            button.setTextColor(on);
            buttons.addView(button);
        }
        card.addView(buttons);
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(-1, -2);
        params.setMargins(dp(12), dp(4), dp(12), dp(4));
        notice.addView(card, params);
    }

    private void reread(Charset charset) throws IOException {
        String fresh = new String(Files.readAllBytes(doc.source.toPath()), charset);
        doc.charset = charset;
        replaying = true;
        input.setText(fresh);
        replaying = false;
        doc.saved = input.getText().toString();
        doc.stamp = stamp(doc.source);
        doc.recoded = false;
        doc.undo.clear();
        doc.redo.clear();
        draftFile(doc).delete();
        status();
        analyse();
    }

    private void close() {
        boolean unsaved = false;
        for (Doc d : docs) unsaved |= dirty(d);
        if (!unsaved) { dialog.dismiss(); return; }
        new MaterialAlertDialogBuilder(a).setTitle("Discard unsaved changes?")
                .setNegativeButton("Keep editing", null)
                .setPositiveButton("Discard", (x, w) -> {
                    input.removeCallbacks(analyse);
                    for (Doc d : docs) if (dirty(d)) draftFile(d).delete();
                    dialog.dismiss();
                }).show();
    }

    // ---------------------------------------------------------------- editing tools

    private void step(Deque<Change> from, Deque<Change> to, boolean back) {
        Change c = from.poll();
        if (c == null) return;
        replaying = true;
        input.getText().replace(c.start, c.start + (back ? c.added : c.removed).length(), back ? c.removed : c.added);
        replaying = false;
        input.setSelection(c.start + (back ? c.removed : c.added).length());
        to.push(c);
        status();
        input.removeCallbacks(analyse);
        input.postDelayed(analyse, 400);
    }

    /** Indents JSON; for other text removes spaces at the ends of lines. */
    private void format() {
        String old = input.getText().toString();
        String result;
        if (doc.ext.equals("json")) {
            if (!issues.isEmpty()) { a.toast("Fix the errors first"); return; }
            result = indentJson(old);
        } else result = old.replaceAll("(?m)[ \\t]+$", "");
        if (result.equals(old)) { a.toast("Already formatted"); return; }
        input.getText().replace(0, input.length(), result);
    }

    private static String indentJson(String json) {
        StringBuilder out = new StringBuilder();
        int depth = 0;
        boolean quoted = false;
        for (int i = 0; i < json.length(); i++) {
            char c = json.charAt(i);
            if (quoted) {
                out.append(c);
                if (c == '\\' && i + 1 < json.length()) out.append(json.charAt(++i));
                else if (c == '"') quoted = false;
            } else if (c == '"') {
                quoted = true;
                out.append(c);
            } else if (c == '{' || c == '[') {
                out.append(c).append('\n').append("  ".repeat(++depth));
            } else if (c == '}' || c == ']') {
                depth = Math.max(0, depth - 1);
                out.append('\n').append("  ".repeat(depth)).append(c);
            } else if (c == ',') {
                out.append(c).append('\n').append("  ".repeat(depth));
            } else if (c == ':') out.append(": ");
            else if (!Character.isWhitespace(c)) out.append(c);
        }
        return out.append('\n').toString();
    }

    private void jump(int offset) {
        input.setSelection(Math.min(offset, input.length()));
        if (input.getLayout() != null) scroll.smoothScrollTo(0, Math.max(0,
                input.getLayout().getLineTop(input.getLayout().getLineForOffset(offset)) - scroll.getHeight() / 3));
    }

    private void describeIssue() {
        if (issues.isEmpty()) return;
        Map.Entry<Integer, String> problem = issues.get(issue);
        String position = issues.size() > 1 ? (issue + 1) + "/" + issues.size() + " \u00b7 " : "";
        bannerText.setText(position + "Line " + (problem.getKey() + 1) + ": " + problem.getValue());
    }

    private void walk(int direction) {
        if (issues.isEmpty()) return;
        issue = Math.floorMod(issue + direction, issues.size());
        describeIssue();
        jump(input.lineStart(issues.get(issue).getKey()));
    }

    private void pin() {
        Set<String> pins = new HashSet<>(a.getPreferences(0).getStringSet("pins", new HashSet<>()));
        boolean added = pins.add(doc.file.getPath());
        if (!added) pins.remove(doc.file.getPath());
        a.getPreferences(0).edit().putStringSet("pins", pins).apply();
        a.toast(added ? "Pinned" : "Unpinned");
    }

    // ---------------------------------------------------------------- find and replace

    private void buildFind() {
        find = column();
        float r = dp(24);
        GradientDrawable back = new GradientDrawable();
        back.setColor(color(com.google.android.material.R.attr.colorSurfaceContainerHigh));
        back.setCornerRadii(new float[]{r, r, r, r, 0, 0, 0, 0});
        find.setBackground(back);
        find.setPadding(dp(12), dp(12), dp(12), dp(8));
        find.setVisibility(View.GONE);

        LinearLayout first = new LinearLayout(a);
        first.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout field = pillField();
        query = plainInput("Find");
        field.addView(query, new LinearLayout.LayoutParams(0, -1, 1));
        count = text("", 12, color(com.google.android.material.R.attr.colorOnSurfaceVariant));
        field.addView(count);
        first.addView(field, new LinearLayout.LayoutParams(0, dp(48), 1));
        first.addView(button(R.drawable.ic_up, "Previous", () -> next(false)));
        ImageView down = button(R.drawable.ic_up, "Next", () -> next(true));
        down.setRotation(180);
        first.addView(down);
        ImageView cross = button(R.drawable.ic_add, "Close search", () -> showFind(false));
        cross.setRotation(45);
        first.addView(cross);
        find.addView(first);

        findError = text("", 12, 0xFFD9372C);
        findError.setVisibility(View.GONE);
        findError.setPadding(dp(16), dp(4), 0, 0);
        find.addView(findError);

        HorizontalScrollView chipsScroll = new HorizontalScrollView(a);
        chipsScroll.setHorizontalScrollBarEnabled(false);
        LinearLayout chips = new LinearLayout(a);
        chips.setPadding(0, dp(8), 0, dp(4));
        chip(chips, "Replace", on -> replaceRow.setVisibility(on ? View.VISIBLE : View.GONE));
        chip(chips, "Match case", on -> { matchCase = on; mark(matches(), -1); });
        chip(chips, "Whole words", on -> { wholeWords = on; mark(matches(), -1); });
        chip(chips, "Regex", on -> { regex = on; mark(matches(), -1); });
        chipsScroll.addView(chips);
        find.addView(chipsScroll);

        replaceRow = new LinearLayout(a);
        replaceRow.setGravity(Gravity.CENTER_VERTICAL);
        replaceRow.setVisibility(View.GONE);
        LinearLayout other = pillField();
        replacement = plainInput("Replace with");
        other.addView(replacement, new LinearLayout.LayoutParams(0, -1, 1));
        replaceRow.addView(other, new LinearLayout.LayoutParams(0, dp(48), 1));
        replaceRow.addView(textButton("Replace", () -> replace(false)));
        replaceRow.addView(textButton("All", () -> replace(true)));
        find.addView(replaceRow);

        query.addTextChangedListener(new TextWatcher() {
            public void beforeTextChanged(CharSequence s, int start, int length, int after) { }
            public void onTextChanged(CharSequence s, int start, int before, int length) { }
            public void afterTextChanged(Editable s) { mark(matches(), -1); }
        });
        query.setOnEditorActionListener((v, id, e) -> { next(true); return true; });
    }

    private LinearLayout pillField() {
        LinearLayout field = new LinearLayout(a);
        field.setGravity(Gravity.CENTER_VERTICAL);
        field.setPadding(dp(16), 0, dp(16), 0);
        field.setBackground(round(color(com.google.android.material.R.attr.colorSurface), 24));
        return field;
    }

    private EditText plainInput(String hint) {
        EditText field = new EditText(a);
        field.setHint(hint);
        field.setSingleLine();
        field.setTextSize(14);
        field.setBackground(null);
        return field;
    }

    private void chip(LinearLayout row, String label, java.util.function.Consumer<Boolean> changed) {
        TextView chip = text(label, 13, 0);
        chip.setGravity(Gravity.CENTER);
        chip.setPadding(dp(14), 0, dp(14), 0);
        boolean[] on = {false};
        Runnable paint = () -> {
            GradientDrawable shape = round(on[0] ? color(com.google.android.material.R.attr.colorSecondaryContainer)
                    : Color.TRANSPARENT, 10);
            if (!on[0]) shape.setStroke(dp(1), color(com.google.android.material.R.attr.colorOutlineVariant));
            chip.setBackground(shape);
            chip.setTextColor(color(on[0] ? com.google.android.material.R.attr.colorOnSecondaryContainer
                    : com.google.android.material.R.attr.colorOnSurfaceVariant));
            chip.setText(on[0] ? "\u2713 " + label : label);
        };
        paint.run();
        chip.setOnClickListener(v -> {
            on[0] = !on[0];
            paint.run();
            changed.accept(on[0]);
        });
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(-2, dp(34));
        params.rightMargin = dp(8);
        row.addView(chip, params);
    }

    private void showFind(boolean show) {
        find.setVisibility(show ? View.VISIBLE : View.GONE);
        pill.setVisibility(show ? View.GONE : View.VISIBLE);
        saveItem.setVisible(show);
        if (show) {
            query.requestFocus();
            a.getSystemService(android.view.inputmethod.InputMethodManager.class).showSoftInput(query, 0);
            mark(matches(), -1);
        } else clearMarks();
    }

    private Pattern pattern() {
        String s = query.getText().toString();
        findError.setVisibility(View.GONE);
        if (s.isEmpty()) return null;
        if (!regex) s = Pattern.quote(s);
        if (wholeWords) s = "\\b(?:" + s + ")\\b";
        try {
            return Pattern.compile(s, matchCase ? Pattern.MULTILINE
                    : Pattern.MULTILINE | Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE);
        } catch (PatternSyntaxException e) {
            findError.setText("There is a mistake in the expression: " + e.getDescription());
            findError.setVisibility(View.VISIBLE);
            return null;
        }
    }

    private List<int[]> matches() {
        List<int[]> hits = new ArrayList<>();
        Pattern p = pattern();
        if (p != null) {
            Matcher m = p.matcher(input.getText());
            while (hits.size() < 5000 && m.find()) if (m.end() > m.start()) hits.add(new int[]{m.start(), m.end()});
        }
        count.setText(p == null ? "" : "0 / " + hits.size());
        return hits;
    }

    private void clearMarks() {
        Editable body = input.getText();
        for (BackgroundColorSpan s : body.getSpans(0, body.length(), BackgroundColorSpan.class)) body.removeSpan(s);
    }

    private void mark(List<int[]> hits, int current) {
        clearMarks();
        for (int i = 0; i < hits.size() && i < 500; i++)
            if (i != current) input.getText().setSpan(new BackgroundColorSpan(0x44FFC107),
                    hits.get(i)[0], hits.get(i)[1], Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        if (current >= 0) {
            input.getText().setSpan(new BackgroundColorSpan(0x99FFA000), hits.get(current)[0], hits.get(current)[1],
                    Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            count.setText((current + 1) + " / " + hits.size());
        }
    }

    private void next(boolean forward) {
        List<int[]> hits = matches();
        if (hits.isEmpty()) { mark(hits, -1); return; }
        int from = forward ? input.getSelectionEnd() : input.getSelectionStart();
        int index = forward ? 0 : hits.size() - 1;
        for (int i = 0; i < hits.size(); i++) {
            if (forward && hits.get(i)[0] >= from) { index = i; break; }
            if (!forward && hits.get(i)[1] <= from) index = i;
        }
        jump(hits.get(index)[0]);
        input.setSelection(hits.get(index)[0], hits.get(index)[1]);
        mark(hits, index);
    }

    private void replace(boolean all) {
        Pattern p = pattern();
        if (p == null) return;
        String with = replacement.getText().toString();
        if (!regex) with = Matcher.quoteReplacement(with);
        try {
            String body = input.getText().toString();
            Matcher m = p.matcher(body);
            if (all) {
                String result = m.replaceAll(with);
                if (!result.equals(body)) input.getText().replace(0, body.length(), result);
                mark(matches(), -1);
                return;
            }
            int from = input.getSelectionStart(), to = input.getSelectionEnd();
            if (from < to && m.find(from) && m.start() == from && m.end() == to) {
                StringBuffer out = new StringBuffer();
                m.appendReplacement(out, with);
                String piece = out.substring(from);
                input.getText().replace(from, to, piece);
                input.setSelection(from + piece.length());
            }
            next(true);
        } catch (IllegalArgumentException | IndexOutOfBoundsException e) {
            findError.setText("Bad replacement text");
            findError.setVisibility(View.VISIBLE);
        }
    }

    // ---------------------------------------------------------------- sheets

    private void encodings() {
        BottomSheetDialog sheet = new BottomSheetDialog(a);
        LinearLayout box = sheet(sheet, "Encoding");
        LinearLayout modes = new LinearLayout(a);
        TextView read = text("Read in", 14, 0), write = text("Save in", 14, 0);
        TextView hint = text("", 13, color(com.google.android.material.R.attr.colorOnSurfaceVariant));
        hint.setPadding(dp(4), dp(12), dp(4), dp(12));
        LinearLayout list = column();
        java.util.function.IntConsumer select = mode -> {
            TextView[] both = {read, write};
            for (int i = 0; i < 2; i++) {
                both[i].setBackground(i == mode ? round(color(com.google.android.material.R.attr.colorPrimary), 22) : null);
                both[i].setTextColor(color(i == mode ? com.google.android.material.R.attr.colorOnPrimary
                        : com.google.android.material.R.attr.colorOnSurfaceVariant));
            }
            hint.setText(mode == 0
                    ? "Choose another encoding if you see strange signs instead of letters. The file itself does not change."
                    : "The next Save writes the file in the chosen encoding.");
            list.removeAllViews();
            String[] names = {"UTF-8", "UTF-16LE", "UTF-16BE", "UTF-32LE", "UTF-32BE", "windows-1251", "KOI8-R",
                    "KOI8-U", "IBM866", "ISO-8859-5", "windows-1252"};
            for (String name : names) {
                if (!Charset.isSupported(name)) continue;
                Charset charset = Charset.forName(name);
                boolean cyrillic = name.matches("windows-1251|KOI8-.|IBM866|ISO-8859-5");
                row(list, name, cyrillic ? "Cyrillic" : null, charset.equals(doc.charset), () -> {
                    if (mode == 1) {
                        doc.charset = charset;
                        doc.recoded = true;
                        status();
                    } else {
                        if (doc.source == null) { a.toast("This text is not read from a file"); return; }
                        if (dirty(doc)) { a.toast("Save your changes first"); return; }
                        try { reread(charset); }
                        catch (IOException e) { a.toast(e.getMessage()); }
                    }
                    sheet.dismiss();
                });
            }
        };
        for (TextView tab : new TextView[]{read, write}) {
            tab.setGravity(Gravity.CENTER);
            modes.addView(tab, new LinearLayout.LayoutParams(0, dp(44), 1));
        }
        read.setOnClickListener(v -> select.accept(0));
        write.setOnClickListener(v -> select.accept(1));
        box.addView(modes);
        box.addView(hint);
        box.addView(list);
        select.accept(0);
        sheet.show();
    }

    private static String languageName(String ext) {
        switch (ext.toLowerCase(Locale.ROOT)) {
            case "java": return "Java";
            case "kt": case "kts": return "Kotlin";
            case "c": case "h": return "C";
            case "cpp": case "cc": case "cxx": case "hpp": return "C++";
            case "cs": return "C#";
            case "py": return "Python";
            case "js": case "jsx": return "JavaScript";
            case "ts": case "tsx": return "TypeScript";
            case "json": return "JSON";
            case "xml": case "axml": return "XML";
            case "html": case "htm": return "HTML";
            case "css": return "CSS";
            case "scss": return "SCSS";
            case "sh": case "bash": return "Shell";
            case "smali": return "Smali";
            case "go": return "Go";
            case "rs": return "Rust";
            case "php": return "PHP";
            case "rb": return "Ruby";
            case "swift": return "Swift";
            case "dart": return "Dart";
            case "lua": return "Lua";
            case "sql": return "SQL";
            case "gradle": return "Gradle";
            case "yml": case "yaml": return "YAML";
            case "toml": return "TOML";
            case "ini": case "cfg": case "conf": return "Config";
            case "properties": return "Properties";
            case "md": return "Markdown";
            case "txt": case "log": return "Plain Text";
            case "make": case "mk": return "Makefile";
            case "r": return "R";
            case "pl": return "Perl";
            case "ex": case "exs": return "Elixir";
            case "hs": return "Haskell";
            case "scala": return "Scala";
            case "groovy": return "Groovy";
            case "vue": return "Vue";
            case "svelte": return "Svelte";
            default: return ext.isEmpty() ? "Plain Text" : ext.toUpperCase(Locale.ROOT);
        }
    }

    private void languages() {
        String[] kinds = {"java", "kt", "c", "cpp", "cs", "py", "js", "ts", "json", "xml",
                "html", "css", "scss", "sh", "smali", "go", "rs", "php", "rb", "swift",
                "dart", "lua", "sql", "gradle", "yaml", "toml", "ini", "properties", "md",
                "txt", "mk", "r", "pl", "ex", "hs", "scala", "groovy", "vue", "svelte"};
        String[] titles = {"Java", "Kotlin", "C", "C++", "C#", "Python", "JavaScript", "TypeScript",
                "JSON", "XML", "HTML", "CSS", "SCSS", "Shell / Bash", "Smali", "Go", "Rust",
                "PHP", "Ruby", "Swift", "Dart", "Lua", "SQL", "Gradle", "YAML", "TOML", "INI",
                "Properties", "Markdown", "Plain Text", "Makefile", "R", "Perl", "Elixir",
                "Haskell", "Scala", "Groovy", "Vue", "Svelte"};
        new MaterialAlertDialogBuilder(a).setTitle("Language").setItems(titles, (d, i) -> {
            doc.ext = kinds[i];
            status();
            analyse();
        }).show();
    }

    private void outline() {
        Pattern declaration = Pattern.compile("^\\s*(?:(?:public|private|protected|static|final|abstract|synchronized|"
                + "override|suspend|export|async)\\s+)*(?:(?:class|interface|enum|record|struct|fun|def|function|func|fn)\\s+\\w.*"
                + "|(?!(?:return|new|else|throw)\\b)[\\w<>\\[\\].,]+\\s+\\w+\\s*\\([^;=]*)$");
        String[] lines = input.getText().toString().split("\n", -1);
        List<String> names = new ArrayList<>();
        List<Integer> numbers = new ArrayList<>();
        for (int i = 0; i < lines.length && names.size() < 1000; i++) {
            if (lines[i].length() > 300 || !declaration.matcher(lines[i]).find()) continue;
            names.add((i + 1) + "  " + lines[i].replace("{", "").trim());
            numbers.add(i);
        }
        if (names.isEmpty()) { a.toast("No classes or functions found"); return; }
        new MaterialAlertDialogBuilder(a).setTitle("Outline")
                .setItems(names.toArray(new String[0]), (d, i) -> jump(input.lineStart(numbers.get(i)))).show();
    }

    /** Line by line difference, shown as a sheet with removed lines in red and added ones in green. */
    private void compare(String title, String before, String after) {
        String[] x = before.split("\n", -1), y = after.split("\n", -1);
        int head = 0, tail = 0;
        while (head < x.length && head < y.length && x[head].equals(y[head])) head++;
        while (tail < x.length - head && tail < y.length - head
                && x[x.length - 1 - tail].equals(y[y.length - 1 - tail])) tail++;
        int n = x.length - head - tail, m = y.length - head - tail;
        BottomSheetDialog sheet = new BottomSheetDialog(a);
        LinearLayout box = sheet(sheet, title);
        int muted = color(com.google.android.material.R.attr.colorOnSurfaceVariant);
        if (n == 0 && m == 0) box.addView(text("No differences", 14, muted));
        else if ((long) n * m > 4_000_000L) box.addView(text("Too many differences to show", 14, muted));
        else {
            int[][] common = new int[n + 1][m + 1];
            for (int i = n - 1; i >= 0; i--)
                for (int j = m - 1; j >= 0; j--)
                    common[i][j] = x[head + i].equals(y[head + j]) ? common[i + 1][j + 1] + 1
                            : Math.max(common[i + 1][j], common[i][j + 1]);
            List<String> rows = new ArrayList<>();
            for (int i = Math.max(0, head - 3); i < head; i++) rows.add(" " + (i + 1) + "   " + x[i]);
            int added = 0, removed = 0;
            for (int i = 0, j = 0; i < n || j < m; ) {
                if (i < n && j < m && x[head + i].equals(y[head + j])) {
                    rows.add(" " + (head + j + 1) + "   " + x[head + i]);
                    i++;
                    j++;
                } else if (i < n && (j == m || common[i + 1][j] >= common[i][j + 1])) {
                    rows.add("-" + (head + i + 1) + " - " + x[head + i++]);
                    removed++;
                } else {
                    rows.add("+" + (head + j + 1) + " + " + y[head + j++]);
                    added++;
                }
            }
            for (int i = y.length - tail; i < Math.min(y.length, y.length - tail + 3); i++)
                rows.add(" " + (i + 1) + "   " + y[i]);
            TextView summary = text("Added lines: " + added + ", removed: " + removed, 13, muted);
            summary.setPadding(0, 0, 0, dp(12));
            box.addView(summary);
            for (int i = 0; i < rows.size() && i < 500; i++) {
                String line = rows.get(i);
                TextView view = text(line.substring(1), 12, color(com.google.android.material.R.attr.colorOnSurface));
                view.setTypeface(Screens.face(view.getContext(), "editorFont"));
                view.setPadding(dp(8), dp(2), dp(8), dp(2));
                if (line.charAt(0) == '-') view.setBackgroundColor(0x44E5484D);
                if (line.charAt(0) == '+') view.setBackgroundColor(0x4430A46C);
                box.addView(view, new LinearLayout.LayoutParams(-1, -2));
            }
        }
        sheet.show();
    }

    private LinearLayout sheet(BottomSheetDialog sheet, String title) {
        LinearLayout outer = column();
        outer.addView(new com.google.android.material.bottomsheet.BottomSheetDragHandleView(a),
                new LinearLayout.LayoutParams(-1, -2));
        LinearLayout box = column();
        box.setPadding(dp(16), 0, dp(16), dp(24));
        TextView heading = text(title, 22, color(com.google.android.material.R.attr.colorOnSurface));
        heading.setPadding(0, 0, 0, dp(12));
        box.addView(heading);
        androidx.core.widget.NestedScrollView scrolling = new androidx.core.widget.NestedScrollView(a);
        scrolling.addView(box);
        outer.addView(scrolling);
        sheet.setContentView(outer);
        sheet.getBehavior().setState(com.google.android.material.bottomsheet.BottomSheetBehavior.STATE_EXPANDED);
        sheet.getBehavior().setSkipCollapsed(true);
        return box;
    }

    private void row(LinearLayout list, String title, String subtitle, boolean chosen, Runnable tap) {
        LinearLayout row = column();
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setMinimumHeight(dp(52));
        row.setPadding(dp(16), dp(8), dp(16), dp(8));
        row.setBackground(round(color(chosen ? com.google.android.material.R.attr.colorSecondaryContainer
                : com.google.android.material.R.attr.colorSurfaceContainerHigh), 8));
        row.addView(text(title, 15, color(com.google.android.material.R.attr.colorOnSurface)));
        if (subtitle != null)
            row.addView(text(subtitle, 12, color(com.google.android.material.R.attr.colorOnSurfaceVariant)));
        row.setOnClickListener(v -> tap.run());
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(-1, -2);
        params.bottomMargin = dp(2);
        list.addView(row, params);
    }

    // ---------------------------------------------------------------- small helpers

    private void highlight(Editable body, String ext) {
        boolean hash = ext.matches("py|sh|rb|yml|yaml|toml|properties|pl|smali");
        boolean markup = ext.matches("xml|svg");
        boolean code = hash || markup || ext.matches("java|kt|kts|c|h|hpp|hh|hxx|cpp|cc|cxx|cs|js|jsx|ts|tsx|json|go|rs|php|swift|dart|css|gradle|lua|sql|cmake|mk|glsl|vert|frag");
        for (ForegroundColorSpan s : body.getSpans(0, body.length(), ForegroundColorSpan.class)) body.removeSpan(s);
        if (!code || body.length() > 100000) return;
        spans(body, "\\b(def|class|import|from|return|if|elif|else|for|while|try|except|finally|catch|switch|case|break|continue|public|private|protected|static|final|void|int|long|float|double|boolean|char|new|this|self|fun|val|var|let|const|function|fn|func|struct|package|include|then|fi|do|done|echo|in|and|or|not|true|false|null|None|True|False|lambda|with|as|async|await)\\b", night ? 0xFFC678DD : 0xFF7B30A0);
        spans(body, "\\b\\w+(?=\\()", night ? 0xFF61AFEF : 0xFF1D5FBF);
        spans(body, "\\b\\d+(\\.\\d+)?\\b", night ? 0xFFD19A66 : 0xFF9A5B00);
        if (markup) spans(body, "</?[\\w:.-]+|/?>", night ? 0xFFE06C75 : 0xFF00639B);
        spans(body, "\"(\\\\.|[^\"\\\\\\n])*\"|'(\\\\.|[^'\\\\\\n])*'", night ? 0xFF98C379 : 0xFF2E7D32);
        spans(body, markup ? "<!--[\\s\\S]*?-->" : hash ? "(?m)(^|\\s)#.*" : "(?m)(^|\\s)//.*|/\\*[\\s\\S]*?\\*/",
                night ? 0xFF7F848E : 0xFF6E737C);
    }

    private static void spans(Editable body, String expression, int color) {
        Matcher m = Pattern.compile(expression).matcher(body);
        while (m.find()) body.setSpan(new ForegroundColorSpan(color), m.start(), m.end(),
                Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
    }

    private int dp(int value) { return Math.round(value * a.getResources().getDisplayMetrics().density); }

    private int color(int attribute) {
        return com.google.android.material.color.MaterialColors.getColor(a, attribute, 0xFF888888);
    }

    private GradientDrawable round(int fill, int radius) {
        GradientDrawable shape = new GradientDrawable();
        shape.setColor(fill);
        shape.setCornerRadius(dp(radius));
        return shape;
    }

    private LinearLayout column() {
        LinearLayout box = new LinearLayout(a);
        box.setOrientation(LinearLayout.VERTICAL);
        return box;
    }

    private TextView text(CharSequence value, int sp, int color) {
        TextView view = new TextView(a);
        view.setText(value);
        view.setTextSize(sp);
        view.setTextColor(color);
        return view;
    }

    private TextView textButton(String label, Runnable tap) {
        TextView view = text(label, 14, color(com.google.android.material.R.attr.colorPrimary));
        view.setTypeface(Typeface.DEFAULT_BOLD);
        view.setGravity(Gravity.CENTER);
        view.setMinimumHeight(dp(44));
        view.setPadding(dp(12), dp(8), dp(12), dp(8));
        view.setOnClickListener(v -> tap.run());
        return view;
    }

    private ImageView button(int icon, String description, Runnable tap) {
        ImageView view = new ImageView(a);
        view.setImageResource(icon);
        view.setColorFilter(color(com.google.android.material.R.attr.colorOnSurface));
        view.setContentDescription(description);
        view.setPadding(dp(12), dp(12), dp(12), dp(12));
        view.setOnClickListener(v -> tap.run());
        view.setLayoutParams(new LinearLayout.LayoutParams(dp(48), dp(48)));
        return view;
    }
}
