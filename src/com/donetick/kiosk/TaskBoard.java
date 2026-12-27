// SPDX-License-Identifier: Apache-2.0
package com.donetick.kiosk;

import android.animation.ValueAnimator;
import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.text.SpannableStringBuilder;
import android.text.Spanned;
import android.text.TextUtils;
import android.text.style.ForegroundColorSpan;
import android.view.Gravity;
import android.view.View;
import android.view.animation.DecelerateInterpolator;
import android.view.animation.LinearInterpolator;
import android.widget.*;
import java.text.DateFormat;
import java.util.*;
import java.util.function.IntConsumer;
import java.util.function.IntSupplier;
import me.jxl.kiosk.plugins.KsTheme;
import me.jxl.kiosk.plugins.KsViewContext;
import me.jxl.kiosk.plugins.KsViewHeader;

/** Native, theme-aware task board with independently scrolling people and tasks. */
final class TaskBoard extends LinearLayout {
    private KsTheme theme;
    private TaskData data;
    private DailyProgress progress;
    private String status = Format.LOADING;
    private Map<String, Bitmap> photos = Collections.emptyMap();
    private int selected;
    private boolean automatic, busy;
    private final IntConsumer selection;
    private final IntSupplier recognizedMember;
    private TaskConfirmation confirmation;
    private TaskAction.Context actionContext;
    interface Submit { void run(TaskAction action, int actor); }
    private final Submit submit;
    private boolean actionBusy;
    private int activeTask = -1;
    private boolean activeSkip;
    private final Set<String> collapsed = new HashSet<>();
    private AgendaGroups.Mode mode;
    private final Runnable refresh;
    private KsViewContext viewContext;
    private LinearLayout overview;
    private TaskDetailsView details;
    private TaskData.Task detailTask;
    private int sidebarWidth;
    private boolean compact, stackActions, revealSelection;
    private LinearLayout chips;
    private FrameLayout chipRail;
    private final List<Chip> chipViews = new ArrayList<>();
    private List<String> chipKeys = Collections.emptyList();
    private int shownSelection = Integer.MIN_VALUE;
    private ListView taskList;
    private TaskAdapter adapter;
    private FamilyColumns familyColumns;
    private WeekStrip weekStrip;
    private long selectedDay = Long.MIN_VALUE;
    private AgendaGroups groups;
    private final DateFormat date = DateFormat.getDateInstance(DateFormat.MEDIUM);
    private final DateFormat time = DateFormat.getTimeInstance(DateFormat.SHORT);
    private TextView notice, summary, switchMessage, filterText, badge, actionHint;
    private LinearLayout noticeCard;
    private Button retryButton;
    private View countdown;
    private ValueAnimator promptTimer;
    private FrameLayout switchAvatar;
    private LinearLayout switchBar, successBar;
    private TextView successHeading, successMessage;
    private String successTitle = "", successTask = "";
    private final Runnable hideSuccess = () -> {
        successTitle = ""; successTask = ""; renderFeedback();
    };
    private int promptOwner;
    private String promptPerson = "", promptName = "";
    private long promptRemaining;
    private Runnable promptYes, promptNo;
    private final Runnable clock = new Runnable() {
        @Override public void run() {
            renderRows();
            // Align with the minute boundary so midnight rolls the whole board forward together.
            postDelayed(this, 60000 - groups.now % 60000);
        }
    };
    TaskBoard(Context context, KsTheme theme, KsViewContext viewContext, int selected, AgendaGroups.Mode mode,
              IntConsumer selection, Runnable refresh, IntSupplier recognizedMember, Submit submit) {
        super(context);
        this.theme = theme; this.viewContext = viewContext; this.selected = selected; this.mode = mode;
        this.selection = selection; this.refresh = refresh; this.submit = submit;
        this.recognizedMember = recognizedMember;
        build(false); render();
    }
    void setMode(AgendaGroups.Mode mode) {
        if (this.mode == mode) return;
        invalidateActions();
        this.mode = mode;
        revealSelection = true;
        renderRows();
        taskList.setSelection(0);
        requestLayout();
    }
    @Override protected void onAttachedToWindow() { super.onAttachedToWindow(); clock.run(); }
    @Override protected void onDetachedFromWindow() {
        invalidateActions();
        removeCallbacks(clock);
        stopCountdown();
        super.onDetachedFromWindow();
    }
    void actionSucceeded(String task, String actor, boolean skip) {
        successTitle = (skip ? "Skipped by " : "Completed by ") + actor;
        successTask = task;
        removeCallbacks(hideSuccess);
        renderFeedback();
        postDelayed(hideSuccess, 5000);
    }
    private void renderFeedback() {
        if (successBar == null) return;
        boolean visible = !successTitle.isEmpty();
        successBar.setVisibility(visible ? VISIBLE : GONE);
        successHeading.setText(successTitle); successMessage.setText(successTask);
    }
    void restyle(KsTheme theme) { dismissConfirmation(); this.theme = theme; build(familyColumns != null); render(); }
    void setViewContext(KsViewContext viewContext) {
        this.viewContext = viewContext;
        revealSelection = true;
        requestLayout();
    }
    // The host class describes the display. A scaled or inset body can still be too small for two columns.
    static boolean fitsColumns(KsTheme theme, String layoutClass, int width, int height) {
        return KsViewContext.LAYOUT_ROOMY.equals(layoutClass) && width >= theme.px(600) && height >= theme.px(420);
    }
    static int sidebarWidth(KsTheme theme, String layoutClass, int width, int height) {
        if (!fitsColumns(theme, layoutClass, width, height)) return 0;
        return theme.px(width < theme.px(760) ? 208 : 240);
    }
    /** Fit whole columns, leaving a glimpse of the next one when the board scrolls. */
    static int familyColumnWidth(KsTheme theme, int available, int count) {
        if (count <= 1) return available;
        int gap = theme.px(12);
        int visible = Math.min(count, Math.max(1, (available + gap) / (theme.px(252) + gap)));
        int peek = count > visible ? theme.px(32) : 0;
        return (available - peek - (visible - 1) * gap) / visible;
    }
    @Override protected void onMeasure(int widthSpec, int heightSpec) {
        // Hiding the native tabs can change the body height. Leave the hidden lists at their original size.
        if (details != null) { super.onMeasure(widthSpec, heightSpec); return; }
        String layoutClass = viewContext.layoutClass();
        int width = MeasureSpec.getSize(widthSpec), height = MeasureSpec.getSize(heightSpec);
        boolean family = mode == AgendaGroups.Mode.FAMILY;
        boolean columns = family && fitsColumns(theme, layoutClass, width, height);
        int sidebar = family ? 0 : sidebarWidth(theme, layoutClass, width, height);
        int column = sidebar == 0 ? width : width - sidebar - px(16);
        boolean small = !columns && (column < px(600) || height < px(480));
        boolean stack = column < px(480);
        if (sidebar != sidebarWidth || small != compact || stack != stackActions || columns != (familyColumns != null)) {
            sidebarWidth = sidebar; compact = small; stackActions = stack;
            build(columns); render();
        }
        // Reserve room for the filter and recognition badge when the summary shares their row.
        if (!compact) {
            int limit = (width - getPaddingLeft() - getPaddingRight()) * 3 / 5;
            if (summary.getMaxWidth() != limit) summary.setMaxWidth(limit);
        }
        super.onMeasure(widthSpec, heightSpec);
    }
    @Override protected void onLayout(boolean changed, int left, int top, int right, int bottom) {
        super.onLayout(changed, left, top, right, bottom);
        // Wait for the new positions after a rotation, a theme change or an update to the people list.
        if (changed || revealSelection) revealSelectedChip();
        revealSelection = false;
    }
    /** The pending confirmation, with the time left so the card can show the window closing. */
    void switchPrompt(String person, String name, int owner, long remainingMillis, Runnable yes, Runnable no) {
        promptYes = yes; promptNo = no;
        promptRemaining = remainingMillis;
        if (promptPerson.equals(person) && promptName.equals(name) && promptOwner == owner) return;
        promptPerson = person; promptName = name; promptOwner = owner;
        renderPrompt();
        // Only a new candidate slides the card in and restarts its window; a refresh must not.
        if (!promptPerson.isEmpty()) animatePrompt();
    }
    /** Slide the card up and run its countdown down, so the five-second window is visible. */
    private void animatePrompt() {
        switchBar.animate().cancel();
        switchBar.setAlpha(0f); switchBar.setTranslationY(px(16));
        switchBar.animate().alpha(1f).translationY(0f).setDuration(220)
            .setInterpolator(new DecelerateInterpolator()).start();
        countdown.setPivotX(0f);
        countdown.setScaleX(1f);
        promptTimer = ValueAnimator.ofFloat(1f, 0f);
        promptTimer.setDuration(Math.max(1, promptRemaining));
        promptTimer.setInterpolator(new LinearInterpolator());
        promptTimer.addUpdateListener(a -> countdown.setScaleX((Float) a.getAnimatedValue()));
        promptTimer.start();
    }
    private void stopCountdown() {
        if (promptTimer != null) { promptTimer.cancel(); promptTimer = null; }
    }
    private void renderPrompt() {
        boolean visible = !promptPerson.isEmpty();
        if (!visible) stopCountdown();
        switchBar.setVisibility(visible ? VISIBLE : GONE);
        // Let the final task scroll clear of the floating feedback cards.
        renderFeedback();
        switchMessage.setText(visible ? promptName : "");
        switchBar.setContentDescription(visible ? promptName + " recognized. Switch to their tasks?" : "");
        switchAvatar.removeAllViews();
        if (!visible) return;
        String image = "";
        if (data != null) for (TaskData.Person person : data.people)
            if (person.id == promptOwner) { image = person.image; break; }
        switchAvatar.setBackground(background(tint(promptOwner), 100, false));
        Bitmap bitmap = photos.get(image);
        View avatar;
        if (bitmap != null) {
            ImageView picture = new ImageView(getContext()); picture.setImageBitmap(bitmap);
            picture.setScaleType(ImageView.ScaleType.CENTER_CROP); avatar = picture;
        } else {
            TextView initial = text(promptName.isEmpty() ? "?" : promptName.substring(0,
                promptName.offsetByCodePoints(0, 1)).toUpperCase(Locale.getDefault()), 22, 600, "onSurface");
            initial.setGravity(Gravity.CENTER); avatar = initial;
        }
        avatar.setBackground(background(theme.color("surfaceContainerHigh"), 100, false));
        avatar.setClipToOutline(true);
        avatar.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        switchAvatar.addView(avatar, new FrameLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT));
    }
    void updatePhotos(Map<String, Bitmap> photos) {
        this.photos = photos;
        // Photo downloads never invalidate the task list, and never rebuild the rail.
        for (Chip chip : chipViews) chip.applyPhoto();
        if (familyColumns != null) familyColumns.updatePhotos();
        for (int i = 0; i < taskList.getChildCount(); i++) {
            View row = taskList.getChildAt(i);
            if (row instanceof AssigneeHeading) ((AssigneeHeading) row).applyPhoto();
        }
        if (!promptPerson.isEmpty()) renderPrompt();
    }
    void updateProgress(DailyProgress progress) {
        if (this.progress == progress) return;
        this.progress = progress;
        if (data != null) renderSummary();
    }
    private void renderSummary() {
        SpannableStringBuilder label = new SpannableStringBuilder();
        if (mode == AgendaGroups.Mode.WEEK) label.append("Next 7 days · ");
        String done = progress == null ? "" : progress.label(mode, selected, groups.today);
        if (!done.isEmpty()) {
            label.append(done, new ForegroundColorSpan(theme.color("primary")), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            label.append("  ·  ");
        }
        label.append(Format.counts(groups.count(selected), groups.overdue))
            .append(" · Updated ").append(time.format(new Date(data.fetchedAt)));
        if (busy || Format.REFRESHING.equals(status)) label.append(" · Refreshing…");
        summary.setText(label);
        summary.setContentDescription(label);
    }
    void update(TaskAction.Context context, TaskData data, String status, Map<String, Bitmap> photos,
                int selected, boolean automatic, boolean busy) {
        if (actionContext != context || this.selected != selected) invalidateActions();
        actionContext = context;
        if (confirmation != null && confirmation.action.resolve(context, data, selected) == null)
            dismissConfirmation();
        if (details != null && this.data != data) {
            detailTask = data == null ? null : data.resolve(detailTask, this.data.members);
            if (detailTask == null) closeDetails();
        }
        boolean unchanged = this.data == data && this.status.equals(status) && this.selected == selected
            && this.automatic == automatic && this.busy == busy;
        boolean switched = this.selected != selected && this.data != null;
        // On compact screens the notice is a list header and can be above the visible tasks.
        boolean revealError = details == null && compact && !this.status.equals(status) && !Format.isProgress(status);
        this.selected = selected; this.automatic = automatic; this.busy = busy;
        this.data = data; this.status = status; this.photos = photos;
        if (selected > 0 && data != null) {
            boolean exists = false;
            for (TaskData.Person p : data.people) if (p.id == selected) exists = true;
            if (!exists) { this.selected = -1; selection.accept(-1); }
        }
        if (unchanged) updatePhotos(photos);
        else {
            render();
            if (revealError) {
                // The action-state update also rebinds the adapter. Scroll after both updates.
                ListView list = taskList;
                list.post(() -> {
                    if (details == null && taskList == list && noticeCard.getVisibility() == VISIBLE)
                        list.setSelectionFromTop(0, 0);
                });
            }
            // A recognized switch changes the list under the user's eyes; fade it the way a tap does.
            if (switched) fadeList();
        }
    }
    /** A short cross-fade so a changed filter reads as a new list, not a redraw. */
    private void fadeList() {
        View list = taskList.getVisibility() == VISIBLE ? taskList : familyColumns;
        list.animate().cancel();
        list.setAlpha(0f);
        list.animate().alpha(1f).setDuration(190).setInterpolator(new DecelerateInterpolator()).start();
    }
    void actionBusy(boolean busy, int taskId, boolean skip) {
        actionBusy = busy; activeTask = taskId; activeSkip = skip; renderRows();
    }
    private void showDetails(TaskData.Task task) {
        if (details != null || confirmation != null || activeTask > 0 || !isShown()
                || data == null || data.task(task.id) != task) return;
        detailTask = task;
        details = new TaskDetailsView(getContext());
        details.bind(theme, task, data.ownerName(task.owner), status, busy);
        // Keep the actual lists attached, including both axes of Family and all folded sections.
        overview.setVisibility(GONE);
        addView(details, new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT));
        viewContext.setHeader(KsViewHeader.create().trail("Task details").canGoBack(true).clearTabs());
    }
    boolean closeDetails() {
        if (details == null) return false;
        removeView(details);
        details = null;
        detailTask = null;
        overview.setVisibility(VISIBLE);
        viewContext.setHeader(KsViewHeader.create().activeTab(mode.name().toLowerCase(Locale.ROOT)));
        return true;
    }
    private void confirm(TaskData.Task task, boolean skip) {
        if (details != null || actionBusy || confirmation != null || data == null || !isShown()) return;
        List<TaskData.Person> choices = data.eligibleActors(task, selected);
        if (choices.isEmpty()) return;
        clearSuccess();
        TaskAction action = new TaskAction(actionContext, data, task, selected, skip);
        TaskData.Person suggestion = data.suggestedActor(task, selected, recognizedMember.getAsInt());
        TaskConfirmation dialog = new TaskConfirmation(this, theme, action,
            choices, suggestion, photos, actor -> {
                if (!actionBusy && isShown() && action.canSubmit(actionContext, data, selected, actor))
                    submit.run(action, actor);
            });
        confirmation = dialog;
        dialog.setOnDismissListener(ignored -> {
            if (confirmation == dialog) confirmation = null;
        });
        dialog.show();
    }
    void invalidateActions() {
        if (actionContext != null) actionContext.invalidate();
        closeDetails();
        dismissConfirmation();
        clearSuccess();
    }
    private void clearSuccess() {
        removeCallbacks(hideSuccess);
        hideSuccess.run();
    }
    private void dismissConfirmation() {
        if (confirmation != null) confirmation.dismiss();
        confirmation = null;
    }
    private int px(float value) { return theme.px(value); }
    private LinearLayout line(int orientation) {
        LinearLayout layout = new LinearLayout(getContext()); layout.setOrientation(orientation); return layout;
    }
    private TextView text(String value, float size, int weight, String role) {
        TextView view = new TextView(getContext()); view.setText(value); theme.styleText(view, size, weight, role); return view;
    }
    private GradientDrawable background(int color, float radius, boolean border) {
        GradientDrawable shape = new GradientDrawable(); shape.setColor(color); shape.setCornerRadius(px(radius));
        if (border) shape.setStroke(px(1), theme.color("outlineVariant")); return shape;
    }
    private Button button(String title, Runnable action) {
        return button(title, false, action);
    }
    private Button button(String title, boolean filled, Runnable action) {
        Button button = new Button(getContext());
        theme.stylePill(button, filled);
        button.setText(title); button.setSingleLine(true); button.setIncludeFontPadding(false);
        button.setMinHeight(px(48)); button.setMinimumHeight(px(48));
        button.setPadding(px(16), 0, px(16), 0);
        if (!filled) {
            GradientDrawable shape = background(Color.TRANSPARENT, 24, true);
            button.setBackground(new RippleDrawable(ColorStateList.valueOf(
                blend(theme.color("surface"), theme.color("primary"), .18f)), shape,
                background(Color.WHITE, 24, false)));
        }
        button.setOnClickListener(v -> action.run()); return button;
    }
    private void build(boolean columns) {
        removeAllViews(); setOrientation(VERTICAL);
        overview = line(VERTICAL);
        addView(overview, new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT));
        if (details != null) {
            overview.setVisibility(GONE);
            addView(details, new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT));
        }
        familyColumns = columns ? new FamilyColumns() : null;
        setBackgroundColor(theme.groundColor());
        setPadding(px(compact ? 12 : 20), px(compact ? 4 : 16), px(compact ? 12 : 20), px(compact ? 4 : 12));
        // Kiosk owns the title, tabs and actions. Keep the current filter and sync status in view.
        LinearLayout header = line(compact ? VERTICAL : HORIZONTAL);
        header.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout filterLine = line(HORIZONTAL); filterLine.setGravity(Gravity.CENTER_VERTICAL);
        filterText = text("", compact ? 14 : 16, 600, "onSurface");
        filterText.setSingleLine(true); filterText.setEllipsize(TextUtils.TruncateAt.END);
        filterText.setIncludeFontPadding(false);
        filterLine.addView(filterText, new LayoutParams(0, LayoutParams.WRAP_CONTENT, 1));
        badge = text("Recognized", 11, 600, "primary");
        badge.setIncludeFontPadding(false);
        badge.setLetterSpacing(.04f);
        badge.setPadding(px(9), px(3), px(9), px(3));
        badge.setBackground(background(blend(theme.color("surface"), theme.color("primary"), theme.isDark() ? .30f : .20f), 100, false));
        badge.setVisibility(GONE);
        LayoutParams badgeParams = new LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT);
        badgeParams.leftMargin = px(8); filterLine.addView(badge, badgeParams);
        header.addView(filterLine, compact ? new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT)
            : new LayoutParams(0, LayoutParams.WRAP_CONTENT, 1));
        summary = text("", 12, 400, "onSurfaceVariant");
        summary.setMaxLines(2); summary.setEllipsize(TextUtils.TruncateAt.END);
        if (!compact) {
            summary.setGravity(Gravity.END);
            summary.setPadding(px(12), 0, 0, 0);
        }
        header.addView(summary, new LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT));
        overview.addView(header, new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT));
        boolean sidebar = sidebarWidth > 0;
        LinearLayout body = line(sidebar ? HORIZONTAL : VERTICAL);
        body.setPadding(0, px(compact ? 6 : 12), 0, 0);
        overview.addView(body, new LayoutParams(LayoutParams.MATCH_PARENT, 0, 1));
        chipViews.clear(); chipKeys = Collections.emptyList();
        chips = line(sidebar ? VERTICAL : HORIZONTAL);
        chipRail = sidebar ? new ScrollView(getContext()) : new HorizontalScrollView(getContext());
        chipRail.addView(chips, new FrameLayout.LayoutParams(sidebar ? LayoutParams.MATCH_PARENT
            : LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT));
        LayoutParams railParams = sidebar ? new LayoutParams(sidebarWidth, LayoutParams.MATCH_PARENT)
            : new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT);
        if (sidebar) railParams.rightMargin = px(16);
        else railParams.bottomMargin = px(6);
        body.addView(chipRail, railParams);
        LinearLayout column = line(VERTICAL);
        body.addView(column, sidebar ? new LayoutParams(0, LayoutParams.MATCH_PARENT, 1)
            : new LayoutParams(LayoutParams.MATCH_PARENT, 0, 1));
        // A long notice can scroll with the tasks on short displays. Keep the filters in reach.
        LinearLayout agendaHeader = compact ? line(VERTICAL) : column;
        // A failure states itself and offers the way out, instead of reading like another loading line.
        noticeCard = line(HORIZONTAL); noticeCard.setGravity(Gravity.CENTER_VERTICAL);
        noticeCard.setPadding(px(14), px(compact ? 8 : 10), px(10), px(compact ? 8 : 10));
        notice = text(status, 14, 400, "onSurfaceVariant");
        notice.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        noticeCard.addView(notice, new LayoutParams(0, LayoutParams.WRAP_CONTENT, 1));
        retryButton = button("Refresh", refresh);
        noticeCard.addView(retryButton, new LayoutParams(LayoutParams.WRAP_CONTENT, px(48)));
        LayoutParams noticeParams = new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT);
        noticeParams.bottomMargin = px(8);
        agendaHeader.addView(noticeCard, noticeParams);
        weekStrip = new WeekStrip(getContext(), theme, day -> {
            if (selectedDay == day) return;
            invalidateActions();
            selectedDay = day;
            renderRows();
            taskList.setSelection(0);
        });
        agendaHeader.addView(weekStrip, new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT));
        actionHint = text("No active circle members available.", 14, 400, "onSurfaceVariant");
        actionHint.setPadding(px(4), px(4), px(4), px(4));
        column.addView(actionHint, new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT));
        adapter = new TaskAdapter(false);
        taskList = createList(adapter, compact ? agendaHeader : null);
        FrameLayout agenda = new FrameLayout(getContext());
        agenda.addView(taskList, new FrameLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT));
        if (familyColumns != null) agenda.addView(familyColumns);
        column.addView(agenda, new LayoutParams(LayoutParams.MATCH_PARENT, 0, 1));
        // Plugin-owned recognition card, floating bottom-left like the host's face toast.
        switchBar = line(VERTICAL);
        switchBar.setPadding(px(10), px(12), px(14), px(10));
        switchBar.setBackground(background(theme.color("surfaceContainerHigh"), 36, true));
        switchBar.setElevation(px(8));
        LinearLayout switchRow = line(HORIZONTAL); switchRow.setGravity(Gravity.CENTER_VERTICAL);
        switchBar.addView(switchRow, new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT));
        switchAvatar = new FrameLayout(getContext());
        switchAvatar.setPadding(px(3), px(3), px(3), px(3));
        switchRow.addView(switchAvatar, new LayoutParams(px(56), px(56)));
        LinearLayout identity = line(VERTICAL);
        identity.setPadding(px(12), 0, px(12), 0);
        switchMessage = text("", 20, 600, "onSurface");
        switchMessage.setSingleLine(true); switchMessage.setEllipsize(TextUtils.TruncateAt.END);
        switchMessage.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        identity.addView(switchMessage);
        identity.addView(text("Switch tasks?", 13, 400, "onSurfaceVariant"));
        switchRow.addView(identity, new LayoutParams(0, LayoutParams.WRAP_CONTENT, 1));
        LinearLayout choices = line(HORIZONTAL);
        choices.setGravity(Gravity.END);
        if (stackActions) {
            choices.setPadding(0, px(6), 0, 0);
            switchBar.addView(choices, new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT));
        } else switchRow.addView(choices);
        Button decline = button("Not now", () -> { if (promptNo != null) promptNo.run(); });
        choices.addView(decline, new LayoutParams(LayoutParams.WRAP_CONTENT, px(48)));
        Button accept = button("Switch", true, () -> { if (promptYes != null) promptYes.run(); });
        LayoutParams acceptParams = new LayoutParams(LayoutParams.WRAP_CONTENT, px(48));
        acceptParams.leftMargin = px(8); choices.addView(accept, acceptParams);
        // The window the confirmation is valid for, drawn running out rather than expiring invisibly.
        countdown = new View(getContext());
        countdown.setBackground(background(theme.color("primary"), 2, false));
        countdown.setPivotX(0f);
        LayoutParams countdownParams = new LayoutParams(LayoutParams.MATCH_PARENT, px(3));
        countdownParams.topMargin = px(10);
        countdownParams.leftMargin = px(4); countdownParams.rightMargin = px(4);
        switchBar.addView(countdown, countdownParams);
        LinearLayout feedback = line(VERTICAL);
        successBar = line(HORIZONTAL); successBar.setGravity(Gravity.CENTER_VERTICAL);
        successBar.setPadding(px(14), px(12), px(18), px(12));
        successBar.setBackground(background(theme.color("surfaceContainerHigh"), 36, true));
        successBar.setElevation(px(8));
        TextView check = text("✓", 24, 600, "onPrimary");
        check.setGravity(Gravity.CENTER);
        check.setBackground(background(theme.color("primary"), 100, false));
        check.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        successBar.addView(check, new LayoutParams(px(48), px(48)));
        LinearLayout message = line(VERTICAL); message.setPadding(px(12), 0, 0, 0);
        successHeading = text("", 18, 600, "onSurface"); message.addView(successHeading);
        successHeading.setMaxLines(2); successHeading.setEllipsize(TextUtils.TruncateAt.END);
        successMessage = text("", 14, 400, "onSurfaceVariant");
        successMessage.setMaxLines(2); successMessage.setEllipsize(TextUtils.TruncateAt.END);
        message.addView(successMessage);
        successBar.addView(message, new LayoutParams(0, LayoutParams.WRAP_CONTENT, 1));
        successBar.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        LayoutParams successParams = new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT);
        successParams.bottomMargin = px(8); feedback.addView(successBar, successParams);
        feedback.addView(switchBar, new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT));
        FrameLayout.LayoutParams promptParams = new FrameLayout.LayoutParams(
            stackActions ? LayoutParams.MATCH_PARENT : px(440), LayoutParams.WRAP_CONTENT, Gravity.BOTTOM | Gravity.START);
        promptParams.setMargins(px(4), px(8), px(4), px(12));
        // Account for wrapped names and the extra button row on narrow columns.
        feedback.addOnLayoutChangeListener((view, l, t, r, b, oldL, oldT, oldR, oldB) -> {
            int height = b - t;
            int inset = height == 0 ? 0 : height + promptParams.bottomMargin;
            taskList.setPadding(0, 0, 0, inset);
            if (familyColumns != null) familyColumns.setBottomInset(inset);
        });
        agenda.addView(feedback, promptParams);
        renderPrompt();
    }
    private ListView createList(TaskAdapter rows, View header) {
        ListView list = new ListView(getContext());
        list.setDivider(null); list.setDividerHeight(0);
        list.setCacheColorHint(Color.TRANSPARENT);
        if (header != null) list.addHeaderView(header, null, false);
        list.setAdapter(rows);
        list.setOnItemClickListener((parent, view, position, id) -> {
            Object item = parent.getItemAtPosition(position);
            if (item instanceof AgendaGroups.Section) {
                String name = ((AgendaGroups.Section) item).name;
                if (!collapsed.add(name)) collapsed.remove(name);
                renderRows();
                list.setSelectionFromTop(position, 0);
            }
        });
        return list;
    }
    private void renderChips(AgendaGroups groups) {
        List<String> keys = chipKeys();
        boolean rebuild = !keys.equals(chipKeys);
        if (rebuild) {
            chipKeys = keys;
            chips.removeAllViews(); chipViews.clear();
            addChip(-1, "Everyone", "");
            if (data != null) {
                for (TaskData.Person person : data.people) addChip(person.id, person.name, person.image);
                if (selected == 0 || data.count(0) > 0) addChip(0, data.ownerName(0), "");
            }
        }
        // Keep the scroll position during a background refresh.
        boolean changed = selected != shownSelection || rebuild;
        shownSelection = selected;
        for (Chip chip : chipViews) {
            if (changed) chip.apply(chip.id == selected);
            chip.updateCount(groups.count(chip.id));
        }
        if (changed) {
            revealSelection = true;
            requestLayout();
        }
    }
    /** Who the rail shows. Only a change here rebuilds it; counts and selection restyle in place. */
    private List<String> chipKeys() {
        List<String> keys = new ArrayList<>();
        keys.add("-1");
        if (data != null) {
            for (TaskData.Person person : data.people) keys.add(person.id + "|" + person.name + "|" + person.image);
            if (selected == 0 || data.count(0) > 0) keys.add("0");
        }
        return keys;
    }
    private void addChip(int id, String name, String image) {
        Chip chip = new Chip(id, name, image);
        chipViews.add(chip);
        boolean sidebar = sidebarWidth > 0;
        LayoutParams params = new LayoutParams(sidebar ? LayoutParams.MATCH_PARENT
            : LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT);
        if (chips.getChildCount() > 0) {
            if (sidebar) params.topMargin = px(6);
            else params.leftMargin = px(8);
        }
        chips.addView(chip, params);
    }
    private void revealSelectedChip() {
        for (Chip chip : chipViews) {
            if (chip.id != selected) continue;
            // Scroll only as far as needed, leaving a fully visible selection where it was tapped.
            if (sidebarWidth > 0) {
                int top = Math.max(chip.getBottom() - chipRail.getHeight(), chipRail.getScrollY());
                chipRail.scrollTo(0, Math.min(chip.getTop(), top));
            } else {
                int left = Math.max(chip.getRight() - chipRail.getWidth(), chipRail.getScrollX());
                chipRail.scrollTo(Math.min(chip.getLeft(), left), 0);
            }
            return;
        }
    }
    private void render() {
        if (details != null) details.bind(theme, detailTask, data.ownerName(detailTask.owner), status, busy);
        boolean failed = !Format.isProgress(status);
        noticeCard.setVisibility(failed ? VISIBLE : GONE);
        if (failed) {
            notice.setText(status);
            theme.styleText(notice, 14, 400, "error");
            GradientDrawable card = background(
                blend(theme.color("surface"), theme.color("error"), theme.isDark() ? .20f : .10f), 14, false);
            card.setStroke(Math.max(1, px(1)), blend(theme.color("surface"), theme.color("error"), .35f));
            noticeCard.setBackground(card);
            retryButton.setEnabled(!busy);
        }
        renderRows();
        renderPrompt();
    }
    private int tint(int id) {
        int[] colors = {0xff81b3e8, 0xffb69adf, 0xff7cc7ad, 0xffe4ae77, 0xffdf91aa, 0xff83c5d3};
        return colors[Math.floorMod(id, colors.length)];
    }
    static int blend(int base, int overlay, float amount) {
        return Color.rgb((int) (Color.red(base) * (1 - amount) + Color.red(overlay) * amount),
            (int) (Color.green(base) * (1 - amount) + Color.green(overlay) * amount),
            (int) (Color.blue(base) * (1 - amount) + Color.blue(overlay) * amount));
    }
    /** A people-rail chip that owns its views, so selection restyles instead of rebuilding the rail. */
    private final class Chip extends LinearLayout {
        final int id;
        private final String name, image;
        private final TextView label, total, check;
        private final MemberAvatar avatar;
        Chip(int id, String name, String image) {
            super(TaskBoard.this.getContext());
            this.id = id; this.name = name; this.image = image;
            setOrientation(HORIZONTAL); setGravity(Gravity.CENTER_VERTICAL);
            boolean sidebar = sidebarWidth > 0;
            int size = px(sidebar ? 36 : 32);
            avatar = new MemberAvatar(getContext(), theme);
            addView(avatar, new LayoutParams(size, size));
            label = text(name, sidebar ? 16 : 15, 500, "onSurface");
            label.setMaxLines(sidebar ? 2 : 1); label.setEllipsize(TextUtils.TruncateAt.END);
            label.setPadding(px(8), 0, px(4), 0);
            if (!sidebar) label.setMaxWidth(px(144));
            addView(label, sidebar ? new LayoutParams(0, LayoutParams.WRAP_CONTENT, 1)
                : new LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT));
            check = text("✓", 16, 600, "onPrimaryContainer");
            check.setGravity(Gravity.CENTER);
            addView(check, new LayoutParams(px(18), LayoutParams.WRAP_CONTENT));
            total = text("", 14, 600, "onSurfaceVariant");
            total.setGravity(Gravity.CENTER); total.setMinWidth(px(24)); total.setSingleLine(true);
            addView(total, new LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT));
            for (TextView child : new TextView[]{label, check, total})
                child.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
            setMinimumHeight(px(sidebar ? 56 : 48));
            setPadding(px(8), px(6), px(8), px(6));
            setFocusable(true);
            setOnClickListener(v -> {
                if (selected == id) { revealSelectedChip(); return; }
                invalidateActions();
                selected = id;
                selection.accept(id);
                automatic = false;
                render();
                fadeList();
            });
            applyPhoto();
        }
        void applyPhoto() {
            avatar.bind(id == 0 ? "?" : name, image.isEmpty() ? null : photos.get(image));
        }
        void updateCount(int count) {
            total.setText(String.valueOf(count));
            setContentDescription(Format.chipDescription(name, count, id == selected));
        }
        void apply(boolean active) {
            setSelected(active);
            setBackground(theme.tappableRow(active));
            label.setTextColor(theme.color(active ? "onPrimaryContainer" : "onSurface"));
            total.setTextColor(theme.color(active ? "onPrimaryContainer" : "onSurfaceVariant"));
            check.setVisibility(active ? VISIBLE : INVISIBLE);
        }
    }
    private void renderRows() {
        if (adapter == null) return;
        List<Object> items = new ArrayList<>();
        TimeZone zone = TimeZone.getDefault();
        groups = new AgendaGroups(data == null ? Collections.emptyList() : data.tasks,
            mode, selected, System.currentTimeMillis(), zone);
        date.setTimeZone(zone); time.setTimeZone(zone);
        renderChips(groups);
        String name = data == null ? "User " + selected : data.ownerName(selected);
        boolean family = mode == AgendaGroups.Mode.FAMILY;
        filterText.setText(Format.filterTitle(selected, name) + (family ? " · Today" : ""));
        List<AgendaGroups.Assignee> owners = family && selected == -1 && data != null
            ? groups.byAssignee(data) : Collections.emptyList();
        boolean columns = familyColumns != null && owners.size() > 1;
        taskList.setVisibility(columns ? GONE : VISIBLE);
        if (familyColumns != null) familyColumns.bind(columns ? owners : Collections.emptyList());
        badge.setVisibility(automatic && selected > 0 ? VISIBLE : GONE);
        boolean week = mode == AgendaGroups.Mode.WEEK && data != null;
        weekStrip.setVisibility(week ? VISIBLE : GONE);
        boolean hasTasks = !groups.sections.isEmpty();
        if (data == null) {
            // Placeholder rows while the first snapshot loads; a failure leaves the notice to speak for itself.
            boolean loading = busy || Format.isProgress(status);
            summary.setText(loading ? "Loading your circle…" : "No tasks loaded");
            summary.setContentDescription(loading ? "Loading your circle…"
                : "Connect your Donetick account in Plugin Manager settings.");
            if (loading) for (int i = 0; i < 5; i++) items.add(SKELETON);
        } else {
            renderSummary();
            if (week) {
                AgendaGroups.Day day = groups.selectedDay(selectedDay);
                if (selectedDay != Long.MIN_VALUE && selectedDay != day.start) invalidateActions();
                selectedDay = day.start;
                weekStrip.bind(groups.week, day, zone);
                items.addAll(day.tasks);
                hasTasks = !day.tasks.isEmpty();
            } else if (groups.sections.isEmpty()) {
                items.add(new Empty(Format.emptyTitle(mode, selected), Format.emptyDetail(mode, selected, name)));
            } else if (owners.isEmpty()) {
                for (AgendaGroups.Section section : groups.sections) {
                    items.add(section);
                    if (!collapsed.contains(section.name)) items.addAll(section.tasks);
                }
            } else if (!columns) {
                for (AgendaGroups.Assignee owner : owners) {
                    items.add(owner);
                    items.addAll(owner.tasks);
                }
            }
        }
        actionHint.setVisibility(data != null && data.members.isEmpty() && hasTasks ? VISIBLE : GONE);
        adapter.bind(items);
    }
    private static final Object SKELETON = new Object();
    private static final class Empty {
        final String title, detail;
        Empty(String title, String detail) { this.title = title; this.detail = detail; }
    }

    /** Centered mark, heading and detail: an answer, not a blank list. */
    private final class EmptyView extends LinearLayout {
        private final TextView mark, title, detail;
        EmptyView() {
            super(TaskBoard.this.getContext());
            setOrientation(VERTICAL);
            setGravity(Gravity.CENTER_HORIZONTAL);
            setPadding(px(24), px(compact ? 32 : 56), px(24), px(compact ? 28 : 48));
            mark = text("✓", 30, 600, "primary");
            mark.setGravity(Gravity.CENTER);
            mark.setIncludeFontPadding(false);
            mark.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
            LayoutParams markParams = new LayoutParams(px(72), px(72));
            markParams.bottomMargin = px(18);
            addView(mark, markParams);
            title = text("", 22, 600, "onSurface");
            title.setGravity(Gravity.CENTER);
            addView(title);
            detail = text("", 14, 400, "onSurfaceVariant");
            detail.setGravity(Gravity.CENTER);
            detail.setPadding(0, px(8), 0, 0);
            addView(detail);
        }
        void bind(Empty empty) {
            mark.setBackground(background(blend(theme.color("surface"), theme.color("primary"),
                theme.isDark() ? .26f : .16f), 100, false));
            theme.styleText(mark, 30, 600, "primary");
            theme.styleText(title, 22, 600, "onSurface");
            theme.styleText(detail, 14, 400, "onSurfaceVariant");
            title.setText(empty.title);
            detail.setText(empty.detail);
            setContentDescription(empty.title + ". " + empty.detail);
        }
    }

    /** Row-shaped placeholders that breathe while the first snapshot loads. */
    private final class SkeletonRow extends FrameLayout {
        private final LinearLayout card;
        private final View title, meta, right;
        private ValueAnimator pulse;
        SkeletonRow() {
            super(TaskBoard.this.getContext());
            setPadding(0, 0, 0, px(8));
            card = line(HORIZONTAL);
            card.setGravity(Gravity.CENTER_VERTICAL);
            card.setPadding(px(compact ? 12 : 16), px(18), px(compact ? 12 : 16), px(18));
            card.setBackground(theme.raisedCard());
            int bar = placeholder();
            View dot = new View(getContext());
            dot.setBackground(background(bar, 100, false));
            LinearLayout.LayoutParams dotParams = new LinearLayout.LayoutParams(px(28), px(28));
            dotParams.rightMargin = px(12);
            card.addView(dot, dotParams);
            LinearLayout stack = line(VERTICAL);
            title = new View(getContext());
            title.setBackground(background(bar, 6, false));
            stack.addView(title, new LinearLayout.LayoutParams(px(compact ? 140 : 180), px(14)));
            meta = new View(getContext());
            meta.setBackground(background(bar, 6, false));
            LinearLayout.LayoutParams metaParams = new LinearLayout.LayoutParams(px(96), px(10));
            metaParams.topMargin = px(8);
            stack.addView(meta, metaParams);
            card.addView(stack, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1));
            right = new View(getContext());
            right.setBackground(background(bar, 6, false));
            card.addView(right, new LinearLayout.LayoutParams(px(64), px(12)));
            addView(card, new FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.WRAP_CONTENT));
            setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
        }
        /** Host themes differ in which container roles they publish, so fall back to the outline. */
        private int placeholder() {
            try { return theme.color("surfaceContainerHighest"); }
            catch (RuntimeException ignored) { return theme.color("outlineVariant"); }
        }
        void start(int position) {
            card.setAlpha(1f - Math.min(.5f, position * .12f));
            if (pulse != null) return;
            pulse = ValueAnimator.ofFloat(.45f, 1f);
            pulse.setDuration(900);
            pulse.setRepeatCount(ValueAnimator.INFINITE);
            pulse.setRepeatMode(ValueAnimator.REVERSE);
            pulse.addUpdateListener(a -> {
                float value = (Float) a.getAnimatedValue();
                title.setAlpha(value); meta.setAlpha(value); right.setAlpha(value);
            });
            pulse.start();
        }
        @Override protected void onDetachedFromWindow() {
            if (pulse != null) { pulse.cancel(); pulse = null; }
            super.onDetachedFromWindow();
        }
    }

    /** Same owner heading above a tablet column or inline on smaller displays. */
    private final class AssigneeHeading extends LinearLayout {
        private final MemberAvatar avatar = new MemberAvatar(getContext(), theme);
        private final TextView name = text("", 18, 600, "onSurface");
        private final TextView count = text("", 14, 600, "onSurfaceVariant");
        private AgendaGroups.Assignee owner;

        AssigneeHeading() {
            super(TaskBoard.this.getContext());
            setGravity(Gravity.CENTER_VERTICAL);
            setPadding(px(4), px(8), px(4), px(10));
            addView(avatar, new LayoutParams(px(36), px(36)));
            name.setMaxLines(2); name.setEllipsize(TextUtils.TruncateAt.END);
            name.setPadding(px(10), 0, px(8), 0);
            addView(name, new LayoutParams(0, LayoutParams.WRAP_CONTENT, 1));
            count.setGravity(Gravity.CENTER);
            count.setMinWidth(px(30));
            count.setPadding(px(8), px(4), px(8), px(4));
            count.setBackground(theme.rowBackground());
            addView(count);
            name.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
            count.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
            if (android.os.Build.VERSION.SDK_INT >= 28) setAccessibilityHeading(true);
        }
        void bind(AgendaGroups.Assignee owner) {
            this.owner = owner;
            name.setText(owner.name);
            count.setText(String.valueOf(owner.tasks.size()));
            setContentDescription(Format.chipDescription(owner.name, owner.tasks.size(), false));
            applyPhoto();
        }
        void applyPhoto() {
            avatar.bind(owner.id == 0 ? "?" : owner.name, owner.image.isEmpty() ? null : photos.get(owner.image));
        }
    }

    /** Keep each member's list and both scroll axes in place across refreshes. */
    private final class FamilyColumns extends HorizontalScrollView {
        private final LinearLayout strip = line(HORIZONTAL);
        private final Map<Integer, Column> columns = new HashMap<>();
        private int bottomInset;

        FamilyColumns() {
            super(TaskBoard.this.getContext());
            addView(strip, new FrameLayout.LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.MATCH_PARENT));
        }
        private final class Column extends LinearLayout {
            final AssigneeHeading heading = new AssigneeHeading();
            final TaskAdapter rows = new TaskAdapter(true);
            final ListView list = createList(rows, null);

            Column() {
                super(TaskBoard.this.getContext());
                setOrientation(VERTICAL);
                addView(heading, new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT));
                addView(list, new LayoutParams(LayoutParams.MATCH_PARENT, 0, 1));
                list.setPadding(0, 0, 0, bottomInset);
            }
        }
        void bind(List<AgendaGroups.Assignee> owners) {
            setVisibility(owners.isEmpty() ? GONE : VISIBLE);
            Set<Integer> active = new HashSet<>();
            for (int i = 0; i < owners.size(); i++) {
                AgendaGroups.Assignee owner = owners.get(i);
                active.add(owner.id);
                Column column = columns.computeIfAbsent(owner.id, id -> new Column());
                if (strip.getChildAt(i) != column) {
                    strip.removeView(column);
                    strip.addView(column, i, new LinearLayout.LayoutParams(0, LayoutParams.MATCH_PARENT));
                }
                column.heading.bind(owner);
                column.rows.bind(owner.tasks);
            }
            columns.keySet().retainAll(active);
            if (strip.getChildCount() > owners.size())
                strip.removeViews(owners.size(), strip.getChildCount() - owners.size());
        }
        @Override protected void onMeasure(int widthSpec, int heightSpec) {
            int width = familyColumnWidth(theme, MeasureSpec.getSize(widthSpec), strip.getChildCount());
            boolean rtl = getLayoutDirection() == LAYOUT_DIRECTION_RTL;
            for (int i = 0; i < strip.getChildCount(); i++) {
                LinearLayout.LayoutParams params = (LinearLayout.LayoutParams) strip.getChildAt(i).getLayoutParams();
                params.width = width;
                // Relative margins have already been resolved by the time this pass runs.
                int gap = i == 0 ? 0 : px(12);
                params.setMargins(rtl ? 0 : gap, 0, rtl ? gap : 0, 0);
            }
            super.onMeasure(widthSpec, heightSpec);
        }
        void updatePhotos() {
            for (Column column : columns.values()) column.heading.applyPhoto();
        }
        void setBottomInset(int inset) {
            bottomInset = inset;
            for (Column column : columns.values()) column.list.setPadding(0, 0, 0, inset);
        }
    }

    /** Native ListView recycling: only visible rows allocate views and format dates. */
    private final class TaskAdapter extends BaseAdapter {
        private List<?> items = Collections.emptyList();
        private final boolean column;
        TaskAdapter(boolean column) { this.column = column; }
        void bind(List<?> items) {
            this.items = items;
            notifyDataSetChanged();
        }
        @Override public int getCount() { return items.size(); }
        @Override public Object getItem(int position) { return items.get(position); }
        @Override public boolean hasStableIds() { return true; }
        @Override public long getItemId(int position) {
            Object item = getItem(position);
            if (item instanceof TaskData.Task) return ((TaskData.Task) item).id;
            if (item instanceof AgendaGroups.Assignee) return (1L << 32) + ((AgendaGroups.Assignee) item).id;
            if (item instanceof AgendaGroups.Section) return -2L - Arrays.asList(AgendaGroups.NAMES).indexOf(
                ((AgendaGroups.Section) item).name);
            return -10L - position;
        }
        @Override public int getViewTypeCount() { return 5; }
        @Override public int getItemViewType(int position) {
            Object item = getItem(position);
            if (item instanceof TaskData.Task) return 1;
            if (item == SKELETON) return 2;
            if (item instanceof AgendaGroups.Assignee) return 4;
            return item instanceof Empty ? 3 : 0;
        }
        @Override public boolean areAllItemsEnabled() { return false; }
        @Override public boolean isEnabled(int position) { return getItem(position) instanceof AgendaGroups.Section; }
        @Override public View getView(int position, View recycled, android.view.ViewGroup parent) {
            Object item = getItem(position);
            if (item == SKELETON) {
                SkeletonRow row = recycled instanceof SkeletonRow ? (SkeletonRow) recycled : new SkeletonRow();
                row.start(position);
                return row;
            }
            if (item instanceof Empty) {
                EmptyView view = recycled instanceof EmptyView ? (EmptyView) recycled : new EmptyView();
                view.bind((Empty) item);
                return view;
            }
            if (item instanceof AgendaGroups.Assignee) {
                AssigneeHeading heading = recycled instanceof AssigneeHeading
                    ? (AssigneeHeading) recycled : new AssigneeHeading();
                heading.bind((AgendaGroups.Assignee) item);
                return heading;
            }
            if (!(item instanceof TaskData.Task)) {
                TextView heading = recycled instanceof TextView ? (TextView) recycled : text("", 16, 600, "onSurface");
                AgendaGroups.Section section = (AgendaGroups.Section) item;
                String label = section.name;
                int count = section.tasks.size();
                boolean folded = collapsed.contains(label);
                heading.setTextColor(theme.color(Format.OVERDUE.equals(label) ? "error" : "onSurface"));
                heading.setText((folded ? "▸  " : "▾  ") + label + "  ·  " + count);
                heading.setContentDescription(label + ", " + Format.counts(count, 0)
                    + (folded ? ", collapsed. Tap to expand" : ", expanded. Tap to collapse"));
                if (android.os.Build.VERSION.SDK_INT >= 28) heading.setAccessibilityHeading(true);
                heading.setGravity(Gravity.START | Gravity.CENTER_VERTICAL);
                heading.setMinHeight(px(48));
                heading.setPadding(px(4), px(8), 0, px(8));
                return heading;
            }
            TaskRow row = recycled instanceof TaskRow ? (TaskRow) recycled : new TaskRow(column);
            boolean first = position == 0 || !(getItem(position - 1) instanceof TaskData.Task);
            boolean last = position + 1 == getCount() || !(getItem(position + 1) instanceof TaskData.Task);
            TaskData.Task task = (TaskData.Task) item;
            String owner = selected == -1 && !column ? data.ownerName(task.owner) : "";
            row.bind(task, first, last, Format.taskDetails(task.due, groups, date, time, owner),
                Format.lateFor(task.due, groups.now));
            return row;
        }
    }

    private final class TaskRow extends FrameLayout {
        private final GradientDrawable surface = theme.raisedCard();
        private final LinearLayout card = line(HORIZONTAL);
        private final TextView name, when;
        private final LinearLayout actions;
        private final Button complete, skip;
        private TaskData.Task task;

        TaskRow(boolean column) {
            super(TaskBoard.this.getContext());
            card.setGravity(Gravity.CENTER_VERTICAL);
            int inset = px(compact || column ? 14 : theme.inset());
            card.setPadding(inset, px(12), inset, px(column ? 10 : 12));
            card.setMinimumHeight(px(64));
            int ink = theme.color("onSurface");
            card.setBackground(new RippleDrawable(ColorStateList.valueOf(
                Color.argb(28, Color.red(ink), Color.green(ink), Color.blue(ink))), surface, null));
            card.setFocusable(true);
            card.setOnClickListener(v -> showDetails(task));
            LinearLayout title = line(VERTICAL);
            name = text("", column ? 18 : compact ? 19 : 21, 600, "onSurface");
            name.setMaxLines(3); name.setEllipsize(TextUtils.TruncateAt.END);
            title.addView(name);
            when = text("", 14, 400, "onSurfaceVariant");
            when.setPadding(0, px(3), 0, 0);
            when.setMaxLines(2); when.setEllipsize(TextUtils.TruncateAt.END);
            title.addView(when);
            card.addView(title, new LinearLayout.LayoutParams(0, LayoutParams.WRAP_CONTENT, 1));

            actions = line(HORIZONTAL);
            actions.setGravity(Gravity.CENTER_VERTICAL | Gravity.END);
            complete = taskButton("Complete", false);
            skip = taskButton("Skip", true);
            actions.addView(skip);
            LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT);
            params.setMarginStart(px(8));
            actions.addView(complete, params);
            if (column || stackActions) {
                actions.setPadding(0, px(column ? 6 : 10), 0, 0);
                title.addView(actions, new LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT));
            } else {
                actions.setPaddingRelative(px(16), 0, 0, 0);
                card.addView(actions);
            }
            addView(card, new FrameLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT));
        }

        private Button taskButton(String label, boolean secondary) {
            Button control = new Button(getContext());
            theme.stylePill(control, !secondary);
            control.setText(label);
            int width = px(secondary ? 60 : 116);
            control.setMinWidth(width); control.setMinimumWidth(width);
            control.setMinHeight(px(48)); control.setMinimumHeight(px(48));
            int inset = px(secondary ? 10 : 18);
            control.setPadding(inset, px(8), inset, px(8));
            control.setOnClickListener(v -> confirm(task, secondary));
            return control;
        }

        void bind(TaskData.Task task, boolean first, boolean last, String details, String late) {
            this.task = task;
            // Keep each date group together without giving up ListView's row recycling.
            float top = px(first ? theme.radiusCard() : 6), bottom = px(last ? theme.radiusCard() : 6);
            surface.setCornerRadii(new float[]{top, top, top, top, bottom, bottom, bottom, bottom});
            setPadding(0, 0, 0, px(last ? 6 : 3));
            boolean submitting = actionBusy && activeTask == task.id;
            String progress = activeSkip ? "Skipping…" : "Completing…";
            setAccessibilityLiveRegion(submitting ? ACCESSIBILITY_LIVE_REGION_POLITE : ACCESSIBILITY_LIVE_REGION_NONE);
            name.setText(task.name);
            SpannableStringBuilder meta = new SpannableStringBuilder();
            if (!late.isEmpty()) {
                meta.append(late, new ForegroundColorSpan(theme.color("error")), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                if (!details.isEmpty()) meta.append("  ·  ");
            }
            meta.append(details);
            card.setContentDescription("Task details, " + task.name + (meta.length() == 0 ? "" : ", " + meta));
            when.setText(meta);
            when.setVisibility(meta.length() == 0 ? GONE : VISIBLE);

            actions.setVisibility(data.eligibleActors(task, selected).isEmpty() ? GONE : VISIBLE);
            bindButton(complete, submitting && !activeSkip ? progress : "Complete", submitting && activeSkip);
            bindButton(skip, submitting && activeSkip ? progress : "Skip", submitting && !activeSkip);
        }

        private void bindButton(Button control, String label, boolean hidden) {
            control.setVisibility(hidden ? GONE : VISIBLE);
            control.setText(label);
            control.setEnabled(!actionBusy);
            control.setAlpha(control.isEnabled() || activeTask == task.id ? 1f : .45f);
            control.setContentDescription(label + " " + task.name);
        }
    }
}
