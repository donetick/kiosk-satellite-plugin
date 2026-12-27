// SPDX-License-Identifier: Apache-2.0
package com.donetick.kiosk;

import java.util.*;

/** One local-clock snapshot for the mode's owner counts and the selected owner's sections. */
final class AgendaGroups {
    enum Mode {
        TODAY, AGENDA, FAMILY, WEEK;

        static Mode fromTab(String id) {
            if ("agenda".equals(id)) return AGENDA;
            if ("family".equals(id)) return FAMILY;
            if ("week".equals(id)) return WEEK;
            return TODAY;
        }

        boolean todayOnly() { return this == TODAY || this == FAMILY; }
    }

    static final String[] NAMES = {"Overdue", "Today", "Tomorrow", "Later", "No due date"};
    static final int WEEK_DAYS = 7;
    static final class Section {
        final String name;
        final List<TaskData.Task> tasks = new ArrayList<>();
        Section(String name) { this.name = name; }
    }
    static final class Day {
        final long start, end;
        final List<TaskData.Task> tasks = new ArrayList<>();
        Day(long start, long end) { this.start = start; this.end = end; }
    }
    static final class Assignee {
        final int id;
        final String name, image;
        final List<TaskData.Task> tasks = new ArrayList<>();
        Assignee(int id, String name, String image) {
            this.id = id; this.name = name; this.image = image;
        }
    }

    final long now, today, tomorrow, dayAfter;
    final List<Section> sections = new ArrayList<>();
    final List<Day> week = new ArrayList<>();
    private final Map<Integer, Integer> counts = new HashMap<>();
    private int total;
    final int overdue;

    AgendaGroups(List<TaskData.Task> tasks, Mode mode, int owner, long now, TimeZone zone) {
        this.now = now;
        Calendar day = Calendar.getInstance(zone);
        // A midnight skipped by a clock change may resolve to 01:00. Don't carry that hour into the next day.
        today = midnight(day, now, 0);
        tomorrow = midnight(day, now, 1);
        dayAfter = midnight(day, now, 2);

        if (mode == Mode.WEEK) {
            week.add(new Day(today, tomorrow));
            week.add(new Day(tomorrow, dayAfter));
            long start = dayAfter;
            for (int i = 3; i <= WEEK_DAYS; i++) {
                long end = midnight(day, now, i);
                week.add(new Day(start, end));
                start = end;
            }
        } else {
            for (String name : NAMES) sections.add(new Section(name));
        }
        int late = 0;
        for (TaskData.Task task : tasks) {
            List<TaskData.Task> group = groupFor(mode, task.due);
            if (group == null) continue;
            total++;
            counts.put(task.owner, count(task.owner) + 1);
            if (owner != -1 && owner != task.owner) continue;
            if (task.due != null && task.due < now) late++;
            group.add(task);
        }
        overdue = late;
        sections.removeIf(section -> section.tasks.isEmpty());
    }

    /** Return null outside this tab's date range. Only the next occurrence has a known date and owner. */
    private List<TaskData.Task> groupFor(Mode mode, Long due) {
        if (mode == Mode.WEEK) {
            if (due == null) return null;
            for (Day day : week) if (due >= day.start && due < day.end) return day.tasks;
            return null;
        }
        if (mode.todayOnly() && (due == null || due >= tomorrow)) return null;
        int index = due == null ? 4 : due < now ? 0 : due < tomorrow ? 1 : due < dayAfter ? 2 : 3;
        return sections.get(index).tasks;
    }

    static long midnight(Calendar day, long now, int offset) {
        day.setTimeInMillis(now);
        int year = day.get(Calendar.YEAR), month = day.get(Calendar.MONTH), date = day.get(Calendar.DAY_OF_MONTH);
        day.clear();
        day.set(year, month, date + offset);
        return day.getTimeInMillis();
    }

    int count(int owner) { return owner == -1 ? total : counts.getOrDefault(owner, 0); }

    /** Keep an explicit date at rollover, or follow today when it leaves the window. */
    Day selectedDay(long start) {
        for (Day day : week) if (day.start == start) return day;
        return week.get(0);
    }

    /** Shared tasks first, then the rail's member order. Keep the original tasks for action checks. */
    List<Assignee> byAssignee(TaskData data) {
        Map<Integer, Assignee> groups = new LinkedHashMap<>();
        groups.put(0, new Assignee(0, data.ownerName(0), ""));
        for (TaskData.Person person : data.people)
            groups.put(person.id, new Assignee(person.id, person.name, person.image));
        for (Section section : sections) {
            for (TaskData.Task task : section.tasks) {
                Assignee group = groups.computeIfAbsent(task.owner,
                    id -> new Assignee(id, data.ownerName(id), ""));
                group.tasks.add(task);
            }
        }
        groups.values().removeIf(group -> group.tasks.isEmpty());
        return new ArrayList<>(groups.values());
    }
}
