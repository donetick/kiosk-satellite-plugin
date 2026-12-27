// SPDX-License-Identifier: Apache-2.0
package com.donetick.kiosk;

import android.app.Dialog;
import android.content.Context;
import android.os.Handler;
import android.view.View;
import java.util.*;
import java.util.concurrent.RejectedExecutionException;
import java.util.function.Consumer;
import java.util.function.Supplier;
import me.jxl.kiosk.plugins.*;
import com.donetick.kiosk.DonetickPlugin.Session;

/** Owns the personal view independently of the board's selected task, filters and visibility. */
final class SpaceController implements PluginViewFactory {
    static final String KEY = "space";
    private final Handler main;
    private final Supplier<Session> current;
    private final Consumer<Session> publish, refresh;
    private final Runnable requestRefresh;
    private final TaskAction.Context identity = new TaskAction.Context();
    private MySpaceView view;
    private KsTheme theme;
    private KsViewContext context;
    private Session account;
    private Map<String, Object> expectedUser;
    private boolean shown;
    private String profile = "", storeMessage = "", issue = "";
    private int member = -1;
    private TaskData requested;
    private Rewards rewards;
    private Dialog dialog;
    private TaskAction task;
    private Rewards.Item choice;
    private TaskData.Person claimant;

    SpaceController(Handler main, Supplier<Session> current, Consumer<Session> publish,
                    Consumer<Session> refresh, Runnable retry) {
        this.main = main;
        this.current = current;
        this.publish = publish;
        this.refresh = refresh;
        this.requestRefresh = retry;
    }

    @Override public View create(Context ctx, KsTheme theme, KsViewContext context) {
        stop();
        this.theme = theme;
        this.context = context;
        view = new MySpaceView(ctx, theme, this::complete, this::redeem, this::retry);
        return view;
    }

    @Override public void onShow(View v, List<String> args) {
        if (v != view) return;
        shown = true;
        expectedUser = null;
        update(current.get());
    }

    @Override public void onUserChanged(View v, Map<String, Object> user) {
        if (v != view) return;
        reset();
        // A host may deliver the event before activeUser reflects it. Never restore the old user.
        expectedUser = user == null ? Collections.emptyMap() : new HashMap<>(user);
        update(current.get());
    }

    @Override public void onLayoutChanged(View v, KsViewContext context) {
        if (v != view) return;
        this.context = context;
        update(current.get());
    }

    @Override public void onThemeChanged(View v, KsTheme theme) {
        if (v != view) return;
        dismiss();
        this.theme = theme;
        view.restyle(theme);
    }

    @Override public void onAction(View v, String id) {
        if (v == view && shown && "refresh".equals(id)) retry();
    }

    private void retry() {
        issue = "";
        requestRefresh.run();
    }

    @Override public void onHide(View v) {
        if (v != view) return;
        shown = false;
        reset();
    }

    @Override public void onDestroy(View v) {
        if (v == view) stop();
    }

    void stop() {
        shown = false;
        reset();
        view = null;
        expectedUser = null;
        context = null;
        theme = null;
    }

    private void reset() {
        identity.invalidate();
        dismiss();
        if (view != null) view.clear();
        account = null;
        profile = issue = storeMessage = "";
        member = -1;
        requested = null;
        rewards = null;
    }

    void update(Session session) {
        if (view == null || !shown || session == null || current.get() != session) return;
        Map<String, Object> user = context.activeUser();
        String id = FaceFocus.nonGuestId(user);
        int mapped = session.focus.personalOwner(user);
        if (expectedUser != null) {
            if (!id.equals(FaceFocus.nonGuestId(expectedUser)) || mapped != session.focus.personalOwner(expectedUser))
                return;
            expectedUser = null;
        }
        if (account != session || !profile.equals(id) || member != mapped) {
            reset();
            account = session;
            profile = id;
            member = mapped;
        }
        TaskData data = session.data;
        boolean writing = session.acting.get();
        boolean live = data != null && session.status.isEmpty() && (!session.actionNeedsRefresh || writing);
        TaskData.Person person = live ? data.member(member) : null;
        boolean busy = writing || session.manualRefresh.get();
        String message = issue;
        if (profile.isEmpty()) message = "Switch to a linked Kiosk profile to see your tasks and rewards.";
        else if (member <= 0) message = "Link your Home Assistant person to a Donetick member in plugin settings.";
        else if (!live) message = session.status.isEmpty() ? "Updating My Space…" : session.status;
        else if (person == null) message = "This profile needs an active Donetick member. Check the mapping.";
        else if (message.isEmpty() && session.manualRefresh.get()) message = "Refreshing…";

        if (person == null) {
            requested = null;
            rewards = null;
        } else if (requested != data && !busy) {
            requested = data;
            loadRewards(session, data, member, identity.revision());
        }
        if (dialog != null && (person == null || busy || (task != null
                ? !task.canSubmit(identity, data, member, member) : !validChoice(person)))) dismiss();
        DailyProgress progress = session.progressFor == data ? session.progress : null;
        boolean canRetry = !busy && session.client != null && member > 0
            && (!issue.isEmpty() || !Format.isProgress(session.status) || (live && person == null));
        view.update(new SpaceState(data, person, person == null ? null : session.photos.get(person.image),
            person == null ? null : progress, rewards, message, storeMessage, busy, canRetry, session.allowRedemption));
    }

    private void loadRewards(Session session, TaskData data, int owner, long revision) {
        storeMessage = rewards == null ? "Loading rewards…" : "";
        session.rewardsWorker.execute(() -> {
            if (!current(session, revision) || session.data != data) return;
            Rewards loaded;
            try { loaded = session.client.fetchRewards(owner); }
            catch (Exception unavailable) { loaded = null; }
            Rewards result = loaded;
            main.post(() -> {
                if (!current(session, revision) || requested != data || session.data != data) return;
                rewards = result;
                storeMessage = result == null
                    ? "Rewards unavailable. Check rewards:read and the Donetick version." : "";
                update(session);
            });
        });
    }

    private void dismiss() {
        if (dialog != null) dialog.dismiss();
        dialog = null;
        choice = null;
        claimant = null;
        task = null;
    }

    private void confirm(Dialog confirmation) {
        dialog = confirmation;
        confirmation.setOnDismissListener(ignored -> { if (dialog == confirmation) dismiss(); });
        confirmation.show();
    }

    private boolean interactive() {
        return shown && view != null && view.isShown() && account != null && current.get() == account
            && member > 0 && profile.equals(FaceFocus.nonGuestId(context.activeUser()))
            && account.focus.personalOwner(context.activeUser()) == member && account.status.isEmpty()
            && !account.acting.get() && !account.actionNeedsRefresh && !account.manualRefresh.get()
            && account.data != null && account.data.member(member) != null;
    }

    private void complete(TaskData.Task selected) {
        if (dialog != null || !interactive()) return;
        TaskData data = account.data;
        if (!data.canAct(selected, member, member)) return;
        task = new TaskAction(identity, data, selected, member, false);
        TaskData.Person person = data.member(member);
        confirm(new TaskConfirmation(view, theme, task, Collections.singletonList(person), person,
            account.photos, actor -> submit()));
    }

    private boolean validChoice(TaskData.Person person) {
        return choice != null && account.allowRedemption && rewards != null && rewards.canRequest(person, choice)
            && claimant.name.equals(person.name) && claimant.balance.equals(person.balance);
    }

    private void redeem(Rewards.Item item) {
        if (dialog != null || !interactive()) return;
        TaskData.Person person = account.data.member(member);
        if (!account.allowRedemption || rewards == null || !rewards.canRequest(person, item)) return;
        choice = item;
        claimant = person;
        confirm(new RewardConfirmation(view, theme, person, item, this::submit));
    }

    private boolean current(Session session, long revision) {
        return current.get() == session && identity.revision() == revision;
    }

    private void submit() {
        if (!interactive() || dialog == null) return;
        Session session = account;
        int actor = member;
        TaskAction action = task;
        Rewards.Item item = choice;
        TaskData.Person person = session.data.member(actor);
        long revision = identity.revision();
        if (action != null ? !action.canSubmit(identity, session.data, actor, actor) : !validChoice(person)) return;
        dismiss();
        if (!session.acting.compareAndSet(false, true)) return;
        if (item != null) {
            requested = null;
            rewards = null;
            storeMessage = "Checking reward…";
        }
        session.activeTask = action == null ? -1 : action.task.id;
        session.activeSkip = false;
        issue = "";
        publish.accept(session);
        try {
            session.worker.execute(() -> {
                try { send(session, revision, person, action, item); }
                finally {
                    session.acting.set(false);
                    publish.accept(session);
                }
            });
        } catch (RejectedExecutionException stopped) { session.acting.set(false); }
    }

    private void send(Session session, long revision, TaskData.Person person, TaskAction action, Rewards.Item item) {
        int actor = person.id;
        if (!current(session, revision)) return;
        // A poll may have run while the confirmation was open or waiting in the queue.
        TaskData.Person latest = session.data.member(actor);
        if (!session.status.isEmpty() || latest == null || !latest.name.equals(person.name)
                || (action != null && !action.canSubmit(identity, session.data, actor, actor))) {
            report(session, revision, "Tasks changed. Refresh and confirm again.", false, true);
            return;
        }
        if (item != null) {
            boolean available;
            try { available = session.client.stillAvailable(item, person); }
            catch (Exception unavailable) {
                report(session, revision, "Couldn’t check this reward. Refresh and try again.", false, true);
                return;
            }
            if (!available || !person.balance.equals(latest.balance)) {
                report(session, revision, "Reward or points changed. Check the updated store.", false, true);
                refresh.accept(session);
                return;
            }
        }
        if (!current(session, revision)) return;
        session.actionNeedsRefresh = true;
        session.card.update(null);
        try {
            if (item == null) {
                TaskAction.Result result = session.client.act(action.task.id, actor, false);
                report(session, revision, result.heading(person.name) + " · " + action.task.name,
                    result == TaskAction.Result.COMPLETED, false);
            } else {
                boolean approved = session.client.redeem(item, actor) == Rewards.Status.APPROVED;
                report(session, revision, (approved ? "Redeemed · " : "Awaiting approval · ") + item.name,
                    approved, false);
            }
        } catch (DonetickClient.Rejected denied) {
            report(session, revision, denied.getMessage(), false, true);
        } catch (Exception uncertain) {
            report(session, revision, item == null ? "Check Donetick before completing this task again."
                : "Check My redemptions before requesting this reward again.", false, true);
        }
        // Even if the profile changed after sending, reconcile the shared session. Never replay a POST.
        refresh.accept(session);
    }

    private void report(Session session, long revision, String text, boolean celebrate, boolean error) {
        main.post(() -> {
            if (!current(session, revision) || !shown) return;
            if (error) issue = text;
            else view.feedback(text, celebrate);
        });
    }
}
