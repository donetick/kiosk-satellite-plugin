// SPDX-License-Identifier: Apache-2.0
package com.donetick.kiosk;

import android.app.AlertDialog;
import android.app.DatePickerDialog;
import android.app.Dialog;
import android.app.TimePickerDialog;
import android.content.res.ColorStateList;
import android.graphics.Bitmap;
import android.text.InputType;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowManager;
import android.view.inputmethod.EditorInfo;
import android.widget.*;
import android.widget.LinearLayout.LayoutParams;
import java.text.DateFormat;
import java.util.*;
import java.util.function.Consumer;
import java.util.function.IntConsumer;
import me.jxl.kiosk.plugins.KsTheme;

import static android.view.ViewGroup.LayoutParams.MATCH_PARENT;
import static android.view.ViewGroup.LayoutParams.WRAP_CONTENT;

/** Drafts live only in this dialog. Neither a picker nor the soft keyboard can submit. */
final class QuickAddDialog extends Dialog {
    private static final String[] REPEATS = {"Once", "Daily", "Weekly", "Monthly"};
    // Donetick uses 1 for the highest priority and 0 for no priority.
    private static final String[] PRIORITIES = {"None", "Urgent", "High", "Medium", "Low"};
    private final KsTheme theme;
    private final Map<String, Bitmap> photos;
    private final PersonRow owner;
    private final Button date, clear, more, repeat, priority;
    private final EditText name, points, description;
    private final LinearLayout options;
    private final ScrollView scroll;
    private TaskData.Person assignee;
    private Long due;
    private int repeatIndex, priorityIndex;
    private Dialog picker;

    QuickAddDialog(View board, KsTheme theme, List<TaskData.Person> members, TaskData.Person suggestion,
                   Map<String, Bitmap> photos, boolean allowPoints, Consumer<QuickAdd> submit) {
        super(board.getContext());
        this.theme = theme;
        this.photos = photos;
        assignee = suggestion;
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
        scroll = new ScrollView(getContext());
        LinearLayout fields = new LinearLayout(getContext());
        fields.setOrientation(LinearLayout.VERTICAL);
        scroll.addView(fields);
        panel.addView(scroll, new LayoutParams(MATCH_PARENT, WRAP_CONTENT, 1));

        TextView title = new TextView(getContext());
        theme.styleText(title, 21, 600, "onSurface");
        title.setText("Add Task");
        if (android.os.Build.VERSION.SDK_INT >= 28) title.setAccessibilityHeading(true);
        fields.addView(title);
        int text = InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES;
        name = input("Task name", text);
        fields.addView(name, new LayoutParams(MATCH_PARENT, WRAP_CONTENT));

        owner = new PersonRow();
        owner.setOnClickListener(v -> chooseOwner(members));
        owner.setFocusable(true);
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
        fields.addView(shortcuts(width - 2 * inset));

        more = button("", false);
        more.setOnClickListener(v -> expand(!optionsVisible()));
        fields.addView(more, row());
        options = new LinearLayout(getContext());
        options.setOrientation(LinearLayout.VERTICAL);
        repeat = choice();
        repeat.setOnClickListener(v -> choose("Repeat", REPEATS, repeatIndex, i -> repeatIndex = i));
        options.addView(repeat, row());
        priority = choice();
        priority.setOnClickListener(v -> choose("Priority", PRIORITIES, priorityIndex, i -> priorityIndex = i));
        options.addView(priority, row());
        points = allowPoints ? input("Points (0–1,000)", InputType.TYPE_CLASS_NUMBER) : null;
        if (points != null) options.addView(points, row());
        description = input("Description", text | InputType.TYPE_TEXT_FLAG_MULTI_LINE);
        options.addView(description, row());
        fields.addView(options);
        expand(false);

        LinearLayout actions = new LinearLayout(getContext());
        Button cancel = button("Cancel", false);
        cancel.setOnClickListener(v -> cancel());
        actions.addView(cancel, new LayoutParams(0, WRAP_CONTENT, 1));
        Button add = button("Add", true);
        add.setOnClickListener(v -> {
            if (!isShowing() || !add.isEnabled()) return;
            QuickAdd task = validatedTask();
            if (task == null) return;
            add.setEnabled(false);
            dismiss();
            submit.accept(task);
        });
        actions.addView(add, new LayoutParams(0, WRAP_CONTENT, 1));
        panel.addView(actions, row());
        setContentView(panel);
        getWindow().setLayout(width, WRAP_CONTENT);
    }

    private QuickAdd validatedTask() {
        String title = QuickAdd.title(name.getText().toString());
        if (title.isEmpty()) {
            name.requestFocus();
            name.setError("Enter a task name");
            scroll.smoothScrollTo(0, 0);
            return null;
        }
        if (repeatIndex != 0 && due == null) {
            scroll.smoothScrollTo(0, ((View) date.getParent()).getTop());
            Toast.makeText(getContext(), "Repeating tasks need a first due date and time.",
                Toast.LENGTH_LONG).show();
            return null;
        }
        int value = 0;
        if (points != null) {
            try {
                value = QuickAdd.parsePoints(points.getText().toString());
            } catch (IllegalArgumentException invalid) {
                options.setVisibility(View.VISIBLE);
                render();
                points.requestFocus();
                points.setError("Enter a whole number from 0 to 1,000");
                scroll.post(() -> scroll.smoothScrollTo(0, options.getTop() + points.getTop()));
                return null;
            }
        }
        return new QuickAdd(title, assignee, due, QuickAdd.Repeat.values()[repeatIndex],
            priorityIndex, value, description.getText().toString());
    }

    private EditText input(String hint, int type) {
        EditText field = new EditText(getContext());
        field.setHint(hint);
        field.setHintTextColor(theme.color("onSurfaceVariant"));
        field.setBackgroundTintList(ColorStateList.valueOf(theme.color("primary")));
        boolean single = (type & InputType.TYPE_TEXT_FLAG_MULTI_LINE) == 0;
        field.setSingleLine(single);
        field.setInputType(type);
        // Keep the explicit Add button visible on short landscape kiosks.
        field.setImeOptions((single ? EditorInfo.IME_ACTION_DONE : EditorInfo.IME_ACTION_NONE)
            | EditorInfo.IME_FLAG_NO_EXTRACT_UI | EditorInfo.IME_FLAG_NO_FULLSCREEN
            | EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING);
        field.setMinHeight(theme.px(56));
        theme.styleText(field, 18, 400, "onSurface");
        return field;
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

    private boolean optionsVisible() { return options.getVisibility() == View.VISIBLE; }

    private void expand(boolean open) {
        options.setVisibility(open ? View.VISIBLE : View.GONE);
        render();
        if (open) scroll.post(() -> scroll.smoothScrollTo(0, more.getTop()));
    }

    private void render() {
        owner.bind(assignee, true);
        boolean missing = due == null && repeatIndex != 0;
        String when = missing ? "Set first due date and time (required)" : "Due date and time (optional)";
        if (due != null) when = DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT).format(new Date(due));
        BoardIcons.leading(theme, date, "mdi:calendar-clock", "primary", "", when);
        date.setTextColor(theme.color(missing ? "error" : "onSurface"));
        date.setContentDescription(due == null ? when : "Due " + when);
        clear.setVisibility(due == null ? View.GONE : View.VISIBLE);
        repeat.setText("Repeat · " + REPEATS[repeatIndex]);
        priority.setText("Priority · " + PRIORITIES[priorityIndex]);
        List<String> summary = new ArrayList<>();
        if (repeatIndex != 0) summary.add(REPEATS[repeatIndex]);
        if (priorityIndex != 0) summary.add(PRIORITIES[priorityIndex] + " priority");
        if (points != null && points.length() > 0) summary.add(points.getText() + " pts");
        if (description.length() > 0) summary.add("Description");
        String label = summary.isEmpty() ? "More options" : "Options · " + TextUtils.join(" · ", summary);
        BoardIcons.leading(theme, more, optionsVisible() ? "mdi:chevron-up" : "mdi:chevron-down",
            "primary", "", optionsVisible() ? "Fewer options" : label);
    }

    private AlertDialog.Builder alert(String title) {
        return new AlertDialog.Builder(getContext(), theme.isDark()
            ? android.R.style.Theme_Material_Dialog_Alert : android.R.style.Theme_Material_Light_Dialog_Alert)
            .setTitle(title).setNegativeButton("Cancel", null);
    }

    private void choose(String title, String[] labels, int selected, IntConsumer choose) {
        picker = alert(title).setSingleChoiceItems(labels, selected, (dialog, index) -> {
            choose.accept(index);
            render();
            dialog.dismiss();
        }).show();
    }

    private void chooseOwner(List<TaskData.Person> members) {
        BaseAdapter adapter = new BaseAdapter() {
            @Override public int getCount() { return members.size() + 1; }
            @Override public TaskData.Person getItem(int index) { return index == 0 ? null : members.get(index - 1); }
            @Override public long getItemId(int index) { return index == 0 ? 0 : getItem(index).id; }
            @Override public View getView(int index, View recycled, ViewGroup parent) {
                PersonRow row = recycled == null ? new PersonRow() : (PersonRow) recycled;
                row.bind(getItem(index), false);
                return row;
            }
        };
        picker = alert("Assign to").setAdapter(adapter, (dialog, index) -> {
            assignee = (TaskData.Person) adapter.getItem(index);
            render();
        }).show();
    }

    private final class PersonRow extends LinearLayout {
        private final MemberAvatar avatar;
        private final TextView label;
        PersonRow() {
            super(QuickAddDialog.this.getContext());
            setGravity(Gravity.CENTER_VERTICAL);
            setPadding(theme.px(12), theme.px(8), theme.px(12), theme.px(8));
            avatar = new MemberAvatar(getContext(), theme);
            addView(avatar, new LayoutParams(theme.px(36), theme.px(36)));
            label = new TextView(getContext());
            label.setPadding(theme.px(10), 0, 0, 0);
            addView(label, new LayoutParams(0, WRAP_CONTENT, 1));
        }
        void bind(TaskData.Person person, boolean field) {
            boolean selected = !field && person == assignee;
            setBackground(theme.tappableRow(selected));
            theme.styleText(label, 16, 500, selected ? "onPrimaryContainer" : "onSurface");
            avatar.bind(person == null ? "?" : person.name, person == null ? null : photos.get(person.image));
            String name = person == null ? "Anyone" : person.name;
            label.setText((field ? "Assign to · " : "") + name);
            setSelected(selected);
        }
    }

    private View shortcuts(int width) {
        LinearLayout shortcuts = new LinearLayout(getContext());
        Button today = button("Today", false), tomorrow = button("Tomorrow", false), custom = button("Custom", false);
        today.setOnClickListener(v -> chooseTime(Calendar.getInstance()));
        tomorrow.setOnClickListener(v -> {
            Calendar next = Calendar.getInstance();
            next.add(Calendar.DAY_OF_MONTH, 1);
            chooseTime(next);
        });
        custom.setOnClickListener(v -> chooseDate());
        Button[] buttons = {today, tomorrow, custom};
        int needed = 0;
        for (Button button : buttons) {
            button.measure(0, 0);
            needed += button.getMeasuredWidth();
        }
        if (needed > width) shortcuts.setOrientation(LinearLayout.VERTICAL);
        for (Button button : buttons) shortcuts.addView(button, needed > width
            ? new LayoutParams(MATCH_PARENT, WRAP_CONTENT) : new LayoutParams(WRAP_CONTENT, WRAP_CONTENT, 1));
        return shortcuts;
    }

    private void chooseDate() {
        Calendar initial = Calendar.getInstance();
        if (due != null) initial.setTimeInMillis(due);
        picker = new DatePickerDialog(getContext(), (view, year, month, day) -> {
            initial.set(year, month, day, 12, 0);
            chooseTime(initial);
        }, initial.get(Calendar.YEAR), initial.get(Calendar.MONTH), initial.get(Calendar.DAY_OF_MONTH));
        picker.show();
    }

    private void chooseTime(Calendar day) {
        if (!isShowing()) return;
        Calendar initial = Calendar.getInstance();
        if (due != null) initial.setTimeInMillis(due);
        picker = new TimePickerDialog(getContext(), (clock, hour, minute) -> {
            try {
                due = QuickAdd.localTime(day.getTimeZone(), day.get(Calendar.YEAR), day.get(Calendar.MONTH),
                    day.get(Calendar.DAY_OF_MONTH), hour, minute);
                render();
            } catch (IllegalArgumentException missingTime) {
                Toast.makeText(getContext(), "That local time doesn’t exist. Choose another time.",
                    Toast.LENGTH_LONG).show();
            }
        }, initial.get(Calendar.HOUR_OF_DAY), initial.get(Calendar.MINUTE),
            android.text.format.DateFormat.is24HourFormat(getContext()));
        picker.show();
    }

    @Override public void dismiss() {
        if (picker != null) picker.dismiss();
        super.dismiss();
    }
}
