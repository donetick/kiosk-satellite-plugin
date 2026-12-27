// SPDX-License-Identifier: Apache-2.0
package com.donetick.kiosk;

import android.content.Context;
import android.graphics.drawable.Drawable;
import android.text.Html;
import android.view.Gravity;
import android.widget.*;
import java.text.DateFormat;
import java.util.Date;
import java.util.regex.Pattern;
import me.jxl.kiosk.plugins.KsTheme;

/** Read-only task page. Keep the native scroller in place when a refresh updates the content. */
final class TaskDetailsView extends ScrollView {
    private static final Pattern HTML = Pattern.compile("(?i)<(?:p|br|h[1-6]|div|ul|ol|li|span|strong|em|b|i|a|img|pre|blockquote)\\b");
    private final LinearLayout content;
    private KsTheme theme;

    TaskDetailsView(Context context) {
        super(context);
        content = new LinearLayout(context);
        content.setOrientation(LinearLayout.VERTICAL);
        addView(content, new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT));
        if (android.os.Build.VERSION.SDK_INT >= 28) setAccessibilityPaneTitle("Task details");
    }

    @Override protected void onMeasure(int widthSpec, int heightSpec) {
        int gutter = Math.max(0, (MeasureSpec.getSize(widthSpec) - theme.px(760)) / 2);
        setPadding(gutter, 0, gutter, 0);
        super.onMeasure(widthSpec, heightSpec);
    }

    void bind(KsTheme theme, TaskData.Task task, String owner, String status, boolean busy) {
        this.theme = theme;
        content.removeAllViews();
        content.setBackground(theme.raisedCard());
        int inset = theme.px(theme.inset());
        content.setPadding(inset, inset, inset, inset);
        TaskDetails details = task.details;
        heading(task.name, 26, 0);
        String points = details.points == null ? "" : "  ·  " + details.points + (details.points == 1 ? " point" : " points");
        fact(owner + points, "mdi:account-outline");
        if (task.due != null) {
            DateFormat exact = DateFormat.getDateTimeInstance(DateFormat.LONG, DateFormat.SHORT);
            fact("Due " + exact.format(new Date(task.due)), "mdi:calendar-clock");
        }
        if (!details.recurrence.isEmpty()) fact(details.recurrence, "mdi:repeat");
        if (!Format.isProgress(status)) line(status, 15, 500, "error", 12);
        else if (busy) line("Refreshing…", 15, 400, "onSurfaceVariant", 12);

        String instructions = plainText(details.description);
        if (!instructions.isEmpty()) {
            heading("Instructions", 18, 24);
            line(instructions, 17, 400, "onSurface", 6).setLineSpacing(theme.px(3), 1f);
        }
        if (!details.subtasks.isEmpty()) {
            int done = 0;
            for (TaskDetails.Subtask step : details.subtasks) if (step.done) done++;
            heading("Subtasks  ·  " + done + " of " + details.subtasks.size() + " done", 18, 24);
            for (TaskDetails.Subtask step : details.subtasks) {
                TextView row = line((step.done ? "✓   " : "○   ") + step.name, 17, 400,
                    step.done ? "onSurfaceVariant" : "onSurface", 12);
                row.setContentDescription(step.name + (step.done ? ", done" : ", pending"));
            }
        }
    }

    private static String plainText(String value) {
        if (!HTML.matcher(value).find()) return value;
        // Quill sends HTML. Discard spans (including links) and image placeholders.
        return Html.fromHtml(value.replaceAll("(?i)<li\\b[^>]*>", "<li>• "),
            Html.FROM_HTML_MODE_COMPACT).toString().replace("\ufffc", "").replace('\u00a0', ' ').trim();
    }

    private TextView line(String value, int size, int weight, String role, int gap) {
        TextView text = new TextView(getContext());
        theme.styleText(text, size, weight, role);
        text.setText(value);
        text.setPadding(0, theme.px(gap), 0, 0);
        content.addView(text);
        return text;
    }

    private void heading(String value, int size, int gap) {
        TextView title = line(value, size, 600, "onSurface", gap);
        if (android.os.Build.VERSION.SDK_INT >= 28) title.setAccessibilityHeading(true);
    }

    private void fact(String value, String icon) {
        TextView text = line(value, 16, 500, "onSurfaceVariant", 10);
        Drawable mark = theme.icon(icon, "primary");
        if (mark == null) return;
        mark.setBounds(0, 0, theme.px(20), theme.px(20));
        text.setCompoundDrawablesRelative(mark, null, null, null);
        text.setCompoundDrawablePadding(theme.px(10));
        text.setGravity(Gravity.CENTER_VERTICAL);
    }
}
