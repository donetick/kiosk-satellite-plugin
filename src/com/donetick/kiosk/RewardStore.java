// SPDX-License-Identifier: Apache-2.0
package com.donetick.kiosk;

import android.content.Context;
import android.content.res.ColorStateList;
import android.os.Build;
import android.view.Gravity;
import android.widget.*;
import java.text.DateFormat;
import java.util.Date;
import java.util.function.Consumer;
import me.jxl.kiosk.plugins.KsTheme;

import static android.view.ViewGroup.LayoutParams.MATCH_PARENT;
import static android.view.ViewGroup.LayoutParams.WRAP_CONTENT;

/** The personal store shares My Space's scroller. Only the controller can open a confirmation. */
final class RewardStore extends LinearLayout {
    private static final int HISTORY_LIMIT = 10;
    private final KsTheme theme;

    RewardStore(Context context, KsTheme theme, SpaceState state, Consumer<Rewards.Item> redeem) {
        super(context);
        this.theme = theme;
        setOrientation(VERTICAL);
        heading("Rewards");
        Rewards rewards = state.rewards;
        if (rewards == null || state.person == null || rewards.member != state.person.id) {
            note(state.storeMessage.isEmpty() ? "Rewards unavailable." : state.storeMessage);
            return;
        }

        if (rewards.catalog.isEmpty()) note("No rewards available yet.");
        else if (!state.allowRedemption) note("Redemption is off on this kiosk.");
        else if (state.person.balance == null) note("Refresh to check your balance before redeeming.");
        for (Rewards.Item item : rewards.catalog) offer(state, item, redeem);

        heading("My redemptions");
        if (rewards.history.isEmpty()) note("No requests yet.");
        if (rewards.history.size() > HISTORY_LIMIT) note("Showing the latest " + HISTORY_LIMIT + " requests.");
        DateFormat date = DateFormat.getDateInstance(DateFormat.MEDIUM);
        for (int i = 0; i < Math.min(HISTORY_LIMIT, rewards.history.size()); i++)
            receipt(rewards.history.get(i), date);
    }

    private void offer(SpaceState state, Rewards.Item item, Consumer<Rewards.Item> redeem) {
        LinearLayout card = card();
        TextView name = text(item.name, 18, 600, "onSurface");
        BoardIcons.leading(theme, name, "mdi:gift-outline", "primary", "★  ", item.name);
        name.setContentDescription(item.name);
        card.addView(name);
        if (!item.description.isEmpty()) {
            TextView description = text(item.description, 15, 400, "onSurfaceVariant");
            description.setPadding(0, theme.px(4), 0, 0);
            card.addView(description);
        }

        String price = Format.points(item.cost);
        TextView cost = text(price, 16, 600, "primary");
        Integer balance = state.person.balance;
        if (state.allowRedemption && state.rewards.canRequest(state.person, item)) {
            Button action = new Button(getContext());
            theme.stylePill(action, true);
            action.setText(item.automatic ? "Redeem" : "Request");
            action.setContentDescription(action.getText() + " " + item.name + " for " + price);
            action.setMinimumHeight(theme.px(48));
            action.setMinHeight(theme.px(48));
            action.setEnabled(!state.busy);
            action.setAlpha(state.busy ? .5f : 1f);
            action.setOnClickListener(v -> redeem.accept(item));
            LinearLayout actions = pair(cost, action);
            actions.setPadding(0, theme.px(8), 0, 0);
            card.addView(actions);
        } else {
            cost.setPadding(0, theme.px(8), 0, 0);
            card.addView(cost);
            if (state.rewards.pending(item.id)) {
                card.addView(text("Awaiting approval", 15, 500, "onSurfaceVariant"));
            }
            if (balance != null && balance < item.cost) {
                ProgressBar bar = new ProgressBar(getContext(), null, android.R.attr.progressBarStyleHorizontal);
                bar.setMax(item.cost);
                bar.setProgress(balance);
                bar.setProgressTintList(ColorStateList.valueOf(theme.color("primary")));
                bar.setProgressBackgroundTintList(ColorStateList.valueOf(theme.color("outlineVariant")));
                bar.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
                card.addView(bar, MATCH_PARENT, theme.px(16));
                card.addView(text(Format.points(item.cost - balance) + " to go", 15, 500, "onSurfaceVariant"));
            }
        }
    }

    private void receipt(Rewards.Entry entry, DateFormat date) {
        LinearLayout card = card();
        TextView status;
        switch (entry.status) {
            case APPROVED: status = status("Approved", "mdi:check-circle-outline", "primary"); break;
            case REJECTED: status = status("Rejected", "mdi:close-circle-outline", "error"); break;
            default: status = status("Pending", "mdi:clock-outline", "onSurfaceVariant");
        }
        card.addView(pair(text(entry.name, 17, 600, "onSurface"), status));
        String details = Format.points(entry.cost);
        if (entry.requestedAt != null) details += " · " + date.format(new Date(entry.requestedAt));
        card.addView(text(details, 14, 400, "onSurfaceVariant"));
    }

    private TextView status(String label, String icon, String role) {
        TextView status = text(label, 15, 600, role);
        BoardIcons.leading(theme, status, icon, role, "", label);
        return status;
    }

    // The store can be a single phone column or half a tablet. Stack if either label would wrap.
    private LinearLayout pair(TextView first, TextView last) {
        LinearLayout row = new LinearLayout(getContext()) {
            @Override protected void onMeasure(int widthSpec, int heightSpec) {
                int natural = MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED);
                first.measure(natural, natural);
                last.measure(natural, natural);
                boolean stack = first.getMeasuredWidth() + last.getMeasuredWidth() > MeasureSpec.getSize(widthSpec);
                setOrientation(stack ? VERTICAL : HORIZONTAL);
                super.onMeasure(widthSpec, heightSpec);
            }
        };
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setBaselineAligned(false);
        first.setPaddingRelative(0, 0, theme.px(10), 0);
        row.addView(first, new LayoutParams(WRAP_CONTENT, WRAP_CONTENT, 1));
        row.addView(last, WRAP_CONTENT, WRAP_CONTENT);
        return row;
    }

    private LinearLayout card() {
        LinearLayout card = new LinearLayout(getContext());
        card.setOrientation(VERTICAL);
        card.setBackground(theme.raisedCard());
        card.setPadding(theme.px(14), theme.px(12), theme.px(14), theme.px(12));
        LayoutParams params = new LayoutParams(MATCH_PARENT, WRAP_CONTENT);
        params.bottomMargin = theme.px(8);
        addView(card, params);
        return card;
    }

    private void heading(String label) {
        TextView title = text(label, 20, 600, "onSurface");
        title.setPadding(theme.px(4), theme.px(16), theme.px(4), theme.px(10));
        if (Build.VERSION.SDK_INT >= 28) title.setAccessibilityHeading(true);
        addView(title);
    }

    private void note(String label) {
        TextView note = text(label, 16, 400, "onSurfaceVariant");
        note.setPadding(theme.px(4), 0, theme.px(4), theme.px(8));
        addView(note);
    }

    private TextView text(String label, int size, int weight, String role) {
        TextView text = new TextView(getContext());
        theme.styleText(text, size, weight, role);
        text.setText(label);
        return text;
    }
}
