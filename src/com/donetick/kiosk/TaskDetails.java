// SPDX-License-Identifier: Apache-2.0
package com.donetick.kiosk;

import java.util.*;
import org.json.JSONArray;
import org.json.JSONObject;

/** Optional details from the live chore response. The disk cache keeps only board fields. */
final class TaskDetails {
    static final String NO_REPEAT = "Doesn’t repeat";
    static final TaskDetails EMPTY = new TaskDetails(new JSONObject());
    static final class Subtask {
        final String name;
        final int order;
        final boolean done;

        Subtask(JSONObject row, String name) {
            this.name = name;
            order = row.optInt("orderId", Integer.MAX_VALUE);
            done = TaskData.parseDue(row.optString("completedAt", "")) != null;
        }
    }

    final String description, recurrence;
    final Integer points;
    final List<Subtask> subtasks;
    final int completedSubtasks;

    TaskDetails(JSONObject chore) {
        description = string(chore, "description");
        recurrence = recurrence(chore);
        Object value = chore.opt("points");
        points = value instanceof Number && ((Number) value).doubleValue() == ((Number) value).intValue()
            ? ((Number) value).intValue() : null;
        JSONArray rows = chore.optJSONArray("subTasks");
        List<Subtask> steps = new ArrayList<>();
        int done = 0;
        if (rows != null) for (int i = 0; i < rows.length(); i++) {
            JSONObject row = rows.optJSONObject(i);
            if (row == null) continue;
            String name = string(row, "name");
            if (name.isEmpty()) continue;
            Subtask step = new Subtask(row, name);
            steps.add(step);
            if (step.done) done++;
        }
        completedSubtasks = done;
        steps.sort(Comparator.comparingInt(step -> step.order));
        subtasks = Collections.unmodifiableList(steps);
    }

    // Android's optString can coerce JSON null, objects and arrays to visible text.
    private static String string(JSONObject row, String key) {
        Object value = row.opt(key);
        return value instanceof String ? ((String) value).trim() : "";
    }

    private static String recurrence(JSONObject chore) {
        String label;
        switch (string(chore, "frequencyType")) {
            case "once": case "no_repeat": return NO_REPEAT;
            case "daily": label = "Daily"; break;
            case "weekly": label = "Weekly"; break;
            case "monthly": label = "Monthly"; break;
            case "yearly": label = "Yearly"; break;
            case "adaptive": return "Adaptive schedule";
            case "days_of_the_week": return "Selected days of the week";
            case "day_of_the_month": return "Selected day of the month";
            case "trigger": return "When triggered";
            case "always": return "Always available";
            case "interval":
                JSONObject metadata = chore.optJSONObject("frequencyMetadata");
                String unit = metadata == null ? "" : string(metadata, "unit");
                int count = chore.optInt("frequency");
                if (count < 1 || !Arrays.asList("hours", "days", "weeks", "months", "years").contains(unit))
                    return "";
                label = count == 1 ? "Every " + unit.substring(0, unit.length() - 1) : "Every " + count + " " + unit;
                break;
            default: return "";
        }
        return chore.optBoolean("isRolling") ? label + " from completion" : label;
    }
}
