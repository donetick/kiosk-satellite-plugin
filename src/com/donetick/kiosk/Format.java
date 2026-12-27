// SPDX-License-Identifier: Apache-2.0
package com.donetick.kiosk;

import java.text.DateFormat;
import java.util.Date;
import java.util.Locale;

/** Board wording, kept free of Android so it is covered by the JVM tests. */
final class Format {
    private Format() {}

    static final String OVERDUE = "Overdue";
    static final String LOADING = "Loading tasks…", REFRESHING = "Refreshing tasks…";

    /**
     * Whether a status is work in progress rather than something the user has to fix. Everything else — a missing
     * token, a bad URL, a failed fetch, an unconfirmed action — is an error the board states plainly and offers to retry.
     */
    static boolean isProgress(String status) {
        return status.isEmpty() || LOADING.equals(status) || REFRESHING.equals(status);
    }

    /** "Mo’s", avoiding a doubled s for names that already end in one. */
    static String possessive(String name) {
        if (name == null || name.isEmpty()) return "";
        char last = name.charAt(name.length() - 1);
        return name + (last == 's' || last == 'S' ? "’" : "’s");
    }

    /** The header's one-line answer to "whose tasks am I looking at". */
    static String filterTitle(int selected, String name) {
        if (selected == -1) return "Everyone’s tasks";
        if (selected == 0) return "Tasks for Anyone";
        return possessive(name) + " tasks";
    }

    /** "12 tasks · 3 overdue", the counts a glance should land on. */
    static String counts(int total, int overdue) {
        String text = total + (total == 1 ? " task" : " tasks");
        return overdue > 0 ? text + " · " + overdue + " overdue" : text;
    }

    /** Today and Tomorrow headings supply the day. A single-owner filter supplies the name. */
    static String taskDetails(Long due, AgendaGroups groups, DateFormat date, DateFormat time, String owner) {
        if (due == null) return owner;
        String suffix = owner.isEmpty() ? "" : " · " + owner;
        // Count down only within today's final hour before a deadline. Round up until it actually arrives.
        if (due >= groups.now && due < groups.tomorrow && due - groups.now <= 3600000L) {
            long minutes = (due - groups.now + 59999L) / 60000L;
            if (minutes == 0) return "Due now" + suffix;
            if (minutes == 60) return "Due in 1 hour" + suffix;
            return "Due in " + minutes + (minutes == 1 ? " minute" : " minutes") + suffix;
        }
        Date when = new Date(due);
        String label = groups.week.isEmpty() && (due < groups.today || due >= groups.dayAfter)
            ? date.format(when) + " " : "";
        return label + time.format(when) + suffix;
    }

    static String points(long value) {
        return value + (value == 1 ? " point" : " points");
    }

    /** Leave room for the owner and deadline. The details page has the full schedule and all steps. */
    static String rowFact(TaskDetails details) {
        int total = details.subtasks.size();
        if (total == 1) return details.completedSubtasks == 1 ? "1 subtask done" : "1 subtask left";
        if (total > 1) return details.completedSubtasks + "/" + total + " subtasks";
        if (details.points != null && details.points > 0) return points(details.points);
        return TaskDetails.NO_REPEAT.equals(details.recurrence) ? "" : details.recurrence;
    }

    /** Avoid reading a progress fraction as a date or saying "slash". */
    static String spokenRowFact(TaskDetails details) {
        int total = details.subtasks.size();
        return total > 1 ? details.completedSubtasks + " of " + total + " subtasks done" : rowFact(details);
    }

    /** How late a task is, at the coarsest useful unit. Empty when it is not overdue. */
    static String lateFor(Long due, long now) {
        if (due == null || due >= now) return "";
        long minutes = (now - due) / 60000L;
        if (minutes < 1) return OVERDUE;
        if (minutes < 60) return minutes + " min late";
        long hours = minutes / 60;
        if (hours < 24) return hours + (hours == 1 ? " hour late" : " hours late");
        long days = hours / 24;
        if (days < 7) return days + (days == 1 ? " day late" : " days late");
        long weeks = days / 7;
        return weeks + (weeks == 1 ? " week late" : " weeks late");
    }

    static final class Empty {
        final String title, detail;
        final boolean showMascot;

        Empty(String title, String detail, boolean showMascot) {
            this.title = title; this.detail = detail; this.showMascot = showMascot;
        }
    }

    /** An empty filter describes the current list. Only the write receipt gives credit. */
    static Empty empty(AgendaGroups.Mode mode, int selected, TaskData data, AgendaGroups groups,
                       String status, TaskAction.Result result) {
        if (!status.isEmpty()) return new Empty(isProgress(status)
            ? "Checking for tasks…" : "No saved tasks in this view", "", false);

        String name = data.ownerName(selected);
        String title;
        if (mode == AgendaGroups.Mode.AGENDA) {
            title = selected == -1 ? "No open tasks" : selected == 0 ? "No tasks for Anyone"
                : possessive(name) + " list is empty";
        } else {
            String when = mode.todayOnly() ? "today" : "on this day";
            title = (selected == -1 ? "Nothing due " : selected == 0 ? "No shared tasks due "
                : name + " has nothing due ") + when;
        }

        String detail;
        if (mode == AgendaGroups.Mode.WEEK && groups.count(selected) > 0)
            detail = "Choose another day to see its tasks.";
        else if (data.count(selected) > 0)
            detail = "See " + counts(data.count(selected), 0) + " in Agenda.";
        else if (groups.count(-1) > 0)
            detail = "Choose Everyone to see other tasks.";
        else detail = "New tasks will appear here.";
        return new Empty(title, detail, result == null || result == TaskAction.Result.COMPLETED);
    }

    /** Accessible label for a people-rail chip. */
    static String chipDescription(String name, int count, boolean active) {
        return name + ", " + count + (count == 1 ? " task" : " tasks") + (active ? ", showing" : "");
    }

    /** Short initial for an avatar fallback, respecting surrogate pairs. */
    static String initial(String name) {
        if (name == null || name.isEmpty()) return "?";
        return name.substring(0, name.offsetByCodePoints(0, 1)).toUpperCase(Locale.getDefault());
    }
}
