package app.twinfiles;

import android.content.*;
import android.graphics.*;
import android.text.InputType;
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
        LinearLayout box = box(a, "Appearance");
        SharedPreferences p = a.getSharedPreferences("MainActivity", 0);
        label(box, "Theme");
        choice(box, new String[]{"System", "Light", "Dark"}, p.getInt("theme", 2), i -> {
            p.edit().putInt("theme", i).apply();
            a.getDelegate().setLocalNightMode(a.nightMode(i));
        });
        toggle(box, "Pure black", p.getBoolean("black", false), on -> {
            p.edit().putBoolean("black", on).apply();
            a.recreate();
        });
        label(box, "Colors (Android 12+)");
        for (int i = 0; i < MainActivity.ACCENT_NAMES.length; i++) {
            int index = i;
            button(box, (p.getInt("accent", 0) == i ? "✓ " : "") + MainActivity.ACCENT_NAMES[i], () -> {
                p.edit().putInt("accent", index).apply();
                a.recreate();
            });
        }
        show(box);
    }

    static void age(MainActivity a, File file, File other, boolean encrypt) {
        LinearLayout box = box(a, encrypt ? "Encrypt" : "Decrypt");
        label(box, file.getName());
        EditText pass = password(box, "Password");
        EditText again = encrypt ? password(box, "Password once more") : null;
        if (encrypt) label(box, "⚠ A lost password cannot be restored");
        int[] where = {0};
        label(box, "Save to");
        choice(box, new String[]{"Here", "Other pane"}, 0, i -> where[0] = i);
        BottomSheetDialog[] sheet = new BottomSheetDialog[1];
        button(box, encrypt ? "Encrypt" : "Decrypt", () -> {
            String word = pass.getText().toString();
            if (word.isEmpty()) { pass.setError("Empty"); return; }
            if (encrypt && !word.equals(again.getText().toString())) { again.setError("Passwords differ"); return; }
            String name = encrypt ? file.getName() + ".age" : file.getName().replaceFirst("(?i)\\.age$", "");
            File out = new File(where[0] == 0 ? file.getParentFile() : other, name);
            sheet[0].dismiss();
            a.run(() -> { if (encrypt) Age.encrypt(file, out, word); else Age.decrypt(file, out, word); });
        });
        sheet[0] = show(box);
    }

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

    private static EditText password(LinearLayout box, String hint) {
        TextInputLayout layout = new TextInputLayout(box.getContext());
        layout.setHint(hint);
        TextInputEditText input = new TextInputEditText(layout.getContext());
        input.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);
        layout.addView(input);
        layout.setEndIconMode(TextInputLayout.END_ICON_PASSWORD_TOGGLE);
        box.addView(layout);
        return input;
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
