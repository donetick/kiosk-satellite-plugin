// SPDX-License-Identifier: Apache-2.0
package com.donetick.kiosk;

import android.content.Context;
import android.graphics.drawable.GradientDrawable;
import android.os.Build;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.animation.DecelerateInterpolator;
import android.widget.*;
import java.text.DateFormat;
import java.util.Calendar;
import java.util.TimeZone;
import java.util.function.Consumer;
import me.jxl.kiosk.plugins.KsTheme;

import static android.view.ViewGroup.LayoutParams.MATCH_PARENT;
import static android.view.ViewGroup.LayoutParams.WRAP_CONTENT;

/** Personal tasks and rewards share one scroll position until the active profile changes. */
final class MySpaceView extends LinearLayout {
    private final Consumer<TaskData.Task> complete;
    private final Consumer<Rewards.Item> redeem;
    private final Runnable retry;
    private final ScrollView scroll;
    private final LinearLayout body;
    private final TextView receipt;
    private KsTheme theme;
    private SpaceState state;
    private boolean wide, stackActions;
    private final Runnable hideReceipt = () -> feedback("", false);
    private final Runnable clock = this::render;

    MySpaceView(Context context, KsTheme theme, Consumer<TaskData.Task> complete,
                Consumer<Rewards.Item> redeem, Runnable retry) {
        super(context);
        this.complete = complete;
        this.redeem = redeem;
        this.retry = retry;
        setOrientation(VERTICAL);
        receipt = new TextView(context);
        receipt.setVisibility(GONE);
        receipt.setGravity(Gravity.CENTER);
        receipt.setMaxLines(2);
        receipt.setEllipsize(TextUtils.TruncateAt.END);
        receipt.setAccessibilityLiveRegion(ACCESSIBILITY_LIVE_REGION_POLITE);
        addView(receipt);
        scroll = new ScrollView(context);
        body = line(VERTICAL);
        scroll.addView(body, MATCH_PARENT, WRAP_CONTENT);
        addView(scroll, new LayoutParams(MATCH_PARENT, 0, 1));
        restyle(theme);
    }

    void restyle(KsTheme theme) {
        this.theme = theme;
        setBackgroundColor(theme.groundColor());
        theme.styleText(receipt, 16, 600, "onSurface");
        receipt.setBackground(theme.raisedCard());
        receipt.setPadding(px(16), px(10), px(16), px(10));
        render();
    }

    void update(SpaceState next) {
        boolean reveal = next.person == null || (!next.message.isEmpty() && !next.busy
            && (state == null || !state.message.equals(next.message)));
        state = next;
        render();
        if (reveal) scroll.scrollTo(0, 0);
    }

    void feedback(String message, boolean celebrate) {
        if (!message.isEmpty() && !isAttachedToWindow()) return;
        removeCallbacks(hideReceipt);
        receipt.animate().cancel();
        receipt.setAlpha(1f);
        receipt.setTranslationY(0);
        receipt.setText(celebrate ? "✓  " + message : message);
        receipt.setVisibility(message.isEmpty() ? GONE : VISIBLE);
        if (message.isEmpty()) return;
        if (celebrate && isShown() && TaskBoard.motionEnabled(getContext())) {
            receipt.setAlpha(.7f);
            receipt.setTranslationY(px(8));
            receipt.animate().alpha(1f).translationY(0).setDuration(240)
                .setInterpolator(new DecelerateInterpolator()).start();
        }
        postDelayed(hideReceipt, 5000);
    }

    void clear() {
        state = null;
        feedback("", false);
        removeCallbacks(clock);
        scroll.scrollTo(0, 0);
        body.removeAllViews();
    }

    @Override protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        render();
    }

    @Override protected void onDetachedFromWindow() {
        removeCallbacks(clock);
        feedback("", false);
        super.onDetachedFromWindow();
    }

    @Override protected void onMeasure(int widthSpec, int heightSpec) {
        int width = MeasureSpec.getSize(widthSpec);
        int type = Math.round(TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, 15,
            getResources().getDisplayMetrics()));
        int extra = Math.max(0, type - px(15));
        boolean columns = width >= px(720) + 24 * extra;
        boolean stack = (columns ? (width - px(56)) / 2 : width - px(24)) < px(320) + 14 * extra;
        if (wide != columns || stackActions != stack) {
            wide = columns;
            stackActions = stack;
            render();
        }
        super.onMeasure(widthSpec, heightSpec);
    }

    private void render() {
        removeCallbacks(clock);
        body.removeAllViews();
        if (state == null) return;
        int inset = px(wide ? theme.inset() : 12);
        body.setPadding(inset, inset, inset, inset);
        if (!state.message.isEmpty()) body.addView(notice());
        if (state.person == null) return;

        AgendaGroups groups = new AgendaGroups(state.tasks, AgendaGroups.Mode.AGENDA, state.person.id,
            System.currentTimeMillis(), TimeZone.getDefault());
        if (isAttachedToWindow()) postDelayed(clock, 60000 - groups.now % 60000);
        int left = 0;
        for (TaskData.Task task : state.tasks)
            if (task.due != null && task.due < groups.tomorrow) left++;
        LinearLayout columns = line(wide ? HORIZONTAL : VERTICAL);
        View store = new RewardStore(getContext(), theme, state, redeem);
        body.addView(summary(groups, left, () -> scroll.scrollTo(0, columns.getTop() + store.getTop())));
        body.addView(columns);
        columns.addView(tasks(groups, left), column());
        LayoutParams second = column();
        if (wide) second.setMarginStart(px(theme.cardGap()));
        else second.topMargin = px(theme.cardGap());
        columns.addView(store, second);
    }

    private View notice() {
        LinearLayout notice = line(VERTICAL);
        notice.setBackground(theme.raisedCard());
        notice.setPadding(px(20), px(16), px(20), px(16));
        notice.setGravity(Gravity.CENTER_HORIZONTAL);
        TextView message = text(state.message, 17, 500, "onSurface");
        message.setGravity(Gravity.CENTER);
        message.setAccessibilityLiveRegion(ACCESSIBILITY_LIVE_REGION_POLITE);
        notice.addView(message);
        if (state.canRetry && !state.busy) {
            Button button = button("Retry", false);
            button.setOnClickListener(v -> retry.run());
            notice.addView(button);
        }
        LayoutParams params = new LayoutParams(MATCH_PARENT, WRAP_CONTENT);
        params.bottomMargin = px(12);
        notice.setLayoutParams(params);
        return notice;
    }

    private View summary(AgendaGroups groups, int left, Runnable showRewards) {
        LinearLayout card = line(wide ? HORIZONTAL : VERTICAL);
        GradientDrawable background = theme.raisedCard();
        int surface = theme.color(theme.isDark() ? "surfaceContainer" : "surfaceContainerLowest");
        background.setColors(new int[] {
            TaskBoard.blend(surface, theme.color("primary"), theme.isDark() ? .13f : .09f), surface
        });
        background.setOrientation(GradientDrawable.Orientation.TL_BR);
        card.setBackground(background);
        int inset = px(wide ? 20 : 14);
        card.setPadding(inset, inset, inset, inset);
        card.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout profile = line(HORIZONTAL);
        profile.setGravity(Gravity.CENTER_VERTICAL);
        TaskData.Person person = state.person;
        MemberAvatar avatar = new MemberAvatar(getContext(), theme);
        avatar.bind(person.name, state.photo);
        int size = px(wide ? 56 : 44);
        profile.addView(avatar, new LayoutParams(size, size));
        LinearLayout identity = line(VERTICAL);
        identity.setPaddingRelative(px(12), 0, px(4), 0);
        Calendar local = Calendar.getInstance();
        local.setTimeInMillis(groups.now);
        int hour = local.get(Calendar.HOUR_OF_DAY);
        String welcome = hour < 12 ? "Good morning" : hour < 18 ? "Good afternoon" : "Good evening";
        if (stackActions) identity.addView(text(welcome, 15, 500, "onSurfaceVariant"));
        TextView greeting = text(stackActions ? person.name : welcome + ", " + person.name,
            wide ? 24 : 21, 600, "onSurface");
        greeting.setMaxLines(2);
        greeting.setEllipsize(TextUtils.TruncateAt.END);
        identity.addView(greeting);
        String balance = person.balance == null ? "Balance unavailable" : Format.points(person.balance) + " available";
        identity.addView(text(balance, 16, 600, "primary"));
        profile.addView(identity, new LayoutParams(0, WRAP_CONTENT, 1));
        card.addView(profile, column());

        LinearLayout stats = line(stackActions ? VERTICAL : HORIZONTAL);
        stats.setGravity(Gravity.CENTER_VERTICAL);
        stats.setPaddingRelative(wide ? px(8) : 0, wide ? 0 : px(12), 0, 0);
        int done = state.progress == null ? -1 : state.progress.done(person.id, groups.today);
        Long earned = state.progress == null ? null : state.progress.points(person.id, groups.today);
        LinearLayout daily = line(VERTICAL);
        String label = done < 0 ? left + " left today" : done + " done today · " + left + " left";
        daily.addView(text(label, 16, 600, "onSurface"));
        if (earned != null) daily.addView(text(Format.points(earned) + " earned today", 15, 500, "onSurfaceVariant"));
        if (done >= 0 && done + left > 0) {
            LayoutParams track = new LayoutParams(MATCH_PARENT, px(6));
            track.topMargin = px(8);
            daily.addView(progress(done, left), track);
        }
        stats.addView(daily, stackActions ? new LayoutParams(MATCH_PARENT, WRAP_CONTENT)
            : new LayoutParams(0, WRAP_CONTENT, 1));
        if (!wide) {
            Button jump = button("Rewards", false);
            jump.setOnClickListener(v -> showRewards.run());
            stats.addView(jump);
        }
        card.addView(stats, column());
        return card;
    }

    private View progress(int done, int left) {
        LinearLayout track = line(HORIZONTAL);
        int primary = theme.color("primary");
        track.setBackground(barColor(TaskBoard.blend(theme.color("surface"), primary, .18f)));
        track.setWeightSum(done + left);
        if (done > 0) {
            View fill = new View(getContext());
            fill.setBackground(barColor(primary));
            track.addView(fill, new LayoutParams(0, MATCH_PARENT, done));
        }
        return track;
    }

    private GradientDrawable barColor(int color) {
        GradientDrawable bar = new GradientDrawable();
        bar.setColor(color);
        bar.setCornerRadius(px(3));
        return bar;
    }

    private View tasks(AgendaGroups groups, int left) {
        LinearLayout list = line(VERTICAL);
        DateFormat date = DateFormat.getDateInstance(DateFormat.MEDIUM);
        DateFormat time = DateFormat.getTimeInstance(DateFormat.SHORT);
        list.addView(heading("Today"));
        if (left == 0) list.addView(text("Nothing due today", 16, 400, "onSurfaceVariant"));
        for (AgendaGroups.Section section : groups.sections) {
            Long first = section.tasks.get(0).due;
            if (first == null || first >= groups.tomorrow) list.addView(heading(section.name));
            for (TaskData.Task task : section.tasks) {
                String when = Format.taskDetails(task.due, groups, date, time, "");
                String late = Format.lateFor(task.due, groups.now);
                if (!late.isEmpty()) when = late + " · " + when;
                list.addView(taskRow(task, when, !late.isEmpty()));
            }
        }
        return list;
    }

    private View taskRow(TaskData.Task task, String due, boolean late) {
        LinearLayout row = line(stackActions ? VERTICAL : HORIZONTAL);
        row.setBackground(theme.raisedCard());
        row.setGravity(Gravity.CENTER_VERTICAL | Gravity.END);
        row.setPadding(px(14), px(12), px(14), px(12));
        LayoutParams params = new LayoutParams(MATCH_PARENT, WRAP_CONTENT);
        params.bottomMargin = px(8);
        row.setLayoutParams(params);
        LinearLayout title = line(VERTICAL);
        title.setPaddingRelative(0, 0, stackActions ? 0 : px(10), stackActions ? px(8) : 0);
        title.addView(text(task.name, 18, 600, "onSurface"));
        Integer points = task.details.points;
        if (points != null && points > 0) due += (due.isEmpty() ? "" : " · ") + Format.points(points);
        if (!due.isEmpty()) title.addView(text(due, 14, 400, late ? "error" : "onSurfaceVariant"));
        row.addView(title, stackActions ? new LayoutParams(MATCH_PARENT, WRAP_CONTENT)
            : new LayoutParams(0, WRAP_CONTENT, 1));
        if (task.id > 0) {
            Button action = button("Complete", true);
            action.setContentDescription("Complete " + task.name);
            action.setEnabled(!state.busy);
            action.setAlpha(state.busy ? .5f : 1f);
            action.setOnClickListener(v -> complete.accept(task));
            row.addView(action, WRAP_CONTENT, WRAP_CONTENT);
        }
        return row;
    }

    private int px(int dp) { return theme.px(dp); }

    private LayoutParams column() {
        return wide ? new LayoutParams(0, WRAP_CONTENT, 1) : new LayoutParams(MATCH_PARENT, WRAP_CONTENT);
    }

    private LinearLayout line(int orientation) {
        LinearLayout layout = new LinearLayout(getContext());
        layout.setOrientation(orientation);
        return layout;
    }

    private TextView text(String label, int size, int weight, String role) {
        TextView view = new TextView(getContext());
        theme.styleText(view, size, weight, role);
        view.setText(label);
        return view;
    }

    private TextView heading(String label) {
        TextView heading = text(label, 20, 600, "onSurface");
        heading.setPadding(px(4), px(16), px(4), px(10));
        if (Build.VERSION.SDK_INT >= 28) heading.setAccessibilityHeading(true);
        return heading;
    }

    private Button button(String label, boolean filled) {
        Button button = new Button(getContext());
        theme.stylePill(button, filled);
        button.setPadding(px(12), px(8), px(12), px(8));
        button.setMinimumHeight(px(48));
        button.setMinHeight(px(48));
        button.setText(label);
        return button;
    }
}
