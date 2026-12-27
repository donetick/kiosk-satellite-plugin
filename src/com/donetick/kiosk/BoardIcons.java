// SPDX-License-Identifier: Apache-2.0
package com.donetick.kiosk;

import android.content.Context;
import android.graphics.drawable.Drawable;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.widget.ImageView;
import android.widget.TextView;
import me.jxl.kiosk.plugins.KsTheme;

/** Host icons are optional. The accompanying text carries the accessible label. */
final class BoardIcons {
    private BoardIcons() {}

    static void leading(KsTheme theme, TextView label, String icon, String role, String fallback, String text) {
        Drawable mark = theme.icon(icon, role);
        if (mark != null) mark.setBounds(0, 0, theme.px(20), theme.px(20));
        // Clear the old drawable as well when a recycled heading changes direction.
        label.setCompoundDrawablesRelative(mark, null, null, null);
        label.setCompoundDrawablePadding(mark == null ? 0 : theme.px(8));
        label.setText(mark == null ? fallback + text : text);
    }

    /** Like a drawable, a decorative glyph scales with its icon box, independently of the label. */
    static TextView glyph(Context context, KsTheme theme, String role, int size) {
        TextView glyph = new TextView(context);
        glyph.setTypeface(theme.typeface(600));
        glyph.setTextSize(TypedValue.COMPLEX_UNIT_PX, theme.px(size));
        glyph.setTextColor(theme.color(role));
        glyph.setGravity(Gravity.CENTER);
        glyph.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        return glyph;
    }

    static View check(Context context, KsTheme theme, String role, int size) {
        Drawable mark = theme.icon("mdi:check", role);
        if (mark == null) {
            TextView glyph = glyph(context, theme, role, size);
            glyph.setText("✓");
            return glyph;
        }
        ImageView image = new ImageView(context);
        image.setScaleType(ImageView.ScaleType.CENTER_INSIDE);
        image.setImageDrawable(mark);
        image.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        return image;
    }
}
