// SPDX-License-Identifier: Apache-2.0
package com.donetick.kiosk;

import java.util.*;

/** One local-clock snapshot for the mode's owner counts and the selected owner's sections. */
final class AgendaGroups {
    enum Mode {
        TODAY, AGENDA;

        static Mode fromTab(String id) { return "agenda".equals(id) ? AGENDA : TODAY; }
    }

    static final String[] NAMES = {"Overdue", "Today", "Tomorrow", "Later", "No due date"};
    static final class Section {
        final String name;
        final List<TaskData.Task> tasks = new ArrayList<>();
        Section(String name) { this.name = name; }
    }

    final long now, today, tomorrow, dayAfter;
    final List<Section> sections = new ArrayList<>();
    private final Map<Integer, Integer> counts = new HashMap<>();
    private int total;
    final int overdue;

    AgendaGroups(List<TaskData.Task> tasks, Mode mode, int owner, long now, TimeZone zone) {
        this.now = now;
        Calendar day = Calendar.getInstance(zone);
        day.setTimeInMillis(now);
        int year = day.get(Calendar.YEAR), month = day.get(Calendar.MONTH), date = day.get(Calendar.DAY_OF_MONTH);
        // A midnight skipped by a clock change may resolve to 01:00. Don't carry that hour into the next day.
        today = midnight(day, year, month, date);
        tomorrow = midnight(day, year, month, date + 1);
        dayAfter = midnight(day, year, month, date + 2);

        for (String name : NAMES) sections.add(new Section(name));
        for (TaskData.Task task : tasks) {
            if (mode == Mode.TODAY && (task.due == null || task.due >= tomorrow)) continue;
            total++;
            counts.put(task.owner, count(task.owner) + 1);
            if (owner != -1 && owner != task.owner) continue;
            int index = task.due == null ? 4 : task.due < now ? 0 : task.due < tomorrow ? 1
                : task.due < dayAfter ? 2 : 3;
            sections.get(index).tasks.add(task);
        }
        overdue = sections.get(0).tasks.size();
        sections.removeIf(section -> section.tasks.isEmpty());
    }

    private static long midnight(Calendar day, int year, int month, int date) {
        day.clear();
        day.set(year, month, date);
        return day.getTimeInMillis();
    }

    int count(int owner) { return owner == -1 ? total : counts.getOrDefault(owner, 0); }
}
