package app.twinfiles;

import android.content.Context;
import android.graphics.*;
import android.util.Xml;
import android.widget.EditText;
import java.io.StringReader;
import java.util.*;

/** Lightweight syntax checks. Not a compiler: finds structural mistakes only. */
final class Lint {
    /** Line number (from 0) to message. */
    static SortedMap<Integer, String> check(String text, String ext) {
        SortedMap<Integer, String> found = new TreeMap<>();
        if (text.length() > 100000 || ext.matches("txt|md|log|csv")) return found;
        if (ext.equals("json")) json(text, found);
        else if (ext.matches("xml|svg")) xml(text, found);
        else if (ext.matches("py|sh|rb|pl|java|kt|kts|c|h|cpp|hpp|hh|hxx|cxx|cc|cs|js|jsx|ts|tsx|go|rs|php|swift|dart|scala|gradle|groovy|css|scss|lua|sql"))
            code(text, ext, found);
        return found;
    }

    private static void json(String text, Map<Integer, String> found) {
        try (android.util.JsonReader reader = new android.util.JsonReader(new StringReader(text))) {
            reader.skipValue();
            if (reader.peek() != android.util.JsonToken.END_DOCUMENT) found.put(0, "Extra data after the JSON value");
        } catch (Exception e) {
            java.util.regex.Matcher m = java.util.regex.Pattern.compile("line (\\d+)").matcher(String.valueOf(e.getMessage()));
            found.put(m.find() ? Integer.parseInt(m.group(1)) - 1 : 0, "Invalid JSON");
        }
    }

    private static void xml(String text, Map<Integer, String> found) {
        org.xmlpull.v1.XmlPullParser parser = Xml.newPullParser();
        try {
            parser.setInput(new StringReader(text));
            while (parser.next() != org.xmlpull.v1.XmlPullParser.END_DOCUMENT) { }
        } catch (Exception e) {
            found.put(Math.max(0, parser.getLineNumber() - 1), "XML: broken or unclosed tag");
        }
    }

    private static void code(String text, String ext, Map<Integer, String> found) {
        boolean hash = ext.matches("py|sh|rb|pl"), dash = ext.matches("lua|sql");
        boolean multiline = ext.matches("sh|rb|pl|php|sql|rs");
        boolean regex = ext.matches("js|jsx|ts|tsx");
        Deque<int[]> open = new ArrayDeque<>();
        int line = 0;
        char last = '(';
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            if (c == '\n') { line++; continue; }
            if (Character.isWhitespace(c)) continue;
            boolean comment = hash ? c == '#' && (i == 0 || Character.isWhitespace(text.charAt(i - 1)))
                    : dash ? text.startsWith("--", i) : !ext.equals("css") && text.startsWith("//", i);
            if (comment) {
                while (i + 1 < text.length() && text.charAt(i + 1) != '\n') i++;
                continue;
            }
            boolean block = !hash && !dash && text.startsWith("/*", i);
            boolean triple = text.startsWith("\"\"\"", i) || text.startsWith("'''", i);
            if (block || triple) {
                String end = block ? "*/" : text.substring(i, i + 3);
                int close = text.indexOf(end, i + end.length() + (block ? 0 : 0));
                if (close < 0) { found.put(line, block ? "Comment is not closed" : "Text block is not closed"); return; }
                for (int k = i; k < close; k++) if (text.charAt(k) == '\n') line++;
                i = close + end.length() - 1;
                continue;
            }
            boolean pattern = regex && c == '/' && "(=:[!&|?{};,".indexOf(last) >= 0;
            if (c == '"' || c == '`' || pattern || (c == '\'' && !ext.equals("rs"))) {
                int start = line, k = i + 1;
                boolean inClass = false;
                for (; k < text.length(); k++) {
                    char x = text.charAt(k);
                    if (x == '\\') { k++; continue; }
                    if (pattern && x == '[') inClass = true;
                    if (pattern && x == ']') inClass = false;
                    if (x == c && !inClass) break;
                    if (x == '\n') {
                        if (!multiline && c != '`') break;
                        line++;
                    }
                }
                if (k >= text.length() || text.charAt(k) != c) {
                    found.put(start, "Quote is not closed");
                    k--;
                }
                i = k;
                last = 'a';
                continue;
            }
            last = c;
            int kind = "([{".indexOf(c);
            if (kind >= 0) open.push(new int[]{kind, line});
            kind = ")]}".indexOf(c);
            // "case" patterns in shell scripts use a lone ")"
            if (kind >= 0 && !(ext.equals("sh") && kind == 0 && (open.isEmpty() || open.peek()[0] != 0))) {
                if (open.isEmpty() || open.peek()[0] != kind) found.put(line, "Unexpected " + c);
                if (!open.isEmpty()) open.pop();
            }
        }
        for (int[] o : open) found.put(o[1], "Missing " + ")]}".charAt(o[0]));
        if (ext.equals("py") && found.isEmpty()) python(text, found);
    }

    private static void python(String text, Map<Integer, String> found) {
        String[] lines = text.split("\n", -1);
        int depth = 0;
        boolean inBlock = false;
        for (int i = 0; i < lines.length; i++) {
            String s = lines[i], t = s.trim();
            boolean quotes = (s.split("\"\"\"|'''", -1).length - 1) % 2 != 0;
            if (inBlock || quotes) { inBlock ^= quotes; continue; }
            if (depth == 0 && s.matches("^( +\t|\t+ )\\s*\\S.*")) found.put(i, "Mixed tabs and spaces");
            if (depth == 0 && t.matches("(if|for|while|def|class|elif|else|try|except|finally|with)\\b.*")
                    && !t.contains(":") && !t.endsWith("\\") && !t.endsWith("(")) found.put(i, "Missing \":\"");
            for (char c : t.replaceAll("\"[^\"]*\"|'[^']*'|#.*", "").toCharArray()) {
                if ("([{".indexOf(c) >= 0) depth++;
                if (")]}".indexOf(c) >= 0) depth--;
            }
        }
    }

    /** An EditText with a line number gutter; numbers of problem lines are amber. */
    static final class Editor extends EditText {
        private SortedMap<Integer, String> problems = new TreeMap<>();
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        /** Offsets where lines start; rebuilt after the text changes. */
        private int[] starts;

        Editor(Context context) {
            super(context);
            addTextChangedListener(new android.text.TextWatcher() {
                public void beforeTextChanged(CharSequence s, int a, int b, int c) { }
                public void onTextChanged(CharSequence s, int a, int b, int c) { starts = null; }
                public void afterTextChanged(android.text.Editable s) { }
            });
        }

        void show(SortedMap<Integer, String> found) {
            problems = found;
            invalidate();
        }

        /** Offset of the first character of a line, counted from 0. */
        int lineStart(int line) {
            int[] all = starts();
            return all[Math.max(0, Math.min(line, all.length - 1))];
        }

        private int[] starts() {
            if (starts != null) return starts;
            CharSequence text = getText();
            int count = 1;
            for (int i = 0; i < text.length(); i++) if (text.charAt(i) == '\n') count++;
            int[] found = new int[count];
            for (int i = 0, n = 1; i < text.length(); i++) if (text.charAt(i) == '\n') found[n++] = i + 1;
            return starts = found;
        }

        @Override protected void onSelectionChanged(int start, int end) {
            super.onSelectionChanged(start, end);
            invalidate();
        }

        @Override protected void onDraw(Canvas canvas) {
            // the line with the cursor is tinted, under the text
            int cursor = getSelectionStart();
            if (getLayout() != null && cursor >= 0) {
                int row = getLayout().getLineForOffset(cursor);
                paint.setColor((getCurrentTextColor() & 0xFFFFFF) | 0x12000000);
                canvas.drawRect(0, getTotalPaddingTop() + getLayout().getLineTop(row), getWidth(),
                        getTotalPaddingTop() + getLayout().getLineBottom(row), paint);
            }
            super.onDraw(canvas);
            android.text.Layout layout = getLayout();
            Rect clip = new Rect();
            if (layout == null || !canvas.getClipBounds(clip)) return;
            float d = getResources().getDisplayMetrics().density;
            int[] all = starts();
            int top = getTotalPaddingTop();
            int firstRow = layout.getLineForVertical(clip.top - top);
            int lastRow = layout.getLineForVertical(clip.bottom - top);
            int line = Arrays.binarySearch(all, layout.getLineStart(firstRow));
            if (line < 0) line = -line - 2;
            paint.setTextSize(getTextSize() * 0.85f);
            paint.setTypeface(Typeface.MONOSPACE);
            paint.setTextAlign(Paint.Align.RIGHT);
            float x = getScrollX() + getPaddingLeft() - 8 * d;
            for (int row = firstRow; row <= lastRow; row++) {
                int offset = layout.getLineStart(row);
                while (line + 1 < all.length && all[line + 1] <= offset) line++;
                if (all[line] != offset) continue; // a wrapped tail has no number
                paint.setColor(problems.containsKey(line) ? 0xFFF2A93B : (getCurrentTextColor() & 0xFFFFFF) | 0x70000000);
                canvas.drawText(String.valueOf(line + 1), x, top + layout.getLineBaseline(row), paint);
            }
        }
    }
}
