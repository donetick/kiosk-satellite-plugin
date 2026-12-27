// SPDX-License-Identifier: Apache-2.0
package com.donetick.kiosk;

import java.util.*;
import java.util.regex.Pattern;
import org.json.JSONArray;
import org.json.JSONObject;
import org.json.JSONTokener;

/** Only confirmed history rows can credit a member. Keep just today's totals in memory. */
final class DailyProgress {
    private static final Pattern TIMESTAMP = Pattern.compile(
        "\\d{4}-\\d{2}-\\d{2}T\\d{2}:\\d{2}:\\d{2}(?:\\.\\d{1,9})?(?:Z|[+-]\\d{2}:\\d{2})");
    private static final class Total {
        int done;
        long points;
        boolean hasPoints;

        void add(Integer value) {
            done++;
            if (value != null) { points += value; hasPoints = true; }
        }
    }

    private final long today;
    private long readyAt;
    private final Map<Integer, Total> totals = new HashMap<>();

    private DailyProgress(long today) { this.today = today; }

    long publishDelay(long now) { return Math.max(0, readyAt - now); }

    int done(int member, long midnight) {
        if (today != midnight) return -1;
        Total total = totals.get(member);
        return total == null ? 0 : total.done;
    }

    Long points(int member, long midnight) {
        Total total = totals.get(member);
        return today == midnight && total != null && total.hasPoints ? total.points : null;
    }

    String label(AgendaGroups.Mode mode, int selected, long midnight) {
        if (!mode.todayOnly() || selected == 0 || today != midnight) return "";
        Total total = totals.get(selected);
        if (total == null) return "0 done today";
        return total.done + " done today" + (total.hasPoints
            ? " · " + total.points + (total.points == 1 ? " pt" : " pts") : "");
    }

    /** A malformed response could undercount the day. Discard it as a whole. */
    static DailyProgress parse(String body, long now, TimeZone zone) throws Exception {
        JSONTokener json = new JSONTokener(body);
        Object result = ((JSONObject) json.nextValue()).get("res");
        if (json.nextClean() != 0) throw new IllegalArgumentException();
        Calendar day = Calendar.getInstance(zone);
        DailyProgress progress = new DailyProgress(AgendaGroups.midnight(day, now, 0));
        // A freshly confirmed write can be a few seconds ahead of the display clock.
        // Wait to publish those totals, without crossing midnight or repeating the read.
        long cutoff = Math.min(now + 5000, AgendaGroups.midnight(day, now, 1) - 1);
        if (result == JSONObject.NULL) return progress; // Go nil slice
        JSONArray rows = (JSONArray) result;
        Set<Long> seen = new HashSet<>();
        for (int i = 0; i < rows.length(); i++) {
            JSONObject row = rows.getJSONObject(i);
            int status = (Integer) row.get("status");
            if (status != 1) continue; // Started, skipped, pending, rejected, missed or rescheduled.
            String timestamp = row.getString("performedAt");
            Long when = TIMESTAMP.matcher(timestamp).matches() ? TaskData.parseDue(timestamp) : null;
            if (when == null) throw new IllegalArgumentException();
            if (when < progress.today || when > cutoff) continue;
            Object id = row.get("id");
            int actor = (Integer) row.get("completedBy");
            if (!(id instanceof Integer || id instanceof Long) || ((Number) id).longValue() <= 0 || actor <= 0)
                throw new IllegalArgumentException();
            // Timer joins may repeat one history ID. A recurrence gets a new ID for the same chore.
            if (!seen.add(((Number) id).longValue())) continue;
            progress.readyAt = Math.max(progress.readyAt, when);
            Integer points = row.isNull("points") ? null : (Integer) row.get("points");
            progress.totals.computeIfAbsent(-1, ignored -> new Total()).add(points);
            progress.totals.computeIfAbsent(actor, ignored -> new Total()).add(points);
        }
        return progress;
    }
}
