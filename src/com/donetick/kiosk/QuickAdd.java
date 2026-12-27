// SPDX-License-Identifier: Apache-2.0
package com.donetick.kiosk;

import java.text.SimpleDateFormat;
import java.util.*;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

/** A one-time task, created by the token owner. The assignee never acts as the author. */
final class QuickAdd {
    final String name;
    final TaskData.Person assignee;
    private final Long due;

    QuickAdd(String name, TaskData.Person assignee, Long due) {
        this.name = title(name);
        if (this.name.isEmpty() || (assignee != null && (!assignee.activeMember || assignee.id <= 0)))
            throw new IllegalArgumentException();
        this.assignee = assignee;
        this.due = due;
    }

    static String title(String name) {
        return name.trim().replaceAll("^[\\s\\p{Z}]+|[\\s\\p{Z}]+$", "");
    }

    boolean canSubmit(TaskData data) {
        if (data == null) return false;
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
        JSONObject task = new JSONObject().put("name", name).put("frequencyType", "once")
            .put("frequency", 1).put("priority", 0).put("isActive", true).put("isPrivate", false)
            .put("assignStrategy", assignee == null ? "no_assignee" : "keep_last_assigned");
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
