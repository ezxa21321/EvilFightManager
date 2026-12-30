package app.twinfiles;

import android.app.Dialog;
import android.security.keystore.*;
import android.text.*;
import android.text.style.ForegroundColorSpan;
import android.view.Gravity;
import android.webkit.WebView;
import android.widget.*;
import com.android.apksig.ApkSigner;
import com.google.android.material.appbar.MaterialToolbar;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.security.*;
import java.security.cert.X509Certificate;
import java.util.*;
import java.util.regex.*;

final class Tools {
    static void editor(MainActivity a, String name, String text, File file, MainActivity.Name save) {
        Dialog dialog = new Dialog(a, R.style.App);
        LinearLayout box = new LinearLayout(a);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setFitsSystemWindows(true);
        MaterialToolbar bar = new MaterialToolbar(a);
        bar.setTitle(name);
        bar.setTitleTextAppearance(a, com.google.android.material.R.style.TextAppearance_Material3_TitleMedium);
        Lint.Editor input = new Lint.Editor(a);
        input.setTypeface(android.graphics.Typeface.MONOSPACE);
        input.setTextSize(13);
        input.setGravity(Gravity.TOP);
        input.setBackground(null);
        float density = a.getResources().getDisplayMetrics().density;
        // room for the gutter on the left and for the floating panel below
        input.setPadding(Math.round(48 * density), 16, Math.round(8 * density), Math.round(112 * density));
        input.setText(text);
        input.setFocusable(false);

        Deque<Edit> undo = new ArrayDeque<>(), redo = new ArrayDeque<>();
        boolean[] replaying = {false};
        String[] saved = {input.getText().toString()};
        Runnable status = () -> bar.setSubtitle((input.isFocusable() ? "Editing" : "Read only")
                + (saved[0].contentEquals(input.getText()) ? "" : " \u2022 not saved"));
        String[] ext = {name.substring(name.lastIndexOf('.') + 1).toLowerCase(Locale.ROOT)};
        ScrollView scroll = new ScrollView(a);
        java.util.function.IntConsumer jump = line -> {
            int offset = input.lineStart(line);
            if (input.isFocusable()) input.setSelection(offset);
            if (input.getLayout() != null) scroll.smoothScrollTo(0, Math.max(0,
                    input.getLayout().getLineTop(input.getLayout().getLineForOffset(offset)) - scroll.getHeight() / 3));
        };

        // the warning banner: what is wrong, with arrows to walk through the problems
        boolean night = (a.getResources().getConfiguration().uiMode
                & android.content.res.Configuration.UI_MODE_NIGHT_MASK) == android.content.res.Configuration.UI_MODE_NIGHT_YES;
        int amber = night ? 0xFF5C3D00 : 0xFFFFDEA6, onAmber = night ? 0xFFFFDDB0 : 0xFF281900;
        List<Map.Entry<Integer, String>> issues = new ArrayList<>();
        int[] current = {0};
        TextView message = new TextView(a);
        message.setTextColor(onAmber);
        message.setTextSize(14);
        message.setMaxLines(2);
        Runnable describe = () -> {
            if (issues.isEmpty()) return;
            Map.Entry<Integer, String> issue = issues.get(current[0]);
            String position = issues.size() > 1 ? (current[0] + 1) + "/" + issues.size() + " \u00b7 " : "";
            message.setText(position + "Line " + (issue.getKey() + 1) + ": " + issue.getValue());
        };
        java.util.function.IntConsumer walkIssues = direction -> {
            if (issues.isEmpty()) return;
            current[0] = Math.floorMod(current[0] + direction, issues.size());
            describe.run();
            jump.accept(issues.get(current[0]).getKey());
        };
        LinearLayout banner = new LinearLayout(a);
        banner.setGravity(Gravity.CENTER_VERTICAL);
        banner.setPadding(dp(a, 16), dp(a, 4), dp(a, 4), dp(a, 4));
        banner.setMinimumHeight(dp(a, 56));
        banner.setBackground(round(a, amber, 24));
        banner.setVisibility(android.view.View.GONE);
        banner.addView(icon(a, R.drawable.ic_warning, onAmber), new LinearLayout.LayoutParams(dp(a, 24), dp(a, 24)));
        message.setPadding(dp(a, 16), 0, dp(a, 8), 0);
        banner.addView(message, new LinearLayout.LayoutParams(0, -2, 1));
        ImageView previous = button(a, R.drawable.ic_up, "Previous problem", onAmber, () -> walkIssues.accept(-1));
        ImageView next = button(a, R.drawable.ic_up, "Next problem", onAmber, () -> walkIssues.accept(1));
        next.setRotation(180);
        banner.addView(previous);
        banner.addView(next);
        // tapping the text jumps to the problem shown
        message.setOnClickListener(v -> walkIssues.accept(0));

        Runnable paint = () -> {
            highlight(input.getText(), ext[0]);
            SortedMap<Integer, String> problems = Lint.check(input.getText().toString(), ext[0]);
            input.show(problems);
            issues.clear();
            issues.addAll(problems.entrySet());
            current[0] = Math.min(current[0], Math.max(0, issues.size() - 1));
            banner.setVisibility(issues.isEmpty() ? android.view.View.GONE : android.view.View.VISIBLE);
            describe.run();
        };
        input.addTextChangedListener(new TextWatcher() {
            private String old = "";
            public void beforeTextChanged(CharSequence s, int start, int count, int after) {
                old = s.subSequence(start, start + count).toString();
            }
            public void onTextChanged(CharSequence s, int start, int before, int count) {
                if (replaying[0]) return;
                undo.push(new Edit(start, old, s.subSequence(start, start + count).toString()));
                if (undo.size() > 200) undo.removeLast();
                redo.clear();
            }
            public void afterTextChanged(Editable s) {
                status.run();
                input.removeCallbacks(paint);
                input.postDelayed(paint, 400);
            }
        });
        java.util.function.BiConsumer<Deque<Edit>, Deque<Edit>> step = (from, to) -> {
            Edit e = from.poll();
            if (e == null) return;
            boolean back = from == undo;
            replaying[0] = true;
            input.getText().replace(e.start, e.start + (back ? e.added : e.removed).length(), back ? e.removed : e.added);
            replaying[0] = false;
            input.setSelection(e.start + (back ? e.removed : e.added).length());
            to.push(e);
        };

        // one action in the toolbar: Edit while reading, Save while editing
        android.view.MenuItem main = bar.getMenu().add("Edit");
        main.setIcon(R.drawable.ic_edit);
        main.setShowAsAction(2);
        main.setOnMenuItemClickListener(i -> {
            if (!input.isFocusable()) {
                input.setFocusableInTouchMode(true);
                input.requestFocus();
                a.getSystemService(android.view.inputmethod.InputMethodManager.class).showSoftInput(input, 0);
                main.setTitle("Save");
                main.setIcon(R.drawable.ic_save);
            } else {
                saved[0] = input.getText().toString();
                save.accept(saved[0]);
            }
            status.run();
            return true;
        });
        if (file != null && !file.getPath().startsWith(a.getCacheDir().getPath()))
            bar.getMenu().add("Pin / unpin").setOnMenuItemClickListener(i -> {
                Set<String> pins = new HashSet<>(a.getPreferences(0).getStringSet("pins", new HashSet<>()));
                boolean added = pins.add(file.getPath());
                if (!added) pins.remove(file.getPath());
                a.getPreferences(0).edit().putStringSet("pins", pins).apply();
                a.toast(added ? "Pinned: see the side menu" : "Unpinned");
                return true;
            });

        Runnable close = () -> {
            if (saved[0].contentEquals(input.getText())) dialog.dismiss();
            else new MaterialAlertDialogBuilder(a).setTitle("Discard unsaved changes?")
                    .setNegativeButton("Keep editing", null)
                    .setPositiveButton("Discard", (d, w) -> dialog.dismiss()).show();
        };
        bar.setNavigationIcon(R.drawable.ic_back);
        bar.setNavigationContentDescription("Close");
        bar.setNavigationOnClickListener(v -> close.run());
        dialog.setOnKeyListener((d, key, event) -> {
            if (key != android.view.KeyEvent.KEYCODE_BACK) return false;
            if (event.getAction() == android.view.KeyEvent.ACTION_UP) close.run();
            return true;
        });
        box.addView(bar);
        // the ScrollView gives momentum scrolling, which a bare EditText lacks
        scroll.setFillViewport(true);
        scroll.setSmoothScrollingEnabled(true);
        scroll.setScrollbarFadingEnabled(true);
        scroll.addView(input, new FrameLayout.LayoutParams(-1, -2));
        box.setLayoutTransition(new android.animation.LayoutTransition());
        LinearLayout.LayoutParams above = new LinearLayout.LayoutParams(-1, -2);
        above.setMargins(dp(a, 12), dp(a, 4), dp(a, 12), dp(a, 8));
        box.addView(banner, above);

        // floating panel: undo, redo, language, outline, search
        int plain = com.google.android.material.color.MaterialColors.getColor(bar,
                com.google.android.material.R.attr.colorOnSurface);
        LinearLayout panel = new LinearLayout(a);
        panel.setGravity(Gravity.CENTER_VERTICAL);
        panel.setPadding(dp(a, 12), dp(a, 10), dp(a, 12), dp(a, 10));
        panel.setBackground(round(a, com.google.android.material.color.MaterialColors.getColor(bar,
                com.google.android.material.R.attr.colorSurfaceContainerHighest), 40));
        panel.setElevation(dp(a, 6));
        panel.setClickable(true);
        panel.addView(button(a, R.drawable.ic_back, "Undo", plain, () -> step.accept(undo, redo)));
        panel.addView(button(a, R.drawable.ic_forward, "Redo", plain, () -> step.accept(redo, undo)));
        com.google.android.material.button.MaterialButton language =
                new com.google.android.material.button.MaterialButton(a);
        language.setText(languageName(ext[0]));
        language.setAllCaps(false);
        language.setOnClickListener(v -> {
            String[] kinds = {"java", "kt", "c", "cpp", "py", "js", "json", "xml", "html", "sh", "smali", "txt"};
            String[] titles = new String[kinds.length];
            for (int i = 0; i < kinds.length; i++) titles[i] = languageName(kinds[i]);
            new MaterialAlertDialogBuilder(a).setTitle("Language").setItems(titles, (d, i) -> {
                ext[0] = kinds[i];
                language.setText(titles[i]);
                paint.run();
            }).show();
        });
        panel.addView(language, new LinearLayout.LayoutParams(-2, dp(a, 56)));
        panel.addView(button(a, R.drawable.ic_outline, "Outline", plain, () -> outline(a, input, jump)));
        LinearLayout find = findBar(a, input, scroll, plain);
        find.setVisibility(android.view.View.GONE);
        panel.addView(button(a, R.drawable.ic_search, "Search", plain, () -> {
            find.setVisibility(android.view.View.VISIBLE);
            panel.setVisibility(android.view.View.GONE);
        }));
        find.addView(button(a, R.drawable.ic_add, "Close search", plain, () -> {
            find.setVisibility(android.view.View.GONE);
            panel.setVisibility(android.view.View.VISIBLE);
        }));
        find.getChildAt(find.getChildCount() - 1).setRotation(45);

        FrameLayout body = new FrameLayout(a);
        body.addView(scroll, new FrameLayout.LayoutParams(-1, -1));
        FrameLayout.LayoutParams floating = new FrameLayout.LayoutParams(-2, -2, Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL);
        floating.bottomMargin = dp(a, 16);
        body.addView(panel, floating);
        box.addView(body, new LinearLayout.LayoutParams(-1, 0, 1));
        box.addView(find);
        dialog.getWindow().setSoftInputMode(android.view.WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE);
        status.run();
        paint.run();
        dialog.setContentView(box);
        dialog.getWindow().setWindowAnimations(android.R.style.Animation_InputMethod);
        dialog.show();
    }

    private static int dp(android.content.Context c, int value) {
        return Math.round(value * c.getResources().getDisplayMetrics().density);
    }

    private static android.graphics.drawable.GradientDrawable round(android.content.Context c, int color, int radius) {
        android.graphics.drawable.GradientDrawable shape = new android.graphics.drawable.GradientDrawable();
        shape.setColor(color);
        shape.setCornerRadius(dp(c, radius));
        return shape;
    }

    private static ImageView icon(android.content.Context c, int res, int tint) {
        ImageView image = new ImageView(c);
        image.setImageResource(res);
        image.setColorFilter(tint);
        return image;
    }

    private static ImageView button(android.content.Context c, int res, String description, int tint, Runnable tap) {
        ImageView image = icon(c, res, tint);
        image.setPadding(dp(c, 12), dp(c, 12), dp(c, 12), dp(c, 12));
        image.setContentDescription(description);
        image.setOnClickListener(v -> tap.run());
        image.setLayoutParams(new LinearLayout.LayoutParams(dp(c, 48), dp(c, 48)));
        return image;
    }

    private static String languageName(String ext) {
        switch (ext) {
            case "java": return "Java";
            case "kt": case "kts": return "Kotlin";
            case "c": case "h": return "C";
            case "cpp": case "cc": case "cxx": case "hpp": case "hh": case "hxx": return "C++";
            case "py": return "Python";
            case "js": case "jsx": return "JavaScript";
            case "json": return "JSON";
            case "xml": case "svg": return "XML";
            case "html": case "htm": return "HTML";
            case "sh": return "Shell";
            case "smali": return "Smali";
            default: return "Text";
        }
    }

    /** Classes and functions of the file; tapping one jumps to its line. */
    private static void outline(MainActivity a, Lint.Editor input, java.util.function.IntConsumer jump) {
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
                .setItems(names.toArray(new String[0]), (d, i) -> jump.accept(numbers.get(i))).show();
    }

    private static LinearLayout findBar(MainActivity a, Lint.Editor input, ScrollView scroll, int tint) {
        LinearLayout bar = new LinearLayout(a);
        bar.setGravity(Gravity.CENTER_VERTICAL);
        bar.setPadding(dp(a, 16), dp(a, 4), dp(a, 4), dp(a, 4));
        EditText query = new EditText(a);
        query.setSingleLine();
        query.setHint("Search");
        query.setImeOptions(android.view.inputmethod.EditorInfo.IME_ACTION_SEARCH);
        bar.addView(query, new LinearLayout.LayoutParams(0, -2, 1));
        int[] at = {-1};
        java.util.function.IntConsumer move = direction -> {
            String text = input.getText().toString(), wanted = query.getText().toString();
            if (wanted.isEmpty()) return;
            Matcher m = Pattern.compile(Pattern.quote(wanted), Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE).matcher(text);
            List<Integer> hits = new ArrayList<>();
            while (m.find() && hits.size() < 10000) hits.add(m.start());
            if (hits.isEmpty()) { a.toast("Nothing found"); return; }
            int index = direction > 0 ? 0 : hits.size() - 1;
            for (int i = 0; i < hits.size(); i++) {
                if (direction > 0 && hits.get(i) > at[0]) { index = i; break; }
                if (direction < 0 && hits.get(i) < at[0]) index = i;
            }
            at[0] = hits.get(index);
            for (android.text.style.BackgroundColorSpan s : input.getText().getSpans(0, text.length(),
                    android.text.style.BackgroundColorSpan.class)) input.getText().removeSpan(s);
            input.getText().setSpan(new android.text.style.BackgroundColorSpan(0x66FFB300), at[0],
                    Math.min(text.length(), at[0] + wanted.length()), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            if (input.isFocusable()) input.setSelection(at[0]);
            if (input.getLayout() != null) scroll.smoothScrollTo(0, Math.max(0,
                    input.getLayout().getLineTop(input.getLayout().getLineForOffset(at[0])) - scroll.getHeight() / 3));
        };
        query.setOnEditorActionListener((v, id, e) -> { move.accept(1); return true; });
        bar.addView(button(a, R.drawable.ic_up, "Previous match", tint, () -> move.accept(-1)));
        ImageView down = button(a, R.drawable.ic_up, "Next match", tint, () -> move.accept(1));
        down.setRotation(180);
        bar.addView(down);
        return bar;
    }

    private static final class Edit {
        final int start;
        final String removed, added;
        Edit(int start, String removed, String added) { this.start = start; this.removed = removed; this.added = added; }
    }

    private static void add(MaterialToolbar bar, String title, int icon, Runnable action) {
        android.view.MenuItem item = bar.getMenu().add(title);
        item.setIcon(icon);
        item.setShowAsAction(2);
        item.setOnMenuItemClickListener(i -> { action.run(); return true; });
    }

    private static void highlight(Editable text, String ext) {
        boolean hash = ext.matches("py|sh|rb|yml|yaml|toml|properties|pl|smali");
        boolean markup = ext.matches("xml|html|htm|svg");
        boolean code = hash || markup || ext.matches("java|kt|kts|c|h|hpp|hh|hxx|cpp|cc|cxx|cs|js|jsx|ts|tsx|json|go|rs|php|swift|dart|css|gradle|lua|sql|cmake|mk|glsl|vert|frag");
        for (ForegroundColorSpan s : text.getSpans(0, text.length(), ForegroundColorSpan.class)) text.removeSpan(s);
        if (!code || text.length() > 100000) return;
        paint(text, "\\b(def|class|import|from|return|if|elif|else|for|while|try|except|finally|catch|switch|case|break|continue|public|private|protected|static|final|void|int|long|float|double|boolean|char|new|this|self|fun|val|var|let|const|function|fn|func|struct|package|include|then|fi|do|done|echo|in|and|or|not|true|false|null|None|True|False|lambda|with|as|async|await)\\b", 0xFFC678DD);
        paint(text, "\\b\\w+(?=\\()", 0xFF61AFEF);
        paint(text, "\\b\\d+(\\.\\d+)?\\b", 0xFFD19A66);
        if (markup) paint(text, "</?[\\w:.-]+|/?>", 0xFFE06C75);
        paint(text, "\"(\\\\.|[^\"\\\\\\n])*\"|'(\\\\.|[^'\\\\\\n])*'", 0xFF98C379);
        paint(text, markup ? "<!--[\\s\\S]*?-->" : hash ? "(?m)(^|\\s)#.*" : "(?m)(^|\\s)//.*|/\\*[\\s\\S]*?\\*/", 0xFF7F848E);
    }

    private static void paint(Editable text, String regex, int color) {
        Matcher m = Pattern.compile(regex).matcher(text);
        while (m.find()) text.setSpan(new ForegroundColorSpan(color), m.start(), m.end(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
    }

    /** Read-only viewer for text files too big to edit: 64 KB per page. */
    static void pages(MainActivity a, File f) {
        final int size = 64 * 1024;
        int count = (int) Math.max(1, (f.length() + size - 1) / size);
        int[] page = {0};
        TextView text = new TextView(a);
        text.setTypeface(android.graphics.Typeface.MONOSPACE);
        text.setTextSize(12);
        text.setTextIsSelectable(true);
        text.setPadding(32, 16, 32, 16);
        ScrollView scroll = new ScrollView(a);
        scroll.addView(text);
        androidx.appcompat.app.AlertDialog dialog = new MaterialAlertDialogBuilder(a).setTitle(f.getName()).setView(scroll)
                .setNeutralButton("Previous", null).setNegativeButton("Next", null).setPositiveButton("Close", null).show();
        Runnable load = () -> {
            try (RandomAccessFile file = new RandomAccessFile(f, "r")) {
                file.seek((long) page[0] * size);
                byte[] buffer = new byte[size];
                int read = Math.max(0, file.read(buffer));
                text.setText(new String(buffer, 0, read, StandardCharsets.UTF_8));
                dialog.setTitle(f.getName() + "  (" + (page[0] + 1) + "/" + count + ")");
                scroll.scrollTo(0, 0);
            } catch (IOException e) { a.toast(e.getMessage()); }
        };
        // set after show() so that paging does not close the window
        dialog.getButton(-3).setOnClickListener(v -> { if (page[0] > 0) { page[0]--; load.run(); } });
        dialog.getButton(-2).setOnClickListener(v -> { if (page[0] < count - 1) { page[0]++; load.run(); } });
        load.run();
    }

    static void viewZip(MainActivity a, File f) {
        try (java.util.zip.ZipFile zip = new java.util.zip.ZipFile(f)) {
            List<String> names = new ArrayList<>();
            for (java.util.zip.ZipEntry e : Collections.list(zip.entries()))
                names.add(e.getName() + "  (" + e.getSize() + " B)");
            new MaterialAlertDialogBuilder(a).setTitle(f.getName()).setItems(names.toArray(new String[0]), null)
                    .setPositiveButton("Close", null).show();
        } catch (IOException e) { a.toast(e.getMessage()); }
    }

    static void html(MainActivity a, File f) {
        Dialog dialog = new Dialog(a, R.style.App);
        LinearLayout box = new LinearLayout(a);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setFitsSystemWindows(true);
        MaterialToolbar bar = new MaterialToolbar(a);
        bar.setTitle(f.getName());
        WebView web = new WebView(a);
        web.getSettings().setAllowFileAccess(true);
        web.getSettings().setBuiltInZoomControls(true);
        web.getSettings().setDisplayZoomControls(false);
        web.getSettings().setJavaScriptEnabled(true);
        web.getSettings().setDomStorageEnabled(true);
        web.getSettings().setUseWideViewPort(true);
        web.getSettings().setLoadWithOverviewMode(true);
        web.setWebChromeClient(new android.webkit.WebChromeClient());
        web.setWebViewClient(new android.webkit.WebViewClient() {
            @Override public void onReceivedError(WebView view, android.webkit.WebResourceRequest request,
                    android.webkit.WebResourceError error) {
                if (request.isForMainFrame()) a.toast("HTML error: " + error.getDescription());
            }
        });
        bar.getMenu().add("JS on/off").setOnMenuItemClickListener(i -> {
            boolean on = !web.getSettings().getJavaScriptEnabled();
            web.getSettings().setJavaScriptEnabled(on);
            web.reload();
            a.toast(on ? "JavaScript on" : "JavaScript off");
            return true;
        });
        bar.getMenu().add("Edit code").setOnMenuItemClickListener(i -> { dialog.dismiss(); a.edit(f, f); return true; });
        bar.getMenu().add("Close").setOnMenuItemClickListener(i -> { dialog.dismiss(); return true; });
        box.addView(bar);
        box.addView(web, new LinearLayout.LayoutParams(-1, 0, 1));
        dialog.setContentView(box);
        dialog.getWindow().setWindowAnimations(android.R.style.Animation_InputMethod);
        dialog.setOnDismissListener(d -> web.destroy());
        try {
            String page = new String(Files.readAllBytes(f.toPath()), StandardCharsets.UTF_8);
            String base = android.net.Uri.fromFile(f).toString();
            web.loadDataWithBaseURL(base, page, "text/html", "utf-8", null);
        } catch (IOException e) { a.toast("Could not read: " + e.getMessage()); }
        dialog.show();
    }

    static void svg(MainActivity a, File f) {
        try {
            WebView web = new WebView(a);
            web.getSettings().setBlockNetworkLoads(true);
            web.getSettings().setAllowFileAccess(false);
            web.loadData(android.util.Base64.encodeToString(Files.readAllBytes(f.toPath()), 0), "image/svg+xml", "base64");
            new MaterialAlertDialogBuilder(a).setTitle(f.getName()).setView(web).setPositiveButton("Close", null).show();
        } catch (IOException e) { a.toast(e.getMessage()); }
    }

    static void sign(MainActivity a, File apk) {
        String[] schemes = {"Default (automatic)", "V1", "V1 + V2", "V1 + V2 + V3",
                "V2 (Android 7.0+)", "V2 + V3 (Android 7.0+)", "V3 (Android 9.0+)"};
        File key = new File(a.getFilesDir(), "sign.p12");
        int[] chosen = {0};
        MaterialAlertDialogBuilder dialog = new MaterialAlertDialogBuilder(a)
                .setTitle(key.exists() ? "Sign with imported key" : "Sign with default key")
                .setSingleChoiceItems(schemes, 0, (d, i) -> chosen[0] = i)
                .setNegativeButton("Cancel", null)
                .setPositiveButton("Sign", (d, w) -> {
                    if (!key.exists()) a.run(() -> signWith(apk, null, null, chosen[0]));
                    else a.ask("Keystore password", "", pass -> a.run(() -> signWith(apk, key, pass.toCharArray(), chosen[0])));
                });
        if (key.exists()) dialog.setNeutralButton("Remove key", (d, w) -> {
            a.toast(key.delete() ? "Imported key removed" : "Could not remove the key");
        });
        dialog.show();
    }

    static void signWith(File apk, File file, char[] pass, int scheme) throws IOException {
        File out = new File(apk.getParentFile(), apk.getName().replaceAll("(?i)\\.apk$", "") + "_signed.apk");
        if (out.exists()) throw new IOException("Already exists: " + out.getName());
        try {
            KeyStore store = KeyStore.getInstance(file == null ? "AndroidKeyStore" : "PKCS12");
            if (file == null) {
                store.load(null);
                if (!store.containsAlias("less2")) {
                    KeyPairGenerator gen = KeyPairGenerator.getInstance("RSA", "AndroidKeyStore");
                    gen.initialize(new KeyGenParameterSpec.Builder("less2", KeyProperties.PURPOSE_SIGN)
                            .setKeySize(2048)
                            .setDigests(KeyProperties.DIGEST_SHA1, KeyProperties.DIGEST_SHA256, KeyProperties.DIGEST_SHA512)
                            .setSignaturePaddings(KeyProperties.SIGNATURE_PADDING_RSA_PKCS1).build());
                    gen.generateKeyPair();
                }
            } else {
                try (InputStream in = Files.newInputStream(file.toPath())) { store.load(in, pass); }
            }
            String alias = file == null ? "less2" : store.aliases().nextElement();
            PrivateKey key = (PrivateKey) store.getKey(alias, pass);
            X509Certificate cert = (X509Certificate) store.getCertificate(alias);
            ApkSigner.SignerConfig config = new ApkSigner.SignerConfig.Builder("CERT", key, List.of(cert)).build();
            ApkSigner.Builder signer = new ApkSigner.Builder(List.of(config)).setInputApk(apk).setOutputApk(out);
            if (scheme > 0) {
                signer.setV1SigningEnabled(scheme <= 3)
                        .setV2SigningEnabled(scheme >= 2 && scheme <= 5)
                        .setV3SigningEnabled(scheme == 3 || scheme >= 5)
                        .setV4SigningEnabled(false);
                // without V1 the package cannot target older Android than the scheme supports
                if (scheme == 4 || scheme == 5) signer.setMinSdkVersion(24);
                if (scheme == 6) signer.setMinSdkVersion(28);
            } else signer.setV4SigningEnabled(false);
            signer.build().sign();
            out.setReadable(true);
        } catch (Exception e) { throw new IOException("Signing failed: " + e.getMessage(), e); }
    }

    static void search(MainActivity a, File dir) {
        a.ask("Search in this folder", "", query -> {
            LinearLayout box = new LinearLayout(a);
            box.setOrientation(LinearLayout.VERTICAL);
            box.setPadding(48, 24, 48, 0);
            com.google.android.material.progressindicator.LinearProgressIndicator bar =
                    new com.google.android.material.progressindicator.LinearProgressIndicator(a);
            bar.setIndeterminate(true);
            TextView where = new TextView(a);
            where.setMaxLines(2);
            where.setEllipsize(TextUtils.TruncateAt.START);
            ListView list = new ListView(a);
            ArrayAdapter<String> adapter = new ArrayAdapter<>(a, android.R.layout.simple_list_item_1);
            list.setAdapter(adapter);
            box.addView(bar);
            box.addView(where);
            box.addView(list);
            List<File> found = new ArrayList<>();
            boolean[] stop = {false};
            androidx.appcompat.app.AlertDialog dialog = new MaterialAlertDialogBuilder(a).setTitle("Searching…")
                    .setView(box).setPositiveButton("Close", null)
                    .setOnDismissListener(d -> stop[0] = true).show();
            list.setOnItemClickListener((p, v, i, id) -> { dialog.dismiss(); a.reveal(found.get(i).getParentFile()); });
            new Thread(() -> {
                walk(a, dir, query.toLowerCase(Locale.ROOT), stop, new long[1], where, file -> {
                    found.add(file);
                    adapter.add(file.getPath().substring(dir.getPath().length()));
                });
                a.runOnUiThread(() -> {
                    bar.setVisibility(android.view.View.GONE);
                    dialog.setTitle("Found: " + found.size());
                    where.setText(found.isEmpty() ? "Nothing found" : "Done");
                });
            }).start();
        });
    }

    private static void walk(MainActivity a, File dir, String query, boolean[] stop, long[] state,
            TextView where, java.util.function.Consumer<File> hit) {
        File[] files = dir.listFiles();
        if (files == null) return;
        long now = System.currentTimeMillis();
        if (now - state[0] > 80) {
            state[0] = now;
            a.runOnUiThread(() -> where.setText(dir.getPath()));
        }
        for (File f : files) {
            if (stop[0]) return;
            if (f.getName().toLowerCase(Locale.ROOT).contains(query)) a.runOnUiThread(() -> hit.accept(f));
            if (f.isDirectory() && !Files.isSymbolicLink(f.toPath())) walk(a, f, query, stop, state, where, hit);
        }
    }
}
