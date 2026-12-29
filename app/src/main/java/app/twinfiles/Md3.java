package app.twinfiles;

import android.content.Context;
import android.graphics.drawable.GradientDrawable;
import android.widget.EditText;
import com.google.android.material.R.attr;
import com.google.android.material.appbar.MaterialToolbar;
import com.google.android.material.color.MaterialColors;
import com.google.android.material.textfield.TextInputLayout;

final class Md3 {
    private Md3() {}
    static int dp(Context c, int n) { return Math.round(n * c.getResources().getDisplayMetrics().density); }
    static int color(Context c, int role) { return MaterialColors.getColor(c, role, "TwinFiles"); }
    static GradientDrawable surface(Context c, int role, int radius) {
        GradientDrawable d = new GradientDrawable();
        d.setColor(color(c, role));
        d.setCornerRadius(dp(c, radius));
        return d;
    }
    static MaterialToolbar toolbar(Context c) {
        MaterialToolbar t = new MaterialToolbar(c);
        t.setBackgroundColor(color(c, attr.colorSurface));
        t.setTitleTextColor(color(c, attr.colorOnSurface));
        t.setSubtitleTextColor(color(c, attr.colorOnSurfaceVariant));
        t.setNavigationIconTint(color(c, attr.colorOnSurface));
        t.setSubtitleTextAppearance(c, com.google.android.material.R.style.TextAppearance_Material3_BodySmall);
        t.setMinimumHeight(dp(c, 64));
        return t;
    }
    static TextInputLayout field(EditText input, String label, int inset) {
        Context c = input.getContext();
        TextInputLayout box = new TextInputLayout(c);
        box.setBoxBackgroundMode(TextInputLayout.BOX_BACKGROUND_OUTLINE);
        int r = dp(c, 12), x = dp(c, inset);
        box.setBoxCornerRadii(r,r,r,r);
        box.setPadding(x, dp(c, 10), x, dp(c, 6));
        box.setHint(label);
        input.setBackground(null);
        input.setMinHeight(dp(c, 56));
        input.setPadding(dp(c, 16), dp(c, 12), dp(c, 16), dp(c, 12));
        box.addView(input, -1, -2);
        return box;
    }
}
