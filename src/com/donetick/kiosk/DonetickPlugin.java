// SPDX-License-Identifier: Apache-2.0
package com.donetick.kiosk;

import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.view.View;
import android.content.Context;
import java.io.InputStream;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.BooleanSupplier;
import me.jxl.kiosk.plugins.*;

public final class DonetickPlugin implements KioskPlugin {
    private final Handler main = new Handler(Looper.getMainLooper());
    private final TaskScreensaver screensaver = new TaskScreensaver();
    private volatile PluginHost host;
    private volatile Session session;
    private final SpaceController space = new SpaceController(main, () -> session, this::publish,
        this::refresh, () -> executeSafe("refresh"));
    private TaskBoard board; // main thread only
    private volatile Bitmap mascot;
    private volatile boolean visible;
    private final AtomicBoolean opening = new AtomicBoolean();
    private volatile int selected = -1;

    static final class Session {
        final ScheduledExecutorService worker = Executors.newSingleThreadScheduledExecutor();
        final ExecutorService imageWorker = Executors.newSingleThreadExecutor();
        // Optional history never holds up a refresh or write. Queue only the newest follow-up.
        final ExecutorService historyWorker = latestOnly(), rewardsWorker = latestOnly();
        private static ExecutorService latestOnly() {
            return new ThreadPoolExecutor(1, 1, 0, TimeUnit.SECONDS,
                new ArrayBlockingQueue<>(1), new ThreadPoolExecutor.DiscardOldestPolicy());
        }
        final AtomicBoolean imagesQueued = new AtomicBoolean();
        final AtomicBoolean manualRefresh = new AtomicBoolean();
        final AtomicBoolean acting = new AtomicBoolean();
        final TaskAction.Context actionContext = new TaskAction.Context();
        boolean quickAdd, quickAddPoints, allowRedemption;
        volatile String actionError = "";
        volatile boolean actionNeedsRefresh;
        int activeTask = -1; // main thread only
        boolean activeSkip;
        DashboardCard card;
        void cancel() {
            if (card != null) card.close();
            worker.shutdownNow(); imageWorker.shutdownNow(); historyWorker.shutdownNow(); rewardsWorker.shutdownNow();
        }
        final Map<String, Bitmap> photos = new ConcurrentHashMap<>();
        volatile TaskData data;
        volatile String status = Format.LOADING;
        DonetickClient client;
        TaskCache cache;
        TaskData listedChoices; // main thread only
        TaskData progressFor; // main thread only
        DailyProgress progress;
        FaceFocus focus;
        FaceSwitch faceSwitch; // main thread only
        boolean faceEventSeen;
        Runnable faceTimer;

        void showProgress(TaskBoard board) {
            if (progressFor != data || !status.isEmpty()) {
                progressFor = null;
                progress = null;
            }
            board.updateProgress(acting.get() || actionNeedsRefresh ? null : progress);
        }

        SyncStatus boardStatus() {
            return new SyncStatus(status, actionError, actionNeedsRefresh, manualRefresh.get(), client != null);
        }
    }
    static final String VIEW_KEY = "tasks";
    static final String VIEW_ID = "donetick/" + VIEW_KEY;

    @Override public void start(PluginHost host, Map<String, Object> settings) {
        this.host = host;
        try {
            host.registerView(VIEW_KEY, new BoardFactory());
            host.registerView(SpaceController.KEY, space);
        } catch (UnsupportedOperationException | LinkageError olderHost) {
            host.status("Plugin views need Kiosk Satellite 2026.12.29 or later.", true);
        }
        configure(settings);
        if (Boolean.TRUE.equals(settings.get("showOnStart"))) show();
    }

    private void loadMascot(PluginHost source) {
        try (InputStream stream = source.openAsset("icon.png")) {
            Bitmap image = BitmapFactory.decodeStream(stream);
            if (image == null) return;
            main.post(() -> {
                if (host != source) return;
                mascot = image;
                if (board != null) board.setMascot(image);
            });
        } catch (Exception | LinkageError ignored) { /* Text alone works on hosts without assets. */ }
    }

    /** Builds the board inside the shared KS view shell. Every callback runs on the main thread. */
    private final class BoardFactory implements PluginViewFactory {
        @Override public View create(Context context, KsTheme theme, KsViewContext viewContext) {
            if (board != null) board.invalidateActions();
            TaskBoard view = new TaskBoard(context, theme, viewContext, selected,
                AgendaGroups.Mode.fromTab(viewContext.activeTab()),
                owner -> manualSelection(owner), () -> executeSafe("refresh"),
                DonetickPlugin.this::suggestedMember, DonetickPlugin.this::act);
            board = view;
            view.setMascot(mascot);
            Session s = session;
            if (s != null) {
                if (s.focus.profiles) s.faceSwitch.profile(view.activeUser());
                updateBoard(s);
                // Wait until attachment before offering a confirmation.
                view.post(() -> { if (board == view) syncFace(s); });
            }
            return view;
        }
        @Override public void onThemeChanged(View view, KsTheme theme) { ((TaskBoard) view).restyle(theme); }
        @Override public void onUserChanged(View view, Map<String, Object> user) {
            if (board != view) return;
            board.invalidateActions();
            Session s = session;
            if (s != null && (s.faceSwitch.profile(user) || s.quickAdd)) updateBoard(s);
        }
        @Override public void onLayoutChanged(View view, KsViewContext viewContext) {
            ((TaskBoard) view).setViewContext(viewContext);
        }
        @Override public void onTabSelected(View view, String tabId) {
            ((TaskBoard) view).setMode(AgendaGroups.Mode.fromTab(tabId));
        }
        @Override public void onAction(View view, String actionId) {
            if (board != view) return;
            if ("refresh".equals(actionId)) executeSafe("refresh");
            Session s = session;
            if ("quickAdd".equals(actionId) && s != null && s.quickAdd && faceInteractive())
                board.quickAdd(s.actionContext, s.quickAddPoints, task -> add(s, task));
        }
        @Override public boolean onBack(View view) {
            return board == view && board.closeDetails();
        }
        @Override public void onShow(View view, List<String> args) {
            if (board != view) return;
            visible = true;
            opening.set(false);
            Session s = session;
            if (s != null) {
                boolean linked = args != null && !args.isEmpty();
                board.cancelLink();
                boolean changed = s.focus.profiles && s.faceSwitch.profile(board.activeUser());
                if (changed || linked) board.invalidateActions();
                if (changed || linked || s.quickAdd) updateBoard(s);
                syncFace(s);
                // The host can deliver a new link to an already mounted board.
                if (linked) board.openLink(args);
            }
        }
        @Override public void onHide(View view) {
            if (board != view) return;
            visible = false;
            board.invalidateActions();
            dismissFacePrompt();
        }
        @Override public void onDestroy(View view) {
            if (board == view) {
                board.invalidateActions();
                board = null; visible = false; dismissFacePrompt();
            }
        }
    }
    @Override public void configure(Map<String, Object> settings) {
        Session old = session;
        Session next = new Session();
        next.quickAdd = Boolean.TRUE.equals(settings.get("quickAdd"));
        next.quickAddPoints = next.quickAdd && Boolean.TRUE.equals(settings.get("quickAddPoints"));
        next.allowRedemption = Boolean.TRUE.equals(settings.get("allowRedemption"));
        next.focus = new FaceFocus(settings);
        next.faceSwitch = new FaceSwitch(next.focus);
        PluginHost source = host;
        Object value = settings.get("refreshSeconds");
        double raw = value instanceof Number ? ((Number) value).doubleValue() : 60;
        long seconds = Double.isFinite(raw) ? (long) Math.max(30, Math.min(3600, raw)) : 60;
        next.card = new DashboardCard(source, next.focus, seconds, main::postDelayed);
        session = next;
        screensaver.configure(source, Boolean.TRUE.equals(settings.get("screensaver"))
            ? now -> TaskScreensaver.summary(next.status, next.data, next.acting.get() || next.actionNeedsRefresh,
                seconds, now, TimeZone.getDefault()) : null);
        selected = -1;
        if (old != null) {
            old.cancel();
            main.post(() -> cancelFaceTimer(old));
        }
        configureFaceFocus(next);
        // Settings can change while a view is mounted, without another create or show callback.
        if (next.focus.profiles) main.post(() -> {
            if (session == next && board != null) next.faceSwitch.profile(board.activeUser());
        });
        if (source != null && mascot == null) next.imageWorker.execute(() -> loadMascot(source));
        try {
            next.client = new DonetickClient(String.valueOf(settings.get("url")), String.valueOf(settings.get("token")));
        } catch (Exception e) { next.status = e.getMessage(); }
        // Host remembers choices across restarts; clear another account's names immediately.
        setOwnerChoices(null);
        publish(next);
        next.worker.execute(() -> {
            try {
                PluginHost h = host;
                if (h == null || session != next) return;
                String address = next.client == null ? String.valueOf(settings.get("url")) : next.client.base.toString();
                next.cache = new TaskCache(h.dataDirectory(), address, String.valueOf(settings.get("token")));
                TaskData cached = next.cache.load(); // Also discard another account's cache for invalid settings.
                if (cached != null && next.client != null && session == next) {
                    next.data = cached;
                    next.status = Format.REFRESHING;
                    publish(next);
                }
            } catch (Exception | LinkageError ignored) { /* Older hosts may lack private storage. */ }
        });
        if (next.client != null) {
            next.card.start();
            next.worker.scheduleWithFixedDelay(() -> refresh(next), 0, seconds, TimeUnit.SECONDS);
        }
    }
    private void configureFaceFocus(Session s) {
        PluginHost h = host;
        if (h == null) return;
        // Subscribe before requesting a snapshot; ignore it if an event arrives first.
        try {
            h.unsubscribe("vision.match");
            if (!s.focus.enabled) return;
            h.subscribe("vision.match");
            h.executeCommand("getVisionMatch", Collections.emptyMap(), (ok, data, error) -> {
                if (ok && data instanceof Map) {
                    Map<String, Object> state = new HashMap<>();
                    for (Map.Entry<?, ?> e : ((Map<?, ?>) data).entrySet())
                        if (e.getKey() instanceof String) state.put((String) e.getKey(), e.getValue());
                    main.post(() -> { if (session == s && !s.faceEventSeen) applyFace(s, state); });
                }
            });
        } catch (RuntimeException ignored) { /* Manual filtering still works if host access is unavailable. */ }
    }
    private void cancelFaceTimer(Session s) {
        if (s.faceTimer != null) main.removeCallbacks(s.faceTimer);
        s.faceTimer = null;
    }
    private boolean faceInteractive() { return visible && board != null && board.isShown(); }
    private void applyFace(Session s, Map<String, Object> state) {
        if (session != s || host == null || !s.focus.enabled) return;
        if (s.faceSwitch.observe(s.focus.person(state), SystemClock.elapsedRealtime(), faceInteractive())
                && board != null) board.invalidateActions();
        syncFace(s);
    }
    private void syncFace(Session s) {
        if (session != s || host == null) return;
        long now = SystemClock.elapsedRealtime();
        s.faceSwitch.advance(now, faceInteractive());
        if (selected != s.faceSwitch.selected) {
            if (board != null) board.filterChanged();
            selected = s.faceSwitch.selected;
            publish(s);
        }
        updateFacePrompt(s);
        cancelFaceTimer(s);
        long deadline = s.faceSwitch.nextDeadline(faceInteractive());
        if (deadline != Long.MAX_VALUE) {
            s.faceTimer = () -> syncFace(s);
            main.postDelayed(s.faceTimer, Math.max(1, deadline - now));
        }
    }
    private void updateFacePrompt(Session s) {
        if (board == null) return;
        String candidate = s.faceSwitch.pending;
        long version = s.faceSwitch.promptVersion;
        int owner = s.faceSwitch.pendingOwner();
        String name = s.data == null ? "User " + owner : s.data.ownerName(owner);
        board.switchPrompt(candidate, name, owner, s.faceSwitch.promptRemaining(SystemClock.elapsedRealtime()), () -> {
            if (session != s || host == null) return;
            s.faceSwitch.confirm(candidate, version, SystemClock.elapsedRealtime(), faceInteractive());
            syncFace(s);
        }, () -> {
            // Declining by hand is the same as letting the window run out: the filter stays put.
            if (session != s || host == null) return;
            dismissFacePrompt();
        });
    }
    private void dismissFacePrompt() {
        Session s = session;
        if (s == null) return;
        s.faceSwitch.dismiss();
        syncFace(s);
    }
    private void manualSelection(int owner) {
        selected = owner;
        Session s = session;
        if (s != null) {
            s.faceSwitch.manual(owner);
            syncFace(s);
        }
    }
    private int suggestedMember() {
        Session s = session;
        return s == null ? -1 : s.faceSwitch.suggestedMember(SystemClock.elapsedRealtime());
    }
    private void act(TaskAction action, int actor) {
        Session s = session;
        if (s == null) return;
        write(s, action.task.id, action.skip, actor, action.task.name,
            () -> action.canSubmit(s.actionContext, s.data, selected, actor),
            () -> s.client.act(action.task.id, actor, action.skip));
    }
    private void add(Session s, QuickAdd task) {
        write(s, 0, false, 0, task.name,
            () -> s.quickAdd && s.status.isEmpty() && task.canSubmit(s.data, s.quickAddPoints),
            () -> s.client.create(task));
    }
    private void write(Session s, int id, boolean skip, int actor, String title,
                       BooleanSupplier valid, Callable<TaskAction.Result> send) {
        if (session != s || s.client == null || s.actionNeedsRefresh || !faceInteractive()
                || !valid.getAsBoolean()
                || !s.acting.compareAndSet(false, true)) return;
        long revision = s.actionContext.revision();
        s.activeTask = id; s.activeSkip = skip;
        final TaskBoard actionBoard = board;
        actionBoard.actionBusy(true, id, skip);
        screensaver.refresh();
        try {
            s.worker.execute(() -> {
                try {
                    if (session != s || host == null || !visible) return;
                    if (s.actionContext.revision() != revision || !valid.getAsBoolean()) {
                        s.actionError = "The task or person changed. Check the board and confirm again.";
                        return;
                    }
                    String name = s.data.ownerName(actor);
                    s.actionError = "";
                    s.actionNeedsRefresh = true;
                    s.card.update(null);
                    try {
                        TaskAction.Result result = send.call();
                        main.post(() -> {
                            if (session == s && host != null && board == actionBoard && faceInteractive()
                                    && s.actionContext.revision() == revision)
                                actionBoard.actionSucceeded(title, name, result);
                        });
                    } catch (DonetickClient.Rejected denied) {
                        s.actionNeedsRefresh = false;
                        s.actionError = denied.getMessage();
                        if (s.status.isEmpty()) s.card.update(s.data);
                        return;
                    } catch (Exception error) {
                        // A timeout can follow a committed write. Read the latest state, never replay the POST.
                        s.actionError = id == 0
                            ? "Couldn’t confirm the new task. Check Donetick before adding it again."
                            : "Couldn’t confirm the action. Check the task before trying again.";
                    }
                    refresh(s);
                } finally {
                    s.acting.set(false);
                    publish(s);
                }
            });
        } catch (RejectedExecutionException ignored) { s.acting.set(false); publish(s); }
    }
    private void refresh(Session s) {
        if (session != s || host == null) return;
        try {
            TaskData fetched = s.client.fetch();
            if (session != s || host == null) return;
            s.data = fetched;
            s.actionNeedsRefresh = false;
            s.status = "";
            publish(s); // Show chores before waiting for photos.
            s.card.update(fetched);
            s.historyWorker.execute(() -> loadProgress(s, fetched));
            if (s.imagesQueued.compareAndSet(false, true)) {
                try { s.imageWorker.execute(() -> loadPhotos(s)); }
                catch (RejectedExecutionException ignored) { s.imagesQueued.set(false); }
            }
            if (s.cache != null && session == s) s.cache.save(fetched);
        } catch (Exception error) {
            s.status = SyncStatus.error(error);
            s.card.update(null);
            publish(s);
        }
    }
    private void loadProgress(Session s, TaskData fetched) {
        if (session != s || s.data != fetched) return;
        try {
            DailyProgress result = s.client.fetchProgress();
            main.postDelayed(() -> {
                if (session != s || host == null || s.data != fetched || !s.status.isEmpty()) return;
                s.progressFor = fetched;
                s.progress = result;
                if (board != null) s.showProgress(board);
                space.update(s);
            }, result.publishDelay(System.currentTimeMillis()));
        } catch (Exception ignored) { /* Leave the summary out if history is unavailable. */ }
    }
    private void loadPhotos(Session s) {
        try {
            Set<String> wanted = new HashSet<>();
            for (TaskData.Person p : s.data.people) if (!p.image.isEmpty() && wanted.size() < 32) wanted.add(p.image);
            s.photos.keySet().retainAll(wanted);
            for (String image : wanted) {
                if (session != s || Thread.currentThread().isInterrupted()) return;
                if (s.photos.containsKey(image)) continue;
                try {
                    byte[] bytes = s.client.avatar(image);
                    BitmapFactory.Options options = new BitmapFactory.Options();
                    options.inJustDecodeBounds = true;
                    BitmapFactory.decodeByteArray(bytes, 0, bytes.length, options);
                    if (options.outWidth <= 0 || options.outHeight <= 0) continue;
                    options.inSampleSize = 1;
                    while (Math.max(options.outWidth, options.outHeight) / options.inSampleSize > 128) options.inSampleSize *= 2;
                    options.inJustDecodeBounds = false;
                    Bitmap bitmap = BitmapFactory.decodeByteArray(bytes, 0, bytes.length, options);
                    if (bitmap != null) s.photos.put(image, bitmap);
                } catch (Exception ignored) { /* Initials remain if an image is unavailable. */ }
            }
            main.post(() -> {
                if (host == null || session != s) return;
                if (board != null) board.updatePhotos(s.photos);
                space.update(s);
            });
        } finally { s.imagesQueued.set(false); }
    }
    private void publish(Session s) {
        main.post(() -> {
            if (host == null || session != s) return;
            screensaver.refresh();
            TaskData data = s.data;
            if (data != null && s.listedChoices != data) {
                setOwnerChoices(data);
                s.listedChoices = data;
                if (!s.focus.profiles) {
                    s.faceSwitch.updateMembers(data);
                    syncFace(s);
                }
            }
            if (board != null) updateBoard(s);
            space.update(s);
        });
    }
    private void updateBoard(Session s) {
        TaskData data = s.data;
        if (s.focus.profiles) {
            s.faceSwitch.updateMembers(data);
            selected = s.faceSwitch.selected;
        }
        board.update(s.actionContext, data, s.boardStatus(), s.photos, selected, s.faceSwitch.isAutomatic());
        board.allowQuickAdd(s.quickAdd && data != null && s.status.isEmpty());
        board.actionBusy(s.acting.get() || s.actionNeedsRefresh,
            s.acting.get() ? s.activeTask : -1, s.activeSkip);
        s.showProgress(board);
        updateFacePrompt(s);
        board.resolveLink();
    }
    private void setOwnerChoices(TaskData data) {
        PluginHost h = host;
        if (h == null) return;
        try {
            h.setSettingChoices("faceMappings.owner", data == null ? new String[0] : data.ownerIds(),
                data == null ? new String[0] : data.ownerLabels());
        } catch (RuntimeException | LinkageError ignored) { /* Numeric entry on older hosts. */ }
    }
    private void refreshChoices(Map<String, Object> payload) {
        Session s = session;
        PluginHost h = host;
        Object run = payload.get("run");
        if (s == null || h == null || !(run instanceof String)) return;
        try {
            s.worker.execute(() -> {
                if (session != s || host != h || !h.setupResult((String) run, "running", "Loading Donetick users…")) return;
                if (s.client != null) refresh(s);
                main.post(() -> {
                    if (session != s || host != h) return;
                    if (s.data != null && s.status.isEmpty()) {
                        setOwnerChoices(s.data);
                        h.setupResult((String) run, "success", "Donetick users updated.");
                    } else h.setupResult((String) run, "error", s.status);
                });
            });
        } catch (RejectedExecutionException ignored) { }
    }
    private void show() {
        PluginHost h = host;
        if (h == null) return;
        // Opening the view alone leaves it underneath an active screensaver.
        try {
            h.executeCommand("stopScreensaver", Collections.emptyMap(), (ok, data, error) -> {
                if (!ok && host == h) h.log("Unable to dismiss screensaver: " + error);
            });
        } catch (RuntimeException ignored) { /* Still allow the board on older hosts. */ }
        if (visible) { publish(session); return; }
        // onShow sets visible, so guard the gap between asking and the view appearing.
        if (!opening.compareAndSet(false, true)) return;
        try {
            h.executeCommand("openPluginView", Collections.singletonMap("id", VIEW_ID), (ok, data, error) -> {
                opening.set(false);
                if (!ok && host == h) h.log("Unable to open the task board: " + error);
            });
        } catch (RuntimeException | LinkageError ignored) {
            opening.set(false); /* Older hosts have no plugin views. */
        }
    }
    private void executeSafe(String command) {
        try { execute(command, Collections.emptyMap()); } catch (IllegalStateException ignored) { }
    }
    @Override public void execute(String command, Map<String, Object> arguments) {
        PluginHost h = host;
        if (h == null) return;
        if ("toggle".equals(command)) {
            execute(visible ? "hide" : "show", arguments);
        }
        else if ("show".equals(command)) show();
        else if ("hide".equals(command)) {
            visible = false;
            opening.set(false);
            main.post(() -> {
                if (board != null) board.invalidateActions();
                dismissFacePrompt();
            });
            try {
                h.executeCommand("hidePluginView", Collections.singletonMap("id", VIEW_ID), (ok, data, error) -> { });
            } catch (RuntimeException | LinkageError ignored) { /* Older hosts have no plugin views. */ }
        }
        else if ("refresh".equals(command)) {
            Session s = session;
            // The worker serializes all reads and writes. Only an explicit refresh needs visible progress.
            if (s != null && s.client != null && !s.acting.get() && s.manualRefresh.compareAndSet(false, true)) {
                publish(s);
                try { s.worker.execute(() -> {
                    s.actionError = ""; // A manual refresh acknowledges the previous action message.
                    try { refresh(s); }
                    finally { s.manualRefresh.set(false); publish(s); }
                }); } catch (RejectedExecutionException ignored) { s.manualRefresh.set(false); }
            }
        }
    }
    @Override public void onEvent(String event, Map<String, Object> payload) {
        Session current = session;
        if (current != null) current.card.event(event, payload);
        if ("settings.choices".equals(event) && "faceMappings.owner".equals(payload.get("key"))) refreshChoices(payload);
        if ("ks.vision.match".equals(event)) {
            Session s = session;
            if (s == null || !s.focus.enabled) return;
            Map<String, Object> state = new HashMap<>(payload);
            main.post(() -> {
                if (session != s) return;
                s.faceEventSeen = true;
                applyFace(s, state);
            });
        }
    }
    @Override public void stop() {
        PluginHost h = host;
        if (h != null) {
            screensaver.configure(h, null);
            try { h.unregisterView(VIEW_KEY); h.unregisterView(SpaceController.KEY); }
            catch (RuntimeException | LinkageError ignored) { /* Older hosts have no plugin views. */ }
        }
        host = null;
        visible = false;
        opening.set(false);
        Session s = session;
        session = null;
        if (s != null) s.cancel();
        main.removeCallbacksAndMessages(null);
        main.post(() -> {
            screensaver.refresh();
            if (board != null) board.invalidateActions();
            board = null;
            space.stop();
        });
    }
}
