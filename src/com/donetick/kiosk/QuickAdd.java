// SPDX-License-Identifier: Apache-2.0
package com.donetick.kiosk;

import java.text.SimpleDateFormat;
import java.util.*;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

/** Created by the token owner. The assignee never acts as the author. */
final class QuickAdd {
    enum Repeat { ONCE, DAILY, WEEKLY, MONTHLY }
    static final int MAX_POINTS = 1000; // Same limit as Donetick's completion editor.
    final String name;
    final TaskData.Person assignee;
    private final Long due;
    private final Repeat repeat;
    private final String timezone, description;
    private final int priority, points;

    QuickAdd(String name, TaskData.Person assignee, Long due) {
        this(name, assignee, due, Repeat.ONCE, 0, 0, "");
    }

    QuickAdd(String name, TaskData.Person assignee, Long due, Repeat repeat,
             int priority, int points, String description) {
        this.name = title(name);
        if (this.name.isEmpty() || (assignee != null && (!assignee.activeMember || assignee.id <= 0)))
            throw new IllegalArgumentException();
        if (repeat == null || (repeat != Repeat.ONCE && due == null))
            throw new IllegalArgumentException("Repeating tasks need a first due date and time");
        if (priority < 0 || priority > 4 || points < 0 || points > MAX_POINTS)
            throw new IllegalArgumentException();
        this.assignee = assignee;
        this.due = due;
        this.repeat = repeat;
        this.timezone = TimeZone.getDefault().getID();
        this.priority = priority;
        this.points = points;
        this.description = title(description);
    }

    static String title(String name) {
        return name.trim().replaceAll("^[\\s\\p{Z}]+|[\\s\\p{Z}]+$", "");
    }

    static int parsePoints(String input) {
        String value = input.trim();
        if (value.isEmpty()) return 0;
        if (!value.matches("[0-9]+")) throw new IllegalArgumentException();
        int points = Integer.parseInt(value);
        if (points > MAX_POINTS) throw new IllegalArgumentException();
        return points;
    }

    boolean canSubmit(TaskData data, boolean allowPoints) {
        if (data == null || (points != 0 && !allowPoints)) return false;
        if (assignee == null) return true;
        TaskData.Person current = data.member(assignee.id);
        return current != null && current.name.equals(assignee.name);
    }

    static long localTime(TimeZone zone, int year, int month, int day, int hour, int minute) {
        Calendar date = new GregorianCalendar(zone);
        date.clear();
        date.setLenient(false); // A time in a spring-forward gap needs another choice.
        date.set(year, month, day, hour, minute);
        return date.getTimeInMillis();
    }

    JSONObject body() throws JSONException {
        JSONObject task = new JSONObject().put("name", name).put("frequencyType", repeat.name().toLowerCase(Locale.ROOT))
            .put("frequency", 1).put("priority", priority).put("isActive", true).put("isPrivate", false)
            .put("assignStrategy", assignee == null ? "no_assignee" : "keep_last_assigned");
        if (repeat != Repeat.ONCE)
            task.put("frequencyMetadata", new JSONObject().put("timezone", timezone));
        if (points > 0) task.put("points", points);
        if (!description.isEmpty()) {
            // Donetick renders descriptions as HTML. Kiosk input is always literal text.
            String escaped = description.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;");
            task.put("description", "<p>" + escaped.replaceAll("\\r\\n?|\\n", "</p><p>") + "</p>");
        }
        if (assignee != null) {
            task.put("assignedTo", assignee.id);
            task.put("assignees", new JSONArray().put(new JSONObject().put("userId", assignee.id)));
        }
        if (due != null) {
            SimpleDateFormat utc = new SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss'Z'", Locale.ROOT);
            utc.setTimeZone(TimeZone.getTimeZone("UTC"));
            task.put("nextDueDate", utc.format(new Date(due)));
        }
        return task;
    }
}
