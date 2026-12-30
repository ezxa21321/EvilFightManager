package app.twinfiles;

import android.content.*;
import android.graphics.*;
import android.graphics.drawable.GradientDrawable;
import android.text.*;
import app.twinfiles.R;
import android.view.*;
import android.widget.*;
import com.google.android.material.bottomsheet.BottomSheetDialog;
import com.google.android.material.button.*;
import com.google.android.material.materialswitch.MaterialSwitch;
import com.google.android.material.slider.Slider;
import com.google.android.material.textfield.*;
import java.io.*;
import java.nio.file.*;
import java.util.function.*;

/** Bottom sheets: appearance, age encryption, font viewer. */
final class Screens {
    static void appearance(MainActivity a) {
        SharedPreferences prefs = a.getSharedPreferences("MainActivity", 0);
        android.app.Dialog page = new android.app.Dialog(a, R.style.App);
        LinearLayout root = new LinearLayout(a);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(attr(root, com.google.android.material.R.attr.colorSurface));

        LinearLayout header = new LinearLayout(a);
        header.setGravity(Gravity.CENTER_VERTICAL);
        header.setPadding(a.dp(18), a.dp(6), a.dp(18), a.dp(6));
        TextView back = text(header, "‹", 34, attr(root, com.google.android.material.R.attr.colorOnSurface));
        back.setGravity(Gravity.CENTER);
        back.setOnClickListener(v -> page.dismiss());
        TextView heading = text(header, "Appearance", 22, attr(root, com.google.android.material.R.attr.colorOnSurface));
        heading.setPadding(a.dp(18), 0, 0, 0);
        root.addView(header, new LinearLayout.LayoutParams(-1, a.dp(58)));

        ScrollView scroll = new ScrollView(a);
        LinearLayout content = new LinearLayout(a);
        content.setOrientation(LinearLayout.VERTICAL);
        content.setPadding(a.dp(18), a.dp(8), a.dp(18), a.dp(28));
        scroll.addView(content);
        root.addView(scroll, new LinearLayout.LayoutParams(-1, 0, 1));

        // Compact file-manager preview, matching the reference screen's top illustration.
        LinearLayout preview = new LinearLayout(a);
        preview.setOrientation(LinearLayout.VERTICAL);
        preview.setPadding(a.dp(12), a.dp(12), a.dp(12), a.dp(12));
        GradientDrawable frame = new GradientDrawable(GradientDrawable.Orientation.TL_BR,
                new int[]{0xFF8DC9ED, 0xFFB8B8F2});
        frame.setCornerRadius(a.dp(30));
        frame.setStroke(a.dp(5), 0x668AC9EE);
        preview.setBackground(frame);
        LinearLayout sample = new LinearLayout(a);
        sample.setOrientation(LinearLayout.VERTICAL);
        sample.setPadding(a.dp(6), a.dp(6), a.dp(6), a.dp(6));
        sample.setBackground(round(a, 0xFFF0F3F8, 24));
        LinearLayout tabs = new LinearLayout(a);
        TextView download = new TextView(a);
        download.setText("▰  Download");
        download.setTextSize(12);
        download.setTextColor(Color.WHITE);
        download.setGravity(Gravity.CENTER);
        download.setBackground(round(a, 0xFF326D88, 30));
        tabs.addView(download, new LinearLayout.LayoutParams(0, a.dp(32), 1));
        TextView camera = new TextView(a);
        camera.setText("▰  Camera");
        camera.setTextSize(12);
        camera.setTextColor(0xFF343A40);
        camera.setGravity(Gravity.CENTER);
        tabs.addView(camera, new LinearLayout.LayoutParams(0, a.dp(32), 1));
        sample.addView(tabs);
        String[][] rows = {
                {"▣  Books\nFolder", "▣  sea.jpg\n5.2 MB"},
                {"●  player.apk\n48 MB", "▥  trip.mp4\n214 MB"},
                {"▤  ticket.pdf\n0.91 MB", "⋮"}
        };
        for (int r = 0; r < rows.length; r++) {
            LinearLayout row = new LinearLayout(a);
            for (int c = 0; c < 2; c++) {
                TextView cell = new TextView(a);
                cell.setText(rows[r][c]);
                cell.setTextSize(12);
                cell.setTextColor(0xFF263746);
                cell.setGravity(Gravity.CENTER_VERTICAL);
                cell.setPadding(a.dp(10), a.dp(4), a.dp(4), a.dp(4));
                cell.setBackground(round(a, r == 1 && c == 0 ? 0xFFD4E7F4 : 0xFFF8FAFD, 10));
                LinearLayout.LayoutParams cp = new LinearLayout.LayoutParams(0, a.dp(42), 1);
                cp.setMargins(a.dp(2), a.dp(2), a.dp(2), a.dp(2));
                row.addView(cell, cp);
            }
            sample.addView(row);
        }
        TextView copy = new TextView(a);
        copy.setText("➜  Copy       ▣       ▤       ⋮");
        copy.setTextSize(14);
        copy.setTextColor(0xFF174E68);
        copy.setGravity(Gravity.CENTER);
        copy.setPadding(a.dp(12), a.dp(5), a.dp(12), a.dp(5));
        copy.setBackground(round(a, 0xFF9DD4F0, 30));
        LinearLayout.LayoutParams copyLp = new LinearLayout.LayoutParams(-2, -2);
        copyLp.gravity = Gravity.CENTER;
        sample.addView(copy, copyLp);
        preview.addView(sample);
        LinearLayout.LayoutParams previewLp = new LinearLayout.LayoutParams(-1, a.dp(208));
        previewLp.bottomMargin = a.dp(16);
        content.addView(preview, previewLp);

        section(content, "Theme");
        MaterialButtonToggleGroup theme = new MaterialButtonToggleGroup(a);
        theme.setSingleSelection(true);
        theme.setSelectionRequired(true);
        String[] modes = {"◉  System", "☼  Light", "☾  Dark"};
        int modeSaved = Math.max(0, Math.min(2, prefs.getInt("theme", 2)));
        for (int i = 0; i < modes.length; i++) {
            MaterialButton b = segment(theme, modes[i]);
            b.setTextSize(12);
            if (i == modeSaved) theme.check(b.getId());
        }
        theme.addOnButtonCheckedListener((group, id, checked) -> {
            if (!checked) return;
            int index = group.indexOfChild(group.findViewById(id));
            prefs.edit().putInt("theme", index).apply();
            a.getDelegate().setLocalNightMode(a.nightMode(index));
        });
        content.addView(theme, new LinearLayout.LayoutParams(-1, a.dp(52)));

        settingCard(content, "Pure black", "Saves battery on OLED screens",
                prefs.getBoolean("black", false), on -> {
                    prefs.edit().putBoolean("black", on).apply();
                    page.dismiss();
                    a.recreate();
                });
        section(content, "Colors");
        settingCard(content, "Dynamic color", "Colors follow your wallpaper",
                prefs.getBoolean("dynamicColor", true), on -> {
                    prefs.edit().putBoolean("dynamicColor", on).apply();
                    page.dismiss();
                    a.recreate();
                });

        section(content, "Contrast");
        MaterialButtonToggleGroup contrast = new MaterialButtonToggleGroup(a);
        contrast.setSingleSelection(true);
        contrast.setSelectionRequired(true);
        String[] levels = {"Standard", "Medium", "High"};
        int contrastSaved = Math.max(0, Math.min(2, prefs.getInt("contrast", 0)));
        for (int i = 0; i < levels.length; i++) {
            MaterialButton b = segment(contrast, levels[i]);
            b.setTextSize(12);
            if (i == contrastSaved) contrast.check(b.getId());
        }
        contrast.addOnButtonCheckedListener((group, id, checked) -> {
            if (checked) prefs.edit().putInt("contrast", group.indexOfChild(group.findViewById(id))).apply();
        });
        content.addView(contrast, new LinearLayout.LayoutParams(-1, a.dp(52)));

        section(content, "Motion");
        settingCard(content, "Less motion", "Calm animations without bouncing",
                prefs.getBoolean("lessMotion", false), on ->
                        prefs.edit().putBoolean("lessMotion", on).apply());

        section(content, "Color palette");
        String[] names = {"Ocean", "Lagoon", "Forest", "Honey", "Clay", "Rose", "Plum", "Iris"};
        int[] fills = {0xFF9BD5F1, 0xFF8FE2D5, 0xFFB7E8A6, 0xFFFFD17C,
                0xFFFFA47E, 0xFFF39DB4, 0xFFE7A6E7, 0xFFB9B7F2};
        int[] blobs = {0xFF326D88, 0xFF126C62, 0xFF3D6744, 0xFF866019,
                0xFF89513A, 0xFF8E4C60, 0xFF754B7C, 0xFF555B8B};
        for (int row = 0; row < 2; row++) {
            LinearLayout swatches = new LinearLayout(a);
            for (int col = 0; col < 4; col++) {
                final int index = row * 4 + col + 1;
                LinearLayout tile = new LinearLayout(a);
                tile.setOrientation(LinearLayout.VERTICAL);
                tile.setGravity(Gravity.CENTER);
                FrameLayout colorTile = new FrameLayout(a);
                GradientDrawable bg = new GradientDrawable(GradientDrawable.Orientation.TL_BR,
                        new int[]{fills[index - 1], Color.rgb(
                                Math.min(255, Color.red(fills[index - 1]) + 18),
                                Math.min(255, Color.green(fills[index - 1]) + 12),
                                Math.min(255, Color.blue(fills[index - 1]) + 8))});
                bg.setCornerRadius(a.dp(18));
                if (prefs.getInt("accent", 0) == index)
                    bg.setStroke(a.dp(3), attr(root, com.google.android.material.R.attr.colorPrimary));
                colorTile.setBackground(bg);
                TextView blob = new TextView(a);
                blob.setText(prefs.getInt("accent", 0) == index ? "✓" : "●");
                blob.setTextSize(25);
                blob.setTextColor(Color.WHITE);
                blob.setGravity(Gravity.CENTER);
                blob.setBackground(round(a, blobs[index - 1], 40));
                colorTile.addView(blob, new FrameLayout.LayoutParams(a.dp(54), a.dp(54), Gravity.CENTER));
                tile.addView(colorTile, new LinearLayout.LayoutParams(-1, a.dp(76)));
                TextView name = text(tile, names[index - 1], 11,
                        attr(tile, com.google.android.material.R.attr.colorOnSurfaceVariant));
                name.setGravity(Gravity.CENTER);
                tile.setOnClickListener(v -> {
                    prefs.edit().putInt("accent", index).apply();
                    page.dismiss();
                    a.recreate();
                });
                swatches.addView(tile, new LinearLayout.LayoutParams(0, -2, 1));
            }
            content.addView(swatches);
        }
        button(content, "Use wallpaper colors", () -> {
            prefs.edit().putInt("accent", 0).putBoolean("dynamicColor", true).apply();
            page.dismiss();
            a.recreate();
        });

        page.setContentView(root);
        page.show();
        android.view.Window window = page.getWindow();
        if (window != null) {
            window.setLayout(-1, -1);
            window.setStatusBarColor(attr(root, com.google.android.material.R.attr.colorSurface));
            window.setNavigationBarColor(attr(root, com.google.android.material.R.attr.colorSurface));
        }
    }

    private static void section(LinearLayout parent, String title) {
        TextView label = text(parent, title, 14, 0xFF326D88);
        label.setTypeface(Typeface.DEFAULT_BOLD);
        LinearLayout.LayoutParams lp = (LinearLayout.LayoutParams) label.getLayoutParams();
        lp.topMargin = parent.getContext().getResources().getDisplayMetrics().densityDpi / 8;
        lp.bottomMargin = parent.getContext().getResources().getDisplayMetrics().densityDpi / 16;
        label.setLayoutParams(lp);
    }

    private static void settingCard(LinearLayout parent, String title, String subtitle, boolean checked,
            Consumer<Boolean> change) {
        LinearLayout card = new LinearLayout(parent.getContext());
        card.setGravity(Gravity.CENTER_VERTICAL);
        card.setPadding(18, 12, 12, 12);
        card.setBackground(round((MainActivity) parent.getContext(),
                attr(parent, com.google.android.material.R.attr.colorSurfaceContainerHigh), 18));
        LinearLayout labels = new LinearLayout(parent.getContext());
        labels.setOrientation(LinearLayout.VERTICAL);
        text(labels, title, 16, attr(parent, com.google.android.material.R.attr.colorOnSurface));
        text(labels, subtitle, 13, attr(parent, com.google.android.material.R.attr.colorOnSurfaceVariant));
        card.addView(labels, new LinearLayout.LayoutParams(0, -2, 1));
        MaterialSwitch toggle = new MaterialSwitch(parent.getContext());
        toggle.setChecked(checked);
        toggle.setOnCheckedChangeListener((button, on) -> change.accept(on));
        card.addView(toggle);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
        lp.topMargin = 4;
        lp.bottomMargin = 4;
        parent.addView(card, lp);
    }

    static void age(MainActivity a, File file, File other, boolean encrypt) {
        LinearLayout box = new LinearLayout(a);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(a.dp(16), 0, a.dp(16), a.dp(24));
        box.addView(new com.google.android.material.bottomsheet.BottomSheetDragHandleView(a));
        String action = encrypt ? "Encrypt" : "Decrypt";

        LinearLayout head = new LinearLayout(a);
        head.setGravity(Gravity.CENTER_VERTICAL);
        ImageView icon = icon(a, R.drawable.ic_lock, attr(box, com.google.android.material.R.attr.colorOnSecondaryContainer));
        icon.setPadding(a.dp(14), a.dp(14), a.dp(14), a.dp(14));
        icon.setBackground(round(a, attr(box, com.google.android.material.R.attr.colorSecondaryContainer), 20));
        head.addView(icon, a.dp(52), a.dp(52));
        LinearLayout titles = new LinearLayout(a);
        titles.setOrientation(LinearLayout.VERTICAL);
        titles.setPadding(a.dp(16), 0, 0, 0);
        text(titles, action, 22, attr(box, com.google.android.material.R.attr.colorOnSurface));
        text(titles, file.getName() + " · " + android.text.format.Formatter.formatShortFileSize(a, file.length()),
                14, attr(box, com.google.android.material.R.attr.colorOnSurfaceVariant));
        head.addView(titles, new LinearLayout.LayoutParams(0, -2, 1));
        add(box, head, 0);

        EditText pass = password(box, "Password", encrypt);
        EditText again = encrypt ? password(box, "Password once more", false) : null;

        if (encrypt) {
            boolean night = (a.getResources().getConfiguration().uiMode & 48) == 32;
            int back = night ? 0xFF653E03 : 0xFFFFDDB0, front = night ? 0xFFFFDDB0 : 0xFF2A1800;
            LinearLayout warning = new LinearLayout(a);
            warning.setPadding(a.dp(20), a.dp(20), a.dp(20), a.dp(20));
            warning.setBackground(round(a, back, 24));
            warning.addView(icon(a, R.drawable.ic_warning, front), a.dp(24), a.dp(24));
            LinearLayout words = new LinearLayout(a);
            words.setOrientation(LinearLayout.VERTICAL);
            words.setPadding(a.dp(16), 0, 0, 0);
            text(words, "A lost password cannot be restored", 16, front).setTypeface(Typeface.DEFAULT_BOLD);
            text(words, "Without it nobody opens the file. Write it down or keep it in a password manager.", 14, front);
            warning.addView(words, new LinearLayout.LayoutParams(0, -2, 1));
            add(box, warning, 16);
        }

        TextView saveTo = text(box, "Save to", 14, attr(box, androidx.appcompat.R.attr.colorPrimary));
        saveTo.setTypeface(Typeface.DEFAULT_BOLD);
        saveTo.setPadding(a.dp(20), a.dp(24), 0, a.dp(8));
        String name = encrypt ? file.getName() + ".age" : file.getName().replaceFirst("(?i)\\.age$", "");
        if (name.equals(file.getName()) && !encrypt) name = name + ".decrypted";
        String result = name;
        File[] folder = {file.getParentFile()};
        MaterialButtonToggleGroup group = new MaterialButtonToggleGroup(a);
        group.setSingleSelection(true);
        group.setSelectionRequired(true);
        MaterialButton here = segment(group, "Here"), choose = segment(group, "Choose…");
        group.check(here.getId());
        add(box, group, 0);
        TextView where = text(box, "", 14, attr(box, com.google.android.material.R.attr.colorOnSurfaceVariant));
        where.setPadding(a.dp(20), a.dp(8), a.dp(20), 0);
        Runnable refresh = () -> {
            boolean root = folder[0].equals(android.os.Environment.getExternalStorageDirectory());
            where.setText(result + " in “" + (root ? "Internal storage" : folder[0].getName()) + "”");
        };
        refresh.run();
        here.setOnClickListener(v -> { folder[0] = file.getParentFile(); refresh.run(); });
        choose.setOnClickListener(v -> pick(a, other, picked -> { folder[0] = picked; refresh.run(); }));

        MaterialButton go = new MaterialButton(a);
        go.setText(action);
        go.setTextSize(16);
        go.setIconResource(R.drawable.ic_lock);
        go.setIconGravity(MaterialButton.ICON_GRAVITY_TEXT_START);
        go.setCornerRadius(a.dp(40));
        go.setEnabled(false);
        box.addView(go, params(a, a.dp(76), 16));
        TextWatcher watcher = new TextWatcher() {
            public void beforeTextChanged(CharSequence c, int x, int y, int z) { }
            public void onTextChanged(CharSequence c, int x, int y, int z) { }
            public void afterTextChanged(Editable e) {
                String word = pass.getText().toString();
                boolean match = !encrypt || word.equals(again.getText().toString());
                go.setEnabled(!word.isEmpty() && match);
                if (encrypt) again.setError(match || again.length() == 0 ? null : "Passwords differ");
            }
        };
        pass.addTextChangedListener(watcher);
        if (encrypt) again.addTextChangedListener(watcher);
        BottomSheetDialog sheet = show(box);
        go.setOnClickListener(v -> {
            String word = pass.getText().toString();
            File out = new File(folder[0], result);
            sheet.dismiss();
            a.run(() -> { if (encrypt) Age.encrypt(file, out, word); else Age.decrypt(file, out, word); });
        });
    }

    private static void pick(MainActivity a, File dir, Consumer<File> done) {
        File[] subfolders = dir.listFiles(File::isDirectory);
        java.util.List<File> entries = new java.util.ArrayList<>();
        java.util.List<String> names = new java.util.ArrayList<>();
        File top = android.os.Environment.getExternalStorageDirectory();
        if (!dir.equals(top) && dir.getParentFile() != null) { entries.add(dir.getParentFile()); names.add(".."); }
        if (subfolders != null) {
            java.util.Arrays.sort(subfolders);
            for (File f : subfolders) { entries.add(f); names.add(f.getName()); }
        }
        new com.google.android.material.dialog.MaterialAlertDialogBuilder(a).setTitle(dir.getPath())
                .setItems(names.toArray(new String[0]), (d, i) -> pick(a, entries.get(i), done))
                .setPositiveButton("Save here", (d, w) -> done.accept(dir))
                .setNegativeButton("Cancel", null).show();
    }

    private static EditText password(LinearLayout box, String hint, boolean first) {
        Context c = box.getContext();
        float big = 24 * c.getResources().getDisplayMetrics().density, small = big / 6;
        boolean second = hint.endsWith("more"), single = !first && !second;
        TextInputLayout layout = new TextInputLayout(c, null, com.google.android.material.R.attr.textInputFilledStyle);
        layout.setHint(hint);
        layout.setBoxStrokeWidth(0);
        layout.setBoxStrokeWidthFocused(0);
        layout.setBoxBackgroundColor(attr(box, com.google.android.material.R.attr.colorSurfaceContainerHighest));
        float top = second ? small : big, bottom = first ? small : big;
        layout.setBoxCornerRadii(top, top, bottom, bottom);
        TextInputEditText input = new TextInputEditText(layout.getContext());
        input.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);
        layout.addView(input);
        layout.setEndIconMode(TextInputLayout.END_ICON_PASSWORD_TOGGLE);
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(-1, -2);
        p.topMargin = Math.round((second ? 3 : 16) * c.getResources().getDisplayMetrics().density);
        box.addView(layout, p);
        return input;
    }

    private static MaterialButton segment(MaterialButtonToggleGroup group, String text) {
        MaterialButton b = new MaterialButton(group.getContext(), null, com.google.android.material.R.attr.materialButtonOutlinedStyle);
        b.setId(View.generateViewId());
        b.setText(text);
        group.addView(b, new LinearLayout.LayoutParams(0, -2, 1));
        return b;
    }

    private static int attr(View v, int id) { return com.google.android.material.color.MaterialColors.getColor(v, id); }

    private static GradientDrawable round(MainActivity a, int color, int radius) {
        GradientDrawable d = new GradientDrawable();
        d.setColor(color);
        d.setCornerRadius(a.dp(radius));
        return d;
    }

    private static ImageView icon(MainActivity a, int resource, int color) {
        ImageView v = new ImageView(a);
        v.setImageResource(resource);
        v.setColorFilter(color);
        return v;
    }

    private static TextView text(LinearLayout parent, String value, int size, int color) {
        TextView t = new TextView(parent.getContext());
        t.setText(value);
        t.setTextSize(size);
        t.setTextColor(color);
        parent.addView(t);
        return t;
    }

    private static LinearLayout.LayoutParams params(MainActivity a, int height, int top) {
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(-1, height);
        p.topMargin = a.dp(top);
        return p;
    }

    private static void add(LinearLayout box, View v, int top) { box.addView(v, params((MainActivity) box.getContext(), -2, top)); }

    static Typeface face(Context c, String key) {
        File f = new File(c.getFilesDir(), key);
        try { if (f.exists()) return Typeface.createFromFile(f); } catch (RuntimeException ignored) { }
        return Typeface.MONOSPACE;
    }

    static void font(MainActivity a, File file) {
        Typeface type = Typeface.createFromFile(file);
        LinearLayout box = box(a, file.getName());
        TextView sample = new TextView(a), size = new TextView(a);
        String pangram = "The quick brown fox jumps over the lazy dog";
        choice(box, new String[]{"Sample", "Symbols", "About"}, 0, i -> {
            sample.setTypeface(i == 2 ? Typeface.DEFAULT : type);
            sample.setText(i == 0 ? pangram : i == 1
                    ? "ABCDEFGHIJKLMNOPQRSTUVWXYZ\nabcdefghijklmnopqrstuvwxyz\n0123456789\n!?@#$%&*()[]{}<>+-=/\\|"
                    : file.getPath() + "\n" + file.length() / 1024 + " kB");
        });
        sample.setTypeface(type);
        sample.setText(pangram);
        sample.setTextSize(16);
        sample.setPadding(0, a.dp(16), 0, a.dp(16));
        box.addView(sample);
        choice(box, new String[]{"Latin", "Cyrillic", "Digits"}, 0, i -> sample.setText(i == 0 ? pangram
                : i == 1 ? "Съешь же ещё этих мягких французских булок, да выпей чаю" : "0123456789 !?&@ +−×÷ =%"));
        size.setText("Size: 16");
        box.addView(size);
        Slider slider = new Slider(a);
        slider.setValueFrom(12); slider.setValueTo(72); slider.setStepSize(1); slider.setValue(16);
        slider.addOnChangeListener((s, v, user) -> { sample.setTextSize(v); size.setText("Size: " + (int) v); });
        box.addView(slider);
        label(box, "Use this font");
        String[][] uses = {{"editorFont", "In the text editor"}, {"termFont", "In the terminal"}};
        for (String[] use : uses) {
            File saved = new File(a.getFilesDir(), use[0]);
            toggle(box, use[1], saved.exists() && same(saved, file), on -> {
                try {
                    if (on) Files.copy(file.toPath(), saved.toPath(), StandardCopyOption.REPLACE_EXISTING);
                    else saved.delete();
                } catch (IOException e) { a.toast(e.getMessage()); }
            });
        }
        Paint paint = new Paint();
        paint.setTypeface(type);
        if (paint.measureText("i") != paint.measureText("W"))
            label(box, "The letters of this font differ in width, so columns of text will not line up.");
        show(box);
    }

    private static boolean same(File x, File y) {
        try { return x.length() == y.length() && java.util.Arrays.equals(Files.readAllBytes(x.toPath()), Files.readAllBytes(y.toPath())); }
        catch (IOException e) { return false; }
    }

    private static LinearLayout box(MainActivity a, String title) {
        LinearLayout box = new LinearLayout(a);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(a.dp(24), a.dp(24), a.dp(24), a.dp(24));
        label(box, title).setTextSize(22);
        return box;
    }

    private static TextView label(LinearLayout box, String text) {
        TextView t = new TextView(box.getContext());
        t.setText(text);
        t.setPadding(0, 16, 0, 16);
        box.addView(t);
        return t;
    }

    private static void button(LinearLayout box, String text, Runnable action) {
        MaterialButton b = new MaterialButton(box.getContext());
        b.setText(text);
        b.setOnClickListener(v -> action.run());
        box.addView(b, new LinearLayout.LayoutParams(-1, -2));
    }

    private static void toggle(LinearLayout box, String text, boolean on, Consumer<Boolean> action) {
        MaterialSwitch s = new MaterialSwitch(box.getContext());
        s.setText(text);
        s.setChecked(on);
        s.setOnCheckedChangeListener((v, value) -> action.accept(value));
        box.addView(s, new LinearLayout.LayoutParams(-1, -2));
    }

    private static void choice(LinearLayout box, String[] names, int selected, IntConsumer action) {
        MaterialButtonToggleGroup group = new MaterialButtonToggleGroup(box.getContext());
        group.setSingleSelection(true);
        group.setSelectionRequired(true);
        for (int i = 0; i < names.length; i++) {
            MaterialButton b = new MaterialButton(box.getContext(), null, com.google.android.material.R.attr.materialButtonOutlinedStyle);
            b.setId(View.generateViewId());
            b.setText(names[i]);
            group.addView(b, new LinearLayout.LayoutParams(0, -2, 1));
            if (i == selected) group.check(b.getId());
        }
        group.addOnButtonCheckedListener((g, id, checked) -> { if (checked) action.accept(g.indexOfChild(g.findViewById(id))); });
        box.addView(group, new LinearLayout.LayoutParams(-1, -2));
    }

    private static BottomSheetDialog show(LinearLayout box) {
        BottomSheetDialog d = new BottomSheetDialog(box.getContext());
        ScrollView scroll = new ScrollView(box.getContext());
        scroll.addView(box);
        d.setContentView(scroll);
        d.getBehavior().setSkipCollapsed(true);
        d.getBehavior().setState(3);
        d.show();
        return d;
    }
}
