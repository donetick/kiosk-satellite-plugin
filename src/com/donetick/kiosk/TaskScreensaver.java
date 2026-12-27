// SPDX-License-Identifier: Apache-2.0
package com.donetick.kiosk;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.view.View;
import java.util.TimeZone;
import java.util.function.LongFunction;
import me.jxl.kiosk.plugins.KsTheme;
import me.jxl.kiosk.plugins.OverlayFactory;
import me.jxl.kiosk.plugins.PluginHost;

/** Kiosk owns activation and dismissal. The renderer only reads the current session. */
final class TaskScreensaver implements OverlayFactory {
    private static final String KEY = "today", TITLE = "Today’s tasks";
    private volatile LongFunction<Summary> source;
    private boolean registered; // plugin lifecycle thread
    private Dial dial; // main thread

    void configure(PluginHost host, LongFunction<Summary> next) {
        source = next;
        // Switching accounts replaces the source, without recreating an active renderer.
        if (registered == (next != null)) return;
        try {
            if (next != null) host.publishScreensaverView(KEY, TITLE, this);
            else host.removeScreensaver(KEY);
            registered = next != null;
        } catch (RuntimeException | LinkageError unavailable) {
            registered = false;
            source = null;
        }
    }

    static final class Summary {
        final String number, caption;
        final float overdueShare;
        final long delay;

        Summary(String caption) { this("—", caption, 0, 0); }
        Summary(String number, String caption, float overdueShare, long delay) {
            this.number = number;
            this.caption = caption;
            this.overdueShare = overdueShare;
            this.delay = delay;
        }

        String description() { return TITLE + ". " + number + ". " + caption; }
    }

    static Summary summary(String status, TaskData data, boolean writing, long refreshSeconds, long now, TimeZone zone) {
        if (SyncStatus.OFFLINE.equals(status)) return new Summary("Offline");
        if (!Format.isProgress(status)) return new Summary("Unavailable");
        if (writing || data == null || !status.isEmpty()) return new Summary("Updating");
        long expires = data.fetchedAt + (refreshSeconds + 30) * 1000;
        if (now < data.fetchedAt || now >= expires) return new Summary("Awaiting sync");

        AgendaGroups today = new AgendaGroups(data.tasks, AgendaGroups.Mode.TODAY, -1, now, zone);
        int open = today.count(-1);
        // Align to the board's local midnight and minute ticks, even on long refresh intervals.
        long delay = Math.min(expires - now, 60000 - now % 60000);
        return new Summary(Integer.toString(open), today.overdue + " overdue",
            open == 0 ? 0 : (float) today.overdue / open, delay);
    }

    @Override public View create(Context context, KsTheme theme) {
        if (dial != null) onDestroy(dial);
        dial = new Dial(context, theme);
        refresh();
        return dial;
    }

    @Override public void onDestroy(View view) {
        if (view != dial) return;
        view.removeCallbacks(tick);
        dial = null;
    }

    private final Runnable tick = this::refresh;
    void refresh() {
        if (dial == null) return;
        dial.removeCallbacks(tick);
        LongFunction<Summary> current = source;
        dial.summary = current == null ? null : current.apply(System.currentTimeMillis());
        dial.setContentDescription(dial.summary == null ? null : dial.summary.description());
        dial.invalidate();
        if (dial.summary != null && dial.summary.delay > 0 && dial.visible)
            dial.postDelayed(tick, dial.summary.delay);
    }

    private final class Dial extends View {
        private final KsTheme theme;
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private Summary summary;
        private boolean visible;

        Dial(Context context, KsTheme theme) {
            super(context);
            this.theme = theme;
            setBackgroundColor(0xff000000);
            paint.setTextAlign(Paint.Align.CENTER);
        }

        @Override public void onVisibilityAggregated(boolean visible) {
            super.onVisibilityAggregated(visible);
            if (dial != this) return;
            this.visible = visible;
            if (visible) refresh();
            else removeCallbacks(tick);
        }

        @Override protected void onDraw(Canvas canvas) {
            if (summary == null) return;
            float size = Math.min(theme.px(420), Math.min(getWidth() * .8f, getHeight() * .68f));
            if (size <= 0) return;
            canvas.save();
            canvas.translate(getWidth() / 2f, getHeight() / 2f);
            canvas.scale(size / 300, size / 300);
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(5);
            paint.setColor(summary.delay == 0 ? 0xff233132 : 0xff397971);
            canvas.drawCircle(0, 0, 146, paint);
            paint.setColor(0xffd49b64);
            canvas.drawArc(-146, -146, 146, 146, -90, 360 * summary.overdueShare, false, paint);
            paint.setStyle(Paint.Style.FILL);
            line(canvas, TITLE, -75, 21, 500, 0xff83bcb5);
            line(canvas, summary.number, 0, 114, 400, 0xffc4e5df);
            line(canvas, summary.caption, 79, 21, 500, summary.overdueShare > 0 ? 0xffe2af78 : 0xff99acae);
            canvas.restore();
        }

        private void line(Canvas canvas, String text, float y, float size, int weight, int color) {
            paint.setColor(color);
            paint.setTypeface(theme.typeface(weight));
            paint.setTextSize(size);
            float width = paint.measureText(text);
            if (width > 210) paint.setTextSize(size * 210 / width);
            canvas.drawText(text, 0, y - (paint.ascent() + paint.descent()) / 2, paint);
        }
    }
}
