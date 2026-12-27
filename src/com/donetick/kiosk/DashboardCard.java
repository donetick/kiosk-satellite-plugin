// SPDX-License-Identifier: Apache-2.0
package com.donetick.kiosk;

import java.util.*;
import java.util.function.BiConsumer;
import java.util.function.Consumer;
import me.jxl.kiosk.plugins.PluginHost;

/** One settings session. Host callbacks, events and server refreshes can arrive on different threads. */
final class DashboardCard {
    private final PluginHost host;
    private final FaceFocus focus;
    private final long lifetime;
    private final BiConsumer<Runnable, Long> later;
    private boolean active, shown, cardEventSeen, published;
    private long revision, expires;
    private TaskData live;

    DashboardCard(PluginHost host, FaceFocus focus, long refreshSeconds, BiConsumer<Runnable, Long> later) {
        this.host = host;
        this.focus = focus;
        this.lifetime = (refreshSeconds + 30) * 1000;
        this.later = later;
    }

    synchronized void start() {
        try {
            host.subscribe("user.state");
            host.subscribe("dashboard.cards");
            active = true;
            host.executeCommand("getCardState", Collections.emptyMap(), (ok, data, error) -> {
                synchronized (this) {
                    if (active && !cardEventSeen) visibility(ok ? data : null);
                }
            });
        } catch (RuntimeException | LinkageError unavailable) {
            close();
        }
    }

    synchronized void close() {
        active = false;
        revision++;
        live = null;
        clear();
        for (String event : Arrays.asList("user.state", "dashboard.cards")) {
            try { host.unsubscribe(event); }
            catch (RuntimeException | LinkageError ignored) { }
        }
    }

    synchronized void event(String event, Map<String, Object> state) {
        if (!active) return;
        if ("ks.dashboard.cards".equals(event)) {
            cardEventSeen = true;
            visibility(state);
        } else if ("ks.user.state".equals(event)) {
            // Revoke first. Never let a late user or permission read restore the previous profile.
            clear();
            checkAccess(state == null ? Collections.emptyMap() : state);
        }
    }

    private void visibility(Object state) {
        Object count = state instanceof Map ? ((Map<?, ?>) state).get("shown") : null;
        shown = count instanceof Number && ((Number) count).intValue() > 0;
        if (!shown) clear();
        checkAccess(null);
    }

    /** Only successful network reads reach this method with a non-null snapshot. */
    synchronized void update(TaskData data) {
        if (!active || data == live) return;
        live = data;
        if (data == null) clear();
        checkAccess(null);
    }

    private void checkAccess(Map<String, Object> eventUser) {
        long request = ++revision;
        if (!shown || live == null) return;
        if (eventUser == null)
            read(request, "getActiveUser", user -> checkUser(request, user));
        else checkUser(request, eventUser);
    }

    private void read(long request, String command, Consumer<Object> result) {
        try {
            host.executeCommand(command, Collections.emptyMap(), (ok, data, error) -> {
                synchronized (this) {
                    if (revision == request) result.accept(ok ? data : null);
                }
            });
        } catch (RuntimeException | LinkageError unavailable) {
            clear();
        }
    }

    private void checkUser(long request, Object user) {
        Map<?, ?> profile = user instanceof Map ? (Map<?, ?>) user : Collections.emptyMap();
        if (FaceFocus.nonGuestId(profile).isEmpty()) {
            clear();
            return;
        }
        // A board filter, deep link or face match must never widen the profile's card.
        Integer owner = focus.profiles ? focus.owners.get(profile.get("personEntity")) : Integer.valueOf(-1);
        if (owner == null || (focus.profiles && live.member(owner) == null)) {
            clear();
            return;
        }
        read(request, "getPluginViews", views -> {
            if (views instanceof List) for (Object item : (List<?>) views) {
                if (!(item instanceof Map)) continue;
                Map<?, ?> view = (Map<?, ?>) item;
                if (DonetickPlugin.VIEW_ID.equals(view.get("id")) && Boolean.TRUE.equals(view.get("enabled"))
                        && Boolean.TRUE.equals(view.get("available"))) {
                    // Coalesce bursts. Even with an immediate removal after each publish, stay below 10/s.
                    later.accept(() -> publish(request, owner), 300L);
                    return;
                }
            }
            clear();
        });
    }

    private synchronized void publish(long request, int owner) {
        if (revision != request) return;
        long now = System.currentTimeMillis();
        long deadline = live.fetchedAt + lifetime;
        if (now < live.fetchedAt || now >= deadline) {
            clear();
            return;
        }
        List<Map<String, Object>> items = new ArrayList<>();
        for (TaskData.Task task : live.tasks) {
            if (owner != -1 && task.owner != owner) continue;
            Map<String, Object> item = new HashMap<>();
            String name = task.name.trim();
            if (name.codePointCount(0, name.length()) > 128)
                name = name.substring(0, name.offsetByCodePoints(0, 128)) + "…";
            item.put("title", name.isEmpty() ? "Untitled task" : name);
            item.put("due", task.due);
            items.add(item);
            if (items.size() == 3) break;
        }
        Map<String, Object> payload = new HashMap<>();
        payload.put("items", items);
        payload.put("count", live.count(owner));
        payload.put("expires", deadline);
        try {
            host.publishCardData("chores", payload);
            published = true;
            expires = deadline;
            later.accept(() -> expire(deadline), deadline - now);
        } catch (RuntimeException | LinkageError unavailable) {
            clear();
        }
    }

    private synchronized void expire(long deadline) {
        if (expires == deadline) clear();
    }

    private void clear() {
        if (!published) return;
        try {
            host.removeCardData("chores");
            published = false;
        } catch (RuntimeException | LinkageError ignored) { /* The template also checks expiry. */ }
    }
}
