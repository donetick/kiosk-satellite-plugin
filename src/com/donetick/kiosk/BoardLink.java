// SPDX-License-Identifier: Apache-2.0
package com.donetick.kiosk;

import com.donetick.kiosk.AgendaGroups.Mode;
import java.util.List;

/** Only navigation targets are valid view arguments. IDs refer to the current account's snapshot. */
final class BoardLink {
    final Mode tab;
    final int member, task;

    private BoardLink(Mode tab, int member, int task) {
        this.tab = tab;
        this.member = member;
        this.task = task;
    }

    static BoardLink parse(List<String> args) {
        if (args == null || args.isEmpty() || args.size() > 3) return null;
        String target = args.get(0);
        if (args.size() == 1) {
            Mode tab = tab(target);
            return tab == null ? null : new BoardLink(tab, 0, 0);
        }
        String number = args.get(1);
        if (number == null || !number.matches("[0-9]{1,10}")) return null;
        int id;
        try { id = Integer.parseInt(number); }
        catch (NumberFormatException overflow) { return null; }
        if (id <= 0) return null;
        if ("task".equals(target) && args.size() == 2) return new BoardLink(null, 0, id);
        if (!"member".equals(target)) return null;
        Mode tab = args.size() == 3 ? tab(args.get(2)) : null;
        if (args.size() == 3 && tab == null) return null;
        return new BoardLink(tab, id, 0);
    }

    private static Mode tab(String id) {
        Mode mode = Mode.fromTab(id);
        return mode.tabId().equals(id) ? mode : null;
    }

    boolean waiting(SyncStatus status, boolean acting) {
        // Give an initial refresh a chance to replace an incomplete or outdated cache.
        return (member > 0 || task > 0) && (acting || status.manual
            || Format.LOADING.equals(status.message) || Format.REFRESHING.equals(status.message));
    }

    String problem(TaskData data) {
        if (member > 0 && (data == null || data.member(member) == null)) return "Member unavailable.";
        if (task > 0 && (data == null || data.task(task) == null)) return "Task unavailable.";
        return null;
    }
}
