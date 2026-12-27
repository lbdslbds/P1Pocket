package io.github.lbdslbds.p1pocket;

import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.text.SpannableString;
import android.text.Spanned;
import android.text.style.ImageSpan;
import android.view.Gravity;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;

import static android.view.ViewGroup.LayoutParams.MATCH_PARENT;
import static android.view.ViewGroup.LayoutParams.WRAP_CONTENT;

/** Small platform-only controls, shared by the editor and the device picker. */
final class Ui {
    final Context context;

    Ui(Context context) {
        this.context = context;
    }

    int dp(float n) { return Math.round(n * context.getResources().getDisplayMetrics().density); }
    int color(int id) { return context.getColor(id); }

    LinearLayout box(boolean vertical) {
        LinearLayout view = new LinearLayout(context);
        view.setOrientation(vertical ? LinearLayout.VERTICAL : LinearLayout.HORIZONTAL);
        view.setGravity(Gravity.CENTER_VERTICAL);
        return view;
    }

    void pad(View v, int x, int y) { v.setPadding(dp(x), dp(y), dp(x), dp(y)); }

    static LinearLayout.LayoutParams fill() {
        return new LinearLayout.LayoutParams(0, WRAP_CONTENT, 1);
    }

    void add(LinearLayout parent, View view, int top) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT);
        lp.topMargin = dp(top);
        parent.addView(view, lp);
    }

    GradientDrawable round(int fill, int radius) {
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(fill);
        bg.setCornerRadius(dp(radius));
        return bg;
    }

    RippleDrawable ripple(int fill, int radius) {
        return new RippleDrawable(ColorStateList.valueOf((color(R.color.accent) & 0xFFFFFF) | 0x26000000), round(fill, radius),
                round(Color.WHITE, radius));
    }

    TextView label(String title, int size, int textColor, boolean bold) {
        TextView t = new TextView(context);
        t.setText(title);
        t.setTextSize(size);
        t.setTextColor(color(textColor));
        t.setIncludeFontPadding(false);
        if (bold) t.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        return t;
    }

    TextView button(String title, int size) {
        TextView t = new android.widget.Button(context, null, 0);
        t.setText(title);
        t.setTextSize(size);
        t.setTextColor(color(R.color.accent));
        t.setIncludeFontPadding(false);
        t.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        t.setGravity(Gravity.CENTER);
        t.setSingleLine(true);
        // setSingleLine resets TextView's minimum line height. Keep the touch
        // target at least 48 dp even when the only content is a 20 dp icon.
        t.setMinimumHeight(dp(48));
        t.setMinHeight(dp(48));
        t.setFocusable(true);
        t.setClickable(true);
        t.setBackground(ripple(Color.TRANSPARENT, 14));
        return t;
    }

    Drawable icon(int res, int size, int tint) {
        Drawable drawable = context.getDrawable(res).mutate();
        drawable.setTint(tint);
        drawable.setBounds(0, 0, dp(size), dp(size));
        return drawable;
    }

    void caption(TextView v, String title, int icon, int size, int tint) {
        v.setTextColor(tint);
        if (icon == 0) {
            v.setText(title);
        } else {
            SpannableString string = new SpannableString(title.isEmpty() ? "\uFFFC" : "\uFFFC  " + title);
            string.setSpan(new ImageSpan(icon(icon, size, tint), ImageSpan.ALIGN_CENTER),
                    0, 1, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            v.setText(string);
        }
        if (!title.isEmpty()) v.setContentDescription(title);
    }

    final class Segment {
        final LinearLayout row = box(false);
        final TextView[] buttons;
        final String[] names;
        final int[] icons;
        final boolean iconOnly;
        final boolean prominent;
        int selected = -1;
        Runnable onChange;

        Segment(String group, String[] names, int[] icons, boolean iconOnly, boolean prominent) {
            this.names = names;
            this.icons = icons;
            this.iconOnly = iconOnly;
            this.prominent = prominent;
            this.buttons = new TextView[names.length];
            row.setSupplementalDescription(group);
            if (prominent) {
                row.setBackground(round(color(R.color.soft), 20));
                pad(row, 4, 4);
            }
            for (int i = 0; i < names.length; i++) {
                int index = i;
                TextView t = button(names[i], prominent ? 16 : 14);
                t.setContentDescription(names[i]);
                t.setOnClickListener(v -> choose(index));
                buttons[i] = t;
                row.addView(t, fill());
            }
            choose(0);
        }

        void choose(int index) {
            if (index == selected || index < 0 || index >= buttons.length) return;
            selected = index;
            for (int i = 0; i < names.length; i++) {
                boolean active = i == selected;
                int tint = color(active ? R.color.accent : R.color.dim);
                int bg = active ? color(prominent ? R.color.card : R.color.tint) : Color.TRANSPARENT;
                TextView t = buttons[i];
                t.setSelected(active);
                t.setBackground(ripple(bg, prominent ? 16 : 12));
                t.setElevation(active && prominent ? dp(1.5f) : 0);
                caption(t, iconOnly ? "" : names[i], icons == null ? 0 : icons[i], 20, tint);
            }
            if (onChange != null) onChange.run();
        }
    }
}
