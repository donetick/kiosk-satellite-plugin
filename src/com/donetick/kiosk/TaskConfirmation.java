// SPDX-License-Identifier: Apache-2.0
package com.donetick.kiosk;

import android.app.Dialog;
import android.content.res.ColorStateList;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.graphics.drawable.ColorDrawable;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.accessibility.AccessibilityNodeInfo;
import android.widget.*;
import android.widget.LinearLayout.LayoutParams;
import java.util.List;
import java.util.Map;
import java.util.function.IntConsumer;
import me.jxl.kiosk.plugins.KsTheme;

import static android.view.ViewGroup.LayoutParams.MATCH_PARENT;
import static android.view.ViewGroup.LayoutParams.WRAP_CONTENT;

/** The choice belongs to this dialog only. Neither selecting a row nor cancelling changes the board. */
final class TaskConfirmation extends Dialog {
    final TaskAction action;
    private final KsTheme theme;
    private final String verb;
    private final Button submit;
    private TaskData.Person actor;

    TaskConfirmation(View board, KsTheme theme, TaskAction action,
                     List<TaskData.Person> choices, TaskData.Person suggestion, Map<String, Bitmap> photos,
                     IntConsumer onConfirm) {
        super(board.getContext());
        this.theme = theme;
        this.action = action;
        verb = action.skip ? "Skip" : "Complete";
        requestWindowFeature(Window.FEATURE_NO_TITLE);
        setCanceledOnTouchOutside(true);
        getWindow().setBackgroundDrawable(theme.card());
        getWindow().setDimAmount(.45f);
        int width = Math.min(theme.px(440), board.getRootView().getWidth() - theme.px(24));
        int inset = theme.px(width < theme.px(360) ? 14 : 20);
        LinearLayout panel = new LinearLayout(getContext()) {
            @Override protected void onMeasure(int w, int h) {
                int limit = Math.min(MeasureSpec.getSize(h), theme.px(532));
                super.onMeasure(w, MeasureSpec.makeMeasureSpec(limit, MeasureSpec.AT_MOST));
            }
        };
        panel.setOrientation(LinearLayout.VERTICAL);
        panel.setPadding(inset, inset, inset, inset);

        TextView title = new TextView(getContext());
        theme.styleText(title, 21, 600, "onSurface");
        title.setText(action.task.name);
        title.setMaxLines(2);
        title.setEllipsize(TextUtils.TruncateAt.END);
        if (android.os.Build.VERSION.SDK_INT >= 28) title.setAccessibilityHeading(true);
        panel.addView(title);
        if (action.filter > 0) {
            MemberRow owner = new MemberRow(false);
            owner.bind(suggestion, photos);
            panel.addView(owner);
        } else {
            TextView prompt = new TextView(getContext());
            theme.styleText(prompt, 15, 400, "onSurfaceVariant");
            prompt.setText(action.skip ? "Who is skipping this task?" : "Who completed this task?");
            prompt.setPadding(0, theme.px(4), 0, theme.px(12));
            panel.addView(prompt);
            // Only the list shrinks on short displays. The task and both actions stay in view.
            panel.addView(picker(choices, suggestion, photos), new LayoutParams(MATCH_PARENT, WRAP_CONTENT, 1));
        }

        LinearLayout actions = new LinearLayout(getContext());
        actions.setGravity(Gravity.CENTER_VERTICAL);
        actions.setPadding(0, theme.px(12), 0, 0);
        Button cancel = button(false);
        cancel.setText("Cancel");
        cancel.setOnClickListener(v -> cancel());
        actions.addView(cancel);
        submit = button(true);
        submit.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        submit.setOnClickListener(v -> {
            if (actor == null || !isShowing()) return;
            dismiss();
            onConfirm.accept(actor.id);
        });
        LayoutParams params = new LayoutParams(0, WRAP_CONTENT, 1);
        params.setMarginStart(theme.px(8));
        actions.addView(submit, params);
        panel.addView(actions);
        choose(suggestion);
        setContentView(panel);
        getWindow().setLayout(width, WRAP_CONTENT);
    }

    private Button button(boolean filled) {
        Button button = new Button(getContext());
        theme.stylePill(button, filled);
        button.setMinHeight(theme.px(48)); button.setMinimumHeight(theme.px(48));
        button.setMinWidth(theme.px(68)); button.setMinimumWidth(theme.px(68));
        button.setPadding(theme.px(10), theme.px(6), theme.px(10), theme.px(6));
        button.setMaxLines(2); button.setEllipsize(TextUtils.TruncateAt.END);
        return button;
    }

    private void choose(TaskData.Person person) {
        actor = person;
        submit.setText(person == null ? verb : verb + " as " + person.name);
        submit.setEnabled(person != null);
        submit.setAlpha(person == null ? .45f : 1f);
    }

    private ListView picker(List<TaskData.Person> choices, TaskData.Person suggestion, Map<String, Bitmap> photos) {
        ListView list = new ListView(getContext());
        list.setDivider(new ColorDrawable(Color.TRANSPARENT));
        list.setDividerHeight(theme.px(4));
        list.setChoiceMode(ListView.CHOICE_MODE_SINGLE);
        list.setAdapter(new BaseAdapter() {
            @Override public int getCount() { return choices.size(); }
            @Override public TaskData.Person getItem(int position) { return choices.get(position); }
            @Override public long getItemId(int position) { return getItem(position).id; }
            @Override public View getView(int position, View recycled, ViewGroup parent) {
                MemberRow row = recycled == null ? new MemberRow(true) : (MemberRow) recycled;
                row.bind(getItem(position), photos);
                return row;
            }
        });
        list.setOnItemClickListener((parent, row, position, id) -> choose(choices.get(position)));
        int index = choices.indexOf(suggestion);
        if (index >= 0) {
            list.setItemChecked(index, true);
            list.setSelection(index);
        }
        return list;
    }

    private final class MemberRow extends LinearLayout implements Checkable {
        private final MemberAvatar avatar;
        private final TextView name;
        private final RadioButton radio;

        MemberRow(boolean selectable) {
            super(TaskConfirmation.this.getContext());
            setGravity(Gravity.CENTER_VERTICAL);
            int inset = theme.px(selectable ? 10 : 0);
            setPadding(inset, theme.px(8), inset, theme.px(8));
            avatar = new MemberAvatar(getContext(), theme);
            addView(avatar, new LayoutParams(theme.px(36), theme.px(36)));
            name = new TextView(getContext());
            theme.styleText(name, 16, 500, "onSurface");
            name.setMaxLines(2); name.setEllipsize(TextUtils.TruncateAt.END);
            name.setPadding(theme.px(10), 0, theme.px(6), 0);
            name.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
            addView(name, new LayoutParams(0, WRAP_CONTENT, 1));
            radio = new RadioButton(getContext());
            radio.setClickable(false); radio.setFocusable(false);
            radio.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
            radio.setBackground(null);
            if (selectable) addView(radio);
        }

        void bind(TaskData.Person person, Map<String, Bitmap> photos) {
            avatar.bind(person.name, photos.get(person.image));
            name.setText(person.name);
            setContentDescription(person.name);
        }

        @Override public boolean isChecked() { return radio.isChecked(); }
        @Override public void toggle() { setChecked(!isChecked()); }
        @Override public void setChecked(boolean checked) {
            radio.setChecked(checked);
            radio.setButtonTintList(ColorStateList.valueOf(theme.color(checked ? "primary" : "onSurfaceVariant")));
            name.setTextColor(theme.color(checked ? "onPrimaryContainer" : "onSurface"));
            setBackground(theme.tappableRow(checked));
        }
        @Override public void onInitializeAccessibilityNodeInfo(AccessibilityNodeInfo info) {
            super.onInitializeAccessibilityNodeInfo(info);
            if (radio.getParent() == this) {
                info.setClassName(RadioButton.class.getName());
                info.setCheckable(true); info.setChecked(isChecked());
            }
        }
    }
}
