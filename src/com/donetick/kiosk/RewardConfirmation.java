// SPDX-License-Identifier: Apache-2.0
package com.donetick.kiosk;

import android.app.Dialog;
import android.view.View;
import android.view.Window;
import android.widget.*;
import android.widget.LinearLayout.LayoutParams;
import me.jxl.kiosk.plugins.KsTheme;

import static android.view.ViewGroup.LayoutParams.MATCH_PARENT;
import static android.view.ViewGroup.LayoutParams.WRAP_CONTENT;

/** No member picker. The cost and the claimant both belong to the active profile's quote. */
final class RewardConfirmation extends Dialog {
    RewardConfirmation(View parent, KsTheme theme, TaskData.Person person, Rewards.Item item, Runnable submit) {
        super(parent.getContext());
        requestWindowFeature(Window.FEATURE_NO_TITLE);
        getWindow().setBackgroundDrawable(theme.card());
        getWindow().setDimAmount(.45f);
        int width = Math.min(theme.px(440), parent.getRootView().getWidth() - theme.px(24));
        int inset = theme.px(18);
        LinearLayout panel = new LinearLayout(getContext());
        panel.setOrientation(LinearLayout.VERTICAL);
        panel.setPadding(inset, inset, inset, inset);
        TextView title = new TextView(getContext());
        theme.styleText(title, 21, 600, "onSurface");
        title.setText(item.name);
        if (android.os.Build.VERSION.SDK_INT >= 28) title.setAccessibilityHeading(true);
        TextView detail = new TextView(getContext());
        theme.styleText(detail, 16, 400, "onSurfaceVariant");
        String cost = Format.points(item.cost);
        String remaining = Format.points(person.balance - item.cost);
        detail.setText(person.name + " · " + Format.points(person.balance) + " available\n\n"
            + (item.automatic ? "Spend " + cost + " now? You’ll have " + remaining + " left."
                : "Request this reward for " + cost + "? Points are only spent after approval."));
        detail.setPadding(0, theme.px(8), 0, theme.px(16));
        LinearLayout content = new LinearLayout(getContext());
        content.setOrientation(LinearLayout.VERTICAL);
        content.addView(title);
        content.addView(detail);
        ScrollView scroll = new ScrollView(getContext());
        scroll.addView(content);
        panel.addView(scroll, new LayoutParams(MATCH_PARENT, WRAP_CONTENT, 1));

        LinearLayout actions = new LinearLayout(getContext());
        Button cancel = button(theme, "Cancel", false);
        cancel.setOnClickListener(v -> cancel());
        Button confirm = button(theme, item.automatic ? "Redeem" : "Request", true);
        confirm.setContentDescription(confirm.getText() + " " + item.name + " for " + person.name + ", " + cost);
        confirm.setOnClickListener(v -> {
            if (!isShowing() || !confirm.isEnabled()) return;
            confirm.setEnabled(false);
            submit.run();
            dismiss();
        });
        actions.addView(cancel, new LayoutParams(0, WRAP_CONTENT, 1));
        actions.addView(confirm, new LayoutParams(0, WRAP_CONTENT, 1));
        panel.addView(actions);
        setContentView(panel);
        getWindow().setLayout(width, WRAP_CONTENT);
    }

    private Button button(KsTheme theme, String label, boolean filled) {
        Button button = new Button(getContext());
        theme.stylePill(button, filled);
        button.setText(label);
        button.setMinHeight(theme.px(48));
        button.setMinimumHeight(theme.px(48));
        button.setPadding(theme.px(6), theme.px(8), theme.px(6), theme.px(8));
        return button;
    }
}
