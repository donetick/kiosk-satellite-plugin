// SPDX-License-Identifier: Apache-2.0
package com.donetick.kiosk;

import android.content.Context;
import android.text.SpannableStringBuilder;
import android.text.Spanned;
import android.text.style.ForegroundColorSpan;
import android.text.style.RelativeSizeSpan;
import android.view.Gravity;
import android.view.View;
import android.widget.*;
import java.text.DateFormat;
import java.text.SimpleDateFormat;
import java.util.*;
import java.util.function.LongConsumer;
import me.jxl.kiosk.plugins.KsTheme;

/** The tiles share spare width on tablets and scroll at their natural width on smaller screens. */
final class WeekStrip extends LinearLayout {
    private final KsTheme theme;
    private final HorizontalScrollView rail;
    private final LinearLayout tiles;
    private final TextView heading;
    private final DateFormat shortDate = new SimpleDateFormat("EEE d", Locale.getDefault());
    private final DateFormat fullDate = DateFormat.getDateInstance(DateFormat.FULL);
    private View selected;
    private boolean reveal;

    WeekStrip(Context context, KsTheme theme, LongConsumer select) {
        super(context);
        this.theme = theme;
        setOrientation(VERTICAL);
        rail = new HorizontalScrollView(context);
        rail.setFillViewport(true);
        tiles = new LinearLayout(context);
        for (int i = 0; i < AgendaGroups.WEEK_DAYS; i++) {
            TextView tile = new TextView(context);
            theme.styleText(tile, 15, 600, "onSurface");
            tile.setGravity(Gravity.CENTER);
            tile.setMinWidth(theme.px(72));
            tile.setMinHeight(theme.px(52));
            tile.setPadding(theme.px(6), theme.px(6), theme.px(6), theme.px(6));
            tile.setFocusable(true);
            tile.setOnClickListener(v -> {
                reveal = true;
                requestLayout();
                select.accept((Long) v.getTag());
            });
            LayoutParams params = new LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT, 1);
            if (i > 0) params.setMarginStart(theme.px(6));
            tiles.addView(tile, params);
        }
        rail.addView(tiles);
        addView(rail, new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT));
        heading = new TextView(context);
        theme.styleText(heading, 16, 600, "onSurface");
        heading.setPadding(theme.px(4), theme.px(10), 0, theme.px(10));
        if (android.os.Build.VERSION.SDK_INT >= 28) heading.setAccessibilityHeading(true);
        addView(heading);
    }

    void bind(List<AgendaGroups.Day> week, AgendaGroups.Day current, TimeZone zone) {
        shortDate.setTimeZone(zone);
        fullDate.setTimeZone(zone);
        for (int i = 0; i < week.size(); i++) {
            AgendaGroups.Day day = week.get(i);
            boolean active = day == current;
            TextView tile = (TextView) tiles.getChildAt(i);
            Date date = new Date(day.start);
            int count = day.tasks.size();
            String title = (i == 0 ? "Today · " : "") + fullDate.format(date);
            if (active) {
                if (selected != tile || !Long.valueOf(day.start).equals(tile.getTag())) reveal = true;
                selected = tile;
                heading.setText(title + (count == 0 ? " · No tasks due" : ""));
            }
            tile.setTag(day.start);
            tile.setSelected(active);
            tile.setBackground(theme.tappableRow(active));
            tile.setTextColor(theme.color(active ? "onPrimaryContainer" : "onSurface"));
            SpannableStringBuilder label = new SpannableStringBuilder(shortDate.format(date)).append('\n');
            int start = label.length();
            label.append(Format.counts(count, 0));
            label.setSpan(new RelativeSizeSpan(.85f), start, label.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            if (!active) label.setSpan(new ForegroundColorSpan(theme.color(count == 0 ? "onSurfaceVariant" : "primary")),
                start, label.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            tile.setText(label);
            tile.setContentDescription(Format.chipDescription(title, count, active));
        }
    }

    @Override protected void onLayout(boolean changed, int left, int top, int right, int bottom) {
        super.onLayout(changed, left, top, right, bottom);
        if (selected != null && (changed || reveal)) {
            int x = Math.max(selected.getRight() - rail.getWidth(), rail.getScrollX());
            rail.scrollTo(Math.min(selected.getLeft(), x), 0);
            reveal = false;
        }
    }
}
