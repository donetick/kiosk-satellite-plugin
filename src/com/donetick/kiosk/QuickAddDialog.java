// SPDX-License-Identifier: Apache-2.0
package com.donetick.kiosk;

import android.app.AlertDialog;
import android.app.DatePickerDialog;
import android.app.Dialog;
import android.app.TimePickerDialog;
import android.content.res.ColorStateList;
import android.text.InputType;
import android.view.Gravity;
import android.view.View;
import android.view.Window;
import android.view.WindowManager;
import android.view.inputmethod.EditorInfo;
import android.widget.*;
import android.widget.LinearLayout.LayoutParams;
import java.text.DateFormat;
import java.util.*;
import java.util.function.Consumer;
import me.jxl.kiosk.plugins.KsTheme;

import static android.view.ViewGroup.LayoutParams.MATCH_PARENT;
import static android.view.ViewGroup.LayoutParams.WRAP_CONTENT;

/** Drafts live only in this dialog. Neither a picker nor the soft keyboard can submit. */
final class QuickAddDialog extends Dialog {
    private final KsTheme theme;
    private final Button owner, date, clear;
    private TaskData.Person assignee;
    private Long due;
    private Dialog picker;

    QuickAddDialog(View board, KsTheme theme, List<TaskData.Person> members, Consumer<QuickAdd> submit) {
        super(board.getContext());
        this.theme = theme;
        requestWindowFeature(Window.FEATURE_NO_TITLE);
        getWindow().setBackgroundDrawable(theme.card());
        getWindow().setDimAmount(.45f);
        getWindow().setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE);
        View root = board.getRootView();
        int width = Math.min(theme.px(440), root.getWidth() - theme.px(24));
        int inset = theme.px(width < theme.px(360) || root.getHeight() < theme.px(420) ? 12 : 20);
        LinearLayout panel = new LinearLayout(getContext());
        panel.setOrientation(LinearLayout.VERTICAL);
        panel.setPadding(inset, inset, inset, inset);
        ScrollView scroll = new ScrollView(getContext());
        LinearLayout fields = new LinearLayout(getContext());
        fields.setOrientation(LinearLayout.VERTICAL);
        scroll.addView(fields);
        panel.addView(scroll, new LayoutParams(MATCH_PARENT, WRAP_CONTENT, 1));

        TextView title = new TextView(getContext());
        theme.styleText(title, 21, 600, "onSurface");
        title.setText("Quick Add");
        if (android.os.Build.VERSION.SDK_INT >= 28) title.setAccessibilityHeading(true);
        fields.addView(title);

        EditText name = new EditText(getContext());
        name.setHint("Task name");
        name.setHintTextColor(theme.color("onSurfaceVariant"));
        name.setBackgroundTintList(ColorStateList.valueOf(theme.color("primary")));
        name.setSingleLine(true);
        name.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES);
        // Keep the form and its explicit Add button visible on short landscape kiosks.
        name.setImeOptions(EditorInfo.IME_ACTION_DONE | EditorInfo.IME_FLAG_NO_EXTRACT_UI
            | EditorInfo.IME_FLAG_NO_FULLSCREEN | EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING);
        name.setMinHeight(theme.px(56));
        theme.styleText(name, 18, 400, "onSurface");
        fields.addView(name, new LayoutParams(MATCH_PARENT, WRAP_CONTENT));

        owner = choice();
        owner.setOnClickListener(v -> chooseOwner(members));
        fields.addView(owner, row());
        LinearLayout dueRow = new LinearLayout(getContext());
        dueRow.setGravity(Gravity.CENTER_VERTICAL);
        date = choice();
        date.setOnClickListener(v -> chooseDate());
        dueRow.addView(date, new LayoutParams(0, WRAP_CONTENT, 1));
        clear = button("Clear", false);
        clear.setContentDescription("Clear due date");
        clear.setOnClickListener(v -> { due = null; render(); });
        dueRow.addView(clear);
        fields.addView(dueRow, row());
        render();

        LinearLayout actions = new LinearLayout(getContext());
        Button cancel = button("Cancel", false);
        cancel.setOnClickListener(v -> cancel());
        actions.addView(cancel, new LayoutParams(0, WRAP_CONTENT, 1));
        Button add = button("Add", true);
        add.setOnClickListener(v -> {
            if (!isShowing() || !add.isEnabled()) return;
            String text = QuickAdd.title(name.getText().toString());
            if (text.isEmpty()) {
                name.requestFocus();
                name.setError("Enter a task name");
                return;
            }
            add.setEnabled(false);
            dismiss();
            submit.accept(new QuickAdd(text, assignee, due));
        });
        actions.addView(add, new LayoutParams(0, WRAP_CONTENT, 1));
        panel.addView(actions, row());
        setContentView(panel);
        getWindow().setLayout(width, WRAP_CONTENT);
    }

    private LayoutParams row() {
        LayoutParams params = new LayoutParams(MATCH_PARENT, WRAP_CONTENT);
        params.topMargin = theme.px(8);
        return params;
    }

    private Button button(String text, boolean primary) {
        Button button = new Button(getContext());
        theme.stylePill(button, primary);
        button.setText(text);
        button.setMinHeight(theme.px(48)); button.setMinimumHeight(theme.px(48));
        button.setMinWidth(theme.px(60)); button.setMinimumWidth(theme.px(60));
        button.setPadding(theme.px(12), theme.px(8), theme.px(12), theme.px(8));
        return button;
    }

    private Button choice() {
        Button field = button("", false);
        field.setBackground(theme.tappableRow(false));
        field.setGravity(Gravity.START | Gravity.CENTER_VERTICAL);
        theme.styleText(field, 16, 500, "onSurface");
        return field;
    }

    private void render() {
        String person = assignee == null ? "Anyone" : assignee.name;
        BoardIcons.leading(theme, owner, "mdi:account-outline", "primary", "", "Assign to · " + person);
        String when = due == null ? "Set due date and time"
            : DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT).format(new Date(due));
        BoardIcons.leading(theme, date, "mdi:calendar-clock", "primary", "", when);
        date.setContentDescription(due == null ? when : "Due " + when);
        clear.setVisibility(due == null ? View.GONE : View.VISIBLE);
    }

    private void chooseOwner(List<TaskData.Person> members) {
        String[] labels = new String[members.size() + 1];
        labels[0] = "Anyone";
        for (int i = 0; i < members.size(); i++) labels[i + 1] = members.get(i).name;
        picker = new AlertDialog.Builder(getContext()).setTitle("Assign to")
            .setSingleChoiceItems(labels, members.indexOf(assignee) + 1, (dialog, index) -> {
                assignee = index == 0 ? null : members.get(index - 1);
                render();
                dialog.dismiss();
            }).setNegativeButton("Cancel", null).show();
    }

    private void chooseDate() {
        Calendar initial = Calendar.getInstance();
        if (due != null) initial.setTimeInMillis(due);
        picker = new DatePickerDialog(getContext(), (view, year, month, day) -> {
            if (!isShowing()) return;
            picker = new TimePickerDialog(getContext(), (clock, hour, minute) -> {
                try {
                    due = QuickAdd.localTime(initial.getTimeZone(), year, month, day, hour, minute);
                    render();
                } catch (IllegalArgumentException missingTime) {
                    Toast.makeText(getContext(), "That local time doesn’t exist. Choose another time.",
                        Toast.LENGTH_LONG).show();
                }
            }, initial.get(Calendar.HOUR_OF_DAY), initial.get(Calendar.MINUTE),
                android.text.format.DateFormat.is24HourFormat(getContext()));
            picker.show();
        }, initial.get(Calendar.YEAR), initial.get(Calendar.MONTH), initial.get(Calendar.DAY_OF_MONTH));
        picker.show();
    }

    @Override public void dismiss() {
        if (picker != null) picker.dismiss();
        super.dismiss();
    }
}
