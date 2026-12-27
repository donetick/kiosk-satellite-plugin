// SPDX-License-Identifier: Apache-2.0
package com.donetick.kiosk;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.drawable.GradientDrawable;
import android.view.Gravity;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.TextView;
import me.jxl.kiosk.plugins.KsTheme;

/** Decorative, circular photo or initial beside a member's visible name. */
final class MemberAvatar extends FrameLayout {
    private final ImageView picture;
    private final TextView initial;

    MemberAvatar(Context context, KsTheme theme) {
        super(context);
        GradientDrawable circle = new GradientDrawable();
        circle.setShape(GradientDrawable.OVAL);
        circle.setColor(TaskBoard.blend(theme.color("surface"), theme.color("onSurface"), .12f));
        setBackground(circle);
        setClipToOutline(true);
        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS);
        picture = new ImageView(context);
        picture.setScaleType(ImageView.ScaleType.CENTER_CROP);
        addView(picture);
        initial = new TextView(context);
        theme.styleText(initial, 16, 600, "onSurface");
        initial.setGravity(Gravity.CENTER);
        addView(initial);
    }

    void bind(String name, Bitmap photo) {
        picture.setImageBitmap(photo);
        picture.setVisibility(photo == null ? GONE : VISIBLE);
        initial.setText(photo == null ? Format.initial(name) : "");
        initial.setVisibility(photo == null ? VISIBLE : GONE);
    }
}
