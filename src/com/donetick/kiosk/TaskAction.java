// SPDX-License-Identifier: Apache-2.0
package com.donetick.kiosk;

import java.util.List;
import java.util.Objects;

/** What the user saw when opening the dialog. Checked again after any fetch ahead of the write. */
final class TaskAction {
    /** One per account session. Main-thread changes also invalidate a write waiting on the worker. */
    static final class Context {
        private volatile long revision;
        void invalidate() { revision++; }
    }

    private final Context context;
    private final long revision;
    private final List<TaskData.Person> members;
    final TaskData.Task task;
    final int filter;
    final boolean skip;

    TaskAction(Context context, TaskData data, TaskData.Task task, int filter, boolean skip) {
        this.context = context;
        this.revision = context.revision;
        this.members = data.members;
        this.task = task;
        this.filter = filter;
        this.skip = skip;
    }

    boolean isCurrent(Context current) {
        return context == current && revision == current.revision;
    }

    TaskData.Task resolve(Context current, TaskData data, int selected) {
        if (!isCurrent(current) || filter != selected || data == null
                || members.size() != data.members.size()) return null;
        for (TaskData.Person shown : members) {
            TaskData.Person member = data.member(shown.id);
            if (member == null || !member.name.equals(shown.name)) return null;
        }
        // A recurring chore can keep its ID while moving on to the next occurrence.
        TaskData.Task candidate = data.task(task.id);
        if (candidate == null || task.owner != candidate.owner || !task.name.equals(candidate.name)
                || !Objects.equals(task.due, candidate.due)) return null;
        return candidate;
    }

    boolean canSubmit(Context current, TaskData data, int selected, int actor) {
        TaskData.Task candidate = resolve(current, data, selected);
        return candidate != null && data.canAct(candidate, selected, actor);
    }
}
